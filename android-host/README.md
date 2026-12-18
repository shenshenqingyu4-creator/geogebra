# Android host prototype

This is an isolated Android application shell. It does not modify or replace the
upstream Classic 5 desktop modules.

## Build

Requires JDK 17, Android SDK Platform 35, and Gradle 8.9:

```sh
gradle --no-daemon :app:assembleDebug
```

The GitHub Actions workflow `.github/workflows/android-host-build.yml` builds
the small host/input prototype APK. The embedded Linux pipeline
`.github/workflows/android-linux-runtime.yml` also has a standalone-APK job;
it bundles the complete Linux ARM64 runtime archive and the Android ARM64 PRoot
binary into the APK once the rootfs and Linux GIAC build jobs pass.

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
- `EmbeddedLinuxRuntime` installs the bundled Zstandard-compressed Ubuntu ARM64
  rootfs into private app storage, extracts the archive safely, stages the
  Android ARM64 PRoot executable, and provides a launch method for the original
  desktop entry point. It passes the original JVM module-export/native-access
  flags and points JNI loading at the original Linux application directory.
- The Android host prototype APK build passes after compiling this installer.
  PRoot itself now builds successfully as an Android ARM64 executable.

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

The application still does **not** yet launch GeoGebra on the Android display.
The pointer and IME event sinks are not connected to a Linux display session.
The standalone-APK job is conditional on successful rootfs and Linux GIAC
builds; the Android PRoot build and host Java compilation have passed, but the
rootfs and glibc Linux ARM64 GIAC jobs are still being validated. Most
importantly, the embedded X11 server/Android Surface renderer and AWT-to-Surface
path have not been integrated. The smaller host APK remains a prototype, not a
usable GeoGebra port.

## Next integration gates

1. Finish and validate the Ubuntu ARM64 rootfs and glibc Linux ARM64 GIAC build.
2. Integrate a self-contained Android Surface-backed X11 server in this APK;
   no Termux or separate X11 companion app is allowed.
3. Prove the Linux AWT window path and JOGL/GlueGen rendering on the Adreno GPU.
4. Connect pointer, keyboard, IME, clipboard, file chooser, resize, focus, and
   Android lifecycle behavior to that display session.
5. Launch the unmodified Classic 5 application and run its feature regression
   suite on physical ARM64 hardware.
