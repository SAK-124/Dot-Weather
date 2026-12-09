package com.dotweather.app;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/** A fixed-width, chamfer-cut numeral set. Counters are cut from the same outlines. */
final class AngularDigits {
    private static final String[] SHAPES = {"9,0 47,0 56,9 56,71 47,80 9,80 0,71 0,9|15,15 41,15 41,65 15,65",
            "10,13 27,0 41,0 41,80 25,80 25,21 10,31",
            "9,0 47,0 56,9 56,35 15,60 15,65 56,65 56,80 0,80 0,52 41,27 41,15 15,15 15,24 0,24 0,9",
            "8,0 47,0 56,9 56,32 48,40 56,48 56,71 47,80 8,80 0,72 0,58 15,58 15,65 41,65 41,48 17,48 17,33 "
            + "41,33 41,15 15,15 15,22 0,22 0,8",
            "26,0 45,0 45,46 56,46 56,61 45,61 45,80 30,80 30,61 0,61 0,44|14,46 30,46 30,18",
            "0,0 56,0 56,15 15,15 15,31 46,31 56,41 56,71 47,80 8,80 0,72 0,59 15,59 15,65 41,65 41,46 0,46",
            "9,0 48,0 56,8 56,22 41,22 41,15 15,15 15,32 47,32 56,41 56,71 47,80 9,80 0,71 0,9|15,47 41,47 "
            + "41,65 15,65",
            "0,0 56,0 56,16 27,80 10,80 40,15 0,15",
            "9,0 47,0 56,9 56,32 49,39 56,46 56,71 47,80 9,80 0,71 0,46 7,39 0,32 0,9|15,15 41,15 41,32 "
            + "15,32|15,47 41,47 41,65 15,65",
            "9,0 47,0 56,9 56,71 47,80 8,80 0,72 0,59 15,59 15,65 41,65 41,48 9,48 0,39 0,9|15,15 41,15 "
            + "41,33 15,33",
            "0,34 27,34 27,46 0,46",
            "7,0 19,0 26,7 26,19 19,26 7,26 0,19 0,7|9,7 17,7 19,9 19,17 17,19 9,19 7,17 7,9"};
    private static final Path[] PATHS = new Path[SHAPES.length];
    static {
        for (int i = 0; i < PATHS.length; i++) {
            Path path = new Path();
            path.setFillType(Path.FillType.EVEN_ODD);
            for (String contour : SHAPES[i].split("\\|")) {
                boolean isFirstPoint = true;
                for (String coordinate : contour.split(" ")) {
                    String[] coordinates = coordinate.split(",");
                    int x = Integer.parseInt(coordinates[0]), y = Integer.parseInt(coordinates[1]);
                    if (isFirstPoint)
                        path.moveTo(x, y);
                    else
                        path.lineTo(x, y);
                    isFirstPoint = false;
                }
                path.close();
            }
            PATHS[i] = path;
        }
    }
    static float units(String value) {
        float width = 0;
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            width += character == ':' ? 22 : character == '-' || character == '—' || character == '°' ? 34 : 62;
        }
        return Math.max(1, width - 5);
    }
    static void draw(Canvas c, Paint p, String reading, float x, float y, float scale) {
        c.save();
        c.translate(x, y);
        c.scale(scale, scale);
        for (int i = 0; i < reading.length(); i++) {
            char character = reading.charAt(i);
            if (character == ':') {
                c.drawRect(3, 20, 15, 32, p);
                c.drawRect(3, 50, 15, 62, p);
                c.translate(22, 0);
                continue;
            }
            int index = character == '°' ? 11 : character == '-' || character == '—' ? 10 : character - '0';
            if (index < 0 || index >= PATHS.length) continue;
            c.drawPath(PATHS[index], p);
            c.translate(index == 10 ? 34 : 62, 0);
        }
        c.restore();
    }
}
