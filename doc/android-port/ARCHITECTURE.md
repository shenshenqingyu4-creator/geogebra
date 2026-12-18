# Android port architecture assessment (Classic 5 preservation)

## Non-negotiable product constraints

- Preserve the upstream GeoGebra Classic 5 desktop UI and its existing commands, tools, menus, views, file formats, and interaction semantics.
- Do not redesign the desktop interface or replace it with the web application.
- Deliver a standalone Android APK for ARM64. The Linux userspace/runtime must be packaged in the APK; no Termux, VNC app, external Linux image, or companion app is required.
- Android owns the Activity, Surface lifecycle, system bars, touch-to-pointer translation, soft keyboard, storage permissions, and app packaging.
- Use a persistent desktop-style pointer overlay. Touch moves the pointer; tap emits a mouse click; long-press can emit secondary click; drag emits press/move/release. Preserve real mouse input when a hardware mouse is connected.
- Show the Android IME when a GeoGebra text-entry component receives focus, and bridge committed text plus delete/enter/navigation keys into the desktop input path.
- Do not impose an artificial frame-rate cap. Prefer hardware-accelerated rendering where the selected graphics bridge and device driver actually support it.

## Source findings

The upstream Classic 5 entry point is the desktop Java application, not the web app:

- `source/desktop/desktop` applies Gradle's `application` plugin and sets `org.geogebra.desktop.GeoGebra3D` as the main class.
- `GeoGebra.java` creates the desktop `GeoGebraFrame`; `GeoGebraPanel.java` extends `javax.swing.JPanel`. The current UI therefore depends on Java AWT/Swing.
- The desktop module depends on FlatLaf, JOGL/GlueGen, JNA, and `org.geogebra:giac-jni`.
- The Gradle build currently declares JOGL and GlueGen native artifacts for Linux AMD64, Windows AMD64, and macOS Universal. It does not declare Linux ARM64 native artifacts.
- The shared Java compile toolchain is Java 17. The desktop `run` task separately requests a Java 25 launcher; this distinction matters when packaging the runtime.
- The JOGL module is a distinct subproject (`source/desktop/jogl2`), so the OpenGL/native boundary can be isolated and tested without changing the GeoGebra UI.
- The root version catalog already declares Android Gradle Plugin 8.7.2 and an `org.geogebra:giac-android:70523` artifact alias. This is a useful lead for reusing GeoGebra's Android-targeted CAS native packaging, but the catalog entry alone does not prove that the artifact resolves, matches this source revision, or can replace the desktop `javagiac` dependency. Those points must be tested before integration.

## Runtime direction

The selected approach is an embedded ARM64 Linux userspace plus a Java desktop runtime and a display/input bridge hosted by the Android APK. Android continues to use the Android kernel; this is not a separate Linux kernel or a conventional full virtual machine.

The first technical gate is to provide a real AWT-compatible windowing backend. `GeoGebraFrame` extends `javax.swing.JFrame`, so the application creates top-level desktop windows, dialogs, menus, and popups; it is not just a canvas that can be dropped into an Android `SurfaceView`. A Linux userspace alone does not provide a display server. The packaged runtime therefore needs an embedded X11-compatible display server/windowing path (or a proven AWT backend that targets Android surfaces) plus input, clipboard, file chooser, and window lifecycle forwarding. A separate VNC client/server app is not acceptable under the standalone-APK requirement.

The second technical gate is native ARM64 compatibility:

1. Build or obtain an ARM64 Linux Java runtime compatible with the project toolchain.
2. Verify JOGL and GlueGen Linux ARM64 builds and their EGL/Vulkan/OpenGL integration on Adreno 735.
3. Verify the GIAC JNI library for Linux ARM64. Investigate the existing `giac-android` artifact before attempting to rebuild GIAC; do not assume it is binary-compatible with the desktop `javagiac` API.
4. Verify JNA and all transitive native dependencies.
5. Benchmark the display bridge and input latency on the target tablet before selecting the final rendering path.

## Pointer and keyboard bridge

Implement pointer emulation in the Android host rather than rewriting GeoGebra's drawing tools. Maintain explicit pointer states (default, text, crosshair, hand/link, wait, and resize variants), correct hotspots, scale-aware dimensions, and pressed/dragging state. Cursor artwork must be included only after its origin and redistribution license are verified; a third-party Windows-like theme must not be represented as Microsoft's official Windows 11 assets.

