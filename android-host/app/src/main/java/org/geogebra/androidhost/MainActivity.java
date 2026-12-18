package org.geogebra.androidhost;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * Standalone Android host shell. The Linux/AWT display session is not wired yet.
 * Keeping this host isolated prevents Android-specific code from changing the
 * upstream Classic 5 desktop UI or its application behavior.
 */
public final class MainActivity extends Activity {
    private PointerSurface pointerSurface;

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

        TextView status = new TextView(this);
        status.setText("GeoGebra Classic 5 · Android host prototype\nDesktop runtime/display bridge not connected\nGIAC JNI: checking…");
        status.setTextColor(0xffeeeeee);
        status.setTextSize(16);
        status.setPadding(24, 24, 24, 24);
        root.addView(status, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));

        pointerSurface = new PointerSurface(this);
        pointerSurface.setSink(event -> {
            // TODO: forward normalized pointer events to the embedded X11/AWT session.
        });
        root.addView(pointerSurface, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        // Probe the ARM64 GIAC library off the UI thread. This verifies only
        // JNI loading/evaluation; it does not launch the desktop application.
        new Thread(() -> {
            String result = GiacRuntimeProbe.evaluateOnePlusOne();
            runOnUiThread(() -> status.setText(
                    "GeoGebra Classic 5 · Android host prototype\n"
                    + "Desktop runtime/display bridge not connected\n" + result));
        }, "giac-runtime-probe").start();
    }
}
