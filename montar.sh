#!/bin/bash
# Monta o vigia-gps.apk só com o Android SDK e o JDK instalados, sem baixar nada.
set -e
cd "$(dirname "$0")"
SDK="$(cygpath -m "$LOCALAPPDATA")/Android/Sdk"; BT="$SDK/build-tools/36.0.0"; JAR="$SDK/platforms/android-37.0/android.jar"; J="$(cygpath -m "$JAVA_HOME")/bin"
export MSYS_NO_PATHCONV=1
rm -rf build && mkdir -p build/gen build/cls build/dex
"$BT/aapt2.exe" compile --dir res -o build/res.zip
"$BT/aapt2.exe" link -o build/base.apk -I "$JAR" --manifest AndroidManifest.xml --java build/gen --min-sdk-version 31 --target-sdk-version 34 build/res.zip
"$J/javac.exe" -encoding UTF-8 --release 17 -Xlint:deprecation -classpath "$JAR" -d build/cls $(find src build/gen -name '*.java')
"$J/jar.exe" cf build/cls.jar -C build/cls .
"$J/java.exe" -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --min-api 31 --lib "$JAR" --output build/dex build/cls.jar
"$J/jar.exe" uMf build/base.apk -C build/dex classes.dex
"$BT/zipalign.exe" -f 4 build/base.apk build/alinhado.apk
"$J/java.exe" -jar "$BT/lib/apksigner.jar" sign --ks "$(cygpath -m "$USERPROFILE")/.android/debug.keystore" --ks-pass pass:android --out vigia-gps.apk build/alinhado.apk
"$J/java.exe" -jar "$BT/lib/apksigner.jar" verify --print-certs vigia-gps.apk | head -1
"$BT/aapt2.exe" dump badging vigia-gps.apk | grep -E "^package|uses-permission|sdkVersion|targetSdk|launchable"
rm -rf build vigia-gps.apk.idsig
