package com.ijazfx.usbdetector.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/** Draws the remote screen and maps touches back to remote pixels. */
final class RemoteScreenView extends View {
    interface GestureListener {
        void onTap(int x, int y);
        void onSwipe(int x1, int y1, int x2, int y2, long millis);
    }

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF target = new RectF();
    private final GestureListener listener;
    private Bitmap frame;
    private float downX;
    private float downY;

    RemoteScreenView(Context context, GestureListener listener) {
        super(context);
        this.listener = listener;
    }

    void setFrame(Bitmap bitmap) {
        frame = bitmap;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (frame == null) return;
        float scale = Math.min((float) getWidth() / frame.getWidth(), (float) getHeight() / frame.getHeight());
        float width = frame.getWidth() * scale;
        float height = frame.getHeight() * scale;
        float left = (getWidth() - width) / 2;
        float top = (getHeight() - height) / 2;
        target.set(left, top, left + width, top + height);
        canvas.drawBitmap(frame, null, target, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (frame == null) return false;
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
            return target.contains(downX, downY);
        }
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            long millis = event.getEventTime() - event.getDownTime();
            boolean moved = Math.hypot(event.getX() - downX, event.getY() - downY)
                    > ViewConfiguration.get(getContext()).getScaledTouchSlop();
            if (!moved && millis < ViewConfiguration.getLongPressTimeout()) {
                performClick();
                listener.onTap(remoteX(downX), remoteY(downY));
            } else {
                // A swipe that stays in place is how "input" expresses a long press.
                float endX = moved ? event.getX() : downX;
                float endY = moved ? event.getY() : downY;
                listener.onSwipe(remoteX(downX), remoteY(downY), remoteX(endX), remoteY(endY), millis);
            }
        }
        return true;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private int remoteX(float x) {
        return clamp((x - target.left) / target.width(), frame.getWidth());
    }

    private int remoteY(float y) {
        return clamp((y - target.top) / target.height(), frame.getHeight());
    }

    private static int clamp(float fraction, int size) {
        return Math.max(0, Math.min(size - 1, (int) (fraction * size)));
    }
}
