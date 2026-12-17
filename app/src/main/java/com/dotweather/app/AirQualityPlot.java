package com.dotweather.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.List;
import java.util.function.IntConsumer;

/** Current US AQI and a scrubber for the next 24 hours. */
@android.annotation.SuppressLint("ViewConstructor")
final class AirQualityPlot extends View {
    record Sample(String time, boolean tomorrow, int aqi) {}

    private static final int INK = AirQualitySummary.INK;
    private static final int MUTED = AirQualitySummary.MUTED;
    private static final int GRID = AirQualitySummary.RULE;
    private static final Typeface MONO = Typeface.create("monospace", Typeface.BOLD);
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Sample> hours;
    private final int currentAqi, ceiling, step;
    private final String status, sourceTime;
    private final float density;
    private final int slop;
    private final boolean hasForecast;
    private int selected = -1;
    private float downX, downY;
    private boolean tracking;
    private IntConsumer onHourSelected;

    AirQualityPlot(Context context, List<Sample> hours, int currentAqi, String status, String sourceTime) {
        super(context);
        this.hours = hours;
        this.currentAqi = currentAqi;
        this.status = status;
        this.sourceTime = sourceTime;
        density = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        int peak = hours.stream().mapToInt(Sample::aqi).max().orElse(-1);
        hasForecast = peak >= 0;
        step = peak <= 150 ? 50 : peak <= 300 ? 100 : 200;
        ceiling = Math.max(step * 2, ((peak + step - 1) / step) * step);
        setClickable(hasForecast);
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        describeSelection();
    }

    void onHourSelected(IntConsumer callback) {
        onHourSelected = callback;
        callback.accept(selected);
    }

    private void describeSelection() {
        Sample hour = selected < 0 ? null : hours.get(selected);
        int aqi = hour == null ? currentAqi : hour.aqi;
        String time = hour == null ? status + " " + sourceTime : (hour.tomorrow ? "Tomorrow " : "Today ") + hour.time;
        setContentDescription("US Air Quality Index. " + time + ". "
                + (aqi < 0 ? "Unavailable." : aqi + ", " + AirQuality.category(aqi) + ".")
                + (hasForecast ? " Tap or drag to inspect the hourly forecast." : ""));
    }

    private void select(int index) {
        if (selected == index) return;
        selected = index;
        TouchFeedback.tick(this);
        if (onHourSelected != null) onHourSelected.accept(index);
        describeSelection();
        invalidate();
    }

    private float x(int hour) {
        return dp(39) + (getWidth() - dp(62)) * hour / Math.max(1, hours.size() - 1);
    }

    private float y(int aqi) {
        return dp(174) - dp(56) * aqi / ceiling;
    }

    private float dp(float value) {
        return value * density;
    }

    @Override protected void onDraw(Canvas canvas) {
        int value = selected < 0 ? currentAqi : hours.get(selected).aqi;
        int accent = AirQualitySummary.color(value);
        paint.setColor(GRID);
        paint.setStrokeWidth(dp(1));
        canvas.drawLine(0, dp(1), getWidth(), dp(1), paint);
        drawReading(canvas, accent);
        if (hasForecast) drawForecast(canvas, accent);
    }

    private void drawReading(Canvas canvas, int accent) {
        float left = dp(16), right = getWidth() - dp(16);
        Sample hour = selected < 0 ? null : hours.get(selected);
        int aqi = hour == null ? currentAqi : hour.aqi;
        String time = hour == null ? status + " " + sourceTime
                : (hour.tomorrow ? "TOMORROW " : "TODAY ") + hour.time;
        text(canvas, "US AQI", left, 23, 11, MUTED, Paint.Align.LEFT, MONO);
        text(canvas, time.trim(), right, 23, 11, accent, Paint.Align.RIGHT, MONO);

        String number = aqi < 0 ? "—" : Integer.toString(aqi);
        float scale = dp(36) / 80f;
        paint.setColor(INK);
        AngularDigits.draw(canvas, paint, number, left, dp(36), scale);
        float categoryX = left + AngularDigits.units(number) * scale + dp(16);
        String category = AirQuality.category(aqi);
        if (aqi >= 101 && aqi <= 150) {
            text(canvas, "Unhealthy for", categoryX, 50, 15, INK, Paint.Align.LEFT, MEDIUM);
            text(canvas, "sensitive groups", categoryX, 69, 15, INK, Paint.Align.LEFT, MEDIUM);
        } else {
            text(canvas, category, categoryX, 61, 16, INK, Paint.Align.LEFT, MEDIUM);
        }
    }

