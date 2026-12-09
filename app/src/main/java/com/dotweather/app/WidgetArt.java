package com.dotweather.app;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.Locale;
import java.util.Random;

final class WidgetArt {
    static final int WIDTH = 640;
    static final int HEIGHT = 390;
    private static final Typeface MONO = Typeface.create("monospace", Typeface.NORMAL);
    private static final Typeface SANS = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final Path GLASS_BODY = glassBody();
    private static final Path SOLID_BODY = solidBody();
    private static final Path COMPACT_BODY = compactBody();
    private static final Path GLASS_TAB = glassTab();
    private static final Path SOLID_TAB = solidTab();
    private static final Path COMPACT_TAB = compactTab();
    private static final Bitmap GRAIN = grain();

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final DotGlyph glyph = new DotGlyph();
    private final WeatherData.Display display;
    private final boolean compact;
    private final boolean solid;
    private final float lensX;
    private final float lensY;
    private final float lensRadius;
    private final float pitch;
    private final Bitmap hardware;

    WidgetArt(WeatherData.Display display) {
        this.display = display;
        compact = display.face() == WeatherData.Face.COMPACT;
        solid = display.face() == WeatherData.Face.SOLID;
        lensX = compact ? 463 : solid ? 469 : 449;
        lensY = compact ? 179 : solid ? 174 : 184;
        lensRadius = compact ? 132 : solid ? 110 : 122;
        pitch = compact ? 8.25f : solid ? 6.8f : 7.6f;
        hardware = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        drawHardware(new Canvas(hardware));
    }

    static int heightForWidth(int width) {
        return Math.max(1, (int) Math.ceil(width * (HEIGHT / (double) WIDTH)));
    }

    Bitmap bitmap(int width, String city, String temperature, String condition, MatrixFrame frame) {
        Bitmap bitmap = newRenderBitmap(width);
        draw(new Canvas(bitmap), 0, 0, width / (float) WIDTH, city, temperature, condition, frame);
        return bitmap;
    }

    private int lensCenterX(int width) { return Math.round(lensX * width / WIDTH); }
    private int lensCenterY(int width) { return Math.round(lensY * width / WIDTH); }

    Bitmap lightMask(int width, MatrixFrame frame) {
        // All images have the same intrinsic dimensions, density and fitting transform.
        // A launcher can resize or letterbox the entire stack without displacing the LEDs.
        Bitmap mask = Bitmap.createBitmap(width, heightForWidth(width), Bitmap.Config.ALPHA_8);
        mask.setDensity(Bitmap.DENSITY_NONE);
        glyph.drawFrame(new Canvas(mask), lensCenterX(width), lensCenterY(width),
                matrixPitch(width / (float) WIDTH), Color.WHITE, frame);
        return mask;
    }

    private Bitmap newRenderBitmap(int width) {
        Bitmap bitmap = Bitmap.createBitmap(width, heightForWidth(width), Bitmap.Config.ARGB_8888);
        bitmap.setDensity(Bitmap.DENSITY_NONE);
        return bitmap;
    }

    void draw(Canvas canvas, float x, float y, float scale, String city, String temperature, String condition,
              MatrixFrame frame) {
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(scale, scale);
        paint.setColor(Color.WHITE);
        canvas.drawBitmap(hardware, 0, 0, paint);
        if (!compact) wideReadout(canvas, city, temperature, condition);
        canvas.restore();
        if (compact) {
            glyph.temperature(canvas, temperature, x + 260 * scale, y + 182 * scale, scale, display.temperatureInk());
            if (display.compactDetails()) {
                glyph.label(canvas, city, x + 152 * scale, y + 86 * scale, scale, display.temperatureInk());
                glyph.label(canvas, condition, x + 152 * scale, y + 265 * scale, scale, display.temperatureInk());
            }
        }
        int spacing = matrixPitch(scale);
        int cx = Math.round(x + lensX * scale);
        int cy = Math.round(y + lensY * scale);
        glyph.inactiveGrid(canvas, cx, cy, spacing, display.unlit());
        if (frame != null) glyph.drawFrame(canvas, cx, cy, spacing, display.lit(), frame);
    }

    private int matrixPitch(float scale) {
        int spacing = Math.round(pitch * scale);
        int available = (int) ((lensRadius * scale - 1.5f) / DotGlyph.MATRIX_EDGE);
        return Math.max(1, Math.min(spacing, available));
    }

