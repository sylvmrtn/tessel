#!/bin/sh
# Builds the last commit apart (in <dir>/src) and dumps its classes in <dir>/before, for prove.py to compare against.
# usage: tools/split/baseline.sh <dir>
set -e
here=$(cd "$(dirname "$0")" && pwd); repo=$(cd "$here/../.." && pwd)
mkdir -p "$1"; dir=$(cd "$1" && pwd); rm -rf "$dir/src"; mkdir -p "$dir/src"
(cd "$repo" && git archive HEAD | tar -x -C "$dir/src")
cp -R "$repo/native" "$repo/libs" "$dir/src/" 2>/dev/null || true
(cd "$dir/src" && ./build.sh >/dev/null 2>&1) || true
rm -f "$dir/src/debug.keystore"  # build.sh made a throwaway one there: no key is kept
ROOT="$dir/src" "$here/dump.sh" "$dir/before"
