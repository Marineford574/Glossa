#!/bin/sh
# Compiles the phone app's own logic (the "core" package, no Android needed) and runs its tests.
#   sh coretest/run.sh                       the logic tests
#   sh coretest/run.sh wty-it-it.zip ...     also imports those dictionaries and looks words up
# The tests write into a copy of this folder, so the project stays as it is.
OUT=$(mktemp -d)
trap 'rm -rf "$OUT"' EXIT
for f in "$@"; do set -- "$@" "$(realpath "$f")"; shift; done
cd "$(dirname "$0")/.." || exit 1
python3 coretest/patterns.py || exit 1          # patterns that only Android refuses
javac -encoding UTF-8 -d "$OUT/classes" app/src/main/java/com/batchmine/pocket/core/*.java coretest/src/*.java || exit 1
cp -r coretest "$OUT/coretest"
cd "$OUT" || exit 1
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp classes CoreTest || exit 1
if [ $# -gt 0 ]; then java -Xmx256m -cp classes DictTest "$OUT/dicts" "$@"; fi
