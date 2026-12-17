package com.dotweather.app;

import android.animation.ValueAnimator;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.widget.RemoteViews;

import java.util.HashMap;
import java.util.Map;

public final class WeatherWidget extends AppWidgetProvider {
    static final String OPEN_CITY = "com.dotweather.app.OPEN_CITY";
    private static final String SOLAR_CHANGE = "com.dotweather.app.SOLAR_CHANGE";
    private static final String LEGACY_PINNED = "com.dotweather.app.LEGACY_PINNED";
    static final String PICK_LOCATION = "com.dotweather.app.PICK_LOCATION";
    static final String TAP_DISPLAY = "com.dotweather.app.TAP_DISPLAY";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Map<Integer, Sequence> SEQUENCES = new HashMap<>();
    private static final Map<Integer, Bound> BOUND = new HashMap<>();
    static final int[] FRAME_IDS = {
            R.id.weather_frame_0, R.id.weather_frame_1, R.id.weather_frame_2, R.id.weather_frame_3,
            R.id.weather_frame_4, R.id.weather_frame_5, R.id.weather_frame_6, R.id.weather_frame_7,
            R.id.weather_frame_8, R.id.weather_frame_9, R.id.weather_frame_10, R.id.weather_frame_11,
            R.id.weather_frame_12, R.id.weather_frame_13, R.id.weather_frame_14, R.id.weather_frame_15,
            R.id.weather_frame_16, R.id.weather_frame_17, R.id.weather_frame_18, R.id.weather_frame_19,
            R.id.weather_frame_20, R.id.weather_frame_21, R.id.weather_frame_22, R.id.weather_frame_23
    };
    // Reuse the end mask while the launcher inflates the next phase. Never rewind at the handoff.
    static final int[] HOLD_IDS = {
            R.id.hold_0, R.id.hold_1, R.id.hold_2, R.id.hold_3,
            R.id.hold_4, R.id.hold_5, R.id.hold_6, R.id.hold_7,
            R.id.hold_8, R.id.hold_9, R.id.hold_10, R.id.hold_11
    };
    private static final class Sequence {
        GlyphPlayback motion;
        Runnable finish;
        boolean reachedSpread;
        boolean forecastReturned;

        Sequence(GlyphPlayback motion, Runnable finish) {
            this.motion = motion;
            this.finish = finish;
        }
    }
    private record Bound(Readout readout, WeatherData.Display display, int width, boolean animated,
                         boolean multipleCities, GlyphPlayback playback) {}
    private static WidgetArt artwork;
    private static WeatherData.Display lastDisplay;

    private record Readout(WeatherData.City city, WeatherData.Reading reading) {
        static Readout load(WeatherData data, int id) {
            WeatherData.City city = data.widgetCity(id);
            return new Readout(city, data.presented(data.reading(city)));
        }

        DotGlyph.Icon icon() {
            WeatherData.Forecast forecast = reading.forecast();
            return forecast == null ? DotGlyph.Icon.LOADING : DotGlyph.icon(forecast.code(), forecast.day());
        }
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        WeatherData data = new WeatherData(context);
        for (int id : ids) {
            data.setWidgetCity(id, data.widgetCity(id));
            render(context, id);
            WidgetWeatherJob.request(context, id, false);
        }
        scheduleDaylight(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        render(context, id);
    }

    @Override
    public void onRestored(Context context, int[] oldIds, int[] newIds) {
        new WeatherData(context).restoreWidgetCities(oldIds, newIds);
    }

    @Override
    public void onDeleted(Context context, int[] ids) {
        WeatherData data = new WeatherData(context);
        for (int id : ids) {
            cancelSequence(id);
            BOUND.remove(id);
            data.deleteWidget(id);
            WidgetWeatherJob.cancel(context, id);
        }
        scheduleDaylight(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (LEGACY_PINNED.equals(intent.getAction())) {
            applyPinnedFace(context, intent);
            return;
        }
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction()) || SOLAR_CHANGE.equals(intent.getAction())
                || Intent.ACTION_TIME_CHANGED.equals(intent.getAction()) || Intent.ACTION_TIMEZONE_CHANGED.equals(intent.getAction())) {
            updateAll(context, false);
            return;
        }
        if (!TAP_DISPLAY.equals(intent.getAction())) {
            super.onReceive(context, intent);
            return;
        }
        int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        if (!isActive(context, id)) return;

