#!/bin/bash
set -euo pipefail
sdk="$ANDROID_HOME/platforms/android-35/android.jar"
mkdir -p work/{classes,dex}
for module in match nfo subs av mkv; do
  out="work/$module"
  mkdir -p "$out/stubs"
  find "$module/stubs" -name '*.java' |sort > "$out/stubs.list"
  javac -encoding UTF-8 --release 8 -cp "$sdk" -d "$out/stubs" @"$out/stubs.list"
  find "$module/src" -name '*.java' |sort > "$out/src.list"
  if [ "$module" = match ]; then
      python3 match/generate.py "$out"
      echo "$out/TitleIndex.java" >> "$out/src.list"
  fi
  javac -encoding UTF-8 --release 8 -cp "$sdk:$out/stubs:work/classes" -d work/classes @"$out/src.list"
done
d8 --min-api 24 --lib "$sdk" --classpath work/av/stubs --classpath work/match/stubs --classpath work/subs/stubs --classpath work/nfo/stubs --classpath work/mkv/stubs --output work/dex work/classes/tv/orson/*.class
