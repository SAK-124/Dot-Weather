package com.dotweather.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

import java.util.function.IntConsumer;

/** Continuous HSV field and hue rail. The hex field offers an exact keyboard alternative. */
final class ColorSwatch extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] hsv = new float[3];
    private final RectF field = new RectF(), rail = new RectF();
    private final float density;
    private IntConsumer change;
    private int hueColor;
    private Shader saturation, brightness, spectrum;
    private boolean hueDrag;

    ColorSwatch(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;

        setContentDescription("Color swatch. Choose saturation and brightness above, and hue below.");
        setClickable(true);
    }

    void configure(int initial, IntConsumer listener) {
        change = listener;
        setColor(initial);
    }

    void setColor(int color) {
        float previousHue = hsv[0];
        Color.colorToHSV(color, hsv);
        if (hsv[1] == 0) hsv[0] = previousHue;
        updateHue();
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        float pad = 9 * density;
        field.set(pad, pad, w - pad, h - 48 * density);
        rail.set(pad, h - 28 * density, w - pad, h - 12 * density);
        spectrum = new LinearGradient(rail.left, 0, rail.right, 0, new int[]{
                Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED
        }, null, Shader.TileMode.CLAMP);
        brightness = new LinearGradient(0, field.top, 0, field.bottom, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP);
        updateHue();
    }

    private void updateHue() {
        hueColor = Color.HSVToColor(new float[]{hsv[0], 1, 1});
        if (field.width() > 0) saturation = new LinearGradient(field.left, 0, field.right, 0, Color.WHITE,
                hueColor, Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas canvas) {
        float corner = 5 * density;
        paint.setShader(saturation);
        canvas.drawRoundRect(field, corner, corner, paint);
        paint.setShader(brightness);
        canvas.drawRoundRect(field, corner, corner, paint);
        paint.setShader(spectrum);
        canvas.drawRoundRect(rail, corner, corner, paint);
        paint.setShader(null);
        marker(canvas, field.left + hsv[1] * field.width(), field.bottom - hsv[2] * field.height(), Color.HSVToColor(hsv));
        marker(canvas, rail.left + hsv[0] / 360 * rail.width(), rail.centerY(),
                hueColor);
        paint.setColor(Color.WHITE);
    }

    private void marker(Canvas canvas, float x, float y, int color) {
        paint.setColor(0xAA121212);
        canvas.drawCircle(x, y, 8.5f * density, paint);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(x, y, 7 * density, paint);
        paint.setColor(color);
        canvas.drawCircle(x, y, 4.5f * density, paint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                hueDrag = event.getY() > (field.bottom + rail.top) / 2;
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            case MotionEvent.ACTION_CANCEL -> {
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            }
            case MotionEvent.ACTION_UP -> {
                getParent().requestDisallowInterceptTouchEvent(false);
                performClick();
            }
            case MotionEvent.ACTION_MOVE -> { }
            default -> { return false; }
        }
        float horizontal = clamp((event.getX() - field.left) / field.width());
        if (hueDrag) {
            hsv[0] = horizontal * 359.999f;
            updateHue();
        } else {
            hsv[1] = horizontal;
            hsv[2] = clamp((field.bottom - event.getY()) / field.height());
        }
        change.accept(Color.HSVToColor(hsv));
        invalidate();
        return true;
    }

    @Override public boolean performClick() {
        TouchFeedback.tick(this);
        super.performClick();
        return true;
    }

    private static float clamp(float value) {
        return Math.max(0, Math.min(1, value));
    }
}
