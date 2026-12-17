package com.dotweather.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Cached air quality data for a city. Call load away from the UI thread. */
final class AirQuality {
    private static final long CACHE_FOR = 60 * 60_000L;
    private static final Object[] LOCKS = new Object[16];

    static {
        for (int i = 0; i < LOCKS.length; i++) LOCKS[i] = new Object();
    }

    private AirQuality() {}

    record Hour(long time, int aqi, double pm25, double pm10) {}

    record Reading(int aqi, double pm25, double pm10, long validAt, boolean stale, List<Hour> hours) {
        Reading {
            hours = Collections.unmodifiableList(new ArrayList<>(hours));
        }
    }

    static String category(int aqi) {
        if (aqi < 0) return "Unavailable";
        if (aqi <= 50) return "Good";
        if (aqi <= 100) return "Moderate";
        if (aqi <= 150) return "Unhealthy for Sensitive Groups";
        if (aqi <= 200) return "Unhealthy";
        if (aqi <= 300) return "Very Unhealthy";
        return "Hazardous";
    }

    static Reading load(Context context, WeatherData.City city) {
        if (context == null || city == null) return null;
        Object lock = LOCKS[(int) (city.id() & (LOCKS.length - 1))];
        synchronized (lock) {
            SharedPreferences preferences = context.getApplicationContext()
                    .getSharedPreferences("air_quality", Context.MODE_PRIVATE);
            String key = "city_" + city.id();
            String cached = preferences.getString(key, null);
            long cachedAt = preferences.getLong(key + "_fetched_at", 0L);
            long now = System.currentTimeMillis();
            boolean cacheTimestampValid = cachedAt > 0 && cachedAt <= now;
            JSONObject cachedResponse = null;
            if (cached != null && cacheTimestampValid && now - cachedAt < CACHE_FOR) {
                try {
                    cachedResponse = new JSONObject(cached);
                    Reading cachedReading = parse(cachedResponse, false, now);
                    if (hasHourlyParticulates(cachedResponse)) return cachedReading;
                    long upgradeAt = preferences.getLong(key + "_hourly_pm_upgrade_at", 0L);
                    if (upgradeAt > 0 && upgradeAt <= now && now - upgradeAt < CACHE_FOR) return cachedReading;
                    preferences.edit().putLong(key + "_hourly_pm_upgrade_at", now).apply();
                } catch (JSONException ignored) {
                    // Replace a damaged cache with a fresh response.
                }
            }

            try {
                JSONObject response = fetch(city);
                long fetchedAt = System.currentTimeMillis();
                Reading reading = parse(response, false, fetchedAt);
                preferences.edit().putString(key, response.toString())
                        .putLong(key + "_fetched_at", fetchedAt).remove(key + "_hourly_pm_upgrade_at").apply();
                return reading;
            } catch (IOException | JSONException ignored) {
                if (cached == null || !cacheTimestampValid) return null;
                try {
                    if (cachedResponse == null) cachedResponse = new JSONObject(cached);
                    return parse(cachedResponse, true, System.currentTimeMillis());
                } catch (JSONException invalidCache) {
                    return null;
                }
            }
        }
    }

    private static JSONObject fetch(WeatherData.City city) throws IOException, JSONException {
        String url = "https://air-quality-api.open-meteo.com/v1/air-quality"
                + "?latitude=" + city.latitude()
                + "&longitude=" + city.longitude()
                + "&current=us_aqi,pm2_5,pm10&hourly=us_aqi,pm2_5,pm10&forecast_hours=48&timezone=UTC";
        return OpenMeteoApi.request(url);
    }

    private static boolean hasHourlyParticulates(JSONObject response) {
        JSONObject hourly = response.optJSONObject("hourly");
        return hourly != null && hourly.optJSONArray("pm2_5") != null && hourly.optJSONArray("pm10") != null;
    }

