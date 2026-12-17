import Foundation

struct TransferError: LocalizedError {
    let reason: String
    init(_ text: String) { reason = text }
    var errorDescription: String? { reason }
}

struct Item: Equatable, Identifiable {
    let id: UInt32
    let name: String
    let folder: Bool
    var size: UInt64 = 0
    var modified: Date? = nil
    static let root = Item(id: .max, name: "Internal storage", folder: true)
}

struct DeviceInfo {
    var name: String
    var free: UInt64
    var capacity: UInt64
}

// The USB lane owns the session. The only cross-thread state is the stop flag.
final class Job {
    private let lock = NSLock()
    private var stop = false
    private var last = 0.0
    private var detail = ""
    private var index = 0
    var progress: (String, Double?) -> Void = { _,_ in }
    var stopped: Bool { lock.lock(); defer { lock.unlock() }; return stop }
    func cancel() { lock.lock(); stop = true; lock.unlock() }
    func check() throws { if stopped { throw TransferError("Copy stopped. Completed files were kept.") } }
    func begin(_ name: String) {
        index += 1
        detail = "\(index)   ·   \(name)"
        progress(detail, 0)
        last = ProcessInfo.processInfo.systemUptime
    }
    func update(_ sent: UInt64, _ total: UInt64) -> Int32 {
        if stopped { return 1 }
        let now = ProcessInfo.processInfo.systemUptime
        if now - last > 0.08 || sent == total {
            progress(detail, total > 0 ? min(1,Double(sent)/Double(total)) : nil)
            last = now
        }
        return 0
    }
}

protocol Phone: AnyObject {
    var info: DeviceInfo { get }
    func list(_ parent: UInt32, job: Job, partial: (([Item], Int) -> Void)?) throws -> [Item]
    func mkdir(_ name: String, in parent: UInt32) throws -> UInt32
    func send(_ file: URL, name: String, size: UInt64, parent: UInt32, job: Job) throws
    func receive(_ item: Item, to file: URL, job: Job) throws
}

extension Phone {
    func children(_ parent: UInt32, _ job: Job) throws -> [Item] {
        try list(parent, job: job, partial: nil)
    }
    func resolve(_ components: [String], create: Bool, job: Job) throws -> [Item] {
        var path = [Item.root]
        for part in components {
            let parent = path.last!.id
            if let item = try children(parent, job).first(where: { $0.folder && $0.name.caseInsensitiveCompare(part) == .orderedSame }) {
                path.append(item)
            } else if create {
                try job.check()
                path.append(Item(id: try mkdir(part, in: parent), name: part, folder: true))
            } else {
                throw TransferError("There’s no \(part) folder yet. Open Internal storage to browse, or drop a file on this shortcut to create the folder.")
            }
        }
        return path
    }
}

func cleanName(_ name: String) throws -> String {
    guard !name.isEmpty, name != ".", name != "..", !name.contains("/"), !name.utf8.contains(0) else {
        throw TransferError("A filename was unsafe to copy.")
    }
    return name.replacingOccurrences(of: ":", with: "-").replacingOccurrences(of: "\n", with: " ")
}

func uniqueName(_ name: String, taken: (String) -> Bool) throws -> String {
    let clean = try cleanName(name)
    let ext = (clean as NSString).pathExtension
    let base = (clean as NSString).deletingPathExtension
    let tail = ext.isEmpty ? "" : "." + ext
    for n in 1...10000 {
        var stem = base
        let suffix = (n == 1 ? "" : " (\(n))") + tail
        while !stem.isEmpty && (stem + suffix).utf8.count > 250 { stem.removeLast() }
        guard !stem.isEmpty else { throw TransferError("Shorten the filename and try again.") }
        if !taken(stem + suffix) { return stem + suffix }
    }
    throw TransferError("Too many copies of \(name) in this folder.")
}

func nameKey(_ text: String) -> String {
    text.precomposedStringWithCanonicalMapping.lowercased()
}

final class Copier {
    let phone: Phone
    let job: Job
    let fm = FileManager.default
    private(set) var files = 0
    private(set) var bytes: UInt64 = 0
    private(set) var renamed = 0
    init(_ phone: Phone, _ job: Job) { self.phone = phone; self.job = job }

    func upload(_ urls: [URL], into parent: UInt32, depth: Int = 0) throws {
        guard depth < 96 else { throw TransferError("This folder has too many nested folders.") }
        var names = Set(try phone.children(parent, job).map { nameKey($0.name) })
        for url in urls {
            try job.check()
            guard url.isFileURL else { throw TransferError("Choose local files from Finder.") }
            let stat = try url.resourceValues(forKeys: [.isSymbolicLinkKey, .isDirectoryKey, .isRegularFileKey, .fileSizeKey])
            guard stat.isSymbolicLink != true else { throw TransferError("Skipped a symbolic link named \(url.lastPathComponent). Choose the original file.") }
            let name = try uniqueName(url.lastPathComponent) { names.contains(nameKey($0)) }
            if name != url.lastPathComponent { renamed += 1 }
            names.insert(nameKey(name))
            if stat.isDirectory == true {
                let contents = try fm.contentsOfDirectory(at: url, includingPropertiesForKeys: nil, options: [.skipsHiddenFiles])
                let id = try phone.mkdir(name, in: parent)
                try upload(contents, into: id, depth: depth+1)
            } else if stat.isRegularFile == true, let length = stat.fileSize {
                let size = UInt64(length)
                job.begin(name)
                try phone.send(url, name: name, size: size, parent: parent, job: job)
                files += 1
                bytes += size
            } else { throw TransferError("Choose a regular file or folder. Couldn’t read \(name).") }
        }
    }

    func download(_ items: [Item], into folder: URL, depth: Int = 0) throws {
        for item in items {
            try job.check()
            let name = try uniqueName(item.name) { fm.fileExists(atPath: folder.appendingPathComponent($0).path) }
            if name != item.name { renamed += 1 }
            try download(item, exactly: folder.appendingPathComponent(name), depth: depth)
        }
    }

    // Finder promises an exact URL. Stage each file beside it and commit without replacing.
    func download(_ item: Item, exactly url: URL, depth: Int = 0, share: Share? = nil) throws {
        guard depth < 96 else { throw TransferError("This folder has too many nested folders.") }
        try job.check()
        _ = try cleanName(item.name)
        guard url.isFileURL, !fm.fileExists(atPath: url.path) else {
            throw TransferError("That name already exists. Use Copy to Mac to keep both copies.")
        }
        if item.folder {
            try fm.createDirectory(at: url, withIntermediateDirectories: false)
            try download(phone.children(item.id, job), into: url, depth: depth+1)
        } else {
            job.begin(item.name)
            let tmp = url.deletingLastPathComponent().appendingPathComponent(".dropish-\(UUID().uuidString).part")
            defer { try? fm.removeItem(at: tmp) }
            try phone.receive(item, to: tmp, job: job)
            try job.check()
            let size = (try fm.attributesOfItem(atPath: tmp.path)[.size] as? NSNumber)?.uint64Value
            guard size == item.size else { throw TransferError("The copy of \(item.name) was incomplete. Try again.") }
            if let share { try share.verify(tmp,job) }; try job.check()
            if let when = item.modified { try? fm.setAttributes([.modificationDate: when], ofItemAtPath: tmp.path) }
            try fm.moveItem(at: tmp, to: url)
            files += 1
            bytes += item.size
        }
    }
}
