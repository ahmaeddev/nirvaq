# Nirvaq v4.0.1 — signed APKs, one per CPU

Nirvaq is an Android IDE: it edits, builds, signs and runs Android projects **on the phone itself**, with no
computer and no remote build server. This release carries one signed APK per CPU.

The files in this tag were rebuilt from the current `main` line (tree
`c5047da79e898564e8d72e42b9c1de28aee5cd90`) and published into the same asset slots with `--clobber`, so the
download names stayed the same while the content is the newest code. Each asset passed [`verify_apk.py`](verify_apk.py)
inside the CI run that produced it: the class definitions are read back out of every `classes*.dex` and the
superclass/interface graph is walked, so an APK that could not load is never attached.

|  |  |
|---|---|
| **Package** | `com.ahmaeddev.studio` |
| **Version inside the APK** | `versionCode 42` · `versionName 4.0.2` (the build published into this `v4.0.1` slot is the 4.0.2 code: after installing, Android reports `4.0.2`) |
| **SDK** | `minSdk 28`, `targetSdk 28` — Android 9 or newer |
| **Signature** | `apksigner` v1 + v2 + v3, `zipalign -p 4` (page aligned) |
| **Build** | `Build APK` run `51147167639`, green |

## Assets

| File | Install it on | Size |
|---|---|---|
| `nirvaq-4.0.1-arm64-v8a.apk` | current 64-bit ARM phones and tablets | 54,366,571 B (51.85 MiB) |
| `nirvaq-4.0.1-armeabi-v7a.apk` | older 32-bit ARM phones | 51,167,682 B (48.80 MiB) |
| `nirvaq-4.0.1-x86.apk` | x86 emulators and 32-bit x86 tablets | 55,730,427 B (53.15 MiB) |
| `nirvaq-4.0.1-x86_64.apk` | x86_64 emulators | 54,751,501 B (52.22 MiB) |
| `nirvaq-4.0.1-universal.apk` | any of the four, when you are not sure | 87,385,835 B (83.34 MiB) |
| `SHA256SUMS.txt` | the five checksums in one file | 458 B |

```
a1c4f8fd09956da623959d579b92e54879e1ed63c89ec19ec626b57fc49ab8af  nirvaq-4.0.1-arm64-v8a.apk
c4dff15584a5d6653a463f390ba6cd457ae202bf89ba918351ae233ba8b7de8e  nirvaq-4.0.1-armeabi-v7a.apk
b520187eb471c7b3f7125baa5faeff97ab971179c243ce7f8811d5b567d9b18e  nirvaq-4.0.1-universal.apk
7ea2505587f21f7cf263981eadb367ab5fe438887c32e40ae2423c732facab59  nirvaq-4.0.1-x86.apk
f0674d3e363259db22d388f993ede29b48ab6a8d9ef72dfdc083770f27a74d13  nirvaq-4.0.1-x86_64.apk
```

Every APK carries the same application (eight `classes*.dex`, the resources, `android.jar`, the Java compiler).
What changes is the native side — `aapt2`, `aidl`, `busybox`, `dexdump`, `zipalign`, the terminal's
`libtermux.so`, and `proot` on 32-bit ARM — so a device downloads only the machine code its CPU can run. If you
do not know which one your device needs, install `nirvaq-4.0.1-universal.apk`.

## What this release brings

### The workspace
- A **project wizard** (name, application id, icon, SDK levels, theme, Java or Kotlin, view binding), a
  catalogue of open-source Android samples, cloning from a Git address, import from a folder or archive,
  duplicate and export, and multi-module projects.
- Everything lives in the project folder on shared storage, so any file manager sees the same files the IDE
  does. Nothing is kept in a hidden database.

### The editor
- **Highlighting** for Kotlin, Java, XML, Gradle and properties files, tabs, undo and redo, find and replace
  (plain or regular expression, case toggle), automatic indentation and closing brackets and tags, and a
  status bar with the caret position and the file's language.
- **Errors land on the line.** Compiler errors and warnings are painted in the gutter and the offending line
  is highlighted in red. **Tapping a problem opens the file and puts the caret on the exact line.** When the
  compiler names no position, or the file it names is not in the project, the editor says that in a sentence
  instead of jumping somewhere random.
- **Binary files are read as bytes.** A `.class`, `.dex`, `.ap_`, `.so`, image or archive that has no text to
  edit opens as a **hex preview** with an offset column and a clear note that it is shown, never written back.
  Bytes that cannot be read produce a plain message, not broken characters in the middle of the screen.
- **The file drawer** lists the project with a real icon per file type, and it is laid out inside the screen
  edges (status bar and navigation bar insets are respected), with a background, so it no longer runs under
  the status bar or off the side.

