# Android host prototype

This is an isolated Android application shell. It does not modify or replace the
upstream Classic 5 desktop modules.

## Build

Requires JDK 17, Android SDK Platform 35, and Gradle 8.9:

```sh
gradle --no-daemon :app:assembleDebug
```

The GitHub Actions workflow `.github/workflows/android-host-build.yml` builds
the debug APK and publishes it as a workflow artifact.

## Current implementation

- Full-screen Android Activity with immersive system UI flags.
- Touch-controlled desktop pointer rendering.
- Tap emits primary-button down/up; movement beyond touch slop emits a drag;
  a stationary long press emits a secondary-click event.
- Hardware mouse movement and wheel events are recognized.
- An Android `InputConnection` endpoint keeps composing text separate from
  committed text and exposes deletion and key events.
- The host packages the published GeoGebra GIAC Android AAR and compiles the
  exact SWIG Java wrapper sources from `source/shared/giac-jni`. A startup
  smoke-test path evaluates `1+1` through that existing Java API.
  The result is diagnostic only; it does not imply that the desktop app is
  connected to the host.

## Linux runtime direction

The desktop application remains the original GeoGebra Classic 5 program. The
Android-specific code is confined to this separate host module. The Linux
userspace build is maintained under `android-linux-runtime/`; it is intended
to provide glibc, OpenJDK and the Linux desktop libraries required by the
unchanged desktop application.

The intended launch chain is Android Activity → embedded ARM64 Linux
userspace → Linux ARM64 JVM → original GeoGebra desktop entry point. The
Android host must not fork, reimplement, or redesign the GeoGebra application.

## Deliberate non-claims

The prototype does **not** yet launch GeoGebra. The pointer and IME event sinks
are not connected to a Linux display session. No Linux root filesystem, Java
runtime, X11 server, AWT backend, or JOGL/GlueGen ARM64 libraries are packaged.
The GIAC AAR is an Android ARM64 JNI candidate, but its runtime ABI has not yet
been validated on a physical device. The debug APK is therefore a host/input
prototype, not a usable GeoGebra port.

## Next integration gates

1. Select and package a legally redistributable ARM64 Linux userspace/runtime.
2. Prove a self-contained AWT-compatible window/display server on Android.
3. Build and validate JOGL/GlueGen ARM64 against the selected display and GPU path.
4. Resolve GIAC JNI ABI/API compatibility with the desktop CAS entry points.
5. Connect pointer and IME sinks to the display session, including clipboard,
   file chooser, resize, focus, and lifecycle behavior.
6. Run the unmodified Classic 5 application and feature regression suite on
   physical ARM64 hardware.
