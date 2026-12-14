# 6. Roadmap

## Memento Rebirth app

- Android 4.4 (API 19) app, installed as a privileged system app in `/system/priv-app`
  (on KitKat that grants `INSTALL_PACKAGES` without Memento's signing key, for silent self-updates).
- Registers as the HOME screen; replaces `com.adrenaline.cadre` (disable it with `pm disable`,
  which is reversible).
- 4K slideshow, IP address shown on screen, embedded web server with a web UI on the local
  network (upload photos, albums, timing, schedule and light-sensor sleep, Wi-Fi settings).
- Wi-Fi rescue: `wifi.txt` on a USB key at boot, plus a hotspot fallback, so a router change
  never strands the frame again.

## Remote updates from anywhere

- **Outbound only.** Never port-forward 5555: ADB is unencrypted and gives a shell.
- An SSH reverse tunnel from the frame to your own server, started from `boot.sh`, for remote
  ADB/shell. Tailscale and the WireGuard app don't support Android 4.4.
- The app polls an update manifest on your server, downloads the APK, checks its SHA-256 and
  installs it. Android refuses updates not signed with our key.
- **TLS gotcha:** Android 4.4 doesn't trust Let's Encrypt's current root, and TLS 1.2 is off by
  default for apps on API 19. Bundle the server's CA in the app and enable TLS 1.2 explicitly.

## Branding

1. Boot animation: replace `/system/media/bootanimation.zip` (zero risk).
2. U-Boot splash: repack the `bootup` BMP inside the `logo` partition's `AML_RES` container
   (raw partition write; do it last, with the backup at hand).

## Keep everything the stock frame does

The stock app is only disabled once the Rebirth app does all of this, checked on the frame:

- Light sensor (I2C `0x29` on bus 2): find out whether the stock app or the system adjusts the
  backlight or sleeps in the dark, and keep that behavior.
- Frame buttons: same effect as today (log the keycodes, see doc 7).
- Sleep and wake, Wi-Fi setup and the USB key commands of doc 2 (`WifiSetup.txt` at least).
- Photos in `/sdcard/Photos/` shown as they are today (orientation, order, timing).
