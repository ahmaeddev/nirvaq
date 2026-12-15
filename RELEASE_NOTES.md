## Nirvaq 1.0.0

The first release: a complete Android build chain that runs on the phone.

### Build

- `aapt2` resource compile and link, bundled for `arm64-v8a`, `armeabi-v7a` and `x86_64`
- ECJ for Java, the official Kotlin compiler, D8 and R8 for dexing
- APK and AAB output, v1 + v2 + v3 signing, a keystore manager with export
- Build variants and flavours, modules, ProGuard rules, annotation processing, `jniLibs`
- Maven resolution with a live download strip, and a stage list with per-stage timings
- **C/C++ through the NDK** — `.cpp` in the project compiles to `lib<name>.so` for four ABIs

### Editor

- Syntax highlighting for 22 languages, completion for Java and Android XML
- Rename, extract method, organise imports, go-to-definition, find usages
- Code generation for getters, setters and constructors
- Formatter, find and replace with regular expressions, unlimited undo

### Around the editor

- **Project store** fed by the GitHub search API, with a real compatibility verdict per project
- **Plugins** installed as separate APKs, contributing templates, snippets and libraries
- Git: clone, commit, branches, diffs
- Logcat, install and share, project export
- Crash screen with a copy button instead of a silent exit

### Craft

- Five UI languages — English, Arabic, French, Spanish, Chinese — with a manual direction switch
- Bundled IBM Plex Sans Arabic and JetBrains Mono; no system font anywhere
- 31 file-type icons, every action carries an icon, 48 dp touch targets

### Known limits

- Kotlin needs the JVM runtime (about 25 MB, downloaded once) and the compiler (about 65 MB)
- C/C++ compilation needs a 64-bit device; the NDK ships no 32-bit host build
- Dart is edited and highlighted, not compiled — there is no Dart SDK for Android hosts

**Install:** open the APK below. Android 6.0+, ARM.