For text entry, use Android's InputMethod framework in the host and a narrow event bridge into the Linux desktop session. Test Latin, Chinese IME composition/commit, digits, mathematical symbols, backspace, enter, and navigation separately. IME composition must not be converted prematurely into individual key presses.

## Implementation sequence

1. Resolve and inspect the existing `giac-android:70523` artifact; compare its Java API and ABI with the desktop CAS dependency.
2. Build a reproducible Linux ARM64 desktop distribution from the unchanged upstream Classic 5 sources, or document the exact incompatibility that forces a different runtime boundary.
3. Establish a minimal Android APK that launches the ARM64 userspace and displays the original desktop window without UI modifications.
4. Add the persistent pointer overlay and touch-to-mouse event translation.
5. Add Android IME and key-event forwarding.
6. Package all required runtime/native resources into the APK and add lifecycle, storage, and offline-start handling.
7. Run feature regression checks for geometry, algebra, CAS, spreadsheet, 3D, save/open/export, and tool interactions.

## Verification gates

- **G0 — Dependency reality:** confirm that every required ARM64 native artifact exists and resolves. A successful dependency report on an ARM64 runner is not enough if Gradle still resolves AMD64 classifier jars.
- **G1 — Windowing:** launch the unmodified Swing application and verify frame creation, menus, modal dialogs, popups, focus, resize, and clipboard.
- **G2 — Graphics:** verify JOGL context creation and hardware acceleration on the target Adreno GPU; record the actual renderer rather than assuming GPU use.
- **G3 — Input:** verify hardware mouse, touch pointer, tap, secondary click, drag, wheel, Chinese IME composition/commit, and keyboard navigation.
- **G4 — CAS/native:** verify GIAC initialization and representative symbolic calculations on ARM64.
- **G5 — Standalone packaging:** install and launch on a clean device with no Termux, external X server, VNC, or downloaded rootfs dependency.

## Current status

This document records source inspection and the architecture gates. It is not evidence that an APK has been built or that the Linux ARM64 graphics/native stack has passed device testing. No UI redesign or upstream application behavior changes are authorized by this plan.


## Verified GIAC Android native artifact (2026-12-18)

The ARM64 GitHub Actions probe successfully retrieved the GeoGebra Maven
publication `org.geogebra:giac-android:70523` from
`https://repo.geogebra.net/releases`. The AAR contains:

- `jni/arm64-v8a/libjavagiac.so` (18,865,640 bytes)
- `jni/arm64-v8a/libc++_shared.so` (9,236,352 bytes)

This confirms that an Android ARM64 GIAC shared library is published and can be
packaged by AGP. It does **not** yet prove that the desktop `javagiac` Java
wrapper can call this Android binary, that its exported JNI symbols match, or
that the CAS initializes correctly on the target tablet. The AAR's
`classes.jar` is only 22 bytes, so the Java wrapper remains a separate
artifact/API concern.

The Android host declares the GIAC AAR and compiles the exact SWIG Java wrapper
sources from `source/shared/giac-jni`. The host APK build verifies AAR
resolution and ARM64 native packaging. This only validates the Android-side
candidate; the Linux desktop runtime requires a separately built glibc
`libjavagiac64.so`.


## Verified Linux ARM64 JOGL/GlueGen artifacts

The ARM64 runner verified that Maven Central serves both
`org.jogamp.jogl:jogl-all:2.6.0:natives-linux-aarch64` and
`org.jogamp.gluegen:gluegen-rt:2.6.0:natives-linux-aarch64`. The desktop
variant helper and desktop runtime configuration now include these Linux
AArch64 classifiers.

These are **Linux AArch64** native artifacts for a glibc Linux JVM. They are
not Android `arm64-v8a` libraries and must not be loaded directly into the
Android process. Their availability removes one dependency-resolution blocker
for a packaged Linux ARM64 runtime, but does not solve the Android GPU/display
bridge or prove Adreno acceleration.

The GIAC publication differs: the verified ARM64 library is in the Android
AAR, while the existing published desktop GIAC native classifiers discovered
so far are Windows AMD64, Linux AMD64, and macOS Universal. A Linux AArch64
GIAC build for the embedded glibc runtime remains a separate build requirement.


## ARM64 source and dependency validation (2026-12-18)

A native `ubuntu-24.04-arm` GitHub Actions run completed successfully:

- The unchanged Classic 5 desktop Java source set compiled with
  ` :desktop:compileJava ` on AArch64.
