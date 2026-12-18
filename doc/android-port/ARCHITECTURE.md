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

## Runtime direction

The selected approach is an embedded ARM64 Linux userspace plus a Java desktop runtime and a display/input bridge hosted by the Android APK. Android continues to use the Android kernel; this is not a separate Linux kernel or a conventional full virtual machine.

The first technical gate is to provide a real AWT-compatible windowing backend. `GeoGebraFrame` extends `javax.swing.JFrame`, so the application creates top-level desktop windows, dialogs, menus, and popups; it is not just a canvas that can be dropped into an Android `SurfaceView`. A Linux userspace alone does not provide a display server. The packaged runtime therefore needs an embedded X11-compatible display server/windowing path (or a proven AWT backend that targets Android surfaces) plus input, clipboard, file chooser, and window lifecycle forwarding. A separate VNC client/server app is not acceptable under the standalone-APK requirement.

The second technical gate is native ARM64 compatibility:

1. Build or obtain an ARM64 Linux Java runtime compatible with the project toolchain.
2. Verify JOGL and GlueGen Linux ARM64 builds and their EGL/Vulkan/OpenGL integration on Adreno 735.
3. Verify the GIAC JNI library for Linux ARM64. If no compatible artifact exists, build it from its permitted source or isolate the unsupported CAS feature; do not silently ship a non-working CAS path.
4. Verify JNA and all transitive native dependencies.
5. Benchmark the display bridge and input latency on the target tablet before selecting the final rendering path.

## Pointer and keyboard bridge

Implement pointer emulation in the Android host rather than rewriting GeoGebra's drawing tools. Maintain explicit pointer states (default, text, crosshair, hand/link, wait, and resize variants), correct hotspots, scale-aware dimensions, and pressed/dragging state. Cursor artwork must be included only after its origin and redistribution license are verified; a third-party Windows-like theme must not be represented as Microsoft's official Windows 11 assets.

For text entry, use Android's InputMethod framework in the host and a narrow event bridge into the Linux desktop session. Test Latin, Chinese IME composition/commit, digits, mathematical symbols, backspace, enter, and navigation separately. IME composition must not be converted prematurely into individual key presses.

## Implementation sequence

1. Build a reproducible Linux ARM64 desktop distribution from the unchanged upstream Classic 5 sources.
2. Establish a minimal Android APK that launches the ARM64 userspace and displays the original desktop window without UI modifications.
3. Add the persistent pointer overlay and touch-to-mouse event translation.
4. Add Android IME and key-event forwarding.
5. Package all required runtime/native resources into the APK and add lifecycle, storage, and offline-start handling.
6. Run feature regression checks for geometry, algebra, CAS, spreadsheet, 3D, save/open/export, and tool interactions.

## Additional source-level constraints\n\n- `GeoGebraFrame` extends `JFrame` and implements desktop window/focus/resize/printing behavior. A single framebuffer capture is insufficient: menus, modal dialogs, owned windows, focus transitions, and resizing must remain functional.\n- `AppD` imports AWT event, clipboard, cursor, toolkit, image, and Swing widget APIs. The host bridge must cover more than drawing-area mouse input.\n- The Java source compatibility target is 17, while the desktop run task explicitly selects a Java 25 launcher. The packaged Java runtime should therefore be Java 25 (or another tested runtime proven to execute the produced bytecode and dependencies); Java 17 alone must not be assumed sufficient.\n- `desktop-variants.gradle.kts` defines only `natives-linux-amd64`, `natives-windows-amd64`, and `natives-macosx-universal`. There is no Linux ARM64 classifier helper in the current build logic. Adding an ARM64 classifier name without confirming that every native artifact is published under that classifier would break dependency resolution.\n- The current `desktop` dependency graph includes `fr.ujf-grenoble:javagiac` through `giac-jni`, so CAS native compatibility is a release-blocking gate, not an optional graphics detail.\n\n## Current status

This document records source inspection and the architecture gates. It is not evidence that an APK has been built or that the Linux ARM64 graphics/native stack has passed device testing. No UI redesign or upstream application behavior changes are authorized by this plan.
