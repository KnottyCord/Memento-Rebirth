# Memento Rebirth

Bringing the **Memento Smart Frame** back to life after Memento Electronics shut down.

The frame is a beautiful 4K photo frame that depended on Memento's servers to receive photos.
When the company went silent the app disappeared, and frames that lost their Wi-Fi network
could never be reconnected. This project opens the frame up, keeps a full backup, and replaces
the cloud dependency with software we control.

> **Unofficial.** Not affiliated with or endorsed by Memento Electronics. You work on your own
> hardware at your own risk. Back up first (doc 4) and never flash the stock update.

## Status

Done on a 25" frame (model M25A012, firmware v6.02):

- [x] Hardware and firmware analyzed ([doc 1](docs/01-hardware-and-firmware.md))
- [x] Hidden USB commands of the stock app documented, including Wi-Fi setup from a text file ([doc 2](docs/02-usb-commands.md))
- [x] Root shell on the serial port, with board photos and the DEBUG pinout ([doc 3](docs/03-serial-console.md))
- [x] Full, verified eMMC backup ([doc 4](docs/04-backup.md))
- [x] ADB over Wi-Fi with full root, surviving reboots, no serial cable needed ([doc 5](docs/05-adb-wifi-root.md))
- [x] Stock behavior documented: light sensor and backlight, sleep in the dark, no buttons ([doc 8](docs/08-stock-behavior.md))
- [x] Memento Rebirth app 1.0 ([doc 7](docs/07-app.md)), tested on the frame: splash with logo,
      address and QR code, slideshow, backlight from the light sensor like the stock app, web page
      to browse, add, hide, download (one or all) and show photos, settings, GitHub update check
- [x] Root hook for the network name `memento-rebirth`, port 80 and installing updates (`tools/boot.sh`, installed and checked after a reboot)
- [x] English and French, for the web page and the frame's screen
- [x] Rebirth is the home screen at boot; the stock app is disabled (reversible, [doc 7](docs/07-app.md))
- [ ] Remote updates through an outbound tunnel
- [ ] Boot animation and logo

## Start here

Pick the first line that matches your situation:

1. **My frame lost its Wi-Fi and I just want it back online:** the quick fix below. No tools,
   no opening the frame.
2. **I want my frame to work without Memento's dead servers:** follow docs 3, 4 and 5 in order
   (open the back, plug a 3.3 V serial adapter, make a backup, set up Wi-Fi root access),
   then install the app from doc 7. You do the serial part only once.
3. **I only want to read how it works:** start with [doc 1](docs/01-hardware-and-firmware.md).

Each doc is written as a recipe: copy the commands one line at a time and check the expected
result before going on. Stuck? Open an issue with what you typed and what the frame answered.

## Quick fix for a stock frame that lost its Wi-Fi

No hacking needed: create `WifiSetup.txt` on a FAT32 USB key with your network name on line 1
and the password on line 2, plug it in and power-cycle the frame. 2.4 GHz WPA2 only.
This reconnects the frame, but the photo service itself is gone; that's what the rest of this
project is for.

## Repository

```
docs/                        step-by-step notes, in the order we did things
app/                         the Memento Rebirth Android app (Gradle, see doc 7)
tools/su.c                   su with a root daemon (KitKat adbd strips capabilities)
tools/test_su.sh             host self-check for su.c
tools/boot.sh                boot hook, called from /system/etc/install-recovery.sh
tools/make_frame_adbkey.py   converts an ADB key to the frame's 1036-byte format
tools/esp32s3_uart_bridge/   ESP32-S3 sketch used as a 3.3 V serial adapter
tools/research/              firmware analysis helpers (.NET IL dump, IMGDIFF2 patcher)
firmware/                    where to find the stock firmware (not redistributed)
```

## What you need

- A 3.3 V serial adapter (an ESP32-S3 or Raspberry Pi works; **not** a 5 V CH340 board)
- A FAT32 USB key with ~3 GB free for the backup
- A PC with ADB (`winget install Google.PlatformTools`) and OpenSSL
- Linux or WSL with `gcc-arm-linux-gnueabi` to build `su`

## Security notes

- Never commit or share your **private** ADB key (`adbkey`). Anyone holding it gets root on any
  frame that trusts it. Public keys are safe to share.
- Don't expose port 5555 to the internet; use an outbound tunnel (doc 6).

## Credits

Research and build by Shawn Mercier, with help from Claude.
Firmware v6.02 was preserved by owners on the
[FredMiranda forum](https://www.fredmiranda.com/forum/topic/1636818) and early teardown notes
came from the [Openframe community](https://openframe.discourse.group/t/anyone-here-ever-hack-a-memento-smart-frame/72).

## License

[PolyForm Noncommercial 1.0.0](LICENSE): anyone can use, change and share this for any
noncommercial purpose, as long as every copy keeps the `Required Notice` line (the credit to
this project). Selling it, or using it in a commercial product or service, is not allowed.
The stock Memento firmware is not part of this project and is not covered by this license.
