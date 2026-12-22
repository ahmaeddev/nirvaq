#!/bin/bash
# Full on-host build of AhmaedDev Studio: resources -> R -> compile -> dex -> sign
set -e
cd "$(dirname "$0")"
ROOT=$(pwd)
JDK=/usr/lib/jvm/java-17-openjdk-amd64/bin
BT=/scratch/work/sdk/bt
SRC=nirvaq/app/src/main
# the version this build stamps, and the label the per-ABI APKs carry
VCODE=41
VNAME=4.0.1
AARJARS=$(find deps_jars -name "*.jar"  | tr '\n' ':')
# kotlin-stdlib is committed in libs/ now (the workflow used to download it into deps_jars,
# which was the one step that could still die on a 429 from Maven Central), so keep it on the
# compiler's classpath too: the dexer already picks it up through libs/*.jar
KSTD=$(ls libs/kotlin-stdlib-*.jar 2>/dev/null | head -1)
# androidx.annotation is not in the resolver closure: its POM publishes an empty aggregator
# jar, while the interface calls use @NonNull, so the committed jar is compiled in from libs/.
ANNO=$(ls libs/annotation-jvm-*.jar 2>/dev/null | head -1)
CP="android.jar:${AARJARS}libs/shizuku-api-13.1.5.jar:libs/shizuku-provider-13.1.5.jar:libs/org.eclipse.jgit-5.13.0.202109080827-r.jar:libs/slf4j-api-1.7.36.jar:libs/slf4j-nop-1.7.36.jar:libs/ecj-3.26.0.jar:libs/r8-8.2.42.jar:libs/apksig-8.2.2.jar${KSTD:+:$KSTD}${ANNO:+:$ANNO}"
rm -rf apkout /tmp/gen /tmp/cls3 && mkdir -p apkout /tmp/cls3

echo "== toolchain"
$JDK/java -version 2>&1 | head -1
echo "aapt2: $($BT/aapt2 version 2>&1 | head -1)"

echo "== 1/5 resources"
# aapt2 link --version-code/--version-name is ignored when the manifest already declares
# them, so the temporary manifest is rewritten instead: the shipped APK used to stay on the
# manifest's 1 / 1.0.0 while the pipelined claimed 4.0.x
sed -e 's#<manifest xmlns:android="http://schemas.android.com/apk/res/android"#<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.ahmaeddev.studio"#' \
    -e "s#android:versionCode=\"[0-9]*\"#android:versionCode=\"$VCODE\"#" \
    -e "s#android:versionName=\"[^\"]*\"#android:versionName=\"$VNAME\"#" \
    $SRC/AndroidManifest.xml > /tmp/AM.xml
