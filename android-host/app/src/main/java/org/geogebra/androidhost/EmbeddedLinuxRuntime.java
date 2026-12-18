package org.geogebra.androidhost;

import android.content.Context;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;

import com.github.luben.zstd.ZstdInputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Installs and starts the bundled glibc ARM64 Linux userspace through the
 * standalone Android ARM64 PRoot executable. The GeoGebra desktop JARs and
 * their original Linux runtime remain unmodified inside that userspace.
 *
 * The X11 display endpoint must be started by the Android Surface-backed
 * display server before launch(); this class deliberately does not substitute
 * a redesigned Android UI or a remote/VNC display.
 */
public final class EmbeddedLinuxRuntime {
    private static final String ROOTFS_ASSET =
            "linux-runtime/geogebra-classic5-linux-arm64-runtime.tar.zst";

    private final Context context;
    private final File runtimeDir;
    private final File rootfsDir;
    private final File prootFile;

    public EmbeddedLinuxRuntime(Context context) {
        this.context = context.getApplicationContext();
        this.runtimeDir = new File(this.context.getFilesDir(), "linux-runtime");
        this.rootfsDir = new File(runtimeDir, "rootfs");
        this.prootFile = new File(this.context.getApplicationInfo().nativeLibraryDir, "libproot.so");
    }

    public String install() {
        try {
            if (!rootfsDir.isDirectory()
                    || !new File(rootfsDir, ".geogebra-rootfs-ready").isFile()) {
                deleteTree(rootfsDir);
                if (!rootfsDir.mkdirs() && !rootfsDir.isDirectory()) {
                    throw new IOException("Cannot create Linux rootfs directory");
                }
                try (InputStream raw = context.getAssets().open(ROOTFS_ASSET);
                     ZstdInputStream zstd = new ZstdInputStream(new BufferedInputStream(raw));
                     TarArchiveInputStream tar = new TarArchiveInputStream(zstd)) {
                    extractTarSafely(tar, rootfsDir.toPath());
                }
                new File(rootfsDir, ".geogebra-rootfs-ready").createNewFile();
            }

            if (!prootFile.isFile() || !prootFile.canExecute()) {
                throw new IOException("Android did not extract the bundled ARM64 PRoot executable "
                        + "to nativeLibraryDir: " + prootFile);
            }
            return "Linux ARM64 rootfs installed; PRoot executable ready at "
                    + prootFile.getAbsolutePath() + ". "
                    + "Waiting for the embedded X11 display surface.";
        } catch (Exception e) {
            return "Embedded Linux runtime install failed: "
                    + e.getClass().getSimpleName() + ": " + e.getMessage();
        }
    }

    public File getRootfsDirectory() {
        return rootfsDir;
    }

    public Process launchAwtSmoke(String display, File sharedTmp) throws IOException {
        List<String> command = newProotCommand(display, sharedTmp);
        command.add("/usr/bin/java");
        command.add("/opt/geogebra/AwtSurfaceSmoke.java");

        ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(runtimeDir);
        builder.redirectErrorStream(true);
        builder.redirectOutput(new File(runtimeDir, "awt-surface-smoke.log"));
        return builder.start();
    }

