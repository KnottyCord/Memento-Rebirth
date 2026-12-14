# Rebuild recovery.img from boot.img + recovery-from-boot.p (AOSP IMGDIFF2), like applypatch -b.
# usage: python3 -I imgpatch.py boot.img recovery-from-boot.p recovery-resource.dat out.img
import sys, struct, zlib, bz2, numpy as np

def bspatch(old, p):
    assert p[:8] == b'BSDIFF40', p[:8]
    clen, dlen, newsize = struct.unpack('<qqq', p[8:32])
    def stream(off):
        d = bz2.BZ2Decompressor(); out = d.decompress(p[off:]); return out
    ctrl = stream(32); diff = stream(32 + clen); extra = stream(32 + clen + dlen)
    off8 = lambda b: (struct.unpack('<Q', b)[0] & ~(1 << 63)) * (-1 if b[7] & 0x80 else 1)
    new = np.zeros(newsize, np.uint8); oldn = np.frombuffer(old, np.uint8)
    oldpos = newpos = ci = di = ei = 0
    while newpos < newsize:
        x, y, z = (off8(ctrl[ci + 8 * k: ci + 8 * k + 8]) for k in range(3)); ci += 24
        d = np.frombuffer(diff, np.uint8, x, di); di += x
        o = np.zeros(x, np.uint8); lo, hi = max(oldpos, 0), min(oldpos + x, len(oldn))
        if hi > lo: o[lo - oldpos:hi - oldpos] = oldn[lo:hi]
        new[newpos:newpos + x] = o + d; newpos += x; oldpos += x
        new[newpos:newpos + y] = np.frombuffer(extra, np.uint8, y, ei); ei += y; newpos += y
        oldpos += z
    return new.tobytes()

src, patch, bonus = (open(f, 'rb').read() for f in sys.argv[1:4])
assert patch[:8] == b'IMGDIFF2'
n, = struct.unpack('<i', patch[8:12]); pos = 12; out = bytearray()
for i in range(n):
    t, = struct.unpack('<i', patch[pos:pos + 4]); pos += 4
    if t == 0:  # normal
        s, l, po = struct.unpack('<qqq', patch[pos:pos + 24]); pos += 24
        out += bspatch(src[s:s + l], patch[po:])
    elif t == 2:  # deflate
        s, l, po, exp, tgt = struct.unpack('<qqqqq', patch[pos:pos + 40]); pos += 40
        lvl, meth, wb, ml, strat = struct.unpack('<5i', patch[pos:pos + 20]); pos += 20
        e = zlib.decompressobj(-15).decompress(src[s:s + l])
        if i == 1: e += bonus  # ponytail: AOSP appends bonus data to chunk 1 only
        assert len(e) == exp, (len(e), exp)
        t_un = bspatch(e, patch[po:]); assert len(t_un) == tgt
        c = zlib.compressobj(lvl, meth, wb, ml, strat); out += c.compress(t_un) + c.flush()
    elif t == 3:  # raw
        l, = struct.unpack('<i', patch[pos:pos + 4]); pos += 4
        out += patch[pos:pos + l]; pos += l
    else: raise SystemExit(f'chunk type {t}')
open(sys.argv[4], 'wb').write(out)
print(len(out))
