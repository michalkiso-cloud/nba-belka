#!/bin/bash
# Budowanie APK bez Android SDK (np. w chmurze Claude, gdzie dl.google.com jest zablokowane):
# pakiety Ubuntu (aapt, dalvik-exchange, zipalign, apksigner, android-sdk-platform-23, openjdk-8)
# + z Maven Central: robolectric android-all (zasoby i API frameworku) i retrolambda (lambdy → Java 7, bo dx ich nie zna).
# Użycie: bash tools/build_apt.sh NBA-Belka.apk   (klucz: $KS, domyślnie $HOME/android/nbatv.keystore, hasło „android”)
set -euo pipefail
R="$(cd "$(dirname "$0")/.." && pwd)"
TC=${TC:-/tmp/tc}; B=${B:-/tmp/bld}; OUT="$(realpath -m "${1:-NBA-Belka.apk}")"
KS=${KS:-$HOME/android/nbatv.keystore}
M=https://repo1.maven.org/maven2
if ! command -v aapt >/dev/null; then
  DEBIAN_FRONTEND=noninteractive apt-get install -y -qq aapt zipalign apksigner dalvik-exchange android-sdk-platform-23 openjdk-8-jdk-headless
fi
mkdir -p "$TC"
[ -f "$TC/android-all.jar" ] || curl -sfo "$TC/android-all.jar" $M/org/robolectric/android-all/13-robolectric-9030017/android-all-13-robolectric-9030017.jar
[ -f "$TC/retrolambda.jar" ] || curl -sfo "$TC/retrolambda.jar" $M/net/orfjackal/retrolambda/retrolambda/2.5.7/retrolambda-2.5.7.jar
AJ=$TC/android-all.jar; A23=$(ls /usr/lib/android-sdk/platforms/*/android.jar | head -1)
J8=/usr/lib/jvm/java-8-openjdk-amd64/bin/java
rm -rf "$B" && mkdir -p "$B"/{gen,cls,cls7,dex}
aapt package -f -M "$R/AndroidManifest.xml" -S "$R/res" -A "$R/assets" -I "$AJ" -J "$B/gen" -F "$B/base.apk" \
  --min-sdk-version 26 --target-sdk-version 33
javac -nowarn -Xlint:-options --release 8 -encoding UTF-8 -classpath "$AJ" -d "$B/cls" $(find "$R/src" "$B/gen" -name '*.java')
JAVA_TOOL_OPTIONS= "$J8" -Dretrolambda.inputDir="$B/cls" -Dretrolambda.outputDir="$B/cls7" \
  -Dretrolambda.classpath="$B/cls:$A23" -Dretrolambda.defaultMethods=true \
  -javaagent:"$TC/retrolambda.jar" -jar "$TC/retrolambda.jar" >/dev/null
(cd "$B/cls7" && jar cf ../classes.jar .)
JAVA_TOOL_OPTIONS= dalvik-exchange --dex --min-sdk-version=26 --output="$B/dex/classes.dex" "$B/classes.jar"
cp "$B/base.apk" "$B/unsigned.apk" && (cd "$B/dex" && zip -q ../unsigned.apk classes.dex)
zipalign -f -p 4 "$B/unsigned.apk" "$B/aligned.apk"
[ -f "$KS" ] || { mkdir -p "$(dirname "$KS")"; keytool -genkeypair -keystore "$KS" -storepass android -keypass android \
  -alias nbatv -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=NBA TV,O=Private,C=PL" >/dev/null 2>&1; }
apksigner sign --ks "$KS" --ks-pass pass:android --key-pass pass:android --out "$OUT" "$B/aligned.apk"
apksigner verify "$OUT" && echo "OK: $OUT"
