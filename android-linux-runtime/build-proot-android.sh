#!/usr/bin/env bash
set -euo pipefail

NDK="${ANDROID_SDK_ROOT}/ndk/28.0.12916984"
TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
CC="$TOOLCHAIN/aarch64-linux-android24-clang"
AR="$TOOLCHAIN/llvm-ar"
RANLIB="$TOOLCHAIN/llvm-ranlib"
STRIP="$TOOLCHAIN/llvm-strip"
WORK="${1:-$PWD/proot-build}"
PREFIX="$WORK/prefix"
mkdir -p "$WORK" "$PREFIX"

# Build talloc as a static Android ARM64 dependency for PRoot.
cd "$WORK"
curl -fL --retry 3 https://www.samba.org/ftp/talloc/talloc-2.5.0.tar.gz -o talloc.tar.gz
tar -xf talloc.tar.gz
cd talloc-2.5.0
cat > cross-answers.txt <<'ANSWERS'
Checking uname sysname type: "Linux"
Checking uname machine type: "dontcare"
Checking uname release type: "dontcare"
Checking uname version type: "dontcare"
Checking simple C program: OK
building library support: OK
Checking for large file support: OK
Checking for -D_FILE_OFFSET_BITS=64: OK
Checking for WORDS_BIGENDIAN: OK
Checking for C99 vsnprintf: OK
Checking for HAVE_SECURE_MKSTEMP: OK
rpath library support: OK
-Wl,--version-script support: FAIL
Checking correct behavior of strtoll: OK
Checking correct behavior of strptime: OK
Checking for HAVE_IFACE_GETIFADDRS: OK
Checking for HAVE_IFACE_IFCONF: OK
Checking for HAVE_IFACE_IFREQ: OK
Checking getconf LFS_CFLAGS: OK
Checking for large file support without additional flags: OK
Checking for working strptime: OK
Checking for HAVE_SHARED_MMAP: OK
Checking for HAVE_MREMAP: OK
Checking for HAVE_INCOHERENT_MMAP: OK
Checking getconf large file support flags work: OK
ANSWERS
CC="$CC" AR="$AR" RANLIB="$RANLIB" CFLAGS="-O2 -fPIC" ./configure \
  --prefix="$PREFIX" --disable-rpath --disable-python \
  --cross-compile --cross-answers=cross-answers.txt
make -j"$(nproc)"
make install
cd bin/default
"$AR" rcs libtalloc.a talloc*.o
install -m 0644 libtalloc.a "$PREFIX/lib/libtalloc.a"

# Build the Termux-maintained PRoot fork for Android API 24+ ARM64.
cd "$WORK"
git clone --depth 1 --branch v5.1.107.105 https://github.com/termux/proot.git proot-src
# The upstream Termux build supplies platform headers; add the missing standard
# C string declarations for a strict standalone NDK build.
sed -i '1i #include <string.h>' proot-src/src/extension/ashmem_memfd/ashmem_memfd.c
# Android's static talloc build references this libreplace compatibility
# symbol, so provide its volatile-store implementation in the PRoot binary.
cat >> proot-src/src/extension/ashmem_memfd/ashmem_memfd.c <<'COMPAT'
void *rep_memset_explicit(void *block, int value, size_t size)
{
    volatile unsigned char *cursor = block;
    while (size-- != 0) {
        *cursor++ = (unsigned char)value;
    }
    return block;
}
COMPAT
make -C proot-src/src -j"$(nproc)" \
  CC="$CC" LD="$CC" AR="$AR" STRIP="$STRIP" \
  OBJCOPY="$TOOLCHAIN/llvm-objcopy" OBJDUMP="$TOOLCHAIN/llvm-objdump" \
  CPPFLAGS="-D_FILE_OFFSET_BITS=64 -D_GNU_SOURCE -DARG_MAX=131072 -DVERSION=\\\"5.1.107.105\\\" -I. -I$WORK/proot-src/src -I$PREFIX/include" \
  CFLAGS="-O2 -Wall -Wextra -fPIC" \
  LDFLAGS="-L$PREFIX/lib -Wl,-Bstatic -ltalloc -Wl,-Bdynamic -Wl,-z,noexecstack"

mkdir -p "$GITHUB_WORKSPACE/proot-android-arm64"
install -m 0755 "$WORK/proot-src/src/proot" "$GITHUB_WORKSPACE/proot-android-arm64/proot"
file "$GITHUB_WORKSPACE/proot-android-arm64/proot"
readelf -h "$GITHUB_WORKSPACE/proot-android-arm64/proot"
readelf -l "$GITHUB_WORKSPACE/proot-android-arm64/proot" | grep -A1 'Requesting program interpreter'
readelf -d "$GITHUB_WORKSPACE/proot-android-arm64/proot"
sha256sum "$GITHUB_WORKSPACE/proot-android-arm64/proot" > "$GITHUB_WORKSPACE/proot-android-arm64/SHA256SUMS"