    public String readAwtSmokeLog() throws IOException {
        File log = new File(runtimeDir, "awt-surface-smoke.log");
        if (!log.isFile()) return "";
        StringBuilder output = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new FileReader(log))) {
            String line;
            while ((line = reader.readLine()) != null) output.append(line).append('\\n');
        }
        return output.toString();
    }

    public Process launchGeoGebra(String display, File sharedTmp) throws IOException {
        if (!new File(rootfsDir, ".geogebra-rootfs-ready").isFile()
                || !prootFile.isFile()) {
            throw new IOException("Linux runtime is not installed");
        }
        File geogebra = new File(rootfsDir, "opt/geogebra/geogebra-classic5");
        if (!geogebra.isFile()) {
            throw new IOException("Original GeoGebra desktop launcher is missing");
        }

        List<String> command = newProotCommand(display, sharedTmp);
        command.add("/usr/bin/java");
        command.add("--add-exports=java.base/java.lang=ALL-UNNAMED");
        command.add("--add-exports=java.desktop/sun.awt=ALL-UNNAMED");
        command.add("--add-exports=java.desktop/sun.java2d=ALL-UNNAMED");
        command.add("--enable-native-access=ALL-UNNAMED");
        command.add("-Djava.library.path=/opt/geogebra");
        command.add("-cp");
        command.add("/opt/geogebra/*");
        command.add("org.geogebra.desktop.GeoGebra3D");

        ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(runtimeDir);
        builder.redirectErrorStream(true);
        return builder.start();
    }

    private List<String> newProotCommand(String display, File sharedTmp) {
        List<String> command = new ArrayList<>();
        command.add(prootFile.getAbsolutePath());
        command.add("--kill-on-exit");
        command.add("-r");
        command.add(rootfsDir.getAbsolutePath());
        command.add("-w");
        command.add("/root");
        command.add("-b");
        command.add(sharedTmp.getAbsolutePath() + ":/tmp");
        command.add("-b");
        command.add("/dev");
        command.add("-b");
        command.add("/proc");
        command.add("-b");
        command.add("/sys");
        command.add("/usr/bin/env");
        command.add("HOME=/root");
        command.add("DISPLAY=" + display);
        command.add("TMPDIR=/tmp");
        command.add("XKB_CONFIG_ROOT=/usr/share/X11/xkb");
        command.add("LANG=zh_CN.UTF-8");
        command.add("LC_ALL=zh_CN.UTF-8");
        command.add("PATH=/usr/bin:/bin");
        command.add("LD_LIBRARY_PATH=/opt/geogebra");
        return command;
    }

    private static void extractTarSafely(TarArchiveInputStream tar, Path root)
            throws IOException, ErrnoException {
        TarArchiveEntry entry;
        byte[] buffer = new byte[64 * 1024];
        List<Path> directories = new ArrayList<>();
        List<Integer> directoryModes = new ArrayList<>();
        while ((entry = tar.getNextTarEntry()) != null) {
            Path target = root.resolve(entry.getName()).normalize();
            if (!target.startsWith(root)) {
                throw new IOException("Unsafe path in Linux rootfs archive");
            }
            File file = target.toFile();
            if (entry.isDirectory()) {
                Files.createDirectories(target);
                directories.add(target);
                directoryModes.add(entry.getMode() & 0777);
                continue;
            }
            Files.createDirectories(target.getParent());
            if (entry.isSymbolicLink()) {
                Os.symlink(entry.getLinkName(), file.getAbsolutePath());
                continue;
            }
            if (entry.isLink()) {
                Path link = root.resolve(entry.getLinkName()).normalize();
                if (!link.startsWith(root)) throw new IOException("Unsafe hard link");
                Files.createLink(target, link);
                continue;
            }
            if (!entry.isFile()) continue;
            try (FileOutputStream out = new FileOutputStream(file)) {
                int count;
                while ((count = tar.read(buffer)) != -1) out.write(buffer, 0, count);
            }
            int mode = entry.getMode() & 0777;
            if (mode != 0) Os.chmod(file.getAbsolutePath(), mode);
        }
        // Apply directory permissions after extraction; applying restrictive
        // modes earlier can prevent writing later archive entries.
        for (int i = directories.size() - 1; i >= 0; i--) {
            int mode = directoryModes.get(i);
            if (mode != 0) Os.chmod(directories.get(i).toString(), mode);
        }
    }

    private static void deleteTree(File file) throws IOException {
        if (!file.exists()) return;
        if (file.isDirectory() && !Files.isSymbolicLink(file.toPath())) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) deleteTree(child);
            }
        }
        if (!file.delete()) throw new IOException("Cannot delete " + file);
    }
}
