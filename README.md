<p align="center">
  <img src="nirvaq/docs/logo.png" width="140" alt="Nirvaq logo">
</p>

<h1 align="center">Nirvaq</h1>

<p align="center">
  <b>An Android IDE and app builder that runs on the phone itself.</b><br>
  Write Java and XML, preview layouts, then build, sign and install a real APK with no computer and no remote build server.
</p>

<p align="center">
  <img alt="Build APK" src="https://github.com/ahmaeddev/nirvaq/actions/workflows/build-apk.yml/badge.svg?branch=main">
  <img alt="Latest release" src="https://img.shields.io/github/v/release/ahmaeddev/nirvaq?display_name=tag&sort=semver">
  <img alt="License" src="https://img.shields.io/badge/license-MIT-blue">
  <img alt="Platform" src="https://img.shields.io/badge/Android-9%2B%20(API%2028)-3DDC84?logo=android&logoColor=white">
  <img alt="App" src="https://img.shields.io/badge/app-Java%20%2B%20XML-3F7EB8">
  <img alt="Build" src="https://img.shields.io/badge/build-script%20%2B%20GitHub%20Actions-6E7681">
</p>

<p align="center">نِرفاق: بيئة تطوير وباني تطبيقات أندرويد تعمل على الهاتف نفسه.</p>

<p align="center">
  <a href="#-download">Download</a> ·
  <a href="#-features">Features</a> ·
  <a href="#-tools">Tools</a> ·
  <a href="#-how-the-build-works">How the build works</a> ·
  <a href="#-build-this-repository">Build this repository</a> ·
  <a href="#-repository-layout">Repository layout</a> ·
  <a href="#-license">License</a>
</p>

---

## 📖 Contents

