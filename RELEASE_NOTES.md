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
