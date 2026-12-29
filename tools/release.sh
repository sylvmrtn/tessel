#!/bin/bash
# A GitHub release, ready for Obtainium: signs with the release key, then prints the command that publishes it.
# Before: commit everything, then tag the commit (git tag v0.2). Publishing stays a step you run yourself.
set -euo pipefail
cd "$(dirname "$0")/.."
# The code stays private: the APKs go to a public repo of their own, the one Obtainium follows.
RELEASES=${TESSEL_RELEASES:-sylvmrtn/tessel}
: "${TESSEL_KEYSTORE:?Set TESSEL_KEYSTORE to the release keystore (kept outside the repo), and TESSEL_KEY_ALIAS if it has several keys}"
[ -z "$(git status --porcelain)" ] || { echo "Commit first: the tree has changes." >&2; exit 1; }
TAG=$(git describe --tags --exact-match 2>/dev/null) || { echo "Tag this commit first, e.g. git tag v0.2" >&2; exit 1; }
if grep -rn PROBE src/; then echo "Remove the PROBE lines first." >&2; exit 1; fi

TESSEL_PUBLIC=1 ./build.sh
SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/homebrew/share/android-commandlinetools}}
BT=${BUILD_TOOLS:-$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)}
if [ -z "${JAVA_HOME:-}" ] && [ -d /opt/homebrew/opt/openjdk@17 ]; then export JAVA_HOME=/opt/homebrew/opt/openjdk@17; fi
[ -n "${JAVA_HOME:-}" ] && export PATH=$JAVA_HOME/bin:$PATH # apksigner verify runs on Java too
OUT=build/release && mkdir -p "$OUT"
APK=$OUT/tessel-$TAG.apk && cp tessel.apk "$APK"
CERT=$("$BT/apksigner" verify --print-certs "$APK" | sed -n 's/.*certificate SHA-256 digest: //p' | head -1)
[ -n "$CERT" ] || { echo "The APK's signature could not be read." >&2; exit 1; }

# The notes: what changed since the previous tag, and the key's fingerprint for AppVerifier or a manual check.
PREV=$(git describe --tags --abbrev=0 "$TAG^" 2>/dev/null || true)
{
    git log --no-merges --format='- %s' ${PREV:+"$PREV..$TAG"}
    echo
    echo "Signing certificate SHA-256: \`$CERT\`"
    echo "APK SHA-256: \`$(shasum -a 256 "$APK" | cut -d' ' -f1)\`"
} > "$OUT/notes.md"

echo
echo "Ready: $APK"
echo "Certificate: $CERT"
echo "Notes: $OUT/notes.md (edit them if you like), then publish with:"
echo "  git push origin $TAG && gh release create $TAG \"$APK\" --repo $RELEASES --title \"Tessel ${TAG#v}\" --notes-file $OUT/notes.md"
