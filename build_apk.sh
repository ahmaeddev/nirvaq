#!/bin/bash
# Full on-host build of AhmaedDev Studio: resources -> R -> compile -> dex -> sign
set -e
cd "$(dirname "$0")"
ROOT=$(pwd)
JDK=/scratch/work/jdk-17.0.13+11/bin
BT=/scratch/work/sdk/android-14
SRC=nirvaq/app/src/main
AARJARS=$(find deps_jars -name "*.jar"  | tr '\n' ':')
CP="sdk/android.jar:${AARJARS}libs/shizuku-api-13.1.5.jar:libs/shizuku-provider-13.1.5.jar:libs/org.eclipse.jgit-5.13.0.202109080827-r.jar:libs/slf4j-api-1.7.36.jar:libs/slf4j-nop-1.7.36.jar:libs/ecj-3.26.0.jar:libs/r8-8.2.42.jar:libs/apksig-8.2.2.jar"
rm -rf apkout /tmp/gen /tmp/cls3 && mkdir -p apkout /tmp/cls3

echo "== toolchain"
$JDK/java -version 2>&1 | head -1
echo "aapt2: $($BT/aapt2 version 2>&1 | head -1)"

echo "== 1/5 resources"
sed 's#<manifest xmlns:android="http://schemas.android.com/apk/res/android"#<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.ahmaeddev.studio"#' $SRC/AndroidManifest.xml > /tmp/AM.xml
$BT/aapt2 compile --dir $SRC/res -o /tmp/res.zip
# library resources: a Material/ConstraintLayout widget needs its own attrs and styles at link time
rm -rf /tmp/aarres && mkdir -p /tmp/aarres
for d in deps_res/*/res; do n=$(echo $d | cut -d/ -f2); $BT/aapt2 compile --dir $d -o /tmp/aarres/$n.zip 2>/dev/null || true; done
$BT/aapt2 link -I sdk/android.jar --manifest /tmp/AM.xml -o apkout/base.apk --java /tmp/gen \
  --min-sdk-version 28 --target-sdk-version 28 --version-code 41 --version-name 4.0.1 \
  -A $SRC/assets --auto-add-overlay --extra-packages $(python3 - <<'PY'
import os,re,zipfile
pk=[]
for f in os.listdir('deps'):
    if not f.endswith('.aar'): continue
    try:
        with zipfile.ZipFile(os.path.join('deps',f)) as z:
            t=z.read('AndroidManifest.xml').decode('utf-8','ignore')
            m=re.search(r'package="([\w.]+)"',t)
            if m: pk.append(m.group(1))
    except Exception: pass
print(':'.join(sorted(set(pk))))
PY
) $(for z in /tmp/aarres/*.zip; do echo -n "-R $z "; done) /tmp/res.zip

echo "== 2/5 java (com + org + javax, the real file set)"
find $SRC/java/com $SRC/java/org $SRC/java/javax -name "*.java" > /tmp/f3.txt
echo "/tmp/gen/com/ahmaeddev/studio/R.java" >> /tmp/f3.txt
# the R classes generated for the library packages (aapt2 --extra-packages) must be compiled too
find /tmp/gen/androidx /tmp/gen/com/google -name "*.java" 2>/dev/null >> /tmp/f3.txt
env -u JAVA_TOOL_OPTIONS $JDK/java -Xmx520m -Xss2m -XX:MaxMetaspaceSize=192m \
  -XX:CompressedClassSpaceSize=24m -XX:ReservedCodeCacheSize=48m \
  -jar libs/ecj-3.26.0.jar -source 8 -target 8 -proc:none -nowarn -d /tmp/cls3 -cp "$CP" @/tmp/f3.txt
echo "   classes: $(find /tmp/cls3 -name '*.class' | wc -l)  (javax: $(find /tmp/cls3/javax -name '*.class' | wc -l))"

echo "== 3/5 dex"
env -u JAVA_TOOL_OPTIONS $JDK/java -Xmx950m -XX:MaxMetaspaceSize=192m -XX:CompressedClassSpaceSize=24m \
  -cp $BT/lib/d8.jar com.android.tools.r8.D8 --lib sdk/android.jar --min-api 26 --output apkout --release \
  $(find /tmp/cls3 -name '*.class') \
  $(ls libs/*.jar 2>/dev/null) \
  $(find deps_jars -name "*.jar")

echo "== 4/5 package + align"
cd apkout
cp base.apk unsigned.apk
zip -q -X unsigned.apk classes*.dex
# targetSdk 30+ requires resources.arsc stored uncompressed and 4-byte aligned
[ -f resources.arsc ] && zip -q -X -0 unsigned.apk resources.arsc || true
# resources that live inside the dependency jars: ECJ's message bundles and the service files.
# Without them the on-device compiler dies with MissingResourceException at build time.
rm -rf jarres && mkdir jarres
[ -f ../jarres.py ] || [ -f jarres.py ] || { echo "jarres.py not found - skipping jar resources"; }
{ [ -f ../jarres.py ] && python3 ../jarres.py jarres ../libs/ecj-3.26.0.jar \
  ../libs/org.eclipse.jgit-5.13.0.202109080827-r.jar ../libs/slf4j-api-1.7.36.jar \
  ../libs/slf4j-nop-1.7.36.jar ../libs/r8-8.2.42.jar ../libs/apksig-8.2.2.jar ; } || echo "jar resources skipped"
(cd jarres && find . -type f | sed 's|^\./||' > /tmp/jarres.txt && zip -q -X ../unsigned.apk -@ < /tmp/jarres.txt)
# native libraries (libahmaedcore.so): stored uncompressed, then page-aligned by zipalign -p,
# which is what extractNativeLibs="false" requires.
JNI=$ROOT/$SRC/jniLibs
echo "jniLibs: $JNI  exists=$([ -d "$JNI" ] && echo yes || echo no)"
[ -d "$JNI" ] || { echo "ERROR: native tools missing - the APK would be useless without them"; exit 1; }
if [ -d "$JNI" ]; then
  APKABS=$(pwd)/unsigned.apk
  rm -rf /tmp/nativelib && mkdir -p /tmp/nativelib/lib && cp -r "$JNI"/* /tmp/nativelib/lib/
  (cd /tmp/nativelib && find . -name "*.so" | sed 's|^\./||' > /tmp/libs.txt && zip -q -X -0 "$APKABS" -@ < /tmp/libs.txt)
  echo "native: $(wc -l < /tmp/libs.txt) library file(s)"
fi
$BT/zipalign -f -p 4 unsigned.apk aligned.apk

echo "== 5/5 sign"
[ -f debug.keystore ] || $JDK/keytool -genkeypair -keystore debug.keystore -alias androiddebugkey -storepass android -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US" > /dev/null 2>&1
PATH=$JDK:$PATH $BT/apksigner sign --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --ks debug.keystore --ks-pass pass:android \
  --key-pass pass:android --ks-key-alias androiddebugkey --out AhmaedDevStudio-debug.apk aligned.apk
PATH=$JDK:$PATH $BT/apksigner verify AhmaedDevStudio-debug.apk && echo "SIGNED OK"
ls -la AhmaedDevStudio-debug.apk

echo "== 6/6 verify - the dex must really contain what the app needs"
cd "$ROOT"
python3 verify_apk.py apkout/AhmaedDevStudio-debug.apk \
  'Landroidx/activity/ComponentActivity$2;' \
  'Landroidx/lifecycle/LifecycleEventObserver;' \
  'Landroidx/appcompat/app/AppCompatActivity;' \
  'Landroidx/fragment/app/FragmentActivity;' \
  'Lcom/ahmaeddev/studio/ide/MainActivity;'
