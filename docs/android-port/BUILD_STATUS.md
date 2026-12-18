# Android Port — Live Build Status

Last reconciled: 2026-12-18  
Branch: \`android-port/classic5-ui-preservation\`

This file records the latest user-confirmed CI state. It supersedes earlier architecture-spike assumptions wherever they conflict with the active build pipeline. A source-level proposal is not evidence that a CI artifact has been built or that an Android device has passed a runtime test.

## Current pipeline state

| Component | Current status | Evidence / next gate |
|---|---|---|
| Ubuntu ARM64 rootfs | **Succeeded** | User-confirmed CI result. Verify extracted rootfs contents and runtime launch in the Android host. |
| Android ARM64 PRoot | **Succeeded** | User-confirmed CI result. Verify the exact PRoot invocation, bind mounts, environment, and process lifecycle in the APK. |
| Linux ARM64 GIAC JNI | **Succeeded** | User-confirmed CI result. Next verify JNI symbol compatibility with the exact desktop JAR and execute CAS smoke tests inside the packaged runtime. |
| Original GeoGebra desktop JAR | **Building** | Not yet confirmed complete. Verify artifact existence, classpath, and desktop entry point. |
| Termux:X11 Surface AAR | **Building** | Not yet confirmed complete. Verify AAR artifact, native arm64-v8a library, manifest/package metadata, and Surface lifecycle integration. |
| Linux AWT launch test | **Not started** | First decisive integration gate: launch a minimal Swing/AWT window inside the Android host through the built X11 AAR and current Linux ARM64 runtime. |
| Complete standalone APK | **Not generated** | Depends on successful JAR + AAR integration and AWT launch. |

## Previously reported CI blockers and corrections

1. **Rootfs device nodes:** ordinary CI archive extraction cannot create privileged device nodes. The current pipeline reports Ubuntu ARM64 rootfs success. Preserve the fix that creates required runtime device nodes at container/PRoot startup or uses safe placeholders; do not reintroduce extraction that assumes mknod privileges.
2. **X11 AAR package identity:** the upstream AAR's application/package identity differed from GeoGebra's. This must be handled by Gradle dependency integration/manifest merging or an explicit library-module adaptation. Do not blindly rename the AAR package namespace; check JNI names, manifest components, authorities, and generated R references.
3. **Android Host missing AAR:** the Host workflow's AAR handoff has been fixed according to the latest user report. Keep the artifact dependency explicit and fail early with a clear diagnostic if the AAR download or extraction is absent.

## Immediate integration sequence

### 1. Freeze and verify the build outputs

- Wait for the current desktop-JAR and Surface-AAR jobs to finish.
- Confirm the exact artifact names, SHA-256 hashes, architecture, and build commit for both outputs.
- Confirm the JAR contains the original desktop entry point and all required desktop modules.
- Inspect the AAR: manifest, package/namespace, classes.jar, jni/arm64-v8a/*.so, resources, and native dependency closure.
- Confirm the Android Host job consumes the AAR artifact from the same workflow run/commit, rather than downloading a stale artifact from a previous run.

### 2. Make AWT launch the first integration test

Do not jump directly to the complete APK. Add a small launch-test mode to the existing Android Host that:
- starts the existing ARM64 PRoot runtime using the same production launcher;
- starts the X11 native server and attaches its Android Surface;
- launches a minimal Java Swing test using the exact JDK/JRE and environment intended for GeoGebra;
- records stdout/stderr, process exit code, server readiness, and AWT connection diagnostics;
- verifies a visible frame, resize, keyboard input, mouse click/drag, and clean Activity pause/resume.

The test must use the current Linux ARM64 PRoot route unless a measured failure justifies changing it. Do not replace the active route with the earlier Bionic OpenJDK proposal without evidence.

### 3. Launch the unmodified GeoGebra desktop JAR

Only after the Swing smoke test passes:
- launch the exact desktop JAR with the original org.geogebra.desktop.GeoGebra3D entry point;
- keep original GeoGebra desktop UI/kernel classes unchanged;
- test 2D construction, menus, dialogs, file open/save, clipboard, keyboard shortcuts, and CJK font rendering;
- test CAS separately with the already-built Linux ARM64 GIAC JNI library.

### 4. Validate 3D independently

A working X11 Surface or GLES compositor does not by itself prove GeoGebra's JOGL renderer is using the GPU. Record the actual GL vendor, renderer, version, and context creation path. If JOGL fails, isolate the failure to AWT drawable, GLX/EGL interop, native library loading, or unsupported context configuration.

### 5. Generate the full APK

Build the complete APK only after the AWT launch test and GeoGebra desktop-JAR launch test pass. Keep all runtime files and native libraries in the app's own package; do not rely on a separately installed Termux application or a stale CI artifact.

## Evidence discipline

- **Succeeded** means a CI job or test produced a verified successful result.
- **Building** means a job is currently running or has not yet returned a terminal status.
- **Not started** means no test has been executed.
- Do not mark AWT, 2D, CAS, 3D, or complete APK as passed based only on successful rootfs/PRoot/JNI builds.
- Update this file from actual workflow run IDs, job logs, artifact manifests, and test output. User-confirmed status above is the current baseline; do not infer missing run IDs or fabricate test results.


## Live reconciliation — 2026-12-18, 14:13 UTC

The following run/artifact evidence supersedes the earlier table where more specific:

- Runtime run [50310011504](https://github.com/shenshenqingyu4-creator/geogebra/actions/runs/50310011504): Ubuntu ARM64 rootfs, Android ARM64 PRoot, Linux ARM64 GIAC JNI, and the Termux:X11 ARM64 AAR build probe all succeeded. The original desktop `installDist` succeeded, and the unchanged GeoGebra process remained alive for the 30-second Xvfb smoke-test window. The job then failed during final rootfs/runtime archive packing; the complete runtime artifact was not uploaded.
- Host run [50310011493](https://github.com/shenshenqingyu4-creator/geogebra/actions/runs/50310011493): Android Host APK build and package-content checks succeeded. Artifact `geogebra-classic5-android-standalone-x11-prototype` was 23,866,130 bytes. This prototype contains the Android Host/X11/GIAC layer but is **not** the full Linux runtime APK.
- Follow-up runtime run [50312387264](https://github.com/shenshenqingyu4-creator/geogebra/actions/runs/50312387264): rootfs and PRoot succeeded, but the X11 probe failed immediately because that job checked out only Termux:X11 and therefore did not have the GeoGebra-owned patch script. The workflow now checks out the GeoGebra repository before the pinned Termux:X11 source.
- The X11 patch is now explicit: the app_process child loads `libXlorie.so` by absolute path from the host APK's extracted native-library directory. The APK uses legacy native-library extraction so PRoot can also execute from `nativeLibraryDir`, rather than trying to execute an asset copied into writable app data.
- A Linux Swing smoke-test source, `android-host/linux/AwtSurfaceSmoke.java`, is now bundled into the runtime. The Android Activity runs it against the embedded X11 display and launches GeoGebra only if the real Linux JVM reports `AWT_SURFACE_SMOKE_PASS`. This test has been implemented but has **not yet run on the tablet**.

### Current reruns

- [Android host run 50312387360](https://github.com/shenshenqingyu4-creator/geogebra/actions/runs/50312387360): rebuilding the patched X11 AAR and host APK.
- [Embedded Linux runtime run 50312811721](https://github.com/shenshenqingyu4-creator/geogebra/actions/runs/50312811721): rerunning rootfs, PRoot, GIAC and X11 probe after adding the missing GeoGebra checkout to the X11 job.
- Final runtime packaging now installs `zstd` explicitly, verifies the resulting archive, and checks the expected launcher/GIAC files before upload.

**Current truth:** the small Host APK has been built successfully once; the full standalone APK still has not been generated. The embedded Linux AWT-to-Android-Surface path is not yet verified on physical hardware. Do not describe the current work as a finished GeoGebra port.


## Live reconciliation — 2026-12-18, 14:18 UTC

Runtime workflow [50312811721](https://github.com/shenshenqingyu4-creator/geogebra/actions/runs/50312811721) has now completed all four prerequisite jobs:

- Ubuntu ARM64 rootfs: success; artifact `ubuntu-noble-arm64-rootfs`, 363,172,568 bytes, SHA-256 `cc85b1ff5e71878cdc16479e63f3ee62957a63e412a82d4b03c40d97555a538d`.
- Android ARM64 PRoot: success; artifact `proot-android-arm64`, 159,308 bytes, SHA-256 `0df0f7d5c2caa058dc761a453a70144c475bdcdd3e969a710d048d65f5bf8bdf`.
- Linux ARM64 GIAC JNI: success; artifact `javagiac-linux-arm64`, 9,409,138 bytes, SHA-256 `57a535d02234fe972e1fe5abce144fff8d0006d11893a3f97c6ed53e42973662`.
- Termux:X11 Surface AAR probe: success; artifact `embedded-x11-arm64-build-probe`, 12,641,633 bytes, SHA-256 `3b91efc983e6a57b2064bc73b6f9de81c57622d589592f41ecc2ab72713fc1e5`. The job completed its ARM64 library verification and artifact upload.

The dependent `assemble-original-classic5-linux-runtime` job is now running its `Build unchanged GeoGebra Classic 5 desktop distribution` step. Its subsequent steps—runtime assembly, original GeoGebra under Xvfb, archive packing, and upload—have not yet completed. No complete Linux runtime artifact or standalone APK is available from this run yet.

The Android Host's existing startup code gates GeoGebra launch on the Linux JVM printing `AWT_SURFACE_SMOKE_PASS`; the smoke test verifies non-headless AWT and a visible Swing frame. It does not yet exercise mouse/keyboard interaction or Activity pause/resume, and no physical-tablet Surface test has been recorded. Keep those as separate later validation gates.


## Live reconciliation — 2026-12-18, 14:20 UTC

The Android Host rerun [50312387360](https://github.com/shenshenqingyu4-creator/geogebra/actions/runs/50312387360) failed at Java compilation, not at native X11 linking or PRoot execution. Its compiler output identified an invalid Java character literal in `EmbeddedLinuxRuntime.readAwtSmokeLog()`: the source contained `.append('\\\\n')` (two backslashes in the character literal), which Java rejects as an unclosed character literal.

Fixed that exact source defect in commit [a919707](https://github.com/shenshenqingyu4-creator/geogebra/commit/a919707f0bb81c8f344531bac046c8abf3b9bd8c), changing it to the valid newline character literal `.append('\\n')`. The push automatically queued new validation runs:
- Android host APK build [50313940603](https://github.com/shenshenqingyu4-creator/geogebra/actions/runs/50313940603): queued at reconciliation time.
- Embedded Linux ARM64 runtime [50313940657](https://github.com/shenshenqingyu4-creator/geogebra/actions/runs/50313940657): pending at reconciliation time.

These new runs have not yet returned results. The prior runtime run [50312811721](https://github.com/shenshenqingyu4-creator/geogebra/actions/runs/50312811721) remains on its earlier commit and must not be treated as validating the fix. The complete runtime and APK remain unverified.