    private void wideReadout(Canvas canvas, String city, String temperature, String condition) {
        int ink = 0xFF191A1A;
        String label = city.toUpperCase(Locale.ROOT);
        float inset = solid ? 79 : 71;
        float cityBaseline = solid ? 114 : 122;
        text(canvas, label, inset, cityBaseline, 27, 187, MONO, ink);
        Path arrow = new Path();
        float x = inset + 203;
        float y = cityBaseline - 11;
        arrow.moveTo(x, y);
        arrow.lineTo(x + 20, y - 9);
        arrow.lineTo(x + 12, y + 11);
        arrow.lineTo(x + 9, y + 4);
        arrow.close();
        canvas.drawPath(arrow, paint);
        text(canvas, temperature, inset - 4, solid ? 225 : 241, 90, 252, SANS, ink);
        text(canvas, condition, inset + 1, solid ? 290 : 294, 23, 248, MONO, ink);
    }

    private void text(Canvas canvas, String value, float x, float y, float size, float maxWidth,
                      Typeface typeface, int color) {
        paint.setTypeface(typeface);
        paint.setColor(color);
        paint.setTextSize(size);
        if (paint.measureText(value) > maxWidth) {
            int end = paint.breakText(value, true, maxWidth - paint.measureText("…"), null);
            if (end > 0 && Character.isHighSurrogate(value.charAt(end - 1))) end--;
            value = value.substring(0, end) + "…";
        }
        canvas.drawText(value, x, y, paint);
    }

