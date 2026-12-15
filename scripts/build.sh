#!/usr/bin/env bash
# Builds the APK with the same stages the app runs on the phone:
# aapt2 compile/link → ECJ → D8 → package → zipalign → apksigner.
set -euo pipefail
cd "$(dirname "$0")/.."

: "${ANDROID_HOME:?set ANDROID_HOME to an Android SDK}"
BT=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
PLATFORM=$(ls -d "$ANDROID_HOME"/platforms/android-* | sort -V | tail -1)
JAR="$PLATFORM/android.jar"
SRC=app/src/main
OUT=build
KEY=${KEYSTORE:-debug.keystore}

rm -rf "$OUT" && mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/res"

echo "== 1/6 resources"
"$BT/aapt2" compile --dir "$SRC/res" -o "$OUT/res.zip"
sed "s#<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\"#<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\" package=\"com.ahmaeddev.studio\"#" \
  "$SRC/AndroidManifest.xml" > "$OUT/AndroidManifest.xml"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$JAR" --manifest "$OUT/AndroidManifest.xml" \
  -R "$OUT/res.zip" --java "$OUT/gen" --auto-add-overlay

echo "== 2/6 java"
find "$SRC/java" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
java -jar libs/ecj-3.26.0.jar -source 8 -target 8 -proc:none -nowarn \
  -d "$OUT/classes" -cp "$JAR:$(echo libs/*.jar | tr ' ' ':')" @"$OUT/sources.txt"

echo "== 3/6 dex"
java -cp libs/r8-8.2.42.jar com.android.tools.r8.D8 --min-api 21 --lib "$JAR" \
  --output "$OUT" $(find "$OUT/classes" -name '*.class')

echo "== 4/6 package"
APKABS="$(pwd)/$OUT/unsigned.apk"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT" && zip -q -X unsigned.apk classes.dex)

# The dependency jars carry resources their own code loads at runtime: ECJ's message bundles
# (.properties) and its parser tables (.rsc). Without them the on-device compiler dies with
# MissingResourceException, so they are part of the package, not an extra.
python3 scripts/jarres.py "$OUT/jarres" libs/*.jar > /dev/null
(cd "$OUT/jarres" && find . -type f | sed 's|^\./||' > /tmp/jarres.txt && zip -q -X "$APKABS" -@ < /tmp/jarres.txt)
echo "   jar resources: $(wc -l < /tmp/jarres.txt)"

# assets: the ARM build tools (aapt2, android.jar) the app runs on the phone
if [ -d "$SRC/assets" ]; then
  (cd "$SRC" && find assets -type f > /tmp/assets.txt && zip -q -X "$APKABS" -@ < /tmp/assets.txt)
  echo "   assets: $(wc -l < /tmp/assets.txt) files"
fi

# native libraries: stored, page-aligned by zipalign -p
if [ -d "$SRC/jniLibs" ]; then
  rm -rf "$OUT/lib" && mkdir -p "$OUT/lib" && cp -r "$SRC/jniLibs"/* "$OUT/lib/"
  (cd "$OUT" && find lib -name '*.so' > libs.txt && zip -q -X -0 unsigned.apk -@ < libs.txt)
fi

echo "== 5/6 align"
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo "== 6/6 sign"
if [ ! -f "$KEY" ]; then
  keytool -genkeypair -keystore "$KEY" -alias androiddebugkey -storepass android -keypass android \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
fi
"$BT/apksigner" sign --ks "$KEY" --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias androiddebugkey --out "$OUT/AhmaedDevStudio-debug.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify "$OUT/AhmaedDevStudio-debug.apk"
echo "built: $OUT/AhmaedDevStudio-debug.apk"
