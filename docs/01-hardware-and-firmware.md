# 1. Hardware and firmware

## Hardware (25" model M25A012)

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
| Ports | USB 3.0 (blue, `CONU3`), USB 2.0 (`CONU1`), **DEBUG** UART (`CONV1`, see doc 3) |
| Other headers | JTAG (TDI/TDO/TCK/TMS/GND/3V3), I²C (3V3/SCL/SDA/GND, ambient light sensor at `0x29` on bus 2) |
| Unpopulated | HDMI, RJ45, AV, coax footprints (the board is shared with TVs) |

The light sensor polls I²C `0x29` every second. If its cable is unplugged the kernel log fills
with `aml_i2c_xfer error ret = -5`, which is harmless.

## Software

| | |
|---|---|
| Android | 4.4.2 `KOT49H`, build `20170727` (Memento firmware v6.02) |
| Kernel | 3.10.33, `console=ttyS0,115200n8` |
| Device | `n301`, `ro.board.platform=meson8`, `ro.hardware=amlogic` |
| Build | `user` with tag `test-keys`, **but** signed with Memento's own keys, not AOSP test keys |
| SELinux | Enforcing |
| Frame app | `com.adrenaline.cadre` (`/system/app/Cadre.apk`), Xamarin/.NET; logic in `CadreAndroid.dll` |
| Servers (dead) | `pictureshare.mementosmartframe.com`, `builds.mementosmartframe.com` |

## eMMC partition table (from the kernel log)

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

## Firmware update package (`Memento_25.zip`)

- A standard Android OTA (`META-INF/com/google/android/updater-script`), "signed by SignApk".
- The signing cert is `CN=Memento Electronics, O=Memento Electronics inc., L=Terrebonne, ST=Quebec`.
- `system/etc/security/otacerts.zip` and the recovery's `res/keys` contain **only that key**, so
  custom OTA packages cannot be installed. The recovery image was rebuilt from
  `recovery-from-boot.p` with `tools/research/imgpatch.py` to check this.
- The recovery key file uses the old mincrypt format (`{64,0x...,{...}}`, exponent 3).
- `updater-script` formats `/system`, writes `logo.img`, `boot.img` **and** `bootloader.img`.
  Flashing the 35" package on a 25" frame (or vice versa) is a bad idea.
- The frame app adds `--wipe_media` to the recovery command, so a USB update **erases the photos**.

## Weak points that made this project possible

1. **Root serial console.** `init.rc` defines `service console /system/bin/sh` with
   `#disabled` and `#user shell` commented out, so the UART gives a root shell
   (`u:r:init_shell:s0`) on a production build. See doc 3.
2. **Root boot hook on `/system`.** `service flash_recovery /system/etc/install-recovery.sh`
   (class main) runs as root at every boot, with no signature check on `/system`. See doc 5.
3. **Hidden USB commands** in the frame app, including Wi-Fi setup from a text file. See doc 2.

## Boot branding

- `logo` partition: Amlogic `AML_RES` container with a 1920×1080 BMP named `bootup`
  (plus `upgrade_*` images). Shown by U-Boot.
- `/system/media/bootanimation.zip`: the standard Android boot animation.

## Research tools

- `tools/research/ildump.py`: dumps IL from a .NET assembly with strings and call targets
  resolved (`pip install dnfile dncil`). Used on `Cadre.apk/assemblies/CadreAndroid.dll`.
- `tools/research/imgpatch.py`: applies an AOSP `IMGDIFF2` patch (rebuilds `recovery.img` from
  `boot.img` + `recovery-from-boot.p`). The hash differs from the original because of
  recompression, but the ramdisk contents are correct.