- The desktop `runtimeClasspath` resolved successfully on AArch64.
- JOGL 2.6.0 and GlueGen 2.6.0 Linux AArch64 native artifacts were found.
- The existing desktop GIAC native classifier for Linux AArch64 is not published
  at the tested Maven coordinate.

The compile result is important: the original Java desktop application does
not need an Android-specific rewrite to compile for the ARM64 Linux JVM. It does
not prove the runtime can open a window or create a GPU context.

The separate `android-linux-runtime/` pipeline now builds a glibc Ubuntu ARM64
userspace, tests Swing/AWT under Xvfb, and builds the missing Linux ARM64 GIAC
JNI library from the separate `geogebra/giac` native source repository. The
generated native library is named `libjavagiac64.so`, matching the unchanged
Classic 5 Linux classpath loader. These native/rootfs jobs are still being
validated; no successful combined Linux runtime artifact is claimed yet.


## Android X11 display-server investigation

Three source-level candidates were inspected:

- `termux/termux-x11` is a real Android NDK/Xorg server. Its `LorieView`
  renders the X server output through an Android `SurfaceView`/OpenGL path and
  already contains Android IME and pointer-input handling. Its documented
  distribution, however, consists of an Android add-on app plus a companion
  Termux package. The standalone-host integration must extract the reusable
  server, renderer, and launch path into this application's process; simply
  depending on the published app would violate the no-companion-app constraint.
  Its project is GPL-3.0 and must be handled accordingly.
- `N-Olbert/TouchX11` is MIT-licensed and has an Android frontend, but its own
  README documents missing X11 extensions and performance limitations. It is
  not a suitable default for a full-featured GeoGebra desktop workload.
- The Termux:X11 implementation is not merely a remote display client: the
  `lorie` Android library builds the X server and its Surface renderer into
  `libXlorie.so`. `LorieView` exposes native mouse, key, text, touch, resize,
  cursor, and Surface lifecycle entry points. Its Xorg sources and Android
  JNI renderer are therefore a concrete candidate for reuse inside this APK.
  The upstream project is GPL-3.0 and has many native Git submodules. Its
  standard product still expects a companion Termux package, so the required
  work is to call the in-process server API directly and provide the X client
  transport to PRoot without installing that package.
- A pinned upstream revision
  `707567901d8412f68eacef384b918fcb609d7dc8` is now used by a CI build probe.
  The probe builds its Android app and verifies the ARM64
  `lib/arm64-v8a/libXlorie.so` payload. This is a native build feasibility
  check only; it does not yet mean the Lorie library is integrated into the
  GeoGebra host Activity or that the Linux JVM can connect to it.

The next display-layer implementation should be based on an embedded Android
Surface-backed X server, not a separate X server APK, VNC, or a redesigned
GeoGebra canvas. The original desktop application remains a Linux JVM process.


## Main-program preservation audit (2026-12-18)

A GitHub compare against `main` confirms that no GeoGebra application Java
source under `source/**/src/main/**` was changed. The only changes under
`source/` are Gradle build-logic and desktop dependency configuration for
Linux AArch64 native classifiers. The Classic 5 entry point, Swing/AWT UI,
tools, menus, and application behavior remain upstream code. The Android host
and Linux runtime are separate layers.

## Latest runtime implementation notes (2026-12-18)

- The Android host now checks for the standalone runtime assets and installs
  the compressed Linux ARM64 rootfs into app-private storage on first launch.
- The tar extractor preserves file and directory permissions; directory modes
  are applied after extraction so restrictive modes cannot interrupt unpacking.
- The rootfs build installs OpenJDK 17 JDK, not only the JRE, because its
  Swing/AWT smoke test compiles a small Java source file inside the ARM64
  guest. The build mounts `/proc`, `/dev`, and `/sys` for chroot package
  configuration and removes those mounts before creating the archive.
- Android ARM64 PRoot has compiled successfully. The host APK has compiled
  successfully in earlier CI runs. The latest rootfs and Linux GIAC build
  attempts are being rerun after build-script corrections.
- The embedded X11 probe is independent of the Linux/GIAC jobs. Its success
  would prove that the upstream Surface-backed X server builds for Android
  ARM64, not that it has been connected to the original GeoGebra desktop
  process.

The final standalone APK remains blocked on completing and testing the
X11-to-PRoot X client transport, the Linux ARM64 GIAC build, and real-device
Swing/AWT window rendering. No final working APK is claimed at this stage.
