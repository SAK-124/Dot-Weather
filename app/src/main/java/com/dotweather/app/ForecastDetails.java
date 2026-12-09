package com.dotweather.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** A city-local forecast poster and an hour-by-hour timeline. */
@android.annotation.SuppressLint("ViewConstructor") // Built with navigation callbacks.
final class ForecastDetails extends ScrollView {
    private static final Typeface MONO = Typeface.create("monospace", Typeface.BOLD);
    private static final Typeface HEAVY = Typeface.create("sans-serif-black", Typeface.NORMAL);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH);
    private static final DateTimeFormatter WEEKDAY = DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH);
    private static final String[] PERIODS = {"Night", "Morning", "Afternoon", "Evening"};
    private final LinearLayout body;
    private final Runnable back, refresh;
    private WeatherPalette colors;
    private WeatherData.City city;
    private WeatherData.Forecast forecast;
    private WeatherData.Day day;
    private WeatherData.Display display;
    private String visibleDay = "";
    private int selected = -1;
    private TemperaturePlot plot;
    private LinearLayout timeline;
    java.util.function.Consumer<WeatherPalette> onPalette;
    private final TextView[] tabs = new TextView[4];

    ForecastDetails(Context context, Runnable back, Runnable refresh) {
        super(context);
        this.back = back;
        this.refresh = refresh;
        setFillViewport(true);
        setVerticalScrollBarEnabled(false);
        body = column();
        body.setPadding(dp(18), dp(5), dp(18), dp(24));
        addView(body);
    }

    void update(WeatherData.City city, WeatherData.Forecast forecast, WeatherData.Day day,
            WeatherData.Display display, WeatherPalette colors) {
        String key = city.id() + "/" + (day == null ? "" : day.date());
        boolean changedDay = !key.equals(visibleDay);
        visibleDay = key;
        this.city = city;
        this.forecast = forecast;
        this.day = day;
        this.display = display;
        this.colors = colors;
        int scroll = changedDay ? 0 : getScrollY();
        if (day == null) {
            setBackgroundColor(colors.paper());
            body.removeAllViews();
            addNavigation(city, forecast);
            body.addView(label("Day forecast", 32, colors.ink()), full(68));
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
        if (!hours.isEmpty())
            colors = paletteFor(hours.get(selected));
        setBackgroundColor(colors.paper());
        body.removeAllViews();
        addNavigation(city, forecast);
        if (onPalette != null) onPalette.accept(colors);
        WeatherData.Hour selectedHour = hours.isEmpty() ? null : hours.get(selected);
        LinearLayout hero = row();
        body.addView(hero, full(107));
        LinearLayout title = column();
        title.setGravity(Gravity.CENTER_VERTICAL);
        hero.addView(title, weight(1));
        TextView date = label(
                DATE.format(day.date()).toUpperCase(Locale.ROOT) + "  /  DAY FORECAST", 11, colors.ink());
        title.addView(date, full(20));
        TextView weekday = label(WEEKDAY.format(day.date()), 37, colors.ink());
        weekday.setTypeface(HEAVY);
        title.addView(weekday, full(44));
        TextView condition = label(
                selectedHour == null
                        ? ""
                        : WeatherData.condition(selectedHour.code(), selectedHour.daylight())
                                .toUpperCase(Locale.ROOT),
                11,
                colors.accentInk());
        condition.setPadding(dp(7), 0, dp(7), 0);
        condition.setBackgroundColor(colors.accent());
        title.addView(condition, new LinearLayout.LayoutParams(-2, dp(20)));
        if (selectedHour != null)
            hero.addView(new ForecastArt(getContext(), selectedHour.code(), selectedHour.daylight(), true),
                    new LinearLayout.LayoutParams(dp(140), dp(85)));
        plot = new TemperaturePlot(getContext(), day, display, colors, this::chooseHour);
        body.addView(plot, full(206));
        plot.select(selected);

        LinearLayout sun = row();
        body.addView(sun, full(63));
        fact(sun, "SUNRISE", day.sunrise() == null ? "—" : CLOCK.format(day.sunrise()));
        sun.addView(new SunArc(getContext()), weight(1));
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
        TextView heading = label("Hourly outlook", 24, colors.ink());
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
            TextView tab = label(PERIODS[i], 12, 0xfff8f4e9);
            tab.setGravity(Gravity.CENTER);
            tab.setOnClickListener(v -> selectPeriod(period));
            rail.addView(tab, weight(1));
            tabs[i] = tab;
        }
        timeline = column();
        body.addView(timeline);
        select(selected);
        scrollTo(0, scroll);
    }

    int selectedHour() {
        return selected;
    }

    void restoreHour(int index) {
        if (day != null && index >= 0 && index < day.hours().size())
            select(index);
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
        if (index != selected) TouchFeedback.tick(this);
        select(index);
    }

    private void select(int index) {
        if (index < 0 || day == null || index >= day.hours().size())
            return;
        boolean changedHour = selected != index;
        selected = index;
        WeatherPalette next = paletteFor(day.hours().get(index));
        if (changedHour || !next.equals(colors)) {
            update(city, forecast, day, display, next);
            return;
        }
        if (onPalette != null) onPalette.accept(next);
        plot.select(index);
        int period = day.hours().get(index).time().getHour() / 6;
        for (int i = 0; i < 4; i++) {
            boolean active = i == period;
            tabs[i].setSelected(active);
            tabs[i].setTextColor(active ? colors.accentInk() : 0xfffaf5ed);
            tabs[i].setBackground(active ? surface(colors.accent(), 7) : null);
        }
        timeline.removeAllViews();
        for (int i = 0; i < day.hours().size(); i++) {
            WeatherData.Hour hour = day.hours().get(i);
            if (hour.time().getHour() / 6 == period)
                addHour(i, hour);
        }
    }

    private WeatherPalette paletteFor(WeatherData.Hour hour) {
        return WeatherPalette.of(DotGlyph.icon(hour.code(), hour.daylight()));
    }

    private void addNavigation(WeatherData.City city, WeatherData.Forecast forecast) {
        LinearLayout nav = row();
        body.addView(nav, full(46));
        TextView exit = label("←  OVERVIEW", 12, colors.ink());
        exit.setOnClickListener(v -> back.run());
        nav.addView(exit, weight(1));
        TextView location = label(
                forecast != null && forecast.fetchedAt() == 0
                        ? "EXPLORER MODE"
                        : city.name().toUpperCase(Locale.ROOT),
                14,
                colors.ink());
        location.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        nav.addView(location, weight(1));
        rule(body);
    }

    private void addHour(int index, WeatherData.Hour hour) {
        boolean active = index == selected;
        LinearLayout line = row();
        line.setPadding(dp(4), 0, dp(5), 0);
        timeline.addView(line, full(66));
        TextView time = label(CLOCK.format(hour.time()), 13, active ? colors.accentInk() : colors.ink());
        time.setGravity(Gravity.CENTER);
        if (active)
            time.setBackground(surface(colors.accent(), 5));
        line.addView(time, new LinearLayout.LayoutParams(dp(47), dp(28)));
        LinearLayout.LayoutParams iconSize = new LinearLayout.LayoutParams(dp(40), dp(40));
        iconSize.setMargins(dp(6), 0, dp(8), 0);
        line.addView(new ForecastArt(getContext(), hour.code(), hour.daylight(), false), iconSize);
        LinearLayout description = column();
        description.setGravity(Gravity.CENTER_VERTICAL);
        String sky = WeatherData.condition(hour.code(), hour.daylight());
        TextView condition = label(sky, 15, colors.ink());
        condition.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        description.addView(condition, full(23));
        String precip = number(hour.precipitationChance(), "%");
        String wind = display.speed(hour.wind());
        description.addView(label(precip + " precip  ·  " + wind, 10, colors.ink()), full(18));
        line.addView(description, weight(1));
        String degrees = display.degrees(hour.temperature());
        line.addView(new HourDegrees(getContext(), degrees), new LinearLayout.LayoutParams(dp(53), dp(31)));
        line.setOnClickListener(v -> chooseHour(index));
        line.setSelected(active);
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
                        Math.floorMod(java.time.Duration.between(day.sunrise(), day.sunset()).toMinutes(), 1440);
                ink.setColor(colors.ink());
                ink.setTypeface(MONO);
                ink.setTextSize(dp(10));
                ink.setTextAlign(Paint.Align.CENTER);
                canvas.drawText((minutes / 60) + "h " + (minutes % 60) + "m", width * .5f, height * .85f, ink);
            }
        }
    }

    private void unavailable() {
        body.addView(label("Hourly forecast unavailable", 16, colors.ink()), full(48));
        TextView retry = label("↻  REFRESH FORECAST", 13, colors.accentInk());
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
        divider.setBackgroundColor((colors.ink() & 0xffffff) | 0x36000000);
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
        TextView caption = label(name, 9, colors.ink()), reading = label(value, 16, colors.ink());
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
    private TextView label(String text, float size, int color) {
        TextView v = new TextView(getContext());
        v.setTypeface(MONO);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setIncludeFontPadding(false);
        v.setText(text);
        return v;
    }
    private void rule(LinearLayout parent) {
        View line = new View(getContext());
        line.setBackgroundColor((colors.ink() & 0xffffff) | 0x34000000);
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
