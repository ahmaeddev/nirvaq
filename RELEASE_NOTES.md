# Nirvaq v4.0.1 — signed APKs, one per CPU

Built from `main` by the [`Build APK`](.github/workflows/build-apk.yml) workflow, and every asset below
passed the same gate before it was published: [`verify_apk.py`](verify_apk.py) reads the class definitions
back out of all ten `classes*.dex` files and then walks the superclass/interface graph, so this release only
goes green when the APK really can load on a device.

| | |
|---|---|
| **Package** | `com.ahmaeddev.studio` |
| **Version** | `versionCode 41` · `versionName 4.0.1` |
| **SDK** | `minSdk 28`, `targetSdk 28` — Android 9 or newer |
| **Signature** | `apksigner` v1 + v2 + v3, `zipalign`-ed |

## Assets

| File | Install it on | Size |
|---|---|---|
| `nirvaq-4.0.1-arm64-v8a.apk` | current 64-bit ARM phones and tablets | 53.7 MB |
| `nirvaq-4.0.1-armeabi-v7a.apk` | older 32-bit ARM phones | 50.6 MB |
| `nirvaq-4.0.1-x86.apk` | x86 emulators and 32-bit x86 tablets | 55.0 MB |
| `nirvaq-4.0.1-x86_64.apk` | x86_64 emulators | 54.0 MB |
| `nirvaq-4.0.1-universal.apk` | any of the four, when you are not sure | 85.1 MB |
| `SHA256SUMS.txt` | checksums of every APK above | |

Every one of these carries the same application: the ten `classes*.dex`, the resources, `android.jar` and the
Java compiler. What differs is the native side — `aapt2`, `aidl`, `busybox`, `dexdump` and `zipalign`, plus
`proot` on 32-bit ARM — so a device downloads only the machine code its CPU can execute. If you do not know
which one your device needs, install `nirvaq-4.0.1-universal.apk`: it contains all four.

## What this release fixes

- **The launch crash is gone.** `1.0.0` died at startup with
  `java.lang.NoClassDefFoundError: Failed resolution of: Landroidx/activity/ComponentActivity$2;`.
  The dependency resolver had settled on an older `androidx.lifecycle`, because it compared versions as text
  (`"[2.5.1]" >= "2.6.2"` is true as a string and silently keeps the older jar), so `LifecycleEventObserver`
  never reached the dex and ART refused to load the activity. Versions are now compared as numbers, version
  ranges and constraints are skipped, and `resolve_deps.py` refuses to finish the closure with a stale
  runtime library (`activity ≥ 1.8.0`, `fragment ≥ 1.3.6`, `appcompat ≥ 1.6.1`, `core ≥ 1.13.1`,
  `lifecycle-common ≥ 2.6.2`).
- **The build now proves itself.** `verify_apk.py` parses `class_defs` out of every dex and asserts that
  `ComponentActivity$2`, `LifecycleEventObserver`, `AppCompatActivity`, `FragmentActivity` and `MainActivity`
  are really defined, then reports every superclass or interface in the `androidx`, `com.google.android`,
  `com.ahmaeddev` and shizuku graph that no dex defines. It runs as the last step of `build_apk.sh` and again
  in the workflow, so an APK that cannot load can no longer be published.
- **The version stamp is real.** `aapt2 link --version-code/--version-name` is ignored when the manifest already
  declares them, so earlier builds shipped as `versionCode 1` / `versionName 1.0.0` while the script claimed
  `4.0.x`. The build now rewrites the manifest it links, and this release reports `41` / `4.0.1` on the device.
- **One APK per CPU, every one signed.** The pipeline used to leave its `base.apk`, `unsigned.apk` and
  `aligned.apk` intermediates beside the signed APK, which is why the artifact was a bundle of four files with
  an unsigned one among them. Those stages are now removed before the build ends, and each
  `nirvaq-4.0.1-<abi>.apk` is signed with `apksigner` and verified one by one.

