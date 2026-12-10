package com.dotweather.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** A daylight-aware weather stamp printed on the same dot grid as the overview. */
@android.annotation.SuppressLint("ViewConstructor") // Created with the represented condition.
final class ForecastArt extends View {
    private DotGlyph.Icon icon;
    private MatrixFrame pixels;
    private WeatherPalette colors;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wedge = new Path();
    private final boolean hero;

    ForecastArt(Context context, int code, boolean day, boolean hero) {
        super(context);
        this.hero = hero;
        setCondition(code, day);
        colors = WeatherPalette.of(icon);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setCondition(int code, boolean day) {
        DotGlyph.Icon next = DotGlyph.icon(code, day);
        if (icon == next) return;
        icon = next;
        pixels = PosterGlyph.at(icon, 0, false);
        invalidate();
    }

    void setPalette(WeatherPalette palette) {
        colors = palette;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), size = Math.min(w, h);
        ink.setColor(colors.field());
        if (hero) {
            wedge.reset();
            wedge.moveTo(w * .3f, 0);
            wedge.lineTo(w, 0);
            wedge.lineTo(w, h);
            wedge.lineTo(0, h);
            wedge.close();
            c.drawPath(wedge, ink);
            ink.setColor(colors.accent());
            for (int i = 0; i < 3; i++) {
                float x = w * .78f + i * size * .071f;
                c.drawLine(x, h * .93f, x + size * .045f, h * .83f, ink);
            }
        } else
            c.drawRoundRect(0, 0, w, h, size * .27f, size * .27f, ink);
        float pitch = size / (hero ? 23f : 29f);
        for (int i = 0; i < pixels.levels.length; i++) {
            int level = pixels.levels[i] & 255;
            if (level == 0)
                continue;
            ink.setColor(PosterGlyph.accent(icon, i) ? colors.light() : colors.ink());
            ink.setAlpha(Math.round(255 * (float) Math.pow(level / 255f, .42)));
            c.drawCircle(w * .5f + (i % 31 - 15) * pitch, h * .5f + (i / 31 - 15) * pitch, pitch * .39f, ink);
        }
    }
}
