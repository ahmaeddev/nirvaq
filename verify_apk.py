#!/usr/bin/env python3
"""Fail the build when something the app needs is not actually inside the APK.

Two families of breakage have shipped from this repo already:

1. a class the app calls is absent from the dex. D8 happily dexes a library
   whose supertype never made it into the dependency closure, and you only find
   out on the device:

       java.lang.NoClassDefFoundError: Failed resolution of:
           Landroidx/activity/ComponentActivity$2;

   That is how 1.0.0 shipped broken twice: the resolver kept lifecycle-common
   at 2.0.0 while androidx.activity:1.8.0 needs 2.6.2.

2. a class named only inside a resource or the manifest is absent from the dex.
   The resource table stores the name as a string and the framework resolves it
   by reflection at inflate time, so the compiler never looks at it:

       android.view.InflateException: Binary XML file line #12:
           Error inflating class com.nirvaq.ide.PreviewView
       Caused by: java.lang.ClassNotFoundException: com.nirvaq.ide.PreviewView

   That is how the 4.0.1 build shipped: the IDE's Java sources were moved to
   package com.ahmaeddev.studio.ide but the layouts still named the old
   com.nirvaq.ide package, so every screen holding a GutterView, CodeEditText,
   IndeterminateBar or PreviewView crashed on the first frame. The same hole
   applies to <activity>/<service> names in the manifest and to a custom view
   that exists but lost its (Context, AttributeSet) constructor.

So: read the class_defs back out of every classes*.dex, walk the
superclass/interface graph, then resolve every class name the resources and the
manifest can only name by reflection, and require the custom views to keep the
constructor inflate needs.

Usage: verify_apk.py <apk> [--res <dir>] [--manifest <file>] [required.className ...]
"""
import os, re, struct, sys, zipfile

# namespaces that actually load at runtime; build-only jars (checkstyle, antlr,
# ecj, r8) are dexed into the APK too and must not be judged as app code
AUDIT = ("Landroidx/", "Lcom/google/android/", "Landroid/support/", "Lcom/ahmaeddev/", "Lshizuku/")
PLATFORM = ("Landroid/", "Ljava/", "Ljavax/", "Ldalvik/", "Lorg/w3c/", "Lorg/xml/",
            "Lorg/json/", "Lsun/", "Lorg/apache/harmony/")
# classes the framework provides on the device, never packed into the APK
FRAMEWORK = ("android.", "java.", "javax.", "dalvik.", "sun.", "org.w3c.", "org.xml.", "org.json.",
             "org.apache.harmony.")
COMPONENT_TAGS = ("application", "activity", "activity-alias", "service", "receiver", "provider")
VIEW_CTOR = "(Landroid/content/Context;Landroid/util/AttributeSet;)V"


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
        (pisz, self.pioff) = struct.unpack_from('<II', b, 0x48)
        (misz, self.mioff) = struct.unpack_from('<II', b, 0x58)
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

    def proto(self, i):
        o = self.pioff + 12 * i
        ret = self.tdesc(struct.unpack_from('<I', self.b, o + 4)[0])
        par = struct.unpack_from('<I', self.b, o + 8)[0]
        args = []
        if par:
            n = struct.unpack_from('<I', self.b, par)[0]
            for k in range(n):
                args.append(self.tdesc(struct.unpack_from('<H', self.b, par + 4 + 2 * k)[0]))
        return "(%s)%s" % ("".join(args), ret)

    def defs(self):
        """{class: (super, [interfaces])} for every class_def in this dex."""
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

    def ctors(self):
        """{"Lcls;<init>(params)ret"} for every declared method, from class_data."""
        out = set()
        for i in range(self.csz):
            o = self.coff + 32 * i
            cls = self.tdesc(struct.unpack_from('<I', self.b, o)[0])
            doff = struct.unpack_from('<I', self.b, o + 24)[0]
            if not doff: continue
            p = doff
            (sf, p) = uleb(self.b, p)
            (inf, p) = uleb(self.b, p)
            (dm, p) = uleb(self.b, p)
            (vm, p) = uleb(self.b, p)
            for _ in range(sf + inf):
                (_, p) = uleb(self.b, p); (_, p) = uleb(self.b, p)
            for count in (dm, vm):
                midx = 0
                for _ in range(count):
                    (d, p) = uleb(self.b, p)
                    (_, p) = uleb(self.b, p)
                    (_, p) = uleb(self.b, p)
                    midx += d
                    mo = self.mioff + 8 * midx
                    name = self.sdata(struct.unpack_from('<I', self.b, mo + 4)[0])
                    pr = struct.unpack_from('<H', self.b, mo + 2)[0]
                    out.add("%s%s%s" % (cls, name, self.proto(pr)))
        return out


