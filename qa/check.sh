set -euo pipefail
apk=$(realpath "$1")
libs="$(realpath "$2")/lib/*"
here=$(cd "$(dirname "$0")" && pwd)
dir=$(mktemp -d)
for name in classes classes2 classes3 classes4; do unzip -p "$apk" "$name.dex" > "$dir/$name.dex";done
javac -proc:none -cp "$libs" -d "$dir" "$here/CheckDex.java"
cd "$dir"
java -cp ".:$libs" CheckDex
