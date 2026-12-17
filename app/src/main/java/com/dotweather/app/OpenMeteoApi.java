package com.dotweather.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Open-Meteo transport and response parsing. Persistence stays in WeatherData. */
final class OpenMeteoApi {
    private OpenMeteoApi() {}

    static JSONObject fetchForecast(WeatherData.City city) throws IOException, JSONException {
        return request(forecastUrl(city));
    }

    private static String forecastUrl(WeatherData.City city) {
        return "https://api.open-meteo.com/v1/forecast?latitude=" + city.latitude()
                + "&longitude=" + city.longitude()
                + "&current=cloud_cover,temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,is_day,wind_speed_10m"
                + "&hourly=cloud_cover,temperature_2m,apparent_temperature,weather_code,is_day,wind_speed_10m,precipitation_probability"
                + "&daily=cloud_cover_mean,temperature_2m_max,temperature_2m_min,weather_code,wind_speed_10m_max,"
                + "precipitation_probability_max,precipitation_sum,uv_index_max,wind_gusts_10m_max,wind_direction_10m_dominant,sunrise,sunset&timezone=auto&forecast_days=5";
    }

    static List<WeatherData.City> search(String query) throws IOException, JSONException {
        String name = URLEncoder.encode(query, StandardCharsets.UTF_8.name());
        JSONObject response = request("https://geocoding-api.open-meteo.com/v1/search?count=8&language=en&format=json&name=" + name);
        JSONArray matches = response.optJSONArray("results");
        if (matches == null) return Collections.emptyList();
        List<WeatherData.City> results = new ArrayList<>();
        for (int i = 0; i < matches.length(); i++) {
            JSONObject item = matches.getJSONObject(i);
            String city = item.getString("name");
            String admin = item.optString("admin1");
            String country = item.optString("country", item.optString("country_code"));
            String region = admin.isEmpty() || admin.equals(city) || admin.equals(country)
                    ? country : (country.isEmpty() ? admin : admin + ", " + country);
            results.add(new WeatherData.City(item.getLong("id"), city, region,
                    item.getDouble("latitude"), item.getDouble("longitude"), item.optString("country_code", "")));
        }
        return results;
    }

