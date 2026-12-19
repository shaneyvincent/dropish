# Drop!sh

Move files between Finder and Android over USB, with a separate Android share flow.

![Dropish campaign tile](preview.jpg)

[Website](https://shaneyvincent.github.io/dropish-site/) · [Product page](https://s-h-y.com/#apps/dropish) · [Recorded test results](results.txt)

[Instagram](https://www.instagram.com/dropishapp/) · [X](https://x.com/dropishapp) · [Email](mailto:dropish@s-h-y.com) · [SHY links](https://s-h-y.com/links)

Start with Mac/Transfer.swift and Mac/Inbox.swift, then compare the Android activity in Pixel with the simulated device in Tests. The tests cover interrupted transfers, duplicate delivery and digest mismatches. These results come from the development log. Hardware compatibility requires separate testing. This source selection omits vendor libraries, build tooling and signed packages.

[Download the organized source sample](Dropish-source.zip) · [Transfer logic](Transfer.swift) · [Android activity](MainActivity.java) · [Simulated USB device](FakeMTP.c)
