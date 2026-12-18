package org.geogebra.androidhost;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;

/**
 * Starts the Surface-backed X server from this APK in an app_process child.
 * The X server and PRoot share one private directory, so the Unix display
 * socket is visible at /tmp/.X11-unix/X0 inside the Linux rootfs.
 */
public final class EmbeddedX11Server {
    private static final String TAG = "GeoGebraX11";
    private static final class CmdEntryPointName { static final String VALUE = "com.termux.x11.CmdEntryPoint"; }
    private static Process serverProcess;

    private EmbeddedX11Server() {}

    public static synchronized File prepareSharedTmp(Context context) throws IOException {
        // A PID-scoped endpoint prevents a dead process's stale X0 socket from
        // being mistaken for a live server after Android recreates the app process.
        File sharedTmp = new File(context.getCacheDir(),
                "x11-tmp-" + android.os.Process.myPid());
        File socketDir = new File(sharedTmp, ".X11-unix");
        if (!socketDir.isDirectory() && !socketDir.mkdirs() && !socketDir.isDirectory()) {
            throw new IOException("Cannot create shared X11 temporary directory: " + socketDir);
        }
        // Remove stale endpoint files only when this process has no live server.
        if (serverProcess == null || !serverProcess.isAlive()) {
            new File(socketDir, "X0").delete();
            new File(sharedTmp, ".X0-lock").delete();
        }
        return sharedTmp;
    }

    public static synchronized Process start(Context context, File rootfs, File sharedTmp)
            throws IOException {
        if (serverProcess != null && serverProcess.isAlive()) return serverProcess;

        File apk = new File(context.getApplicationInfo().sourceDir);
        File xkb = new File(rootfs, "usr/share/X11/xkb");
        if (!apk.isFile()) throw new IOException("Installed APK path is unavailable");
        if (!xkb.isDirectory()) throw new IOException("Linux XKB data is missing: " + xkb);

        ProcessBuilder builder = new ProcessBuilder(
                "/system/bin/app_process",
                "/",
                "--nice-name=geogebra-x11",
                "com.termux.x11.CmdEntryPoint",
                ":0"
        );
        builder.environment().put("CLASSPATH", apk.getAbsolutePath());
        builder.environment().put("GEOGEBRA_XLORIE_LIBRARY",
                new File(context.getApplicationInfo().nativeLibraryDir, "libXlorie.so").getAbsolutePath());
        builder.environment().put("TMPDIR", sharedTmp.getAbsolutePath());
        builder.environment().put("XKB_CONFIG_ROOT", xkb.getAbsolutePath());
        builder.environment().put("TERMUX_X11_DEBUG", "1");
        builder.redirectErrorStream(true);
        File serverLog = new File(context.getFilesDir(), "geogebra-x11.log");
        if (serverLog.exists() && !serverLog.delete()) {
            throw new IOException("Cannot clear previous embedded X11 log: " + serverLog);
        }
        builder.redirectOutput(serverLog);
        Log.i(TAG, "Launching app_process with class " + CmdEntryPointName.VALUE
                + " and display :0; APK=" + apk.getAbsolutePath());
        serverProcess = builder.start();
        final File logFile = new File(context.getFilesDir(), "geogebra-x11.log");
        Log.i(TAG, "Started embedded X11 server from " + apk + " using " + sharedTmp);
        Thread logReader = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(new FileReader(logFile))) {
                String line;
                while ((line = reader.readLine()) != null) Log.i("GeoGebraX11Native", line);
            } catch (IOException error) {
                Log.e(TAG, "Cannot read embedded X11 server log", error);
            }
        }, "geogebra-x11-log");
        logReader.setDaemon(true);
        logReader.start();
        return serverProcess;
    }

    public static String readLogTail(Context context) {
        File log = new File(context.getFilesDir(), "geogebra-x11.log");
        if (!log.isFile()) return "X11 log file does not exist: " + log;
        java.util.ArrayDeque<String> tail = new java.util.ArrayDeque<>();
        try (BufferedReader reader = new BufferedReader(new FileReader(log))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (tail.size() == 100) tail.removeFirst();
                tail.addLast(line);
            }
        } catch (IOException error) {
            return "Cannot read X11 log: " + error;
        }
        return "X11 log tail (" + log.length() + " bytes):\n"
                + String.join("\n", tail);
    }

    public static synchronized void stop() {
        if (serverProcess == null) return;
        if (serverProcess.isAlive()) {
            serverProcess.destroy();
            try {
                if (!serverProcess.waitFor(1500, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                    serverProcess.destroyForcibly();
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                serverProcess.destroyForcibly();
            }
        }
        serverProcess = null;
    }

    public static void awaitDisplay(File sharedTmp, Process process, long timeoutMillis)
            throws IOException, InterruptedException {
        File socket = new File(sharedTmp, ".X11-unix/X0");
        long deadline = android.os.SystemClock.uptimeMillis() + timeoutMillis;
        while (android.os.SystemClock.uptimeMillis() < deadline) {
            if (socket.exists()) return;
            if (!process.isAlive()) {
                throw new IOException("Embedded X11 server exited with code " + process.exitValue());
            }
            Thread.sleep(100);
        }
        throw new IOException("Timed out waiting for X11 socket " + socket);
    }
}