## Features

- **Projects and workspace** — a `＋ → New project` wizard (name, application id, icon, SDK levels, theme,
  orientation), later editing, import / clone / duplicate / export, a curated catalogue of open-source Android
  samples, multi-module projects, build variants and product flavours.
- **Code editor** — Java, XML, JSON, Gradle, properties and Smali highlighting, tabs, undo/redo, auto-save,
  find and replace with regex, a code formatter and auto-closing brackets and XML tags.
- **Build and libraries** — a Maven resolver for Google Maven, Maven Central and JitPack with AAR support, a
  library catalogue, a one-tap fix when an import needs a library, and a fully on-device pipeline
  (`ECJ → aapt2 → D8/R8 → packager → apksig`) that runs in a foreground service so a build survives leaving
  the app, with a build log whose errors are clickable.
- **Git, terminal and device tools** — commit, pull, push and status through JGit, cloning through Shizuku for
  privileged operations without root, a terminal backed by the bundled busybox, a logcat viewer, crash reports
  from your own debug builds, and `dexdump`, `zipalign` and `aidl` available on the phone.
- **Nirvaq AI** — a built-in coding agent where you bring your own provider and key, with custom base URLs,
  model fetching and several keys per provider.
- **Arabic-first interface** — fully translated, mirrored right to left in Arabic, with English, French,
  Spanish and Chinese, and IBM Plex Sans Arabic for text and JetBrains Mono for code.

## Tools

