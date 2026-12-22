# Third-party notices

## JetBrains Mono (bundled font)

`app/src/main/res/font/jetbrains_mono_regular.ttf`, `jetbrains_mono_medium.ttf` and `jetbrains_mono_bold.ttf`
are JetBrains Mono, Copyright 2020 The JetBrains Mono Project Authors, licensed under the SIL Open Font
License 1.1 (`licenses/JetBrainsMono-OFL.txt`). Used only for code: the editor, the symbol bar and log output.
Source: https://github.com/JetBrains/JetBrainsMono

## IBM Plex Sans Arabic (bundled font)

`app/src/main/res/font/plex_regular.ttf`, `plex_medium.ttf`, `plex_semibold.ttf` and `plex_bold.ttf`
are IBM Plex Sans Arabic, Copyright (c) 2017 IBM Corp., licensed under the SIL Open Font License 1.1.
The licence allows bundling the font inside an application; the full text is in
`licenses/IBMPlexSansArabic-OFL.txt`, and the font is not sold on its own.
Source: https://github.com/IBM/plex


## Java Compiler API (javax.annotation.processing, javax.lang.model, javax.tools)

Located in `app/src/main/java/javax/`. These are the real OpenJDK 17 `java.compiler` module sources
(GPL v2 with the Classpath Exception), shipped because Android does not provide the JSR 269 API
that annotation processors and ECJ's annotation-processing engine are written against.

Changes for Android (everything else is unmodified):
- `javax.tools.ToolProvider`: no module system / system compiler on Android; the methods return `null`.
- `javax.lang.model.SourceVersion`: `latestSupported()` is `RELEASE_8` (AhmaedDev Studio compiles at Java 8 level).
- `javax.tools.StandardJavaFileManager`: private interface helpers became package-visible statics
  (Java 8 source level); `var` / diamond-on-anonymous-class removed in `ElementScanner14`.
- `module-info.java` removed; `javax.annotation.processing.Generated` removed (Android's android.jar already provides it).

Licensed under GPLv2 + Classpath Exception: linking these classes into AhmaedDev Studio does not
change the MIT license of AhmaedDev Studio's own code.

## xz-java (bundled)

`app/src/main/java/org/tukaani/xz/` is the unmodified `org.tukaani.xz` package of XZ for Java 1.10
(https://tukaani.org/xz/java.html, https://github.com/tukaani-project/xz-java), 0BSD licensed (public-domain-equivalent).
It decodes the `.tar.xz` runtime archive, because Android has no xz decoder.

## OpenJDK runtime (downloaded on demand, not bundled in the APK)

Settings -> JVM runtime downloads an Android build of OpenJDK 17 from
https://github.com/AngelAuraMC/angelauramc-openjdk-build (release `download_jre17`, OpenJDK 17.0.19, built with the Android NDK).
OpenJDK is licensed under the GNU General Public License version 2 with the Classpath Exception; the full texts are inside the
downloaded runtime (`legal/`). The runtime runs as a separate process (like `aapt2`), it is not linked into AhmaedDev Studio, and AhmaedDev Studio's
own MIT license is unaffected. The files are verified against a pinned SHA-256 (see `JvmCatalog.java`) before they are installed.
Source code of that build: the repository above and https://github.com/openjdk/jdk17u.

## Eclipse Compiler for Java (ECJ) as a plain jar, and AhmaedDev Studio's JVM compiler jar (v2.1.7)
The APK now also carries `assets/jvm/ecj.jar`: the same ECJ 3.26.0 (EPL-2.0, https://www.eclipse.org/jdt/core/) that the app already
used, as a normal jar so it can run on the downloaded JVM runtime. `assets/jvm/ahmaeddev-jvmhost.jar` is built from AhmaedDev Studio's own
sources (MIT) plus the patched ECJ internal class `JavacCompatFactory` (EPL-2.0, see the file header). Neither jar contains the
`javax.*` (JSR 269) API: on the JVM that comes from the runtime's own `java.compiler` module (OpenJDK, GPLv2 + Classpath Exception).

## Others
ECJ (EPL-2.0), R8/D8 (BSD-3), apksig (Apache-2.0), JGit (EDL), SLF4J (MIT), Kotlin stdlib (Apache-2.0), AndroidX (Apache-2.0).

## Material Icon Theme

File-type icons in `res/drawable-*/ic_ft_*.png` are rendered from the SVG sources of
**Material Icon Theme** by Philipp Kief.

- Source: https://github.com/PKief/vscode-material-icon-theme
- Licence: MIT
- Changes: converted from SVG to PNG at five Android densities; no artwork altered.

```
MIT License

Copyright (c) 2023 Philipp Kief

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Termux terminal emulator (libtermux.so)

`app/src/main/cpp/termux/termux.c` and the `libtermux.so` under each
`app/src/main/jniLibs/<abi>/` are from the Termux terminal emulator,
Copyright (c) Termux contributors, licensed under the GNU General Public
License version 3 (GPLv3). The file is verbatim upstream
(`terminal-emulator/src/main/jni/termux.c`, termux-app v0.119.0-beta.3) and is
built for `arm64-v8a`, `armeabi-v7a`, `x86` and `x86_64` by
`.github/workflows/native-so.yml` with the Android NDK's clang, exactly as the
upstream `Android.mk` does: one module, `libtermux`, one source file.
Source: https://github.com/termux/termux-app
Licence text: https://www.gnu.org/licenses/gpl-3.0.txt
