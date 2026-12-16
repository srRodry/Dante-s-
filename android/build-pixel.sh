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
sdl="$sdk/thirdparty/sdl3"
test "$(git -C "$sdl" rev-parse HEAD)" = "$(git -C "$sdk" rev-parse HEAD:thirdparty/sdl3)"
tools="${BUILD_TOOLS_DIR:-${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/35.0.0}"
platform="${ANDROID_JAR:-$ANDROID_HOME/platforms/android-35/android.jar}"
out="$root/out/pixel-test"
src="$root/android/app/src/main"
mkdir -p "$out"
work="$(mktemp -d "$out/stage.XXXXXX")"
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/classes" "$work/dex"
sed 's/<manifest xmlns:android=/<manifest package="dev.pixelcode.hellsgate" xmlns:android=/' \
    "$src/AndroidManifest.xml" > "$work/AndroidManifest.xml"
"$tools/aapt2" compile --dir "$src/res" -o "$work/res.zip"
"$tools/aapt2" link --min-sdk-version 29 --target-sdk-version 35 --version-code 28 \
    --version-name 0.8.8-pixel.16 -I "$platform" --manifest "$work/AndroidManifest.xml" \
    -A "$src/assets" -o "$work/unsigned.apk" "$work/res.zip"
mapfile -d '' sources < <(find "$src/java" "$sdl/android-project/app/src/main/java" -name '*.java' -print0)
java -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -encoding UTF-8 \
    -cp "$platform" -d "$work/classes" "${sources[@]}"
mapfile -d '' classes < <(find "$work/classes" -name '*.class' -print0)
"$tools/d8" --min-api 29 --lib "$platform" --output "$work/dex" "${classes[@]}"
python3 - "$work" "$base" <<'PY'
from pathlib import Path
from sys import argv
from zipfile import ZipFile, ZIP_DEFLATED
stage = Path(argv[1])
# Keep the full upstream ABI set together, including the renderer, runtime and SDL.
with ZipFile(argv[2]) as original, ZipFile(stage / "unsigned.apk", "a", compression=ZIP_DEFLATED) as apk:
    libs = [p for p in original.namelist() if p.startswith("lib/arm64-v8a/") and p.endswith(".so")]
    if len(set(libs)) != 9 or len(libs) != 9:
        raise SystemExit("Unexpected upstream library set")
    apk.write(stage / "dex/classes.dex", "classes.dex")
    for path in sorted(libs):
        apk.writestr(path, original.read(path))
PY
"$tools/zipalign" -f -p 4 "$work/unsigned.apk" "$work/aligned.apk"
key="${PIXEL_TEST_KEY:-$out/debug.p12}"
if [[ ! -f "$key" ]]; then
    (umask 077
     keytool -genkeypair -alias pixel-test -keyalg RSA -keysize 3072 -validity 10950 \
        -keystore "$key" -storepass android -keypass android -dname "CN=Pixel Code Android Test, O=Pixel Code, C=BR")
fi
target="$out/HellsGate-Pixel-0.8.8-test16-arm64.apk"
"$tools/apksigner" sign --ks "$key" --ks-pass pass:android --v4-signing-enabled false \
    --out "$target" "$work/aligned.apk"
"$tools/apksigner" verify --verbose "$target"
"$tools/zipalign" -c -p 4 "$target"
python3 - "$base" "$target" <<'PY'
from sys import argv
from zipfile import ZipFile
with ZipFile(argv[1]) as base, ZipFile(argv[2]) as result:
    libraries = sorted(p for p in base.namelist() if p.endswith(".so"))
    if libraries != sorted(p for p in result.namelist() if p.endswith(".so")):
        raise SystemExit("Native library set changed")
    for path in libraries:
        if base.read(path) != result.read(path):
            raise SystemExit("Native binary mismatch: " + path)
    print(f"Verified all {len(libraries)} native libraries against upstream 0.8.8-beta")
PY
sha256sum "$target"