    private void drawHardware(Canvas canvas) {
        boolean glass = display.face() == WeatherData.Face.GLASS;
        Path body = compact ? COMPACT_BODY : solid ? SOLID_BODY : GLASS_BODY;
        Path tab = compact ? COMPACT_TAB : solid ? SOLID_TAB : GLASS_TAB;
        int accent = display.accent();
        float r = lensRadius;

        shadow(canvas, body, glass ? 0x52000000 : 0x94000000, 15, 10);
        drawTab(canvas, body, tab, accent, glass);

        paint.setColor(Color.WHITE);
        if (glass) {
            gradient(body, canvas, 105, 36, 525, 365,
                    0xB4AEB5BA, 0xABA5ACB0, 0xC5A9AFB2, 0xD8C4C2C0);
            paint.setShader(new RadialGradient(178, 78, 315, 0x15FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            canvas.drawPath(body, paint);
            paint.setShader(new RadialGradient(539, 350, 60,
                    DotGlyph.mix(accent, 0x00FFFFFF, .62f), accent & 0x00FFFFFF, Shader.TileMode.CLAMP));
            canvas.drawPath(body, paint);
            paint.setShader(null);
        } else if (solid) {
            gradient(body, canvas, 69, 27, 563, 340, 0xFFDFDCD7, 0xFFCDC9C5, 0xFFCECAC5, 0xFFDEDBD6);
        } else {
            gradient(body, canvas, 103, 31, 501, 352, 0xFFD4D0CF, 0xFFCBC7C6, 0xFFC8C4C3, 0xFFCECAC8);
        }

        paint.setShader(new BitmapShader(GRAIN, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        canvas.drawPath(body, paint);
        paint.setShader(null);
        bevel(canvas, body, glass);
        if (glass) rim(canvas, body, 26, 372, 0xE5FFFFFF, 0xC3FAF7F4, 1.8f);
        else rim(canvas, body, 18, solid ? 339 : 345, 0xF7FFFFFF, 0xAB666260, 2.2f);

        drawLensWell(canvas, body, glass, r);
        drawLens(canvas, r, glass);
        drawFaceScrews(canvas);
    }

    private void drawTab(Canvas canvas, Path body, Path tab, int accent, boolean glass) {
        canvas.save();
        if (glass) canvas.clipOutPath(body);
        shadow(canvas, tab, 0x9D000000, 9, 7);
        paint.setColor(Color.WHITE);
        gradient(tab, canvas, 320, 305, 567, 377,
                DotGlyph.mix(accent, Color.BLACK, .36f), accent, DotGlyph.mix(accent, Color.WHITE, .11f));
        float tabTop = solid ? 270 : 302;
        gradient(tab, canvas, 0, tabTop, 0, tabTop + 59, 0xA0000000, 0x30000000, Color.TRANSPARENT);
        rim(canvas, tab, tabTop, tabTop + 72, 0x5CFFFFFF, 0xB6000000, 2.5f);
        screw(canvas, compact ? 337 : solid ? 549 : 543, compact ? 339 : solid ? 316 : 347, compact ? 17 : 12.5f);
        canvas.restore();
    }

    private void drawLensWell(Canvas canvas, Path body, boolean glass, float r) {
        canvas.save();
        canvas.clipPath(body);
        float wellRadius = r + (glass ? 35 : 12);
        paint.setShader(new RadialGradient(lensX, lensY + (glass ? 5 : 2), wellRadius,
                new int[]{Color.TRANSPARENT, 0xC0000000, glass ? 0x37000000 : 0x1E000000, Color.TRANSPARENT},
                new float[]{(r - 5) / wellRadius, (r + .5f) / wellRadius,
                        (r + (glass ? 9 : 5)) / wellRadius, 1}, Shader.TileMode.CLAMP));
        canvas.drawCircle(lensX, lensY + (glass ? 5 : 2), wellRadius, paint);
        paint.setShader(null);
        canvas.restore();
    }

    private void drawLens(Canvas canvas, float r, boolean glass) {
        int lens = display.lens();
        paint.setShader(new RadialGradient(lensX - r * .40f, lensY - r * .51f, r * 1.8f,
                new int[]{DotGlyph.mix(lens, Color.WHITE, .041f), lens, DotGlyph.mix(lens, Color.BLACK, .29f)},
                new float[]{0, .56f, 1}, Shader.TileMode.CLAMP));
        canvas.drawCircle(lensX, lensY, r, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(glass ? 1.5f : 2.1f);
        paint.setShader(new LinearGradient(lensX, lensY - r, lensX, lensY + r,
                new int[]{0xBF151415, 0x665B5655, 0xC6F7F4EE}, new float[]{0, .51f, 1}, Shader.TileMode.CLAMP));
        canvas.drawCircle(lensX, lensY, r + .9f, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawFaceScrews(Canvas canvas) {
        if (compact) {
            screw(canvas, 123, 93, 15.5f);
            screw(canvas, 123, 272, 15.5f);
        } else if (solid) {
            screw(canvas, 71, 309, 11.5f);
            screw(canvas, 547, 72, 11.5f);
        } else {
            screw(canvas, 68, 340, 12.5f);
            screw(canvas, 538, 68, 12.5f);
        }
    }

    private void bevel(Canvas canvas, Path body, boolean glass) {
        canvas.save();
        canvas.clipPath(body);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(glass ? 13 : 6);
        paint.setMaskFilter(new BlurMaskFilter(glass ? 10 : 3, BlurMaskFilter.Blur.NORMAL));
        paint.setShader(new LinearGradient(0, 20, 0, 371,
                new int[]{glass ? 0xB8FFFFFF : 0xF0FFFFFF, 0x4AFFFFFF, 0x02FFFFFF,
                        glass ? 0xA8F5F6F7 : 0x8A635E5B},
                new float[]{0, .15f, .64f, 1}, Shader.TileMode.CLAMP));
        canvas.drawPath(body, paint);
        paint.setShader(null);
        paint.setMaskFilter(null);
        paint.setStyle(Paint.Style.FILL);
        canvas.restore();
    }

    private void screw(Canvas canvas, float x, float y, float radius) {
        paint.setColor(0x84000000);
        canvas.drawCircle(x, y + 1.5f, radius + 1.3f, paint);
        paint.setColor(Color.WHITE);
        paint.setShader(new RadialGradient(x - radius * .23f, y - radius * .38f, radius * 1.55f,
                new int[]{0xFFF1F0ED, 0xFFE2E2DF, 0xFF898A86, 0xFF575856},
                new float[]{0, .38f, .73f, 1}, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, radius, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f);
        paint.setShader(new LinearGradient(x, y - radius, x, y + radius,
                0xC8FFFFFF, 0xDF262726, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, radius - .65f, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        Path socket = new Path();
        for (int i = 0; i < 48; i++) {
            double angle = i * Math.PI / 24 - Math.PI * .5;
            float distance = radius * (.40f + .16f * (float) Math.cos(i * Math.PI / 6));
            float px = x + (float) Math.cos(angle) * distance;
            float py = y + (float) Math.sin(angle) * distance;
            if (i == 0) socket.moveTo(px, py);
            else socket.lineTo(px, py);
        }
        socket.close();
        paint.setColor(0xA5FFFFFF);
        canvas.save();
        canvas.translate(0, 1.8f);
        canvas.drawPath(socket, paint);
        canvas.restore();
        paint.setColor(Color.WHITE);
        paint.setShader(new LinearGradient(x, y - radius, x, y + radius, 0xFF161A19, 0xFF737571, Shader.TileMode.CLAMP));
        canvas.drawPath(socket, paint);
        paint.setShader(null);
    }

    private void shadow(Canvas canvas, Path path, int color, float radius, float offset) {
        canvas.save();
        canvas.clipOutPath(path);
        paint.setColor(Color.BLACK);
        paint.setShadowLayer(radius, 2, offset, color);
        canvas.drawPath(path, paint);
        paint.clearShadowLayer();
        canvas.restore();
    }

    private void gradient(Path path, Canvas canvas, float x, float y, float x2, float y2, int... colors) {
        paint.setShader(new LinearGradient(x, y, x2, y2, colors, null, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);
        paint.setShader(null);
    }

    private void rim(Canvas canvas, Path path, float top, float bottom, int bright, int dark, float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setShader(new LinearGradient(0, top, 0, bottom, new int[]{bright, 0x42FFFFFF, dark},
                new float[]{0, .57f, 1}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
    }

    private static Path glassBody() {
        Path path = new Path();
        path.moveTo(94, 49);
        path.lineTo(314, 49);
        path.cubicTo(342, 49, 351, 38, 378, 27);
        path.cubicTo(406, 15, 431, 13, 451, 15);
        path.cubicTo(539, 15, 614, 89, 614, 181);
        path.cubicTo(614, 272, 546, 347, 457, 350);
        path.cubicTo(426, 351, 417, 345, 405, 352);
        path.cubicTo(392, 360, 383, 371, 352, 372);
        path.lineTo(94, 372);
        path.cubicTo(53, 372, 23, 340, 23, 299);
        path.lineTo(23, 121);
        path.cubicTo(23, 80, 54, 49, 94, 49);
        path.close();
        return path;
    }

    private static Path solidBody() {
        Path path = new Path();
        path.moveTo(106, 46);
        path.lineTo(378, 46);
        path.cubicTo(390, 46, 404, 36, 422, 31);
        path.cubicTo(447, 23, 477, 21, 502, 30);
        path.cubicTo(570, 50, 618, 104, 620, 169);
        path.cubicTo(622, 251, 558, 314, 477, 317);
        path.cubicTo(453, 318, 431, 314, 421, 310);
        path.cubicTo(412, 307, 405, 320, 390, 328);
        path.cubicTo(381, 334, 365, 339, 347, 339);
        path.lineTo(103, 339);
        path.cubicTo(62, 339, 29, 308, 29, 265);
        path.lineTo(29, 120);
        path.cubicTo(29, 78, 63, 46, 106, 46);
        path.close();
        return path;
    }

    private static Path compactBody() {
        Path path = new Path();
        path.moveTo(141, 58);
        path.lineTo(343, 58);
        path.cubicTo(357, 58, 365, 54, 379, 44);
        path.cubicTo(401, 28, 428, 17, 457, 17);
        path.cubicTo(546, 17, 619, 89, 619, 179);
        path.cubicTo(619, 268, 548, 346, 457, 346);
        path.cubicTo(427, 343, 408, 334, 391, 329);
        path.cubicTo(384, 327, 380, 328, 374, 335);
        path.cubicTo(372, 314, 366, 305, 349, 305);
        path.lineTo(141, 305);
        path.cubicTo(75, 305, 24, 250, 24, 182);
        path.cubicTo(24, 113, 77, 58, 141, 58);
        path.close();
        return path;
    }

    private static Path glassTab() {
        Path tab = new Path();
        tab.moveTo(480, 304);
        tab.lineTo(553, 280);
        tab.cubicTo(565, 297, 572, 315, 576, 335);
        tab.cubicTo(583, 365, 552, 385, 528, 369);
        tab.cubicTo(507, 356, 490, 336, 480, 304);
        tab.close();
        return tab;
    }

    private static Path solidTab() {
        Path path = new Path();
        path.moveTo(487, 286);
        path.lineTo(560, 253);
        path.cubicTo(578, 271, 584, 298, 579, 316);
        path.cubicTo(574, 337, 552, 349, 532, 337);
        path.cubicTo(512, 327, 495, 310, 487, 286);
        path.close();
        return path;
    }

    private static Path compactTab() {
        Path tab = new Path();
        tab.moveTo(238, 291);
        tab.lineTo(342, 290);
        tab.cubicTo(363, 289, 379, 311, 379, 338);
        tab.cubicTo(379, 362, 365, 378, 341, 378);
        tab.cubicTo(324, 378, 312, 368, 302, 356);
        tab.cubicTo(284, 336, 267, 310, 238, 291);
        tab.close();
        return tab;
    }

    private static Bitmap grain() {
        int width = 192;
        int height = 113;
        int[] pixels = new int[width * height];
        Random random = new Random(71);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int sample = random.nextInt(11) - 5;
                pixels[y * width + x] = (Math.abs(sample) << 24) | (sample > 0 ? 0xFFFFFF : 0);
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
    }
}
