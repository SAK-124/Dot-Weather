package com.dotweather.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Fixed poster layout; only its palette, weather art, and readings change. */
@android.annotation.SuppressLint("ViewConstructor") // MainActivity creates this view and supplies its navigation callbacks.
final class WeatherDashboard extends ViewGroup {
    private static final int BOARD_WIDTH = 400, BOARD_HEIGHT = 760;
    private static final Typeface LABEL_TYPEFACE = Typeface.create("monospace", Typeface.BOLD);
    private static final Typeface BODY_TYPEFACE = Typeface.create("monospace", Typeface.NORMAL);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path scratchPath = new Path();
    private final WeatherStage stage;
    private final TextView brand, city, status, condition, pin, attribution, settings, unit;
    private final TextView[] metricNames = new TextView[3], metricValues = new TextView[3];
    private final TextView[] days = new TextView[5], ranges = new TextView[5];
    private final DotGlyph.Icon[] outlook = new DotGlyph.Icon[5];
    private WeatherPalette palette = WeatherPalette.of(DotGlyph.Icon.LOADING);
    private DotGlyph.Icon currentSky = DotGlyph.Icon.LOADING;
    private WeatherPalette targetPalette;
    private float circleWeight;
    private android.animation.ValueAnimator fade;
    java.util.function.Consumer<WeatherPalette> onPalette;
    private String temperature = "—";
    private final TextView[] dayTargets = new TextView[5];
    private String dateLabel = "";
    private int selectedIndex = -1;
    private float scaleX, scaleY, horizontalOffset;
    private record Zone(int left, int top, int width, int height, float textSize) {}
    WeatherDashboard(Context context, Runnable citiesAction, Runnable settingsAction,
            Runnable pinAction, Runnable attributionAction, Runnable detailsAction, java.util.function.IntConsumer selectDay) {
        super(context);
        setWillNotDraw(false);
        brand = text("DOT\nWEATHER", 51, 8, 106, 43, 13, LABEL_TYPEFACE, Gravity.START);
        brand.setSingleLine(false);
        brand.setMaxLines(2);
        settings = action("Settings", 341, 7, 44, 44, settingsAction);
        city = text("", 163, 52, 221, 44, 19, LABEL_TYPEFACE, Gravity.END);
        TouchFeedback.onClick(city, v -> citiesAction.run());
        
        status = text("", 18, 56, 141, 35, 9.1f, BODY_TYPEFACE, Gravity.START);
        stage = new WeatherStage(context, true);
        place(stage, 9, 99, 382, 262, 0);
        condition = text("", 28, 485, 225, 30, 13.5f, LABEL_TYPEFACE, Gravity.START);
        unit = text("", 307, 483, 73, 34, 11, BODY_TYPEFACE, Gravity.END);
        String[] names = {"HUMIDITY", "WIND", "FEELS LIKE"};
        for (int i = 0; i < 3; i++) {
            int x = 23 + 124 * i;
            metricNames[i] = text(names[i], x + 20, 544, 101, 23, 9.5f, BODY_TYPEFACE, Gravity.START);
            metricValues[i] = text("—", x, 563, 116, 35, 21, LABEL_TYPEFACE, Gravity.START);
        }
        for (int i = 0; i < 5; i++) {
            int x = 17 + 73 * i;
            days[i] = text("", x, 636, 73, 21, 10.2f, LABEL_TYPEFACE, Gravity.CENTER);
            ranges[i] = text("", x, 693, 73, 20, 10.2f, LABEL_TYPEFACE, Gravity.CENTER);
            days[i].setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            ranges[i].setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            final int slot = i;
            dayTargets[i] = action("", x, 630, 73, 86, () -> selectDay.accept(slot));
            dayTargets[i].setFocusable(true);
        }
        pin = text("＋  ADD WIDGET", 18, 720, 138, 40, 10, LABEL_TYPEFACE, Gravity.START);
        TouchFeedback.onClick(pin, v -> pinAction.run());
        TextView details = text("DETAILS  →", 158, 720, 85, 40, 10, LABEL_TYPEFACE, Gravity.CENTER);
        details.setOnClickListener(v -> detailsAction.run());
        attribution = text("OPEN-METEO  ↗", 248, 720, 134, 40, 9, BODY_TYPEFACE, Gravity.END);
        attribution.setContentDescription("Weather data by Open-Meteo");
        TouchFeedback.onClick(attribution, v -> attributionAction.run());
        for (View v : new View[] {city, settings, pin, attribution, details}) {
            v.setBackground(new RippleDrawable(
                    ColorStateList.valueOf(0x33777777), null, new ColorDrawable(Color.WHITE)));
            v.setFocusable(true);
        }
    }