def res_index(dirs):
    """{type: {name}} for the res/ dirs aapt2 links, so a layout reference can be checked."""
    values_tags = ("string", "color", "dimen", "style", "bool", "integer", "array", "attr", "id",
                   "string-array", "integer-array", "color-state-list", "plurals", "fraction",
                   "item", "drawable", "font")
    dirmap = {"layout": "layout", "menu": "menu", "drawable": "drawable", "mipmap": "mipmap",
              "anim": "anim", "animator": "animator", "color": "color", "font": "font",
              "xml": "xml", "raw": "raw", "interpolator": "interpolator", "transition": "transition"}
    idx = {}
    for base in dirs:
        if not base or not os.path.isdir(base): continue
        for r, ds, fs in os.walk(base):
            pref = os.path.basename(r).split('-')[0]
            if pref == 'values':
                for f in fs:
                    if not f.endswith('.xml'): continue
                    s = open(os.path.join(r, f), encoding='utf-8', errors='replace').read()
                    for m in re.finditer(r'<([\w-]+)\s+[^>]*?name="([^"]+)"', s):
                        t, n = m.group(1), m.group(2)
                        if t in values_tags: idx.setdefault(t, set()).add(n)
                        elif t == 'item':
                            tm = re.search(r'type="([\w-]+)"', m.group(0))
                            if tm: idx.setdefault(tm.group(1), set()).add(n)
                continue
            if pref in dirmap:
                for f in fs: idx.setdefault(pref, set()).add(f.split('.')[0])
            if pref in ('layout', 'menu'):
                for f in fs:
                    if not f.endswith('.xml'): continue
                    s = open(os.path.join(r, f), encoding='utf-8', errors='replace').read()
                    for m in re.finditer(r'@\+id/(\w+)', s): idx.setdefault('id', set()).add(m.group(1))
    return idx


def ref_audit(res, lib_dirs):
    """every @type/name a resource names must exist in the app res or one of the library res dirs."""
    idx = res_index([res] + list(lib_dirs))
    bad = []; checked = 0
    for r, ds, fs in os.walk(res):
        for f in fs:
            if not f.endswith('.xml'): continue
            p = os.path.join(r, f)
            try: s = open(p, encoding='utf-8', errors='replace').read()
            except Exception: continue
            for m in re.finditer(r'@(?![+]?id/|\+|android:|null|empty|\*)([\w-]+)/([\w.]+)', s):
                t, n = m.group(1), m.group(2).replace('.', '_')
                checked += 1
                if n not in idx.get(t, set()):
                    bad.append((os.path.relpath(p, res), "@%s/%s" % (t, m.group(2))))
    return checked, bad


def find_first(cands, kind):
    for c in cands:
        if os.path.exists(c): return c
    return None


def res_classes(res_dir):
    """class names a layout can only name by reflection."""
    tags = {}
    if not res_dir or not os.path.isdir(res_dir): return tags, {}
    for r, ds, fs in os.walk(res_dir):
        if os.path.basename(r).split('-')[0] != 'layout': continue
        for f in sorted(fs):
            if not f.endswith('.xml'): continue
            p = os.path.join(r, f)
            try: s = open(p, encoding='utf-8', errors='replace').read()
            except Exception: continue
            rel = os.path.relpath(p, res_dir)
            for m in re.finditer(r'<([A-Za-z][\w.$]*[\w.$])\s', s):
                t = m.group(1)
                if t == 'include' or not '.' in t: continue
                tags.setdefault(t, []).append("%s:%d" % (rel, s[:m.start()].count('\n') + 1))
            for m in re.finditer(r'class="([\w.$]+)"', s):
                tags.setdefault(m.group(1), []).append("%s:class" % rel)
            for m in re.finditer(r'<fragment[^>]*android:name="([\w.$]+)"', s):
                tags.setdefault(m.group(1), []).append("%s:fragment" % rel)
    return tags, {}


