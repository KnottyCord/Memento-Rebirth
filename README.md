# Memento Rebirth

Bringing the **Memento Smart Frame** back to life after Memento Electronics shut down.

The frame is a beautiful 4K photo frame that depended on Memento's servers to receive photos.
When the company went silent the app disappeared, and frames that lost their Wi-Fi network
could never be reconnected. This project opens the frame up, keeps a full backup, and replaces
the cloud dependency with software we control.

> **Unofficial.** Not affiliated with or endorsed by Memento Electronics. You work on your own
> hardware at your own risk. Back up first ([Full backup](docs/GUIDE.md#full-backup)) and never
> flash the stock update.

## Status

Done on a 25" frame (model M25A012, firmware v6.02):

- [x] Hardware and firmware analyzed ([guide](docs/GUIDE.md#hardware-and-firmware))
- [x] Hidden USB commands of the stock app documented, including Wi-Fi setup from a text file ([guide](docs/GUIDE.md#hidden-usb-commands-of-the-stock-app))
- [x] Root shell on the serial port, with board photos and the DEBUG pinout ([guide](docs/GUIDE.md#serial-console))
- [x] Full, verified eMMC backup ([guide](docs/GUIDE.md#full-backup))
- [x] ADB over Wi-Fi with full root, surviving reboots, no serial cable needed ([guide](docs/GUIDE.md#root-over-wi-fi))
- [x] Stock behavior documented: light sensor and backlight, sleep in the dark, no buttons ([guide](docs/GUIDE.md#what-the-stock-frame-does))
- [x] Memento Rebirth app 1.0 ([guide](docs/GUIDE.md#using-the-frame)), tested on the frame: splash with logo,
      address and QR code, slideshow, backlight from the light sensor like the stock app, web page
      to browse, add, hide, download (one or all) and show photos, settings, GitHub update check
- [x] Root hook for the network name `memento-rebirth`, port 80 and installing updates (`tools/boot.sh`, installed and checked after a reboot, [guide](docs/GUIDE.md#the-boot-hook))
- [x] English and French, for the web page and the frame's screen
- [x] Memento Rebirth app 2.0: `http://memento-rebirth.local`, Wi-Fi settings and its own hotspot, USB key storage, frame status ([guide](docs/GUIDE.md#using-the-frame))
- [x] Wi-Fi setup from a phone: with no Wi-Fi the frame opens a setup hotspot, the phone shows its sign-in page by itself, and the frame then shows a code that opens its page ([guide](docs/GUIDE.md#the-frames-own-hotspot))
- [x] Live photos: Samsung and Google motion photos and iPhone Live Photos move once, then stay still ([guide](docs/GUIDE.md#live-photos))
- [x] Clock (digital or with hands), weather and forecast on the screen, with rain and snow falling while it rains or snows outside ([guide](docs/GUIDE.md#clock-and-weather))
- [x] Albums (a photo can be in several), with yearly dates and daily hours: an album in season takes over the frame ([guide](docs/GUIDE.md#albums))
- [x] Home screen shortcut to the frame's page, and a faster photo viewer ([guide](docs/GUIDE.md#photos-add-and-save))
- [x] Rebirth is the home screen at boot; the stock app is disabled (reversible, [guide](docs/GUIDE.md#make-rebirth-the-home-screen))
- [x] Updates: GitHub builds each release from a tag, signed with a shared public key, and frames install it by themselves ([guide](docs/GUIDE.md#releases-and-the-shared-signing-key))
- [ ] Boot animation and logo

## Start here

Everything is in one guide: **[docs/GUIDE.md](docs/GUIDE.md)**.

1. **Frame lost its Wi-Fi, stock app is fine:** [Quick fix](docs/GUIDE.md#quick-fix-for-a-stock-frame), no tools.
2. **Frame without Memento's dead servers:** [What you need](docs/GUIDE.md#what-you-need), then [Automatic setup](docs/GUIDE.md#automatic-setup) (or [Manual setup](docs/GUIDE.md#manual-setup)).
3. **Already set up:** [Using the frame](docs/GUIDE.md#using-the-frame), [Troubleshooting and undo](docs/GUIDE.md#troubleshooting-and-undo). Updates arrive by themselves from the [releases](https://github.com/KnottyCord/Memento-Rebirth/releases).
4. **Only curious:** [How it works](docs/GUIDE.md#how-it-works).

## Repository

```
docs/GUIDE.md                the complete guide: setup, use, troubleshooting, how it works
docs/img/                    board photos and screenshots used by the guide
app/                         the Memento Rebirth Android app (Gradle, see docs/GUIDE.md, "Build the app")
app/memento-rebirth.keystore the shared signing key, public on purpose (any build updates any frame)
.github/workflows/release.yml  builds and publishes a release when a tag v<version> is pushed
tools/setup.ps1              automatic setup from a Windows PC
tools/webui_dev.py           serves the web pages from a PC photo folder, no frame needed
tools/test_webui.js          browser check of every web page (Playwright)
tools/su.c                   su with a root daemon (KitKat adbd strips capabilities)
tools/test_su.sh             host self-check for su.c
tools/boot.sh                boot hook, called from /system/etc/install-recovery.sh
tools/make_frame_adbkey.py   converts an ADB key to the frame's 1036-byte format
tools/esp32s3_uart_bridge/   ESP32-S3 sketch used as a 3.3 V serial adapter
tools/research/              firmware analysis helpers (.NET IL dump, IMGDIFF2 patcher)
firmware/                    where to find the stock firmware (not redistributed)
```

## Security notes

- Never commit or share your **private** ADB key (`adbkey`). Anyone holding it gets root on any
  frame that trusts it. Public keys are safe to share.
- Don't expose port 5555 to the internet. Frames need no remote access: updates come from this
  repo's GitHub releases, checked against their SHA-256.
- The app's signing key in the repo is public on purpose; what protects frames is who can
  publish releases here ([guide](docs/GUIDE.md#releases-and-the-shared-signing-key)).

## Credits

Research and build by Shawn Mercier, with help from Claude.
Weather data by [Open-Meteo.com](https://open-meteo.com) (CC BY 4.0); weather icons
[Meteocons](https://github.com/basmilius/weather-icons) by Bas Milius (MIT).
Firmware v6.02 was preserved by owners on the
[FredMiranda forum](https://www.fredmiranda.com/forum/topic/1636818) and early teardown notes
came from the [Openframe community](https://openframe.discourse.group/t/anyone-here-ever-hack-a-memento-smart-frame/72).

## License

[PolyForm Noncommercial 1.0.0](LICENSE): anyone can use, change and share this for any
noncommercial purpose, as long as every copy keeps the `Required Notice` line (the credit to
this project). Selling it, or using it in a commercial product or service, is not allowed.
The stock Memento firmware is not part of this project and is not covered by this license.
