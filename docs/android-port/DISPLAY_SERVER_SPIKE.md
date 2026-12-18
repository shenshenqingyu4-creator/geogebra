# Display Server Spike — Android Surface + Original Swing/AWT

Status: source-level feasibility study; no Android device build has been run yet.

## Decision summary

The old XServer-XSDL implementation is not acceptable as the primary display backend for this project. Its own README describes an SDL framebuffer copy path and explicitly states that it has no OpenGL hardware acceleration. It is useful only as a historical proof that an Android app can host an X server.

A stronger candidate is the Android-native SurfaceView/JNI architecture used by the Termux:X11 family (the inspected source snapshot is a public downstream fork at `xodiosx/XoDos`, not a verified upstream checkout). It provides a Java `SurfaceView`, native Android `ANativeWindow`/EGL renderer, Android input handling, shared buffers, and an X-server connection over loopback TCP. The renderer uses EGL + OpenGL ES 2 and disables swap interval in the inspected implementation; it is not a VNC framebuffer path.

This is a candidate to embed/fork into the standalone APK, not a drop-in solution. It still requires substantial integration and licensing review.

## Source observations

### XServer-XSDL (rejected for primary use)

The public `pelya/xserver-xsdl` README says:
- XSDL uses an SDL 1.2 backend.
- X screen data is copied into an SDL buffer and then uploaded to an OpenGL texture.
- It explicitly lists: “No OpenGL hardware acceleration.”
- Text input is described as hacky.

That architecture would make the original Swing 2D view rely on CPU-side drawing and an extra copy, and it does not satisfy the desired native 3D acceleration path.

### Termux:X11-style native Surface renderer (preferred investigation target)

Inspected source files in a public downstream source snapshot:
- `termux-x11/src/main/java/com/termux/x11/LorieView.java`
- `termux-x11/src/main/cpp/lorie/activity.c`
- `termux-x11/src/main/cpp/lorie/renderer.c`
- `termux-x11/src/main/cpp/lorie/lorie.h`
- `termux-x11/build.gradle`

Observed implementation details:
- `LorieView` extends Android `SurfaceView` and registers a `SurfaceHolder.Callback`.
- Surface lifecycle is passed to native code through `surfaceChanged(Surface)`.
- The Java view handles Android touch, keyboard, stylus, and IME pathways and exposes native event methods.
- The native side obtains an `ANativeWindow` from Android Surface and creates EGL display/context/window-surface objects.
- The renderer uses GLES2 shaders to draw shared X-server buffers into the Android window surface.
- The X-server and Android renderer are separate processes in the inspected design and exchange events/shared buffers. The Java side attempts a connection to loopback address `127.0.0.1` on a fixed port; this is local IPC, not an external remote desktop connection.
- Shared state and buffer handles are passed with Unix-domain socket ancillary file descriptors and shared memory / Android hardware-buffer mechanisms.
- The module is already structured as an Android library, which is a useful integration pattern for a self-contained APK.

## Important limitation: GPU presentation is not equivalent to accelerated GeoGebra rendering

The inspected renderer proves that the final X framebuffer can be composited to an Android Surface using EGL/GLES. It does **not** prove that:
- the X server exposes GLX or a usable EGL platform for JOGL;
- JOGL's `GLCanvas` can create an OpenGL context against that X server;
- GeoGebra's 3D renderer can share the Android GPU context;
- Java2D's Swing rendering is GPU accelerated.

GeoGebra's desktop 3D path uses JOGL, creates a desktop AWT `Component3D`, and embeds it into a Swing panel. Its normal JOGL path is not automatically compatible with an Android SurfaceView-backed X server. The exact GLX/EGL integration is a separate hard gate.

## Proposed standalone process topology

All components must be packaged in the same APK and app-private storage:

```text
Android Activity
  └── SurfaceView + input/IME bridge (embedded Android library)
       └── EGL/GLES compositor (ANativeWindow)
            ⇅ local shared buffers + loopback/Unix IPC
       X server process (ARM64, bundled)
            ⇅ local X11 socket
       Linux ARM64 JVM process
            └── original GeoGebra Classic 5 desktop JARs
```

No Termux installation, separate XServer-XSDL app, VNC, PRoot, public network listener, or remote host is required in the intended product. The local X server and JVM may be separate child processes within the APK sandbox; this does not make the UI a remote desktop.

## Next engineering gates

