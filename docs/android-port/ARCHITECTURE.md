# Android Port Architecture — GeoGebra Classic 5

## Non-negotiable preservation boundary

The desktop application sources remain the reference implementation. The Android port must not redesign the Classic 5 UI, replace its mathematical kernel, or rewrite its interaction model. Android-specific work belongs in a separate host/runtime layer and narrowly scoped platform adapters. Do not change the desktop entry point or desktop UI classes merely to make an Android build appear to compile.

## Verified source facts

- The desktop entry point is `org.geogebra.desktop.GeoGebra3D`; it delegates to `GeoGebra.doMain(..., GeoGebraFrame3D::new)`.
- `GeoGebraFrame3D` extends `GeoGebraFrame`, and `GeoGebraFrame` extends `javax.swing.JFrame`.
- The desktop bootstrap uses AWT `Frame`, `Toolkit`, and Swing initialization. The frame implementation uses desktop windowing, focus, resize, printing, clipboard, drag-and-drop, and dialogs.
- `AppD` imports broad AWT and Swing APIs. The 2D view implementation uses `Graphics2D`, `BufferedImage`, AWT mouse listeners, and Swing panels.
- The 3D view creates a desktop renderer and inserts its JOGL canvas into a Swing panel.
- The desktop Gradle module targets Java 25 and depends on JOGL, GlueGen, JNA, and GIAC. Its native runtime variants include Linux AArch64 for JOGL/GlueGen, but the shown GIAC runtime variants do not include Linux AArch64.
- The version catalog already declares a separate `giac-android` artifact. Its compatibility with the desktop CAS adapter has not yet been established.

## Architectural conclusion

A standard Android Activity cannot host the existing Swing `JFrame` unchanged: Android does not provide a desktop AWT/X11 window system. Merely packaging the desktop JAR and a Linux JVM in an APK is insufficient.

To preserve the existing Swing/AWT application, the runtime must provide all of the following inside the standalone APK:

1. An ARM64 Linux userspace and compatible Java 25 runtime.
2. A local display server path for the JVM's Linux AWT/X11 backend.
3. An Android-backed display surface for that local server, with no network display and no VNC/remote-desktop hop.
4. Input translation from Android touch, stylus, mouse, keyboard, and IME into the X input events expected by AWT.
5. Linux AArch64 native dependencies for JOGL/GlueGen and a verified CAS/GIAC bridge.
6. App-private filesystem, lifecycle, permissions, and content-provider integration.

The display server must be embedded/local and surface-backed. This is not a remote desktop architecture. A separate Android Activity can own the Android Surface and lifecycle while the original Java application remains a Linux process. The Android host must not reimplement GeoGebra's menus, toolbars, canvas, or construction logic.

## Critical feasibility gates

### Gate A — AWT/X11 viability

Before building the full APK, prove that the chosen ARM64 Linux JVM can launch a minimal Swing test containing a JFrame, menus, text input, dialogs, mouse capture, and resize events against the proposed in-process/local display server, rendered into an Android Surface. No PRoot, VNC, network socket, or desktop redesign may be used in the final path.

### Gate B — 2D rendering and input

Run the unmodified Classic 5 desktop application and verify that its 2D canvas renders correctly. Validate pointer motion, click, double-click, drag, wheel, keyboard shortcuts, focus transitions, IME composition, clipboard, and file dialogs. Any touch-to-mouse policy belongs in the Android host and must not change GeoGebra's internal event handlers.

### Gate C — 3D renderer

Verify JOGL 2.6 Linux AArch64 native loading and OpenGL context creation on the device. If direct GL interop with Android's Surface/EGL is not supported, document the precise boundary; do not claim GPU acceleration based only on CPU rendering or software rasterization.

### Gate D — CAS and native libraries

Resolve the absence of a declared Linux AArch64 GIAC runtime in the desktop module. Test whether the Android GIAC artifact can be used through a dedicated Android native adapter without changing the mathematical semantics. CAS availability must be tested independently from geometry and algebra.

### Gate E — licensing and redistribution

Review GeoGebra's current licensing terms before distributing binaries or bundling source/native dependencies. The source tree itself warns that the overall package is free for non-commercial use only; this must be resolved before any public APK release.

## Implementation sequence

