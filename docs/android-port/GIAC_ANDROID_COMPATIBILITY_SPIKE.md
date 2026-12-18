# Desktop CAS / GIAC Android Compatibility Spike

Status: source-level dependency analysis only; no Android JNI binary has been loaded.

## Verified desktop loading path

The desktop application installs `CASFactoryD`, which creates `CASgiacD`. `CASgiacD` extends `CASgiacJre` and performs native loading in a static initializer.

The desktop loader chooses:
- `javagiac-arm64` only when `AppD.MAC_OS` is true and `os.arch` is `aarch64`;
- `javagiac64` for the non-macOS desktop path.

It first calls `NativeLibClassPathLoader.loadLibrary(file)`, then falls back to `System.loadLibrary(file)`. Failure is caught and the CAS version string is set to `Giac`, which means the app can start without the JNI library but does not have the normal Giac/JNI backend.

The desktop Gradle dependency declares Linux AMD64, Windows AMD64, and macOS Universal native variants for the GIAC Java artifact. There is no Linux AArch64 native variant in that declaration.

The version catalog separately declares `org.geogebra:giac-android`. That artifact is not automatically interchangeable with the desktop Linux JNI artifact.

## Why the Android artifact needs a compatibility proof

The JNI Java wrappers in `source/shared/giac-jni` call generated `giacJNI` methods and expect the native library to export the corresponding JNI symbols. The wrapper classes use SWIG-generated pointer ownership and native object lifecycle methods.

A library named `libjavagiac.so` is not enough evidence. The Android artifact must be checked for:
1. ABI `arm64-v8a` and the exact Android API-level requirements.
2. Exported JNI symbols matching the checked-in SWIG-generated `javagiac.giacJNI` class.
3. C++ runtime and transitive native dependencies available in the APK.
4. Matching Giac/SWIG ABI and generated wrapper version.
5. Correct initialization, threading, memory ownership, and shutdown behavior.
6. Compatibility with the desktop `CASgiacJre` call contract.

## Required tests

Build a small Android ARM64 instrumentation/native smoke test that:
- loads the Android GIAC library from the APK;
- creates a `javagiac.context`;
- constructs and evaluates a `javagiac.gen`;
- prints the result;
- creates and destroys multiple contexts and expressions;
- runs repeated calculations on the same thread and on the threading pattern expected by `CASgiacD`;
- checks for native crashes, leaks, and stale JNI references.

Then run a GeoGebra-level CAS regression set covering exact arithmetic, symbolic simplification, derivatives, integrals, equation solving, limits, and numeric fallback. Compare results against the desktop reference build.

## Integration options

1. **Preferred if ABI-compatible:** use the Android artifact only for the GIAC native binary while retaining the existing SWIG Java wrappers and desktop CAS adapter unchanged. This requires proving the JNI symbol and ABI match.
2. **If wrappers differ:** add a narrow Android-specific native adapter that implements the same CAS interface. Do not alter the common kernel or mathematical command semantics.
3. **If no compatible Android binary exists:** build GIAC for Android ARM64 from the corresponding source/toolchain and generate matching JNI bindings. Treat this as a separate native build project with reproducible versions and checksums.

Do not modify `CASFactoryD` or the common CAS semantics merely to suppress a missing-library error. A startup fallback to non-JNI CAS is not equivalent to full Classic 5 CAS support.

## Go/no-go criteria

The Android port cannot claim full CAS parity until the Android ARM64 library passes JNI symbol checks and the GeoGebra-level regression set. Keep CAS status separate from the 2D GUI and 3D renderer milestones.