### The build screen
- A build reports **six phases**: *Configure → Process resources → Compile sources → Dex & merge → Package →
  Sign*, with a progress bar and the step it is inside, so you can see where the time goes.
- The **detailed log stays folded** while the phases are on screen, opens with one tap, and opens by itself
  when a build fails. An identical line is never printed twice, so a loop cannot flood the log.
- Builds run in a **foreground service** (leaving the app does not cancel them), and the result card has a
  **Fix in editor** button that jumps to the first error the compiler located.

### Build variants
- **Build types and product flavours are real variants**: each has its own configuration (debuggable, minify
  and ProGuard rules, signing key, application-id suffix, version override), its own source folders
  (`src/<flavor>`, `src/<buildType>`), its own outputs and **its own log file** (`logs/<variant>.log`), so the
  errors of one variant no longer mix into another.
- The active build type and flavour are stored **on the project** (`activeBuildType` / `activeFlavor`) instead
  of one global preference, and the Signing screen picks the variant it signs.

### Signing (v1–v4)
- **Create a keystore in the app**: file name, store password, key password, alias, validity and CN. **Import**
  an existing `.jks` / `.p12` / `.pfx` / `.bks` with its passwords. Keep several keys and **switch** the active
  one; **export** the keystore plus a PEM certificate to Downloads.
- Release builds are signed with **the key you selected**, and you choose the schemes: **v1, v2, v3 and v4**
  (v4 writes the detached `<apk>.idsig`, and a stale `.idsig` from an earlier build is deleted). An empty
  selection falls back to v1, because an APK with no signature at all is refused by every installer.

### Libraries
- **Maven repositories are editable**: add, edit, remove and enable/disable each repository, and **test each
  one** with a real request before a build depends on it. Google Maven, Maven Central and JitPack are built in,
  and a project can carry its own list.
- **Jars by hand**: pick a `.jar` from the phone or paste a URL; the file lands in the library folder the build
  already reads, so it reaches the classpath without any further step.
- **AARs by hand**: unpacked the way a build does it — `classes.jar` into the compile classpath and the dex
  step, `res/` merged into the resource pipeline, `AndroidManifest.xml` merged, `jni/<abi>/*.so` into the
  packaged native libraries, `proguard.txt` into the rules.
- A dependency list per project, plus a one-tap fix when an import needs a library that is not there yet.

### SDK downloads inside the app
- The SDK screen installs **platforms**, **build-tools** and **platform-tools** from the phone, with a
  progress bar per component, **resume** for an interrupted download (a partial file is continued, not thrown
  away), **SHA-1 and SHA-256 verification** against the repository's own checksums, and an **ELF check** of the
  host architecture, so a Linux binary can never be installed as if it were usable on this phone.

### Download sources (link check)
- The **Download sources** screen lists **every address the app fetches from** — the SDK packages, the NDK
  archives, the artifact repositories, the terminal packages — and tests each of them **from this phone** on
  demand: a repository is asked about the artifact it is expected to serve, an archive is asked for its
  headers, and the row shows the status, the size, the time it took, or the reason it failed. A link is never
  marked working without an answer to show for it.

### Kotlin
- Kotlin is compiled by the **real Kotlin compiler** (`kotlinc`) on an optional on-device **OpenJDK 17**
  runtime: the runtime is installed from the *Kotlin runtime* screen, the jar is verified, and the compiler is
  cached, so later builds work offline.
- kotlinc's diagnostics are parsed in **both** of its formats — `e: File.kt: (12, 5): message` and
  `w: File.kt:12:5: message` — and appear as markers in the editor and as counted errors in the build result.

### Terminal
- The terminal runs a **real pseudoterminal** through the bundled `libtermux.so`, so prompts, line editing,
  colours and interactive programs work. If that library cannot be loaded on this install, the screen says so
  in one line and falls back to a line-wise shell instead of failing silently.

### Docs
- **Docs** lists the documents a project carries, read straight from the project folder: Markdown is rendered,
  other text files are shown as they are, a file with no text is refused with a sentence, and the editor is one
  tap away for anything that needs changing.

### Share import
- **Share a ZIP, a folder, a file or text to Nirvaq** from another app. A shared archive is unpacked and read
  for the marks of a real Android project (a manifest, an app module, a settings file) and only a folder that
  has them is taken over as a project; a single shared `.jar` / `.aar` goes into the library folder the build
  already reads; shared text is saved under a name you choose. Every row states what was actually received.

