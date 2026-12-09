package com.dotweather.app;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/** The sun and dots used beside the Dot Weather wordmark. */
final class DotWeatherMark {
    private static final Path SUN = new Path();
    private static final Path DOTS = new Path();
    private static final float[] RAYS = {
            600, 180, 600, 250,
            415, 255, 465, 305,
            735, 305, 785, 255,
            790, 440, 860, 440,
            735, 575, 785, 625
    };
    static {
        SUN.addCircle(600, 440, 125, Path.Direction.CW);
        Path cutout = new Path();
        cutout.addCircle(535, 510, 88, Path.Direction.CW);
        SUN.op(cutout, Path.Op.DIFFERENCE);
        for (int y = 510; y <= 790; y += 140)
            for (int x = 255; x <= 535; x += 140)
                DOTS.addCircle(x, y, 57, Path.Direction.CW);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    void draw(Canvas canvas, float left, float top, float width, int ink, int accent) {
        canvas.save();
        canvas.translate(left, top);
        float scale = width / 691f;
        canvas.scale(scale, scale);
        canvas.translate(-198, -156);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(accent);
        canvas.drawPath(SUN, paint);
        paint.setColor(ink);
        canvas.drawPath(DOTS, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(48);
        paint.setStrokeCap(Paint.Cap.ROUND);
        canvas.drawLines(RAYS, paint);
        canvas.restore();
    }
}
