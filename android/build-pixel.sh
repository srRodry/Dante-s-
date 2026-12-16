#!/usr/bin/env bash
# Linux test build. Input: the unmodified public 0.8.8-beta Android package.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"
base="$(realpath "${1:?Pass the path to HellsGate-0.8.8-beta-android-arm64.apk}")"
digest=8ec881a349371e1408525ba4a98bd77d5da46df6f1c2c6f3e606f2aa9703c460
printf '%s  %s\n' "$digest" "$base" | sha256sum --check -
sdk="$root/thirdparty/rexglue-sdk"
test "$(git -C "$sdk" rev-parse HEAD)" = f5337cdc947ff6d4c4196737e2c807a48f2a1fc2
git -C "$sdk" apply --reverse --check --exclude=src/graphics/command_processor.cpp --exclude=src/audio/sdl/sdl_audio_driver.cpp "$root/patches/sdk/rexglue-sdk-pixel-android.patch"
git -C "$sdk" apply --reverse --check --exclude=src/audio/sdl/sdl_audio_driver.cpp "$root/patches/sdk/rexglue-sdk-pixel-pacing.patch"
git -C "$sdk" apply --reverse --check "$root/patches/sdk/rexglue-sdk-pixel-efficiency.patch"
git -C "$sdk" apply --reverse --check "$root/patches/sdk/rexglue-sdk-pixel-hd.patch"
git -C "$sdk" apply --reverse --check "$root/patches/sdk/rexglue-sdk-pixel-render-log.patch"
ndk="${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to NDK r28c}"
grep -q 'Pkg.Revision = 28.2.13676358' "$ndk/source.properties"
tools="${BUILD_TOOLS_DIR:-${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/35.0.0}"
platform="${ANDROID_JAR:-$ANDROID_HOME/platforms/android-35/android.jar}"
llvm="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
out="$root/out/pixel-test"
src="$root/android/app/src/main"
mkdir -p "$out"
cmake -S android/runtime -B "$out/build" -G Ninja \
    -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-29 -DANDROID_STL=c++_shared \
    -DREXGLUE_ENABLE_TRACY=OFF -DCMAKE_BUILD_TYPE=Release
cmake --build "$out/build" --target rexgpu-xenos -j "${JOBS:-4}"
work="$(mktemp -d "$out/stage.XXXXXX")"
trap 'rm -rf "$work"' EXIT
lib="$work/lib/arm64-v8a"
mkdir -p "$lib" "$work/classes" "$work/dex"
for name in main c++_shared main_hook file_redirect_hook hook_impl; do
    unzip -p "$base" "lib/arm64-v8a/lib$name.so" > "$lib/lib$name.so"
done
for name in rexruntime rexgpu-xenos SDL3; do
    "$llvm/llvm-strip" --strip-unneeded "$sdk/out/android-arm64/lib$name.so" -o "$lib/lib$name.so"
done
"$llvm/aarch64-linux-android29-clang" -shared -fPIC -O2 -o "$lib/libcrashlog.so" \
    android/crashlog/crashlog.c -llog -ldl
sed 's/<manifest xmlns:android=/<manifest package="dev.pixelcode.hellsgate" xmlns:android=/' \
    "$src/AndroidManifest.xml" > "$work/AndroidManifest.xml"
"$tools/aapt2" compile --dir "$src/res" -o "$work/res.zip"
"$tools/aapt2" link --min-sdk-version 29 --target-sdk-version 35 --version-code 20 \
    --version-name 0.8.8-pixel.8 -I "$platform" --manifest "$work/AndroidManifest.xml" \
    -A "$src/assets" -o "$work/unsigned.apk" "$work/res.zip"
mapfile -d '' sources < <(find "$src/java" "$sdk/thirdparty/sdl3/android-project/app/src/main/java" -name '*.java' -print0)
java -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -encoding UTF-8 \
    -cp "$platform" -d "$work/classes" "${sources[@]}"
mapfile -d '' classes < <(find "$work/classes" -name '*.class' -print0)
"$tools/d8" --min-api 29 --lib "$platform" --output "$work/dex" "${classes[@]}"
python3 - "$work" <<'PY'
from pathlib import Path
from sys import argv
from zipfile import ZipFile, ZIP_DEFLATED
stage = Path(argv[1])
libs = sorted(stage.glob("lib/arm64-v8a/*.so"))
assert len(libs) == 9 and all(lib.stat().st_size for lib in libs)
with ZipFile(stage / "unsigned.apk", "a", compression=ZIP_DEFLATED) as apk:
    apk.write(stage / "dex/classes.dex", "classes.dex")
    for lib in libs:
        apk.write(lib, lib.relative_to(stage))
PY
"$tools/zipalign" -f -p 4 "$work/unsigned.apk" "$work/aligned.apk"
key="${PIXEL_TEST_KEY:-$out/debug.p12}"
if [[ ! -f "$key" ]]; then
    (umask 077
     keytool -genkeypair -alias pixel-test -keyalg RSA -keysize 3072 -validity 10950 \
        -keystore "$key" -storepass android -keypass android -dname "CN=Pixel Code Android Test, O=Pixel Code, C=BR")
fi
target="$out/HellsGate-Pixel-0.8.8-test8-arm64.apk"
"$tools/apksigner" sign --ks "$key" --ks-pass pass:android --v4-signing-enabled false \
    --out "$target" "$work/aligned.apk"
"$tools/apksigner" verify --verbose "$target"
"$tools/zipalign" -c -p 4 "$target"
sha256sum "$target"
