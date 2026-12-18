package org.geogebra.androidhost;

import android.os.Bundle;
import android.util.Log;

import com.termux.x11.MainActivity;

import java.io.File;

/**
 * Keeps Termux:X11's original LorieView input/rendering stack and places the
 * unmodified GeoGebra Classic 5 desktop window into its Surface.
 */
public final class GeoGebraActivity extends MainActivity {
    private static final String TAG = "GeoGebraClassic5";
    private volatile Process desktopProcess;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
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
            Process process = desktopProcess;
            if (process != null) process.destroy();
            EmbeddedX11Server.stop();
        }
    }

    @Override
    protected void onDestroy() {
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
