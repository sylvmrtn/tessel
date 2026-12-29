#!/bin/sh
# Dumps every compiled class of Tessel as bytecode text, one file per class, constant-pool indices removed.
# usage: tools/split/dump.sh <out-dir>   (ROOT: the checkout whose build/classes to read, this one by default)
set -e
ROOT=${ROOT:-$(cd "$(dirname "$0")/../.." && pwd)}
if [ -z "${JAVA_HOME:-}" ] && [ -d /opt/homebrew/opt/openjdk@17 ]; then export JAVA_HOME=/opt/homebrew/opt/openjdk@17; fi
[ -n "${JAVA_HOME:-}" ] && export PATH=$JAVA_HOME/bin:$PATH
out=$(mkdir -p "$1" && cd "$1" && pwd); rm -f "$out"/*.txt
cd "$ROOT/build/classes"
for c in $(find app -name '*.class' | sort); do
  n=$(echo "$c" | sed 's/\.class$//; s#/#.#g')
  javap -c -p -constants "$c" | grep -v '^Compiled from' | sed -E 's/#[0-9]+(, *[0-9]+)?//g; s/ +/ /g; s/ +$//' > "$out/$n.txt"
done
echo "$(ls "$out" | wc -l | tr -d ' ') classes"
