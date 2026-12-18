package org.geogebra.androidhost;

import android.os.Bundle;
import android.util.Log;

import com.termux.x11.MainActivity;
import com.termux.x11.LorieView;

import java.io.File;

/**
 * Keeps Termux:X11's original LorieView input/rendering stack and places the
 * unmodified GeoGebra Classic 5 desktop window into its Surface.
 */
public final class GeoGebraActivity extends MainActivity {
    private static final String TAG = "GeoGebraClassic5";
    private volatile Process desktopProcess;
    private volatile Process awtSmokeProcess;
    private LorieView x11View;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        x11View = getLorieView();
        Thread bootstrap = new Thread(this::startDesktop, "geogebra-linux-bootstrap");
        bootstrap.start();
    }

    private void startDesktop() {
        EmbeddedLinuxRuntime runtime = new EmbeddedLinuxRuntime(this);
        try {
            String install = runtime.install();
            if (install.startsWith("Embedded Linux runtime install failed:")) {
                throw new IllegalStateException(install);
            }

            File rootfs = runtime.getRootfsDirectory();
            File sharedTmp = EmbeddedX11Server.prepareSharedTmp(this);
            Process x11 = EmbeddedX11Server.start(this, rootfs, sharedTmp);
            EmbeddedX11Server.awaitDisplay(sharedTmp, x11, 45_000);

            // X0 is only the Unix socket endpoint. It does not mean the Android
            // LorieView has received the Binder connection or its Surface.
            awaitX11ClientConnection(x11, 45_000);

            Process smoke = runtime.launchAwtSmoke(":0", sharedTmp);
            awtSmokeProcess = smoke;
            if (!smoke.waitFor(30, java.util.concurrent.TimeUnit.SECONDS)) {
                smoke.destroyForcibly();
                throw new IllegalStateException("Linux AWT/X11 smoke test timed out");
            }
            String smokeLog = runtime.readAwtSmokeLog();
            Log.i(TAG, "Linux AWT/X11 smoke test output: " + smokeLog);
            if (smoke.exitValue() != 0 || !smokeLog.contains("AWT_SURFACE_SMOKE_PASS")) {
                throw new IllegalStateException("Linux AWT/X11 smoke test failed with exit "
                        + smoke.exitValue() + ": " + smokeLog);
            }
            awtSmokeProcess = null;

            Process geogebra = runtime.launchGeoGebra(":0", sharedTmp);
            desktopProcess = geogebra;
            Log.i(TAG, "Original GeoGebra Classic 5 desktop process started.");
            Thread logDrain = new Thread(() -> {
                try (java.io.BufferedReader reader = new java.io.BufferedReader(
                        new java.io.InputStreamReader(geogebra.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) Log.i("GeoGebraLinux", line);
                } catch (Exception e) {
                    Log.e(TAG, "GeoGebra process log stream failed", e);
                }
            }, "geogebra-linux-log");
            logDrain.setDaemon(true);
            logDrain.start();
        } catch (Throwable error) {
            Log.e(TAG, "Embedded desktop startup failed", error);
            Process smoke = awtSmokeProcess;
            if (smoke != null) smoke.destroyForcibly();
            Process process = desktopProcess;
            if (process != null) process.destroy();
            EmbeddedX11Server.stop();
        }
    }

    private void awaitX11ClientConnection(Process x11, long timeoutMillis)
            throws Exception {
        long deadline = android.os.SystemClock.uptimeMillis() + timeoutMillis;
        while (android.os.SystemClock.uptimeMillis() < deadline) {
            if (isFinishing()) {
                throw new IllegalStateException("GeoGebra Activity is finishing during X11 startup");
            }
            if (!x11.isAlive()) {
                throw new IllegalStateException("Embedded X11 process exited before Android connected; "
                        + EmbeddedX11Server.readLogTail(this));
            }
            LorieView view = x11View;
            if (view != null && view.connected()) {
                Log.i(TAG, "Android LorieView connected to the embedded X11 server.");
                return;
            }
            Thread.sleep(100);
        }
        throw new java.io.IOException("X11 socket exists, but Android LorieView did not connect "
                + "within " + timeoutMillis + " ms. " + EmbeddedX11Server.readLogTail(this));
    }

    @Override
    protected void onDestroy() {
        Process smoke = awtSmokeProcess;
        if (smoke != null && smoke.isAlive()) smoke.destroyForcibly();
        Process process = desktopProcess;
        if (process != null && process.isAlive()) {
            process.destroy();
            try {
                if (!process.waitFor(1500, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                    process.destroyForcibly();
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
            }
        }
        EmbeddedX11Server.stop();
        super.onDestroy();
    }
}
