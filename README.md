# Memento Rebirth

**Bring your Memento Smart Frame back to life.** Memento Electronics shut down its servers, and
with them the only way to get photos onto these beautiful 4K frames. Memento Rebirth replaces the
frame's app with one that needs no cloud, no account and no company: you manage the frame from
any phone or computer on your Wi-Fi, and it updates itself from this project.

![The frame's web page: the photo now on the frame, and the library](docs/img/web-photos.jpg)

> **Unofficial and free** for personal use. Not affiliated with or endorsed by Memento
> Electronics. The setup makes a full backup of your frame first, and every change is
> reversible.

## What it does

- **Your photos, as before:** the slideshow of the photos already on the frame, with the
  brightness following the room through the light sensor, like the original.
- **A web page on your phone or computer** at `http://memento-rebirth.local` (or scan the code
  the frame shows when it starts): add, rotate, skip, delete and download photos, one, several
  or all at once.
- **Albums, with seasons:** group photos (a photo can be in several albums), show only some on
  the frame, or let an Autumn album take over every autumn and a Christmas one in December.
- **Live photos:** Samsung, Google and iPhone photos with a few seconds of movement play it once,
  then stay still.
- **Clock and weather:** a digital or analog clock, the weather and the forecast, and rain or snow
  falling over the photos while it rains or snows outside. All optional, small and subtle.
- **Wi-Fi without a fuss:** change the frame's Wi-Fi from the page; if it ever finds no Wi-Fi, it
  makes its own and your phone opens the setup page by itself.
- **USB keys:** photos on a key join the slideshow; copy or move every photo to a key.
- **Updates by itself**, with a notice on the frame and the page while it restarts.
- **English and French**, on the page and on the frame's own screen.

<table><tr>
<td><img src="docs/img/web-phone.jpg" width="190" alt="Photos page on a phone"></td>
<td><img src="docs/img/web-viewer.jpg" width="190" alt="A photo opened, with Show on frame"></td>
<td><img src="docs/img/web-select.jpg" width="190" alt="Several photos selected, ready for an album"></td>
<td><img src="docs/img/web-clock-weather.jpg" width="190" alt="Clock and weather settings"></td>
</tr></table>

![Albums: Autumn is in season, so the frame shows only it](docs/img/web-albums.jpg)

How to use every feature: [Using the frame](docs/GUIDE.md#using-the-frame) (start with the
[Quick tour](docs/GUIDE.md#quick-tour)).

## Which frames

| Frame | Status |
|---|---|
| 25" (model M25A012, firmware 6.02) | **Works**: built and tested on it every day |
| 35" | **Expected to work**: as far as we know it has the same board and Android, and the setup reads the frame's own layout instead of assuming the 25" one. Nobody has tried yet: please [open an issue](https://github.com/KnottyCord/Memento-Rebirth/issues) with how it went (photos of the board help). A 35" hung in portrait would need the slideshow turned: not done yet. |

Only lost your Wi-Fi, and the original app still works for you? No tools needed: see the
[quick fix](docs/GUIDE.md#quick-fix-for-a-stock-frame) (a text file on a USB key).

## What you need

- **A 3.3 V serial adapter**, plugged in once, for about half an hour:
  - simplest: the [Adafruit USB to TTL Serial Cable](https://www.adafruit.com/product/954)
    (about 10 USD): black to GND, white to the frame's TX, green to the frame's RX,
    **red not connected** (the frame powers itself);
  - also fine: an FTDI adapter with its voltage jumper on **3.3 V** (for example the
    DSD TECH SH-U09C2), any **ESP32** board (`tools/esp32s3_uart_bridge`), a 3.3 V Arduino
    (Nano 33, Zero, Due, MKR) or a Raspberry Pi;
  - **never a 5 V board** (classic Arduino Uno, Nano or Mega, cheap "CH340" adapters): it can
    damage the frame's port.
- **A FAT32 USB key** with 4 GB free (for the backup).
- **A Windows PC** on the same Wi-Fi as the frame.
- **A screwdriver** to open the back of the frame.

## Install

1. Download this project (**Code**, **Download ZIP**, then unzip it).
2. In PowerShell, in that folder, check the PC is ready (nothing changes on the frame):

   ```powershell
   powershell -ExecutionPolicy Bypass -File tools\setup.ps1 -Check
   ```

3. Run the setup and follow it, in English or French:

   ```powershell
   powershell -ExecutionPolicy Bypass -File tools\setup.ps1
   ```

It asks for your Wi-Fi, prepares the USB key, then asks you to open the frame and connect the
adapter to the small **DEBUG** connector. With the cable it makes a **full backup** of the frame
(checked on your PC, never overwritten) and turns on access over Wi-Fi. Then the cable comes off,
the frame closes, and the rest happens over Wi-Fi: it installs the app and opens the frame's
page. Every step, and how to do it by hand, is in the [guide](docs/GUIDE.md#automatic-setup).

**Updates** then arrive by themselves within a day of each [release](https://github.com/KnottyCord/Memento-Rebirth/releases)
(or at once with **Settings**, **Updates**, **Check now**).

**Undo:** the original app is only switched off, never deleted
([go back to the stock app](docs/GUIDE.md#go-back-to-the-stock-app)), and the backup restores
everything else.

## Good to know

- **Never install Memento's own firmware update** (`Memento_25.zip` / `Memento_35.zip`): it
  rewrites the bootloader and erases the photos.
- The frame's Wi-Fi is **2.4 GHz** only.
- The page is `http`, not `https`: a frame on a home network can't get a certificate phones
  trust. Browsers show "Not secure"; the page itself never leaves your home network.
- **Access code:** anyone on your Wi-Fi can open the page; turn on **Require an access code**
  in **Settings** if guests use your Wi-Fi.

## Documentation

Everything is in one guide, **[docs/GUIDE.md](docs/GUIDE.md)**:

- [Using the frame](docs/GUIDE.md#using-the-frame): every feature, with screenshots
- [What you need](docs/GUIDE.md#what-you-need) and [Automatic setup](docs/GUIDE.md#automatic-setup) (or [Manual setup](docs/GUIDE.md#manual-setup))
- [Troubleshooting and undo](docs/GUIDE.md#troubleshooting-and-undo)
- [How it works](docs/GUIDE.md#how-it-works): the hardware, the firmware, how the original
  app worked, and the Rebirth app inside

## For developers

```
app/                           the Android app (Java, API 19, Gradle; GUIDE.md, "Build the app")
app/memento-rebirth.keystore   the shared signing key, public on purpose (any build updates any frame)
.github/workflows/release.yml  builds and publishes a release when a tag v<version> is pushed
docs/GUIDE.md, docs/img/       the guide and its pictures
tools/setup.ps1                automatic setup from a Windows PC; tools/test_setup.ps1 checks it
tools/boot.sh                  boot hook (root daemon, network name, port 80, hotspot rules, updates)
tools/su.c, tools/test_su.sh   su with a root daemon, and its check
tools/webui_dev.py             serves the web pages from a PC photo folder, no frame needed
tools/test_webui.js            browser check of every web page (Playwright)
tools/make_frame_adbkey.py     converts an ADB key to the frame's 1036-byte format
tools/esp32s3_uart_bridge/     ESP32-S3 sketch used as a 3.3 V serial adapter
tools/research/                firmware analysis helpers (.NET IL dump, IMGDIFF2 patcher)
firmware/                      where to find the stock firmware (not redistributed)
```

Releases: raise the version in `app/build.gradle`, merge, push a tag `v<version>`; GitHub builds,
checks and publishes it, and frames install it by themselves
([Releases and the shared signing key](docs/GUIDE.md#releases-and-the-shared-signing-key)).

Security: never share a **private** ADB key (it gives root on any frame that trusts it), never
expose port 5555 to the internet, and the app's signing key in the repo is public on purpose:
what protects frames is who can publish releases here.

### Status

Done on a 25" frame (model M25A012, firmware v6.02):

- [x] Hardware and firmware analyzed, stock behavior documented (light sensor, backlight, no buttons)
- [x] Hidden USB commands of the stock app documented, including Wi-Fi setup from a text file
- [x] Root shell on the serial port, full verified backup, root over Wi-Fi surviving reboots
- [x] The Rebirth app as the home screen: slideshow, light sensor like the original, web page, EN/FR
- [x] Wi-Fi settings and a setup hotspot that opens its page by itself on the phone
- [x] Albums with seasons, live photos, clock, weather, forecast, rain and snow
- [x] USB keys: photos, copy and move
- [x] Updates built by GitHub from a tag and installed by the frames themselves, with a notice
- [x] Automatic setup script, checked without a frame by `tools/test_setup.ps1`
- [ ] Tried on a 35" frame
- [ ] Portrait orientation (35")
- [ ] Boot animation and logo

## Credits

Research and build by Shawn Mercier, with help from Claude.
Weather data by [Open-Meteo.com](https://open-meteo.com) (CC BY 4.0); weather icons
[Meteocons](https://github.com/basmilius/weather-icons) by Bas Milius (MIT).
Sample photos in the screenshots from [Unsplash](https://unsplash.com) via
[Lorem Picsum](https://picsum.photos) (Unsplash license).
Firmware v6.02 was preserved by owners on the
[FredMiranda forum](https://www.fredmiranda.com/forum/topic/1636818) and early teardown notes
came from the [Openframe community](https://openframe.discourse.group/t/anyone-here-ever-hack-a-memento-smart-frame/72).

## License

[PolyForm Noncommercial 1.0.0](LICENSE): anyone can use, change and share this for any
noncommercial purpose, as long as every copy keeps the `Required Notice` line (the credit to
this project). Selling it, or using it in a commercial product or service, is not allowed.
The stock Memento firmware is not part of this project and is not covered by this license.
