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
- [x] Root shell on the serial port ([doc 3](docs/03-serial-console.md))
- [x] Full, verified eMMC backup ([doc 4](docs/04-backup.md))
- [x] ADB over Wi-Fi with full root, surviving reboots, no serial cable needed ([doc 5](docs/05-adb-wifi-root.md))
- [ ] Memento Rebirth app: home screen, 4K slideshow, IP on screen, web UI ([doc 6](docs/06-roadmap.md))
- [ ] Remote updates through an outbound tunnel
- [ ] Boot animation and logo

## Quick fix for a stock frame that lost its Wi-Fi

No hacking needed: create `WifiSetup.txt` on a FAT32 USB key with your network name on line 1
and the password on line 2, plug it in and power-cycle the frame. 2.4 GHz WPA2 only.
This reconnects the frame, but the photo service itself is gone; that's what the rest of this
project is for.

## Repository

```
docs/                        step-by-step notes, in the order we did things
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

To be decided by the maintainer (MIT or GPL-3.0 suggested). Add a `LICENSE` file before publishing.
