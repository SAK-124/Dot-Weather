package com.dotweather.app;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.LocalTime;
import java.time.ZoneId;

/**
 * NOAA solar-position approximation, evaluated in UTC at the selected city's coordinates.
 * https://gml.noaa.gov/grad/solcalc/solareqns.PDF
 */
final class Daylight {
    static boolean at(LocalTime time, LocalTime sunrise, LocalTime sunset) {
        return !time.isBefore(sunrise) && time.isBefore(sunset);
    }

    static boolean at(WeatherData.City city, long millis) {
        ZonedDateTime utc = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC);
        double hour = utc.getHour() + utc.getMinute() / 60.0 + utc.getSecond() / 3600.0;
        double g =
                2 * Math.PI / utc.toLocalDate().lengthOfYear() * (utc.getDayOfYear() - 1 + (hour - 12) / 24);
        double eq = 229.18
                * (.000075 + .001868 * Math.cos(g) - .032077 * Math.sin(g) - .014615 * Math.cos(2 * g)
                        - .040849 * Math.sin(2 * g));
        double decl = .006918 - .399912 * Math.cos(g) + .070257 * Math.sin(g) - .006758 * Math.cos(2 * g)
                + .000907 * Math.sin(2 * g) - .002697 * Math.cos(3 * g) + .00148 * Math.sin(3 * g);
        double angle = Math.toRadians(hour * 15 + eq / 4 + city.longitude() - 180);
        double lat = Math.toRadians(city.latitude());
        return Math.sin(lat) * Math.sin(decl) + Math.cos(lat) * Math.cos(decl) * Math.cos(angle)
                >= Math.cos(Math.toRadians(90.833));
    }

    static long nextChange(WeatherData.City city, long now) {
        boolean day = at(city, now);
        long step = 30 * 60_000L;
        for (long end = now + step; end <= now + 26 * 3600_000L; end += step) {
            if (at(city, end) == day) continue;
            long low = end - step, high = end;
            while (high - low > 1000) {
                long mid = low + (high - low) / 2;
                if (at(city, mid) == day)
                    low = mid;
                else
                    high = mid;
            }
            return high;
        }
        return now + 24 * 3600_000L;
    }

    /** Schedule from Open-Meteo's city-local solar times when the daily values are available. */
    static long nextChange(WeatherData.City city, long now, ZoneId zone, LocalTime sunrise, LocalTime sunset) {
        return nextChange(city, now, zone, sunrise, sunset, null);
    }

    static long nextChange(WeatherData.City city, long now, ZoneId zone, LocalTime sunrise, LocalTime sunset,
                           LocalTime tomorrowSunrise) {
        if (zone == null || sunrise == null || sunset == null) return nextChange(city, now);
        ZonedDateTime localNow = Instant.ofEpochMilli(now).atZone(zone);
        ZonedDateTime rise = localNow.toLocalDate().atTime(sunrise).atZone(zone);
        ZonedDateTime set = localNow.toLocalDate().atTime(sunset).atZone(zone);
        long next = Long.MAX_VALUE;
        if (rise.toInstant().toEpochMilli() > now) next = Math.min(next, rise.toInstant().toEpochMilli());
        if (set.toInstant().toEpochMilli() > now) next = Math.min(next, set.toInstant().toEpochMilli());
        if (next != Long.MAX_VALUE) return next;
        // Today's event times have passed; tomorrow's sunrise is the next daylight transition.
        if (tomorrowSunrise == null) return nextChange(city, now);
        return localNow.toLocalDate().plusDays(1).atTime(tomorrowSunrise).atZone(zone).toInstant().toEpochMilli();
    }
}
