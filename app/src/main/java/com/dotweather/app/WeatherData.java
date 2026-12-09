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
    record City(long id, String name, String region, double latitude, double longitude) {}
    record Hour(LocalDateTime time, int code, boolean daylight, double temperature, double wind, double precipitationChance) {}
    record Day(LocalDate date, int code, double low, double high, double peakWind, double precipitationChance,
               double precipitation, double uv, double gust, double direction, LocalTime sunrise, LocalTime sunset, List<Hour> hours) {}

    record Forecast(double temperature, double feelsLike, int humidity, double wind,
                    int code, boolean day, List<Day> days, long fetchedAt, ZoneId zone) {
        Day dayFor(LocalDate date) {
            LocalDate target = date == null ? LocalDate.now(zone) : date;
            for (Day d : days) if (d.date().equals(target)) return d;
            return null;
        }
    }
    record Reading(Forecast forecast, boolean failed) {}

    enum Face {
        GLASS("Glass"), SOLID("Solid"), COMPACT("Compact");

        final String label;

        Face(String label) {
            this.label = label;
        }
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
                            item.getDouble("lat"), item.getDouble("lon")));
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

    static final int TEMPLATE_WEATHER = -3101;
    static final int TEMPLATE_PANEL = -3102;
    static final int TEMPLATE_SCULPT = -3103;

    private static final String[] WIDGET_DISPLAY_KEYS = {
            "face", "fahrenheit", "tap", "accent", "lit", "unlit", "lens", "temperature", "compact", "experimental"
    };

    private static void forgetDisplaySettings(SharedPreferences.Editor edit, int id) {
        for (String key : WIDGET_DISPLAY_KEYS) edit.remove(displayWidgetKey(id, key));
    }

    void copyWidgetSettings(SharedPreferences.Editor edit, int from, int to) {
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

    void applyWidgetTemplate(int widgetId, int templateId, boolean clock) {
        String marker = "widget_template_applied_" + widgetId;
        if (preferences.getBoolean(marker, false)) return;
        boolean hasInstanceSettings = false;
        if (clock) {
            for (String key : new String[]{"auto", "metrics", "angular"})
                hasInstanceSettings |= preferences.contains(clockWidgetKey(widgetId, key));
            for (ClockInk part : ClockInk.values())
                hasInstanceSettings |= preferences.contains(clockWidgetKey(widgetId, part.name()));
            hasInstanceSettings |= preferences.contains(displayWidgetKey(widgetId, "tap"));
        } else {
            for (String key : WIDGET_DISPLAY_KEYS)
                hasInstanceSettings |= preferences.contains(displayWidgetKey(widgetId, key));
        }
        SharedPreferences.Editor edit = preferences.edit();
        if (!hasInstanceSettings) {
            if (clock) {
                copyClockSettings(edit, templateId, widgetId);
                String sourceTap = displayWidgetKey(templateId, "tap");
                if (preferences.contains(sourceTap))
                    edit.putString(displayWidgetKey(widgetId, "tap"), preferences.getString(sourceTap, TapAction.NEXT_CITY.name()));
            } else copyWidgetSettings(edit, templateId, widgetId);
        }
        edit.putBoolean(marker, true).apply();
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
                item.put("id", city.id()).put("name", city.name()).put("region", city.region());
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
    int previewIndex() {
        int saved = preferences.getInt("weather_preview_index", 0);
        return saved >= 0 && saved < WeatherPreview.ALL.size() ? saved : 0;
    }

    WeatherPreview preview() { return WeatherPreview.ALL.get(previewIndex()); }

    void selectPreview(int index) {
        if (index >= 0 && index < WeatherPreview.ALL.size())
            preferences.edit().putInt("weather_preview_index", index).apply();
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
        return new Display(face,
                preferences.getBoolean(displayWidgetKey(widgetId, "fahrenheit"), base.fahrenheit()),
                TapAction.valueOf(preferences.getString(displayWidgetKey(widgetId, "tap"), base.tapAction().name())),
                preferences.getInt(displayWidgetKey(widgetId, "accent"), base.accent()),
                preferences.getInt(displayWidgetKey(widgetId, "lit"), base.lit()),
                preferences.getInt(displayWidgetKey(widgetId, "unlit"), base.unlit()),
                preferences.getInt(displayWidgetKey(widgetId, "lens"), base.lens()),
                preferences.getInt(displayWidgetKey(widgetId, "temperature"), base.temperatureInk()),
                preferences.getBoolean(displayWidgetKey(widgetId, "compact"), base.compactDetails()),
                preferences.getBoolean(displayWidgetKey(widgetId, "experimental"), base.experimental()));
    }

    void setWidgetFace(int id, Face value) {
        preferences.edit().putString(displayWidgetKey(id, "face"), value.name()).apply();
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

    void setExperimental(boolean enabled) {
        preferences.edit().putBoolean("experimental_idle", enabled).apply();
    }

    void setCompactDetails(boolean show) {
        preferences.edit().putBoolean("compact_details", show).apply();
    }

    void setFace(Face face) {
        preferences.edit().putString("face", face.name()).apply();
    }

    void setFahrenheit(boolean fahrenheit) {
        preferences.edit().putBoolean("fahrenheit", fahrenheit).apply();
    }

    void setTapAction(TapAction action) {
        preferences.edit().putString("tap_action", action.name()).apply();
    }

    private int color(Face face, ColorPart part) {
        return preferences.getInt(colorKey(face, part), part.defaultFor(face));
    }

    void setColor(Face face, ColorPart part, int color) {
        preferences.edit().putInt(colorKey(face, part), color).apply();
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
            boolean needsHourlyUpgrade = stored != null && !cached.failed() && today != null && today.hours().isEmpty()
                    && !preferences.contains("hourly_attempt_" + city.id());
            if (Thread.currentThread().isInterrupted()
                    || (!needsHourlyUpgrade && isRecent(now, lastAttempt, REFRESH_COOLDOWN))
                    || (!force && !cached.failed() && cached.forecast() != null
                        && today != null && !today.hours().isEmpty()
                        && isRecent(now, cached.forecast().fetchedAt(), FRESH_FOR))) {
                return cached;
            }

            preferences.edit().putLong("attempt_" + city.id(), now).putBoolean("hourly_attempt_" + city.id(),true).apply();
            try {
                JSONObject response = OpenMeteoApi.fetchForecast(city);
                long received = System.currentTimeMillis();
                Forecast forecast = OpenMeteoApi.parseForecast(city, response, received);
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
        if (code == 0) return day ? "Clear skies" : "Clear night";
        if (code == 1) return day ? "Mostly sunny" : "Mostly clear";
        if (code == 2) return "Partly cloudy";
        if (code == MOSTLY_CLOUDY) return "Mostly cloudy";
        if (code == 3) return "Cloudy";
        if (code == 45 || code == 48) return "Fog";
        if (code == 51) return "Light drizzle";
        if (code == 55) return "Dense drizzle";
        if (code == 71) return "Light snow";
        if (code == 75) return "Heavy snow";
        if (code == 86) return "Heavy snow showers";
        if (code >= 51 && code <= 57) return code >= 56 ? "Freezing drizzle" : "Drizzle";
        if (code == 61) return "Light rain";
        if (code == 65) return "Heavy rain";
        if (code == 67) return "Heavy freezing rain";
        if (code == 82) return "Heavy showers";
        if (code == 96) return "Storm with hail";
        if (code == 99) return "Heavy hailstorm";
        if (code >= 61 && code <= 67) return code >= 66 ? "Freezing rain" : "Rain";
        if (code >= 71 && code <= 77) return "Snow";
        if (code >= 80 && code <= 82) return "Showers";
        if (code == 85 || code == 86) return "Snow showers";
        if (code >= 95 && code <= 99) return "Thunderstorms";
        return "Weather unavailable";
    }
}
