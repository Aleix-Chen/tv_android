#!/bin/bash
# Pure timeline checks and library-free Android helpers compilation.
set -euo pipefail
cd "$(dirname "$0")/.."
temp=$(mktemp -d)
mkdir "$temp/stubs" "$temp/classes" "$temp/dex"
sdk="$ANDROID_HOME/platforms/android-35/android.jar"
javac -encoding UTF-8 --release 8 -cp "$sdk" -d "$temp/stubs" $(find stubs -name '*.java')
javac -encoding UTF-8 --release 8 -cp "$sdk:$temp/stubs" -d "$temp/classes" src/tv/orson/*.java
d8 --min-api 24 --lib "$sdk" --classpath "$temp/stubs" --output "$temp/dex" "$temp/classes/tv/orson/"*.class
javac -encoding UTF-8 --release 8 -cp "$temp/classes" -d "$temp" tests/TestAxis.java
java -cp "$temp:$temp/classes" tv.orson.TestAxis
