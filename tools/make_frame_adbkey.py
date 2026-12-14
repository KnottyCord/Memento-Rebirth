#!/usr/bin/env python3
"""Convert an ADB private key into the public-key format the Memento frame's adbd accepts.

The frame's adbd (Amlogic build of KitKat) was compiled against a mincrypt with RSANUMWORDS=128,
so it only accepts a 1036-byte key blob: len=64, n0inv, n[128], rr[128], exponent.
Standard adb_keys (524 bytes) are rejected with "Invalid base64 data ret=524".

Tested with an exponent-3 key. Create one first (OpenSSL ships with Git for Windows):
    openssl genrsa -3 -traditional -out adbkey 2048
    adb pubkey adbkey > adbkey.pub          # optional, for the PC side

Usage:
    python make_frame_adbkey.py adbkey [comment]   ->  writes adb_keys_frame
Then copy adb_keys_frame to /data/misc/adb/adb_keys on the frame (see docs/GUIDE.md, Root over Wi-Fi).
"""
import base64
import re
import struct
import subprocess
import sys


def frame_key_blob(n: int, e: int) -> bytes:
    assert n.bit_length() == 2048, "the frame only accepts 2048-bit keys (len == 64 words)"
    n0inv = (-pow(n, -1, 2**32)) % 2**32
    rr = pow(2, 4096, n)
    blob = (struct.pack("<II", 64, n0inv) + n.to_bytes(512, "little")
            + rr.to_bytes(512, "little") + struct.pack("<I", e))
    assert len(blob) == 1036
    return blob


def read_key(path: str):
    out = subprocess.run(["openssl", "rsa", "-in", path, "-noout", "-text"],
                         capture_output=True, text=True, check=True).stdout
    hexmod = re.search(r"modulus:\n((?:\s+[0-9a-f:]+\n)+)", out).group(1)
    n = int("".join(hexmod.split()).replace(":", ""), 16)
    e = int(re.search(r"publicExponent: (\d+)", out).group(1))
    return n, e


def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    n, e = read_key(sys.argv[1])
    if e != 3:
        print(f"warning: exponent is {e}; only exponent 3 has been tested on the frame", file=sys.stderr)
    comment = sys.argv[2] if len(sys.argv) > 2 else "memento-rebirth"
    with open("adb_keys_frame", "w", newline="\n") as f:
        f.write(base64.b64encode(frame_key_blob(n, e)).decode() + " " + comment + "\n")
    print("wrote adb_keys_frame")


if __name__ == "__main__":
    main()
