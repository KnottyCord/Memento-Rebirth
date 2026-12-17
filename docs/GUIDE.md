# Memento Rebirth: the complete guide

One guide, in the order you do things: what you get, the quick Wi-Fi fix, what you need,
setting up a frame (automatic or by hand), using it, fixing problems, and how it all works.

Contents:

1. [What this is](#what-this-is)
2. [Quick fix for a stock frame](#quick-fix-for-a-stock-frame)
3. [What you need](#what-you-need)
4. [Automatic setup](#automatic-setup)
5. [Manual setup](#manual-setup):
   [serial console](#serial-console),
   [full backup](#full-backup),
   [root over Wi-Fi](#root-over-wi-fi),
   [install the app](#install-the-app),
   [make Rebirth the home screen](#make-rebirth-the-home-screen)
6. [Using the frame](#using-the-frame)
7. [Troubleshooting and undo](#troubleshooting-and-undo)
8. [How it works](#how-it-works):
   [hardware and firmware](#hardware-and-firmware),
   [hidden USB commands](#hidden-usb-commands-of-the-stock-app),
   [what the stock frame does](#what-the-stock-frame-does),
   [inside the Rebirth app](#inside-the-rebirth-app),
   [roadmap](#roadmap)

Each step is a recipe: copy the commands one line at a time and check the expected result
before going on. Stuck? Open an issue with what you typed and what the frame answered.

## What this is

The Memento Smart Frame is a 4K Android photo frame that got its photos from Memento's servers.
Those servers are gone. Memento Rebirth replaces the stock app with one that needs no cloud.

### What you get

The **Memento Rebirth** app, as the frame's home screen:

- a slideshow of the photos already on the frame (`/sdcard/Photos/`), shown as they are;
- brightness that follows the room through the light sensor, the same way as the stock app,
  and a dark screen when the room is dark;
- a web page on your phone or computer at **http://memento-rebirth.local**: gallery, add,
  rotate, skip, delete and download photos (one, several or all), settings
  ([Quick tour](#quick-tour));
- albums, with seasons (an Autumn album that takes over the frame every autumn);
- live photos (Samsung, Google, iPhone) that move once, then stay still;
- a clock, the weather and forecast, and rain or snow falling while it rains or snows outside;
- English and French, on the web page and on the frame's own screen;
- Wi-Fi settings from the page, and the frame's own hotspot when it finds no Wi-Fi: a phone
  that joins it gets the Wi-Fi setup page by itself, so a new router never strands the frame;
- photos on a FAT32 USB key, and copying or moving photos to it;
- updates installed by the frame itself from the project's GitHub releases.

Tested on the 25" frame (model M25A012, firmware v6.02). The 35" frame has the same board and
Android as far as we know and should work the same; nobody has tried yet, so please report how
it goes (an issue on GitHub). Hung in portrait, a 35" frame would need the slideshow turned:
not done yet.

### Before you start

> **Unofficial.** Not affiliated with or endorsed by Memento Electronics. You work on your own
> hardware at your own risk.

- **Back up first.** The setup makes a full backup of the frame before it changes anything
  ([Full backup](#full-backup)). Keep two copies.
- **Never flash Memento's OTA update** (`Memento_25.zip` / `Memento_35.zip`). It rewrites the
  bootloader and erases the photos ([Firmware update package](#firmware-update-package)).

## Quick fix for a stock frame

If your frame only lost its Wi-Fi and you just want it back online, no tools and no opening
the frame are needed:

1. On a FAT32 USB key, create `WifiSetup.txt` with your network name on line 1 and the
   password on line 2.
2. Plug the key into the frame and power-cycle it.

The frame supports **2.4 GHz WPA2** only. This reconnects the frame, but the photo service
itself is gone; the rest of this guide is for that. The other stock USB commands are in
[Hidden USB commands of the stock app](#hidden-usb-commands-of-the-stock-app).

## What you need

- A **3.3 V serial adapter**, used once, for about half an hour:
  - simplest: the [Adafruit USB to TTL Serial Cable](https://www.adafruit.com/product/954)
    (about 10 USD, 3.3 V signals): black to GND, white to the frame's TX, green to the frame's
    RX, **red not connected**;
  - an FTDI adapter with a voltage jumper set to **3.3 V** (for example the DSD TECH SH-U09C2);
  - any **ESP32** board (the repo's `tools/esp32s3_uart_bridge` is written for the ESP32-S3; the
    pins are easy to change), a 3.3 V Arduino (Nano 33, Zero, Due, MKR; no bridge sketch here
    yet), or a Raspberry Pi's GPIO UART.
  - **Never a 5 V board**: not the classic Arduino Uno, Nano or Mega, not the cheap "CH340"
    adapters ([Serial adapter: 3.3 V only](#serial-adapter-33-v-only)).
- A **FAT32 USB key of 4 GB or more** (the backup takes about 3 GB).
- A **Windows PC** on the same Wi-Fi as the frame.
- A **screwdriver** to open the back of the frame.

For the [manual setup](#manual-setup) you also need:

- ADB (`winget install Google.PlatformTools`) and OpenSSL on the PC;
- Linux or WSL with `gcc-arm-linux-gnueabi` to build `su`;
- Android Studio and a JDK 17 only if you build the app yourself.

## Automatic setup

`tools/setup.ps1` does the whole setup from a Windows PC. You open the frame and plug in the
serial adapter **only once**; after that everything goes over Wi-Fi.

In PowerShell, in the project folder, check first that the PC is ready (it downloads ADB and
the latest release, checks the app's checksum, and lists USB keys and serial ports; nothing
changes on any frame):

```powershell
powershell -ExecutionPolicy Bypass -File tools\setup.ps1 -Check
```

Then run the setup:

```powershell
powershell -ExecutionPolicy Bypass -File tools\setup.ps1
```

The script:

1. Downloads the Android platform tools (ADB) and the latest Memento Rebirth release.
2. Asks for your Wi-Fi name and password (2.4 GHz WPA2).
3. Prepares the USB key (FAT32, 4 GB free): `WifiSetup.txt`, `su`, `boot.sh` and an ADB key for
   the frame. The app itself is installed later, over Wi-Fi.
4. Asks you to open the frame, plug the USB key in, and connect the serial adapter to the
   **DEBUG** connector:

   ![DEBUG connector pin order: NC, RX, TX, GND from left to right, USB ports on the left](img/debug-pinout.jpg)

   - Pin order, USB ports on your left: **NC, RX, TX, GND**. Adapter TX goes to frame RX,
     adapter RX to frame TX, GND to GND.
   - **3.3 V only.** A 5 V adapter can damage the port.
   - **Never connect a power pin** to the frame; it powers itself.

   More photos of the board are in [Open the frame](#open-the-frame).
5. Finds the adapter's COM port.
6. Makes a **full backup** of the frame onto the USB key (about 25 minutes; its size is read from
   the frame's own partition table, so other models work too), then copies it to a
   new `memento_backup_<date>` folder on the PC's Desktop and checks every file's checksum. An
   older backup folder is never overwritten.
7. Installs root access over Wi-Fi ([Root over Wi-Fi](#root-over-wi-fi)), so the serial cable
   is no longer needed.
8. Installs the app and makes it the home screen: it disables the stock app and the unused
   "Home Sample" launcher (reversible, see [Go back to the stock app](#go-back-to-the-stock-app)).
9. Reboots the frame and opens **http://memento-rebirth.local** on the PC.

It asks for English or French first. Options:

| Option | Use |
|---|---|
| `-Files <folder>` | take `su`, `boot.sh` and the APK from this folder instead of the latest GitHub release |
| `-FromAdb <ip>` | the serial part is already done: continue from the Wi-Fi part |
| `-SkipBackup` | no backup (only if you already have a verified one) |
| `-Lang en` or `-Lang fr` | skip the language question |
| `-Check` | only check the PC is ready; changes nothing on any frame |

`tools/test_setup.ps1` checks the script without a frame: the ADB key conversion (against
`tools/make_frame_adbkey.py`), the backup size read from the partition table (25" layout,
another layout, no names), and the whole serial conversation against a simulated frame shell.

Keep the backup folder on the PC, and a second copy somewhere else. If the script stops with an
error, every step it does is described by hand in [Manual setup](#manual-setup).

## Manual setup

The same steps as the script, by hand. Before you open the frame, do
[Step 1](#step-1-make-your-adb-key) and [Step 2](#step-2-build-su) of Root over Wi-Fi, so
the USB key already holds everything the serial shell needs.

### Serial console

You only need this **once**: to back up the frame and install the Wi-Fi access in
[Root over Wi-Fi](#root-over-wi-fi).

#### Open the frame

Unplug the frame's power and open the back with a screwdriver. Then find the DEBUG connector:

- Front of the mainboard: small white 4-pin connector labeled **DEBUG** (`CONV1`), just below
  the lower USB port (USB 2.0, `CONU1`), above the metal Wi-Fi shield.
- Pin order, looking at the board with the USB ports on your **left** (25" frame):
  **NC, RX, TX, GND** from left to right. GND is the pin furthest from the USB ports.
- Back of the board, same pins, silk-screened **NC / RX / TX / GND**.
  The front connector can look mirrored; trust a multimeter over the labels:
  GND reads 0 Ω to the chassis, TX idles at about 3.3 V and flickers during boot.

![DEBUG connector pin order: NC, RX, TX, GND from left to right, USB ports on the left](img/debug-pinout.jpg)

The whole frame opened (mainboard on the left, backlight driver in the middle, Memento power
board on the right), the mainboard, and the corner with the USB ports and the DEBUG connector:

![Opened 25 inch frame](img/board-overview.jpg)

![Mainboard](img/board-mainboard.jpg)

![USB ports and DEBUG connector](img/board-debug-area.jpg)

#### Serial adapter: 3.3 V only

The SoC's UART is 3.3 V and **not 5 V tolerant**. Things we ruled out:

- RS232 cables (±12 V) and RS485: will damage the port or not work.
- Cheap CH340G "ESP-01 programmer" boards: their TX idles at **5 V**. With an ESP-01 plugged in
  it reads 3.3 V only because the ESP's protection diodes are clamping it. Usable only with a
  divider (adapter TX → 1 kΩ → frame RX, 2 kΩ from frame RX to GND) plus 1 kΩ in series on
  frame TX.

What works: a Raspberry Pi's GPIO UART, a 3.3 V USB-TTL adapter, or an **ESP32-S3** running
`tools/esp32s3_uart_bridge` (what we used):

| Frame DEBUG | ESP32-S3 |
|---|---|
| TX | GPIO39 |
| RX | GPIO38 |
| GND | GND |
| NC | nothing |

Never connect a power pin to the frame; it powers itself.

#### Serial terminal

PuTTY: Serial, your COM port, **115200**, 8 data bits, 1 stop bit, parity none,
**flow control None** (the XON/XOFF default blocks everything).

Power-cycle the frame: U-Boot and kernel logs scroll. When it settles, press Enter:

```
root@n301:/ #
```

`id` shows `uid=0(root) ... context=u:r:init_shell:s0`.

#### Serial console tips

- **Paste one line at a time.** Multi-line pastes drop characters.
- Long commands show a `<` at the end: the shell scrolled the line sideways, it's fine.
- Kernel messages interrupt your typing: `echo 1 > /proc/sys/kernel/printk`
  (the boot script in [Root over Wi-Fi](#root-over-wi-fi) does this automatically).
  `dmesg -n` is not supported.
- The stock app power-cycles the Wi-Fi driver every ~20 s while it can't find its network;
  that's the `RTL871X: module init/exit` spam.
- `am force-stop com.adrenaline.cadre` pauses the stock app.

### Full backup

Do this before changing anything. From the serial root shell, with a FAT32 USB key plugged in
(it mounts at `/storage/external_storage/sda1`; check with `ls /storage/external_storage/` and
`df`). Paste **one line at a time**.

```
am force-stop com.adrenaline.cadre
U=/storage/external_storage/sda1/memento_backup
mkdir -p $U
H=1740; for p in /sys/class/block/mmcblk0p*; do grep -q '^PARTNAME=data$' $p/uevent 2>/dev/null && H=$(( $(cat $p/start) / 2048 )); done; echo HEAD=$H
dd if=/dev/block/mmcblk0 of=$U/emmc_head_${H}M.img bs=1048576 count=$H
dd if=/dev/block/mmcblk0boot0 of=$U/boot0.img
dd if=/dev/block/mmcblk0boot1 of=$U/boot1.img
dd if=/dev/block/data bs=1048576 | /system/xbin/busybox gzip -1 | /system/xbin/busybox split -b 1900m - $U/data.img.gz.part_
/system/xbin/busybox md5sum $U/* > $U/md5.txt
sync; ls -l $U
```

| File | Contents | Size on our frame |
|---|---|---|
| `emmc_head_1740M.img` (the number is where `data` starts, read by the `H=` line: 1740 on the 25" frame) | everything before `data`: bootloader, reserved (device keys), cache, env, logo, recovery, misc, boot, system, param, cri_data | 1,824,522,240 bytes (~100 s) |
| `boot0.img`, `boot1.img` | eMMC boot areas | 4 MB each |
| `data.img.gz.part_*` | the whole `data` partition (photos, settings), gzipped | 1.24 GB (~15 min); ext4 discard makes free space compress to almost nothing |

To put a partition back later, see [Restore a partition from the backup](#restore-a-partition-from-the-backup).

#### Backup gotchas

- **The busybox here uses 32-bit file sizes.** `split -b 3900m` overflows and writes 0 bytes
  (`split: short write`), and piping `tar` into it aborts. Keep chunks under 2 GiB (`1900m`).
- `busybox tar` of `/data` aborted for us; the raw `dd` of the partition is simpler and complete.

#### Verify the backup on the PC

Copy `memento_backup` off the key, then in PowerShell, inside the folder:

```powershell
Get-Content md5.txt | % { $h,$f = $_ -split '\s+',2; $n = Split-Path $f -Leaf; if ($n -ne 'md5.txt') { "{0}  {1}" -f ((Get-FileHash $n -Algorithm MD5).Hash -eq $h), $n } }
```

Every line must say `True` (`md5.txt` hashed itself while being written, so it's skipped).
Keep two copies.

### Root over Wi-Fi

So the serial cable is never needed again. End result: `adb connect <frame-ip>:5555` from your
PC, then `adb shell su -c ...` as full root.

#### Why it isn't just "turn on ADB"

Two Amlogic/KitKat traps, both found the hard way:

1. **Non-standard key format.** The frame's `adbd` was built against a mincrypt with
   `RSANUMWORDS = 128`. Disassembling `read_keys()` in `/sbin/adbd` shows it requires a decoded
   key of **exactly 1036 bytes** (`len=64, n0inv, n[128], rr[128], exponent`). Normal 524-byte
   keys fail with `Invalid base64 data ret=524` (enable `persist.adb.trace_mask` to see it).
   `tools/make_frame_adbkey.py` produces the right format; tested with an **exponent-3** key.
2. **Capabilities are stripped.** On a `user` build, KitKat's `adbd` drops every capability
   except setuid/setgid from its children. A classic setuid `su` gives `uid=0` but can't mount,
   read `dmesg` (`klogctl: Operation not permitted`), or override file permissions.
   `tools/su.c` therefore runs a **root daemon** started at boot (full capabilities, context
   `init_shell`); `su` hands its terminal to the daemon over an abstract socket.
   Only uid 0 and the ADB shell user (2000) are served; apps are refused.

#### Step 1: make your ADB key

On the PC:

```powershell
winget install Google.PlatformTools        # from a NON-admin PowerShell
openssl genrsa -3 -traditional -out adbkey 2048
python tools\make_frame_adbkey.py adbkey   # writes adb_keys_frame
```

Put `adbkey` (private, never share it) in `C:\Users\<you>\.android\`, run `adb kill-server`,
and copy `adb_keys_frame` to the USB key.

#### Step 2: build su

On Linux or WSL:

```bash
sudo apt install gcc-arm-linux-gnueabi
arm-linux-gnueabi-gcc -static -Os -march=armv7-a -o su tools/su.c && arm-linux-gnueabi-strip su
sh tools/test_su.sh      # host self-check of the daemon logic
```

Copy `su` and `tools/boot.sh` to the USB key.

#### Step 3: install root access from the serial shell

In the serial root shell, one line at a time:

```
U=/storage/external_storage/sda1
mkdir -p /data/misc/adb
cp $U/adb_keys_frame /data/misc/adb/adb_keys
chown system:shell /data/misc/adb /data/misc/adb/adb_keys; chmod 2750 /data/misc/adb; chmod 640 /data/misc/adb/adb_keys
/system/xbin/busybox mount -o remount,rw /system
cp $U/su /system/xbin/su; chown root:root /system/xbin/su; chmod 755 /system/xbin/su; restorecon /system/xbin/su
mkdir -p /system/etc/rebirth; cp $U/boot.sh /system/etc/rebirth/boot.sh; chmod 755 /system/etc/rebirth/boot.sh
echo "" >> /system/etc/install-recovery.sh; echo "/system/bin/sh /system/etc/rebirth/boot.sh" >> /system/etc/install-recovery.sh
/system/xbin/busybox mount -o remount,ro /system
settings put global adb_enabled 1
setprop persist.adb.tcp.port 5555; setprop persist.sys.usb.config mtp,adb
/system/xbin/su --daemon
```

Get the frame on Wi-Fi with `WifiSetup.txt` ([Quick fix for a stock frame](#quick-fix-for-a-stock-frame))
and find its IP: `netcfg | grep wlan0`.

#### Step 4: test root over Wi-Fi

From the PC (use your frame's address):

```powershell
adb connect 192.168.1.51:5555
adb shell su -c id                          # uid=0(root) ... context=u:r:init_shell:s0
adb shell su -c grep CapEff /proc/self/status   # CapEff: 0000001fffffffff
adb shell "su -c 'dmesg | tail -3'"         # outer quotes needed for pipes
adb reboot                                  # wait ~90 s, reconnect, repeat the CapEff check
```

If `CapEff` is full after a reboot, the boot hook works: unplug the serial cable.

#### Root over Wi-Fi notes

- KitKat's `adb shell` flattens arguments: `adb shell su -c "a b"` arrives as `su -c a b`.
  `su` joins everything after `-c`, but pipes and redirects need outer quotes.
- `/system/etc/rebirth/boot.sh` is where anything that must run at boot goes
  (it's called at the end of `install-recovery.sh`). What it does: [The boot hook](#the-boot-hook).
- To debug ADB auth: `setprop persist.adb.trace_mask 0xffff; setprop ctl.restart adbd`, then read
  `/data/adb/adb-*.txt` (create `/data/adb` first). Turn it off again afterwards.

### Install the app

Take the `.apk` from the latest release on the project's GitHub page
(`https://github.com/KnottyCord/Memento-Rebirth/releases/latest`), or build it yourself.
Installed with plain `adb install`; nothing on `/system` changes.

#### Build the app

Install [Android Studio](https://developer.android.com/studio) once and let its setup wizard
download the SDK (you accept the licenses there). Gradle 8.14 cannot run on Android Studio's
bundled Java 25, so point `JAVA_HOME` at a JDK 17:

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-17.0.5"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
cd app
.\gradlew.bat assembleDebug test
```

The app is `app\build\outputs\apk\debug\memento-rebirth-debug.apk`. It is signed with the
project's shared key, so it installs as an update over a release and the other way around
([Releases and the shared signing key](#releases-and-the-shared-signing-key)).

#### Install and try it

From the `app` folder (with a release APK, give its path instead):

```powershell
adb connect 192.168.1.51:5555
adb install -r build\outputs\apk\debug\memento-rebirth-debug.apk
adb shell am start -n org.mementorebirth.frame/.MainActivity
```

| Check | How |
|---|---|
| Splash, then photos | the address and QR code show only during the splash |
| Backlight follows the room | `adb shell cat /sys/class/backlight/aml-bl/brightness` with the lights on and off |
| Light level | `adb shell service call image.player 23` (lux in hex) |
| Web page | scan the QR code, or open the address on the splash |
| Memory | `adb shell dumpsys meminfo org.mementorebirth.frame` (TOTAL about 28 MB) |
| Screenshot | `adb shell screencap -p /data/local/tmp/shot.png` then `adb pull /data/local/tmp/shot.png` |

### Make Rebirth the home screen

Rebirth is the frame's home screen: Android starts it at boot and starts it again if it ever
stops. Only one home app may be enabled. With two and no default, Android stops at boot on
"Select a home app", waits for a tap nobody can make, and never finishes booting (we hit this
once). So the stock app and the unused "Home Sample" launcher are disabled, which is reversible
and touches no photos:

```powershell
adb shell su -c "pm disable com.example.android.home"
adb shell su -c "pm disable com.adrenaline.cadre"
```

Then `adb reboot`: the frame starts on Rebirth. To undo, see
[Go back to the stock app](#go-back-to-the-stock-app).

What the stock app did and Rebirth now does instead: the light sensor and backlight, the
slideshow and its settings, `WifiSetup.txt` on a USB key
([What the stock frame does](#what-the-stock-frame-does)). What is gone with it: the other USB
key commands ([Hidden USB commands of the stock app](#hidden-usb-commands-of-the-stock-app):
backups, factory reset, firmware update) and everything that needed Memento's servers.

## Using the frame

### Quick tour

Everything is done from a phone or computer on the same Wi-Fi, at
**http://memento-rebirth.local** (or scan the code the frame shows when it starts). The menu
has five pages: **Photos**, **Albums**, **Add**, **Save** and **Settings**.

<table><tr>
<td><img src="img/web-phone.jpg" width="200" alt="Photos page on a phone: the photo now on the frame"></td>
<td><img src="img/web-viewer.jpg" width="200" alt="A photo opened: Show on frame, Albums, Rotate, Skip, Delete"></td>
<td><img src="img/web-select.jpg" width="200" alt="Three photos selected, with Add to existing album, New album and Delete"></td>
<td><img src="img/web-clock-weather.jpg" width="200" alt="Clock and weather settings"></td>
</tr></table>

| To... | Do this |
|---|---|
| See what the frame shows, or put a photo on it | **Photos**: the photo on top is on the frame now; tap any photo, then **Show on frame** |
| Add photos | **Add**, **Choose photos** (several at once); **Put them in the album** files them right away |
| Group photos | **Photos**: press and hold a photo, tap more, then **Add to existing album** or **New album** |
| Show only some photos, or a season | **Albums**: **Show on the frame**, or **Every year, from** a date **to** a date |
| Delete or skip photos | open a photo, **Delete** or **Skip in slideshow**; or select several, **Delete** |
| Change how long each photo stays, or the order | **Settings**, **Slideshow** |
| Add a clock, the weather, rain and snow | **Settings**, **Clock and weather** |
| Turn the screen off at night | **Settings**, **Screen**, **Sleep at night** |
| Move the frame to another Wi-Fi | **Settings**, **Wi-Fi** (no Wi-Fi at all: [the frame's own hotspot](#the-frames-own-hotspot)) |
| Keep a copy of every photo | **Save**, **Download all photos (ZIP)**, or copy them to a USB key ([USB keys and storage](#usb-keys-and-storage)) |
| Get the latest version | nothing: the frame updates itself; **Settings**, **Updates**, **Check now** to do it at once |
| Have the page one tap away | add it to the phone's home screen (the card on **Photos** explains how) |

The sections below explain each part in detail.

### Startup screen

At start the frame shows the logo, name, version, the address **http://memento-rebirth.local**
and a QR code that opens the page. No IP address and no port are shown. It stays until Wi-Fi
has an address (at most 60 s), then 10 more seconds with a countdown on screen, then only
photos. While the connection info is on screen, the backlight stays on at a readable level
even in a dark room.

**Show connection info** on the web page (or any key on a USB keyboard or IR remote) brings it
back for 10 seconds; the button then reads **Hide connection info (7)** and hides it at once.
The 25" frame has no buttons ([Buttons](#buttons)).

![Splash screen of version 1.0, before the new colors (access code and QR code hidden here)](img/rebirth-splash.jpg)

### Opening the web page

On a phone or computer on the same Wi-Fi, scan the QR code on the startup screen, or open
**http://memento-rebirth.local** (type the `http://`, or some browsers search instead).
If a device cannot open `.local` names, find the frame in your router's list of devices
(it is named `memento-rebirth`) and open `http://<frame-ip>`; without the
[boot hook](#the-boot-hook) the address is `http://<frame-ip>:8080`.

The page has a menu at the top (at the bottom on a phone): **Photos**, **Albums**, **Add**,
**Save**, **Settings**. A badge next to it says whether the frame answers.

![The Photos page](img/web-photos.jpg)

### Photos, Add and Save

- **Home screen:** a card at the top of **Photos** explains how to add the page to the phone's
  home screen (browser menu, **Add to Home screen**, then **Create shortcut** if asked), so one
  tap opens the frame. It is a shortcut, not an installed app: phones only install web apps from
  HTTPS sites, and a frame on a home network cannot get a certificate phones trust (see
  [Why http and not https](#why-http-and-not-https)). **Hide** puts the card away.
- **Photos:** a gallery of every photo, a viewer you swipe through, **Show on frame**, and
  **The frame follows my swipes** to pick photos on the frame from the phone.
  The viewer shows a phone-sized copy (1600 pixels, made once and kept in the app's cache),
  so photos open quickly; **Download** always gives the original.
- **Skip in slideshow:** the photo stays on the frame but is not shown.
- **Delete** any photo, the frame's original photos included, after a confirmation.
- **Rotate** any JPEG photo: it writes the photo's orientation tag.
- **Add photos** from the phone or computer, with progress (or drag them onto the page on a
  computer); the first one can show at once.
- **Download** any photo at full quality, or **every photo as one ZIP** from **Save** (the
  frame may hold the last copy of someone's pictures).

The slideshow shows `/sdcard/Photos/`, one photo every 30 s in random order by default, with a
1 s fade. The first start copies the stock app's own settings (interval, order, brightness
curve, dark threshold) from its encrypted `SetupData.json`, so nothing changes. The stock
`.thumb.png` thumbnails are never shown. Memento's cloud turned every photo into a 3240x2160
(3:2) picture, vertical ones with blurred sides; those are shown as they are. Photos added
from a phone that are not 3:2 get the same look when shown (the file itself is not changed).

### Albums

An album is a label: a photo can be in several albums (Autumn and Family at once), files never
move, and deleting an album never deletes its photos. On the **Albums** page:

![The Albums page: Autumn is in season, so the frame shows only it](img/web-albums.jpg)


- **New album**, then fill it: on **Photos**, press and hold a photo (or **Select**), tap more
  photos (**All** takes every photo shown), then **Add to existing album** to switch albums on
  (with no album yet, it asks for a new one's name), or **New album** for one made of these
  photos. **Delete** deletes the selected photos (asked to confirm). One
  photo: **Albums** in the photo viewer. New photos: **Put them in the album** on **Add**.
- The album list above the photo grid shows one album's photos; with **Select**, **Remove from**
  takes the selected ones out of it.
- **Show on the frame** for some albums: the frame then shows only those, mixed. None turned on:
  every photo.
- **Schedule**, each part optional: **Every year, from** a date **to** a date (it may cross New
  Year: December 1 to February 28), and **Every day, from** an hour **to** an hour (it may cross
  midnight). While an album is in its dates and hours, it **takes over the frame**: only its
  photos show (several in season are mixed). Outside every schedule, the frame goes back to the
  albums turned on, or to every photo. The page says what the frame shows now.

Photos skipped in the slideshow stay skipped inside albums. If every photo of the albums showing
is skipped or gone, the frame shows everything rather than nothing. Albums follow their photos
when they move to a USB key, and forget them when they are deleted. They are stored in the app's
settings (`Albums.java`).

### Live photos

Photos with a few seconds of movement play it once when they come up on the frame, without
sound, then stay still; a small LIVE sign shows meanwhile. On the web page they carry a LIVE
badge and move when opened (the LIVE button plays it again). **Live photos move** in
**Settings**, **Slideshow** turns it off on the frame.

- **Samsung and Google (Motion Photos):** the video is inside the JPEG. Add them like any photo.
- **iPhone (Live Photos):** the video is a separate `.MOV` with the photo's name
  (`IMG_1234.JPG` and `IMG_1234.MOV`). Add both on **Add** (from a computer, or a USB key's
  `Photos` folder); the video is kept next to its photo and deleted with it. An iPhone's browser
  sends only the still, so from the phone itself the movement is lost.
- **HEVC:** recent iPhones record "High Efficiency" (HEVC) video by default, and this frame's
  player crashes on it (tested), so the frame keeps those photos still; the web page still plays
  them on phones that can. iPhone videos in "Most Compatible" (H.264, Settings, Camera, Formats)
  move on the frame too. Tested on the frame: H.264 in MP4 and MOV play, HEVC in either doesn't.

How: `Live.java` finds the movement (the XMP "MotionPhoto" or "MicroVideo" mark and the MP4's
`ftyp` box after the JPEG, or the same-name video), `LivePlayer.java` plays it over the still in
a TextureView, and `/motion/<photo>` serves it to the page with byte ranges.

### Clock and weather

Small widgets over the photos, all off until turned on in **Settings**, **Clock and weather**
([its settings](img/web-clock-weather.jpg)):

- **Clock**: **Digital** (fonts: Thin, Light, Regular, Bold, Condensed, Serif, Typewriter, and
  the tall and classic clock fonts of Android's own lock screens; 12 or 24 hours) or **With
  hands**, with the date under it if wanted, in the corner of your choice.
- **Weather**: choose the **Place** (type a town, pick it in the list), then the temperature and
  an icon for now, and if wanted the **Next 3 days**, in their own corner (two widgets in the same
  corner stack). Each place found has a **Choose** button. **Temperature in** °C or °F.
- **Rain and snow on the screen when it rains or snows outside**: light drops or flakes fall over
  the photos, more when it pours. **Try rain** and **Try snow** show it for 20 seconds.
- **Clock size** and **Weather size**: small, medium or large, each on its own.

The corners are those of the picture you see: the panel is 16:9 (3840 x 2160) but the frame's
mat only shows its middle 3:2 (3240 x 2160, the size of the photos), so widgets are placed
inside that, never behind the mat. Snow falls at several depths: far flakes small and faint,
near ones bigger, softer and faster, all swaying in a slow wind.

White with a soft shadow, dimmed with the photos at night, and the whole layer shifts a few
pixels every minute so nothing stays in one place on the panel. Rain and snow stop while the
screen is off. Measured on the frame: under 1 % of the processor for the clock and weather, about
12 % (snow) to 19 % (heavy rain) while an effect falls.

The weather comes from [Open-Meteo](https://open-meteo.com) (free for non-commercial use, no
account or key; weather data by Open-Meteo.com, CC BY 4.0), checked every 30 minutes, only while
a weather widget or the effect is on. The place search runs from the phone. Icons:
[Meteocons](https://github.com/basmilius/weather-icons) by Bas Milius (MIT, "fill" style,
converted to PNG for Android 4.4: `app/src/main/assets/weather/`, licence next to them).

### Settings

Settings are saved as soon as you change them:

- time per photo (5 s to 15 min), order, brightness, when the screen turns off in the dark,
  sleep at night (a switch, then the hours);
- the **language** (English or French) of the page and of the frame's own screen;
- the frame takes the phone's time zone (the stock one was Asia/Shanghai).

#### Access code

**Off by default:** anyone on your Wi-Fi can open the page. To turn it on: **Settings**,
**Access**, **Require an access code**. Then the 4-digit code shows on the frame with the
connection info, the QR code signs in directly, and the browser remembers the code. After 10
wrong codes the page refuses codes for 10 minutes. Turn it on if guests use your Wi-Fi.

#### Wi-Fi settings

In **Settings**, **Wi-Fi**: the network the frame is on, **Search** for networks, pick one,
type its password and **Connect**. If it works, connect your phone to that network too and
open http://memento-rebirth.local again. If the password is wrong, the frame returns to its
old network within a minute. The frame supports **2.4 GHz WPA2** only.

#### The frame's own hotspot

With no Wi-Fi for 2 minutes, the frame starts its own hotspot **Memento-Rebirth**. The startup
screen shows a QR code that joins it. It has no password by default: it is only a setup Wi-Fi,
up only while the frame finds no Wi-Fi. **Password on the frame's own hotspot** in **Settings**,
**Wi-Fi** adds one (shown on screen, and in the QR code).

1. Scan the QR code (or join `Memento-Rebirth`).
2. The phone opens the frame's Wi-Fi setup page by itself (a "Sign in to network" page). If it
   does not, open **http://192.168.43.1** (the address shown on the frame).
3. Choose your home network and type its password. The frame joins it and the phone goes back
   to its usual Wi-Fi (the sign-in page closes then).
4. The frame says "Connected to ..." with a new QR code for two minutes: scan it to open the
   frame's page. (In a normal browser tab, the setup page also opens it by itself, at
   http://memento-rebirth.local or at the address the frame last had on that network.)

A wrong password brings the hotspot back within about 3 minutes, and the page says so.
**Use the frame without home Wi-Fi** at the bottom of the setup page opens the full page over
the hotspot instead.

How the page opens by itself: on the hotspot, `CaptiveDns` answers every name with 192.0.2.1
(an address reserved for examples: Android ignores a private answer such as 192.168.43.1 and just
says "no internet"), `boot.sh` sends the hotspot's DNS and web traffic to the app (ports 8053 and
8080) whatever address it goes to, and the web server sends any other site to the setup page,
which is what phones look for when they check for internet.

While no phone is connected to the hotspot, the frame tries the home Wi-Fi again every
10 minutes.

#### Wi-Fi from a USB key

`WifiSetup.txt` (line 1 the network name, line 2 the password) on a USB key joins that network
at start or when the key is plugged in, like the stock app
([Hidden USB commands of the stock app](#hidden-usb-commands-of-the-stock-app)).

#### USB keys and storage

**Settings**, **Storage** shows the free space on the frame and on a USB key.

- A **Photos** folder on a USB key joins the slideshow.
- **Save new photos on** the frame or the USB key.
- **Use the USB key when the frame is full** (on by default): new photos go to the key when the
  frame has less than 300 MB left.
- **Copy all photos to the USB key**, or **Move all photos to the USB key**: each photo is
  copied and checked before it is removed from the frame, with a progress bar. Moved photos only
  show while the key stays plugged in. A copy on the key (same name and size as a photo on the
  frame) is listed and shown once. Tested on the frame with a 32 GB key: all 1589 photos (1.1 GB)
  copied and checked in about 4 minutes.

- **Delete all photos on the frame**, before giving the frame away: type DELETE (SUPPRIMER in
  French) to confirm. Photos on a USB key stay. Download them first (**Save** in the menu) if you
  want a copy.

Writing to USB keys may need Rebirth installed as a system app (Android 4.4 limits apps to
reading USB keys); this is being tested. When the frame cannot write on a key, the page says
"read only" next to it, and the frame still shows its photos.

#### Frame status

**Settings**, **Frame status**: how busy the processor is, the app's memory and free memory,
the temperature, and how long the frame has been on.

#### Updates

The frame checks the project's GitHub page once a day (and when you press **Check now**) and
installs new versions by itself. Details: [Self-update from GitHub](#self-update-from-github).

### Brightness and the light sensor

The backlight follows the light sensor the same way as the stock app
([Brightness algorithm](#brightness-algorithm-25-frame)): same curve, 4 s average, smooth ramps,
off after 2 minutes of darkness, and the slideshow pauses while the screen is off. Measured on
the frame: at 87 lux the stock app chose 17, and so does Rebirth.

### Why http and not https

The page works over `http://`, not `https://`. A browser trusts `https` only with a certificate
issued for a public internet name, and a device on a home network has no such name, so an
`https` page on the frame would show a warning page every time. Plain `http` on your home
network shows "Not secure" in the address bar but no warning page. The page never leaves your
network.

## Troubleshooting and undo

### Go back to the stock app

Enable the two apps first, or the frame has no home screen:

```powershell
adb shell su -c "pm enable com.example.android.home"
adb shell su -c "pm enable com.adrenaline.cadre"
adb uninstall org.mementorebirth.frame
adb reboot
```

The app lives only in `/data`. Photos added through the page stay in `/sdcard/Photos`.
Photos saved or moved to a USB key stay on the key, and the stock app does not show them;
copy them back into `/sdcard/Photos` if you want the stock app to show them.

### Frame stuck on "Select a home app"

Two home apps are enabled and none is the default ([Make Rebirth the home screen](#make-rebirth-the-home-screen)).
Disable the one you don't want. Over Wi-Fi, if `adb connect` still works:

```powershell
adb shell su -c "pm disable com.example.android.home"
adb shell su -c "pm disable com.adrenaline.cadre"
```

Otherwise from the [serial console](#serial-console) (already root, no `su` needed), one line
at a time:

```
pm disable com.example.android.home
pm disable com.adrenaline.cadre
```

Then reboot.

### Wrong Wi-Fi or a new router

- Wrong password in **Settings**, **Wi-Fi**: the frame returns to its old network within a
  minute.
- Network gone: after 2 minutes the frame starts its own hotspot
  ([The frame's own hotspot](#the-frames-own-hotspot)).
- Or put `WifiSetup.txt` on a USB key ([Wi-Fi from a USB key](#wi-fi-from-a-usb-key)).
- The frame is on neither your Wi-Fi nor its hotspot: unplug its power, wait 10 seconds and plug
  it back in. Android remembers "Wi-Fi on", and the frame rejoins the saved network.

### Restore a partition from the backup

Untested so far. Restore only the partition you broke, cut out of the head image by its offset
from the [eMMC partition table](#emmc-partition-table) (the 25" frame's; on another frame,
`cat /sys/class/block/mmcblk0pN/start` gives each partition's start in 512-byte sectors). For
example `boot` (offset 0x1fc00000 = 508 MiB, size 32 MiB), from the serial root shell with the
backup key plugged in:

```
U=/storage/external_storage/sda1/memento_backup
dd if=$U/emmc_head_1740M.img of=/dev/block/boot bs=1048576 skip=508 count=32
```

Rewriting `system` or `data` while Android is running from them is risky; stop the frame app
first and expect to reboot right after. `data` comes back with
`cat $U/data.img.gz.part_* | busybox gunzip | dd of=/dev/block/data bs=1048576`.
To browse the photos instead, join the parts, gunzip, and mount the ext4 image on Linux/WSL.

## How it works

Reference notes from taking the frame apart.

### Hardware and firmware

#### Hardware

25" model M25A012:

| Part | Details |
|---|---|
| Label | Memento Electronics Inc., model M25A012, input 24 V DC 2.5 A, made in Canada |
| Mainboard | `LD.A868.A`, sticker `LG-RE01-1703...`; a generic Amlogic smart-TV board |
| SoC | Amlogic **T868** ("G9TV"), 4× Cortex-A9 up to 1.6 GHz, Mali GPU |
| RAM | 2 GB DDR3 (4× Samsung K4B4G16) |
| Storage | 14.5 GB eMMC (`AJNB4R`) plus two 4 MB boot areas (`mmcblk0boot0/1`) |
| Wi-Fi | LB-LINK BL-R8188EU1, Realtek **RTL8188EUS** (FCC ID S8J-R8188EU1): 2.4 GHz only, no WPA3 |
| Panel | 3840×2160 over **V-by-One, 8 lanes** (`panel_type=vbyone_0`, 4k2k60hz) |
| Power | Memento board `BRD-1001-00 REV A` (DC jacks, buck converters) plus an LED backlight driver |
| Ports | USB 3.0 (blue, `CONU3`), USB 2.0 (`CONU1`), **DEBUG** UART (`CONV1`, see [Serial console](#serial-console)) |
| Other headers | JTAG (TDI/TDO/TCK/TMS/GND/3V3), I²C (3V3/SCL/SDA/GND, ambient light sensor at `0x29` on bus 2) |
| Unpopulated | HDMI, RJ45, AV, coax footprints (the board is shared with TVs) |

The light sensor polls I²C `0x29` every second. If its cable is unplugged the kernel log fills
with `aml_i2c_xfer error ret = -5`, which is harmless.

#### Software

| | |
|---|---|
| Android | 4.4.2 `KOT49H`, build `20170727` (Memento firmware v6.02) |
| Kernel | 3.10.33, `console=ttyS0,115200n8` |
| Device | `n301`, `ro.board.platform=meson8`, `ro.hardware=amlogic` |
| Build | `user` with tag `test-keys`, **but** signed with Memento's own keys, not AOSP test keys |
| SELinux | Enforcing |
| Frame app | `com.adrenaline.cadre` (`/system/app/Cadre.apk`), Xamarin/.NET; logic in `CadreAndroid.dll` |
| Servers (dead) | `pictureshare.mementosmartframe.com`, `builds.mementosmartframe.com` |

#### eMMC partition table

From the kernel log:

| # | Name | Offset | Size |
|---|---|---|---|
| p1 | bootloader | 0x000000000 | 4 MB |
| p2 | reserved | 0x002400000 | 64 MB (holds the eMMC key area at LBA 0x12020) |
| p3 | cache | 0x006c00000 | 256 MB |
| p4 | env | 0x017400000 | 8 MB |
| p5 | logo | 0x018400000 | 32 MB |
| p6 | recovery | 0x01ac00000 | 32 MB |
| p7 | misc | 0x01d400000 | 32 MB |
| p8 | boot | 0x01fc00000 | 32 MB |
| p9 | system | 0x022400000 | 1 GB |
| p10 | param | 0x062c00000 | 128 MB |
| p11 | cri_data | 0x06b400000 | 16 MB |
| p12 | data | 0x06cc00000 | ~12.9 GB |

Named nodes exist under `/dev/block/` (`/dev/block/system`, `/dev/block/boot`, ...).
Everything before `data` fits in the first **1740 MiB** of the chip.

#### Firmware update package

`Memento_25.zip`:

- A standard Android OTA (`META-INF/com/google/android/updater-script`), "signed by SignApk".
- The signing cert is `CN=Memento Electronics, O=Memento Electronics inc., L=Terrebonne, ST=Quebec`.
- `system/etc/security/otacerts.zip` and the recovery's `res/keys` contain **only that key**, so
  custom OTA packages cannot be installed. The recovery image was rebuilt from
  `recovery-from-boot.p` with `tools/research/imgpatch.py` to check this.
- The recovery key file uses the old mincrypt format (`{64,0x...,{...}}`, exponent 3).
- `updater-script` formats `/system`, writes `logo.img`, `boot.img` **and** `bootloader.img`.
  Flashing the 35" package on a 25" frame (or vice versa) is a bad idea.
- The frame app adds `--wipe_media` to the recovery command, so a USB update **erases the photos**.

#### Weak points that made this project possible

1. **Root serial console.** `init.rc` defines `service console /system/bin/sh` with
   `#disabled` and `#user shell` commented out, so the UART gives a root shell
   (`u:r:init_shell:s0`) on a production build. See [Serial console](#serial-console).
2. **Root boot hook on `/system`.** `service flash_recovery /system/etc/install-recovery.sh`
   (class main) runs as root at every boot, with no signature check on `/system`.
   See [Root over Wi-Fi](#root-over-wi-fi).
3. **Hidden USB commands** in the frame app, including Wi-Fi setup from a text file.
   See [Hidden USB commands of the stock app](#hidden-usb-commands-of-the-stock-app).

#### Boot branding

- `logo` partition: Amlogic `AML_RES` container with a 1920×1080 BMP named `bootup`
  (plus `upgrade_*` images). Shown by U-Boot.
- `/system/media/bootanimation.zip`: the standard Android boot animation.

#### Research tools

- `tools/research/ildump.py`: dumps IL from a .NET assembly with strings and call targets
  resolved (`pip install dnfile dncil`). Used on `Cadre.apk/assemblies/CadreAndroid.dll`.
- `tools/research/imgpatch.py`: applies an AOSP `IMGDIFF2` patch (rebuilds `recovery.img` from
  `boot.img` + `recovery-from-boot.p`). The hash differs from the original because of
  recompression, but the ramdisk contents are correct.

### Hidden USB commands of the stock app

The stock app (`com.adrenaline.cadre`) checks the **first partition of a USB key**
(`/storage/external_storage/sda1/`) **once, at boot** (`SplashActivity.USB_DriveCheck`).
Put the file at the root of a FAT32 key, plug it in, then power-cycle the frame.
These work only while the stock app runs; Rebirth keeps `WifiSetup.txt` only.

Found by disassembling `CadreAndroid.dll` (see `tools/research/ildump.py`).

| File on the key | Effect |
|---|---|
| `WifiSetup.txt` | Joins Wi-Fi. Line 1: SSID, line 2: password, optional line 3: frame name (default "Memento"). Each line is read whole, so spaces in the SSID are fine. |
| `WifiReset.txt` | Forgets the saved Wi-Fi |
| `NoWifi.txt` | Turns Wi-Fi off |
| `WifiHost.txt` | Makes the frame a hotspot. Two lines of the form `<word> <value>`: line 1 value = SSID, line 2 value = password (8+ chars) |
| `CopyUsbImages.txt` + `Photos/` folder | Copies every file in `Photos/` into the frame's image folder |
| `Backup.txt` / `Restore.txt` | Backs up / restores the frame to/from the key |
| `FactoryReset.txt` | Factory reset |
| `ToggleOrientation.txt` | Portrait/landscape (35" only) |
| `Update.txt` + `Memento_25.zip` (or `Memento_35.zip`) | Firmware update, picked by stored screen size. ⚠️ Wipes media. Owners report it needs a small (2 GB) key. |
| `Maintenance.txt` | 10 lines, line 5 `MeMento`, line 6 `Maintenance`; then loads `Memento_Setup.txt` |
| `TryAndBuy.txt` | Same 10-line format with `TryAndBuy` (store demo mode) |
| `RedBull_Illume.txt` | A customer-specific mode |

`WifiSetup.txt` is the easiest way to get a stock frame back on a new network.
The frame only supports **2.4 GHz WPA2**.

#### Where the stock app keeps things

From `Cadre.Utils` static constructor:

| Path | Contents |
|---|---|
| `/sdcard/Photos/` (`/storage/emulated/0/Photos/`, stored in `/data/media/0/`) | the photos shown on the frame |
| `/sdcard/` | app data such as `SetupData.json` (settings, Wi-Fi), `GUID.txt` |
| `/storage/external_storage/sda1/` | the USB key |

### What the stock frame does

Light sensor, buttons, sleep. Investigated read-only on the 25" frame (firmware v6.02) before
the Rebirth app took over, so it can do the same. Sources: the live frame over ADB, and the IL
of `CadreAndroid.dll` (`tools/research/ildump.py`). IL line numbers refer to that dump.

#### Stock behavior in short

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

#### This frame's settings

From its `SetupData.json`. The file is encrypted: AES-256-CBC, key and IV from PBKDF2-SHA1
with password `otnemeM`, salt `emarftramS` and 1000 rounds, text in UTF-16LE
(`Cadre.Utils.Decrypt`). Rebirth reads it once (`Config.java`). It also holds the Wi-Fi
password, so never commit a decrypted copy.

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

#### Light sensor chain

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

#### Brightness algorithm (25" frame)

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

#### Screen off and on

- **Darkness:** a reading of 0 counts as 1 until lux has been 0 for **120 s** without a break.
  Then the average reaches 0, the target becomes -255 and the backlight ramps off.
  The first light brings it back immediately.
- **Off threshold:** an optional user setting (0 to 10, default 0 = disabled) could turn the
  screen off below a higher lux level after 2 s.
- **Power off and away schedule:** from the phone app ("Power": false, or an away schedule
  of day codes 0 to 6 = Sunday to Saturday, 7 = weekend, 8 = weekdays, 9 = every day, with
  off and on hours). Default: no schedule. "Off" is always brightness -255, never Android sleep.
- While the screen is off, the slideshow pauses.

#### Buttons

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

#### Other things the stock app does while running

- Slideshow: one photo every **1800 s** (30 min) by default, in order, shuffle off.
- Night mode ("Evening" album) when enabled and dark: off by default.
- Contrast, exposure, saturation and temperature offsets (`SetCEST`) only when changed, not tied to lux.
- Wi-Fi watchdog that reboots the frame; 20 s beacon to the (dead) servers.
- USB key commands at boot ([Hidden USB commands of the stock app](#hidden-usb-commands-of-the-stock-app)).

#### How the stock app gets on screen

The only HOME app is `com.example.android.home` (an AOSP sample launcher). The stock app is
not a home screen: its `BOOT_COMPLETED` receiver starts `SplashActivity`, which opens
`MainActivity` on top of that launcher.

#### What this means for the Rebirth app

The Rebirth app has to drive the backlight itself while it is the home screen: read lux from
`image.player`, apply the same curve, set it through the Settings `BrightnessService`, and
turn the backlight off after 2 minutes of darkness. No change to the stock app or to `/system`
is needed for that. See [Brightness and the light sensor](#brightness-and-the-light-sensor).

### Inside the Rebirth app

The source is in `app/`. Libraries: [NanoHTTPD](https://github.com/NanoHttpd/nanohttpd)
(web server), [ZXing core](https://github.com/zxing/zxing) (QR code) and
[Conscrypt](https://github.com/google/conscrypt) (modern TLS for the updater).
`tools/make_logo.py` draws the logo. The web page listens on port 8080 (port 80 too once
`boot.sh` sets it up), and the app itself answers the name `memento-rebirth.local` on the
network (multicast DNS, `Mdns.java`).

#### The web page and the brand

The pages are `app/src/main/assets/index.html` (the app), `login.html` (access code) and
`setup.html` (Wi-Fi setup on the frame's hotspot): plain HTML, CSS and JavaScript, no build
step. `assets/ui/` holds the font and the icon, served at `/ui/` without the access code.

- **Logo:** four photo-album corner mounts (how prints were kept) holding a sun on the water
  (the rebirth). White and amber on lagoon teal for the icon; `tools/make_logo.py` draws the
  same shapes into `logo.png` for the frame's screen.
- **Color:** cool neutral grays so the photos carry the color; lagoon teal (`#0B7A75`, dark
  mode `#3CC2B6`) for everything you can act on; amber (`#F2A33A`) only for the sun and the
  "on the frame" marker. Light and dark follow the phone. Every text color passes WCAG AA.
- **Type:** [Manrope](https://manropefont.com) for everything (24 KB, SIL Open Font License),
  bundled so the page looks the same with no internet.
- All colors, sizes and radii are CSS variables at the top of `index.html`; the two small
  pages repeat the few they use. The frame's own screen uses the same colors (`MainActivity`).

![The Settings page](img/web-settings.jpg)

To work on the pages without the frame, `tools/webui_dev.py` answers like the frame from a
folder on the PC (uploads, deletes and rotations change that folder, so use a copy):

```
python tools/webui_dev.py C:\path\to\copy-of-photos     then open http://localhost:8080
```

`/__setup` there shows the hotspot page. `node tools/test_webui.js` checks every page in a real
browser (Playwright): gallery, viewer, skip, show on frame, delete, upload, settings, both
languages, Wi-Fi, access code, setup page, offline, phone layout and dark mode.

#### How big photos fit in 2 GB

The Android screen is 1920x1080 (the panel upscales to 4K). Each photo is decoded with the
largest power-of-two `inSampleSize` that still covers the screen, then scaled to fit and
rotated upright from its EXIF tag. At most two photos are in memory. Measured: about 28 MB.

#### Self-update from GitHub

The app asks `api.github.com` for the latest release once a day (and when you press
**Check now**). If its tag (`v1.1`) is newer, it downloads the `.apk` asset into its private
folder and checks the SHA-256 that GitHub publishes for it (or a `.apk.sha256` asset).

- **TLS:** Android 4.4's own TLS has no cipher suite GitHub still accepts (it needs SHA-256 or
  GCM suites, added in 4.4W), and 4.4 lacks the ISRG Root X1 and USERTrust ECC roots. The app
  bundles Conscrypt for TLS and the missing roots in `res/raw/github_roots.pem`. Tested from the
  frame against `api.github.com` and `release-assets.githubusercontent.com`.
- **Installing** needs root: the loop in `tools/boot.sh` installs `files/update.apk` with
  `pm install -r` and restarts the app if it was running. Android refuses an APK that is not
  signed with the same key as the installed app: every build uses the shared key below.
- If GitHub changes its certificates and the check fails, `adb install` still works.

**While an update installs**, the frame's screen says "Updating to version 2.9" (it restarts by
itself within a minute, photos and settings kept), then "Updated to version 2.9" after the
restart; an open web page shows the same notice and reloads itself into the new version.

#### Releases and the shared signing key

Every build of this repo, on any PC or on GitHub, is signed with one key that is **in the repo
on purpose**: `app/memento-rebirth.keystore`, password `memento-rebirth`. So anyone's build
installs as an update of any frame, and there is no key to keep secret, back up or lose.

The key is not what protects the frames. A frame only downloads updates from this repo's GitHub
releases and checks them against the SHA-256 published there; with the key alone, someone could
only install an app on a frame they already control over adb. What matters is who can publish
releases on the GitHub repo. A fork that publishes its own releases changes `Updater.LATEST` to
its repo.

To publish a release:

1. Raise `versionCode` and `versionName` in `app/build.gradle` (for example `2.2`), and merge.
2. Push the tag: `git tag v2.2` then `git push origin v2.2`.

`.github/workflows/release.yml` then builds the app and runs the checks, builds `su` for the
frame, and publishes the release with `memento-rebirth-2.2.apk`, its `.sha256`, `su` and
`boot.sh` (the files `tools/setup.ps1` downloads). Frames install it within a day, or at once
with **Check now** in **Settings**.

A frame running a build signed with another key (an older debug build) needs one
`adb uninstall` first, which resets the app's settings, not the photos. To keep the settings,
copy `/data/data/org.mementorebirth.frame/shared_prefs/rebirth.xml` aside as root before and
back after (owner: the app's new user), with the app stopped.

#### The boot hook

`/system/etc/rebirth/boot.sh` (from `tools/boot.sh`) runs as root at every boot. Besides
starting the `su` daemon, it sets `net.hostname` to `memento-rebirth` before Wi-Fi connects
(the router then resolves that name) and redirects port 80 to 8080 with `iptables`, then sets
`rebirth.port80=1` so the splash drops the `:8080`. Both were tested live on the frame. It also
runs the update install loop described in [Self-update from GitHub](#self-update-from-github).

### Roadmap

Still to do:

- **Privileged system app.** Installing Rebirth in `/system/priv-app` may be what lets the app
  write to USB keys (untested: no key tried yet). Updates don't need it: `boot.sh` installs them.
- **No remote access.** Frames update themselves from GitHub releases; there is no tunnel, and
  port 5555 must never be forwarded (ADB is unencrypted and gives a shell).
- **TLS gotcha** for anything new over HTTPS: Android 4.4 doesn't trust Let's Encrypt's current
  root, and TLS 1.2 is off by default for apps on API 19. Bundle the server's CA in the app and
  enable TLS 1.2 explicitly.
- **Branding:**
  1. Boot animation: replace `/system/media/bootanimation.zip` (zero risk).
  2. U-Boot splash: repack the `bootup` BMP inside the `logo` partition's `AML_RES` container
     (raw partition write; do it last, with the backup at hand).
- **Frame buttons:** confirm there are none, or log their keycodes ([Buttons](#buttons)).
- Photo luminance correction (the stock app dims bright photos slightly), per-band brightness offsets.
- ZIP downloads over 4 GB (no Zip64 on Android 4.4).
