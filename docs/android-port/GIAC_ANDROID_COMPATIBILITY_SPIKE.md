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


## Follow-up finding: use GeoGebra's Android GIAC AAR

The earlier conclusion that desktop CAS lacked a Linux AArch64 native artifact is still correct for the desktop Maven classifier, but it does **not** mean CAS is unavailable on Android.

The repository's version catalog pins `javagiac = 70523` and declares `org.geogebra:giac-android` at that same version. The upstream `geogebra/giac` project contains a `giac-android` Android library module which packages `libjavagiac.so` and `libc++_shared.so` into the AAR. Its build copies the ARM64 Android library from the `aarch64-linux-android` native build output.

The checked-in GeoGebra SWIG wrappers in `source/shared/giac-jni` expose the JNI class `javagiac.giacJNI`. The Android AAR is produced by the same GeoGebra GIAC project, so the intended integration is to retain those existing Java wrappers and supply the Android ARM64 JNI library. Exact ABI/symbol compatibility for version 70523 still needs a binary-level test.

### Potential no-desktop-source-change integration

The desktop `CASgiacD` loader requests the native library name `javagiac64` on non-macOS platforms and then falls back to `System.loadLibrary(file)`. The Android AAR's native file is named `libjavagiac.so`.

A packaging-only compatibility test should therefore:
1. Extract `jni/arm64-v8a/libjavagiac.so` and its matching `libc++_shared.so` from the exact `giac-android:70523` AAR.
2. Place the JNI binary in the private native-library directory under the name `libjavagiac64.so` (copy/rename, not a binary rewrite), so the existing desktop loader's requested name can resolve.
3. Put the matching `libc++_shared.so` in the same controlled native dependency search path.
4. Run the existing SWIG wrapper smoke test: construct `javagiac.context`, construct `javagiac.gen`, call `eval`, call `print`, and destroy both objects.
5. Confirm the JNI exports exactly match the current `giacJNI.java` method signatures and verify no duplicate/conflicting C++ runtime is loaded.

This aliasing approach may preserve `CASgiacD` and the original GeoGebra source unchanged. It is a hypothesis to test, not yet a proven integration.

### Revised CAS status

Promote the official Android AAR as the primary CAS candidate. Do not attempt to cross-compile GIAC for Linux AArch64/glibc unless the AAR fails the binary compatibility tests. The remaining CAS gate is exact AAR availability/version, JNI symbol matching, runtime loading, and GeoGebra-level CAS regression—not the absence of an Android ARM64 build.


## Loader verification: the existing desktop loader can be reused

A further source check of `NativeLibClassPathLoader` confirms it searches the system classpath for exactly `lib<libname>.so`, extracts that resource into `java.io.tmpdir`, and calls `System.load(absolutePath)`. Since `CASgiacD` asks it for `javagiac64` on non-macOS systems, placing the Android AAR's library in a classpath resource named `libjavagiac64.so` is a direct compatibility route. The existing `CASgiacD` code can remain unchanged if the JNI exports match.

Two supported packaging experiments:
- **Preferred:** package the AAR's ARM64 library as a classpath-root resource named `libjavagiac64.so`; ensure `java.io.tmpdir` is writable and the matching `libc++_shared.so` is discoverable by the Android dynamic linker.
- **Fallback:** install `libjavagiac64.so` in the runtime native-library directory so the existing `System.loadLibrary("javagiac64")` fallback can resolve it.

Do not rely on renaming alone to resolve dependencies: set the process native search path to the bundled dependency directory and verify the loaded path in runtime diagnostics.
