# 5. Root over Wi-Fi (so the serial cable is never needed again)

End result: `adb connect <frame-ip>:5555` from your PC, then `adb shell su -c ...` as full root.

## Why it isn't just "turn on ADB"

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

## 1. Make your ADB key (PC)

```powershell
winget install Google.PlatformTools        # from a NON-admin PowerShell
openssl genrsa -3 -traditional -out adbkey 2048
python tools\make_frame_adbkey.py adbkey   # writes adb_keys_frame
```

Put `adbkey` (private, never share it) in `C:\Users\<you>\.android\`, run `adb kill-server`,
and copy `adb_keys_frame` to the USB key.

## 2. Build su (Linux/WSL)

```bash
sudo apt install gcc-arm-linux-gnueabi
arm-linux-gnueabi-gcc -static -Os -march=armv7-a -o su tools/su.c && arm-linux-gnueabi-strip su
sh tools/test_su.sh      # host self-check of the daemon logic
```

Copy `su` and `tools/boot.sh` to the USB key.

## 3. Install (serial root shell, one line at a time)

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

Get the frame on Wi-Fi with `WifiSetup.txt` (doc 2) and find its IP: `netcfg | grep wlan0`.

## 4. Test from the PC

```powershell
adb connect 192.168.1.51:5555
adb shell su -c id                          # uid=0(root) ... context=u:r:init_shell:s0
adb shell su -c grep CapEff /proc/self/status   # CapEff: 0000001fffffffff
adb shell "su -c 'dmesg | tail -3'"         # outer quotes needed for pipes
adb reboot                                  # wait ~90 s, reconnect, repeat the CapEff check
```

If `CapEff` is full after a reboot, the boot hook works: unplug the serial cable.

## Notes

- KitKat's `adb shell` flattens arguments: `adb shell su -c "a b"` arrives as `su -c a b`.
  `su` joins everything after `-c`, but pipes and redirects need outer quotes.
- `/system/etc/rebirth/boot.sh` is where anything that must run at boot goes
  (it's called at the end of `install-recovery.sh`).
- To debug ADB auth: `setprop persist.adb.trace_mask 0xffff; setprop ctl.restart adbd`, then read
  `/data/adb/adb-*.txt` (create `/data/adb` first). Turn it off again afterwards.
