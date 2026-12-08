#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
SDK=$HOME/android/sdk
BT=$SDK/build-tools/35.0.0
JAR=$SDK/platforms/android-34/android.jar
rm -rf build && mkdir -p build/res build/classes build/gen

$BT/aapt2 compile --dir res -o build/res/res.zip
$BT/aapt2 link -o build/base.apk -I "$JAR" --manifest AndroidManifest.xml -A assets \
  --java build/gen build/res/res.zip --min-sdk-version 26 --target-sdk-version 33

javac -nowarn -Xlint:-options --release 8 -encoding UTF-8 -classpath "$JAR" \
  -d build/classes $(find src build/gen -name '*.java')

(cd build/classes && jar cf ../classes.jar .)
$BT/d8 --release --min-api 26 --lib "$JAR" --output build build/classes.jar

cp build/base.apk build/unsigned.apk
(cd build && zip -q unsigned.apk classes.dex)
$BT/zipalign -f -p 4 build/unsigned.apk build/aligned.apk

KS=$HOME/android/nbatv.keystore
[ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -storepass android -keypass android \
  -alias nbatv -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=NBA TV,O=Private,C=PL" >/dev/null 2>&1
$BT/apksigner sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out "${1:-MediaTest.apk}" build/aligned.apk
$BT/apksigner verify "${1:-MediaTest.apk}" && echo OK