**In the repository:** [`build_apk.sh`](build_apk.sh) drives the whole pipeline (aapt2 → ECJ → D8/R8 →
packager → `apksigner`) and ends with the dex check; [`resolve_deps.py`](resolve_deps.py) downloads the
transitive AAR/JAR closure and enforces the version floor; [`verify_apk.py`](verify_apk.py) verifies the built
APK instead of trusting the build; [`jarres.py`](jarres.py) packs the non-class resources of the dependency
jars (ECJ message bundles, JGit / SLF4J / R8 / apksig service files); [`deps_packages.txt`](deps_packages.txt)
lists the packages the closure starts from; [`libs/`](libs) holds the committed ECJ, R8/D8, apksig, JGit,
SLF4J and Shizuku jars so the build never needs Maven to be reachable;
[`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) pins JDK 17, installs
`build-tools;34.0.0` and `platforms;android-34`, resolves the closure, builds, verifies and publishes the
assets of this release.

**Inside the app:** your own projects are built on the phone with the same five steps, plus a keystore manager,
R8 release builds with `mapping.txt` and ProGuard rules, AAB export, signature verification, a zipalign check,
and an optional on-device OpenJDK runtime.

## Install

1. Download the APK for your CPU from **Assets** above, or `nirvaq-4.0.1-universal.apk` if you are unsure.
2. Uninstall any older Nirvaq build first. Every run generates its own debug keystore, so a new build is not
   signed by the same key and cannot update an older install in place.
3. Open the file on the phone and allow *Install unknown apps* for your browser or file manager when Android
   asks.
4. Launch Nirvaq and grant **All files access**; projects live in shared storage so any file manager can reach
   them.
5. Tap **＋ → New project → ▶ Run** and the finished `<Project_Name>.apk` appears inside the project folder.

## Requirements

Android 9 (API 28) or newer, an ARM (`arm64-v8a` / `armeabi-v7a`) or x86 / x86_64 device, roughly 300 MB of
free storage, and **All files access**.

## License

Nirvaq's own source code is released under the [MIT License](nirvaq/LICENSE). © 2026 TENIx, developer Tanzir.
The licence covers the code, not the name: a modified build needs its own name, icon and application id.

Read the full documentation in the [repository README](../../README.md).

## v4.0.3 — the crash on project creation is fixed

Built from `main` at `e90e8ce82dfc406bb84d6d8541b5800874526bfd`, and every asset below passed the
same gate before it was published: `verify_apk.py` reads the class definitions back out of all
`classes*.dex` files, walks the superclass/interface graph, checks the manifest, the resource
references and the packaged layouts, and ends on `VERIFY: PASS`.

| | |
|---|---|
| **Package** | `com.ahmaeddev.studio` |
| **Version** | `versionCode 43` · `versionName 4.0.3` |
| **SDK** | `minSdk 28`, `targetSdk 28` — Android 9 or newer |
| **Signature** | `apksigner` v1 + v2 + v3, `zipalign`-ed `-p 4` |

### Assets

| File | Install it on | Size | SHA-256 |
|---|---|---|---|
| `nirvaq-4.0.3-arm64-v8a.apk` | current 64-bit ARM phones and tablets | 55,226,943 B | `ca205f429bd1f79a7286530f7fc62711aafb5376bb1763cdbdc9aba7b6530767` |
| `nirvaq-4.0.3-armeabi-v7a.apk` | older 32-bit ARM phones (e.g. Xiaomi M2006C3LG) | 52,023,958 B | `575f3a0609fde896ed8dc40e38088304e3658186305884b998c44b902fe25207` |
| `nirvaq-4.0.3-universal.apk` | any device, when you are unsure | 88,242,111 B | `a129a2b07b096196c571fa775728e6041ae647d56a3410840fd76ff0d1eeeb75` |
| `nirvaq-4.0.3-x86.apk` | 32-bit x86 devices and emulators | 56,586,703 B | `f0ecf4d73a25773e9fc7082da3b9a1d20ff5b4d559bf4a936a3eafb424956b22` |
| `nirvaq-4.0.3-x86_64.apk` | 64-bit x86 devices and emulators | 55,611,873 B | `a01bc10b8c957078744d6b1e937a7d52a934e7b7589193925994648f308c08b6` |
| `SHA256SUMS.txt` | the five hashes above, in one file | 458 B | — |

### What changed in this build

- **The crash on *New project* is fixed.** `GitHelper.commit` reached the network from the UI thread
  (`InetAddress.getLocalHost` → `UserConfig.getDefaultEmail`), so JGit threw `NetworkOnMainThreadException`
  and the screen died. Every git call now runs on a background thread through a new `GitEnv`
  `SystemReader` (constant hostname, real `user.name`/`user.email`, no DNS from the UI thread), the
  branch is read from `.git/HEAD` instead of from the repository object, and any exception the commit
  still throws is caught and shown as a message on the screen that caused it.
- **The Plugins screen is in the interface.** The engine was already there (`Plugins`, templates,
  snippets) but nothing opened it; there is now an activity, a manifest entry and a top-menu row.
- **The Crash screen is in the interface.** `CrashHandler` and `CrashStore` wrote caught crashes to
  disk with nothing to read them; the new screen lists them, shows the first line of each stack,
  copies a report and clears the store.
- **The top menu has its own icons and respects the insets.** `ic_plugin`, `ic_bug` and `ic_share` are
  real vector drawables instead of borrowed ones, and the menu reads the window insets from the anchor
  it grows out of, clamps itself to the space that is left and scrolls when it is taller than that,
  so its last row no longer sits under the navigation bar on a phone with a gesture bar.
- `versionName` is **4.0.3** / `versionCode` **43**, so it is installable over any 4.0.1 or 4.0.2 build
  (uninstall the old one first: every build signs itself with its own debug key).

### Not in this build

These are still open and are **not** in the APKs above: the on-device Termux arm32 compiler path
(replacing the 32-bit NDK route that cannot decode its own 256 MiB dictionary archive), the compiler
test screen, the merged Markdown docs, the Maven-repository screen, jar/aar import, the in-app SDK
downloader, the link checker, the hex viewer for binary files, `kotlinc` on the phone, and the
terminal bound to the bundled `libtermux.so`. Nothing in this build was exercised on a real device:
the whole gate is automated, so please treat the first run on the phone as the test.
