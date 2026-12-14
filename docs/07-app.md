# 7. The Memento Rebirth app (version 1.0)

Replaces the stock app's job on the frame, without touching it or `/system`.

1. **Splash** at start: logo, name, version, the address to open on a phone, a 4-digit access
   code and a QR code that opens the page already signed in. It stays until Wi-Fi has an
   address (at most 60 s), then 10 more seconds with a countdown on screen, then only photos.
   **Show connection info** on the web page (or any key on a USB keyboard or IR remote)
   brings it back for 10 seconds; the button then reads **Hide connection info (7)** and hides
   it at once. The 25" frame has no buttons (doc 8).
2. **Slideshow** of `/sdcard/Photos/`, one photo every 30 s in random order by default, with a
   1 s fade. The first start copies the stock app's own settings (interval, order, brightness
   curve, dark threshold) from its encrypted `SetupData.json`, so nothing changes. The stock
   `.thumb.png` thumbnails are never shown. Memento's cloud turned every photo into a 3240x2160
   (3:2) picture, vertical ones with blurred sides; those are shown as they are. Photos added
   from a phone that are not 3:2 get the same look when shown (the file itself is not changed).
3. **Backlight from the light sensor**, the same way as the stock app (doc 8): same curve,
   4 s average, smooth ramps, off after 2 minutes of darkness, and the slideshow pauses while
   the screen is off. Measured on the frame: at 87 lux the stock app chose 17, and so does Rebirth.
4. **Web page** on port 8080 (port 80 too once `boot.sh` sets it up, below), with a menu at
   the top: **Photos**, **Add**, **Save**, **Settings**.
   - gallery of every photo, a viewer you swipe through, **Show on frame**, and
     **The frame follows my swipes** to pick photos on the frame from the phone;
   - **Add photos** from the phone or computer, with progress; the first one can show at once;
   - **Download** any photo at full quality, or **every photo as one ZIP** (the frame may hold
     the last copy of someone's pictures);
   - **Skip in slideshow**: the photo stays on the frame but is not shown (original photos are
     never deleted); **Delete** (with a confirmation) and **Rotate** for photos added through
     the page (rotate writes the JPEG's orientation tag);
   - settings: time per photo (5 s to 15 min), order, brightness, when the screen turns off in
     the dark, sleep at night (a switch, then the hours), and the **language** (English or
     French) of the page and of the frame's own screen; the frame takes the phone's time zone (the stock one was Asia/Shanghai);
   - **Updates**: the frame checks GitHub once a day (below).
5. **Wi-Fi from a USB key**: `WifiSetup.txt` (line 1 the network name, line 2 the password)
   on a USB key joins that network at start or when the key is plugged in, like the stock
   app (doc 2). The key is only read.

![Splash screen (access code and QR code hidden here)](img/rebirth-splash.jpg)

The source is in `app/`. Libraries: [NanoHTTPD](https://github.com/NanoHttpd/nanohttpd)
(web server), [ZXing core](https://github.com/zxing/zxing) (QR code) and
[Conscrypt](https://github.com/google/conscrypt) (modern TLS for the updater).
`tools/make_logo.py` draws the logo.

## Opening the page

On a phone on the same Wi-Fi, scan the QR code on the splash, or open the address it shows
and type the code. The browser remembers the code. After 10 wrong codes the page refuses
codes for 10 minutes. Without `boot.sh` set up, the address is `http://<frame-ip>:8080`.
With it, it is `http://memento-rebirth` (type the `http://`, or some browsers search instead).

## How big photos fit in 2 GB

The Android screen is 1920x1080 (the panel upscales to 4K). Each photo is decoded with the
largest power-of-two `inSampleSize` that still covers the screen, then scaled to fit and
rotated upright from its EXIF tag. At most two photos are in memory. Measured: about 28 MB.

## Build (PC)

Install [Android Studio](https://developer.android.com/studio) once and let its setup wizard
download the SDK (you accept the licenses there). Gradle 8.14 cannot run on Android Studio's
bundled Java 25, so point `JAVA_HOME` at a JDK 17:

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-17.0.5"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
cd app
.\gradlew.bat assembleDebug test
```

The app is `app\build\outputs\apk\debug\memento-rebirth-debug.apk`.

## Install and try it (nothing on /system changes)

```powershell
adb connect 192.168.1.51:5555
adb install -r build\outputs\apk\debug\memento-rebirth-debug.apk
adb shell am start -n org.mementorebirth.frame/.MainActivity
```

| Check | How |
|---|---|
| Splash, then photos | screenshot below; the code and QR show only during the splash |
| Backlight follows the room | `adb shell cat /sys/class/backlight/aml-bl/brightness` with the lights on and off |
| Light level | `adb shell service call image.player 23` (lux in hex) |
| Web page | scan the QR code, or open the address on the splash |
| Memory | `adb shell dumpsys meminfo org.mementorebirth.frame` (TOTAL about 28 MB) |
| Screenshot | `adb shell screencap -p /data/local/tmp/shot.png` then `adb pull /data/local/tmp/shot.png` |

## Not a home screen yet (on purpose)

Version 1.0 does not register as a home screen. We tried: with two home apps and no default,
Android shows "Select a home app" at boot, waits for a tap nobody can make, never finishes
booting, and the stock app never starts. So for now the stock app still comes up at boot
(its own boot receiver, doc 8) and Rebirth is started by hand or after an update.

While Rebirth is in front, the stock app is paused. When it comes back it leaves the backlight
at maximum until it is restarted (doc 8):

```powershell
adb shell am force-stop com.adrenaline.cadre
adb shell am start -n com.adrenaline.cadre/md5f0adac881557875258f9852f9a74ca85.SplashActivity
```

## Self-update from GitHub

The app asks `api.github.com` for the latest release once a day (and when you press
**Check now**). If its tag (`v1.1`) is newer, it downloads the `.apk` asset into its private
folder and checks the SHA-256 that GitHub publishes for it (or a `.apk.sha256` asset).

- **TLS:** Android 4.4's own TLS has no cipher suite GitHub still accepts (it needs SHA-256 or
  GCM suites, added in 4.4W), and 4.4 lacks the ISRG Root X1 and USERTrust ECC roots. The app
  bundles Conscrypt for TLS and the missing roots in `res/raw/github_roots.pem`. Tested from the
  frame against `api.github.com` and `release-assets.githubusercontent.com`.
- **Installing** needs root: the loop in `tools/boot.sh` installs `files/update.apk` with
  `pm install -r` and restarts the app if it was running. Android refuses an APK that is not
  signed with the same key as the installed app, so releases need one fixed release key.
- If GitHub changes its certificates and the check fails, `adb install` still works.

## Network name and port 80 (`tools/boot.sh`)

`boot.sh` sets `net.hostname` to `memento-rebirth` before Wi-Fi connects (the router then
resolves that name) and redirects port 80 to 8080 with `iptables`, then sets
`rebirth.port80=1` so the splash drops the `:8080`. Both were tested live on the frame.

## Remove it

```powershell
adb uninstall org.mementorebirth.frame
```

The app lives only in `/data`. Photos added through the page stay in `/sdcard/Photos`.

## Not yet

- Home screen at boot, then disabling the stock app (reversible with `pm enable`).
- Photo luminance correction (the stock app dims bright photos slightly), per-band brightness offsets.
- Wi-Fi settings from the page; `WifiSetup.txt` on a USB key (doc 2) still works through the stock app.
- ZIP downloads over 4 GB (no Zip64 on Android 4.4).
