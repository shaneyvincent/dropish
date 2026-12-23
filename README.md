# Drop!sh · Android ↔ Mac over USB

Move files between Finder and an Android phone, or send a selection through the Android share sheet. The Mac can browse without the companion app.

**Free beta · Mac 1.11.4 · Android 1.10.5**  
[Product tour](https://s-h-y.com/dropish?utm_source=github) · [Downloads](https://s-h-y.com/?utm_source=github#apps/dropish) · [Quick start](https://s-h-y.com/apps/Quick-Start.txt) · [Instagram](https://www.instagram.com/dropishapp/) · [X](https://x.com/dropishapp) · [Email](mailto:dropish@s-h-y.com)

<p><img src="connect.png" width="30%" alt="Connect over USB"> <img src="pictures.png" width="30%" alt="Browse pictures"> <img src="download.png" width="30%" alt="Transfer files"></p>

## What happens when the cable comes out?

A phone share creates a temporary copy. The Mac saves and verifies the file before issuing a receipt. Android checks that receipt before cleaning up the temporary copy. The original stays on the phone.

| Situation | Expected behavior |
| --- | --- |
| Disconnect before confirmation | Keep the queued copy available for retry. |
| Reconnect after confirmation | Skip the confirmed transfer, including on another Mac. Share the original again to resend. |
| Phone cannot read a receipt | Keep the queued file. Check the destination before saving manually from Shared files. |

## Inspect the implementation

[Transfer logic](Transfer.swift) · [Android share activity](MainActivity.java) · [Simulated device](FakeMTP.c) · [Organized source sample](Dropish-source.zip)

The [earlier simulated tests](results.txt) matched five SHA-256 digests after round trips, rejected incomplete copies and exercised cancellation and reconnects. These samples predate the current beta. Hardware behavior varies.

Use a USB data cable, macOS 12 or later and Android 10 or later. The Mac beta is not notarized by Apple. See the quick start for installation limits and the [landing page repository](https://github.com/shaneyvincent/dropish-site) for the public redirect.
