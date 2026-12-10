package com.dotweather.app;

import android.content.Context;
import android.graphics.Bitmap;

/** Builds the bitmap shown by widget style previews. */
final class WidgetPreviewRenderer {
    private final Context context;
    private final WeatherData data;

    WidgetPreviewRenderer(Context context, WeatherData data) {
        this.context = context;
        this.data = data;
    }

    Bitmap bitmap(int id, boolean clock, boolean sculpted) {
        WeatherData.City city = clock ? data.clockCity(id) : data.widgetCity(id);
        WeatherData.Reading reading = data.presented(data.reading(city));
        WeatherData.Forecast forecast = reading.forecast();
        if (clock) {
            DotGlyph.Icon icon = WeatherClock.sky(forecast);
            WeatherPalette palette = WeatherClock.palette(data, id, icon, sculpted);
            return WeatherClock.preview(context, id, sculpted, reading, city, palette,
                    data.clockMetrics(id, sculpted), data.angularClock(id) && WeatherClock.canTick(context));
        }
        WeatherData.Display display = data.display(id);
        String temperature = forecast == null ? "—" : display.degrees(forecast.temperature());
        String condition = forecast == null ? (reading.failed() ? "Weather unavailable" : "Loading weather…")
                : data.explorerMode() ? data.preview().name() : WeatherData.condition(forecast.code(), forecast.day());
        DotGlyph.Icon icon = forecast == null ? DotGlyph.Icon.LOADING : DotGlyph.icon(forecast.code(), forecast.day());
        return new WidgetArt(display).bitmap(640, city.name(), temperature, condition, icon.rest);
    }
}
