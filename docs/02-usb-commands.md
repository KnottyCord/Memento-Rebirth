# 2. Hidden USB commands (stock Memento app)

The stock app (`com.adrenaline.cadre`) checks the **first partition of a USB key**
(`/storage/external_storage/sda1/`) **once, at boot** (`SplashActivity.USB_DriveCheck`).
Put the file at the root of a FAT32 key, plug it in, then power-cycle the frame.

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

## Where the stock app keeps things

From `Cadre.Utils` static constructor:

| Path | Contents |
|---|---|
| `/sdcard/Photos/` (`/storage/emulated/0/Photos/`, stored in `/data/media/0/`) | the photos shown on the frame |
| `/sdcard/` | app data such as `SetupData.json` (settings, Wi-Fi), `GUID.txt` |
| `/storage/external_storage/sda1/` | the USB key |
