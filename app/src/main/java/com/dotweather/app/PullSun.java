package com.dotweather.app;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.ArrayList;
import java.util.Comparator;

final class PullSun extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ArrayList<DotGlyph.Cell> dots =
            new ArrayList<>(java.util.Arrays.asList(DotGlyph.Icon.CLEAR.cells));
    private float progress;
    private WeatherPalette palette = WeatherPalette.of(DotGlyph.Icon.CLEAR);
    PullSun(Context c) {
        super(c);
        dots.sort(Comparator.comparingDouble((DotGlyph.Cell p) -> Math.hypot(p.x(), p.y()))
                        .thenComparingDouble(p -> Math.atan2(p.y(), p.x())));
    }
    void theme(WeatherPalette p) {
        palette = p;
        invalidate();
    }
    void pull(float fraction) {
        progress = Math.min(1, Math.max(0, fraction));
        setContentDescription(progress == 1 ? "Release to refresh" : "Pull to refresh");
        invalidate();
    }
    @Override
    protected void onDraw(Canvas c) {
        float r = Math.min(getWidth(), getHeight()) * .48f, pitch = r / 11;
        float count = 1 + (dots.size() - 1) * progress;
        for (int i = 0; i < count; i++) {
            DotGlyph.Cell cell = dots.get(i);
            paint.setColor(cell.accent() ? WeatherPalette.mix(palette.ink(),palette.accent(),.46f) : palette.ink());
            paint.setAlpha(Math.round(255 * Math.min(1, count - i)));
            c.drawCircle(
                    getWidth() / 2f + cell.x() * pitch, getHeight() / 2f + cell.y() * pitch, .38f * pitch, paint);
        }
    }
}
