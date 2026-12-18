# Standalone Xlorie Extraction Plan — No Termux Companion App

Status: canonical Termux:X11 source audited; extraction plan only. No forked native build or Android device test has been performed.

## Key source-level discovery

At upstream Termux:X11 commit `707567901d8412f68eacef384b918fcb609d7dc8`, the native server entry point is callable from JNI:

- `CmdEntryPoint.start(String[] args)` is a native method.
- `cmdentrypoint.cpp` implements the native start method and calls `lorieStartServer(...)`.
- `lorieStartServer` starts the X.Org server on a dedicated pthread inside the current Android process.
- The X server is compiled into `libXlorie.so` together with the Android EGL/GLES renderer and Android input/clipboard integration.
- The Android view connects to the server endpoint on loopback port 7892 and receives shared X-server state/buffers.
- The X server thread calls `dix_main`; it is not a separately booted Linux desktop or VNC session.

This means the Termux companion-package process launcher is not an architectural necessity for the server core. It is the existing product's integration and service-discovery mechanism. A GeoGebra host can potentially start the server directly from its own Activity process by adapting the JNI host entry point and view callbacks.

## Components to retain

Retain these upstream components as the technical base, subject to a full source/license audit:

- X.Org server sources and upstream patches under `lorie/src/main/cpp/xserver` and `lorie/src/main/cpp/patches`.
- `lorie/src/main/cpp/lorie/xserver/InitOutput.c` and `InitInput.c`.
- `lorie/src/main/cpp/lorie/renderer.cpp`, `buffer.c`, `shm/shmem.c`, and shared buffer/transport code.
- `lorie/src/main/cpp/lorie/activity/activity.cpp` for Android-to-X input and clipboard transport.
- The minimum JNI surface and `LorieView` rendering/input code needed to own the Android Surface.
- XKB and font data required by the X server.

## Components to remove or replace

The following are Termux product integration, not required by GeoGebra's X11/AWT goal:

1. **Companion package and shell loader.** Do not include `:shell-loader`, the companion `termux-x11` package, package-manager lookup, APK signature matching, or Termux install paths.
2. **External Activity broadcast handoff.** Replace `CmdEntryPoint`'s ACTION_START broadcast, PendingIntent/Binder handoff, polling and connection discovery with a direct in-process host callback. GeoGebra's Activity already owns the Surface and should attach it directly to the local server.
3. **Hard-coded Termux paths.** Replace `/data/data/com.termux/files/usr` fallbacks for `TMPDIR`, XKB, fonts and `libtermux-exec.so` with paths supplied by the host's app-private runtime configuration.
4. **Termux app dependencies.** Replace `MainActivity.findActivity`, `MainActivity.mExtraKeys`, preference references, Termux keyboard-bar behavior and Samsung DeX utilities with a small host interface.
5. **Fixed global server identity.** Make the X11 display/socket/port and lifecycle instance-scoped. Use a private Unix-domain socket where practical; if the current protocol requires TCP, bind only to 127.0.0.1 and choose an app-private per-instance port.
6. **Termux-only loader assumptions.** Do not use `app_process` or hidden Android framework APIs to create a synthetic system Context when a normal Activity Context is available.

## Proposed host API

Keep this adapter separate from GeoGebra's original desktop code:

```java
interface X11Host {
    Context context();
    void onServerReady(int display, String endpoint);
    void onServerFailure(String diagnostic);
    void onClipboardText(String text);
    void onInputTransformChanged(Matrix transform);
    void onServerStopped();
}
```

A GeoGebra Android Activity owns:
- one `X11Host` implementation;
- one embedded Xlorie server controller;
- one SurfaceView/Surface holder;
- lifecycle and app-private runtime paths.

The controller starts the native server once, passes its endpoint to the Java 25 AWT launcher as `DISPLAY`, and then attaches the same Activity-owned Surface to the native renderer. Server shutdown must be explicit and join the X-server/renderer threads; do not use process-wide `exit()` as the normal stop mechanism.

## Required source changes in the extraction fork

- Refactor `CmdEntryPoint` into a normal Android library controller constructed with an Activity/application Context.
- Replace native callbacks that call Termux-specific broadcasts with direct host callbacks.
- Ensure native server startup returns a handle and reports readiness/failure asynchronously.
- Add a native stop/join path. The upstream current server thread's `exit(dix_main(...))` behavior is unsuitable for an embeddable long-lived application process and must be replaced with a controlled server lifecycle.
- Refactor `LorieView` to depend on an interface, not a concrete `MainActivity`.
- Remove `InputStub`/extra-key-bar dependencies while preserving physical keyboard, mouse, touch, stylus and IME events.
- Make X11 endpoint selection instance-safe and ensure a failed/recreated Surface does not orphan the server.
- Ensure the X server can find bundled XKB data and fonts using explicit paths.
- Keep all modifications within the Android host/native display fork; do not modify GeoGebra's original Swing frame, desktop GUI classes, or math kernel.

## AWT connection contract

The Java launcher must receive an app-private environment with:
- `DISPLAY` set to the embedded server's local endpoint;
- `XAUTHORITY` set to an app-private cookie file if authorization is enabled;
- `TMPDIR` set to a writable app-private directory;
- `XKB_CONFIG_ROOT` pointing to bundled XKB data;
- fontconfig variables pointing to app-private font configuration/cache;
- `LD_LIBRARY_PATH` containing only the bundled Bionic runtime dependency directories.

AWT must connect as a normal X11 client. Do not use a custom GeoGebra drawing surface or a WebView in place of the Swing/AWT window system.

## Verification gates

1. Build the extracted `libXlorie.so` for `arm64-v8a` as a library inside a minimal Android app.
2. Start the server from the Activity process with no Termux package installed and no Termux path present.
3. Attach the Surface and verify X11 root buffer rendering, resize, pause/resume and clean shutdown.
4. Launch a minimal Swing application using the Bionic OpenJDK 25 X11 runtime with `DISPLAY` pointing at the local server.
5. Verify menus, text fields, dialogs, mouse capture, drag, wheel, keyboard, clipboard, IME and CJK fonts.
6. Run the unmodified GeoGebra desktop entry point and verify the 2D view.
7. Independently test JOGL/GLX context creation and query the actual renderer. GLES compositing alone is not proof of GeoGebra 3D GPU acceleration.

## Licensing

The inspected Termux:X11 repository is GPL-3.0. Any distributed derivative of the copied native server/view code must comply with GPL-3.0 source, notice and corresponding-source requirements. Also audit X.Org and all vendored/submodule licenses and patches. GeoGebra's own non-commercial use restrictions must be reviewed separately before distributing a combined APK.
