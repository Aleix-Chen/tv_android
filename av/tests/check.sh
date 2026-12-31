#!/usr/bin/env bash
# Usage: bash av/tests/check.sh <decoded-v043> <apktool.jar> <dex-tools-v2.4>
set -euo pipefail
base=$(realpath "$1")
apktool=$(realpath "$2")
libs="$(realpath "$3")/lib/*"
av=$(cd "$(dirname "$0")/.." && pwd)
work=$(mktemp -d)
trap 'python3 -c "import shutil,sys; shutil.rmtree(sys.argv[1])" "$work"' EXIT
sdk="$ANDROID_HOME/platforms/android-35/android.jar"
mkdir -p "$work"/{app/smali,classes,stubs,android,media/smali,media/classes}
javac --release 8 -d "$work/stubs" $(find "$av/stubs" -name '*.java')
javac --release 8 -cp "$sdk:$work/stubs" -d "$work/classes" "$av"/src/tv/orson/*.java
d8 --min-api 24 --lib "$sdk" --classpath "$work/stubs" --output "$work/android" "$work"/classes/tv/orson/*.class
javac --release 8 -cp "$work/stubs:$work/classes" -d "$work/classes" "$av/tests/BufferTest.java"
java -ea -cp "$work/stubs:$work/classes" tv.orson.BufferTest

# Assemble the patched classes, original artwork and spacing helper. The original
# client, resources, signing materials and network are not needed here.
cd "$base/smali"
pkg=org/orson/tvplayer
cp --parents "$pkg/player/PlayerController.smali" coil/util/-Bitmaps.smali \
  "$pkg/ui/screens/"'MediaDetailScreenKt$MediaDetailScreen$6.smali' \
  "$pkg/ui/components/"{LibraryArtworkKt,'InfuseComponentsKt$TvFocusButton$4'}.smali "$work/app/smali"
cp --parents androidx/media3/exoplayer/{DefaultLoadControl,DefaultLoadControl\$1,DefaultLoadControl\$PlayerLoadingState,LoadControl,LoadControl\$Parameters,upstream/DefaultAllocator,upstream/Allocator,upstream/Allocator\$AllocationNode,upstream/Allocation}.smali \
  androidx/media3/common/util/Assertions.smali "$work/media/smali"
cd "$work"
python3 "$av/patch.py" app/smali
cmp "$base/smali/$pkg/ui/components/LibraryArtworkKt.smali" "app/smali/$pkg/ui/components/LibraryArtworkKt.smali"
detail="app/smali/$pkg/ui/screens/"'MediaDetailScreenKt$MediaDetailScreen$6.smali'
grep -Fq 'invoke-static {v8, v4, v7}, Landroidx/compose/foundation/layout/SpacerKt;->padding-VpY3zN4' "$detail"
grep -Fq 'Ltv/orson/DetailSpacing;->padding:' "$detail"
if grep -Fq 'Ltv/orson/DetailPoster;' "$detail"; then exit 1; fi
for folder in app media; do
  cp "$base/apktool.yml" "$folder"
  java -jar "$apktool" b -api 24 -j 3 "$folder" -o "$folder.apk"
done
javac -proc:none -cp "$libs" -d classes "$av/tests/CheckAv.java" "$av/tests/integration/DexJ.java"
java -cp "classes:$libs" CheckAv app/build/apk/classes.dex android/classes.dex
java -cp "classes:$libs" DexJ media/build/apk/classes.dex media/real.jar

# Exercise actual 0.4.3 Media3 load-control and allocator bytecode converted
# to JVM. Stub unrelated Android framework, timing and track-selection inputs.
cd media
javac --release 8 -d classes $(find "$av/tests/integration/platform" -name '*.java')
javac -proc:none -cp "$libs" -d classes "$av/tests/integration/Reframe.java"
java -cp "real.jar:classes:../android/classes.dex.jar:$libs" Reframe real.jar ../android/classes.dex.jar
javac -cp classes -d classes "$av/tests/integration/Integration.java"
for heap in 64 96 128 192 256 384 512; do
  java -ea "-Xmx${heap}m" -cp classes Integration
done
