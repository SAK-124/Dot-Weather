package com.dotweather.app;

import java.time.*;
import java.util.*;

record WeatherPreview(String name, int code, boolean day, int temp) {
    static final List<WeatherPreview> ALL = Arrays.asList(
            item(0, 29), item(1, 26), item(2, 23), item(WeatherData.MOSTLY_CLOUDY, 20), item(3, 19),
            item(45, 10), item(48, -1), item(51, 16), item(53, 15), item(55, 14), item(56, -1), item(57, -2),
            item(61, 16), item(63, 14), item(65, 13), item(66, -1), item(67, -3), item(71, 1), item(73, -2),
            item(75, -5), item(77, -3), item(80, 18), item(81, 16), item(82, 15), item(85, 0), item(86, -2),
            item(95, 24), item(96, 19), item(97, 18), item(99, 17));

    private static WeatherPreview item(int code, int temp) {
        return new WeatherPreview(WeatherData.condition(code, true), code, true, temp);
    }

    static WeatherPreview at(int index, boolean day) {
        int normalized = Math.floorMod(index, ALL.size());
        WeatherPreview item = ALL.get(normalized);
        int nightTemp = switch (item.code()) {
            case 0 -> 17;
            case 1 -> 16;
            case 2 -> 18;
            default -> item.temp() - (item.code() >= 95 ? 5 : item.code() >= 45 ? 4 : 3);
        };
        return new WeatherPreview(WeatherData.condition(item.code(), day), item.code(), day,
                day ? item.temp() : nightTemp);
    }

    boolean animated() {
        return PosterGlyph.animated(DotGlyph.icon(code, day));
    }

    WeatherData.Reading reading(ZoneId zone) {
        boolean wet = code >= 45 && code <= 99;
        boolean storm = code >= 95 && code <= 99;
        LocalDate today = LocalDate.now(zone);
        LocalTime sunrise = LocalTime.of(6, 20), sunset = LocalTime.of(18, 5);
        List<WeatherData.Day> days = new ArrayList<>();
        for (int d = 0; d < 5; d++) {
            LocalDate date = today.plusDays(d);
            List<WeatherData.Hour> hours = new ArrayList<>();
            for (int h = 0; h < 24; h++) {
                LocalTime time = LocalTime.of(h, 0);
                boolean daylight = !time.isBefore(sunrise) && time.isBefore(sunset);
                double hourlyTemp = temp + 3 * Math.sin((h - 9) * Math.PI / 12);
                double feelsLike = hourlyTemp - (wet ? 2 : 1.2);
                hours.add(new WeatherData.Hour(date.atTime(time), code, daylight, hourlyTemp, 12,
                        wet && code >= 51 ? 80 : 5, feelsLike));
            }
            double peakWind = storm ? 48 : 18;
            double gust = storm ? 60 : 26;
            days.add(new WeatherData.Day(date, code, temp - 3, temp + 3, peakWind, wet && code >= 51 ? 80 : 5,
                    wet && code >= 51 ? 4 : 0, 4, gust, 225, sunrise, sunset, hours));
        }
        return new WeatherData.Reading(new WeatherData.Forecast(temp, temp, wet ? 85 : 48,
                storm ? 38 : 12, code, day, days, 0, zone), false);
    }
}
