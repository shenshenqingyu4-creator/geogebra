# ARM64 runtime build notes

The runtime pipeline intentionally keeps the upstream GeoGebra Classic 5 Java
application unchanged. The only files under `source/` changed by this port
are Gradle dependency/variant declarations needed to resolve Linux AArch64
native artifacts.

The Linux ARM64 GIAC JNI build uses the upstream CMake target. The workflow
selects the runner's AArch64 static GMP and MPFR archives by rewriting only the
temporary checkout's CMake library path from the upstream x86-64 directory to
`src/jni/prebuilt/linux/arm64`. It also defines `SIZEOF_LONG=8` for the
LP64 Linux ABI. The resulting library is named `libjavagiac64.so`, matching
Classic 5's existing Linux native-library loader.

The Ubuntu rootfs build uses a non-recursive bind of `/dev` and a `/proc`
mount only while configuring packages and running the AWT smoke test. Both
mounts are removed and verified absent before the rootfs is archived. This is
important: archiving a still-mounted host `/sys` or `/dev` would copy host
kernel state into the Linux image and produce an invalid, non-portable rootfs.

The rootfs includes `xkb-data` and creates `/tmp/.X11-unix` for the planned
in-process Android X server. The Android server can use the rootfs `tmp`
directory as its `TMPDIR`; the same directory is visible as `/tmp` inside
PRoot, allowing the unmodified Linux JVM to connect to the X11 Unix socket
without a Termux or VNC companion app.

The Termux:X11 probe builds the upstream Android Surface-backed X server at a
pinned revision and publishes both its APK and its `lorie` AAR. The AAR is a
build artifact for subsequent in-process integration, not a standalone X11
app dependency in the final product. Its GPL-3.0 license and source
redistribution obligations must be preserved if its code is included in the
final APK.
