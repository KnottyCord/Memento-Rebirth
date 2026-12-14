# 8. What the stock frame does (light sensor, buttons, sleep)

Investigated read-only on the 25" frame (firmware v6.02) before the Rebirth app takes over,
so it can do the same. Sources: the live frame over ADB, and the IL of `CadreAndroid.dll`
(`tools/research/ildump.py`). IL line numbers refer to that dump.

## Short version

- The **stock app** (`com.adrenaline.cadre`, running as uid `system`) drives the backlight
  from the light sensor, about 30 times a second. Neither the kernel nor Android does it:
  Android's sensor service has no sensors, auto-brightness is off, and
  `settings get system screen_brightness` (102) is not what the panel uses.
- It reads lux from a **TSL2591** through Memento's modified Amlogic image service, and sets
  the backlight through a hidden service in Memento's modified Settings app.
- In the dark (lux 0 for 2 minutes) it turns the backlight **off**, and back on with the first
  light. It never puts Android to sleep.
- The 25" frame has **no buttons** and no touch screen, and the stock app reads no keys.
- **When the stock screen is paused, it stops the sensor and sets the backlight to maximum.**
  So as soon as another app is in front, brightness no longer follows the room. Seen live:
  with Android Settings in front the backlight went from 4 to 160. Worse, it stays at 160
  after the stock screen comes back (the app thinks it already set the right level); only
  restarting the stock app fixes it:
  `adb shell am force-stop com.adrenaline.cadre` then
  `adb shell am start -n com.adrenaline.cadre/md5f0adac881557875258f9852f9a74ca85.SplashActivity`.

## This frame's settings (from its `SetupData.json`)

The file is encrypted: AES-256-CBC, key and IV from PBKDF2-SHA1 with password `otnemeM`,
salt `emarftramS` and 1000 rounds, text in UTF-16LE (`Cadre.Utils.Decrypt`). Rebirth reads
it once (`Config.java`). It also holds the Wi-Fi password, so never commit a decrypted copy.

| Setting | Value here | Meaning |
|---|---|---|
| `DisplayTime` | 30 | seconds per photo |
| `ShuffleOn` | true | random order |
| `Brightness` | 170, 145, 100, 85, 65, 50, 26, -10, -110, -180, -255 | the "Brighter" curve |
| `OffThresholdOffset` | 5 | screen off below 25 lux (after 2 s) |
| `Width` x `Height` | 3240 x 2160 | the size every photo was sent at |
| `AwayDay`, `AwayOffTime`, `AwayOnTime` | every day, 20 h, 17 h | **inactive**, see below |

The away schedule would turn the screen off 21 hours a day, but it only runs once Memento's
server has set the app's own clock (`IsMementoClockSet`), which can no longer happen: the
screen stayed on at night on this frame. Rebirth does not import it; sleep hours are a
separate setting, off by default.

Every photo in `/sdcard/Photos` is 3240x2160 with no rotation tag: the cloud rendered each one
(vertical photos centered, with a blurred, zoomed copy of the photo on the sides) before
sending it. The stock app only stores a `SideBars` setting and sends it to the server.

## Light sensor chain

```
TSL2591 (I2C 0x29, /dev/i2c-2)
  -> /system/bin/imageserver (root, init.amlogic.rc, holds /dev/i2c-2 open)
     libimageplayerservice.so: Adafruit_TSL2591 driver, lux_update_thread,
     ImagePlayerService::Sensor_StartCapture / Sensor_GetLux / Sensor_StopCapture
  -> binder service "image.player" (android.ui.IImagePlayerService)
  -> stock app: com.adrenaline.imagedisplay.ImagePlayer (Java, in Cadre.apk classes.dex),
     interface token android.ui.IImagePlayerService, transactions
     21 = sensor start, 22 = sensor stop, 23 = get lux (reply: one int)
  -> stock app computes a brightness
  -> bound service com.android.settings/.BrightnessService
     (action com.android.settings.BrightnessService.BIND, in /system/priv-app/Settings.apk, uid system)
     transact 1 = limits (min, max), 2 = current, 3 = set(int)
  -> /sys/class/backlight/aml-bl/brightness (0 to 160, owned by system:system)
```

Neither service checks who calls it: `BrightnessService` is `exported="true"` with no
permission and no caller check (it clamps to 0 to 160 and writes the sysfs file), and the
native service has no permission check. So a normal app installed with `adb install` can do
the same as the stock app. Try it, no root needed:

