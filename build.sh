#!/bin/bash
# Builds tessel.apk without Gradle: Android SDK command-line tools + JDK 17 (ANDROID_HOME / JAVA_HOME override).
set -euo pipefail
cd "$(dirname "$0")"

SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/homebrew/share/android-commandlinetools}}
BT=${BUILD_TOOLS:-$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)}
JAR=$SDK/platforms/android-36/android.jar
if [ -z "${JAVA_HOME:-}" ] && [ -d /opt/homebrew/opt/openjdk@17 ]; then export JAVA_HOME=/opt/homebrew/opt/openjdk@17; fi
[ -n "${JAVA_HOME:-}" ] && export PATH=$JAVA_HOME/bin:$PATH
[ -f "$JAR" ] || { echo "Missing $JAR: install platforms;android-36 with sdkmanager" >&2; exit 1; }

# minSdk 34: themed (monochrome) app icons, and the hub opens notifications with background-start options.
# The version shown is the last tag (v0.2 → 0.2), so Obtainium's tag and the app's version agree.
VERSION=$(git describe --tags --abbrev=0 2>/dev/null | sed 's/^v//' || true)
rm -rf build && mkdir -p build/classes build/gen
# The translations, lang/*.po (French text -> its translation), as Java: Words.
python3 tools/po2java.py . build/gen
python3 tools/frcheck.py . # French text left out of L.t: stops here
"$BT/aapt2" compile --dir res -o build/res.zip
# GrapheneOS's mark (res-mark/) is theirs: kept out of the public source and releases (TESSEL_PUBLIC=1), and every
# part that shows it hides itself without it.
MARK=""
if [ -z "${TESSEL_PUBLIC:-}" ] && [ -d res-mark ]; then "$BT/aapt2" compile --dir res-mark -o build/mark.zip; MARK=build/mark.zip; fi
# personal/res: the owner's own pictures, out of the public builds as the rest of personal/.
MINERES=""
if [ -z "${TESSEL_PUBLIC:-}" ] && [ -d personal/res ]; then "$BT/aapt2" compile --dir personal/res -o build/mine.zip; MINERES=build/mine.zip; fi
# personal/: what only fits the owner's own phone (the camera thumbnail opening Lumen), likewise out of the public builds.
MANIFEST=AndroidManifest.xml MINE=""
if [ -z "${TESSEL_PUBLIC:-}" ] && [ -d personal ]; then
    MANIFEST=build/AndroidManifest.xml MINE=personal
    python3 - <<'PY'
m = open("AndroidManifest.xml").read()
part = lambda f: open("personal/" + f).read().split("-->\n", 1)[1]
m = m.replace("    <application", part("permissions.xml") + "\n    <application", 1).replace("    </application>", part("application.xml") + "    </application>", 1)
open("build/AndroidManifest.xml", "w").write(m)
PY
fi
"$BT/aapt2" link -o build/unsigned.apk -I "$JAR" --manifest "$MANIFEST" \
    --java build/gen --custom-package app.tessel --min-sdk-version 34 --target-sdk-version 35 \
    --version-name "${VERSION:-0.1}" --version-code "$(git rev-list --count HEAD 2>/dev/null || echo 1)" build/res.zip $MARK $MINERES \
    -A app-assets -0 ttf # the build: one per commit; the fonts to choose from, stored as they are
LIBS=$(ls libs/shizuku/*.jar | tr '\n' ':')
javac --release 17 -classpath "$JAR:$LIBS" -d build/classes $(find src build/gen $MINE -name '*.java')
# The parsers' checks (test/), on the computer: a failure stops the build before anything is signed.
mkdir -p build/test && javac --release 17 -classpath "build/classes:$JAR" -d build/test $(find test -name '*.java')
java -ea -cp "build/test:build/classes:$JAR" app.tessel.Check
"$BT/d8" --min-api 34 --lib "$JAR" --output build $(find build/classes -name '*.class') libs/shizuku/*.jar
(cd build && zip -q unsigned.apk classes.dex)
# The on-phone AI (jni/build.sh): llama.cpp's libraries, extracted at install so ggml can pick its CPU variant.
[ -d native/arm64-v8a ] || jni/build.sh
mkdir -p build/lib && cp -R native/arm64-v8a build/lib/ && (cd build && zip -qr unsigned.apk lib)
"$BT/zipalign" -f 4 build/unsigned.apk build/aligned.apk
if [ -n "${TESSEL_KEYSTORE:-}" ]; then
    # The release key, kept outside the repo: apksigner asks for its password. Updates need this same key forever.
    "$BT/apksigner" sign --ks "$TESSEL_KEYSTORE" ${TESSEL_KEY_ALIAS:+--ks-key-alias "$TESSEL_KEY_ALIAS"} --out tessel.apk build/aligned.apk
else
    [ -f debug.keystore ] || keytool -genkeypair -keystore debug.keystore -storepass android \
        -keypass android -alias debug -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Debug"
    "$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android --out tessel.apk build/aligned.apk
fi
echo "OK: $(pwd)/tessel.apk"
