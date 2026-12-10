package com.dotweather.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

/** A city-local forecast poster and an hour-by-hour timeline. */
@android.annotation.SuppressLint("ViewConstructor") // Built with navigation callbacks.
final class ForecastDetails extends ScrollView {
    private interface PaletteTarget {
        void apply(WeatherPalette palette);
    }

    private static final Typeface MONO = Typeface.create("monospace", Typeface.BOLD);
    private static final Typeface HEAVY = Typeface.create("sans-serif-black", Typeface.NORMAL);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH);
    private static final DateTimeFormatter WEEKDAY = DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH);
    private static final String[] PERIODS = {"Night", "Morning", "Afternoon", "Evening"};
    private final LinearLayout body;
    private final Runnable refresh;
    private WeatherPalette colors;
    private WeatherPalette targetPalette;
    private ValueAnimator paletteAnimator;
    private WeatherData.City city;
    private WeatherData.Forecast forecast;
    private WeatherData.Day day;
    private WeatherData.Display display;
    private String visibleDay = "";
    private int selected = -1;
    private TemperaturePlot plot;
    private TextView heroCondition;
    private ForecastArt heroArt;
    private LinearLayout timeline;
    private int renderedPeriod = -1;
    Consumer<WeatherPalette> onPalette;
    private final TextView[] tabs = new TextView[4];

    WeatherPalette currentPalette() { return colors; }

    ForecastDetails(Context context, Runnable refresh) {
        super(context);
        this.refresh = refresh;
        setFillViewport(true);
        setVerticalScrollBarEnabled(false);
        body = column();
        body.setPadding(dp(18), dp(5), dp(18), dp(24));
        addView(body);
    }

    void update(WeatherData.City city, WeatherData.Forecast forecast, WeatherData.Day day,
            WeatherData.Display display, WeatherPalette basePalette) {
        if (city.equals(this.city) && Objects.equals(forecast, this.forecast)
                && Objects.equals(day, this.day) && display.equals(this.display)) return;
        String key = city.id() + "/" + (day == null ? "" : day.date());
        boolean changedDay = !key.equals(visibleDay);
        visibleDay = key;
        this.city = city;
        this.forecast = forecast;
        this.day = day;
        this.display = display;
        if (paletteAnimator != null) paletteAnimator.cancel();
        int scroll = changedDay ? 0 : getScrollY();
        body.removeAllViews();
        if (day == null) {
            selected = -1;
            targetPalette = basePalette;
            applyPalette(basePalette);
            addLocation(city, forecast);
            body.addView(label("Day forecast", 32, WeatherPalette::ink), full(68));
            unavailable();
            return;
        }
        List<WeatherData.Hour> hours = day.hours();
        if (changedDay || selected < 0 || selected >= hours.size()) {
            LocalDateTime now = LocalDateTime.now(forecast.zone());
            int target = day.date().equals(now.toLocalDate()) ? now.getHour() : 12;
            selected = -1;
            for (int i = 0; i < hours.size(); i++) {
                if (selected < 0
                        || Math.abs(hours.get(i).time().getHour() - target)
                                < Math.abs(hours.get(selected).time().getHour() - target))
                    selected = i;
            }
        }
        WeatherData.Hour selectedHour = selected < 0 ? null : hours.get(selected);
        targetPalette = selectedHour == null ? basePalette : paletteFor(selectedHour);
        applyPalette(targetPalette);
        addLocation(city, forecast);
        LinearLayout hero = row();
        body.addView(hero, full(107));
        LinearLayout title = column();
        title.setGravity(Gravity.CENTER_VERTICAL);
        hero.addView(title, weight(1));
        TextView date = label(
                DATE.format(day.date()).toUpperCase(Locale.ROOT) + "  /  DAY FORECAST", 11, WeatherPalette::ink);
        title.addView(date, full(20));
        TextView weekday = label(WEEKDAY.format(day.date()), 37, WeatherPalette::ink);
        weekday.setTypeface(HEAVY);
        title.addView(weekday, full(44));
        if (selectedHour != null) {
            TextView condition = label("", 11, WeatherPalette::accentInk);
            condition.setPadding(dp(7), 0, dp(7), 0);
            GradientDrawable conditionBackground = surface(colors.accent(), 0);
            condition.setBackground(conditionBackground);
            bindPalette(condition, palette -> {
                condition.setTextColor(palette.accentInk());
                conditionBackground.setColor(palette.accent());
            });
            title.addView(condition, new LinearLayout.LayoutParams(-2, dp(20)));
            heroCondition = condition;
            heroArt = new ForecastArt(getContext(), selectedHour.code(), selectedHour.daylight(), true);
            bindPalette(heroArt, heroArt::setPalette);
            hero.addView(heroArt, new LinearLayout.LayoutParams(dp(140), dp(85)));
        }
        plot = new TemperaturePlot(getContext(), day, display, colors, this::chooseHour);
        bindPalette(plot, plot::setPalette);
        body.addView(plot, full(206));
        plot.select(selected);

        LinearLayout sun = row();
        body.addView(sun, full(63));
        fact(sun, "SUNRISE", day.sunrise() == null ? "—" : CLOCK.format(day.sunrise()));
        SunArc arc = new SunArc(getContext());
        bindPalette(arc, palette -> arc.invalidate());
        sun.addView(arc, weight(1));
        fact(sun, "SUNSET", day.sunset() == null ? "—" : CLOCK.format(day.sunset()), true);
        rule(body);
        String total = Double.isFinite(day.precipitation())
                ? String.format(
                        Locale.ROOT,
                        display.fahrenheit() ? "%.2f in" : "%.1f mm",
                        display.fahrenheit() ? day.precipitation() / 25.4 : day.precipitation())
                : "—";
        factPair("PRECIP. CHANCE", number(day.precipitationChance(), "%"), "PRECIP. TOTAL", total);
        factPair("PEAK WIND", display.speed(day.peakWind()), "PEAK GUST", display.speed(day.gust()));
        String[] compass = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        String direction = Double.isFinite(day.direction())
                ? compass[Math.floorMod((int) Math.round(day.direction() / 45), 8)]
                        + "  " + Math.round(day.direction()) + "°"
                : "—";
        factPair("WIND FROM", direction, "PEAK UV", number(day.uv(), ""));

        LinearLayout hourly = row();
        body.addView(hourly, full(54));
        TextView heading = label("Hourly outlook", 24, WeatherPalette::ink);
        heading.setTypeface(HEAVY);
        hourly.addView(heading, weight(1));
        if (hours.isEmpty()) {
            unavailable();
            return;
        }
        LinearLayout rail = row();
        rail.setPadding(dp(3), dp(3), dp(3), dp(3));
        rail.setBackground(surface(0xff25262b, 9));
        body.addView(rail, full(44));
        for (int i = 0; i < 4; i++) {
            final int period = i;
            TextView tab = label(PERIODS[i], 12, palette -> 0xfff8f4e9);
            GradientDrawable selection = surface(colors.accent(), 7);
            bindPalette(tab, palette -> {
                selection.setColor(palette.accent());
                tab.setTextColor(tab.isSelected() ? palette.accentInk() : 0xfffaf5ed);
                if (tab.isSelected() != (tab.getBackground() != null)) {
                    tab.setBackground(tab.isSelected() ? selection : null);
                }
            });
            tab.setGravity(Gravity.CENTER);
            tab.setOnClickListener(v -> selectPeriod(period));
            rail.addView(tab, weight(1));
            tabs[i] = tab;
        }
        timeline = column();
        renderedPeriod = -1;
        body.addView(timeline);
        select(selected, false);
        scrollTo(0, scroll);
    }

    int selectedHour() {
        return selected;
    }

    void restoreHour(int index) {
        if (day != null && index >= 0 && index < day.hours().size())
            select(index, false);
    }

    private void selectPeriod(int period) {
        for (int i = 0; i < day.hours().size(); i++) {
            if (day.hours().get(i).time().getHour() / 6 == period) {
                chooseHour(i);
                return;
            }
        }
    }

    private void chooseHour(int index) {
        if (index == selected) return;
        TouchFeedback.tick(this);
        select(index, true);
    }

    private void select(int index, boolean animate) {
        if (index < 0 || day == null || index >= day.hours().size()) return;
        selected = index;
        WeatherData.Hour hour = day.hours().get(index);
        heroCondition.setText(WeatherData.condition(hour.code(), hour.daylight()).toUpperCase(Locale.ROOT));
        heroArt.setCondition(hour.code(), hour.daylight());
        plot.select(index);
        int period = hour.time().getHour() / 6;
        for (int i = 0; i < tabs.length; i++) tabs[i].setSelected(i == period);
        if (renderedPeriod != period) {
            renderedPeriod = period;
            timeline.removeAllViews();
            for (int i = 0; i < day.hours().size(); i++) {
                WeatherData.Hour entry = day.hours().get(i);
                if (entry.time().getHour() / 6 == period) addHour(i, entry);
            }
        }
        applyPalette(colors);
        transitionPalette(paletteFor(hour), animate);
    }

    private void transitionPalette(WeatherPalette next, boolean animate) {
        if (animate && next.equals(targetPalette)) return;
        if (paletteAnimator != null) paletteAnimator.cancel();
        targetPalette = next;
        if (!animate || next.equals(colors) || !isLaidOut() || !ValueAnimator.areAnimatorsEnabled()) {
            applyPalette(next);
            return;
        }
        WeatherPalette start = colors;
        paletteAnimator = ValueAnimator.ofFloat(0, 1);
        paletteAnimator.setDuration(160);
        paletteAnimator.setInterpolator(new DecelerateInterpolator());
        paletteAnimator.addUpdateListener(frame ->
                applyPalette(WeatherPalette.blend(start, next, (float) frame.getAnimatedValue())));
        paletteAnimator.start();
    }

    private void applyPalette(WeatherPalette palette) {
        colors = palette;
        setBackgroundColor(palette.paper());
        recolor(body);
        if (onPalette != null) onPalette.accept(palette);
    }

    private void bindPalette(View view, PaletteTarget paint) {
        view.setTag(paint);
        paint.apply(colors);
    }

    private void recolor(View view) {
        if (view.getTag() instanceof PaletteTarget paint) paint.apply(colors);
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) recolor(group.getChildAt(i));
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (paletteAnimator != null) paletteAnimator.cancel();
        if (targetPalette != null) applyPalette(targetPalette);
        super.onDetachedFromWindow();
    }

    private WeatherPalette paletteFor(WeatherData.Hour hour) {
        return WeatherPalette.of(DotGlyph.icon(hour.code(), hour.daylight()));
    }

    private void addLocation(WeatherData.City city, WeatherData.Forecast forecast) {
        TextView location = label(
                forecast != null && forecast.fetchedAt() == 0
                        ? "EXPLORER MODE"
                        : city.name().toUpperCase(Locale.ROOT),
                14,
                WeatherPalette::ink);
        location.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        body.addView(location, full(46));
        rule(body);
    }

    private void addHour(int index, WeatherData.Hour hour) {
        LinearLayout line = row();
        bindPalette(line, palette -> line.setSelected(index == selected));
        line.setPadding(dp(4), 0, dp(5), 0);
        timeline.addView(line, full(66));
        TextView time = label(CLOCK.format(hour.time()), 13, WeatherPalette::ink);
        time.setGravity(Gravity.CENTER);
        GradientDrawable selection = surface(colors.accent(), 5);
        bindPalette(time, palette -> {
            boolean active = index == selected;
            time.setTextColor(active ? palette.accentInk() : palette.ink());
            selection.setColor(palette.accent());
            if (active != (time.getBackground() != null)) time.setBackground(active ? selection : null);
        });
        line.addView(time, new LinearLayout.LayoutParams(dp(47), dp(28)));
        LinearLayout.LayoutParams iconSize = new LinearLayout.LayoutParams(dp(40), dp(40));
        iconSize.setMargins(dp(6), 0, dp(8), 0);
        line.addView(new ForecastArt(getContext(), hour.code(), hour.daylight(), false), iconSize);
        LinearLayout description = column();
        description.setGravity(Gravity.CENTER_VERTICAL);
        String sky = WeatherData.condition(hour.code(), hour.daylight());
        TextView condition = label(sky, 15, WeatherPalette::ink);
        condition.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        description.addView(condition, full(23));
        String precip = number(hour.precipitationChance(), "%");
        String wind = display.speed(hour.wind());
        description.addView(label(precip + " precip  ·  " + wind, 10, WeatherPalette::ink), full(18));
        line.addView(description, weight(1));
        String degrees = display.degrees(hour.temperature());
        HourDegrees readout = new HourDegrees(getContext(), degrees);
        bindPalette(readout, palette -> readout.invalidate());
        line.addView(readout, new LinearLayout.LayoutParams(dp(53), dp(31)));
        line.setOnClickListener(v -> chooseHour(index));
        line.setContentDescription(CLOCK.format(hour.time()) + ", " + sky + ", " + degrees
                + ", precipitation chance " + precip + ", wind " + wind);
        rule(timeline);
    }

    private final class HourDegrees extends View {
        private final String displayValue;
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        HourDegrees(Context context, String displayValue) {
            super(context);
            this.displayValue = displayValue;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override
        protected void onDraw(Canvas canvas) {
            float glyphWidth = displayValue.length() > 0 ? (displayValue.length() - 1) * 62 + 26 : 0;
            float scale = Math.min(dp(20) / 80f, (getWidth() - dp(2)) / Math.max(1, glyphWidth));
            ink.setColor(colors.ink());
            AngularDigits.draw(
                    canvas,
                    ink,
                    displayValue,
                    getWidth() - glyphWidth * scale,
                    (getHeight() - 80 * scale) / 2,
                    scale);
        }
    }

    private final class SunArc extends View {
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        SunArc(Context c) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override
        protected void onDraw(Canvas canvas) {
            float width = getWidth();
            float height = getHeight();
            float ground = height * .59f;
            float top = height * .20f;
            ink.setColor(colors.ink());
            ink.setAlpha(100);
            canvas.drawLine(0, ground, width, ground, ink);
            for (int i = 0; i <= 16; i++) {
                double angle = Math.PI * i / 16;
                float x = (float) (width * .5 - width * .43 * Math.cos(angle));
                float y = ground - (float) ((ground - top) * Math.sin(angle));
                ink.setColor(colors.ink());
                ink.setAlpha(145);
                canvas.drawCircle(x, y, dp(1), ink);
            }
            ink.setColor(colors.ink());
            canvas.drawCircle(width * .5f, top, dp(5), ink);
            ink.setColor(colors.accent());
            canvas.drawCircle(width * .5f, top, dp(3.5f), ink);
            if (day.sunrise() != null && day.sunset() != null) {
                long minutes =
                        Math.floorMod(java.time.Duration.between(day.sunrise(), day.sunset()).toMinutes(), 1440L);
                ink.setColor(colors.ink());
                ink.setTypeface(MONO);
                ink.setTextSize(dp(10));
                ink.setTextAlign(Paint.Align.CENTER);
                canvas.drawText((minutes / 60) + "h " + (minutes % 60) + "m", width * .5f, height * .85f, ink);
            }
        }
    }

    private void unavailable() {
        body.addView(label("Hourly forecast unavailable", 16, WeatherPalette::ink), full(48));
        TextView retry = label("↻  REFRESH FORECAST", 13, WeatherPalette::accentInk);
        retry.setGravity(Gravity.CENTER);
        retry.setBackgroundColor(colors.accent());
        retry.setOnClickListener(v -> refresh.run());
        body.addView(retry, full(48));
    }
    private void factPair(String firstName, String firstValue, String secondName, String secondValue) {
        LinearLayout line = row();
        body.addView(line, full(56));
        fact(line, firstName, firstValue);
        View divider = new View(getContext());
        bindPalette(divider, palette -> divider.setBackgroundColor((palette.ink() & 0xffffff) | 0x36000000));
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(dp(1), dp(33));
        gap.setMargins(dp(8), 0, dp(16), 0);
        line.addView(divider, gap);
        fact(line, secondName, secondValue);
        rule(body);
    }
    private void fact(LinearLayout row, String name, String value) {
        fact(row, name, value, false);
    }
    private void fact(LinearLayout row, String name, String value, boolean end) {
        LinearLayout box = column();
        box.setGravity(Gravity.CENTER_VERTICAL);
        TextView caption = label(name, 9, WeatherPalette::ink), reading = label(value, 16, WeatherPalette::ink);
        if (end) {
            caption.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
            reading.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        }
        box.addView(caption, full(17));
        box.addView(reading, full(24));
        row.addView(box, weight(1));
    }
    private static String number(double n, String suffix) {
        return Double.isFinite(n) ? Math.round(n) + suffix : "—";
    }
    private GradientDrawable surface(int color, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        return bg;
    }
    private TextView label(String text, float size, ToIntFunction<WeatherPalette> color) {
        TextView v = new TextView(getContext());
        v.setTypeface(MONO);
        v.setTextSize(size);
        bindPalette(v, palette -> v.setTextColor(color.applyAsInt(palette)));
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setIncludeFontPadding(false);
        v.setText(text);
        return v;
    }
    private void rule(LinearLayout parent) {
        View line = new View(getContext());
        bindPalette(line, palette -> line.setBackgroundColor((palette.ink() & 0xffffff) | 0x34000000));
        parent.addView(line, new LinearLayout.LayoutParams(-1, 1));
    }
    private LinearLayout column() {
        LinearLayout v = new LinearLayout(getContext());
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }
    private LinearLayout row() {
        LinearLayout v = new LinearLayout(getContext());
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    private int dp(float n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }
    private LinearLayout.LayoutParams full(int height) {
        return new LinearLayout.LayoutParams(-1, dp(height));
    }
    private LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, -1, w);
    }
}
