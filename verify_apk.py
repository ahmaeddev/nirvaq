#!/usr/bin/env python3
"""Fail the build when a class the app needs is not actually inside the dex.

D8 will happily dex a library whose supertype never made it into the dependency
closure, and you only find out on the device:

    java.lang.NoClassDefFoundError: Failed resolution of:
        Landroidx/activity/ComponentActivity$2;
    Caused by: java.lang.ClassNotFoundException: androidx.activity.ComponentActivity$2

That is how the 1.0.0 APK shipped broken twice: the resolver kept
lifecycle-common at 2.0.0 while androidx.activity:1.8.0 needs 2.6.2, so the
interface ComponentActivity$2 implements was simply absent.

Usage: verify_apk.py <apk> [required.class.Name ...]
"""
import struct, sys, zipfile

# namespaces that actually load at runtime; build-only jars (checkstyle, antlr,
# ecj, r8) are dexed into the APK too and must not be judged as app code
AUDIT = ("Landroidx/", "Lcom/google/android/", "Landroid/support/", "Lcom/ahmaeddev/", "Lshizuku/")
PLATFORM = ("Landroid/", "Ljava/", "Ljavax/", "Ldalvik/", "Lorg/w3c/", "Lorg/xml/",
            "Lorg/json/", "Lsun/", "Lorg/apache/harmony/")

def uleb(b, o):
    r = s = 0
    while True:
        x = b[o]; o += 1; r |= (x & 0x7f) << s
        if not x & 0x80: return r, o
        s += 7

class Dex:
    def __init__(self, b):
        self.b = b
        (ssz, self.soff) = struct.unpack_from('<II', b, 0x38)
        (tsz, self.toff) = struct.unpack_from('<II', b, 0x40)
        (self.csz, self.coff) = struct.unpack_from('<II', b, 0x60)
        if not (ssz and self.toff and self.csz and self.coff):
            raise ValueError("not a dex")

    def sdata(self, i):
        off = struct.unpack_from('<I', self.b, self.soff + 4 * i)[0]
        ln, o = uleb(self.b, off)
        return self.b[o:o + ln].decode('utf-8', 'replace')

    def tdesc(self, i):
        if i == 0xffffffff: return None
        return self.sdata(struct.unpack_from('<I', self.b, self.toff + 4 * i)[0])

    def defs(self):
        out = {}
        for i in range(self.csz):
            o = self.coff + 32 * i
            cls = self.tdesc(struct.unpack_from('<I', self.b, o)[0])
            sup = self.tdesc(struct.unpack_from('<I', self.b, o + 8)[0])
            ifc_off = struct.unpack_from('<I', self.b, o + 12)[0]
            ifs = []
            if ifc_off:
                n = struct.unpack_from('<I', self.b, ifc_off)[0]
                # a type_list entry is a ushort type index, not a uint
                for k in range(n):
                    ifs.append(self.tdesc(struct.unpack_from('<H', self.b, ifc_off + 4 + 2 * k)[0]))
            out[cls] = (sup, ifs)
        return out

def main():
    apk = sys.argv[1]
    required = sys.argv[2:]
    per, union = {}, {}
    with zipfile.ZipFile(apk) as z:
        names = sorted([n for n in z.namelist() if n.startswith('classes') and n.endswith('.dex')],
                       key=lambda s: (len(s), s))
        for n in names:
            d = Dex(z.read(n)).defs()
            per[n] = d
            for k, v in d.items(): union.setdefault(k, (v, n))
    print("%s: %d dex, %d classes defined" % (apk, len(per), len(union)))

    ok = True
    for r in required:
        if r in union: print("  OK      %s   (defined in %s)" % (r, union[r][1]))
        else:          print("  MISSING %s" % r); ok = False

    bad = []
    for cls, ((sup, ifs), _) in union.items():
        if not cls.startswith(AUDIT): continue
        for kind, t in (("superclass", sup),) + tuple(("interface", i) for i in ifs):
            if t and t not in union and not t.startswith(PLATFORM) and t.startswith(AUDIT):
                bad.append((cls, kind, t))
    print("\nclosure audit over %s" % ", ".join(AUDIT))
    if bad:
        ok = False
        for cls, kind, t in bad[:40]: print("  MISSING %s  (%s of %s)" % (t, kind, cls))
        if len(bad) > 40: print("  ... %d total" % len(bad))
    else:
        print("  complete: every superclass/interface is present in the dex")
    print("\nVERIFY: %s" % ("PASS" if ok else "FAIL"))
    sys.exit(0 if ok else 1)

main()
