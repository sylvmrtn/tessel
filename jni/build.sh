#!/bin/bash
# Builds the on-phone AI's native libraries into native/arm64-v8a, for build.sh to put in the APK.
# Needs the NDK and CMake from sdkmanager ("ndk;30.0.16248370" "cmake;4.4.5") and llama.cpp in jni/llama.cpp.
set -euo pipefail
cd "$(dirname "$0")/.."
SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/homebrew/share/android-commandlinetools}}
NDK=${ANDROID_NDK:-$(ls -d "$SDK"/ndk/* | sort -V | tail -1)}
CMAKE=${CMAKE:-$(ls -d "$SDK"/cmake/*/bin | sort -V | tail -1)}
[ -f jni/llama.cpp/CMakeLists.txt ] || { echo "Missing jni/llama.cpp (git submodule update --init)" >&2; exit 1; }
"$CMAKE/cmake" -S jni -B build-native -G Ninja -DCMAKE_MAKE_PROGRAM="$CMAKE/ninja" \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a \
    -DANDROID_PLATFORM=android-34 -DANDROID_STL=c++_shared -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_SHARED_LINKER_FLAGS="-Wl,-z,max-page-size=16384" >/dev/null
"$CMAKE/cmake" --build build-native -j 8
rm -rf native && mkdir -p native/arm64-v8a
find build-native -name '*.so' -exec cp {} native/arm64-v8a/ \;
cp "$NDK"/toolchains/llvm/prebuilt/*/sysroot/usr/lib/aarch64-linux-android/libc++_shared.so native/arm64-v8a/
"$NDK"/toolchains/llvm/prebuilt/*/bin/llvm-strip --strip-unneeded native/arm64-v8a/*.so
ls -la native/arm64-v8a
