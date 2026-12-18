#!/usr/bin/env bash
set -euo pipefail

GIAC_DIR="${1:-$PWD/giac-src}"
cd "$GIAC_DIR"

sudo apt-get update
sudo apt-get install -y build-essential clang g++ libgmp-dev libmpfr-dev zstd

# The upstream native build expects static GMP/MPFR archives in this path.
mkdir -p src/jni/prebuilt/linux/arm64
ln -sf /usr/lib/aarch64-linux-gnu/libgmp.a src/jni/prebuilt/linux/arm64/libgmp.a
ln -sf /usr/lib/aarch64-linux-gnu/libmpfr.a src/jni/prebuilt/linux/arm64/libmpfr.a

python3 - <<'PY'
from pathlib import Path
p = Path("build.gradle")
s = p.read_text()
old = """        linux64 {
            architecture 'x64'
            operatingSystem 'linux'
        }"""
new = old + """
        linux_arm64 {
            architecture 'arm64'
            operatingSystem 'linux'
        }"""
if "linux_arm64 {" not in s:
    assert old in s
    s = s.replace(old, new, 1)

# All current targets are 64-bit; Windows uses LLP64 (long is 32-bit), while
# Linux/Android/macOS use LP64 (long is 64-bit).
s = s.replace(
    "cppCompiler.define 'SIZEOF_LONG', '4'",
    "cppCompiler.define 'SIZEOF_LONG', targetPlatform.operatingSystem.name == 'windows' ? '4' : '8'",
    1
)

# Build the core GIAC library and the SWIG JNI shared library for glibc Linux ARM64.
s = s.replace(
    "giac(NativeLibrarySpec) {\n            targetPlatform 'linux64'",
    "giac(NativeLibrarySpec) {\n            targetPlatform 'linux64'\n            targetPlatform 'linux_arm64'",
    1
)
s = s.replace(
    "javagiac(NativeLibrarySpec) {\n            targetPlatform 'win64'\n            targetPlatform 'linux64'",
    "javagiac(NativeLibrarySpec) {\n            targetPlatform 'win64'\n            targetPlatform 'linux64'\n            targetPlatform 'linux_arm64'",
    1
)
p.write_text(s)
PY

./gradlew tasks --all --no-daemon > /tmp/giac-gradle-tasks.txt
TASK="$(awk 'tolower($0) ~ /javagiac.*sharedlibrary/ {print $1}' /tmp/giac-gradle-tasks.txt | grep -i 'linux.*arm' | head -n 1)"
if [ -z "$TASK" ]; then
  echo "Could not locate generated Linux ARM64 javagiac shared-library task." >&2
  grep -i javagiac /tmp/giac-gradle-tasks.txt >&2 || true
  exit 2
fi
echo "Building native target: $TASK"
./gradlew "$TASK" --no-daemon --stacktrace

mkdir -p "$GITHUB_WORKSPACE/giac-linux-arm64-output"
NATIVE_SO="$(find build -type f -name 'libjavagiac.so' -print -quit)"
test -n "$NATIVE_SO"
# GeoGebra Classic's unchanged Linux loader requests libjavagiac64.so.
install -m 0755 "$NATIVE_SO" "$GITHUB_WORKSPACE/giac-linux-arm64-output/libjavagiac64.so"
file "$GITHUB_WORKSPACE/giac-linux-arm64-output/libjavagiac64.so"
readelf -h "$GITHUB_WORKSPACE/giac-linux-arm64-output/libjavagiac64.so"
readelf -d "$GITHUB_WORKSPACE/giac-linux-arm64-output/libjavagiac64.so"
sha256sum "$GITHUB_WORKSPACE/giac-linux-arm64-output/libjavagiac64.so" > "$GITHUB_WORKSPACE/giac-linux-arm64-output/SHA256SUMS"