$BT/aapt2 compile --dir $SRC/res -o /tmp/res.zip
# library resources: a Material/ConstraintLayout widget needs its own attrs and styles at link time
rm -rf /tmp/aarres && mkdir -p /tmp/aarres
for d in deps_res/*/res; do n=$(echo $d | cut -d/ -f2); $BT/aapt2 compile --dir $d -o /tmp/aarres/$n.zip 2>/dev/null || true; done
$BT/aapt2 link -I android.jar --manifest /tmp/AM.xml -o apkout/base.apk --java /tmp/gen \
  --min-sdk-version 28 --target-sdk-version 28 --version-code $VCODE --version-name $VNAME \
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
  -cp /scratch/work/sdk/bt/lib/d8.jar com.android.tools.r8.D8 --lib android.jar --min-api 26 --output apkout --release \
  $(find /tmp/cls3 -name '*.class') \
  $(ls libs/*.jar 2>/dev/null) \
  $(find deps_jars -name "*.jar")

echo "== 4/5 package + align (a separate APK per ABI)"
cd apkout
cp base.apk unsigned-common.apk
zip -q -X unsigned-common.apk classes*.dex
# targetSdk 30+ requires resources.arsc stored uncompressed and 4-byte aligned
[ -f resources.arsc ] && zip -q -X -0 unsigned-common.apk resources.arsc || true
# resources that live inside the dependency jars: ECJ's message bundles and the service files.
# Without them the on-device compiler dies with MissingResourceException at build time.
rm -rf jarres && mkdir jarres
[ -f ../jarres.py ] || [ -f jarres.py ] || { echo "jarres.py not found - skipping jar resources"; }
{ [ -f ../jarres.py ] && python3 ../jarres.py jarres ../libs/ecj-3.26.0.jar \
  ../libs/org.eclipse.jgit-5.13.0.202109080827-r.jar ../libs/slf4j-api-1.7.36.jar \
  ../libs/slf4j-nop-1.7.36.jar ../libs/r8-8.2.42.jar ../libs/apksig-8.2.2.jar ; } || echo "jar resources skipped"
(cd jarres && find . -type f | sed 's|^\./||' > /tmp/jarres.txt && zip -q -X ../unsigned-common.apk -@ < /tmp/jarres.txt)

JNI=$ROOT/$SRC/jniLibs
echo "jniLibs: $JNI  exists=$([ -d "$JNI" ] && echo yes || echo no)"
[ -d "$JNI" ] || { echo "ERROR: native tools missing - the APK would be useless without them"; exit 1; }

# One APK per ABI, each signed, plus one universal APK. A single APK carrying four
# instruction sets is about 64 MB, of which 19 MB is native code a given phone can never
# execute, and it cannot be installed on a device whose ABI is missing from it.
ABIS=""
for d in "$JNI"/*; do [ -d "$d" ] && ABIS="$ABIS $(basename "$d")"; done
echo "abis:$ABIS"
PACKED=""
for abi in universal $ABIS; do
  if [ "$abi" = universal ]; then LIST="$ABIS"; else LIST="$abi"; fi
  cp unsigned-common.apk "unsigned-$abi.apk"
  APRJ=$(pwd)/unsigned-$abi.apk
  # native libraries stored uncompressed, then page-aligned by zipalign -p,
  # which is what extractNativeLibs="false" requires
  rm -rf /tmp/nativelib && mkdir -p /tmp/nativelib/lib
  for a in $LIST; do cp -r "$JNI/$a" "/tmp/nativelib/lib/$a"; done
  (cd /tmp/nativelib && find . -name "*.so" | sed 's|^\./||' > /tmp/libs.txt && zip -q -X -0 "$APRJ" -@ < /tmp/libs.txt)
  echo "  $abi: $(wc -l < /tmp/libs.txt) native file(s), abi dirs:$(echo $LIST | sed 's/^/ /')"
  $BT/zipalign -f -p 4 "unsigned-$abi.apk" "aligned-$abi.apk"
  PACKED="$PACKED $abi"
done

echo "== 5/5 sign every APK"
[ -f debug.keystore ] || $JDK/keytool -genkeypair -keystore debug.keystore -alias androiddebugkey -storepass android -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US" > /dev/null 2>&1
for abi in $PACKED; do
  OUT="nirvaq-$VNAME-$abi.apk"
  PATH=$JDK:$PATH $BT/apksigner sign --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --ks debug.keystore --ks-pass pass:android \
    --key-pass pass:android --ks-key-alias androiddebugkey --out "$OUT" "aligned-$abi.apk"
  PATH=$JDK:$PATH $BT/apksigner verify "$OUT" || { echo "REFUSING: $OUT has no valid signature"; exit 1; }
  echo "  signed $OUT  $(stat -c%s "$OUT") bytes"
done
echo "SIGNED OK"

echo "== 6/6 verify - the dex must really contain what the app needs"
cd "$ROOT"
for apk in apkout/nirvaq-*.apk; do
  python3 verify_apk.py "$apk" \
    'Landroidx/activity/ComponentActivity$2;' \
    'Landroidx/lifecycle/LifecycleEventObserver;' \
    'Landroidx/appcompat/app/AppCompatActivity;' \
    'Landroidx/fragment/app/FragmentActivity;' \
    'Lcom/ahmaeddev/studio/ide/MainActivity;'
done

echo "== 7/7 drop the intermediates, so apkout/ holds signed APKs only"
cd "$ROOT/apkout"
# this is what put an unsigned APK into the published artifact: the aapt2 link output and
# the unsigned/aligned stages used to live here too
rm -f base.apk unsigned-common.apk unsigned-*.apk aligned-*.apk
ls -la *.apk
