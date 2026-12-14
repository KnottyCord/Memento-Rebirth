#!/bin/sh
# Host self-check for su.c (x86 build, SH swapped to /bin/sh). Fails loudly if the daemon path breaks.
set -e
cd "$(dirname "$0")"  # run from tools/
sed -e 's#"/system/bin/sh"#"/bin/sh"#' -e 's#/system/xbin"#/system/xbin:/bin:/usr/bin"#' su.c > /tmp/su_host.c
gcc -O2 -o /tmp/su_host /tmp/su_host.c
pkill -f "su_host --daemon" 2>/dev/null || true
/tmp/su_host --daemon
sleep 0.3
out=$(/tmp/su_host -c echo hello world)
[ "$out" = "hello world" ] || { echo "FAIL output: $out"; exit 1; }
set +e; /tmp/su_host -c 'exit 7'; rc=$?; set -e
[ $rc -eq 7 ] || { echo "FAIL exit code $rc"; exit 1; }
echo "piped" | /tmp/su_host -c cat | grep -q piped || { echo "FAIL stdin"; exit 1; }
/tmp/su_host --daemon 2>/dev/null && { echo "FAIL second daemon started"; exit 1; } || true
pkill -f "su_host --daemon"
echo "all su checks passed"