    private TextView text(
            String initial, int x, int y, int w, int h, float size, Typeface font, int gravity) {
        TextView t = new TextView(getContext());
        t.setText(initial);
        t.setTypeface(font);
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(gravity | Gravity.CENTER_VERTICAL);
        place(t, x, y, w, h, size);
        return t;
    }
    private TextView action(String label, int x, int y, int w, int h, Runnable click) {
        TextView v = text("", x, y, w, h, 12, LABEL_TYPEFACE, Gravity.CENTER);
        v.setContentDescription(label);
        TouchFeedback.onClick(v, view -> click.run());
        return v;
    }
    private void place(View v, int x, int y, int w, int h, float size) {
        v.setTag(new Zone(x, y, w, h, size));
        addView(v);
    }

    @Override
    protected void onMeasure(int ws, int hs) {
        int width = MeasureSpec.getSize(ws);
        float density = getResources().getDisplayMetrics().density;
        scaleX = Math.min(width, 520 * density) / BOARD_WIDTH;
        int natural = Math.round(scaleX * BOARD_HEIGHT);
        int height = resolveSize(natural, hs);
        scaleY = height / (float) BOARD_HEIGHT;
        horizontalOffset = (width - scaleX * BOARD_WIDTH) * .5f;
        setMeasuredDimension(width, height);
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            Zone z = (Zone) v.getTag();
            if (v instanceof TextView t) t.setTextSize(TypedValue.COMPLEX_UNIT_PX, z.textSize * scaleX);
            v.measure(MeasureSpec.makeMeasureSpec(Math.round(z.width * scaleX), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(Math.round(z.height * scaleY), MeasureSpec.EXACTLY));
        }
    }
    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            Zone z = (Zone) v.getTag();
            int x = Math.round(horizontalOffset + scaleX * z.left), y = Math.round(scaleY * z.top);
            v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
        }
    }
    void onPickerHold(Runnable hold) { city.setOnLongClickListener(v -> { hold.run(); return true; }); }
    void expectWeatherSelection() { stage.expectWeatherSelection(); }

    void stopRefreshFeedback() { stage.stopRefreshFeedback(); }

    WeatherPalette currentPalette() { return palette; }

    void startRefresh() {
        stage.startRefresh();
    }

    void previewName(String name) {
        city.setText(getResources().getString(R.string.city_menu_label,name.toUpperCase(Locale.ROOT)));
        city.setContentDescription("Weather picker. "+name);
        condition.setText(name.toUpperCase(Locale.ROOT));
    }
    void setStatus(String value, boolean busy) {
        status.setText(value.toUpperCase(Locale.ROOT));
        invalidate();
    }
    WeatherPalette update(WeatherData.City location, WeatherData.Reading reading, WeatherData.Display display,
            boolean refreshed, WeatherData.Day selected) {
        WeatherData.Forecast f = reading.forecast();
        int code = selected != null ? selected.code() : f == null ? -1 : f.code();
        boolean day = selected != null || (f != null && f.day());
        currentSky = f == null ? DotGlyph.Icon.LOADING : DotGlyph.icon(code, day);
        WeatherPalette target = WeatherPalette.of(currentSky);
        stage.update(location, reading, display, refreshed, selected);
        city.setText(
                getResources().getString(R.string.city_menu_label, location.name().toUpperCase(Locale.ROOT)));
        city.setContentDescription("Saved cities. Current city " + location.name());
        temperature = f == null ? "—" : display.degrees(selected == null ? f.temperature() : selected.high());
        String weather = f == null ? (reading.failed() ? "Unavailable" : "Loading")
                                   : WeatherData.condition(code, day);
        condition.setText(weather.toUpperCase(Locale.ROOT));
        dateLabel = selected == null ? "" : DateTimeFormatter.ofPattern("EEE  dd MMM", Locale.ENGLISH)
                .format(selected.date()).toUpperCase(Locale.ROOT);
        unit.setText(getResources().getString(R.string.forecast_readout, display.fahrenheit() ? "°F" : "°C", selected == null ? "NOW" : "HIGH"));
        metricNames[0].setText(selected == null ? "HUMIDITY" : "PRECIP. CHANCE");
        metricNames[1].setText(selected == null ? "WIND" : "PEAK WIND");
        metricNames[2].setText(selected == null ? "FEELS LIKE" : "DAY LOW");
        double percent = selected != null ? selected.precipitationChance() : f == null ? -1 : f.humidity();
        metricValues[0].setText(percent >= 0 ? Math.round(percent) + "%" : "—");
        metricValues[1].setText(display.speed(selected != null ? selected.peakWind() : f == null ? Double.NaN : f.wind()));
        metricValues[2].setText(display.degrees(selected != null ? selected.low() : f == null ? Double.NaN : f.feelsLike()));
        for (int i = 0; i < getChildCount(); i++)
            if (getChildAt(i) instanceof TextView t) t.setTextColor(palette.ink());
        condition.setTextColor(palette.accentInk());
        WeatherData.Day today = f == null ? null : f.dayFor(null);
        selectedIndex = f == null ? -1 : f.days().indexOf(selected == null ? today : selected);
        for (int i = 0; i < 5; i++) {
            WeatherData.Day d = f != null && i < f.days().size() ? f.days().get(i) : null;
            days[i].setText(d == null ? "—" : d == today ? "TODAY" : DAY.format(d.date()).toUpperCase(Locale.ROOT));
            days[i].setTextColor(i == selectedIndex ? palette.accentInk() : 0xfff9f5ed);
            ranges[i].setTextColor(days[i].getCurrentTextColor());
            outlook[i] = d == null ? null : DotGlyph.icon(d.code(), true);
            ranges[i].setText(d == null ? "—" : degree(display, d.low()) + "  " + degree(display, d.high()));
            dayTargets[i].setEnabled(d != null);
            dayTargets[i].setSelected(d != null && i == selectedIndex);
            dayTargets[i].setContentDescription(d == null ? "Forecast unavailable" : days[i].getText() + ", " +
                    d.date() + ", " + WeatherData.condition(d.code(), true) + ", low " + display.degrees(d.low())
                    + ", high " + display.degrees(d.high()));
        }
        transitionPalette(target);
        invalidate();
        return target;
    }

    private void transitionPalette(WeatherPalette next) {
        float targetCircleWeight = switch (currentSky) {
            case CLEAR, NIGHT, PARTLY_DAY, PARTLY_NIGHT -> 1;
            default -> 0;
        };
        if (next.equals(targetPalette)) {
            applyColors(palette);
            return;
        }
        if (fade != null) fade.cancel();

        boolean shouldAnimate = targetPalette != null && isLaidOut()
                && android.animation.ValueAnimator.areAnimatorsEnabled();
        targetPalette = next;
        if (!shouldAnimate) {
            circleWeight = targetCircleWeight;
            applyColors(next);
            return;
        }

        WeatherPalette startingPalette = palette;
        float startingCircleWeight = circleWeight;
        fade = android.animation.ValueAnimator.ofFloat(0, 1);
        fade.setDuration(330);
        fade.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        fade.addUpdateListener(animation -> {
            float fraction = (float) animation.getAnimatedValue();
            circleWeight = startingCircleWeight
                    + (targetCircleWeight - startingCircleWeight) * fraction;
            applyColors(WeatherPalette.blend(startingPalette, next, fraction));
        });
        fade.start();
    }

    private void applyColors(WeatherPalette next) {
        palette = next;
        stage.palette(next);
        for (int i = 0; i < getChildCount(); i++) {
            if (getChildAt(i) instanceof TextView textView) {
                textView.setTextColor(next.ink());
            }
        }
        condition.setTextColor(next.accentInk());
        for (int i = 0; i < days.length; i++) {
            int color = i == selectedIndex ? next.accentInk() : 0xfff9f5ed;
            days[i].setTextColor(color);
            ranges[i].setTextColor(color);
        }
        if (onPalette != null) onPalette.accept(next);
        invalidate();
    }
    private static String degree(WeatherData.Display d, double n) {
        return Double.isFinite(n) ? d.degrees(n) : "—";
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(palette.paper());
        c.save();
        c.translate(horizontalOffset, 0);
        c.scale(scaleX, scaleY);
        int ink = palette.ink(), accent = palette.accent();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(palette.field());
        drawField(c);
        drawBrandMark(c, ink, accent);
        paint.setColor(ink);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.45f);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        float[] sliderY = {21, 29, 37};
        float[] sliderX = {359, 367, 360};
        for (int i = 0; i < sliderY.length; i++) {
            float y = sliderY[i], x = sliderX[i];
            c.drawLine(354, y, x - 3, y, paint);
            c.drawLine(x + 3, y, 372, y, paint);
            c.drawCircle(x, y, 2.5f, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ink);
        paint.setTypeface(LABEL_TYPEFACE);
        paint.setTextSize(12);
        paint.setTextAlign(Paint.Align.RIGHT);
        c.drawText(dateLabel, 382, 622, paint);
        paint.setTextAlign(Paint.Align.LEFT);
        c.save();
        c.translate(20,474);
        c.scale(1,scaleX/scaleY);
        AngularDigits.draw(c,paint,temperature,0,-114.4f,1.43f);
        c.restore();
        paint.setColor(accent);
        clipped(c, 18, 486, 253, 515, 8);
        paint.setColor(ink);
        for (int i = 0; i < 2; i++) c.drawLine(262 + i * 5, 509, 270 + i * 5, 491, paint);
        paint.setColor(ink);
        paint.setAlpha(59);
        c.drawRect(18, 535, 382, 535.7f, paint);
        for (int i = 1; i <= 2; i++) c.drawRect(12 + 124 * i, 550, 12.7f + 124 * i, 594, paint);
        metricIcons(c, ink);
        paint.setColor(ink);
        paint.setTypeface(LABEL_TYPEFACE);
        paint.setTextSize(10);
        c.drawText("5-DAY FORECAST", 18, 622, paint);
        paint.setColor(0xff212326);
        clipped(c, 16, 630, 384, 716, 9);
        paint.setColor(accent);
        if (selectedIndex >= 0) clipped(c, 17 + selectedIndex * 73, 631, 90 + selectedIndex * 73, 715, 8);
        for (int i = 0; i < 5; i++) {
            if (i > 0) {
                paint.setColor(0x4cffffff);
                c.drawRect(17 + 73 * i, 643, 17.6f + 73 * i, 704, paint);
            }
            if (outlook[i] == null) continue;
            paint.setColor(i == selectedIndex ? palette.accentInk() : 0xfff8f5eb);
            for (DotGlyph.Cell cell : outlook[i].cells) {
                paint.setAlpha(Math.round(255 * cell.tone()));
                c.drawCircle(53 + 73 * i + cell.x() * 1.67f, 675 + cell.y() * 1.58f, .67f, paint);
            }
        }
        c.restore();
    }

    private void drawBrandMark(Canvas canvas, int inkColor, int accentColor) {
        canvas.save();
        float markScale = 32f / 580.44f;
        canvas.translate(11, 10);
        canvas.scale(markScale, markScale);
        canvas.translate(-248.32f, -213.04f);
        canvas.translate(82, 82);
        canvas.scale(.84f, .84f);

        Path crescent = new Path();
        crescent.setFillType(Path.FillType.EVEN_ODD);
        crescent.addCircle(600, 440, 125, Path.Direction.CW);
        Path cutout = new Path();
        cutout.addCircle(535, 510, 88, Path.Direction.CW);
        crescent.op(cutout, Path.Op.DIFFERENCE);
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
        paint.setColor(accentColor);
        canvas.drawPath(crescent, paint);

        paint.setColor(inkColor);
        for (float y : new float[] {510, 650, 790})
            for (float x : new float[] {255, 395, 535})
                canvas.drawCircle(x, y, 57, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(48);
        paint.setStrokeCap(Paint.Cap.ROUND);
        canvas.drawLine(600, 180, 600, 250, paint);
        canvas.drawLine(415, 255, 465, 305, paint);
        canvas.drawLine(735, 305, 785, 255, paint);
        canvas.drawLine(790, 440, 860, 440, paint);
        canvas.drawLine(735, 575, 785, 625, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.restore();
    }
    android.graphics.drawable.Drawable backdrop(View host) {
        return new android.graphics.drawable.Drawable() {
            @Override
            public void draw(Canvas c) {
                c.drawColor(palette.paper());
                if (scaleX <= 0 || scaleY <= 0) return;
                c.save();
                c.translate(horizontalOffset + host.getPaddingLeft(), host.getPaddingTop() - host.getScrollY());
                c.scale(scaleX, scaleY);
                drawField(c);
                c.restore();
            }
            @Override
            public void setAlpha(int alpha) {}
            @Override
            public void setColorFilter(ColorFilter filter) {}
            @Override
            public int getOpacity() {
                return android.graphics.PixelFormat.OPAQUE;
            }
        };
    }
    private void drawField(Canvas c) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(palette.field());
        if (circleWeight>0) {
            paint.setAlpha(Math.round(255*circleWeight));
            c.drawCircle(294, 165, 245, paint);
        }
        if (circleWeight<1) {
            paint.setAlpha(Math.round(255*(1-circleWeight)));
            scratchPath.reset();
            scratchPath.moveTo(-600, -500);
            scratchPath.lineTo(1000, -500);
            scratchPath.lineTo(1000, 182);
            scratchPath.lineTo(400, 182);
            scratchPath.lineTo(0, 414);
            scratchPath.close();
            c.drawPath(scratchPath, paint);
        }
    }
    private void stroke(float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }
    private void clipped(Canvas c, float x, float y, float r, float b, float cut) {
        scratchPath.reset();
        scratchPath.moveTo(x + cut, y);
        scratchPath.lineTo(r, y);
        scratchPath.lineTo(r, b - cut);
        scratchPath.lineTo(r - cut, b);
        scratchPath.lineTo(x, b);
        scratchPath.lineTo(x, y + cut);
        scratchPath.close();
        c.drawPath(scratchPath, paint);
    }
    private void metricIcons(Canvas c, int ink) {
        paint.setColor(ink);
        stroke(1.3f);
        scratchPath.reset();
        scratchPath.moveTo(29, 549);
        scratchPath.cubicTo(30, 553, 35, 555, 34, 558);
        scratchPath.cubicTo(33, 564, 24, 563, 24, 558);
        scratchPath.cubicTo(24, 555, 27, 552, 29, 549);
        c.drawPath(scratchPath, paint);
        c.drawLine(147, 554, 160, 554, paint);
        c.drawArc(156, 550, 161, 554, 180, 240, false, paint);
        c.drawLine(149, 558, 157, 558, paint);
        c.drawLine(148, 561, 154, 561, paint);
        c.drawRoundRect(274, 549, 278, 559, 2, 2, paint);
        c.drawCircle(276, 560, 2.8f, paint);
        paint.setStyle(Paint.Style.FILL);
    }
}
