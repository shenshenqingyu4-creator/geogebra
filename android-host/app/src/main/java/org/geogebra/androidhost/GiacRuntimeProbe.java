package org.geogebra.androidhost;

import javagiac.context;
import javagiac.gen;

/**
 * Runtime-only GIAC smoke test. This intentionally exercises the published
 * SWIG Java API against the Android AAR's arm64-v8a/libjavagiac.so.
 */
public final class GiacRuntimeProbe {
    private GiacRuntimeProbe() {
    }

    public static String evaluateOnePlusOne() {
        context giacContext = null;
        gen expression = null;
        gen result = null;
        try {
            System.loadLibrary("javagiac");
            giacContext = new context();
            expression = new gen("1+1", giacContext);
            result = expression.eval(1, giacContext);
            return "GIAC JNI: " + result.print(giacContext);
        } catch (Throwable error) {
            String message = error.getMessage();
            return "GIAC JNI unavailable: " + error.getClass().getSimpleName()
                    + (message == null ? "" : " — " + message);
        } finally {
            if (result != null) result.delete();
            if (expression != null) expression.delete();
            if (giacContext != null) giacContext.delete();
        }
    }
}