1. [What is this repository?](#-what-is-this-repository)
2. [Download](#-download)
3. [Features](#-features)
4. [Tools](#-tools)
5. [How the build works](#-how-the-build-works)
6. [Build this repository](#-build-this-repository)
7. [Repository layout](#-repository-layout)
8. [Requirements](#-requirements)
9. [Honest limits](#-honest-limits)
10. [Troubleshooting](#-troubleshooting)
11. [Contributing](#-contributing)
12. [Third-party components](#-third-party-components)
13. [License](#-license)

---

## 📱 What is this repository?

`nirvaq` holds the Android app **Nirvaq** (package `com.ahmaeddev.studio`, label `Nirvaq` / `نِرفاق`) and the scripts that build it. The app is an IDE that lives on the device: it contains the editor and the whole build pipeline, so a project can be written, built and installed without a PC.

The current `main` is **Nirvaq v4.0**: the IDE front end merged with the engine and wired to it, so the app now opens on the IDE workspace (`com.ahmaeddev.studio.ide.MainActivity`) instead of the old project list.

Two things make the repository different from most Android projects:

- **The app itself is built without Gradle.** `build_apk.sh` drives aapt2, ECJ, D8/R8 and apksig directly, and GitHub Actions runs that same script.
- **The tools the app needs on the phone ship inside it.** `android.jar`, the Java compiler, the native `aapt2`, R8/D8, apksig, JGit and the signer are bundled, which is why the APK is large (see [Tools](#-tools)).

Nirvaq is Arabic-first: the interface is fully translated and the layout mirrors right to left in Arabic, and it bundles **IBM Plex Sans Arabic** for text and **JetBrains Mono** for code.

---

## ⬇️ Download

Get the newest build from the **[Releases](../../releases)** page. Each release ships **one signed APK per CPU**,
plus a universal APK, and a `SHA256SUMS.txt` next to them:

| File | Install it on |
|---|---|
| `nirvaq-<version>-arm64-v8a.apk` | current 64-bit ARM phones and tablets |
| `nirvaq-<version>-armeabi-v7a.apk` | older 32-bit ARM phones |
| `nirvaq-<version>-x86.apk` | x86 emulators and 32-bit x86 tablets |
| `nirvaq-<version>-x86_64.apk` | x86_64 emulators |
| `nirvaq-<version>-universal.apk` | any of the four, when you are not sure |

The APKs are not identical files: they all carry the same ten `classes*.dex`, the resources, `android.jar` and
the Java compiler, but each one ships only the native tools (`aapt2`, `aidl`, `busybox`, `dexdump`, `zipalign`,
and `proot` on 32-bit ARM) that the CPU it is named after can execute. Every one of them is signed with
`apksigner` (v1 + v2 + v3) and verified before it is published.

1. Open the **Releases** page (or the **Releases** section on the right of the repository home page).
2. Pick the APK for your device from **Assets** — `nirvaq-<version>-universal.apk` if you are not sure.
3. Uninstall any older Nirvaq build first: each run generates its own debug keystore, so a new build cannot update an older install in place.
4. Open the file on the phone and allow *Install unknown apps* for your browser or file manager when Android asks.
5. Launch Nirvaq and grant **All files access** (projects live in shared storage so any file manager can reach them).
6. Tap **＋ → New project → ▶ Run** and the finished `<Project_Name>.apk` appears inside the project folder.

> If you already have an older Nirvaq build installed, uninstall it first. The pipeline generates a fresh debug keystore per run, so two builds are not signed with the same key and cannot update each other.

---

## ✨ Features

Full detail for every screen is in [`nirvaq/docs/README.md`](nirvaq/docs/README.md).

### 🏠 Projects and workspace
- Project list with a **＋ → New project** wizard: name, app name, package id, icon (from the Gallery, a file, or the bundled default with a corner radius), min/target SDK, theme, orientation.
- Edit an existing project later: name, app name, package id, icon, SDK levels, version name/code and the internet permission.
- Import a folder or an archive, clone a Git repository, rename, duplicate, export as ZIP, delete.
- **Explore projects**: a curated catalogue of open-source Android samples (`app/src/main/assets/store.json`), open one to read or fork it.
- Multi-module projects (`ModulesActivity`), build variants and product flavours (`VariantsActivity`), each with their own application id, version suffix, signing key, libraries, `BuildConfig` fields and source sets.

### ✍️ Code editor
- Syntax highlighting for Java, XML, JSON, Gradle, properties and Smali; line numbers, open-file tabs, undo/redo, auto-save, two-finger pinch zoom.
- Find and replace with regex, go to line, code formatter, auto-indent, auto-closing brackets and XML tags, symbol bar.
- Code completion for Java and XML (`CompletionEngine`), live error lines for XML and brackets, and compiler errors marked in the editor after a failed build.
- 6 colour schemes, custom fonts, light and dark themes (`values-night`), tablet layout (`values-w600dp`).

### 🧩 Annotation processing (JSR 269)
- The real `javax.annotation.processing`, `javax.lang.model` and `javax.tools` API is compiled **into** the app, so generated code runs on the device through ECJ's annotation-processing engine.
- Annotation processors screen: add a Maven coordinate or a local `.jar`, switch processors on and off, per-build-type limits, `-A` options, timeouts.
- Processors run in an isolated process, incremental (isolating) processing is detected, and the build log names every discovered processor, round, timing and generated file.
- **Optional on-device JVM** (`JvmManager`, `docs/JVM_MODE.md`): install an Android build of OpenJDK 17 and processors run on a real Java VM instead of ART, with ART as the automatic fallback. The runtime is verified against a pinned SHA-256 before it is installed.

### 👁 Previews
- Tap the eye icon on a layout XML file and the real compiled layout is rendered (`LayoutRenderer`, `PreviewActivity`): phone and tablet sizes, portrait and landscape, day and night, tap-to-inspect, and *Go to XML* for the selected view. Sweep the bundled preview templates in `app/src/main/assets/previews/` (basic, bottom, compose, drawer, empty, list, none, tabs).
- The same eye icon previews Markdown and HTML (`DocPreviewActivity`).

### 📦 Libraries and build
- Maven resolver (`MavenResolver`) for Google Maven, Maven Central and JitPack, with AAR support, a library catalog (`Catalog.java`), latest-version lookup, local `.jar` and `.aar` files, and a one-tap **Fix** when an import needs a library (`LibraryDetector`, `AutoFix`).
- Fully on-device pipeline: `ECJ → aapt2 → D8/R8 → packager → apksig` (v1 + v2 + v3), incremental, running in a foreground service with a progress notification so a build survives leaving the app.
- Release builds with R8 shrinking and a `mapping.txt`, ProGuard rules editor with presets, **AAB export**, signature verification and a zipalign check.
- Keystore manager: generate, import, export, back up and choose the active key (`Keystores`, `KeyTool`, `SignDialog`).
- Build log with clickable errors and plain-language hints, a copyable error report, and install / download / share for the result.

### 🔀 Git, terminal and device tools
- Commit, pull, push and status through **JGit**; `CloneActivity` also works with **Shizuku** (`libs/shizuku-api`, `shizuku-provider`) for privileged operations without root.
- Terminal (`TerminalActivity`) backed by the bundled `busybox`.
- Logcat viewer and crash reports (`LogcatActivity`, `CrashHandler`, `CrashReceiver`): debug builds of your apps send their crashes to Nirvaq.
- Extra tools the app runs on the phone: `dexdump`, `zipalign`, `aidl` (see [Tools](#-tools)).

### 🌍 Languages
- English (default), **العربية** (full right-to-left), Français, Español, 中文. Every string lives in `res/values/strings.xml` and is read through `Res.s(R.string.key)`, so adding a language is one new `values-xx/` folder.
- Android 13+ also offers these languages in the system app settings (`res/xml/locales_config.xml`).

### 🤖 Nirvaq AI
- A built-in coding agent (`app/src/main/java/com/ahmaeddev/studio/ai/`) with your own provider and key: preset providers plus custom base URLs, model fetching, per-provider and per-model switches, several keys per provider with automatic rotation.
- Chat with attachments (images, project files, device files, clipboard, build log, shared files), Markdown replies, token counter, history with pinned chats and folders.
- The agent can read, search and edit the project through tool calls (`AgentTools`), shows a reviewable diff before applying (`Diff`, `AiApply`), and every change can be undone.
- **Fix a failed build**: the build errors and a master prompt go to the agent, which reads the project, fixes the files and rebuilds, for the number of rounds you choose.
- Your code is sent only to the provider you configure, and only when you use the agent.

---

## 🛠️ Tools

### In the repository (build the APK in CI)

| Tool | What it does |
|---|---|
| [`build_apk.sh`](build_apk.sh) | The build, in seven steps: (1) aapt2 compiles `res/`, compiles and overlays the dependency AAR resources and links with `--extra-packages`, (2) ECJ compiles `java/com`, `java/org`, `java/javax` plus the generated `R` classes, (3) D8 dexes the classes and all dependency jars, (4) packaging: dex, `resources.arsc` stored uncompressed, jar resources, and one APK per ABI plus a universal one, then `zipalign -p`, (5) `apksigner` signs every APK with v1 + v2 + v3 and verifies the signature of each, (6) `verify_apk.py` audits the dex of every APK, (7) the intermediates are deleted. The version it stamps comes from its `VCODE` / `VNAME` lines. |
| [`resolve_deps.py`](resolve_deps.py) | Walks `pom.xml` files and downloads the **transitive** AAR/JAR closure from Google Maven and Maven Central into `deps/`. One version per artifact, highest wins, versions compared **as numbers** (`"2.0.0" >= "2.6.2"` is true as a string and silently keeps the older jar), version ranges and constraints (`[2.5.1]`, `[2.5.1,)`) skipped, build-tool noise and `-compose` / `-testing` artifacts skipped, older duplicates pruned, and a floor check on the runtime-critical libraries (`activity` ≥ 1.8.0, `fragment` ≥ 1.3.6, `appcompat` ≥ 1.6.1, `core` ≥ 1.13.1, `lifecycle-common` ≥ 2.6.2) that fails the closure instead of shipping it stale. |
| [`verify_apk.py`](verify_apk.py) | Verifies the **built** APK instead of trusting the build. Reads `class_defs` out of every `classes*.dex`, asserts the entry point and the androidx classes are really defined, then walks the `androidx` / `com.google.android` / `com.ahmaeddev` / shizuku class graph and reports every superclass or interface that no dex defines. This is what a signed-but-broken APK needs: a successful build is not proof. Run by `build_apk.sh` as its final step and again by the workflow. |
| [`deps_packages.txt`](deps_packages.txt) | The package list the closure starts from, including androidx, Material, ConstraintLayout, lifecycle and the `com.sun.jna` runtime the app's own engine needs. |
| [`jarres.py`](jarres.py) | Copies the **non-class** resources of the dependency jars into a folder so they can be packed: ECJ's message bundles and parser tables, and the service files of JGit, SLF4J, R8 and apksig. Without them the on-device compiler dies at build time with a missing-resource error. |
| [`libs/`](libs) | The jars are committed, so the build never depends on Maven being reachable: **ECJ** 3.26.0, **R8/D8** 8.2.42, **apksig** 8.2.2, **Eclipse JGit** 5.13.0, **SLF4J** 1.7.36 (api + nop), **Shizuku** api + provider 13.1.5 and **kotlin-stdlib** 1.9.24, which the dexer needs on its classpath and which used to be the only step of a CI run that could still fail. |
| [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) | CI. On every push to `main` (or manually): pins **JDK 17** (a newer JDK makes ECJ emit a class version D8 refuses), installs **build-tools;34.0.0** and **platforms;android-34**, checks every committed jar, resolves the closure, extracts AAR resources and classes, dedupes jars, runs `build_apk.sh`, re-verifies every signed APK with `verify_apk.py`, writes `SHA256SUMS.txt`, uploads the `nirvaq-signed-apks` artifact and attaches the same APKs to the release tagged `v<version>`. |

### Inside the app (build your own APK on the phone)

| Tool | Where | What it does |
|---|---|---|
| `aapt2` (Android-native) | [`nirvaq/toolchain/aapt2-arm64-v8a`, `-armeabi-v7a`, `-x86_64`](nirvaq/toolchain) | Compiles and links your project's resources on the phone; aapt2 ships host binaries only, so these are Android builds. |
| `android.jar` | `app/src/main/assets/toolchain/android.jar` | The platform jar the on-device compiler links against (about 26 MB). |
| `libaapt2.so`, `libaidl.so`, `libdexdump.so`, `libzipalign.so`, `libbusybox.so`, `libahmaedcore.so` | `app/src/main/jniLibs/<abi>/` | The executables the app runs per ABI (arm64-v8a, armeabi-v7a, x86, x86_64): resource compiler, Binder AIDL, dex inspection, alignment, a shell toolbox and the app's own core library. |
| `ECJ`, `D8/R8`, `apksig`, `JGit`, `SLF4J` | `deps_jars/` inside the APK | Java compiler, dexer and shrinker, signer, Git and logging. |
| `javax.*` API + `jsr269-api.jar` | `app/src/main/java/javax/`, `assets/jsr269-api.jar` | The real JSR 269 API, compiled into the app and put on the compile class path of projects that use annotation processing. |
| [`nirvaq/scripts/fetch_toolchain.py`](nirvaq/scripts/fetch_toolchain.py) | repository | Collects the on-device toolchain into the app assets: `android.jar` from the SDK, and `aapt2-<abi>` from a committed file, a URL you configure, or a known source. |
| [`nirvaq/scripts/build_jsr269_jar.py`](nirvaq/scripts/build_jsr269_jar.py) | repository | Builds `assets/jsr269-api.jar` out of `app/src/main/java/javax` at Java 8 level. |
| [`nirvaq/scripts/build_jvmhost_jar.py`](nirvaq/scripts/build_jvmhost_jar.py) | repository | Builds `ahmaeddev-jvmhost.jar` the way Gradle's `jvmHostJar` task does, for the desktop tests. |
| [`nirvaq/app/module.toml`](nirvaq/app/module.toml) | repository | The project model the IDE's own build reads: module type, language level, source sets, dependencies and android options. |
| Tests | [`nirvaq/tests/`](nirvaq/tests) | JVM harnesses: `AptTest` and `AptBuildHarness` (with `apt/fixtures`, `make_m2.py`, `make_project.py`), `AiLogicTest`, `AgentToolsTest`, `JvmTest`, `JvmCompilerTest`, driven by `run_apt_tests.sh`, `run_jvm_tests.sh`, `run_jvmc_tests.sh`, `run_jvm_e2e.sh`. |

---

## ⚙️ How the build works

Gradle is too heavy to run on a phone, so Nirvaq keeps its own build pipeline and calls the Android tools directly:

```
Java sources ──ECJ──▶ .class ──D8 / R8──▶ dex ─┐
res/ + AndroidManifest.xml ──aapt2──▶ resources ─┴─▶ package ──apksig──▶ signed APK
```

- The same five steps run in two places: `build_apk.sh` in CI builds **this** app, and the build engine inside the app (`com.ahmaeddev.studio.build`) builds **your** projects on the device.
- Builds are incremental. Compiled resources are reused, unchanged Java files are skipped, and dex results are cached; a stale cache is retried once with a clean cache by itself.
- `targetSdk` is 28 on purpose: Android 10+ blocks executing binaries from app storage for newer targets, and the app has to run `aapt2`. It also keeps plain file access to the projects folder.
- The app is split across ten dex files and carries the toolchain (about 26 MB of `android.jar` plus the native tools). That is why a single APK holding all four ABIs is around 85 MB, while a per-ABI APK is 50–55 MB: the native tools are the only part that differs.

---

## 🚀 Build this repository

**GitHub Actions, the way this repository does it.** Push a commit to `main` and the included workflow builds, verifies and publishes the APKs; open **Actions → Build APK → Run workflow** to build without a commit. When the run is green, download the **`nirvaq-signed-apks`** artifact from the run page — it holds the five signed APKs and their checksums — and the same files are attached to the release tagged `v<version>`.

**On a machine or in a container.** You need JDK 17 and an Android SDK with `build-tools;34.0.0` and `platforms;android-34`, plus Python 3 for the helper scripts:

```sh
# 1) fetch the dependency closure
python3 resolve_deps.py \
  com.google.android.material:material:1.12.0 \
  androidx.constraintlayout:constraintlayout:2.1.4 \
  androidx.dynamicanimation:dynamicanimation:1.0.0 \
  androidx.appcompat:appcompat:1.6.1 \
  androidx.core:core:1.13.1 \
  androidx.recyclerview:recyclerview:1.3.2
# kotlin-stdlib is committed in libs/ and needs no download

# 2) extract the AAR resources and classes (see the workflow for the exact script)

# 3) point the build at your SDK and run it
#    edit the JDK= / BT= / SRC= / CP= lines at the top of build_apk.sh first:
#    JDK=<your jdk 17>/bin
#    BT=<your sdk>/build-tools/34.0.0
#    SRC=nirvaq/app/src/main
#    copy android.jar and d8.jar into the repository root as the workflow does
bash build_apk.sh
```

The script prints its steps, signs every APK and then verifies each one: step 6 reads the dex back and must print `VERIFY: PASS` before the build is called good, and step 7 deletes the intermediates (`base.apk`, the unsigned and aligned stages) so `apkout/` holds signed APKs only:

```
apkout/nirvaq-4.0.1-universal.apk      ~85 MB   all four ABIs
apkout/nirvaq-4.0.1-arm64-v8a.apk      ~54 MB
apkout/nirvaq-4.0.1-armeabi-v7a.apk    ~51 MB
apkout/nirvaq-4.0.1-x86.apk            ~55 MB
apkout/nirvaq-4.0.1-x86_64.apk         ~54 MB
```

The version and the file names come from the `VCODE` / `VNAME` lines at the top of `build_apk.sh`. Builds are debug-signed with a keystore generated on the spot, so each run produces a different signature.

---

## 📁 Repository layout

```
build_apk.sh              the 5-step build script (no Gradle)
resolve_deps.py           transitive Maven closure
jarres.py                 dependency jar resources, packed into the APK
deps_packages.txt         the package list the closure starts from
libs/                     committed jars: ECJ, R8/D8, apksig, JGit, SLF4J, Shizuku
.github/workflows/        CI that builds the APK on every push to main
nirvaq/                   the Android app and its own tooling
  app/src/main/java/com/ahmaeddev/studio/
      ide/                the v4.0 IDE workspace: home, editor, sheets, icons, the terminal
      build/              build engine: aapt2, ECJ, D8/R8, signer, AAB, ProGuard, resolver, catalog
      editor/  core/     code editor, projects, templates, file picker, preferences, installer
      ai/                 the AI agent: providers, chat, tools, diffs, attachments
      apt/  jvm/          annotation processing, and the on-device JVM runtime
      newui/  store/      the Material UI layer, and the explore-projects store
      assist/  plugins/   helpers and the plugin host
  app/src/main/res/       layouts, drawables, fonts, values, values-ar, values-es, values-fr,
                          values-zh, values-night, values-w600dp
  app/src/main/assets/    toolchain/android.jar, jsr269-api.jar, store.json, previews/, templates/
  app/src/main/jniLibs/   the on-device tools, per ABI
  app/module.toml         the IDE's own project model
  toolchain/              Android-native aapt2 binaries and their README
  scripts/                fetch_toolchain.py, build_jsr269_jar.py, build_jvmhost_jar.py
  tests/                  JVM test harnesses (APT, AI, JVM)
  docs/                   docs/README.md, the JVM mode notes, the logo
  licenses/               IBM Plex Sans Arabic (OFL), JetBrains Mono (OFL)
  LICENSE                 MIT
  THIRD_PARTY_NOTICES.md  what is bundled and under which licence
  RELEASE_v2.1.*.md       release notes of the earlier 2.1.x line
```

---

## 📋 Requirements

**To run Nirvaq:** Android 9 (API 28) or newer, as the shipped manifest declares (`minSdk 28`, `targetSdk 28`); the `module.toml` project model still lists `minSdk 26`, but the built manifest is what ships. An ARM phone (arm64-v8a or armeabi-v7a) or an x86 / x86_64 emulator. Roughly 300 MB of free storage, and **All files access** so the projects folder is reachable. Java 8 language level projects, with Kotlin libraries usable as dependencies.

**To build this repository:** JDK 17, Android SDK `build-tools;34.0.0` and `platforms;android-34`, Python 3, and network access to Google Maven and Maven Central for `resolve_deps.py`.

---

## ⚠️ Honest limits

- **No Gradle on the device.** Build scripts are read for dependencies and the common `android {}` options, but Gradle plugins and custom build logic are not executed.
- **Annotation processors run through ECJ at Java 8 level.** Room, Glide, Dagger and Hilt use the same mechanism but are still experimental and not verified on a device; processors that need javac internals (`com.sun.tools.javac`, for example Lombok) do not work. KSP, kapt and the Hilt Gradle plugin do not exist on the device.
- **Kotlin sources are not compiled**, only Kotlin libraries can be used.
- **R8 shrinks code only**; resource shrinking is not included, and an AAB export produces a single `base` module.
- **Native sources are not compiled on the phone.** Prebuilt `.so` files and native code inside an AAR work; compiling `.c` / `.cpp` needs a computer with the NDK.
- Heavy projects need RAM, and the first build with a large library stack is slower (the dex cache is warm afterwards).
- The `nirvaq/tests/` harnesses are run manually on a JVM; the repository's CI builds the app only.

---

## 🐞 Troubleshooting

| Problem | What to do |
|---|---|
| `aapt2 cannot run` | Put an `aapt2` for your CPU in `nirvaq/toolchain/`, or use **Settings → Toolchain → Import aapt2** |
| A build fails | Tap the error to jump to the file and line, or **Copy all** and open an issue with that text |
| Odd build behaviour after a crash | **Settings → Build → Clear incremental build cache** |
| Projects are not visible, or saving fails | Grant **All files access** in Android's app settings |
| A library download fails | Check the connection, then remove or fix the dependency in **Libraries** |
| The new APK will not install over an old one | Uninstall the old build first: each run is signed with a fresh debug keystore |
| The installed app still reports an old version (`1.0.0`) | `aapt2 link --version-code/--version-name` is ignored when the manifest already declares them, so a build can carry the manifest's old version while `build_apk.sh` prints the new one. Check with `aapt2 dump badging apkout/nirvaq-<version>-<abi>.apk \| head -1`; the script rewrites the manifest it links, so it must print the version from its `VNAME` line. |
| Which of the five APKs do I install? | Pick the file for your CPU (`arm64-v8a` on current ARM phones, `armeabi-v7a` on older 32-bit ones), or `nirvaq-<version>-universal.apk`, which contains all four. |
| CI fails at dexing | Make sure the run pinned JDK 17, and that `libs/*.jar` still pass `unzip -t` |
| The installed app crashes right after launch with `NoClassDefFoundError: Failed resolution of: Landroidx/activity/ComponentActivity$2;` | A transitive library in the closure is older than what the app was compiled against, so `androidx.activity` cannot resolve its `LifecycleEventObserver` interface and ART refuses to load the activity. Re-run `resolve_deps.py` and check it prints `ok lifecycle-common 2.6.2 (floor 2.6.2)`; then run `python3 verify_apk.py apkout/*.apk` and only install when it prints `VERIFY: PASS` |

---

## 🤝 Contributing

Issues and pull requests are welcome. When reporting a build problem, please include:

- your Android version and device architecture,
- the text from **Copy all** in the error dialog,
- the Nirvaq version (Settings → About).

Links: [Telegram](https://t.me/Ahmaed_dev1) · [Website](https://ahmaeddevide.vercel.app)

---

## 📚 Third-party components

Nirvaq bundles open-source software, each under its own licence:

- **Eclipse Compiler for Java (ECJ)**, **R8 / D8**, **apksig**, **Eclipse JGit**, **SLF4J**, **AndroidX** and the Android SDK **`android.jar`** and **`aapt2`**.
- **xz-java (0BSD)**, the unmodified `org.tukaani.xz` package, which decodes the `.tar.xz` runtime archive because Android has no xz decoder.
- **The JSR 269 API** under `app/src/main/java/javax/` is the real OpenJDK 17 `java.compiler` module source, GPL v2 with the Classpath Exception, shipped because Android does not provide it. Linking it does not change the licence of Nirvaq's own code.
- **IBM Plex Sans Arabic** (SIL OFL 1.1) for text and **JetBrains Mono** (SIL OFL 1.1) for code, bundled in `app/src/main/res/font/` with their licence texts in `nirvaq/licenses/`.
- The optional on-device JVM runtime is **OpenJDK** (GPLv2 with the Classpath Exception), downloaded on demand and never bundled with the APK.

The full list is in [`nirvaq/THIRD_PARTY_NOTICES.md`](nirvaq/THIRD_PARTY_NOTICES.md).

---

## 📄 License

Nirvaq's own source code is released under the [MIT License](nirvaq/LICENSE). © 2026 TENIx

The licence covers the code, not the name: a modified build needs its own name, icon and application id.

<p align="center">
  <sub>Made with ❤️ by <b>TENIx</b> · Developer <b>Tanzir</b> · Build apps anywhere.</sub>
</p>
