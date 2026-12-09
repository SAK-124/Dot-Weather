package com.dotweather.app;

import android.graphics.*;
import android.text.TextPaint;
import android.text.TextUtils;
import java.util.Locale;

/** Two printed instruments. All dimensions, cut lines and baselines share one uniform transform. */
final class ClockFace {
    final boolean abstractFace;
    final float w, h, scale, x0, y0, clockX, clockY, clockH, clockW;
    private final TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private static final Typeface MONO = Typeface.create("monospace", Typeface.BOLD);
    private static final Typeface DISPLAY = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    private static final Path ABSTRACT = outline();
    private static final Path BACK = back();
    private static final Path BOX = new Path();
    static {
        BOX.addRoundRect(12, 12, 588, 260, 42, 42, Path.Direction.CW);
    }

    ClockFace(float width, float height, boolean sculpted) {
        w = width;
        h = height;
        abstractFace = sculpted;
        float designH = sculpted ? 425 : 276;
        scale = Math.min(width / 600, height / designH);
        x0 = (width - 600 * scale) / 2;
        y0 = (height - designH * scale) / 2;
        clockX = sculpted ? 80 : 337;
        clockY = sculpted ? 326 : 66;
        clockH = sculpted ? 49 : 56;
        clockW = sculpted ? 164 : 208;
    }
    private static Path outline() {
        Path outline = new Path();
        outline.moveTo(18, 200);
        outline.quadTo(18, 189, 25, 178);
        outline.lineTo(83, 87);
        outline.quadTo(98, 63, 120, 63);
        outline.lineTo(207, 63);
        outline.cubicTo(227, 63, 229, 88, 249, 88);
        outline.lineTo(278, 88);
        outline.quadTo(290, 88, 302, 76);
        outline.lineTo(350, 30);
        outline.quadTo(370, 12, 395, 12);
        outline.lineTo(466, 12);
        outline.quadTo(489, 12, 506, 32);
        outline.lineTo(558, 91);
        outline.cubicTo(593, 126, 600, 170, 576, 211);
        outline.lineTo(490, 355);
        outline.quadTo(477, 385, 446, 385);
        outline.lineTo(235, 385);
        outline.cubicTo(222, 385, 222, 399, 208, 399);
        outline.lineTo(94, 399);
        outline.cubicTo(68, 399, 53, 383, 53, 359);
        outline.lineTo(53, 348);
        outline.cubicTo(53, 323, 18, 330, 18, 290);
        outline.close();
        return outline;
    }
    private static Path back() {
        Path back = new Path();
        back.moveTo(188, 250);
        back.lineTo(550, 192);
        back.lineTo(550, 305);
        back.quadTo(550, 324, 541, 335);
        back.lineTo(490, 397);
        back.quadTo(480, 412, 461, 412);
        back.lineTo(292, 412);
        back.quadTo(279, 412, 268, 399);
        back.close();
        return back;
    }