### C and C++
- The NDK screen shows what is installed, what the installed clang can target, how to install it, and it
  cross-compiles for **all four ABIs** (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`) from a single host
  toolchain.
- It also refuses, up front, an archive this device cannot unpack and says what to do instead — build the `.so`
  files on a computer, or let the **Native libraries** CI job do it (it cross-compiles all four ABIs with NDK
  r30 and puts them in `jniLibs/<abi>/`). A download that cannot work is not started, and a link that cannot
  be reached is reported as a message, not a crash.

### Git
- Commit, status, pull, push, branches and diffs through JGit, cloning with credentials (and through
  **Shizuku** when privileged operations are needed without root), and the commit identity is taken from your
  settings.

### The rest
- **Nirvaq AI**: a coding agent where you bring your own provider and key, with custom base URLs, model
  fetching and several keys per provider.
- **Logs**: an in-app log viewer with a level filter, the **system logcat** of this app, copy, share and clear.
- **Crash reports**: a crash of the IDE is caught, saved and shown with the trace and a copy button — in its
  own process, because the process that crashed is gone.
- **Annotation processors**: an in-app JSR 269 host runs the processors found in the dependency jars during
  the build, so the sources they generate are compiled like any other source.
- **Arabic-first interface**: fully translated, mirrored right to left in Arabic, with English, French,
  Spanish and Chinese, plus an on-device font catalogue and language/icon packs.
- **Device tools** on the phone: `dexdump`, `zipalign`, `aidl`, plus the App Manager screen.

## What this release fixes

- **The launch crash is gone.** `1.0.0` died at startup with
  `java.lang.NoClassDefFoundError: Failed resolution of: Landroidx/activity/ComponentActivity$2;`. The
  dependency resolver had settled on an older `androidx.lifecycle` because it compared versions as text
  (`"[2.5.1]" >= "2.6.2"` is true as a string and silently keeps the older jar), so `LifecycleEventObserver`
  never reached the dex and ART refused to load the activity. Versions are now compared as numbers, version
  ranges and constraints are skipped, and `resolve_deps.py` refuses to finish the closure with a stale runtime
  library (`activity ≥ 1.8.0`, `fragment ≥ 1.3.6`, `appcompat ≥ 1.6.1`, `core ≥ 1.13.1`, `lifecycle-common ≥ 2.6.2`).
- **The build now proves itself.** `verify_apk.py` parses `class_defs` out of every dex and asserts that
  `ComponentActivity$2`, `LifecycleEventObserver`, `AppCompatActivity`, `FragmentActivity` and `MainActivity`
  are really defined, then reports every superclass or interface in the `androidx`, `com.google.android`,
  `com.ahmaeddev` and shizuku graph that no dex defines. It runs as the last step of `build_apk.sh` and again
  in the workflow, so an APK that cannot load can no longer be published.
- **The version stamp is real.** `aapt2 link --version-code/--version-name` is ignored when the manifest already
  declares them, so earlier builds shipped as `versionCode 1` / `versionName 1.0.0` while the script claimed
  `4.0.x`. The build now rewrites the manifest it links, so the phone reports the version the build declares.
- **One APK per CPU, every one signed.** The pipeline used to leave `base.apk`, `unsigned.apk` and `aligned.apk`
  intermediates beside the signed APK, which is why an artifact was once a bundle of four files with an
  unsigned one among them. Those stages are now removed before the build ends, and each
  `nirvaq-4.0.1-<abi>.apk` is signed with `apksigner` and verified one by one.

## Install

1. Download the APK for your CPU from **Assets** above, or `nirvaq-4.0.1-universal.apk` if you are unsure.
2. Uninstall any older Nirvaq build first: every installation generates its own debug keystore, so a new build
   is not signed by the same key and cannot update an older install in place.
3. Open the file on the phone and allow *Install unknown apps* for your browser or file manager when Android
   asks.
4. Launch Nirvaq and grant **All files access**: projects live in shared storage so any file manager can reach
   them.
5. Tap **＋ → New project → ▶ Run** and the finished `<Project_Name>.apk` appears inside the project folder.

## Requirements

Android 9 (API 28) or newer, an ARM (`arm64-v8a` / `armeabi-v7a`) or x86 / x86_64 device, roughly 300 MB of
free storage, and **All files access**.

## Not in this build yet

Said plainly, so nobody goes looking for it:

- **Plugin add-ons**: the IDE can find a plugin APK through the package manager and read the manifest it
  carries, but there is no screen in this build that lists, installs or toggles plugins.
- **A crash list of other apps**: crashes reported to Nirvaq are received and stored, but a screen that lists
  them does not exist here; the IDE's own crash report is what the log screen shows.
- **A 32-bit host toolchain for C/C++**: no NDK release ships one, and the community 32-bit ARM host cannot be
  unpacked on a phone (a 256 MiB dictionary), so on 32-bit-only devices the `.so` files come from a computer or
  from the Native libraries CI job.

## License

Nirvaq's own source code is released under the [MIT License](nirvaq/LICENSE). © 2026 TENIx, developer Tanzir.
The licence covers the code, not the name: a modified build needs its own name, icon and application id.

Read the full documentation in the [repository README](../../README.md).