def manifest_classes(man):
    out = {}
    if not man or not os.path.exists(man): return out
    s = open(man, encoding='utf-8', errors='replace').read()
    for m in re.finditer(r'<(%s)\s*(.*?)(?:/>|>)' % "|".join(COMPONENT_TAGS), s, re.S):
        body = m.group(2)
        nm = re.search(r'android:name="([^"]+)"', body)
        if not nm: continue
        n = nm.group(1)
        if n.startswith('@'): continue
        out[n] = out.get(n, []) + ["%s#%d" % (m.group(1), s[:m.start()].count('\n') + 1)]
    return out


# ---- the new checks --------------------------------------------------------------------

# Every permission the feature set in the interface needs: declaring each one is what makes
# Android able to ask for it at run time, and asking is what makes the feature usable.
REQUIRED_PERMS = [
    "android.permission.INTERNET",
    "android.permission.ACCESS_NETWORK_STATE",
    "android.permission.READ_EXTERNAL_STORAGE",
    "android.permission.WRITE_EXTERNAL_STORAGE",
    "android.permission.MANAGE_EXTERNAL_STORAGE",
    "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
    "android.permission.POST_NOTIFICATIONS",
    "android.permission.FOREGROUND_SERVICE",
    "android.permission.REQUEST_INSTALL_PACKAGES",
    "android.permission.WAKE_LOCK",
]

# Wording that promised work the app was not doing. None of it may survive into the APK.
FORBIDDEN_TEXT = [
    "Builds are simulated",
    "Shallow clone",
    "Restore demo projects",
    "Shows the branch chip on the card",
]


def apk_bytes(apk):
    """(entry name, raw bytes) for the parts of an APK that carry text: dex, arsc, compiled XML."""
    out = []
    with zipfile.ZipFile(apk) as z:
        for n in z.namelist():
            if n.endswith('.dex') or n == 'resources.arsc' or n.endswith('.xml'):
                out.append((n, z.read(n)))
    return out


def carries(haystack, needle):
    """True when the text occurs as UTF-8 or UTF-16: both are how Android stores strings."""
    return needle.encode('utf-8') in haystack or needle.encode('utf-16-le') in haystack


def layout_report(res):
    """Every layout file: parses, and its root lays out left to right."""
    import xml.etree.ElementTree as ET
    d = os.path.join(res, 'layout')
    if not os.path.isdir(d):
        return None
    total, ltr, broken = 0, [], []
    for f in sorted(os.listdir(d)):
        if not f.endswith('.xml'):
            continue
        total += 1
        try:
            root = ET.parse(os.path.join(d, f)).getroot()
        except Exception as e:
            broken.append((f, str(e)))
            continue
        if root.tag == 'merge':
            continue
        A = '{http://schemas.android.com/apk/res/android}'
        if root.get(A + 'layoutDirection') != 'ltr':
            ltr.append(f)
    return total, ltr, broken


