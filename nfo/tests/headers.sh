#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"/..
dir=$(mktemp -d)
trap 'rm -rf -- "$dir"' EXIT
ffmpeg -loglevel error -f lavfi -i color=c=blue:s=320x240:r=25 -t 1 -c:v mpeg4 -metadata title='星际穿越 (2014)' "$dir/a.mkv"
ffmpeg -loglevel error -i "$dir/a.mkv" -c copy -movflags +faststart "$dir/a.mp4"
javac --release 8 -encoding UTF-8 -d "$dir" src/tv/orson/ContainerTitle.java tests/HeaderFileTest.java
java -cp "$dir" tv.orson.HeaderFileTest "$dir/a.mkv" "$dir/a.mp4"