        tapped(context, id, false, goAsync()::finish);
    }

    static PendingIntent legacyPinCallback(Context context, WidgetStyle style) {
        Intent intent = new Intent(context, WeatherWidget.class)
                .setAction(LEGACY_PINNED)
                .setData(android.net.Uri.parse("dotweather://pin/" + style.face.name()))
                .putExtra("face", style.face.name());
        int flags = PendingIntent.FLAG_ONE_SHOT;
        if (android.os.Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
        return PendingIntent.getBroadcast(context, 0, intent, flags);
    }

    private static void applyPinnedFace(Context context, Intent intent) {
        int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        android.appwidget.AppWidgetProviderInfo info = AppWidgetManager.getInstance(context).getAppWidgetInfo(id);
        if (info == null || !info.provider.equals(new ComponentName(context, WeatherWidget.class))) return;
        String face = intent.getStringExtra("face");
        for (WidgetStyle style : WidgetStyle.legacyStyles()) {
            if (!style.face.name().equals(face)) continue;
            WeatherData data = new WeatherData(context);
            data.defaultLegacyStyle();
            data.setLegacyStyle(id, style);
            render(context, id);
            return;
        }
    }

    static void tapped(Context context, int id, boolean clock, Runnable finish) {
        WeatherData data = new WeatherData(context);
        if (clock) data.setWidgetCity(id, data.clockCity(id));
        Readout outgoing = Readout.load(data, id);
        boolean next = data.display(id).tapAction() == WeatherData.TapAction.NEXT_CITY
                && (data.explorerMode() || data.cities().size() > 1);
        if (next && data.explorerMode()) {
            data.selectPreview((data.previewIndex() + 1) % WeatherPreview.ALL.size());
        } else if (next) {
            if (clock) data.cycleClockCity(id);
            else data.setWidgetCity(id, data.nextAfter(outgoing.city()));
            scheduleDaylight(context);
        }
        Readout incoming = Readout.load(data, id);
        boolean wait = !next || incoming.reading().forecast() == null;
        if (ValueAnimator.areAnimatorsEnabled()) {
            TouchFeedback.shuffle(context, false);
            startTransition(context.getApplicationContext(), id, outgoing, incoming, true, finish);
        } else {
            TouchFeedback.widgetTick(context);
            render(context, id, clock);
            finish.run();
        }
        boolean requested = WidgetWeatherJob.request(context, id, wait);
        if (!wait || !requested) refreshReturned(context, id);
        if (next && data.explorerMode()) updateAll(context, false);
    }

    static void forget(int id) {
        cancelSequence(id);
        BOUND.remove(id);
    }

    private static boolean clock(Context c, int id) {
        android.appwidget.AppWidgetProviderInfo info = AppWidgetManager.getInstance(c).getAppWidgetInfo(id);
        return info != null && !info.provider.getClassName().equals(WeatherWidget.class.getName());
    }

    private static void cancelSequence(int id) {
        Sequence old = SEQUENCES.remove(id);
        if (old != null) old.finish.run();
    }

    private static void startTransition(Context context, int id, Readout from, Readout to,
                                        boolean refresh, Runnable finish) {
        cancelSequence(id);
        WeatherData data = new WeatherData(context);
        boolean experimental = data.display(id).experimental() && !clock(context,id);
        Bound last = BOUND.get(id);
        GlyphPlayback source = last == null ? GlyphPlayback.idle(from.icon(), experimental, clock(context,id)) : last.playback();
        GlyphPlayback motion = refresh ? source.scatter() : source.change(to.icon(), experimental);
        play(context, id, data, to, motion, finish);
    }

    private static boolean markPublished(int id, Sequence sequence, boolean loop) {
        Bound b = BOUND.get(id);
        if (b == null) {
            cancelSequence(id);
            return false;
        }
        long start = android.os.SystemClock.uptimeMillis() - (loop ? GlyphPlayback.CHANGE_MS : 0);
        sequence.motion = sequence.motion.startAt(start);
        BOUND.put(id, new Bound(b.readout(), b.display(), b.width(), b.animated(), b.multipleCities(), sequence.motion));
        return true;
    }

    private static void play(Context context, int id, WeatherData data, Readout to, GlyphPlayback motion, Runnable finish) {
        Sequence sequence = new Sequence(motion, finish);
        SEQUENCES.put(id, sequence);
        try {
            show(context, id, data, to, bitmapWidth(context, id), motion, true);
            if (!markPublished(id, sequence, false)) return;
        } catch (RuntimeException failure) {
            cancelSequence(id);
            throw failure;
        }
        MAIN.postDelayed(() -> {
            if (SEQUENCES.get(id) != sequence) return;
            if (!isActive(context, id)) {
                cancelSequence(id);
                return;
            }
            if (motion.scattering) {
                sequence.reachedSpread = true;
                if (sequence.forecastReturned) {
                    reform(context, id, sequence);
                } else {
                    // The launcher repeats this seamless phase without waking our process.
                    show(context, id, data, to, bitmapWidth(context, id), motion, false);
                    if (!markPublished(id, sequence, true)) return;
                    sequence.finish.run();
                    sequence.finish = () -> {};

                }
            } else {
                SEQUENCES.remove(id);
                try {
                    BOUND.remove(id);
                    Readout latest = Readout.load(data, id);
                    if (to.icon() != latest.icon()) startTransition(context, id, to, latest, false, () -> {});
                    else render(context, id, clock(context, id));
                } finally {
                    sequence.finish.run();
                }
            }
        }, GlyphPlayback.CHANGE_MS);
    }

    static void refreshReturned(Context context, int id) {
        Sequence sequence = SEQUENCES.get(id);
        if (sequence == null && isActive(context, id)) {
            WeatherData d = new WeatherData(context);
            if (d.widgetGlyph(id).startsWith("~") && ValueAnimator.areAnimatorsEnabled()) {
                restoreMotion(context, id, d, Readout.load(d, id), clock(context, id), true);
            }
            return;
        }
        if (sequence == null || !sequence.motion.scattering) return;
        sequence.forecastReturned = true;
        if (sequence.reachedSpread) reform(context.getApplicationContext(), id, sequence);
    }

    private static void reform(Context context, int id, Sequence sequence) {
        if (SEQUENCES.get(id) != sequence) return;
        if (!isActive(context, id)) {
            cancelSequence(id);
            return;
        }
        WeatherData data = new WeatherData(context);
        Readout latest = Readout.load(data, id);
        TouchFeedback.shuffle(context, true);
        GlyphPlayback settle = sequence.motion.reform(latest.icon(), data.display(id).experimental() && !sequence.motion.poster);
        play(context, id, data, latest, settle, sequence.finish);
    }

    static void updateAll(Context context, boolean fetchMissing) {
        WeatherClock.updateAll(context,false);
        for (int id : ids(context)) {
            render(context, id);
        }
        if (fetchMissing) requestMissingReadings(context);
        scheduleDaylight(context);
    }

    static void requestMissingReadings(Context context) {
        for (int id : ids(context)) WidgetWeatherJob.request(context, id, false);
        for (Class<?> type : WeatherClock.TYPES)
            for (int id : WeatherClock.ids(context, type)) WidgetWeatherJob.request(context, id, false);
    }

    static void scheduleDaylight(Context context) {
        android.app.AlarmManager alarm = context.getSystemService(android.app.AlarmManager.class);
        PendingIntent tick = PendingIntent.getBroadcast(context, 0, new Intent(context, WeatherWidget.class)
                .setAction(SOLAR_CHANGE), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        WeatherData data = new WeatherData(context);
        long now = System.currentTimeMillis(), next = Long.MAX_VALUE;
        java.util.Map<Long, WeatherData.Forecast> forecasts = new java.util.HashMap<>();
        for (int id : ids(context)) {
            WeatherData.City city = data.widgetCity(id);
            next = Math.min(next, nextSolarChange(data, city, now, forecasts));
        }
        for(Class<?> type:WeatherClock.TYPES) for(int id:WeatherClock.ids(context,type)) {
            WeatherData.City city = data.clockCity(id);
            next = Math.min(next, nextSolarChange(data, city, now, forecasts));
        }
        if (next == Long.MAX_VALUE) alarm.cancel(tick);
        else alarm.set(android.app.AlarmManager.RTC, next + 1000, tick);
    }

    private static long nextSolarChange(WeatherData data, WeatherData.City city, long now,
                                        java.util.Map<Long, WeatherData.Forecast> forecasts) {
        if (!forecasts.containsKey(city.id())) forecasts.put(city.id(), data.reading(city).forecast());
        WeatherData.Forecast forecast = forecasts.get(city.id());
        if (forecast == null) return Daylight.nextChange(city, now);
        WeatherData.Day today = forecast.dayFor(java.time.LocalDate.now(forecast.zone()));
        if (today == null) return Daylight.nextChange(city, now);
        WeatherData.Day tomorrow = forecast.dayFor(java.time.LocalDate.now(forecast.zone()).plusDays(1));
        return Daylight.nextChange(city, now, forecast.zone(), today.sunrise(), today.sunset(),
                tomorrow == null ? null : tomorrow.sunrise());
    }

    static boolean isActive(Context context, int id) {
        return AppWidgetManager.getInstance(context).getAppWidgetInfo(id) != null;
    }

    private static int[] ids(Context context) {
        return AppWidgetManager.getInstance(context).getAppWidgetIds(new ComponentName(context, WeatherWidget.class));
    }

    static void render(Context context, int id) {
        render(context, id, false);
    }

    // A launcher can outlive our process. Resume from the last posted glyph or pending shuffle.
    private static boolean restoreMotion(Context c, int id, WeatherData data, Readout next, boolean clock, boolean ready) {
        String saved = data.widgetGlyph(id);
        boolean pending = saved.startsWith("~");
        DotGlyph.Icon prior;
        try { prior = DotGlyph.Icon.valueOf(pending ? saved.substring(1) : saved); }
        catch (IllegalArgumentException unknown) { return false; }
        if (!pending && prior == next.icon()) return false;
        boolean experimental = data.display(id).experimental();
        GlyphPlayback source = GlyphPlayback.idle(prior, experimental && !clock, clock);
        if (pending) {
            source = source.scatter().startAt(android.os.SystemClock.uptimeMillis() - GlyphPlayback.CHANGE_MS);
            if (!ready && !data.explorerMode() && WidgetWeatherJob.pendingRefresh(c, id)) {
                Sequence waiting = new Sequence(source, () -> {});
                waiting.reachedSpread = true;
                SEQUENCES.put(id, waiting);
                show(c, id, data, next, bitmapWidth(c,id), source, false);
                return markPublished(id, waiting, true);
            }
        }
        play(c, id, data, next, pending ? source.reform(next.icon(),experimental && !clock)
                : source.change(next.icon(),experimental && !clock), () -> {});
        return true;
    }

    static void render(Context context, int id, boolean clock) {
        WeatherData data = new WeatherData(context);
        if (!clock) data.initializeLegacyWidget(id);
        Readout next = Readout.load(data, id);
        Bound previous = BOUND.get(id);
        int width = bitmapWidth(context, id);
        boolean animate = ValueAnimator.areAnimatorsEnabled();
        if (previous == null && animate && restoreMotion(context, id, data, next, clock, false)) return;
        if (data.explorerMode() && SEQUENCES.containsKey(id)) refreshReturned(context, id);
        if (previous != null && previous.playback().scattering && SEQUENCES.containsKey(id)
                && previous.readout().city().equals(next.city()) && previous.display().equals(data.display(id))
                && previous.width() == width && animate) return;
        if (previous != null && previous.readout().icon() != next.icon() && animate) {
            startTransition(context.getApplicationContext(), id, previous.readout(), next, false, () -> {});
            return;
        }
        if (previous != null && previous.width() == width && previous.animated() == animate
                && previous.display().equals(data.display(id)) && previous.multipleCities() == (data.explorerMode() || data.cities().size() > 1)
                && previous.readout().city().equals(next.city())) {
            // A forecast job can finish during a tap. The handoff reads the newest numbers at the end.
            if (SEQUENCES.containsKey(id) || (!clock && previous.readout().equals(next))) return;
        }
        cancelSequence(id);
        show(context, id, data, next, width, GlyphPlayback.idle(next.icon(), data.display(id).experimental() && !clock, clock), false);
    }

    private static int bitmapWidth(Context context, int id) {
        Bundle sizes = AppWidgetManager.getInstance(context).getAppWidgetOptions(id);
        boolean landscape = context.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        int widthDp = sizes.getInt(landscape ? AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH : AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        int heightDp = sizes.getInt(landscape ? AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT : AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        float density = context.getResources().getDisplayMetrics().density;
        float width = widthDp > 0 && heightDp > 0
                ? Math.min(widthDp, heightDp * (WidgetArt.WIDTH / (float) WidgetArt.HEIGHT)) * density - 2
                : WidgetArt.WIDTH;
        // One RGBA face plus one alpha mask per animation frame.
        double bytesPerPixel = 4 + FRAME_IDS.length;
        int memoryWidth = (int) Math.sqrt(bitmapBudget(context) * 4 * WidgetArt.WIDTH
                / (bytesPerPixel * WidgetArt.HEIGHT));
        return Math.max(1, Math.min(Math.min(memoryWidth, 1280), (int) width));
    }

    static double bitmapBudget(Context context) {
        DisplayMetrics screen = context.getResources().getDisplayMetrics();
        // RemoteViews permits 1.5 screenfuls of RGBA pixels. Leave room for rounding and bitmap stride.
        return 1.2 * screen.widthPixels * screen.heightPixels;
    }

    private static void show(Context context, int id, WeatherData data, Readout readout,
                             int width, GlyphPlayback playback, boolean changing) {
        WeatherData.Display display = data.display(id);
        boolean animate = ValueAnimator.areAnimatorsEnabled();
        if (playback.poster) {
            rememberPublished(id, data, readout, display, width, playback, animate,
                    WeatherClock.draw(context, id, playback, changing));
            return;
        }
        if (!display.equals(lastDisplay)) {
            artwork = new WidgetArt(display);
            lastDisplay = display;
        }
        WeatherData.City city = readout.city();
        WeatherData.Reading reading = readout.reading();
        WeatherData.Forecast forecast = reading.forecast();
        String temperature = forecast == null ? "—" : display.degrees(forecast.temperature());
        String condition = forecast == null
                ? (reading.failed() ? "Weather unavailable" : "Loading weather…")
                : data.explorerMode() ? data.preview().name() : WeatherData.condition(forecast.code(), forecast.day());
        boolean published = publishFace(context, id, data, city, forecast, display, width, temperature,
                condition, playback, changing, animate)
                || (animate && publishFace(context, id, data, city, forecast, display, width, temperature,
                        condition, playback, false, false));
        rememberPublished(id, data, readout, display, width, playback, animate, published);
    }

    private static void rememberPublished(int id, WeatherData data, Readout readout, WeatherData.Display display,
                                           int width, GlyphPlayback playback, boolean animate, boolean published) {
        if (!published) {
            BOUND.remove(id);
            return;
        }
        data.rememberWidgetGlyph(id, playback.icon, playback.scattering);
        BOUND.put(id, new Bound(readout, display, width, animate, data.explorerMode() || data.cities().size() > 1, playback));
    }

    private static boolean publishFace(Context context, int id, WeatherData data, WeatherData.City city,
                                       WeatherData.Forecast forecast, WeatherData.Display display, int width,
                                       String temperature, String condition, GlyphPlayback playback,
                                       boolean changing, boolean animate) {
        RemoteViews views = faceViews(context, artwork, display, width, city.name(), temperature,
                condition, playback, changing, animate);
        Intent open = new Intent(context, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(OPEN_CITY, city.id());
        views.setOnClickPendingIntent(R.id.widget_open, PendingIntent.getActivity(context, id, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        String units = display.fahrenheit() ? "Fahrenheit" : "Celsius";
        views.setContentDescription(R.id.widget_open, city.name() + ", "
                + (forecast == null ? "" : display.temperature(forecast.temperature()) + " degrees " + units + ", ")
                + condition + ". Open Dot Weather.");
        bindArtTap(context, views, R.id.widget_tap, id, WeatherWidget.class, city, data);
        try {
            AppWidgetManager.getInstance(context).updateAppWidget(id, views);
            return true;
        } catch (IllegalArgumentException rejected) {
            Log.w("DotWeatherWidget", "Weather widget update rejected for " + id, rejected);
            return false;
        }
    }
    static void bindArtTap(Context context, RemoteViews views, int target, int id, Class<?> provider,
                           WeatherData.City city, WeatherData data) {
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        boolean next = data.display(id).tapAction() == WeatherData.TapAction.NEXT_CITY;
        if (next && !data.explorerMode() && data.cities().size() == 1) {
            Intent open = new Intent(context, MainActivity.class).setAction(PICK_LOCATION)
                    .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(OPEN_CITY, city.id());
            views.setOnClickPendingIntent(target, PendingIntent.getActivity(context, id, open, flags));
            views.setContentDescription(target, data.explorerMode() ? "Choose preview weather" : "Choose a location");
        } else {
            Intent tap = new Intent(context, provider).setAction(TAP_DISPLAY)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            views.setOnClickPendingIntent(target, PendingIntent.getBroadcast(context, id, tap, flags));
            views.setContentDescription(target, next ? (data.explorerMode() ? "Show next weather" : "Show next city") : "Refresh weather");
        }
    }
    static RemoteViews faceViews(Context context, WidgetArt art, WeatherData.Display display, int width,
                                 String city, String temperature, String condition, GlyphPlayback playback,
                                 boolean changing, boolean animate) {
        boolean live = animate && (changing || playback.scattering || (display.experimental() && IdleMotion.animated(playback.icon)));
        boolean looping = playback.scattering && !changing;
        int layout = !live ? R.layout.weather_widget : looping ? R.layout.weather_widget_wait
                : changing ? R.layout.weather_widget_shift : R.layout.weather_widget_idle;
        RemoteViews views = new RemoteViews(context.getPackageName(), layout);
        if (!live) {
            views.setImageViewBitmap(R.id.widget_image, art.bitmap(width, city, temperature, condition,
                    playback.scattering ? playback.at(playback.started + GlyphPlayback.CHANGE_MS) : playback.icon.rest));
            return views;
        }

        MatrixFrame[] frames = new MatrixFrame[FRAME_IDS.length];
        MatrixFrame floor = new MatrixFrame();
        java.util.Arrays.fill(floor.levels, (byte) 255);
        for (int i = 0; i < frames.length; i++) {
            long offset = looping ? GlyphPlayback.CHANGE_MS + GlyphPlayback.LOOP_MS * i / frames.length : changing ? GlyphPlayback.CHANGE_MS * i / (frames.length - 1) : (long) IdleMotion.STEP_MS * i;
            frames[i] = playback.at(playback.started + offset);
            for (int led = 0; led < floor.levels.length; led++) {
                floor.levels[led] = (byte) Math.min(floor.levels[led] & 255, frames[i].levels[led] & 255);
            }
        }
        views.setImageViewBitmap(R.id.widget_image, art.bitmap(width, city, temperature, condition, floor));
        // Clear padding retained by launchers that reapply the previous version's RemoteViews.
        views.setViewPadding(R.id.widget_frames, 0, 0, 0, 0);
        for (int i = 0; i < frames.length; i++) {
            MatrixFrame extra = new MatrixFrame();
            for (int led = 0; led < extra.levels.length; led++) {
                int steady = floor.levels[led] & 255;
                int level = frames[i].levels[led] & 255;
                if (level > steady) extra.levels[led] = (byte) Math.round(255f * (level - steady) / (255 - steady));
            }
            android.graphics.Bitmap mask = art.lightMask(width, extra);
            views.setImageViewBitmap(FRAME_IDS[i], mask);
            if (changing && i == frames.length - 1) {
                for (int hold : HOLD_IDS) {
                    views.setImageViewBitmap(hold, mask);
                    views.setInt(hold, "setColorFilter", display.lit());
                }
            }
            views.setInt(FRAME_IDS[i], "setColorFilter", display.lit());
        }
        views.setDisplayedChild(R.id.widget_frames, 0);
        return views;
    }

}
