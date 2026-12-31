#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"/..
temp=$(mktemp -d)
trap 'rm -rf -- "$temp"' EXIT
sdk="$ANDROID_HOME/platforms/android-35/android.jar"
mkdir -p "$temp"/{classes,tests,files}
javac --release 8 -encoding UTF-8 -cp "$sdk" -d "$temp/classes" $(find src stubs -name '*.java') ../match/src/tv/orson/SiblingHints.java
javac --release 8 -encoding UTF-8 -cp "$temp/classes" -d "$temp/tests" $(find tests -name '*.java')
java -cp "$temp/tests:$temp/classes" tv.orson.NfoTest "$temp/files"
