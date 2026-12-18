# JOGL 3D / AWT GLCanvas Android Compatibility Spike

Status: source-level build-system audit only. No JOGL native library has been built or run on the tablet.

## GeoGebra requirement

The desktop GeoGebra 3D implementation embeds a JOGL renderer component inside the original Swing desktop frame. The desktop module depends on JOGL 2.6.0 and GlueGen 2.6.0, and declares Linux AArch64 native variants for both. Those Linux variants are not Android/Bionic binaries and must not be copied into the APK as if they were Android libraries.

The required compatibility target is not merely OpenGL ES availability. It is the original desktop AWT integration path: JOGL must provide the AWT component expected by GeoGebra, acquire a valid drawable from the AWT/X11 window, create a context, and render the existing GeoGebra 3D scene without rewriting the GeoGebra UI.

## Upstream JOGL Android build findings

The inspected upstream JOGL source is `sgothel/jogl` at commit `81433daefcba76fe56d19fa008c675e9d2cc44b4`.

- JOGL has an Android ARM64 cross-build script: `make/scripts/make.jogl.all.android-aarch64-cross.sh`.
- Android has a dedicated native compiler/linker configuration and packages Android-specific Java classes under `jogamp/opengl/android/**`.
- The JOGL build explicitly sets `setup.noNativeAWT` when `isAndroid` is true.
- The Android NativeWindow configuration selects Android/EGL native code, not the X11/GLX native configuration.
- The AWT/NativeWindow integration and JAWT paths are separate build targets; Android's normal JOGL target excludes the native AWT integration.

Therefore the stock Android JOGL artifact is not a drop-in replacement for the desktop JOGL runtime used by GeoGebra. It provides Android EGL/OpenGL support, but that does not establish compatibility with GeoGebra's original Swing `GLCanvas` path.

## Xlorie interaction

The extracted Xlorie server includes the X.Org GLX protocol implementation and links GLESv2 for its own Android-side buffer renderer. That is not proof of a complete JOGL-compatible GLX client/server stack.

Three separate GPU contexts must not be conflated:

1. Android EGL/GLES context used by Xlorie to composite X server buffers to the Android Surface.
2. X server's GLX protocol implementation and its server-side rendering path.
3. GeoGebra's JOGL context created by the Linux-style desktop Java application.

Only item 3 directly proves that GeoGebra's 3D renderer is GPU accelerated.

## Viable investigation branches

### Branch A — Bionic JOGL desktop/X11 backend

Fork JOGL/GlueGen 2.6.0 and build the desktop AWT/X11/GLX native components for Android/Bionic:
- retain JOGL's desktop AWT Java packages and JAWT bridge;
- compile NativeWindow X11 and JOGL GLX code against the same Bionic X11 client libraries used by the Java 25 AWT backend;
- provide a compatible Bionic `libGL.so`/GLX client implementation;
- verify that Xlorie's GLX server supports the exact visuals, FBConfigs, context attributes, and GL versions requested by JOGL;
- ensure no glibc-only dependencies remain.

This is the closest route to leaving GeoGebra's desktop 3D code unchanged, but it is a substantial native port and the GLX client/server compatibility is unproven.

### Branch B — Android EGL backend behind the existing renderer interface

Investigate whether the existing GeoGebra renderer abstraction can be satisfied by a custom JOGL/EGL component while preserving the original Swing layout and all 3D interaction semantics. This may require a narrowly scoped renderer adapter or JOGL fork, but it must not redesign the GeoGebra interface or alter mathematical behavior.

A naive Android `GLSurfaceView` replacement is not acceptable if it requires rewriting the GeoGebra frame, view hierarchy, event routing, or 3D tools.

### Branch C — X11 GLX indirect rendering

Test whether the Xlorie X server advertises GLX extensions and can service a minimal GLX client. If it only supports indirect rendering through a software path, this may preserve correctness but will not satisfy the hardware-accelerated 3D target. Record the GL vendor, renderer, version, visual, FBConfig, and direct/indirect status from the client context.

## Mandatory prototype order

1. Build the Bionic OpenJDK 25 + X11 AWT runtime.
2. Extract Xlorie and launch a minimal Swing window.
3. Run an X11 GLX capability probe against the embedded server before building JOGL.
4. Build JOGL/GlueGen 2.6.0 Android/Bionic desktop-AWT/GLX variants only after the server capabilities are known.
5. Run a minimal AWT `GLCanvas` test, query actual GL context strings and verify continuous rendering/resizing.
6. Launch GeoGebra Classic 5 unchanged and verify its 3D view, pointer/touch interactions, resize, and sustained frame pacing.

## Go/no-go rule

The stock JOGL Android artifact is **not** the solution for the original desktop AWT renderer. Do not report GeoGebra 3D support until an actual AWT GLCanvas test succeeds through the selected Bionic/X11/GLX path and GeoGebra's own 3D renderer reports a hardware renderer. A successful Xlorie GLES compositor test is insufficient.
