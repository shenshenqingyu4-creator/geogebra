# Termux OpenJDK 25 X11 Runtime — Android Port Candidate

Status: upstream build recipe and package split inspected. This is a source-level compatibility candidate; it has not yet been packaged into GeoGebra or tested on the target tablet.

## Finding

The most promising Java runtime path is **not** a glibc Linux JRE. Termux's OpenJDK 25 package is built for Android/Bionic AArch64 and its X11 subpackage explicitly contains the desktop AWT backend:

- `java.desktop.jmod`
- `libawt_xawt.so`
- `libfontmanager.so`
- `libjawt.so`
- `libsplashscreen.so`
- JAWT headers

The inspected upstream source is `termux/termux-packages` at commit `5b4e655391b89f8b619756e04051b06ed387aced`.

The base package pins OpenJDK `25.0.5.1` and configures an Android target using Termux's Clang/Bionic toolchain. It passes X11 headers/libraries, FreeType, fontconfig, CUPS, ALSA and other native dependencies to OpenJDK's configure script. Unlike the AndroidJBR/Pojav-oriented JBR 25 candidate inspected earlier, this package is **not configured headless-only** and separates the X11-specific desktop files into `openjdk-25-x`.

This aligns with GeoGebra's desktop Gradle Java toolchain major version (25) and its Swing/AWT requirement.

## Why this is a better candidate than the previous runtime model

- No glibc loader or glibc root filesystem is required; the runtime targets Android/Bionic.
- The package is built for ARM64 Android rather than Linux AArch64/glibc.
- It contains the actual X11 AWT native backend (`libawt_xawt.so`), which the inspected AndroidJBR JBR 25 build explicitly lacks.
- It contains the Java desktop module and its native support libraries.
- It is based on OpenJDK 25, matching the desktop project's Java major version.

## Important packaging caveats

This is not yet a drop-in runtime for a standalone APK.

1. **Termux prefix assumptions:** the build recipe embeds a Termux prefix in linker search paths and uses Termux package conventions. A GeoGebra APK has a different app-private directory. The runtime must be rebuilt with a relocatable layout or have its ELF search paths and launcher layout adapted and verified. Do not assume copying the Termux package tree into another APK will work.
2. **Split package:** the X11 files are in `openjdk-25-x`; the base package alone is insufficient. Both must be merged into the runtime image.
3. **Native dependency closure:** the X11 subpackage declares FreeType, GIF, Android shared-memory support, JPEG, PNG, X11, Xext, Xi, Xrender and Xtst dependencies. The base package also depends on Android shmem/spawn, iconv, JPEG, zlib, LittleCMS, ALSA plugins and CA certificates. Determine the exact ELF `DT_NEEDED` closure for every shipped binary/library and bundle only required dependencies.
4. **Runtime extraction/execution:** prove that the APK can extract and execute the Bionic Java launcher and load its JNI libraries from app-private storage under Android 16's SELinux and dynamic-code restrictions.
5. **X server:** AWT's X11 toolkit still needs a local X server. The Termux:X11 source must be extracted from its Termux-specific app/companion-package assumptions before it can be used as an in-process standalone component.
6. **Fontconfig:** provide app-private fontconfig configuration/cache and bundled fonts. Test CJK glyph fallback, font metrics, and text input.
7. **Licensing:** audit OpenJDK GPLv2 + Classpath Exception, Termux patches and all native dependencies before redistribution.

## Proposed runtime assembly

Build the OpenJDK 25.0.5.1 source with the Termux Android/Bionic configuration, but replace Termux's fixed prefix with a relocatable install prefix and relative runtime lookup paths. Merge the base and X11 subpackage outputs into a single private runtime directory:

```text
app-private/runtime/jdk-25/
  bin/java
  lib/modules
  lib/server/libjvm.so
  lib/libawt.so
  lib/libawt_xawt.so
  lib/libfontmanager.so
  lib/libjawt.so
  lib/libverify.so
  lib/libjava.so
  lib/libnet.so
  lib/libnio.so
  lib/libinstrument.so
  lib/libmanagement.so
  lib/libzip.so
  lib/jli/libjli.so
  lib/security/
  conf/
  legal/
  include/
  jmods/java.desktop.jmod
  ...
app-private/runtime/deps/
  # Bionic-compatible dependencies, only those required by DT_NEEDED
app-private/runtime/x11/
  # standalone local X server, fonts and keyboard data
```

This tree is illustrative. The actual contents must come from the package install manifest and ELF dependency scan, not from this example list.

## Required proof sequence

### A. Java runtime

- Build the pinned OpenJDK 25.0.5.1 Android/Bionic source.
- Merge base and X11 outputs.
- Verify `java -version`, `java --list-modules`, and `java.desktop`.
- Verify that `libawt_xawt.so` loads and reports its transitive native dependencies resolved.
- Run a minimal Swing app with a `JFrame`, menus, text field, dialogs, BufferedImage and font rendering.
- Verify AWT can connect to the proposed local X server using only app-private/local IPC.

### B. Relocation

- Install the runtime under a test app's private files directory, not under `/data/data/com.termux/files/usr`.
- Verify no required absolute Termux path remains in launcher behavior, ELF RPATH/RUNPATH, configuration, fontconfig or JNI extraction.
- Test after app data is recreated and under a secondary Android user/profile if supported.
- Verify native libraries are loaded from the APK's private runtime and cannot accidentally resolve to a Termux installation.

### C. GeoGebra integration

- Launch the unmodified GeoGebra desktop entry point and desktop JAR classpath.
- Verify the original Swing frame and 2D canvas.
- Verify AWT focus, mouse capture, drag, wheel, clipboard, file dialogs, CJK fonts and IME.
- Test JOGL/GLX separately; the presence of `libawt_xawt.so` does not prove that JOGL can create a hardware-accelerated GLX context.

## Current decision

Promote Termux OpenJDK 25 + its X11 subpackage to the primary JVM build candidate. Retain the AndroidJBR JBR 25 build only as a fallback/reference because its documented configuration is headless and lacks `libawt_xawt.so`.

Do not claim the JVM gate is passed until the relocated runtime launches a real Swing window against the embedded X server on the target ARM64 Android device.
