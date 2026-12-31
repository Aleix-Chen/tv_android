set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
javac --release 8 -encoding UTF-8 -d "$out" $(find src stubs tests -name '*.java')
java -ea -cp "$out" tv.orson.MkvTest
