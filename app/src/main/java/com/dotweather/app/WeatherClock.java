package com.dotweather.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.Build;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.View;
import android.widget.RemoteViews;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class WeatherClock extends AppWidgetProvider {
    static final Class<?>[] TYPES = {WeatherClock.class, TileClock.class};
    private static final String TICK = "com.dotweather.app.CLOCK_MINUTE";
    private static final Map<Integer, ClockState> faces = new HashMap<>();
    private record ClockState(ClockFace face, float density, WeatherPalette palette, String zone, boolean angular, int layout) {
    }
    private record Moment(String time, String period) {
        static Moment now(Context c, String zone) {
            ZonedDateTime local = ZonedDateTime.now(ZoneId.of(zone));
            boolean full = DateFormat.is24HourFormat(c);
            return new Moment(local.format(DateTimeFormatter.ofPattern(full ? "HH:mm" : "h:mm", Locale.ROOT)),
                    full                           ? ""
                            : local.getHour() < 12 ? "AM"
                                                   : "PM");
        }
    }
    static int[] ids(Context c, Class<?> type) {
        return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c, type));
    }
    static boolean canTick(Context c) {
        return Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }
    @Override
    public void onReceive(Context c, Intent i) {
        if (WeatherWidget.TAP_DISPLAY.equals(i.getAction())) {
            int id = i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            if (!WeatherWidget.isActive(c, id)) return;
            WeatherWidget.tapped(c, id, true, goAsync()::finish);
        } else if (TICK.equals(i.getAction())) {
            for (Class<?> type : TYPES)
                for (int id : ids(c, type)) {
                    ClockState state = faces.get(id);
                    if (state != null && state.angular && canTick(c)) {
                        RemoteViews partial = new RemoteViews(c.getPackageName(), state.layout);
                        clockOverlay(c, partial, state);
                        AppWidgetManager.getInstance(c).partiallyUpdateAppWidget(id, partial);
                    } else
                        render(c, id, type == TileClock.class);
                }
            schedule(c);
        } else if (AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED.equals(i.getAction())) {
            updateAll(c, false);
        } else
            super.onReceive(c, i);
    }
    private static void schedule(Context c) {
        AlarmManager alarm = c.getSystemService(AlarmManager.class);
        PendingIntent next = PendingIntent.getBroadcast(c, 19, new Intent(c, WeatherClock.class).setAction(TICK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        WeatherData data = new WeatherData(c);
        boolean angular = false;
        for (Class<?> type : TYPES)
            for (int id : ids(c, type)) angular |= data.angularClock(id);
        if (!angular || !canTick(c)) {
            alarm.cancel(next);
            return;
        }
        // Non-wakeup: the two faces share one tick and sleeping devices stay asleep.
        try {
            alarm.setExact(AlarmManager.RTC, (System.currentTimeMillis() / 60000 + 1) * 60000 + 30, next);
        } catch (SecurityException revoked) {
            // The user can revoke exact-alarm access after the capability check.
            alarm.cancel(next);
        }
    }
    @Override
    public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        for (int id : ids) {
            render(c, id, this instanceof TileClock);
            WidgetWeatherJob.request(c, id, false);
        }
        schedule(c);
        WeatherWidget.scheduleDaylight(c);
    }
    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle options) {
        render(c, id, this instanceof TileClock);
        schedule(c);
    }
    @Override
    public void onRestored(Context c, int[] oldIds, int[] newIds) {
        new WeatherData(c).restoreWidgetCities(oldIds, newIds);
    }
    @Override
    public void onDeleted(Context c, int[] ids) {
        WeatherData d = new WeatherData(c);
        for (int id : ids) {
            faces.remove(id);
            WeatherWidget.forget(id);
            d.deleteWidget(id);
            WidgetWeatherJob.cancel(c, id);
        }
        schedule(c);
        WeatherWidget.scheduleDaylight(c);
    }
    static void updateAll(Context c, boolean fetch) {
        for (Class<?> type : TYPES)
            for (int id : ids(c, type)) {
                render(c, id, type == TileClock.class);
                if (fetch)
                    WidgetWeatherJob.request(c, id, false);
            }
        schedule(c);
    }
    static WeatherPalette palette(WeatherData d, int id, DotGlyph.Icon sky, boolean sculpt) {
        return palette(d.autoClockColors(id, sculpt), sky, d.clockColor(id, sculpt, WeatherData.ClockInk.PAPER),
                d.clockColor(id, sculpt, WeatherData.ClockInk.ACCENT), d.clockColor(id, sculpt, WeatherData.ClockInk.INK),
                d.clockColor(id, sculpt, WeatherData.ClockInk.LIGHT));
    }

    static WeatherPalette palette(boolean auto, DotGlyph.Icon sky, int paper, int accent, int ink, int light) {
        if (auto) return WeatherPalette.of(sky);
        int accentInk = Color.luminance(accent) > .24f ? 0xff19191d : 0xfffffbef;
        return new WeatherPalette(paper, WeatherPalette.mix(paper, light, .24f), ink, accent, accentInk, light,
                Color.luminance(paper) < .3f);
    }

    static DotGlyph.Icon sky(WeatherData.Forecast forecast) {
        return forecast == null ? DotGlyph.Icon.LOADING : DotGlyph.icon(forecast.code(), forecast.day());
    }
    private record Report(DotGlyph.Icon icon, String city, String temperature, String condition, String humid,
            String wind, String zone) {
        static Report from(WeatherData.City city, WeatherData.Reading r, WeatherData data, int widgetId) {
            WeatherData.Display d = widgetId > 0 ? data.display(widgetId) : data.display();
            WeatherData.Forecast f = r.forecast();
            return new Report(sky(f), city.name(),
                    f == null ? "—" : d.degrees(f.temperature()),
                    f == null ? "Unavailable" : data.explorerMode() ? data.preview().name() : WeatherData.condition(f.code(), f.day()),
                    f == null || f.humidity() < 0 ? "—" : f.humidity() + "%", f == null ? "—" : d.speed(f.wind()),
                    f == null ? ZoneId.systemDefault().getId() : f.zone().getId());
        }
    }
    static Bitmap preview(Context c, int widgetId, boolean sculpt, WeatherData.Reading reading, WeatherData.City city,
                          WeatherPalette colors, boolean metrics, boolean angular) {
        Report r = Report.from(city, reading, new WeatherData(c), widgetId);
        ClockFace face = new ClockFace(600, sculpt ? 425 : 276, sculpt);
        Moment m = Moment.now(c, r.zone);
        Bitmap preview = face.print(1.4f, colors, r.icon, r.city, r.temperature, r.condition, r.humid, r.wind,
                m.time, m.period, angular, metrics);
        if (!angular)
            face.systemClock(preview, m.time, m.period, colors);
        return preview;
    }
    private static void render(Context c, int id, boolean sculpt) {
        WeatherData d = new WeatherData(c);
        d.initializeWidget(id, sculpt ? WidgetStyle.SCULPT : WidgetStyle.PANEL);
        WeatherData.City city = d.clockCity(id);
        d.setWidgetCity(id, city);
        WeatherWidget.render(c, id, true);
    }

    static boolean draw(Context c, int id, GlyphPlayback motion, boolean changing) {
        return draw(c, id, motion, changing, true);
    }

    private static boolean draw(Context c, int id, GlyphPlayback motion, boolean changing, boolean animate) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(c);
        AppWidgetProviderInfo provider = mgr.getAppWidgetInfo(id);
        if (provider == null) return false;
        WeatherData d = new WeatherData(c);
        WeatherData.City city = d.clockCity(id);
        boolean sculpt = provider.provider.getClassName().equals(TileClock.class.getName());
        Report r = Report.from(city, d.presented(d.reading(city)), d, id);
        WeatherPalette tint = palette(d, id, r.icon, sculpt);
        Bundle o = mgr.getAppWidgetOptions(id);
        boolean landsc = c.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        int w = o.getInt(
                landsc ? AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH : AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        int h = o.getInt(landsc ? AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
                                : AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        ClockFace bounds = new ClockFace(w > 0 ? w : 300, h > 0 ? h : (sculpt ? 212 : 138), sculpt);
        float designHeight = sculpt ? 425 : 276;
        ClockFace face = new ClockFace(600 * bounds.scale, designHeight * bounds.scale, sculpt);
        float density = c.getResources().getDisplayMetrics().density;
        boolean custom = d.angularClock(id) && canTick(c);
        boolean loop = animate && motion.scattering && !changing;
        changing &= animate;
        double pixelBudget = WeatherWidget.bitmapBudget(c);
        double area = (double) face.w * face.h;
        // Reserve part of the same budget for the clock overlay and the face.
        float bitmapDensity = Math.min(density, (float) Math.sqrt(pixelBudget / (2 * area)));
        float plateDensity = Math.min(bitmapDensity, 1100 / Math.max(face.w, face.h));
        int layout = loop ? R.layout.weather_clock_wait : changing ? R.layout.weather_clock_shift : R.layout.weather_clock;
        ClockState state = new ClockState(face, plateDensity, tint, r.zone, custom, layout);
        RemoteViews v = new RemoteViews(c.getPackageName(), layout);
        Bitmap plate = face.print(plateDensity, tint, changing || loop ? null : r.icon,
                r.city, r.temperature, r.condition, r.humid, r.wind, "", "", false, d.clockMetrics(id, sculpt));
        // Give the drawable a large intrinsic size. The host measures it down to its actual
        // bounds, and the text rows and clock overlay use that same measured rectangle.
        plate.setDensity(Math.max(1, Math.round(plateDensity * 40)));
        v.setImageViewBitmap(R.id.clock_print, plate);
        if (changing || loop) {
            // Frames and plate share one normalized full-face transform, even when a
            // launcher lays out the widget at a different size from its reported options.
            v.setViewPadding(R.id.widget_frames, 0, 0, 0, 0);
            double platePixels = (double) Math.max(1, Math.round(face.w * plateDensity))
                    * Math.max(1, Math.round(face.h * plateDensity));
            double remaining = Math.max(0, pixelBudget - platePixels * (custom ? 1.25 : 1));
            float frameDensity = Math.min(plateDensity,
                    (float) Math.sqrt(remaining / (WeatherWidget.FRAME_IDS.length * area)));
            for (int i = 0; i < WeatherWidget.FRAME_IDS.length; i++) {
                long offset = loop ? GlyphPlayback.CHANGE_MS + GlyphPlayback.LOOP_MS * i / WeatherWidget.FRAME_IDS.length
                        : GlyphPlayback.CHANGE_MS * i / (WeatherWidget.FRAME_IDS.length - 1);
                Bitmap layer = face.glyphLayer(frameDensity, motion.icon, motion.at(motion.started + offset), tint);
                v.setImageViewBitmap(WeatherWidget.FRAME_IDS[i], layer);
                if (!loop && i == WeatherWidget.FRAME_IDS.length - 1)
                    for (int hold : WeatherWidget.HOLD_IDS) v.setImageViewBitmap(hold, layer);
            }
            v.setDisplayedChild(R.id.widget_frames, 0);
        }
        v.setViewVisibility(R.id.clock_text_sculpt, !custom && sculpt ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.clock_text_panel, !custom && !sculpt ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.clock_ink, custom ? View.VISIBLE : View.GONE);
        if (custom) {
            clockOverlay(c, v, state);
        } else {
            int timeView = sculpt ? R.id.clock_time_sculpt : R.id.clock_time_panel;
            v.setTextColor(timeView, tint.ink());
            v.setString(timeView, "setTimeZone", r.zone);
        }
        Intent open = new Intent(c, MainActivity.class)
                              .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                              .putExtra(WeatherWidget.OPEN_CITY, city.id());
        v.setOnClickPendingIntent(R.id.clock_panel,
                PendingIntent.getActivity(
                        c, id, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        v.setContentDescription(R.id.clock_print,
                r.city + ", " + r.condition + ", " + r.temperature + ", humidity " + r.humid + ", wind " + r.wind);
        // Align the artwork hit area to the same fitted design coordinates as the printed glyph.
        int artLeft = sculpt ? 242 : 13, artRight = sculpt ? 588 : 313;
        int artTop = sculpt ? 12 : 14, artBottom = sculpt ? 317 : 257;
        v.setViewPadding(R.id.clock_hit_bounds,
                Math.round((bounds.x0 + artLeft * bounds.scale) * density),
                Math.round((bounds.y0 + artTop * bounds.scale) * density),
                Math.round((bounds.w - bounds.x0 - artRight * bounds.scale) * density),
                Math.round((bounds.h - bounds.y0 - artBottom * bounds.scale) * density));
        WeatherWidget.bindArtTap(c, v, R.id.clock_art_tap, id, sculpt ? TileClock.class : WeatherClock.class, city, d);
        try {
            mgr.updateAppWidget(id, v);
            faces.put(id, state);
            return true;
        } catch (IllegalArgumentException rejected) {
            if (changing || loop) return draw(c, id, motion, false, false);
            faces.remove(id);
            Log.w("DotWeatherWidget", "Clock widget update rejected for " + id, rejected);
            return false;
        }
    }
    private static void clockOverlay(Context c, RemoteViews views, ClockState state) {
        ClockFace f = state.face;
        float d = Math.min(state.density, 1100 / Math.max(f.w, f.h));
        Bitmap bmp = Bitmap.createBitmap(
                Math.max(1, Math.round(f.w * d)), Math.max(1, Math.round(f.h * d)), Bitmap.Config.ALPHA_8);
        bmp.setDensity(Bitmap.DENSITY_NONE);
        Canvas cv = new Canvas(bmp);
        cv.scale(bmp.getWidth() / f.w, bmp.getHeight() / f.h);
        cv.translate(f.x0, f.y0);
        cv.scale(f.scale, f.scale);
        Moment m = Moment.now(c, state.zone);
        f.clock(cv, m.time, m.period, state.palette);
        views.setImageViewBitmap(R.id.clock_ink, bmp);
        views.setInt(R.id.clock_ink, "setColorFilter", state.palette.ink());
        views.setContentDescription(R.id.clock_ink, m.time + " " + m.period);
    }
}
