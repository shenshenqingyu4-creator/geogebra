# Embedded Linux ARM64 runtime base

This directory builds a self-contained Ubuntu ARM64 userspace archive for the Android host. The original GeoGebra Classic 5 application sources are not patched or rewritten by this runtime layer.

Android owns the Activity, Surface and system input; the Linux userspace owns the glibc-based Java desktop process and Linux libraries.

## Build artifact

The workflow `.github/workflows/android-linux-runtime.yml` builds an Ubuntu 24.04 ARM64 root filesystem with OpenJDK 17, X11 client libraries, Xvfb, Mesa runtime libraries and Noto CJK fonts. It publishes a compressed rootfs archive and checksum.

This is a Linux userspace image, not a Linux kernel. Android's kernel remains in use. It is a runtime foundation and validation artifact, not yet a complete GeoGebra launcher.

## Remaining integration gates

- A self-contained Android/ARM64 PRoot launcher is not yet integrated.
- Xvfb is included for headless display validation; it is not the interactive Android Surface display bridge.
- Desktop GIAC still needs a Linux AArch64 build. The Android `arm64-v8a` JNI library cannot be loaded into the glibc Linux JVM.
- JOGL/GlueGen Linux AArch64 artifacts have been located, but OpenGL context creation and Adreno hardware acceleration remain unverified.
- The rootfs must be bundled into the final APK and tested on the tablet before this is a standalone GeoGebra port.

No GeoGebra desktop application source or UI code is changed by this layer.
