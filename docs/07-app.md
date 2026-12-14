# 7. The Memento Rebirth app (version 1)

A replacement home screen for the frame. Version 1 does three things:

1. Fullscreen slideshow of the photos already on the frame (`/sdcard/Photos/`), one every
   15 seconds with a 1 second fade, in a new random order each round. The folder is only
   read, never changed. New photos are picked up at the start of each round.
2. A small box in the bottom left corner with **Memento Rebirth**, the frame's **IP address**
   and the photo count. It shows only while the frame starts: it waits for Wi-Fi to get an IP
   (at most 60 seconds), stays 10 more seconds, then leaves the photos alone. Pressing a button
   on the frame shows it again for 10 seconds. Nothing else covers the photos.
3. A web app on port **8080**: open `http://<frame-ip>:8080` from any phone or PC on the same
   Wi-Fi to see the photo on the frame right now, browse every photo in a full-screen viewer,
   and see the frame's address, slideshow timing and storage. It only reads. Brand, pages and
   API: [doc 9](09-web-app.md). Uploading photos comes later.

The source is in `app/`: three Java files, the web app in `src/main/assets/web/`, and no
libraries except [NanoHTTPD](https://github.com/NanoHttpd/nanohttpd) for the web server.

## How big photos fit in 2 GB

The Android screen is 1920x1080 (the panel upscales to 4K). Each photo is decoded with the
largest power-of-two `inSampleSize` that still covers the screen, then scaled to fit and
rotated upright from its EXIF tag. A 24 MP photo is read as 3000x2000 and kept as 1620x1080,
about 7 MB. At most two photos are in memory (the one showing and the one fading out).
`PhotosTest.java` checks the sampling math.

## Build (PC)

You need the Android SDK once. The easiest way is to install
[Android Studio](https://developer.android.com/studio) (it accepts the SDK licenses for you
and brings a Java runtime). Then, in PowerShell from the repository folder:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
cd app
.\gradlew.bat assembleDebug test
```

The app is `app\build\outputs\apk\debug\memento-rebirth-debug.apk`.
On Linux or WSL use `./gradlew assembleDebug test` with the same two variables.

## Install and try it (nothing on /system changes)

```powershell
adb connect 192.168.1.51:5555
adb install -r build\outputs\apk\debug\memento-rebirth-debug.apk
adb shell am start -n org.mementorebirth.frame/.MainActivity
```

What to check:

| Check | How |
|---|---|
| Slideshow | photos change every 15 s, upright, no stretching |
| IP box | shows at start until Wi-Fi is up, plus 10 s; a frame button brings it back for 10 s |
| Which buttons send keys | `adb logcat -s MementoRebirth` then press each button (`key <code>`) |
| Web app | open `http://192.168.1.51:8080` in a browser on the same network (checks in doc 9) |
| Memory | `adb shell dumpsys meminfo org.mementorebirth.frame` (look at TOTAL) |
| Screenshot | `adb shell screencap -p /data/local/tmp/shot.png` then `adb pull /data/local/tmp/shot.png` |

The stock app `com.adrenaline.cadre` stays installed and still starts at boot (doc 8). The
frame's only other home screen is an AOSP sample launcher, so with this app installed Android
has two and may ask which one to use. Version 1 does not disable the stock app; that step
comes later and is reversible with `pm enable`.

While another app is in front, the stock app sets the backlight to maximum and keeps it there
even after it comes back (doc 8). After a test, restart it:
`adb shell am force-stop com.adrenaline.cadre` then
`adb shell am start -n com.adrenaline.cadre/md5f0adac881557875258f9852f9a74ca85.SplashActivity`.

## Remove it

```powershell
adb uninstall org.mementorebirth.frame
```

That is all: the app lives only in `/data`, the photos are untouched.

## Not in version 1 (on purpose)

- Upload, delete, timing, order, sleep schedule and Wi-Fi settings: version 2, in the web UI.
- The screen stays on all the time (no sleep schedule yet).
- Debug signing key: a later version installs as a system app with a fixed release key so it
  can update itself.
- The web app has no password. It only reads, and it only listens on your home network; it
  will need one before uploads exist. (It writes only small thumbnails, to the app's own cache.)
