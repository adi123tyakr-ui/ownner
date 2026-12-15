#!/usr/bin/env bash
# Builds CleanGuard without Gradle: aapt + javac + dx + zipalign + apksigner.
#   apt install aapt apksigner zipalign dalvik-exchange   (plus a JDK 17+)
#   ./build.sh   ->  build/cleanguard.apk
set -euo pipefail
cd "$(dirname "$0")"
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS || true
AJ="${ANDROID_JAR:-$HOME/.cache/cleanguard/android-all.jar}"
if [ ! -s "$AJ" ]; then
  mkdir -p "$(dirname "$AJ")"
  curl -fL -o "$AJ" https://repo1.maven.org/maven2/org/robolectric/android-all/14-robolectric-10818077/android-all-14-robolectric-10818077.jar
fi
KS="${CLEANGUARD_KEYSTORE:-$HOME/.android/cleanguard-debug.keystore}"
if [ ! -f "$KS" ]; then
  mkdir -p "$(dirname "$KS")"
  keytool -genkeypair -keystore "$KS" -storepass android -keypass android -alias key -dname "CN=CleanGuard Debug" -keyalg RSA -keysize 2048 -validity 10000 >/dev/null 2>&1
fi
rm -rf build; mkdir -p build/cls
aapt package -f -M AndroidManifest.xml -I "$AJ" --min-sdk-version 23 --target-sdk-version 34 \
  --version-code 6 --version-name 2.1.0 -F build/unsigned.apk
javac --release 8 -nowarn -encoding UTF-8 -cp "$AJ" -d build/cls src/com/cleanguard/app/*.java 2>&1 | grep -v '^Note\|warning: \[options\]' || true
dalvik-exchange --dex --min-sdk-version=23 --output=build/classes.dex build/cls
(cd build && zip -q -X unsigned.apk classes.dex)
zipalign -f -p 4 build/unsigned.apk build/aligned.apk
apksigner sign --ks "$KS" --ks-pass pass:android --ks-key-alias key --key-pass pass:android --min-sdk-version 23 --out build/cleanguard.apk build/aligned.apk
apksigner verify --min-sdk-version 23 build/cleanguard.apk && echo "OK: build/cleanguard.apk ($(stat -c %s build/cleanguard.apk) bytes)"