    static JSONObject request(String url) throws IOException, JSONException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(4500);
        connection.setReadTimeout(4500);
        connection.setRequestProperty("Accept", "application/json");
        try {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("Weather service returned " + connection.getResponseCode());
            }
            try (InputStream body = connection.getInputStream();
                 java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                int length;
                while ((length = body.read(buffer)) != -1) {
                    if (bytes.size() + length > 128_000) throw new IOException("Weather response too large");
                    bytes.write(buffer, 0, length);
                }
                return new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            connection.disconnect();
        }
    }

    static WeatherData.Forecast parseForecast(WeatherData.City city, JSONObject response, long fetchedAt) throws JSONException {
        JSONObject current = response.getJSONObject("current");
        JSONObject daily = response.getJSONObject("daily");
        JSONArray dates = daily.getJSONArray("time");
        JSONArray low = daily.getJSONArray("temperature_2m_min");
        JSONArray high = daily.getJSONArray("temperature_2m_max");
        JSONArray codes = daily.getJSONArray("weather_code");
        if (low.length() < dates.length() || high.length() < dates.length() || codes.length() < dates.length())
            throw new JSONException("Daily forecast is incomplete");
        ZoneId zone;
        try {
            zone = ZoneId.of(response.getString("timezone"));
        } catch (DateTimeException | JSONException e) {
            zone = ZoneOffset.ofTotalSeconds(response.optInt("utc_offset_seconds", 0));
        }
        java.util.Map<LocalDate, List<WeatherData.Hour>> byDate = new java.util.HashMap<>();
        JSONObject hourly = response.optJSONObject("hourly");
        JSONArray times = hourly == null ? null : hourly.optJSONArray("time");
        for (int i = 0; times != null && i < times.length(); i++) {
            LocalDateTime time;
            try { time = LocalDateTime.parse(times.optString(i)); }
            catch (DateTimeException e) { continue; }
            double phase = value(hourly, "is_day", i);
            boolean daylight = Double.isFinite(phase) ? phase == 1
                    : Daylight.at(city, time.atZone(zone).toInstant().toEpochMilli());
            double code = value(hourly, "weather_code", i);
            int weatherCode = Double.isFinite(code) ? (int) code : -1;
            WeatherData.Hour hour = new WeatherData.Hour(
                    time,
                    WeatherData.cloudBank(weatherCode, value(hourly, "cloud_cover", i)),
                    daylight,
                    value(hourly, "temperature_2m", i),
                    value(hourly, "wind_speed_10m", i),
                    value(hourly, "precipitation_probability", i),
                    value(hourly, "apparent_temperature", i));
            byDate.computeIfAbsent(time.toLocalDate(), key -> new ArrayList<>()).add(hour);
        }
        List<WeatherData.Day> days = new ArrayList<>();
        LocalDate today = LocalDate.now(zone);
        for (int i = 0; i < dates.length(); i++) {
            LocalDate date = LocalDate.parse(dates.getString(i));
            if (date.isBefore(today)) continue;
            days.add(new WeatherData.Day(
                    date,
                    WeatherData.cloudBank(codes.optInt(i, -1), value(daily, "cloud_cover_mean", i)),
                    low.optDouble(i), high.optDouble(i),
                    value(daily, "wind_speed_10m_max", i), value(daily, "precipitation_probability_max", i),
                    value(daily, "precipitation_sum", i), value(daily, "uv_index_max", i),
                    value(daily, "wind_gusts_10m_max", i), value(daily, "wind_direction_10m_dominant", i),
                    clock(daily, "sunrise", i), clock(daily, "sunset", i),
                    Collections.unmodifiableList(byDate.getOrDefault(date, Collections.emptyList()))));
        }
        long validAt = 0;
        try { validAt = LocalDateTime.parse(current.getString("time")).atZone(zone).toInstant().toEpochMilli(); }
        catch (DateTimeException | JSONException ignored) { /* old or partial cached response */ }
        long now = System.currentTimeMillis();
        LocalDate localNowDate = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        WeatherData.Day currentDayForecast = null;
        for (WeatherData.Day day : days) if (day.date().equals(localNowDate)) { currentDayForecast = day; break; }
        boolean currentDay;
        if (currentDayForecast != null && currentDayForecast.sunrise() != null && currentDayForecast.sunset() != null) {
            currentDay = Daylight.at(java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalTime(),
                    currentDayForecast.sunrise(), currentDayForecast.sunset());
        } else if (validAt > 0 && now >= validAt && now - validAt < 15 * 60_000L
                && (current.optInt("is_day", -1) == 0 || current.optInt("is_day", -1) == 1)) {
            currentDay = current.optInt("is_day") == 1;
        } else {
            currentDay = Daylight.at(city, now);
        }
        return new WeatherData.Forecast(
                current.getDouble("temperature_2m"),
                optional(current, "apparent_temperature"),
                current.optInt("relative_humidity_2m", -1),
                optional(current, "wind_speed_10m"),
                WeatherData.cloudBank(current.optInt("weather_code", -1), current.optDouble("cloud_cover")),
                currentDay,
                Collections.unmodifiableList(days), fetchedAt, zone, validAt);
    }

    private static double value(JSONObject object, String key, int i) {
        JSONArray a = object.optJSONArray(key);
        return a == null ? Double.NaN : a.optDouble(i);
    }

    private static double optional(JSONObject object, String key) {
        return object.has(key) && !object.isNull(key) ? object.optDouble(key, Double.NaN) : Double.NaN;
    }

    private static LocalTime clock(JSONObject daily, String key, int i) {
        JSONArray a = daily.optJSONArray(key);
        if (a == null || a.isNull(i)) return null;
        try { return LocalDateTime.parse(a.optString(i)).toLocalTime(); }
        catch (DateTimeException e) { return null; }
    }
}