    private void drawForecast(Canvas canvas, int accent) {
        text(canvas, "NEXT 24 HOURS", dp(16), 101, 11, MUTED, Paint.Align.LEFT, MONO);
        int last = hours.size() - 1;
        for (int level = 0; level <= ceiling; level += step) {
            float lineY = y(level);
            paint.setStrokeWidth(dp(.7f));
            paint.setColor(GRID);
            canvas.drawLine(x(0), lineY, x(last), lineY, paint);
            text(canvas, Integer.toString(level), dp(14), lineY / density + 3, 9, MUTED, Paint.Align.LEFT, MONO);
        }
        if (selected >= 0) {
            paint.setColor(accent);
            for (int y = 118; y <= 176; y += 6) canvas.drawCircle(x(selected), dp(y), dp(.8f), paint);
        }
        int previous = -1;
        for (int i = 0; i <= last; i++) {
            int value = hours.get(i).aqi;
            if (value >= 0) {
                paint.setColor(0xffa9aca9);
                paint.setStrokeWidth(dp(1.3f));
                if (previous >= 0) canvas.drawLine(x(i - 1), y(previous), x(i), y(value), paint);
                paint.setColor(INK);
                canvas.drawCircle(x(i), y(value), dp(1.8f), paint);
            }
            previous = value;
        }
        if (selected >= 0 && hours.get(selected).aqi >= 0) {
            paint.setColor(accent);
            canvas.drawCircle(x(selected), y(hours.get(selected).aqi), dp(4), paint);
            paint.setColor(AirQualitySummary.SURFACE);
            canvas.drawCircle(x(selected), y(hours.get(selected).aqi), dp(1.6f), paint);
        }
        for (int i = 0; i <= last; i++) {
            if (i % 6 == 0 || i == last)
                text(canvas, hours.get(i).time, x(i), 192, 9, MUTED, Paint.Align.CENTER, MONO);
        }
    }

    private void text(Canvas canvas, String text, float x, float y, float size, int color, Paint.Align align, Typeface type) {
        paint.setColor(color);
        paint.setTextAlign(align);
        paint.setTypeface(type);
        paint.setTextSize(dp(size));
        canvas.drawText(text, x, dp(y), paint);
    }

    private void pick(float position) {
        int last = hours.size() - 1;
        int index = Math.round((position - x(0)) * last / Math.max(1, x(last) - x(0)));
        select(Math.max(0, Math.min(index, last)));
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!hasForecast) return false;
        float x = event.getX(), y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                downX = x;
                downY = y;
                tracking = y >= dp(83);
                if (tracking) getParent().requestDisallowInterceptTouchEvent(true);
            }
            case MotionEvent.ACTION_MOVE -> {
                if (tracking && Math.abs(y - downY) > Math.max(slop, Math.abs(x - downX))) {
                    tracking = false;
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                if (tracking) pick(x);
            }
            case MotionEvent.ACTION_UP -> {
                if (tracking) {
                    pick(x);
                    super.performClick();
                } else if (downY < dp(83) && Math.abs(y - downY) < slop && Math.abs(x - downX) < slop) {
                    select(-1);
                    super.performClick();
                }
                tracking = false;
                getParent().requestDisallowInterceptTouchEvent(false);
            }
            case MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                tracking = false;
                getParent().requestDisallowInterceptTouchEvent(false);
            }
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        if (!hasForecast) return false;
        select(selected + 1 == hours.size() ? -1 : selected + 1);
        return true;
    }
}
