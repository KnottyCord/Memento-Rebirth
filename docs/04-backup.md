# 4. Full backup (do this before changing anything)

From the serial root shell, with a FAT32 USB key plugged in (it mounts at
`/storage/external_storage/sda1`; check with `ls /storage/external_storage/` and `df`).
Paste **one line at a time**.

```
am force-stop com.adrenaline.cadre
U=/storage/external_storage/sda1/memento_backup
mkdir -p $U
dd if=/dev/block/mmcblk0 of=$U/emmc_head_1740M.img bs=1048576 count=1740
dd if=/dev/block/mmcblk0boot0 of=$U/boot0.img
dd if=/dev/block/mmcblk0boot1 of=$U/boot1.img
dd if=/dev/block/data bs=1048576 | /system/xbin/busybox gzip -1 | /system/xbin/busybox split -b 1900m - $U/data.img.gz.part_
/system/xbin/busybox md5sum $U/* > $U/md5.txt
sync; ls -l $U
```

| File | Contents | Size on our frame |
|---|---|---|
| `emmc_head_1740M.img` | everything before `data`: bootloader, reserved (device keys), cache, env, logo, recovery, misc, boot, system, param, cri_data | 1,824,522,240 bytes (~100 s) |
| `boot0.img`, `boot1.img` | eMMC boot areas | 4 MB each |
| `data.img.gz.part_*` | the whole `data` partition (photos, settings), gzipped | 1.24 GB (~15 min); ext4 discard makes free space compress to almost nothing |

## Gotchas

- **The busybox here uses 32-bit file sizes.** `split -b 3900m` overflows and writes 0 bytes
  (`split: short write`), and piping `tar` into it aborts. Keep chunks under 2 GiB (`1900m`).
- `busybox tar` of `/data` aborted for us; the raw `dd` of the partition is simpler and complete.

## Verify on the PC

Copy `memento_backup` off the key, then in PowerShell, inside the folder:

```powershell
Get-Content md5.txt | % { $h,$f = $_ -split '\s+',2; $n = Split-Path $f -Leaf; if ($n -ne 'md5.txt') { "{0}  {1}" -f ((Get-FileHash $n -Algorithm MD5).Hash -eq $h), $n } }
```

Every line must say `True` (`md5.txt` hashed itself while being written, so it's skipped).
Keep two copies.

## Restore (untested so far)

Restore only the partition you broke, cut out of the head image by its offset from the table in
doc 1. For example `boot` (offset 0x1fc00000 = 508 MiB, size 32 MiB):

```
dd if=$U/emmc_head_1740M.img of=/dev/block/boot bs=1048576 skip=508 count=32
```

Rewriting `system` or `data` while Android is running from them is risky; stop the frame app
first and expect to reboot right after. `data` comes back with
`cat $U/data.img.gz.part_* | busybox gunzip | dd of=/dev/block/data bs=1048576`.
To browse the photos instead, join the parts, gunzip, and mount the ext4 image on Linux/WSL.
