# CLAUDE.md: Memento Rebirth

Unofficial, source-available (noncommercial) revival of the Memento Smart Frame (4K Android photo frame whose cloud died).
Read `README.md` and `docs/GUIDE.md` first ("How it works" and "Roadmap" at least): they record everything already done and why.

## The device (reachable now)

- 25" Memento Smart Frame, model M25A012, Amlogic T868, Android 4.4.2 (API 19), armeabi-v7a, 2 GB RAM.
- Panel 3840x2160; Android UI runs at 1920x1080 (`const.window.w/h`) and the OSD is scaled to 4K.
- On the maintainer's LAN at `192.168.1.51` (DHCP; may change). Wi-Fi is 2.4 GHz WPA2 only.
- Access: `adb connect 192.168.1.51:5555`, root with `adb shell su -c <cmd>`.
  - KitKat adb flattens arguments: use outer quotes for pipes/redirects:
    `adb shell "su -c 'dmesg | tail'"`.
  - `su` talks to a root daemon started at boot by `/system/etc/rebirth/boot.sh`
    (called from the end of `/system/etc/install-recovery.sh`). Never break or remove these:
    they are the only way in without opening the frame and using the serial console.
- `/system` is read-only; remount with `su -c "/system/xbin/busybox mount -o remount,rw /system"`
  and back to `ro` when done.
- Stock app: `com.adrenaline.cadre`, disabled with `pm disable` (2026-12-14), like the unused
  `com.example.android.home`. Rebirth (`org.mementorebirth.frame`) is the only HOME app: never
  enable a second HOME app without a default, the frame then stops at boot on a chooser (`docs/GUIDE.md`, "Make Rebirth the home screen").
- Grandma's photos: `/sdcard/Photos/` (= `/storage/emulated/0/Photos/`). **You (the agent) never
  delete or modify them**, not even to test: test with your own test files. The app itself may
  delete, rotate or move them when the owner asks on the web page (decided 2026-12-14).

## Safety rules

- A verified full backup exists on the maintainer's PC (`Desktop\memento_backup`). Still: before
  writing to `/system` or any raw partition, state what changes and how to undo it.
- Never flash Memento's OTA update (rewrites bootloader, wipes media).
- Never write to raw partitions (`/dev/block/*`) without explicit approval.
- Prefer reversible changes (`pm disable` over uninstall, copies over moves).
- Never commit private keys (`adbkey`), backups, or Memento firmware (see `.gitignore`).
  One exception, decided 2026-12-14: the app's shared signing key `app/memento-rebirth.keystore`
  is public on purpose, so anyone's build updates any frame (`docs/GUIDE.md`, "Releases and the
  shared signing key"). Never replace it: frames would stop updating.
- Never expose ADB (5555) to the internet. No remote access or tunnel is planned (decided
  2026-12-14): frames update themselves from GitHub releases.

## Building for this device

- Target `minSdkVersion 19`, `targetSdkVersion` 19 to 22 is fine; Java 8 language level is safest.
  Avoid AndroidX libraries that require API 21+. Check every dependency's minSdk.
- Android 4.4 does not trust Let's Encrypt's current root, and TLS 1.2 is off by default on
  API 19. Bundle the server CA and enable TLS 1.2 explicitly for any HTTPS.
- Native binaries: `arm-linux-gnueabi-gcc -static -Os -march=armv7-a` (see `tools/su.c`).
- Busybox on the frame is v1.21 with 32-bit file sizes: keep files under 2 GiB.

## Next milestone: the Memento Rebirth app (see `docs/GUIDE.md`, "Roadmap")

1. HOME launcher app with a fullscreen slideshow of `/sdcard/Photos/` (decode efficiently for
   4K on 2 GB RAM: sample to screen size, recycle bitmaps).
2. Show the frame's IP address on screen (on a settings overlay and briefly at boot).
3. Embedded web server (e.g. NanoHTTPD, API 19 compatible) serving a web UI on the LAN:
   upload/delete photos, slideshow timing and order, sleep schedule, Wi-Fi settings.
4. Done differently: updates are installed by `boot.sh` (no priv-app needed), the stock app is
   disabled, releases come from `.github/workflows/release.yml`.
5. Later: boot animation and logo. No tunnel (decided 2026-12-14).

## Conventions

- Docs in English, in the single guide `docs/GUIDE.md` (images in `docs/img/`); update the
  README status checklist as milestones land.
- Never use the en dash character in any text.
- Every non-trivial script or tool gets one small runnable check (like `tools/test_su.sh`).
- Commit messages: short imperative summary.
