#!/usr/bin/env bash
set -euo pipefail

GIAC_DIR="${1:-$PWD/giac-src}"
cd "$GIAC_DIR"

sudo apt-get update
sudo apt-get install -y build-essential cmake ninja-build libgmp-dev libmpfr-dev binutils

# The upstream CMake build already builds the exact SWIG JNI wrapper used by
# Classic 5. Select the host's ARM64 static GMP/MPFR archives explicitly;
# do not reuse the Android/Bionic AAR in this glibc Linux JVM.
python3 - <<'PY'
from pathlib import Path
p = Path("CMakeLists.txt")
s = p.read_text()
# Ubuntu's distro static GMP archive is not PIC, so a shared JNI library
# cannot safely absorb it. Link the matching glibc shared libraries instead.
s = s.replace(
    "find_static_library(gmp GMP_STATIC ${PREBUILT_DIR}/linux/x86-64/)",
    "set(GMP_STATIC gmp)"
)
s = s.replace(
    "find_static_library(mpfr MPFR_STATIC ${PREBUILT_DIR}/linux/x86-64/)",
    "set(MPFR_STATIC mpfr)"
)
s = s.replace("-DSIZEOF_VOID_P=8", "-DSIZEOF_VOID_P=8 -DSIZEOF_LONG=8")
p.write_text(s)
PY

cmake -S . -B build-linux-arm64 -G Ninja -DCMAKE_BUILD_TYPE=Release
cmake --build build-linux-arm64 --target javagiac --parallel "$(nproc)"

mkdir -p "$GITHUB_WORKSPACE/giac-linux-arm64-output"
NATIVE_SO="$GIAC_DIR/build-linux-arm64/libjavagiac.so"
test -s "$NATIVE_SO"
# GeoGebra Classic's unchanged Linux loader requests libjavagiac64.so.
install -m 0755 "$NATIVE_SO" "$GITHUB_WORKSPACE/giac-linux-arm64-output/libjavagiac64.so"
file "$GITHUB_WORKSPACE/giac-linux-arm64-output/libjavagiac64.so"
readelf -h "$GITHUB_WORKSPACE/giac-linux-arm64-output/libjavagiac64.so"
readelf -d "$GITHUB_WORKSPACE/giac-linux-arm64-output/libjavagiac64.so" | tee "$GITHUB_WORKSPACE/giac-linux-arm64-output/DYNAMIC-NEEDED.txt"
grep -q 'libmpfr.so' "$GITHUB_WORKSPACE/giac-linux-arm64-output/DYNAMIC-NEEDED.txt"
grep -q 'libgmp.so' "$GITHUB_WORKSPACE/giac-linux-arm64-output/DYNAMIC-NEEDED.txt"
readelf -Ws "$GITHUB_WORKSPACE/giac-linux-arm64-output/libjavagiac64.so" | grep -q Java_javagiac
sha256sum "$GITHUB_WORKSPACE/giac-linux-arm64-output/libjavagiac64.so" > "$GITHUB_WORKSPACE/giac-linux-arm64-output/SHA256SUMS"