    private static Reading parse(JSONObject response, boolean stale) throws JSONException {
        return parse(response, stale, System.currentTimeMillis());
    }

    static Reading parse(JSONObject response, boolean stale, long now) throws JSONException {
        JSONObject current = response.getJSONObject("current");
        long validAt = epoch(current.optString("time", ""));
        List<Hour> hours = new ArrayList<>();
        JSONObject hourly = response.optJSONObject("hourly");
        JSONArray times = hourly == null ? null : hourly.optJSONArray("time");
        JSONArray aqiValues = hourly == null ? null : hourly.optJSONArray("us_aqi");
        JSONArray pm25Values = hourly == null ? null : hourly.optJSONArray("pm2_5");
        JSONArray pm10Values = hourly == null ? null : hourly.optJSONArray("pm10");
        long hourMillis = 60 * 60_000L;
        long start = now / hourMillis * hourMillis;
        int[] forecastAqi = new int[24];
        double[] forecastPm25 = new double[24];
        double[] forecastPm10 = new double[24];
        java.util.Arrays.fill(forecastAqi, -1);
        java.util.Arrays.fill(forecastPm25, Double.NaN);
        java.util.Arrays.fill(forecastPm10, Double.NaN);
        for (int i = 0; times != null && i < times.length(); i++) {
            long time = epoch(times.optString(i, ""));
            if (time < start || time >= start + 24 * hourMillis) continue;
            long offset = (time / hourMillis * hourMillis - start) / hourMillis;
            if (offset < 0 || offset >= forecastAqi.length) continue;
            int slot = (int) offset;
            forecastAqi[slot] = aqiAt(aqiValues, i);
            forecastPm25[slot] = pollutantAt(pm25Values, i);
            forecastPm10[slot] = pollutantAt(pm10Values, i);
        }
        for (int i = 0; i < forecastAqi.length; i++)
            hours.add(new Hour(start + i * hourMillis, forecastAqi[i], forecastPm25[i], forecastPm10[i]));
        int currentAqi = aqi(current, "us_aqi");
        double pm25 = pollutant(current, "pm2_5");
        double pm10 = pollutant(current, "pm10");
        boolean hasForecast = false;
        for (int value : forecastAqi) if (value >= 0) { hasForecast = true; break; }
        if (currentAqi < 0 && !Double.isFinite(pm25) && !Double.isFinite(pm10) && !hasForecast)
            throw new JSONException("Air quality response has no usable values");
        boolean dataStale = stale || validAt > 0 && now > validAt && now - validAt > CACHE_FOR;
        return new Reading(currentAqi, pm25, pm10, validAt, dataStale, hours);
    }

    private static int aqi(JSONObject object, String key) {
        double value = object.optDouble(key, Double.NaN);
        return Double.isFinite(value) && value >= 0 ? (int) Math.round(value) : -1;
    }

    private static int aqiAt(JSONArray values, int index) {
        if (values == null || index >= values.length() || values.isNull(index)) return -1;
        double value = values.optDouble(index, Double.NaN);
        return Double.isFinite(value) && value >= 0 ? (int) Math.round(value) : -1;
    }

    private static double pollutant(JSONObject object, String key) {
        double value = object.optDouble(key, Double.NaN);
        return Double.isFinite(value) && value >= 0 ? value : Double.NaN;
    }

    private static double pollutantAt(JSONArray values, int index) {
        if (values == null || index >= values.length() || values.isNull(index)) return Double.NaN;
        double value = values.optDouble(index, Double.NaN);
        return Double.isFinite(value) && value >= 0 ? value : Double.NaN;
    }

    private static long epoch(String value) {
        try { return Instant.parse(value).toEpochMilli(); }
        catch (RuntimeException ignored) {
            try { return LocalDateTime.parse(value).toInstant(ZoneOffset.UTC).toEpochMilli(); }
            catch (RuntimeException invalid) { return 0L; }
        }
    }
}