```powershell
adb shell service call image.player 23           # Result: Parcel(0000001a ...) = 26 lux
adb shell cat /sys/class/backlight/aml-bl/brightness
```

Seen live: the backlight went from 4 to 53 out of 160 within a few minutes as the room light
changed.

## Brightness algorithm (25" frame)

From `MainActivity` and `SetupData` (IL lines 17461 to 17733, 24097 to 24440):

- **Loop:** every 33 ms (about 30 Hz). The sensor is started with retries every second;
  readings are used from 2 s after start. The value 20480000 means "invalid" and is skipped.
- **Averaging:** sliding window of 120 samples (about 4 s), integer average.
- **Bands:** lux table `[20000, 12000, 2000, 1000, 500, 250, 100, 50, 20, 1, 0]`, brightest first.
  The target is interpolated linearly between the two bands around the averaged lux.
- **Brightness per band** (calibration "Standard", the default):
  `[140, 105, 65, 50, 32, 21, 6, -40, -140, -210, -255]`.
  Other calibrations shift the whole curve (Darker starts at 110, Vivid at 180).
- **Meaning of the value:** 4 and up is sent as is. From 3 down to -254 the backlight stays at 4
  and a black overlay gets darker (alpha = value / -255), so very dim rooms get a dimmer picture
  than the backlight alone allows. -255 sends 0: backlight off, full black overlay.
- **Clamps:** user offsets keep each band between -240 and 180.
- **Hysteresis:** a change starts only if the target moved by at least 10 (3 to 8 in dark bands).
  It then ramps by `delta / 32 + 0.375` per tick, so changes are smooth, never jumps.
- **Photo correction:** bright photos are dimmed by up to 12, dark ones brightened by up to 16
  (per-photo luminance cached in `.lum` files).
- **User adjustment:** the phone app could add an offset per band (`UserBrightnessOffset`);
  defaults are 0.

## Screen off and on

- **Darkness:** a reading of 0 counts as 1 until lux has been 0 for **120 s** without a break.
  Then the average reaches 0, the target becomes -255 and the backlight ramps off.
  The first light brings it back immediately.
- **Off threshold:** an optional user setting (0 to 10, default 0 = disabled) could turn the
  screen off below a higher lux level after 2 s.
- **Power off and away schedule:** from the phone app ("Power": false, or an away schedule
  of day codes 0 to 6 = Sunday to Saturday, 7 = weekend, 8 = weekdays, 9 = every day, with
  off and on hours). Default: no schedule. "Off" is always brightness -255, never Android sleep.
- While the screen is off, the slideshow pauses.

## Buttons

- Inputs: `aml_keypad` (IR remote receiver), `adc_keypad` (ENTER, LEFT, RIGHT on the TV
  board's key connector), `cec_input` (HDMI-CEC). `getevent -lt` recorded nothing for
  3 minutes, but nobody pressed anything: still to confirm with a press on any button that
  turns out to exist.
- As far as we know the 25" frame has no buttons, no touch screen and no remote; it was
  controlled from the phone app.
- The stock app has no key handling at all. Its only input is a touch, which toggles a debug
  overlay (`MainActivity.OnTouchEvent`).
- So "press a button to show the IP" only works with a USB keyboard or an IR remote. Without
  one, power-cycling the frame shows the info box again at startup.

## Other things the stock app does while running

- Slideshow: one photo every **1800 s** (30 min) by default, in order, shuffle off.
- Night mode ("Evening" album) when enabled and dark: off by default.
- Contrast, exposure, saturation and temperature offsets (`SetCEST`) only when changed, not tied to lux.
- Wi-Fi watchdog that reboots the frame; 20 s beacon to the (dead) servers.
- USB key commands at boot (doc 2).

## How the stock app gets on screen

The only HOME app is `com.example.android.home` (an AOSP sample launcher). The stock app is
not a home screen: its `BOOT_COMPLETED` receiver starts `SplashActivity`, which opens
`MainActivity` on top of that launcher.

## What this means for the Rebirth app

The Rebirth app has to drive the backlight itself while it is the home screen: read lux from
`image.player`, apply the same curve, set it through the Settings `BrightnessService`, and
turn the backlight off after 2 minutes of darkness. No change to the stock app or to `/system`
is needed for that. See doc 7.
