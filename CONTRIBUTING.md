# Contributing

## Before you start

Read `docs/architecture.md`. The build pipeline is the part that breaks most often, and it has one
rule: **every stage must be a real tool invocation**, not a reimplementation of one.

## Getting set up

```bash
git clone https://github.com/ahmaeddev/studio.git
cd studio
./scripts/fetch-libs.sh
./scripts/build.sh
```

A full build takes about 40 seconds on a laptop and about two minutes on a phone.

## What a good change looks like

- **One concern per commit.** A layout fix and a build fix do not belong in the same commit.
- **Strings live in `res/values/strings.xml`.** A user-visible literal inside Java is a bug. Every
  new string needs the four translations (`values-ar`, `-fr`, `-es`, `-zh`).
- **Never invent a library version.** Read it from Maven Central, and pin it in `scripts/fetch-libs.sh`.
- **Test on a device.** The pipeline touches `aapt2`, `d8` and `apksigner`; an emulator is not enough.

## Reporting a bug

Open an issue with: the device model and Android version, the exact error text, and whether the
build panel's **Problems** tab shows a file and line. That last one turns a report into a fix.