    Bitmap print(float density, WeatherPalette colors, DotGlyph.Icon icon, String city, String temp,
            String condition, String humidity, String wind, String time, String period, boolean drawTime,
            boolean metrics) {
        float d = Math.min(density, 1100 / Math.max(w, h));
        Bitmap b = Bitmap.createBitmap(
                Math.max(1, Math.round(w * d)), Math.max(1, Math.round(h * d)), Bitmap.Config.ARGB_8888);
        b.setDensity(Bitmap.DENSITY_NONE);
        Canvas c = new Canvas(b);
        c.scale(b.getWidth() / w, b.getHeight() / h);
        c.translate(x0, y0);
        c.scale(scale, scale);
        Path body = abstractFace ? ABSTRACT : BOX;
        if (abstractFace) {
            p.setColor(WeatherPalette.mix(colors.field(), colors.light(), .33f));
            p.setShadowLayer(6, 0, 5, 0x43000000);
            c.drawPath(BACK, p);
            p.clearShadowLayer();
        }
        p.setColor(colors.paper());
        p.setShadowLayer(6, 0, 5, 0x54000000);
        c.drawPath(body, p);
        p.clearShadowLayer();
        c.save();
        c.clipPath(body);
        p.setShader(new LinearGradient(35, 18, 580, 310, colors.paper(), colors.field(), Shader.TileMode.CLAMP));
        c.drawPath(body, p);
        p.setShader(null);
        Path diagonal = new Path();
        diagonal.moveTo(0, abstractFace ? 363 : 304);
        diagonal.lineTo(610, abstractFace ? 126 : 34);
        diagonal.lineTo(610, 450);
        diagonal.lineTo(0, 450);
        diagonal.close();
        p.setColor(WeatherPalette.mix(colors.paper(), colors.field(), .16f));
        c.drawPath(diagonal, p);
        c.restore();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.45f);
        p.setShader(new LinearGradient(0, 0, 180, 400, 0xc7ffffff, 0x26000000, Shader.TileMode.CLAMP));
        c.drawPath(body, p);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        brand(c, abstractFace ? 103 : 41, abstractFace ? 80 : 38, colors);
        if (abstractFace) {
            digits(c, temp, 61, 131, 103, 195, colors.ink());
            badge(c, 53, 253, 160, 36, condition, colors);
            text(c, city.toUpperCase(Locale.ROOT), 61, 309, 12, 174, colors.ink(), DISPLAY);
            if (icon != null) weather(c, icon, PosterGlyph.at(icon,0,false), colors);
            if (metrics) {
                line(c, 252, 330, 252, 367, colors);
                metric(c, true, 273, 357, humidity, colors);
                metric(c, false, 380, 357, wind, colors);
            }
        } else {
            line(c, 315, 39, 315, 232, colors);
            if (icon != null) weather(c, icon, PosterGlyph.at(icon,0,false), colors);
            text(c, city.toUpperCase(Locale.ROOT) + "  ▾", 339, 49, 18, 221, colors.ink(), DISPLAY);
            badge(c, 333, 137, 199, 26, condition, colors);
            digits(c, temp, 337, 180, 52, 110, colors.ink());
            if (metrics) {
                line(c, 454, 179, 454, 233, colors);
                metric(c, true, 470, 196, humidity, colors);
                metric(c, false, 470, 227, wind, colors);
            }
        }
        if (drawTime)
            clock(c, time, period, colors);
        return b;
    }

    void clock(Canvas c, String time, String period, WeatherPalette colors) {
        float reserve = period.isEmpty() ? 0 : (abstractFace ? 22 : 32);
        float s = Math.min(clockH / 80, (clockW - reserve) / AngularDigits.units(time));
        AngularDigits.draw(c, pWith(colors.ink()), time, clockX, clockY + (clockH - 80 * s), s);
        if (!period.isEmpty())
            text(c, period, clockX + AngularDigits.units(time) * s + 4, clockY + clockH - 2, abstractFace ? 10 : 18,
                    reserve, colors.ink(), DISPLAY);
    }
    private static final Typeface SYSTEM_DIGITS = Typeface.create("sans-serif-black", Typeface.BOLD);
    float systemClockSize(boolean fullDay) {
        p.setTypeface(SYSTEM_DIGITS);
        p.setTextSize(100);
        return Math.min(clockH * 1.28f, 100 * clockW / p.measureText(fullDay ? "88:88" : "88:88 PM"));
    }
    void systemClock(Bitmap preview, String time, String period, WeatherPalette colors) {
        Canvas c = new Canvas(preview);
        c.scale(preview.getWidth() / w, preview.getHeight() / h);
        c.translate(x0, y0);
        c.scale(scale, scale);
        float size = systemClockSize(period.isEmpty());
        p.setColor(colors.ink());
        p.setTextSize(size);
        c.drawText(period.isEmpty() ? time : time + " " + period, clockX, clockY - clockH * .09f - p.ascent(), p);
    }
    private Paint pWith(int color) {
        p.setColor(color);
        return p;
    }
    private void digits(Canvas c, String value, float x, float y, float height, float width, int ink) {
        float s = Math.min(height / 80, width / AngularDigits.units(value));
        AngularDigits.draw(c, pWith(ink), value, x, y + height - 80 * s, s);
    }
    private void brand(Canvas c, float x, float y, WeatherPalette colors) {
        for (int j = 0; j < 3; j++)
            for (int i = 0; i < 3; i++)
                c.drawCircle(x + i * 8, y + j * 8, 2.7f, pWith(i == 2 && j == 0 ? colors.accent() : colors.ink()));
        text(c, "DOT", x + 34, y + 5, 14, 68, colors.ink(), DISPLAY);
        text(c, "WEATHER", x + 34, y + 21, 14, 76, colors.ink(), DISPLAY);
    }
    private float glyphX() { return abstractFace ? 408 : 162; }
    private float glyphY() { return abstractFace ? 168 : 148; }
    // Keep the weather dots aligned to the same optical grid for both face shapes.
    private float pitch() { return abstractFace ? 11.25f : 8.2f; }

    Bitmap glyphLayer(float density, DotGlyph.Icon icon, MatrixFrame frame, WeatherPalette colors) {
        Bitmap bitmap = Bitmap.createBitmap(Math.max(1, Math.round(w*density)),
                Math.max(1, Math.round(h*density)), Bitmap.Config.ARGB_8888);
        bitmap.setDensity(Bitmap.DENSITY_NONE);
        Canvas canvas = new Canvas(bitmap);
        canvas.scale(bitmap.getWidth()/w, bitmap.getHeight()/h);
        canvas.translate(x0, y0);
        canvas.scale(scale, scale);
        weather(canvas, icon, frame, colors);
        return bitmap;
    }

    private void weather(Canvas c, DotGlyph.Icon icon, MatrixFrame f, WeatherPalette colors) {
        c.save();
        c.clipPath(abstractFace ? ABSTRACT : BOX);
        if (abstractFace) c.clipRect(240, 4, 590, 318);
        else {
            c.clipRect(12, 12, 314, 258);
            c.clipOutRect(35, 32, 116, 62);
        }
        float x = glyphX(), y = glyphY(), pitch = pitch();
        // Fit each entire celestial or precipitation silhouette inside the same optical window.
        for (int i = 0; i < f.levels.length; i++) {
            int v = f.levels[i] & 255;
            if (v == 0)
                continue;
            p.setColor(PosterGlyph.accent(icon, i) ? colors.light() : colors.ink());
            p.setAlpha(Math.round(255 * (float) Math.pow(v / 255f, .52)));
            c.drawCircle(x + (i % 31 - 15) * pitch, y + (i / 31 - 15) * pitch, pitch * .365f, p);
        }
        c.restore();
    }
    private void badge(Canvas c, float x, float y, float width, float height, String word, WeatherPalette colors) {
        Path tag = new Path();
        float cut = height * .26f;
        tag.moveTo(x + cut, y);
        tag.lineTo(x + width, y);
        tag.lineTo(x + width, y + height - cut);
        tag.lineTo(x + width - cut, y + height);
        tag.lineTo(x, y + height);
        tag.lineTo(x, y + cut);
        tag.close();
        c.drawPath(tag, pWith(colors.accent()));
        String label = word.toUpperCase(Locale.ROOT);
        float size = Math.min(height * .68f, 24);
        p.setTypeface(DISPLAY);
        p.setTextSize(size);
        size = Math.min(size, size * (width - 15) / Math.max(1, p.measureText(label)));
        text(c, label, x + 10, y + height * .51f + size * .34f, size, width - 13, colors.accentInk(), DISPLAY);
        p.setStrokeWidth(2.4f);
        for (int i = 0; i < 2; i++)
            c.drawLine(x + width + 10 + i * 6, y + height * .82f, x + width + 19 + i * 6, y + height * .18f,
                    pWith(colors.ink()));
    }
    private void line(Canvas c, int x, int y, int x2, int y2, WeatherPalette colors) {
        p.setColor(colors.ink());
        p.setAlpha(70);
        p.setStrokeWidth(1);
        c.drawLine(x, y, x2, y2, p);
    }
    private void metric(Canvas c, boolean wet, float x, float baseline, String value, WeatherPalette colors) {
        c.save();
        c.translate(x, baseline - 13);
        p.setColor(colors.ink());
        p.setStrokeWidth(1.7f);
        p.setStyle(Paint.Style.STROKE);
        if (wet) {
            Path drop = new Path();
            drop.moveTo(7, 0);
            drop.cubicTo(9, 5, 14, 9, 14, 13);
            drop.cubicTo(14, 21, 0, 21, 0, 13);
            drop.cubicTo(0, 9, 5, 4, 7, 0);
            c.drawPath(drop, p);
        } else {
            c.drawLine(0, 7, 15, 7, p);
            c.drawArc(11, 2, 18, 7, 176, 260, false, p);
            c.drawLine(1, 12, 16, 12, p);
            c.drawLine(4, 17, 10, 17, p);
        }
        p.setStyle(Paint.Style.FILL);
        c.restore();
        text(c, value, x + 24, baseline + 3, abstractFace ? 17 : 15, abstractFace ? 91 : 81, colors.ink(), DISPLAY);
    }
    private void text(
            Canvas c, String label, float x, float base, float size, float width, int ink, Typeface type) {
        p.setColor(ink);
        p.setTypeface(type);
        p.setTextSize(size);
        c.drawText(TextUtils.ellipsize(label, p, width, TextUtils.TruncateAt.END).toString(), x, base, p);
    }
}
