package com.dotweather.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

@android.annotation.SuppressLint("ViewConstructor")
final class TemperaturePlot extends View {
    private static final int WHITE = 0xfffaf5ea, SUBTLE = 0xffc3c4c3;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path card = new Path(), fill = new Path();
    private final List<WeatherData.Hour> hours;
    private final WeatherData.Display display;
    private WeatherPalette colors;
    private final IntConsumer pick;
    private final String range;
    private final double[] temperatures;
    private final int axisLow, axisHigh;
    private int selected = -1;
    private boolean tracking;

    TemperaturePlot(Context context, WeatherData.Day day, WeatherData.Display display, WeatherPalette colors,
            IntConsumer pick) {
        super(context);
        this.hours = day.hours();
        this.display = display;
        this.colors = colors;
        this.pick = pick;
        range = "LOW " + display.degrees(day.low()) + "   HIGH " + display.degrees(day.high());
        temperatures = new double[hours.size()];
        double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < hours.size(); i++) {
            double t = hours.get(i).temperature();
            if (display.fahrenheit())
                t = t * 1.8 + 32;
            temperatures[i] = t;
            if (Double.isFinite(t)) {
                lo = Math.min(lo, t);
                hi = Math.max(hi, t);
            }
        }
        if (!Double.isFinite(lo)) {
            lo = 0;
            hi = 2;
        }
        int step = 1;
        for (int candidate : new int[] {1, 2, 3, 5, 10, 15, 20, 30, 50}) {
            step = candidate;
            if (Math.ceil(hi / candidate) - Math.floor(lo / candidate) <= 3)
                break;
        }
        axisLow = (int) Math.floor(lo / step) * step;
        axisHigh = Math.max(axisLow + step * 2, (int) Math.ceil(hi / step) * step);
        p.setTypeface(Typeface.create("monospace", Typeface.BOLD));
        setClickable(!hours.isEmpty());
        setFocusable(!hours.isEmpty());
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            setSystemGestureExclusionRects(java.util.Collections.singletonList(new android.graphics.Rect(0,0,w,h)));
        }
    }

    void setPalette(WeatherPalette palette) {
        colors = palette;
        invalidate();
    }

    void select(int index) {
        selected = index;
        setContentDescription("Hourly temperature chart. " + range
                + (selected < 0 ? ""
                                : ". " + CLOCK.format(hours.get(selected).time()) + ", "
                                        + display.degrees(hours.get(selected).temperature()) + ", feels like "
                                        + display.degrees(hours.get(selected).feelsLike())));
        invalidate();
    }

    private float dp(float n) {
        return n * getResources().getDisplayMetrics().density;
    }
    private float xAt(int i) {
        return dp(44) + (getWidth() - dp(63)) * i / Math.max(1, hours.size() - 1);
    }
    private float yAt(double t) {
        return getHeight() - dp(35) - (float) ((t - axisLow) / (axisHigh - axisLow)) * (getHeight() - dp(129));
    }
    private void text(Canvas c, String s, float x, float y, int color, float sp, Paint.Align align) {
        p.setColor(color);
        p.setTextSize(dp(sp));
        p.setTextAlign(align);
        c.drawText(s, x, y, p);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), cut = dp(13);
        card.reset();
        card.moveTo(cut, 0);
        card.lineTo(w, 0);
        card.lineTo(w, h - cut);
        card.lineTo(w - cut, h);
        card.lineTo(0, h);
        card.lineTo(0, cut);
        card.close();
        p.setColor(0xff202226);
        c.drawPath(card, p);
        text(c, "TEMPERATURE  /  " + (display.fahrenheit() ? "°F" : "°C"), dp(16), dp(21), SUBTLE, 11,
                Paint.Align.LEFT);
        if (selected >= 0) {
            WeatherData.Hour hour = hours.get(selected);
            p.setColor(WHITE);
            AngularDigits.draw(c, p, display.degrees(hour.temperature()), dp(16), dp(31), dp(30) / 80f);
            text(c, "FEELS LIKE " + display.degrees(hour.feelsLike()), dp(16), dp(76), SUBTLE, 10, Paint.Align.LEFT);
            text(c, CLOCK.format(hour.time()), w - dp(18), dp(24), colors.accent(), 17, Paint.Align.RIGHT);
        }
        text(c, range, w - dp(18), dp(52), WHITE, 12, Paint.Align.RIGHT);
        if (hours.isEmpty()) {
            text(c, "Hourly temperatures unavailable", dp(16), h * .65f, SUBTLE, 12, Paint.Align.LEFT);
            return;
        }
        int ticks = (axisHigh - axisLow) % 3 == 0 ? 3 : 2;
        for (int i = 0; i <= ticks; i++) {
            double t = axisLow + (axisHigh - axisLow) * (double) i / ticks;
            float y = yAt(t);
            String tick = t == Math.rint(t) ? Math.round(t) + "°" : String.format(Locale.ROOT, "%.1f°", t);
            text(c, tick, dp(37), y + dp(4), SUBTLE, 11, Paint.Align.RIGHT);
            p.setColor(0xff47494b);
            p.setStrokeWidth(dp(1));
            c.drawLine(xAt(0), y, xAt(hours.size() - 1), y, p);
        }
        // Close each continuous run to the baseline so missing measurements leave a genuine gap.
        int i = 0;
        while (i < hours.size()) {
            if (!Double.isFinite(temperatures[i])) {
                i++;
                continue;
            }
            int from = i;
            fill.reset();
            fill.moveTo(xAt(i), yAt(axisLow));
            while (i < hours.size() && Double.isFinite(temperatures[i])) {
                fill.lineTo(xAt(i), yAt(temperatures[i]));
                i++;
            }
            fill.lineTo(xAt(i - 1), yAt(axisLow));
            fill.close();
            p.setColor(colors.accent());
            p.setAlpha(36);
            c.drawPath(fill, p);
            for (int j = from; j < i; j++) {
                float x = xAt(j), y = yAt(temperatures[j]);
                p.setColor(colors.accent());
                p.setStrokeWidth(dp(2.1f));
                if (j > from)
                    c.drawLine(xAt(j - 1), yAt(temperatures[j - 1]), x, y, p);
                c.drawCircle(x, y, dp(2.5f), p);
            }
        }
        if (selected >= 0 && Double.isFinite(temperatures[selected])) {
            float x = xAt(selected), y = yAt(temperatures[selected]);
            p.setColor(WHITE);
            for (float yy = yAt(axisHigh); yy < yAt(axisLow); yy += dp(6)) c.drawCircle(x, yy, dp(.8f), p);
            c.drawCircle(x, y, dp(5.5f), p);
            p.setColor(0xff202226);
            c.drawCircle(x, y, dp(3), p);
        }
        int last = hours.size() - 1;
        for (int j = 0; j < 5; j++) {
            int k = Math.min(last, Math.round((last + 1) * j / 4f));
            String t = CLOCK.format(hours.get(k).time());
            text(c, t, xAt(k), h - dp(12), WHITE, 10,
                    j == 0           ? Paint.Align.LEFT
                            : j == 4 ? Paint.Align.RIGHT
                                     : Paint.Align.CENTER);
        }
    }

    private void pickAt(float x) {
        if (hours.isEmpty()) return;
        int last = hours.size()-1;
        int index = Math.round((x-xAt(0)) * last / Math.max(1, xAt(last)-xAt(0)));
        index = Math.max(0, Math.min(last, index));
        if (index != selected) pick.accept(index);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                tracking = true;
                getParent().requestDisallowInterceptTouchEvent(true);
                pickAt(e.getX());
            }
            case MotionEvent.ACTION_MOVE -> { if (tracking) pickAt(e.getX()); }
            case MotionEvent.ACTION_UP -> {
                if (tracking) {
                    pickAt(e.getX());
                    performClick();
                }
                tracking = false;
                getParent().requestDisallowInterceptTouchEvent(false);
            }
            case MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                tracking = false;
                getParent().requestDisallowInterceptTouchEvent(false);
            }
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        if (hours.isEmpty()) return false;
        if (!tracking) pick.accept((selected+1) % hours.size());
        return true;
    }
}
