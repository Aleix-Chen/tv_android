#!/bin/bash
set -euo pipefail
base=$(realpath "$1")
tool=$(realpath "$2")
temp=$(mktemp -d)
trap 'rm -rf -- "$temp"' EXIT
cd "$(dirname "$0")"/..
cp "$base"/{AndroidManifest.xml,apktool.yml,resources.arsc} "$temp"/
mkdir "$temp/smali"
(cd "$base/smali"; cp --parents org/orson/tvplayer/{AppContainer,TvForNasApplication,data/{metadata/{AutoMetadataScraper\$Batch,ScrapedMetadata,ParsedMediaFilename},nas/{SmbNasClient\$scanMediaFiles\$2,NasFileEntry},local/{MediaItemEntity,MediaLibraryRepository\$scan\$1}}}.smali okio/Okio.smali coil/util/-Bitmaps.smali "$temp/smali")
python3 patch.py "$temp/smali"
java -jar "$tool" b -api 24 -j 2 "$temp" -o "$temp/nfo.apk"
unzip -t "$temp/nfo.apk" | tail -2
sdk="$ANDROID_HOME/platforms/android-35/android.jar"
mkdir -p "$temp/classes"
javac --release 8 -encoding UTF-8 -cp "$sdk" -d "$temp/classes" $(find src stubs -name '*.java') ../match/src/tv/orson/SiblingHints.java
python3 tests/verify_refs.py "$temp/classes" "$temp/smali" "$base/smali"
