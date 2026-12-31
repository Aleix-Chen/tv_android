#!/bin/bash
# Generate a local no-network smoke-test app from the shipped DEX, with a test-only certificate.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
input=$(realpath "$1")
dest=$(realpath -m "$2")
work=$(mktemp -d)
cd "$work"
sdk="$ANDROID_HOME/platforms/android-35/android.jar"
mkdir -p out
javac --release 8 -encoding UTF-8 -cp "$sdk" -d out "$here/EntryProbe.java"
d8 --min-api 24 --lib "$sdk" --output . out/tv/orson/*.class
mv classes.dex classes5.dex
unzip -q "$input" 'classes*.dex'
aapt package -M "$here/AndroidManifest.xml" -I "$sdk" -F test.apk
aapt add test.apk classes*.dex
zipalign -p -f 4 test.apk test-aligned.apk
keytool -genkeypair -alias smoke -keystore offline.p12 -storepass localtest -keyalg RSA -validity 2 -dname CN=Test
apksigner sign --ks offline.p12 --ks-pass pass:localtest --out "$dest" test-aligned.apk
