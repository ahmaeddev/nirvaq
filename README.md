<div align="center">

<img src="docs/screens/mark.png" width="120" alt="Nirvaq">

# Nirvaq

**An Android IDE that runs on the phone.**

Write Java, Kotlin, C++ and Dart. Build, sign and install a real APK — on the device, offline,
with no desktop in the loop.

[![Build APK](https://github.com/ahmaeddev/nirvaq/actions/workflows/build-apk.yml/badge.svg)](https://github.com/ahmaeddev/nirvaq/actions/workflows/build-apk.yml)
[![Release](https://img.shields.io/github/v/release/ahmaeddev/nirvaq?include_prereleases)](https://github.com/ahmaeddev/nirvaq/releases)
[![Licence](https://img.shields.io/badge/licence-MIT-6EE7B7)](LICENSE)

</div>

<p align="center">
  <img src="docs/screens/projects.png" width="240" alt="Projects">
  <img src="docs/screens/editor.png" width="240" alt="Editor">
  <img src="docs/screens/build.png" width="240" alt="Build">
</p>

<p align="center">
  <img src="docs/screens/build-success.png" width="240" alt="Build succeeded">
  <img src="docs/screens/actions.png" width="240" alt="New project menu">
</p>

## Why Nirvaq

Every Android IDE that runs on a phone makes the same promise and hits the same wall: the build
tools were written for a desktop. Nirvaq does not hide that — it ships the tools.

`aapt2`, ECJ, the Kotlin compiler, D8/R8 and `apksigner` are bundled for ARM, and a JDK 17 runtime
downloads once and stays. The result is a build that produces the same APK a desktop would, with
the same stages, on the phone you are holding.

## What it does

| | |
|---|---|
| **Build** | aapt2 resource compile and link · ECJ · Kotlin · D8/R8 · APK and AAB · v1/v2/v3 signing |
| **Languages** | Java and Kotlin compiled · C/C++ through the NDK · Dart, Python, JS, TS, Go, Rust, C#, Swift, Ruby, PHP, SQL and Shell edited with full highlighting |
| **Editor** | 22 languages · Java and XML completion · lint · formatter · rename, extract method, organise imports · go-to-definition · find usages · code generation |
| **Projects** | four templates · modules · variants and flavours · ProGuard · Maven resolution · annotation processing · `jniLibs` |
| **Tools** | Logcat · keystore manager · Git with branches and diffs · project store · AI assistant with 35 tools |
| **Craft** | five UI languages with a direction switch · bundled IBM Plex Sans Arabic and JetBrains Mono · crash screen with copy · every action carries an icon |

## Install

Download the APK from [Releases](https://github.com/ahmaeddev/nirvaq/releases) and open it.
Android 6.0 or newer, ARM. Nothing else is required — the first Kotlin build downloads the JVM
runtime once.

## Build it yourself

```bash
git clone https://github.com/ahmaeddev/nirvaq.git && cd nirvaq
./scripts/fetch-libs.sh     # ECJ, JGit, R8, apksig — real versions from Maven Central
./scripts/build.sh          # aapt2 → ECJ → D8 → package → align → sign
```

CI builds every push and publishes a release on every tag: `.github/workflows/`.

## Architecture

`docs/architecture.md` explains the six build stages, why ECJ and not `javac` (Android has no
`jdk.compiler`), why jar resources must be packaged, and how the plugin contract works.

```
app/src/main/
├── java/com/ahmaeddev/studio/
│   ├── build/    the pipeline and its tools
│   ├── editor/   the code editor
│   ├── assist/   navigation, completion, code generation
│   ├── ai/       the assistant and its tools
│   ├── store/    the project browser
│   ├── plugins/  add-ons as separate APKs
│   └── jvm/      the on-device JDK
├── cpp/          libahmaedcore.so — hashing and text scanning
├── res/          22 languages of UI, 31 file-type icons
└── assets/       the ARM build tools
```

## Contributing

Issues and pull requests are welcome. Start with `CONTRIBUTING.md` — it is short and it is the
reason builds stay green: one concern per commit, every string in `strings.xml`, never invent a
library version, test on a device.

Good first issues are labelled [`good first issue`](https://github.com/ahmaeddev/nirvaq/labels/good%20first%20issue).

## Licence

MIT. Third-party components and their licences are in `THIRD_PARTY_NOTICES.md`.
