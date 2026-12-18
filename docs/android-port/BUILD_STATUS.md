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
