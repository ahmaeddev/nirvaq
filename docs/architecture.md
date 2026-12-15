# Architecture

## The pipeline

A build is six stages. Each one is a separate tool, invoked with the arguments the Android build
tools expect; none of them is reimplemented in Java.

```
resources   aapt2 compile --dir res  →  res.zip
            aapt2 link --manifest … -I android.jar -R res.zip --java gen/
java        ECJ  -source 8 -target 8  -d classes/  (@sources)
kotlin      kotlin-compiler on the bundled JDK  (only when the project has .kt files)
native      clang from the arm64 NDK  →  jniLibs/<abi>/*.so   (only when the project has .cpp)
dex         D8   --min-api 21 --lib android.jar  →  classes.dex
package     zip  classes.dex + lib/<abi>/*.so  (native libraries stored, page aligned)
sign        apksigner  v1 + v2 + v3
```

`BuildEngine` drives the stages, emits `onStage` and `onLog` events, and can be cancelled between
any two of them. The build panel renders those events: a stage row per step, a live download strip
for Maven, and clickable diagnostics at the end.

### Why ECJ and not javac

Android has no `jdk.compiler` module, so `javax.tools.JavaCompiler` does not exist on the device.
ECJ is a complete Java compiler that runs on ART, and it is what the app ships.

### Why the jar resources matter

ECJ and R8 load `.properties`, `parser*.rsc` and `META-INF/services` files from their own jars at
runtime. An APK that carries only classes dies with `MissingResourceException` on the first build.
`jarres.py` copies those files in; treat it as part of the build, not a workaround.

## The editor

`CodeEditText` owns the text and the spans. `Highlighter` applies colour spans for the language of
the file (22 languages, a keyword table per language). `JavaCompleter` and `XmlCompleter` propose
completions from `ClassIndex` (classes inside `android.jar` and the project's jars) and from the
project's own sources. `Navigator` answers go-to-definition and find-usages by scanning the
sources, so it works before the first build.

## Native code

`app/src/main/cpp/ahmaedcore.cpp` is compiled by the NDK into `libahmaedcore.so` for `arm64-v8a`
and `armeabi-v7a`. It provides SHA-256 and the literal text scan used by find-and-replace.
`NativeCore` loads it and falls back to a Java implementation when the library is absent, so a
device without a matching ABI still works.

## Plugins

A plugin is a separate APK with a marker activity:

```xml
<activity android:name=".PluginActivity" android:exported="true">
    <intent-filter>
        <action android:name="com.ahmaeddev.studio.action.PLUGIN" />
    </intent-filter>
    <meta-data android:name="com.ahmaeddev.studio.plugin.manifest"
               android:value='{"name":"…","developer":"…","contributions":{…}}' />
</activity>
```

The IDE reads the manifest, never the code, and applies the contributions of enabled plugins only.
