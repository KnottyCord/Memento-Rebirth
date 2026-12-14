#!/system/bin/sh
# Memento Rebirth boot hook. Runs as root (full capabilities) at every boot,
# called from the end of /system/etc/install-recovery.sh.
echo 1 > /proc/sys/kernel/printk
/system/xbin/su --daemon