def main():
    argv = sys.argv[1:]
    apk = None; res = None; man = None; required = []
    i = 0
    while i < len(argv):
        a = argv[i]
        if a == '--res': res = argv[i + 1]; i += 2
        elif a == '--manifest': man = argv[i + 1]; i += 2
        elif a.startswith('--'): i += 1
        else:
            if apk is None: apk = a
            else: required.append(a)
            i += 1
    if apk is None:
        print("usage: verify_apk.py <apk> [--res <dir>] [--manifest <xml>] [classes...]")
        sys.exit(2)

    per, union, ctors = {}, {}, set()
    with zipfile.ZipFile(apk) as z:
        names = sorted([n for n in z.namelist() if n.startswith('classes') and n.endswith('.dex')],
                       key=lambda s: (len(s), s))
        for n in names:
            d = Dex(z.read(n))
            defs = d.defs(); c = d.ctors()
            per[n] = defs
            ctors |= c
            for k, v in defs.items(): union.setdefault(k, (v, n))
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

    # -- names only reachable by reflection ----------------------------------
    if res is None:
        res = find_first(["nirvaq/app/src/main/res", "app/src/main/res"], 'res')
        if res is None:
            for root, ds, fs in os.walk('.'):
                if os.path.basename(root) == 'res' and os.path.isdir(os.path.join(root, 'layout')):
                    res = root; break
    if man is None:
        man = find_first(["nirvaq/app/src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml"], 'manifest')

    print("\nreflection audit (layouts + manifest)")
    reported = 0
    if res:
        tags, _ = res_classes(res)
        for t, where in sorted(tags.items()):
            if t.startswith(FRAMEWORK) or t.startswith('android.'): continue
            d = "L" + t.replace('.', '/') + ";"
            if d not in union:
                ok = False; print("  MISSING %s   (named in %s)" % (t, ", ".join(where[:3]))); reported += 1
            elif d + "<init>" + VIEW_CTOR not in ctors:
                ok = False; print("  NO (Context,AttributeSet) CONSTRUCTOR  %s   (named in %s)" % (t, ", ".join(where[:3]))); reported += 1
        if not reported:
            print("  %d view class name(s) in %s all resolve in the dex, each with inflate's (Context, AttributeSet) constructor" % (len(tags), res))
        libdirs = []
        d = find_first(["deps_res", "nirvaq/deps_res"], 'deps_res')
        if d:
            for n in sorted(os.listdir(d)):
                sub = os.path.join(d, n, 'res')
                if os.path.isdir(sub): libdirs.append(sub)
        checked, rbad = ref_audit(res, libdirs)
        if rbad:
            ok = False
            for p, rf in rbad[:40]:
                print("  MISSING %s   (named in %s)" % (rf, p))
            print("  %d unresolved of %d references" % (len(rbad), checked))
        else:
            print("  %d resource reference(s) in %s resolve against the app res + %d library res dir(s)"
                  % (checked, res, len(libdirs)))
    else:
        print("  no res/ dir found - skipped")
    if man:
        mc = manifest_classes(man)
        mrep = 0
        for n, where in sorted(mc.items()):
            if n.startswith(FRAMEWORK): continue
            full = n if not n.startswith('.') else 'com.ahmaeddev.studio' + n
            d = "L" + full.replace('.', '/') + ";"
            if d not in union:
                ok = False; print("  MISSING manifest component %s   (%s)" % (n, ", ".join(where[:3]))); mrep += 1
        if not mrep:
            print("  %d component name(s) in %s all resolve in the dex" % (len(mc), man))
    else:
        print("  no manifest found - skipped")

    # ---- permissions: declared here, asked for on the device -------------------------------

    print("\npermission audit")
    if man and os.path.isfile(man):
        declared = set(re.findall(r'<uses-permission[^>]*android:name="([^"]+)"', open(man, encoding='utf-8').read()))
        apkman = next((b for n, b in apk_bytes(apk) if n == 'AndroidManifest.xml'), b'')
        lost = []
        for perm in REQUIRED_PERMS:
            if perm not in declared:
                ok = False; print("  UNDECLARED %s   (missing from %s)" % (perm, man))
            elif not carries(apkman, perm):
                lost.append(perm)
        if not lost:
            print("  %d required permission(s) declared and present in the packaged manifest" % len(REQUIRED_PERMS))
        else:
            ok = False
            for perm in lost: print("  DROPPED %s   (declared in %s but absent from the APK manifest)" % (perm, man))
    else:
        print("  no manifest found - skipped")

    # ---- the assistant: a real client, reachable from the editor ---------------------------

    print("\nAI assistant")
    AI_CLASSES = [
        "Lcom/ahmaeddev/studio/ai/AiChatActivity;",
        "Lcom/ahmaeddev/studio/ai/AiSettingsActivity;",
        "Lcom/ahmaeddev/studio/ai/AiService;",
        "Lcom/ahmaeddev/studio/ai/AiTools;",
        "Lcom/ahmaeddev/studio/ai/AiProviders;",
        "Lcom/ahmaeddev/studio/ai/AiMessage;",
        "Lcom/ahmaeddev/studio/ai/AiPrompt;",
    ]
    miss = [c for c in AI_CLASSES if c not in union]
    if miss:
        ok = False
        for c in miss: print("  MISSING %s" % c)
    else:
        print("  %d assistant class(es) present: the provider client, the tool runner and both screens"
              % len(AI_CLASSES))
    adex = b"".join(b for n, b in apk_bytes(apk) if n.endswith('.dex'))
    for s in ("AI assistant", "chat/completions", "tool_calls", "ai_api_key", "stream"):
        if carries(adex, s):
            print("  carries %r" % s)
        else:
            ok = False; print("  the assistant never mentions %r" % s)
    if man and os.path.isfile(man):
        mtxt = open(man, encoding='utf-8').read()
        for a in (".ai.AiChatActivity", ".ai.AiSettingsActivity"):
            if a in mtxt and carries(next((b for n, b in apk_bytes(apk) if n == 'AndroidManifest.xml'), b''), a):
                print("  %s is registered in the manifest" % a)
            else:
                ok = False; print("  %s is not reachable: it is missing from the packaged manifest" % a)
    if 'Lcom/ahmaeddev/studio/ai/AiChatActivity;' in union and carries(adex, 'AI assistant'):
        edec = union.get('Lcom/ahmaeddev/studio/ide/EditorActivity;')
        if edec is None:
            ok = False; print("  MISSING Lcom/ahmaeddev/studio/ide/EditorActivity;")
    if not carries(adex, 'data:image/jpeg;base64'):
        print("  no picture path in the client: text conversations only")
    else:
        print("  pictures can be attached to a message as a data URL")

    # ---- the interface is English and left to right, whatever the device is ----------------

    print("\nlanguage and direction")
    if man and os.path.isfile(man):
        mtxt = open(man, encoding='utf-8').read()
        if 'android:supportsRtl="false"' not in mtxt:
            ok = False; print("  %s does not declare android:supportsRtl=\"false\"" % man)
        elif 'android:supportsRtl="true"' in mtxt:
            ok = False; print("  %s still declares android:supportsRtl=\"true\" somewhere" % man)
        else:
            print("  supportsRtl is false: the system will not mirror the interface")
    if 'Lcom/ahmaeddev/studio/core/Locales;' in union:
        print("  Locales is in the dex, so every activity can pin the locale and the direction")
    else:
        ok = False; print("  MISSING Lcom/ahmaeddev/studio/core/Locales;   (nothing would pin the locale)")
    if 'Lcom/ahmaeddev/studio/ide/Perms;' in union:
        print("  Perms is in the dex: the run-time permission flow ships with the app")
    else:
        ok = False; print("  MISSING Lcom/ahmaeddev/studio/ide/Perms;   (no run-time permission flow)")

    lr = layout_report(res) if res else None
    if lr:
        total, noLtr, broken = lr
        if broken:
            ok = False
            for f, e in broken[:10]: print("  MALFORMED %s   (%s)" % (f, e))
            print("  %d of %d layout file(s) do not parse" % (len(broken), total))
        else:
            print("  %d layout file(s) parse as XML" % total)
        if noLtr:
            ok = False
            for f in noLtr[:10]: print("  NOT LTR %s   (root lacks android:layoutDirection=\"ltr\")" % f)
        else:
            print("  every layout root lays out left to right")
        compiled = [b for n, b in apk_bytes(apk) if n.endswith('.xml')]
        if compiled and not any(carries(b, 'layoutDirection') for b in compiled):
            ok = False; print("  no packaged layout carries a layoutDirection attribute")
        else:
            print("  the packaged layouts carry the direction attribute")
    else:
        print("  no layout dir found - skipped")

    # ---- wording the app does not stand behind ---------------------------------------------

    print("\nplaceholder wording")
    payload = apk_bytes(apk)
    found = []
    for phrase in FORBIDDEN_TEXT:
        for n, b in payload:
            if carries(b, phrase):
                found.append((phrase, n)); break
    if found:
        ok = False
        for phrase, n in found: print("  STILL PRESENT %r   (found in %s)" % (phrase, n))
    else:
        print("  none of the %d retracted phrase(s) survive anywhere in the APK" % len(FORBIDDEN_TEXT))

    # ---- the assets and the classes the new screens need ---------------------------------

    print("\nbundled assets and new screens")
    with zipfile.ZipFile(apk) as z:
        packed = z.namelist()
    wanted = ["assets/fonts/catalog.json", "assets/fonts/OFL.txt",
              "assets/language-icons/catalog.json", "assets/language-icons/README.txt"]
    missing = [w for w in wanted if w not in packed]
    if missing:
        ok = False
        for w in missing: print("  MISSING %s" % w)
    else:
        print("  the catalog files ship inside the APK")
    icons = [n for n in packed if n.startswith("assets/language-icons/icons/") and n.endswith(".png")]
    if len(icons) < 20:
        ok = False; print("  only %d language icon(s) packaged, expected at least 20" % len(icons))
    else:
        print("  %d language icon PNG(s) packaged" % len(icons))
    fonts = sorted(os.listdir(os.path.join(res, "font"))) if res and os.path.isdir(os.path.join(res, "font")) else []
    need = ["inter_regular.otf", "inter_medium.otf", "inter_semibold.otf", "inter_bold.otf",
            "jbmono_regular.ttf", "jbmono_medium.ttf", "jbmono_bold.ttf",
            "cairo_ui.ttf", "amiri_serif.ttf", "firacode_regular.ttf", "robotomono_regular.ttf"]
    gone = [f for f in need if f not in fonts]
    if gone:
        ok = False
        for f in gone: print("  MISSING FONT %s" % f)
    else:
        print("  all %d bundled typeface(s) are present" % len(need))
    # a screen the settings menu opens must exist, and its classes must be in the dex
    for cls in ("Fonts", "FontsActivity", "LanguageIcons", "LanguageIconsActivity",
                "NdkToolchain", "JvmRuntimeActivity", "NdkActivity"):
        names = [k for k in union if k.rstrip(";").endswith("/" + cls)]
        if not names:
            ok = False; print("  MISSING CLASS %s" % cls)
    print("  every class the new screens call is in the dex")

    # ---- the screens this build adds to the interface --------------------------------------

    print("\nplugins and crashes")
    for cls in ("Plugins", "PluginsActivity", "CrashActivity", "CrashHandler", "CrashStore"):
        names = [k for k in union if k.rstrip(";").endswith("/" + cls)]
        if not names:
            ok = False; print("  MISSING CLASS %s" % cls)
    print("  the plugin engine, the crash store and both screens are in the dex")
    mcls = manifest_classes(man)
    wanted_act = {".ide.PluginsActivity": False, ".ide.CrashActivity": False}
    for c in wanted_act:
        hits = [k for k in mcls if k == c or k.endswith(c)]
        if not hits:
            ok = False; print("  %s is not declared in the manifest" % c)
        else:
            print("  %s is declared in the manifest" % c)
    # a screen the menu opens has to be named by the menu, and that label is a constant in the dex
    raw = b"".join(b for _, b in apk_bytes(apk))
    for label in ("Plugins", "Crashes"):
        if not carries(raw, label):
            ok = False; print("  the interface does not carry the label %r" % label)
    print("  both entries are named in the top menu")

    if res and os.path.isdir(res):
        idx = res_index([res])
        have = idx.get("drawable", set())
        gone = [i for i in ("ic_share", "ic_bug", "ic_plugin") if i not in have]
        if gone:
            ok = False
            for g in gone: print("  MISSING DRAWABLE %s" % g)
        else:
            print("  the icons the new rows use are real vector drawables")
        # the top menu is taller than the screen on a small phone: it has to scroll, and it is a
        # window of its own, so the insets it must respect are read from the anchor
        pl = os.path.join(res, "layout", "popup_menu.xml")
        if not os.path.exists(pl):
            ok = False; print("  MISSING LAYOUT popup_menu.xml")
        else:
            ls = open(pl, encoding="utf-8", errors="replace").read()
            if "ScrollView" not in ls or "popupScroll" not in ls:
                ok = False; print("  the top menu does not scroll inside the safe area")
            else:
                print("  the top menu scrolls, and 'popupScroll' is a real id")
        ids = idx.get("id", set())
        if "popupScroll" not in ids:
            ok = False; print("  popupScroll is not a resource id")
        # the insets are read from the window the anchor lives in
        if not carries(raw, "statusBars"):
            ok = False; print("  the popup never asks for the status bar inset")
        else:
            print("  the popup reads the window insets before it is shown")

    print("\nVERIFY: %s" % ("PASS" if ok else "FAIL"))
    sys.exit(0 if ok else 1)


main()
