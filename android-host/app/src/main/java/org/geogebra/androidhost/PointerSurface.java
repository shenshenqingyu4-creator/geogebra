package org.geogebra.androidhost;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;
import android.os.Handler;
import android.os.Looper;

/**
 * Desktop-pointer input prototype. Coordinates are surface-local pixels.
 * A future X11/AWT bridge must consume PointerEvent instances; this view
 * intentionally does not pretend that drawing a cursor launches GeoGebra.
 */
public final class PointerSurface extends View {
    public interface Sink {
        void onPointer(PointerEvent event);
    }

    public static final class PointerEvent {
        public static final int MOVE = 0;
        public static final int DOWN = 1;
        public static final int UP = 2;
        public static final int SECONDARY_CLICK = 3;
        public static final int SCROLL = 4;
        public static final int MIDDLE_CLICK = 5;

        public final int type;
        public final float x;
        public final float y;
        public final int button;
        public final float scrollX;
        public final float scrollY;

        PointerEvent(int type, float x, float y, int button, float scrollX, float scrollY) {
            this.type = type;
            this.x = x;
            this.y = y;
            this.button = button;
            this.scrollX = scrollX;
            this.scrollY = scrollY;
        }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    private Sink sink;
    private float pointerX;
    private float pointerY;
    private float downX;
    private float downY;
    private long downTime;
    private boolean dragging;
    private boolean secondarySent;
    private boolean primaryDown;
    private boolean hardwareMouseDown;
    private int activeButton = 1;
    private boolean pointerVisible;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable longPress = () -> {
        if (!dragging && !primaryDown) {
            secondarySent = true;
            emit(PointerEvent.SECONDARY_CLICK, 3, 0, 0);
        }
    };

    public PointerSurface(Context context) {
        super(context);
        setFocusable(true);
        setFocusableInTouchMode(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff111111);
    }

    public void setSink(Sink sink) {
        this.sink = sink;
    }

    private void emit(int type, int button, float sx, float sy) {
        if (sink != null) sink.onPointer(new PointerEvent(type, pointerX, pointerY, button, sx, sy));
    }

    private void moveTo(float x, float y) {
        pointerX = Math.max(0, Math.min(getWidth(), x));
        pointerY = Math.max(0, Math.min(getHeight(), y));
        pointerVisible = true;
        emit(PointerEvent.MOVE, 0, 0, 0);
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        final int action = event.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                downTime = event.getEventTime();
                dragging = false;
                secondarySent = false;
                primaryDown = false;
                hardwareMouseDown = (event.getSource()
                        & android.view.InputDevice.SOURCE_MOUSE)
                        == android.view.InputDevice.SOURCE_MOUSE;
                int buttons = event.getButtonState();
                activeButton = (buttons & MotionEvent.BUTTON_SECONDARY) != 0 ? 3
                        : (buttons & MotionEvent.BUTTON_TERTIARY) != 0 ? 2 : 1;
                moveTo(downX, downY);
                handler.removeCallbacks(longPress);
                if (hardwareMouseDown) {
                    if (activeButton == 1) {
                        emit(PointerEvent.DOWN, 1, 0, 0);
                        primaryDown = true;
                    }
                } else {
                    handler.postDelayed(longPress, 550);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (event.getHistorySize() > 0) {
                    for (int i = 0; i < event.getHistorySize(); i++) {
                        moveTo(event.getHistoricalX(i), event.getHistoricalY(i));
                    }
                }
                moveTo(event.getX(), event.getY());
                if (!hardwareMouseDown && !dragging
                        && Math.hypot(event.getX() - downX, event.getY() - downY) > 8) {
                    dragging = true;
                    handler.removeCallbacks(longPress);
                    emit(PointerEvent.DOWN, 1, 0, 0);
                    primaryDown = true;
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(longPress);
                if (hardwareMouseDown) {
                    if (primaryDown) {
                        emit(PointerEvent.UP, 1, 0, 0);
                    } else if (action == MotionEvent.ACTION_UP && activeButton == 3) {
                        emit(PointerEvent.SECONDARY_CLICK, 3, 0, 0);
                    } else if (action == MotionEvent.ACTION_UP && activeButton == 2) {
                        emit(PointerEvent.MIDDLE_CLICK, 2, 0, 0);
                    }
                } else if (action == MotionEvent.ACTION_UP && !dragging && !secondarySent) {
                    emit(PointerEvent.DOWN, 1, 0, 0);
                    emit(PointerEvent.UP, 1, 0, 0);
                } else if (primaryDown) {
                    emit(PointerEvent.UP, 1, 0, 0);
                }
                primaryDown = false;
                hardwareMouseDown = false;
                dragging = false;
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        if ((event.getSource() & android.view.InputDevice.SOURCE_MOUSE) == android.view.InputDevice.SOURCE_MOUSE) {
            moveTo(event.getX(), event.getY());
            if (event.getAction() == MotionEvent.ACTION_SCROLL) {
                emit(PointerEvent.SCROLL, 0,
                        event.getAxisValue(MotionEvent.AXIS_HSCROLL),
                        event.getAxisValue(MotionEvent.AXIS_VSCROLL));
                return true;
            }
            return true;
        }
        return super.onGenericMotionEvent(event);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!pointerVisible) return;
        arrow.reset();
        arrow.moveTo(pointerX, pointerY);
        arrow.lineTo(pointerX, pointerY + 25);
        arrow.lineTo(pointerX + 6, pointerY + 19);
        arrow.lineTo(pointerX + 11, pointerY + 30);
        arrow.lineTo(pointerX + 15, pointerY + 28);
        arrow.lineTo(pointerX + 10, pointerY + 17);
        arrow.lineTo(pointerX + 19, pointerY + 17);
        arrow.close();
        paint.setColor(0xffffffff);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3f);
        canvas.drawPath(arrow, paint);
        paint.setColor(0xff111111);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawPath(arrow, paint);
    }
}
