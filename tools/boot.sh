#!/system/bin/sh
# Memento Rebirth boot hook. Runs as root (full capabilities) at every boot,
# called from the end of /system/etc/install-recovery.sh.
echo 1 > /proc/sys/kernel/printk
/system/xbin/su --daemon

# Network name: the router then knows the frame as "memento-rebirth".
# Set before Wi-Fi connects; Android only picks a name of its own when this one is empty.
setprop net.hostname memento-rebirth

# http://memento-rebirth with no port: the app listens on 8080, and only root can use port 80.
iptables -t nat -I PREROUTING -i wlan0 -p tcp --dport 80 -j REDIRECT --to-ports 8080 && setprop rebirth.port80 1

# Phones on the frame's own hotspot (192.168.43.x): every name and every web address lead to the
# app (CaptiveDns), so a phone that joins opens the Wi-Fi setup page by itself; HTTPS gets a
# quick refusal (nothing on 8443) instead of a long wait (GUIDE.md, The frame's own hotspot).
iptables -t nat -I PREROUTING -s 192.168.43.0/24 -p udp --dport 53 -j REDIRECT --to-ports 8053
iptables -t nat -I PREROUTING -s 192.168.43.0/24 -p tcp --dport 80 -j REDIRECT --to-ports 8080
iptables -t nat -I PREROUTING -s 192.168.43.0/24 -p tcp --dport 443 -j REDIRECT --to-ports 8443

# Self-update: install the APK the Rebirth app downloaded from GitHub and checked (GUIDE.md, Self-update from GitHub).
# Only the app itself (or root) can write in its private folder, and Android refuses an
# APK that is not signed with the installed app's key.
/system/xbin/busybox setsid /system/bin/sh -c '
U=/data/data/org.mementorebirth.frame/files/update.apk
while true; do
  sleep 60
  [ -f $U ] || continue
  running=$(/system/xbin/busybox pidof org.mementorebirth.frame)
  if pm install -r $U; then
    rm -f $U
    [ -n "$running" ] && am start -n org.mementorebirth.frame/.MainActivity
  else
    mv -f $U $U.failed
  fi
done' > /dev/null 2>&1 &