1. **Source provenance and license:** obtain the canonical Termux:X11 source/revision, review its license and all native dependencies, and avoid relying on an unverified downstream fork.
2. **Build isolation:** build the Android Surface renderer as an Android library and the X server as a bundled ARM64 executable/library. Confirm the process launch and IPC work without Termux services or paths.
3. **AWT smoke test:** run a Java 25 ARM64 JVM with a minimal Swing JFrame against the embedded server. Validate menu, text field, dialog, resize, pointer capture, keyboard, clipboard, and IME.
4. **JOGL/GLX test:** query server extensions and attempt a minimal JOGL GLCanvas. If GLX is absent or context creation fails, the original GeoGebra 3D desktop renderer cannot be claimed to work through this display stack. Investigate a narrowly scoped native EGL bridge only if it can preserve the original GeoGebra UI and semantics.
5. **GeoGebra 2D test:** launch the original desktop JAR unmodified and measure CPU rendering, frame pacing, memory copies, and input latency.
6. **CAS test:** independently resolve the missing Linux AArch64 GIAC native runtime in the desktop module; the catalog's `giac-android` artifact is not evidence that the desktop JNI adapter can load it.

## Acceptance rule

Do not call the project “GPU accelerated” merely because the final Android surface is presented by GLES. Record separately:
- GeoGebra 2D Java2D rasterization path;
- X-server framebuffer transport/copy path;
- final GLES composition path;
- GeoGebra 3D JOGL context and renderer path.

A successful prototype must report actual GL vendor, renderer, and version from the GeoGebra 3D context, not only from Android EGL.


## Follow-up source audit: canonical upstream revision

The canonical upstream repository was inspected at Termux:X11 commit `707567901d8412f68eacef384b918fcb609d7dc8`. This corrects and narrows the earlier downstream-fork observations above.

### Actual upstream packaging and process model

- The Android module is named `:lorie`, is an Android **library**, and the shipped application module `:lorie-app` depends on it.
- `LorieView` is not an isolated reusable widget. It extends `FrameLayout`, implements the project's `InputStub`, and directly references `MainActivity`, preferences, and app-specific input classes.
- The JNI library is built as `libXlorie.so`. The CMake build compiles substantial X.Org server code (including the X server GLX protocol implementation) and the Android EGL/GLES renderer into this shared library. It is not simply a Java SurfaceView that connects to an arbitrary standalone X server.
- `LorieView` creates per-view native state and connects to an Xlorie server endpoint on loopback TCP port `PORT`. The X server side is launched through the Termux companion package and loader infrastructure.
- The upstream README explicitly requires **both** the Android APK and a companion Termux package from the Termux graphical repository. It does not describe a self-contained one-APK deployment.
- The `:shell-loader` module is an Android/Termux package bootstrap and compatibility loader. It is not a generic glibc dynamic loader for running an arbitrary Linux JRE.
- The Android module derives the host application ID, builds app-specific AIDL headers, and assumes the Termux package identity. Simply adding `:lorie` as a Gradle dependency to GeoGebra will not produce a working embedded X server.

### GPU/GLX boundary

The renderer source creates an EGL context on the Android native window and uses GLES to composite X server buffers to the Surface. The X server CMake recipe also compiles the X.Org GLX protocol implementation and links GLESv2 into `libXlorie.so`.

These facts are promising but do **not** prove that a Linux JOGL client can create a direct, hardware-accelerated GLX context. In particular, the source audit does not establish the availability of a compatible GLX client library, a direct-rendering/DRI driver path, or the exact GLX visual/configuration semantics required by JOGL. The renderer's GLES context is the Android-side compositor context; it must not be confused with GeoGebra's own JOGL context.

### Revised decision

Treat upstream Termux:X11 as a **source donor and protocol/renderer reference**, not as a ready-to-embed dependency. A standalone GeoGebra APK would need a dedicated extraction/fork project that:
1. Removes the Termux companion-package and shell-loader assumptions.
2. Replaces app-specific `MainActivity` and preference references with a small host interface owned by the GeoGebra Android Activity.
3. Packages and launches the X server code entirely inside the GeoGebra app sandbox.
4. Reworks endpoint discovery and lifecycle so the local server is started/stopped by the same APK, with no external package or Termux paths.
5. Preserves the upstream GPL-3.0 obligations for any distributed derivative and audits the licenses of all submodules and patches.
6. Proves AWT/X11 and JOGL/GLX compatibility independently on the target ARM64 device.

The previous topology diagram should therefore be read as a conceptual target, not as a description of Termux:X11's exact upstream implementation.
