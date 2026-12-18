package org.geogebra.androidhost;

import android.content.Context;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputType;

/**
 * Android IME endpoint. Committed and composing text are kept distinct so
 * Chinese IME composition is not prematurely converted into desktop key taps.
 */
public final class ImeBridgeView extends View {
    public interface Sink {
        void onCommitText(CharSequence text);
        void onComposingText(CharSequence text);
        void onFinishComposingText();
        void onDelete(int beforeLength, int afterLength);
        void onKey(int keyCode, int action, int metaState);
    }

    private Sink sink;

    public ImeBridgeView(Context context) {
        super(context);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
    }

    public void setSink(Sink sink) {
        this.sink = sink;
    }

    public void showKeyboard() {
        requestFocus();
        InputMethodManager imm = (InputMethodManager) getContext()
                .getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT);
    }

    public void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getContext()
                .getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(getWindowToken(), 0);
    }

    @Override
    public boolean onCheckIsTextEditor() {
        return true;
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        outAttrs.imeOptions = EditorInfo.IME_ACTION_NONE
                | EditorInfo.IME_FLAG_NO_EXTRACT_UI;
        return new BaseInputConnection(this, false) {
            @Override
            public boolean commitText(CharSequence text, int newCursorPosition) {
                if (sink != null) sink.onCommitText(text);
                return true;
            }

            @Override
            public boolean setComposingText(CharSequence text, int newCursorPosition) {
                if (sink != null) sink.onComposingText(text);
                return true;
            }

            @Override
            public boolean finishComposingText() {
                if (sink != null) sink.onFinishComposingText();
                return true;
            }

            @Override
            public boolean setComposingRegion(int start, int end) {
                return super.setComposingRegion(start, end);
            }

            @Override
            public boolean deleteSurroundingTextInCodePoints(int beforeLength, int afterLength) {
                if (sink != null) sink.onDelete(beforeLength, afterLength);
                return true;
            }

            @Override
            public boolean deleteSurroundingText(int beforeLength, int afterLength) {
                if (sink != null) sink.onDelete(beforeLength, afterLength);
                return true;
            }

            @Override
            public boolean sendKeyEvent(KeyEvent event) {
                if (sink != null) sink.onKey(event.getKeyCode(), event.getAction(), event.getMetaState());
                return true;
            }
        };
    }
}
