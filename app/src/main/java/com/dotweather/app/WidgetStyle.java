package com.dotweather.app;

import java.util.Arrays;
import java.util.List;

enum WidgetStyle {
    SCULPT("Sculpt clock", "Abstract", TileClock.class, -3103, null),
    PANEL("Panel clock", "Rectangle", WeatherClock.class, -3102, null),
    GLASS("Glass", null, WeatherWidget.class, -3104, WeatherData.Face.GLASS),
    SOLID("Solid", null, WeatherWidget.class, -3105, WeatherData.Face.SOLID),
    COMPACT("Compact", null, WeatherWidget.class, -3106, WeatherData.Face.COMPACT);

    final String title;
    final String shape;
    final Class<?> provider;
    final int settingsId;
    final WeatherData.Face face;

    WidgetStyle(String title, String shape, Class<?> provider, int settingsId, WeatherData.Face face) {
        this.title = title;
        this.shape = shape;
        this.provider = provider;
        this.settingsId = settingsId;
        this.face = face;
    }

    boolean clock() { return face == null; }
    boolean sculpted() { return this == SCULPT; }

    static List<WidgetStyle> legacyStyles() {
        return Arrays.asList(GLASS, SOLID, COMPACT);
    }

    static WidgetStyle legacy(WeatherData.Face face) {
        return switch (face) {
            case GLASS -> GLASS;
            case SOLID -> SOLID;
            case COMPACT -> COMPACT;
        };
    }

    static WeatherData.Face faceForSettings(int id, WeatherData.Face fallback) {
        if (id == GLASS.settingsId) return GLASS.face;
        if (id == SOLID.settingsId) return SOLID.face;
        if (id == COMPACT.settingsId) return COMPACT.face;
        return fallback;
    }
}
