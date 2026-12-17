#!/usr/bin/env python3
"""Copy the non-class resources of the dependency jars into a folder, so they can be
packed into the APK. ECJ needs its message bundles (.properties) and its parser tables
(.rsc); without them the on-device compiler dies at build time."""
import os, sys, zipfile

SKIP_DIRS = ("META-INF/maven/", "META-INF/versions/", "about_files/", "schema/")
SKIP_FILES = {"META-INF/MANIFEST.MF", "META-INF/INDEX.LIST", "META-INF/DEPENDENCIES",
              "META-INF/eclipse.inf", "about.html", "plugin.properties", ".api_description",
              "META-INF/services/javax.annotation.processing.Processor"}
SKIP_EXT = (".SF", ".DSA", ".RSA", ".class", ".java", ".kotlin_module")

def keep(name):
    if name.endswith("/"): return False
    if name.startswith(SKIP_DIRS): return False
    if name in SKIP_FILES: return False
    if name.endswith(SKIP_EXT): return False
    if name.startswith("META-INF/ECLIPSE_"): return False
    if name.startswith("META-INF/LICENSE") or name.startswith("META-INF/NOTICE"): return False
    return True

def main():
    out = sys.argv[1]
    jars = sys.argv[2:]
    n = 0
    for jar in jars:
        if not os.path.isfile(jar): continue
        with zipfile.ZipFile(jar) as z:
            for info in z.infolist():
                if not keep(info.filename): continue
                dst = os.path.join(out, info.filename)
                os.makedirs(os.path.dirname(dst), exist_ok=True)
                with z.open(info) as src, open(dst, "wb") as f:
                    f.write(src.read())
                n += 1
    print("   jar resources: %d files" % n)

if __name__ == "__main__":
    main()
