package org.geogebra.androidhost;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * Android host shell. The original GeoGebra Classic 5 desktop application
 * remains inside the Linux ARM64 userspace and is never rewritten here.
 *
 * Until the embedded X11-to-Surface transport is connected, this Activity
 * installs and validates the bundled Linux runtime but does not pretend that
 * the original desktop window is already visible.
 */
public final class MainActivity extends Activity {
    private PointerSurface pointerSurface;
    private TextView status;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);

        FrameLayout root = new FrameLayout(this);
        root.setFocusableInTouchMode(true);
        root.setBackgroundColor(0xff202124);

        status = new TextView(this);
        status.setText("GeoGebra Classic 5 · Android host\\nChecking embedded Linux ARM64 runtime…");
        status.setTextColor(0xffeeeeee);
        status.setTextSize(16);
        status.setPadding(24, 24, 24, 24);
        root.addView(status, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));

        pointerSurface = new PointerSurface(this);
        pointerSurface.setSink(event -> {
            // Connected to the embedded X11 input transport in the display integration stage.
        });
        root.addView(pointerSurface, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        new Thread(this::prepareLinuxRuntime, "linux-runtime-install").start();
    }

    private void prepareLinuxRuntime() {
        String runtimeStatus;
        try {
            String[] assets = getAssets().list("linux-runtime");
            boolean hasRootfs = false;
            boolean hasProot = false;
            if (assets != null) {
                for (String asset : assets) {
                    if ("geogebra-classic5-linux-arm64-runtime.tar.zst".equals(asset)) {
                        hasRootfs = true;
                    } else if ("proot".equals(asset)) {
                        hasProot = true;
                    }
                }
            }
            if (!hasRootfs || !hasProot) {
                runtimeStatus = "Prototype build: standalone Linux runtime payload is not bundled.";
            } else {
                runtimeStatus = new EmbeddedLinuxRuntime(this).install()
                        + "\\nOriginal Classic 5 desktop files remain unmodified."
                        + "\\nWaiting for the embedded X11 / Android Surface bridge.";
            }
        } catch (Throwable error) {
            runtimeStatus = "Linux runtime preparation failed: "
                    + error.getClass().getSimpleName() + ": " + error.getMessage();
        }

        final String message = runtimeStatus;
        runOnUiThread(() -> status.setText("GeoGebra Classic 5 · Android host\\n" + message));
    }
}
