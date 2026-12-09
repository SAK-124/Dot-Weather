package com.dotweather.app;

record WeatherPalette(int paper, int field, int ink, int accent, int accentInk, int light, boolean dark) {
    static int mix(int a,int b,float t) {
        return android.graphics.Color.rgb(Math.round(((a>>16)&255)*(1-t)+((b>>16)&255)*t),
                Math.round(((a>>8)&255)*(1-t)+((b>>8)&255)*t),Math.round((a&255)*(1-t)+(b&255)*t));
    }
    static WeatherPalette blend(WeatherPalette a,WeatherPalette b,float t) {
        return new WeatherPalette(mix(a.paper,b.paper,t), mix(a.field,b.field,t),mix(a.ink,b.ink,t),
                mix(a.accent,b.accent,t),mix(a.accentInk,b.accentInk,t),mix(a.light,b.light,t),t<.5f?a.dark:b.dark);
    }
    static WeatherPalette of(DotGlyph.Icon sky) {
        return switch (sky) {
            case CLEAR ->
                new WeatherPalette(
                        0xffffbe13, 0xffffd033, 0xff191714, 0xffff6517, 0xff171511, 0xffff701c, false);
            case PARTLY_DAY ->
                new WeatherPalette(
                        0xfff6efdf, 0xffffd024, 0xff1a1918, 0xffff7317, 0xff161413, 0xffe45808, false);
            case NIGHT, PARTLY_NIGHT ->
                new WeatherPalette(
                        0xff161625, 0xff2c2c50, 0xfffaf1df, 0xffb9b1ff, 0xff171423, 0xffc4bdff, true);
            case SPARSE_DRIZZLE, DRIZZLING, DENSE_DRIZZLE, LIGHT_RAIN, RAINY, HEAVY_RAIN ->
                new WeatherPalette(
                        0xff122aba, 0xff1535d3, 0xfffaf9ee, 0xffffdf32, 0xff101725, 0xff42eadf, true);
            case LIGHT_SNOW, SNOWFALL, BLIZZARD ->
                new WeatherPalette(
                        0xffe4e6f6, 0xffcccef2, 0xff201c26, 0xffff694b, 0xff201821, 0xff4d54a8, false);
            case STORM, HAILSTORM, SEVERE_STORM ->
                new WeatherPalette(
                        0xff1e142e, 0xff3d2361, 0xfffcf7e9, 0xffffe322, 0xff18131c, 0xffffdf32, true);
            default ->
                new WeatherPalette(
                        0xffc6d4d9, 0xffdbe3df, 0xff20282b, 0xffff8922, 0xff172022, 0xff516973, false);
        };
    }
}
