# ARM64 Linux JVM Runtime Spike — Android APK

Status: architecture analysis only. No Java 25 runtime has yet been launched on the target tablet.

## Existing build constraints

The desktop Gradle module sets its Java launcher to Java 25. The runtime must therefore be a real Java 25 Linux AArch64 runtime with desktop modules enabled, including `java.desktop`, AWT, Swing, Java2D, fontconfig support, and JNI. A headless runtime is not suitable.

The desktop module declares Linux AArch64 JOGL and GlueGen native artifacts, but those artifacts are only the Java-side/native-window pieces. They do not provide a complete Linux userspace or an Android-compatible X server/GLX stack.

## Candidate runtime layout

The standalone APK should contain a versioned runtime bundle under app-private storage, for example:

```text
files/runtime/
  loader/ld-linux-aarch64.so.1
  lib/                 # glibc and required Linux shared libraries
  jre/
    bin/java
    lib/modules
    lib/server/libjvm.so
    lib/libawt_xawt.so
    lib/libfontmanager.so
  geogebra/
    desktop.jar
    dependency-jars/
    native/
  x11/
    X server binary and server-side libraries
    fonts/
    xkb/
```

This is a layout proposal, not a claim that a particular vendor runtime is already compatible.

## Loader model

A conventional Linux AArch64 JRE expects the glibc dynamic loader and Linux library ABI. Android's native runtime uses Bionic and does not provide the glibc loader or the full Linux desktop dependency set.

A possible no-root approach is to package a glibc loader and its libraries and invoke the Linux Java executable through that loader with an explicit library search path. This avoids requiring a chroot or PRoot in principle, but it must be proven on Android 16 under the app's SELinux domain and filesystem execution rules. It is not sufficient to copy a Linux JRE into assets and call it directly.

The launcher must establish app-private writable locations for:
- `HOME`, `TMPDIR`, and Java preferences;
- X11 socket and lock files;
- Java temporary files and extracted native libraries;
- fontconfig configuration/cache and font directories;
- locale and timezone data.

Do not assume a Linux filesystem hierarchy exists on Android. Supply only the paths the selected runtime and libraries actually require.

## Mandatory Java runtime smoke tests

Before integrating GeoGebra, the runtime must pass all of these on-device tests:

1. `java -version` reports the selected Java 25 build and AArch64 architecture.
2. `java.desktop`, `java.awt`, `javax.swing`, `java2d`, and JNI are present.
3. A minimal Swing program can create a `JFrame`, `JMenuBar`, `JTextField`, `JDialog`, and `BufferedImage`.
4. AWT can connect to the selected local X server using a Unix-domain X11 socket or explicitly local-only transport.
5. Fontconfig discovers bundled fonts, including CJK fonts, and Java2D renders Chinese text correctly.
6. Native library loading works from the app-private runtime directory without relying on Termux paths or global environment state.
7. The app can suspend/resume and restart the JVM process without leaving stale X11 sockets, shared-memory segments, or lock files.

## Native dependency inventory

At minimum, resolve and package the actual ARM64 dependencies required by the chosen runtime and desktop application:
- glibc loader and runtime libraries;
- X11 client libraries used by AWT/Xawt;
- fontconfig, FreeType, and fonts;
- JOGL and GlueGen native libraries;
- JNA native support;
- GIAC/JNI and its transitive native dependencies;
- any other libraries reported by `ldd`/loader diagnostics for the exact binaries.

The desktop build currently declares Linux AArch64 JOGL and GlueGen, but its GIAC runtime declaration includes Linux AMD64, Windows AMD64, and macOS Universal only. The version catalog's Android GIAC artifact is a separate artifact and cannot be substituted without a compatibility test of the JNI interface and GeoGebra's CAS adapter.

## Security and packaging

- Keep the JVM, X server, and all native processes inside the app's UID and sandbox.
- Do not expose an X11 TCP listener to the LAN. Prefer Unix-domain sockets; if a component requires loopback TCP, bind strictly to 127.0.0.1 and use an unpredictable/isolated port.
- Do not request root, broad storage access, or Termux integration.
- Extract only verified, versioned files into app-private storage; verify checksums before execution.
- Account for Android's executable-file and SELinux restrictions. The fact that Android can load JNI libraries from `lib/arm64-v8a` does not prove that an arbitrary glibc executable under `files/` can be executed.
- Review redistribution rights for the JRE, glibc, X server, fonts, JOGL, GIAC, and GeoGebra components before publishing an APK.

## Go/no-go criteria

Do not start packaging the full desktop application until the Java 25 Swing smoke test passes with the embedded display server on a real Android 16 ARM64 device. If the selected Linux JRE cannot execute within the app sandbox without PRoot/root, stop and evaluate an Android-native OpenJDK build with a desktop AWT backend; do not silently fall back to a web UI or a redesigned GeoGebra client.


## Superseding finding: Android/Bionic OpenJDK 25 with X11 backend

The earlier glibc Linux JRE proposal is no longer the primary route. A source audit of `termux/termux-packages` at `5b4e655391b89f8b619756e04051b06ed387aced` found an OpenJDK 25.0.5.1 build targeting Android/Bionic that ships a separate X11 subpackage containing `java.desktop.jmod` and `libawt_xawt.so`. This is materially better aligned with a standalone Android APK than a glibc Linux JRE.

Use `docs/android-port/TERMUX_OPENJDK25_X11_RUNTIME_SPIKE.md` as the current runtime candidate specification. Key consequences:

- Do not begin with a glibc rootfs or PRoot.
- Build/obtain both the Termux OpenJDK 25 base output and the `openjdk-25-x` output, then merge them into one app-private runtime.
- Remove the Termux fixed-prefix/RPATH assumptions and prove relocation under the GeoGebra APK's own private directory.
- Bundle the required Bionic native dependency closure.
- Keep the local X server requirement: an X11 AWT backend is not itself an X server.
- AndroidJBR JBR 25 is demoted to fallback/reference because its inspected build is headless-only and lacks `libawt_xawt.so`.

The OpenJDK gate remains unpassed until a relocated Java 25 runtime opens a real Swing window through the embedded local X server on the target device.


## Correction after inspecting the active Gradle convention

The active repository's `java-conventions.gradle.kts` sets the Java compilation toolchain to **Java 17**. The desktop module separately configures its Gradle `run` task to launch with Java 25, but that does not change the class-file target used by `installDist`. Therefore the current Ubuntu Noble rootfs's OpenJDK 17 runtime is consistent with the compiled desktop distribution, provided the produced JARs are indeed class-file version 61 or lower.

The earlier statement that the desktop module itself targets Java 25 was too broad. Keep Java 17 as the runtime baseline for the current Linux ARM64 PRoot pipeline; do not switch the rootfs to Java 25 solely because the developer `run` task selects a Java 25 launcher.
