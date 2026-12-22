#!/usr/bin/env python3
"""Fetch every AAR/JAR an Android library needs, transitively, from its POM.

Gradle does this; the on-device builder did not, which is why each new library revealed
one more missing class at runtime. This walks pom.xml files and downloads the closure.

Version conflict resolution has to compare versions as numbers. Compared as strings,
"2.0.0" >= "2.6.2" is true, so the older artifact wins and the newer classes never
arrive. That is exactly how androidx.activity:1.8.0 shipped without
androidx.lifecycle.LifecycleEventObserver, and why the app died on launch with

    NoClassDefFoundError: Failed resolution of: Landroidx/activity/ComponentActivity$2;
"""
import os, re, subprocess, sys, time, urllib.error, urllib.request

REPOS = ["https://dl.google.com/dl/android/maven2/",
         "https://repo1.maven.org/maven2/",
         "https://repo.maven.apache.org/maven2/"]
OUT = "deps"
os.makedirs(OUT, exist_ok=True)

seen, queue, versions = set(), [], {}
SKIP = ("-compose", "-testing", "-androidTest", "-lint")
# build-tool noise that a runtime never needs; pulling it makes the dex run out of memory
import re as _re
JUNK = _re.compile(r"^(plexus|maven|org\.apache\.maven|org\.apache\.ant|org\.codehaus|guava|"
                   r"kotlinx-|jsr305|checker|animal-sniffer|javax\.inject|error_prone|failureaccess|"
                   r"listenablefuture|javax\.annotation|commons-|httpclient|httpcore|junit|hamcrest|"
                   r"opentest4j|apiguardian|log4j|avalon|classworlds|ant-|asm|org\.ow2|org\.mortbay|"
                   r"org\.sonatype|org\.eclipse\.aether|org\.parboiled|ant-contrib|net\.sf|org\.pegdown|"
                   r"logkit|javax\.mail|com\.sun|org\.apache\.geronimo|easymock|sun\.jdk|jdk)")
def _vkey(v):
    """2.6.2 -> (2, 6, 2). Versions must be compared as numbers, never as strings."""
    return [int(x) if x.isdigit() else -1 for x in re.split(r"[.\-+]", v)]

def is_pinned(v):
    """A plain version, not a range or constraint ("[2.5.1]", "(1.6.1)", "[2.5.1,)").
    A constraint names no artifact to fetch, and storing it in versions[] poisons
    the conflict map for every later dependency of the same artifact."""
    return bool(re.fullmatch(r"\d[\w.\-]*", v))

def add(coord, scope="compile"):
    if scope in ("test", "provided"): return
    g, a, v = coord.split(":")
    if any(a.endswith(x) or x in a for x in SKIP): return
    if JUNK.match(a): return
    if a in ("kotlin-stdlib", "kotlin-stdlib-common", "annotations"): return
    if not is_pinned(v):
        print(f"skip {coord}  (version constraint, not a release)")
        return
    # one version per artifact: keep the highest, the way Gradle resolves conflicts
    best = versions.get(a)
    if best and _vkey(best) >= _vkey(v): return
    versions[a] = v
    if coord in seen: return
    seen.add(coord); queue.append(coord)

for c in sys.argv[1:]:
    add(c)

def fetch(url, tries=4):
    # a public repository is shared and busy: Maven Central answers 429 when it is loaded.
    # A single attempt per URL left a transitive jar missing, which only surfaced much later
    # as a missing class on the device, so retry with a growing pause.
    # A 404 is the normal answer for every host that does not mirror the artifact (Google
    # Maven carries no plain POM for some Kotlin BOMs, Maven Central carries no AndroidX
    # AAR, and so on), so it must not be retried: retrying it turned the closure step into
    # hours of sleeps and looked like a hung job.
    delay = 4
    for attempt in range(1, tries + 1):
        try:
            with urllib.request.urlopen(url, timeout=45) as r:
                return r.read()
        except urllib.error.HTTPError as e:
            if e.code == 404:
                return None
            if attempt == tries:
                return None
            print(f"    retrying {url} ({e}) in {delay}s", flush=True)
            time.sleep(delay)
            delay *= 3
        except Exception as e:
            if attempt == tries:
                return None
            print(f"    retrying {url} ({e}) in {delay}s", flush=True)
            time.sleep(delay)
            delay *= 3
    return None

def path_of(coord):
    g, a, v = coord.split(":")
    return f"{g.replace('.','/')}/{a}/{v}/"

def deps_of(pom):
    out = []
    for m in re.finditer(r"<dependency>(.*?)</dependency>", pom, re.S):
        b = m.group(1)
        g = re.search(r"<groupId>(.*?)</groupId>", b)
        a = re.search(r"<artifactId>(.*?)</artifactId>", b)
        v = re.search(r"<version>(.*?)</version>", b)
        s = re.search(r"<scope>(.*?)</scope>", b)
        if g and a and v:
            out.append((f"{g.group(1)}:{a.group(1)}:{v.group(1)}", (s.group(1) if s else "compile")))
    return out

while queue:
    coord = queue.pop(0)
    g, a, v = coord.split(":")
    base = path_of(coord)
    pom = None
    for r in REPOS:
        pom = fetch(r + base + f"{a}-{v}.pom")
        if pom: break
    if pom:
        for dep, scope in deps_of(pom.decode("utf-8", "ignore")):
            add(dep, scope)
    name = f"{a}-{v}"
    got = False
    for r in REPOS:
        for ext in (".aar", ".jar"):
            data = fetch(r + base + name + ext)
            if data and len(data) > 200:
                open(os.path.join(OUT, name + ext), "wb").write(data)
                print(f"{coord}  {ext}  {len(data)//1024} KB")
                got = True
                break
        if got: break
    if not got:
        print(f"{coord}  (pom only)")

# post-download prune: the queue can fetch 2.1.0 before it learns 2.2.0 exists,
# so keep only the highest version of each artifact on disk
by_artifact = {}
for f in os.listdir(OUT):
    m = re.match(r"(.+?)-(\d[\w.\-]*?)\.(aar|jar)$", f)
    if not m: continue
    art, ver = m.group(1), m.group(2)
    if art not in by_artifact or _vkey(ver) > _vkey(by_artifact[art][0]):
        by_artifact[art] = (ver, f)
keep = {v[1] for v in by_artifact.values()}
for f in os.listdir(OUT):
    if f not in keep:
        os.remove(os.path.join(OUT, f))
print(f"\n{len(os.listdir(OUT))} files in {OUT}/ after pruning older versions")

# A stale transitive is invisible until the device throws NoClassDefFoundError, so state
# the floor explicitly and fail here instead of shipping a broken APK.
REQUIRED = {"activity": "1.8.0", "fragment": "1.3.6", "appcompat": "1.6.1",
            "core": "1.13.1", "lifecycle-common": "2.6.2"}
stale = []
for art, want in REQUIRED.items():
    have = by_artifact.get(art)
    if have and _vkey(have[0]) >= _vkey(want):
        print(f"ok       {art} {have[0]} (floor {want})")
    else:
        stale.append(f"{art}: have {have[0] if have else 'nothing'}, need >= {want}   # {by_artifact.get(art, ('', ''))[1]}")
if stale:
    print("\nclosure is stale, the APK would crash on launch:")
    for x in stale: print("  " + x)
    sys.exit(1)