1. Keep the desktop source tree untouched and create an isolated Android host/runtime module.
2. Build the smallest Android Surface + local display-server + Linux ARM64 JVM proof of concept.
3. Pass Gate A before attempting to package GeoGebra.
4. Add the original desktop runtime classpath and native libraries; do not fork or replace the UI.
5. Pass 2D/input and 3D/CAS gates independently.
6. Package a standalone APK, then test lifecycle, persistence, keyboard/IME, file import/export, and sustained GPU rendering on physical ARM64 hardware.

## Acceptance criteria

- The visible Classic 5 interface is the original desktop UI, not a web or native redesign.
- Mathematical commands, construction behavior, tools, menus, and file formats remain unchanged.
- The final app is standalone and does not require Termux, a PC, VNC, or a network display.
- All runtime components are bundled or installed as part of the APK's own setup.
- 2D, 3D, CAS, pointer input, keyboard/IME, and file I/O are individually verified.
- Performance claims distinguish actual GPU acceleration from software rendering.


## Architecture update — preferred implementation path

The original architecture above described a generic ARM64 Linux JVM and local X server as the target. Source audits have now identified more concrete Android-native candidates:

- **JVM:** Termux OpenJDK 25.0.5.1 for Android/Bionic, merged with its `openjdk-25-x` X11 subpackage. The X11 subpackage contains `java.desktop.jmod` and `libawt_xawt.so`. This replaces the initial glibc Linux JRE as the primary candidate.
- **X server:** extract the in-process X.Org server + Android EGL/GLES renderer from Termux:X11's `libXlorie.so`. Its JNI entry point calls `lorieStartServer`, which starts the X server thread in the Android process. The Termux companion package, app_process bootstrap and broadcast handoff must be removed/replaced by a direct Activity-owned host interface.
- **Standalone packaging:** both components must be relocated into the GeoGebra app-private directory; no Termux package, PRoot, VNC or external X server may be required.

Detailed source findings and extraction gates are recorded in:
- `TERMUX_OPENJDK25_X11_RUNTIME_SPIKE.md`
- `STANDALONE_XLORIE_EXTRACTION_PLAN.md`
- `DISPLAY_SERVER_SPIKE.md`

The AWT/X11 and JOGL/GLX gates remain unpassed. The final Android GLES compositor must not be confused with GeoGebra's own 3D renderer.


## CAS implementation update

The primary CAS candidate is now GeoGebra's own Android GIAC artifact, not a Linux AArch64 GIAC build. The version catalog pins `org.geogebra:giac-android:70523`; the upstream Android AAR contains `libjavagiac.so` and `libc++_shared.so`. A packaging alias from `libjavagiac.so` to the desktop loader's expected `libjavagiac64.so` may allow the existing SWIG wrappers and desktop CAS loader to remain unchanged. This still requires exact version 70523 JNI-symbol and runtime regression tests; see `GIAC_ANDROID_COMPATIBILITY_SPIKE.md`.


## 3D renderer update

The stock JOGL Android ARM64 build is not sufficient for the desktop renderer: upstream JOGL explicitly disables native AWT integration on Android and selects its Android/EGL NativeWindow backend rather than X11/GLX. GeoGebra's original Swing 3D component therefore still needs a dedicated Bionic AWT/GLX JOGL port or a compatible renderer adapter that leaves the original GeoGebra UI and mathematical behavior intact. See `JOGL_ANDROID_3D_COMPATIBILITY_SPIKE.md`.


## Active CI route supersedes earlier runtime proposals

The active implementation is now the Ubuntu 24.04 ARM64 glibc rootfs + Android ARM64 PRoot route, not the earlier Bionic OpenJDK 25 proposal. The rootfs includes OpenJDK 17. The repository's `java-conventions.gradle.kts` sets Java compilation to version 17; the desktop module's Java 25 setting applies to its Gradle `run` task, not the installed JAR bytecode target. Thus Java 17 is the correct current runtime baseline.

The current integration path is:

1. Android Activity owns the Termux:X11 `MainActivity`/LorieView and its Surface/input handling.
2. The embedded `CmdEntryPoint` starts Xlorie from the same APK via `app_process`; its native library is loaded from the APK's extracted `nativeLibraryDir`.
3. Android ARM64 PRoot starts the Ubuntu ARM64 glibc rootfs and binds the same app-private temporary directory to Linux `/tmp`.
4. Linux OpenJDK 17 first runs `AwtSurfaceSmoke.java` against that display. The unchanged GeoGebra desktop entry point is launched only after the smoke test succeeds.
5. The original desktop JARs and Linux GIAC JNI remain separate from the Android Host and are not rewritten.

This is the active route to validate. The Bionic OpenJDK 25 experiment remains a fallback/reference only.
