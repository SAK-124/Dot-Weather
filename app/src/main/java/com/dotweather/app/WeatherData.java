package com.dotweather.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class WeatherData {
    record City(long id, String name, String region, double latitude, double longitude, String countryCode) {
        City(long id, String name, String region, double latitude, double longitude) {
            this(id, name, region, latitude, longitude, "");
        }
        boolean isPakistan() {
            String normalizedRegion = region.trim().toLowerCase(java.util.Locale.ROOT);
            return "PK".equalsIgnoreCase(countryCode) || normalizedRegion.equals("pakistan")
                    || normalizedRegion.endsWith(", pakistan");
        }
    }
    record Hour(LocalDateTime time, int code, boolean daylight, double temperature, double wind, double precipitationChance,
                double feelsLike) {
        Hour(LocalDateTime time, int code, boolean daylight, double temperature, double wind, double precipitationChance) {
            this(time, code, daylight, temperature, wind, precipitationChance, Double.NaN);
        }
    }
    record Day(LocalDate date, int code, double low, double high, double peakWind, double precipitationChance,
               double precipitation, double uv, double gust, double direction, LocalTime sunrise, LocalTime sunset, List<Hour> hours) {}

    record Forecast(double temperature, double feelsLike, int humidity, double wind,
                    int code, boolean day, List<Day> days, long fetchedAt, ZoneId zone, long validAt) {
        Forecast(double temperature, double feelsLike, int humidity, double wind,
                 int code, boolean day, List<Day> days, long fetchedAt, ZoneId zone) {
            this(temperature, feelsLike, humidity, wind, code, day, days, fetchedAt, zone, 0);
        }
        Day dayFor(LocalDate date) {
            LocalDate target = date == null ? LocalDate.now(zone) : date;
            for (Day d : days) if (d.date().equals(target)) return d;
            return null;
        }
    }
    record Reading(Forecast forecast, boolean failed) {}

    enum Face {
        GLASS, SOLID, COMPACT
    }

    enum TapAction { NEXT_CITY, REFRESH }

    enum ColorPart {
        ACCENT("Accent tab", 0xFFF17725), LIT("Lit dots", 0xFFF4F3EF),
        UNLIT("Unlit dots", 0xFF292A2C), LENS("Display background", 0xFF171719),
        TEMPERATURE("Readout dots", 0xFF19191A);

        final String label;
        final int defaultColor;

        ColorPart(String label, int defaultColor) {
            this.label = label;
            this.defaultColor = defaultColor;
        }

        int defaultFor(Face face) {
            return this == ACCENT && face == Face.COMPACT ? 0xFF1686C9 : defaultColor;
        }
    }

    record Display(Face face, boolean fahrenheit, TapAction tapAction, int accent, int lit,
                   int unlit, int lens, int temperatureInk, boolean compactDetails, boolean experimental) {
        int color(ColorPart part) {
            return switch (part) {
                case ACCENT -> accent;
                case LIT -> lit;
                case UNLIT -> unlit;
                case LENS -> lens;
                case TEMPERATURE -> temperatureInk;
            };
        }

        int temperature(double celsius) {
            return (int) Math.round(fahrenheit ? celsius * 1.8 + 32 : celsius);
        }

        String speed(double kph) {
            return Double.isFinite(kph) ? Math.round(fahrenheit ? kph / 1.609344 : kph) + (fahrenheit ? " mph" : " km/h") : "—";
        }

        String degrees(double celsius) {
            if (!Double.isFinite(celsius)) return "—";
            return temperature(celsius) + "°";
        }
    }

    private static final City KARACHI = new City(1174872, "Karachi", "Sindh, Pakistan", 24.8607, 67.0011);
    private static final long REFRESH_COOLDOWN = 15_000;
    private static final long MANUAL_FRESH_FOR = 15 * 60_000;
    private static final long FRESH_FOR = 25 * 60_000;
    private static final Object[] WEATHER_LOCKS = new Object[16];

    static {
        for (int i = 0; i < WEATHER_LOCKS.length; i++) WEATHER_LOCKS[i] = new Object();
    }

    private final SharedPreferences preferences;

    WeatherData(Context context) {
        preferences = context.getSharedPreferences("weather", Context.MODE_PRIVATE);
    }

    List<City> cities() {
        String saved = preferences.getString("cities", null);
        if (saved != null) {
            try {
                JSONArray array = new JSONArray(saved);
                List<City> cities = new ArrayList<>();
                for (int i = 0; i < array.length(); i++) {
                    JSONObject item = array.getJSONObject(i);
                    cities.add(new City(item.getLong("id"), item.getString("name"), item.getString("region"),
                            item.getDouble("lat"), item.getDouble("lon"), item.optString("country_code", "")));
                }
                if (!cities.isEmpty()) return cities;
            } catch (JSONException ignored) {
                // A damaged saved list falls back to the starter city.
            }
        }
        return Collections.singletonList(KARACHI);
    }

    City selectedCity() {
        return city(preferences.getLong("selected_city", KARACHI.id()));
    }

    City widgetCity(int widgetId) {
        return city(preferences.getLong("widget_city_" + widgetId, selectedCity().id()));
    }

    private City city(long cityId) {
        List<City> cities = cities();
        for (City city : cities) if (city.id() == cityId) return city;
        return cities.get(0);
    }

    void select(City city) {
        preferences.edit().putLong("selected_city", city.id()).apply();
    }

    void setWidgetCity(int widgetId, City city) {
        preferences.edit().putLong("widget_city_" + widgetId, city.id()).apply();
    }

    String widgetGlyph(int id) { return preferences.getString("widget_glyph_" + id, ""); }

    void rememberWidgetGlyph(int id, DotGlyph.Icon icon, boolean pending) {
        String glyph = (pending ? "~" : "") + icon.name();
        if (!glyph.equals(widgetGlyph(id))) preferences.edit().putString("widget_glyph_" + id, glyph).apply();
    }

    void deleteWidget(int widgetId) {
        SharedPreferences.Editor edit = preferences.edit()
                .remove("widget_city_" + widgetId).remove("clock_local_" + widgetId).remove("widget_glyph_" + widgetId)
                .remove("widget_template_applied_" + widgetId);
        forgetClockSettings(edit, widgetId);
        forgetDisplaySettings(edit, widgetId);
        edit.apply();
    }

    private static String displayWidgetKey(int id, String key) { return "display_" + key + "_" + id; }

    private static final int OLD_WEATHER_TEMPLATE = -3101;

    private static final String[] WIDGET_DISPLAY_KEYS = {
            "face", "fahrenheit", "tap", "accent", "lit", "unlit", "lens", "temperature", "compact", "experimental"
    };

    private static void forgetDisplaySettings(SharedPreferences.Editor edit, int id) {
        for (String key : WIDGET_DISPLAY_KEYS) edit.remove(displayWidgetKey(id, key));
    }

    private void copyWidgetSettings(SharedPreferences.Editor edit, int from, int to) {
        for (String key : WIDGET_DISPLAY_KEYS) {
            String source = displayWidgetKey(from, key);
            if (!preferences.contains(source)) continue;
            String target = displayWidgetKey(to, key);
            if (key.equals("face")) edit.putString(target, preferences.getString(source, Face.GLASS.name()));
            else if (key.equals("tap")) edit.putString(target, preferences.getString(source, TapAction.NEXT_CITY.name()));
            else if (key.equals("fahrenheit") || key.equals("compact") || key.equals("experimental"))
                edit.putBoolean(target, preferences.getBoolean(source, false));
            else edit.putInt(target, preferences.getInt(source, 0xFFFFFFFF));
        }
    }

    WidgetStyle defaultLegacyStyle() {
        // The old editor saved one legacy style. Keep those settings with its face.
        WidgetStyle style = WidgetStyle.legacy(Face.valueOf(preferences.getString(
                displayWidgetKey(OLD_WEATHER_TEMPLATE, "face"), display().face().name())));
        if (!preferences.getBoolean("legacy_styles_split", false)) {
            SharedPreferences.Editor edit = preferences.edit();
            copyWidgetSettings(edit, OLD_WEATHER_TEMPLATE, style.settingsId);
            edit.putBoolean("legacy_styles_split", true).apply();
        }
        return style;
    }

    void initializeLegacyWidget(int widgetId) {
        if (!preferences.getBoolean("widget_template_applied_" + widgetId, false))
            initializeWidget(widgetId, defaultLegacyStyle());
    }

    void initializeWidget(int widgetId, WidgetStyle style) {
        String marker = "widget_template_applied_" + widgetId;
        if (preferences.getBoolean(marker, false)) return;
        SharedPreferences.Editor edit = preferences.edit();
        if (!hasWidgetSettings(widgetId, style.clock())) writeStyle(edit, widgetId, style);
        edit.putBoolean(marker, true).apply();
    }

    private boolean hasWidgetSettings(int id, boolean clock) {
        for (String key : WIDGET_DISPLAY_KEYS)
            if (preferences.contains(displayWidgetKey(id, key))) return true;
        if (clock) {
            for (String key : new String[]{"auto", "metrics", "angular"})
                if (preferences.contains(clockWidgetKey(id, key))) return true;
            for (ClockInk part : ClockInk.values())
                if (preferences.contains(clockWidgetKey(id, part.name()))) return true;
        }
        return false;
    }

    void updateWidgetStyle(WidgetStyle style, int[] widgetIds) {
        SharedPreferences.Editor edit = preferences.edit();
        for (int id : widgetIds) {
            if (style.clock() || display(id).face() == style.face) writeStyle(edit, id, style);
        }
        edit.apply();
    }

    void setLegacyStyle(int widgetId, WidgetStyle style) {
        SharedPreferences.Editor edit = preferences.edit();
        writeStyle(edit, widgetId, style);
        edit.apply();
    }

    private void writeStyle(SharedPreferences.Editor edit, int id, WidgetStyle style) {
        // Leave the widget's location in place when replacing its appearance.
        forgetDisplaySettings(edit, id);
        copyWidgetSettings(edit, style.settingsId, id);
        if (style.clock()) {
            forgetClockSettings(edit, id);
            copyClockSettings(edit, style.settingsId, id);
        } else {
            edit.putString(displayWidgetKey(id, "face"), style.face.name());
        }
        edit.putBoolean("widget_template_applied_" + id, true);
    }

    private static void forgetClockSettings(SharedPreferences.Editor edit, int widgetId) {
        edit.remove(clockWidgetKey(widgetId, "auto")).remove(clockWidgetKey(widgetId, "metrics"))
                .remove(clockWidgetKey(widgetId, "angular"));
        for (ClockInk part : ClockInk.values()) edit.remove(clockWidgetKey(widgetId, part.name()));
    }

    private void copyClockSettings(SharedPreferences.Editor edit, int from, int to) {
        for (String key : new String[]{"auto", "metrics", "angular"}) {
            String source = clockWidgetKey(from, key);
            if (preferences.contains(source))
                edit.putBoolean(clockWidgetKey(to, key), preferences.getBoolean(source, false));
        }
        for (ClockInk part : ClockInk.values()) {
            String source = clockWidgetKey(from, part.name());
            if (preferences.contains(source))
                edit.putInt(clockWidgetKey(to, part.name()), preferences.getInt(source, part.base));
        }
    }

    void restoreWidgetCities(int[] oldIds, int[] newIds) {
        SharedPreferences.Editor edit = preferences.edit();
        for (int id : oldIds) {
            edit.remove("widget_city_" + id).remove("clock_local_" + id).remove("widget_glyph_" + id);
            edit.remove("widget_template_applied_" + id);
            forgetClockSettings(edit, id);
            forgetDisplaySettings(edit, id);
        }
        for (int i = 0; i < Math.min(oldIds.length, newIds.length); i++) {
            edit.putLong("widget_city_" + newIds[i], widgetCity(oldIds[i]).id());
            edit.putBoolean("clock_local_" + newIds[i], preferences.getBoolean("clock_local_" + oldIds[i], false));
            edit.putBoolean("widget_template_applied_" + newIds[i], true);
            copyClockSettings(edit, oldIds[i], newIds[i]);
            copyWidgetSettings(edit, oldIds[i], newIds[i]);
        }
        edit.apply();
    }

    City nextAfter(City current) {
        List<City> cities = cities();
        int index = cities.indexOf(current);
        return cities.get((index + 1) % cities.size());
    }

    void addCity(City city) {
        List<City> updated = new ArrayList<>(cities());
        if (updated.stream().noneMatch(item -> item.id() == city.id())) {
            updated.add(city);
            saveCities(updated);
        }
        select(city);
    }

    void removeCity(City city) {
        List<City> updated = new ArrayList<>(cities());
        if (updated.size() <= 1) return;
        updated.removeIf(item -> item.id() == city.id());
        saveCities(updated);
    }

    private void saveCities(List<City> cities) {
        JSONArray array = new JSONArray();
        for (City city : cities) {
            JSONObject item = new JSONObject();
            try {
                item.put("id", city.id()).put("name", city.name()).put("region", city.region())
                        .put("country_code", city.countryCode());
                item.put("lat", city.latitude()).put("lon", city.longitude());
            } catch (JSONException exception) {
                throw new IllegalArgumentException("Invalid city coordinates", exception);
            }
            array.put(item);
        }
        preferences.edit().putString("cities", array.toString()).apply();
    }

    boolean explorerMode() { return preferences.getBoolean("developer_mode", false); }
    void setExplorerMode(boolean enabled) { preferences.edit().putBoolean("developer_mode", enabled).apply(); }
    boolean haptics() { return preferences.getBoolean("haptics", true); }
    void setHaptics(boolean enabled) { preferences.edit().putBoolean("haptics", enabled).apply(); }
    boolean blackAppIcon() { return preferences.getBoolean("black_app_icon", false); }
    void setBlackAppIcon(boolean enabled) { preferences.edit().putBoolean("black_app_icon", enabled).apply(); }
    private void migratePreview() {
        if (preferences.getBoolean("weather_preview_migrated_v2", false)) return;
        int old = preferences.getInt("weather_preview_index", 0);
        int[] oldCodes = {0, 0, 1, 1, 2, 2, 3, 45, 48, 51, 53, 55, 56, 57, 61, 63,
                65, 66, 67, 71, 73, 75, 77, 80, 81, 82, 85, 86, 95, 96, 99, MOSTLY_CLOUDY};
        boolean day = old != 1 && old != 3 && old != 5;
        int code = old >= 0 && old < oldCodes.length ? oldCodes[old] : 0;
        int index = 0;
        for (int i = 0; i < WeatherPreview.ALL.size(); i++) {
            if (WeatherPreview.ALL.get(i).code() == code) { index = i; break; }
        }
        preferences.edit().putInt("weather_preview_index", index).putBoolean("weather_preview_day", day)
                .putBoolean("weather_preview_migrated_v2", true).apply();
    }

    int previewIndex() {
        migratePreview();
        int saved = preferences.getInt("weather_preview_index", 0);
        return saved >= 0 && saved < WeatherPreview.ALL.size() ? saved : 0;
    }

    boolean previewDay() { migratePreview(); return preferences.getBoolean("weather_preview_day", true); }

    WeatherPreview preview() { return WeatherPreview.at(previewIndex(), previewDay()); }

    void selectPreview(int index) { selectPreview(index, previewDay()); }

    void selectPreview(int index, boolean day) {
        migratePreview();
        if (index >= 0 && index < WeatherPreview.ALL.size())
            preferences.edit().putInt("weather_preview_index", index).putBoolean("weather_preview_day", day).apply();
    }

    Reading presented(Reading live) {
        if (!explorerMode()) return live;
        return preview().reading(live.forecast() == null ? java.time.ZoneId.systemDefault() : live.forecast().zone());
    }

    // Clock faces follow the app location until their artwork is used to select a city.
    City clockCity(int id) {
        return preferences.getBoolean("clock_local_" + id, false) ? widgetCity(id) : selectedCity();
    }

    void cycleClockCity(int id) {
        City next = nextAfter(clockCity(id));
        preferences.edit().putBoolean("clock_local_" + id, true).putLong("widget_city_" + id, next.id()).apply();
    }

    enum ClockInk {
        PAPER("Face",0xffe7e5f7), ACCENT("Condition strip",0xffff713a), INK("Text and dots",0xff21202a), LIGHT("Weather highlights",0xff5554a3);
        final String label; final int base;
        ClockInk(String label,int base){this.label=label;this.base=base;}
    }
    private static String clockKey(boolean sculpted,String key){return (sculpted?"sculpt_":"panel_")+key;}
    private static String clockWidgetKey(int id,String key){return "clock_"+key+"_"+id;}
    // Clock widget appearance is per widget. Instances placed before this existed fall back
    // to the old per-style keys, so they keep the look they had.
    boolean autoClockColors(boolean sculpted) {return preferences.getBoolean(clockKey(sculpted,"auto"),preferences.getBoolean("auto_clock_colors",true));}
    boolean clockMetrics(boolean sculpted){return preferences.getBoolean(clockKey(sculpted,"metrics"),true);}
    int clockColor(boolean sculpted,ClockInk part){
        int base=part==ClockInk.PAPER?preferences.getInt("clock_paper",part.base):part==ClockInk.ACCENT?preferences.getInt("clock_accent",part.base):part.base;
        return preferences.getInt(clockKey(sculpted,part.name()),base);
    }
    boolean angularTime(){return preferences.getBoolean("angular_time",true);}
    boolean autoClockColors(int id,boolean sculpted){return preferences.getBoolean(clockWidgetKey(id,"auto"),autoClockColors(sculpted));}
    void setAutoClockColors(int id,boolean enabled){preferences.edit().putBoolean(clockWidgetKey(id,"auto"),enabled).apply();}
    boolean clockMetrics(int id,boolean sculpted){return preferences.getBoolean(clockWidgetKey(id,"metrics"),clockMetrics(sculpted));}
    void setClockMetrics(int id,boolean enabled){preferences.edit().putBoolean(clockWidgetKey(id,"metrics"),enabled).apply();}
    int clockColor(int id,boolean sculpted,ClockInk part){return preferences.getInt(clockWidgetKey(id,part.name()),clockColor(sculpted,part));}
    void setClockColor(int id,ClockInk part,int color){preferences.edit().putInt(clockWidgetKey(id,part.name()),color).apply();}
    boolean angularClock(int id){return preferences.getBoolean(clockWidgetKey(id,"angular"),angularTime());}
    void setAngularClock(int id,boolean enabled){preferences.edit().putBoolean(clockWidgetKey(id,"angular"),enabled).apply();}
    void resetClockSettings(int id) {
        SharedPreferences.Editor edit = preferences.edit();
        forgetClockSettings(edit, id);
        edit.apply();
    }

    Display display() {
        Face face = Face.valueOf(preferences.getString("face", Face.GLASS.name()));
        TapAction action = TapAction.valueOf(preferences.getString("tap_action", TapAction.NEXT_CITY.name()));
        return new Display(face, preferences.getBoolean("fahrenheit", false), action,
                color(face, ColorPart.ACCENT), color(face, ColorPart.LIT), color(face, ColorPart.UNLIT),
                color(face, ColorPart.LENS), color(face, ColorPart.TEMPERATURE),
                preferences.getBoolean("compact_details", false), preferences.getBoolean("experimental_idle", false));
    }

    Display display(int widgetId) {
        Display base = display();
        Face face = Face.valueOf(preferences.getString(displayWidgetKey(widgetId, "face"), base.face().name()));
        if (widgetId < 0) face = WidgetStyle.faceForSettings(widgetId, face);
        return new Display(face,
                preferences.getBoolean(displayWidgetKey(widgetId, "fahrenheit"), base.fahrenheit()),
                TapAction.valueOf(preferences.getString(displayWidgetKey(widgetId, "tap"), base.tapAction().name())),
                preferences.getInt(displayWidgetKey(widgetId, "accent"), color(face, ColorPart.ACCENT)),
                preferences.getInt(displayWidgetKey(widgetId, "lit"), color(face, ColorPart.LIT)),
                preferences.getInt(displayWidgetKey(widgetId, "unlit"), color(face, ColorPart.UNLIT)),
                preferences.getInt(displayWidgetKey(widgetId, "lens"), color(face, ColorPart.LENS)),
                preferences.getInt(displayWidgetKey(widgetId, "temperature"), color(face, ColorPart.TEMPERATURE)),
                preferences.getBoolean(displayWidgetKey(widgetId, "compact"), base.compactDetails()),
                preferences.getBoolean(displayWidgetKey(widgetId, "experimental"), base.experimental()));
    }

    void setWidgetFahrenheit(int id, boolean value) {
        preferences.edit().putBoolean(displayWidgetKey(id, "fahrenheit"), value).apply();
    }

    void setWidgetTapAction(int id, TapAction value) {
        preferences.edit().putString(displayWidgetKey(id, "tap"), value.name()).apply();
    }

    void setWidgetColor(int id, ColorPart part, int value) {
        String key = switch (part) {
            case ACCENT -> "accent";
            case LIT -> "lit";
            case UNLIT -> "unlit";
            case LENS -> "lens";
            case TEMPERATURE -> "temperature";
        };
        preferences.edit().putInt(displayWidgetKey(id, key), value).apply();
    }

    void setWidgetCompactDetails(int id, boolean value) {
        preferences.edit().putBoolean(displayWidgetKey(id, "compact"), value).apply();
    }

    void setWidgetExperimental(int id, boolean value) {
        preferences.edit().putBoolean(displayWidgetKey(id, "experimental"), value).apply();
    }

    void resetWidgetDisplay(int id) {
        SharedPreferences.Editor edit = preferences.edit();
        forgetDisplaySettings(edit, id);
        edit.apply();
    }

    void setFahrenheit(boolean fahrenheit) {
        preferences.edit().putBoolean("fahrenheit", fahrenheit).apply();
    }

    boolean liveWeatherAnimations() {
        return preferences.getBoolean("app_idle_animation", preferences.getBoolean("experimental_idle", false));
    }

    void setLiveWeatherAnimations(boolean enabled) {
        preferences.edit().putBoolean("app_idle_animation", enabled).apply();
    }

    private int color(Face face, ColorPart part) {
        return preferences.getInt(colorKey(face, part), part.defaultFor(face));
    }

    private static String colorKey(Face face, ColorPart part) {
        return "color_" + face.name() + "_" + part.name();
    }

    Reading reading(City city) {
        String json = preferences.getString("forecast_" + city.id(), null);
        Forecast forecast = null;
        if (json != null) {
            try {
                forecast = OpenMeteoApi.parseForecast(city, new JSONObject(json), preferences.getLong("fetched_" + city.id(), 0));
            } catch (JSONException | java.time.DateTimeException ignored) {
                // The next successful request replaces an unreadable cache.
            }
        }
        return new Reading(forecast, preferences.getBoolean("failed_" + city.id(), false));
    }

    Reading refresh(City city, boolean force) {
        synchronized (WEATHER_LOCKS[(int) Math.floorMod(city.id(), (long) WEATHER_LOCKS.length)]) {
            Reading cached = reading(city);
            long now = System.currentTimeMillis();
            long lastAttempt = preferences.getLong("attempt_" + city.id(), 0);
            Forecast stored = cached.forecast();
            Day today = stored == null ? null : stored.dayFor(null);
            String hourlyFieldsUpgradeKey = "hourly_fields_upgrade_v2_" + city.id();
            boolean missingFeelsLike = stored != null && stored.days().stream().flatMap(day -> day.hours().stream())
                    .mapToDouble(Hour::feelsLike).noneMatch(Double::isFinite);
            boolean missingHourlyFields = stored != null && today != null
                    && (today.hours().isEmpty() || missingFeelsLike);
            boolean needsHourlyUpgrade = stored != null && !cached.failed() && today != null
                    && missingHourlyFields && !preferences.getBoolean(hourlyFieldsUpgradeKey, false);
            // Current conditions are sampled at 15-minute intervals by Open-Meteo.
            // Share a fresh result across pull-to-refresh, app resume, and widget jobs.
            long maxAge = force ? MANUAL_FRESH_FOR : FRESH_FOR;
            long validAt = stored == null ? 0 : stored.validAt();
            boolean sameModelInterval = validAt > 0 && Math.floorDiv(now, 15 * 60_000L) == Math.floorDiv(validAt, 15 * 60_000L);
            long freshnessTime = validAt > 0 ? validAt : stored == null ? 0 : stored.fetchedAt();
            boolean fresh = !cached.failed() && today != null && !today.hours().isEmpty()
                    && (sameModelInterval || isRecent(now, freshnessTime, maxAge));
            if (Thread.currentThread().isInterrupted() || (fresh && !needsHourlyUpgrade)
                    || (!needsHourlyUpgrade && isRecent(now, lastAttempt, REFRESH_COOLDOWN))) {
                return cached;
            }

            SharedPreferences.Editor attempt = preferences.edit().putLong("attempt_" + city.id(), now)
                    .putBoolean("hourly_attempt_" + city.id(), true);
            if (needsHourlyUpgrade) attempt.putBoolean(hourlyFieldsUpgradeKey, true);
            attempt.apply();
            try {
                JSONObject response = OpenMeteoApi.fetchForecast(city);
                long received = System.currentTimeMillis();
                Forecast forecast = OpenMeteoApi.parseForecast(city, response, received);
                Day receivedToday = forecast.dayFor(null);
                if (!Double.isFinite(forecast.temperature()) || receivedToday == null || receivedToday.hours().isEmpty()) {
                    throw new JSONException("Weather response is missing today's forecast");
                }
                preferences.edit().putString("forecast_" + city.id(), response.toString())
                        .putLong("fetched_" + city.id(), received).putBoolean("failed_" + city.id(), false).apply();
                return new Reading(forecast, false);
            } catch (IOException | JSONException | java.time.DateTimeException exception) {
                if (Thread.currentThread().isInterrupted()) return cached;
                preferences.edit().putBoolean("failed_" + city.id(), true).apply();
                return new Reading(cached.forecast(), true);
            }
        }
    }

    private static boolean isRecent(long now, long before, long interval) {
        return now >= before && now - before < interval;
    }

    static List<City> search(String query) throws IOException, JSONException {
        return OpenMeteoApi.search(query);
    }

    // Local display code. Older cached responses without cloud cover retain their WMO condition.
    static final int MOSTLY_CLOUDY = 1001;
    static int cloudBank(int wmo, double cover) {
        return (wmo == 2 || wmo == 3) && cover >= 65 && cover < 88 ? MOSTLY_CLOUDY : wmo;
    }

    static String condition(int code, boolean day) {
        return switch (code) {
            case 0 -> day ? "Clear skies" : "Clear night";
            case 1 -> day ? "Mostly sunny" : "Mostly clear";
            case 2 -> "Partly cloudy";
            case MOSTLY_CLOUDY -> "Mostly cloudy";
            case 3 -> "Overcast";
            case 45 -> "Fog";
            case 48 -> "Rime fog";
            case 51 -> "Light drizzle";
            case 53 -> "Drizzle";
            case 55 -> "Dense drizzle";
            case 56 -> "Freezing drizzle";
            case 57 -> "Heavy freezing drizzle";
            case 61 -> "Light rain";
            case 62, 63, 64 -> "Rain";
            case 65 -> "Heavy rain";
            case 66 -> "Freezing rain";
            case 67 -> "Heavy freezing rain";
            case 71 -> "Light snow";
            case 72, 73, 74 -> "Snow";
            case 75 -> "Heavy snow";
            case 76 -> "Snow";
            case 77 -> "Snow grains";
            case 80 -> "Light showers";
            case 81 -> "Showers";
            case 82 -> "Heavy showers";
            case 85 -> "Snow showers";
            case 86 -> "Heavy snow showers";
            case 95, 98 -> "Thunderstorm";
            case 96 -> "Storm with hail";
            case 97 -> "Heavy thunderstorm";
            case 99 -> "Heavy hailstorm";
            default -> "Weather unavailable";
        };
    }
}
