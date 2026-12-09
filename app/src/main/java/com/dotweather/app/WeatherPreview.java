package com.dotweather.app;

import java.time.*;
import java.util.*;

record WeatherPreview(String name, int code, boolean day, int temp) {
    static final List<WeatherPreview> ALL = java.util.Arrays.asList(new WeatherPreview("Clear skies", 0, true, 29),
            new WeatherPreview("Clear night", 0, false, 17), new WeatherPreview("Mostly sunny", 1, true, 26),
            new WeatherPreview("Mostly clear night", 1, false, 16),
            new WeatherPreview("Partly cloudy", 2, true, 23),
            new WeatherPreview("Partly cloudy night", 2, false, 18), new WeatherPreview("Overcast", 3, true, 19),
            new WeatherPreview("Fog", 45, true, 10), new WeatherPreview("Rime fog", 48, true, -1),
            new WeatherPreview("Light drizzle", 51, true, 16), new WeatherPreview("Drizzle", 53, true, 15),
            new WeatherPreview("Dense drizzle", 55, true, 14), new WeatherPreview("Freezing drizzle", 56, true, -1),
            new WeatherPreview("Dense freezing drizzle", 57, true, -2),
            new WeatherPreview("Light rain", 61, true, 16), new WeatherPreview("Rain", 63, true, 14),
            new WeatherPreview("Heavy rain", 65, true, 13), new WeatherPreview("Freezing rain", 66, true, -1),
            new WeatherPreview("Heavy freezing rain", 67, true, -3), new WeatherPreview("Light snow", 71, true, 1),
            new WeatherPreview("Snow", 73, true, -2), new WeatherPreview("Heavy snow", 75, true, -5),
            new WeatherPreview("Snow grains", 77, true, -3), new WeatherPreview("Light showers", 80, true, 18),
            new WeatherPreview("Showers", 81, true, 16), new WeatherPreview("Violent showers", 82, true, 15),
            new WeatherPreview("Snow showers", 85, true, 0), new WeatherPreview("Heavy snow showers", 86, true, -2),
            new WeatherPreview("Thunderstorm", 95, true, 24), new WeatherPreview("Storm with hail", 96, true, 19),
            new WeatherPreview("Heavy hailstorm", 99, true, 17),
            new WeatherPreview("Mostly cloudy", WeatherData.MOSTLY_CLOUDY, true, 20));

    boolean animated() {
        return PosterGlyph.animated(DotGlyph.icon(code, day));
    }

    WeatherData.Reading reading(ZoneId zone) {
        boolean wet = code >= 45 && code <= 99;
        boolean storm = code >= 95 && code <= 99;
        LocalDate today = LocalDate.now(zone);
        List<WeatherData.Day> days = new ArrayList<>();
        for (int d = 0; d < 5; d++) {
            LocalDate date = today.plusDays(d);
            List<WeatherData.Hour> hours = new ArrayList<>();
            for (int h = 0; h < 24; h++)
                hours.add(new WeatherData.Hour(date.atTime(h, 0), code, h >= 6 && h < 18,
                        temp + 3 * Math.sin((h - 9) * Math.PI / 12), 12, wet && code >= 51 ? 80 : 5));
            days.add(new WeatherData.Day(date, code, temp - 3, temp + 3, 18, wet && code >= 51 ? 80 : 5,
                    wet && code >= 51 ? 4 : 0, 4, 26, 225, LocalTime.of(6, 20), LocalTime.of(18, 5), hours));
        }
        return new WeatherData.Reading(new WeatherData.Forecast(temp, temp, wet ? 85 : 48,
                                               storm ? 38 : 12, code, day, days, 0, zone),
                false);
    }
}
