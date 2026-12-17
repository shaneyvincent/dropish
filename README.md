# Drop!sh

Move files between Finder and Android over USB, with a separate Android share flow.

![Dropish campaign tile](preview.jpg)

[Product page](https://s-h-y.com/#apps/dropish) · [Recorded test results](results.txt)

Start with Mac/Transfer.swift and Mac/Inbox.swift, then compare the Android activity in Pixel with the simulated device in Tests. The tests cover interrupted transfers, duplicate delivery and digest mismatches. These results come from the development log. Hardware compatibility requires separate testing. This source selection omits vendor libraries, build tooling and signed packages.

[Download the organized source sample](Dropish-source.zip) · [Transfer logic](Transfer.swift) · [Android activity](MainActivity.java) · [Simulated USB device](FakeMTP.c)
