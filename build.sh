#!/bin/bash
# Builds ambient.apk with the Android SDK tools directly (no Gradle or Android Studio).
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_HOME:-$(brew --prefix)/share/android-commandlinetools}"
BT="$SDK/build-tools/36.1.0"
JAR="$SDK/platforms/android-34/android.jar"
OUT=build

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

[ -f app/res/drawable-nodpi/banner.png ] || java tools/Art.java app/res/drawable-nodpi

"$BT/aapt2" compile --dir app/res -o "$OUT/res.zip"
"$BT/aapt2" link -I "$JAR" --manifest app/AndroidManifest.xml --java "$OUT/gen" \
    --min-sdk-version 22 --target-sdk-version 30 -o "$OUT/base.apk" "$OUT/res.zip"

javac -nowarn --release 11 -XDstringConcat=inline -classpath "$JAR" -d "$OUT/classes" \
    $(find app/src "$OUT/gen" -name '*.java')
"$BT/d8" --min-api 22 --lib "$JAR" --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')

cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT/dex" && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

# A local signing key. Keep it: updates must be signed with the same key.
KS=signing.keystore
[ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -storepass android -keypass android \
    -alias ambient -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Ambient" >/dev/null 2>&1
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --out ambient.apk "$OUT/aligned.apk"
echo "Built $(pwd)/ambient.apk"
