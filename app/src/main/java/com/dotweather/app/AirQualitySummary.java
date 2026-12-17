package com.dotweather.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.FrameLayout;

/** The current reading and a gently moving illustration colored by the US AQI scale. */
@android.annotation.SuppressLint("ViewConstructor")
final class AirQualitySummary extends FrameLayout {
    static final int SURFACE = 0xff141618;
    static final int INK = 0xfff4f1e9;
    static final int MUTED = 0xffb5b6b3;
    static final int RULE = 0xff3c3e40;
    private static final Typeface MONO = Typeface.create("monospace", Typeface.NORMAL);
    private static final Typeface MONO_BOLD = Typeface.create("monospace", Typeface.BOLD);
    private static final int[] LIMITS = {50, 100, 150, 200, 300, 500};
    private static final int[] BAND_COLORS = {0xffa8cf4a, 0xffffc844, 0xffff9959, 0xffff7162, 0xffd99add, 0xffee8aa9};
    private static final String[] LABELS = {"Good", "Moderate", "Sensitive groups", "Unhealthy", "Very unhealthy", "Hazardous"};
    private static final String[] RANGES = {"0–50", "51–100", "101–150", "151–200", "201–300", "301+"};
    private static final int[] EXAMPLE_SCORES = {25, 75, 125, 175, 250, 360};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final String stamp;
    private final AirQualityParticles particles;
    private final Button previewKey;
    private int aqi;
    private String number;
    private String category;

    AirQualitySummary(Context context, int aqi, String stamp) {
        this(context, aqi, stamp, false);
    }

    AirQualitySummary(Context context) {
        this(context, EXAMPLE_SCORES[0], "PREVIEW · US AQI", true);
    }

    private AirQualitySummary(Context context, int aqi, String stamp, boolean preview) {
        super(context);
        this.stamp = stamp;
        density = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        particles = new AirQualityParticles(context, aqi);
        LayoutParams particleBounds = new LayoutParams(LayoutParams.MATCH_PARENT, px(126));
        particleBounds.topMargin = px(57);
        addView(particles, particleBounds);
        previewKey = preview ? new Button(context) : null;
        if (previewKey != null) {
            previewKey.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22ffffff), null,
                    new ColorDrawable(0xffffffff)));
            LayoutParams keyBounds = new LayoutParams(0, px(139), Gravity.RIGHT);
            keyBounds.topMargin = px(52);
            addView(previewKey, keyBounds);
            TouchFeedback.onClick(previewKey, view -> {
                int next = EXAMPLE_SCORES[(band(this.aqi) + 1) % EXAMPLE_SCORES.length];
                showScore(next);
                particles.setScore(next);
            });
        }
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        showScore(aqi);
    }

    private void showScore(int aqi) {
        this.aqi = aqi;
        number = aqi < 0 ? "—" : Integer.toString(aqi);
        category = AirQuality.category(aqi);
        String reading = "US AQI " + number + ", " + category;
        setContentDescription("Air quality, " + stamp + ". " + reading);
        if (previewKey != null) previewKey.setContentDescription("Cycle AQI preview. " + reading);
        invalidate();
    }

    private static int band(int score) {
        for (int i = 0; i < LIMITS.length - 1; i++) if (score <= LIMITS[i]) return i;
        return LIMITS.length - 1;
    }

    static int color(int score) {
        return score < 0 ? MUTED : BAND_COLORS[band(score)];
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        float dpWidth = width / density;
        boolean wide = dpWidth >= 610;
        LayoutParams bounds = (LayoutParams) particles.getLayoutParams();
        bounds.leftMargin = px(scoreEdge(dpWidth) + 4);
        bounds.rightMargin = px(keyWidth(dpWidth) + 4);
        if (previewKey != null) previewKey.getLayoutParams().width = px(keyWidth(dpWidth));
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(px(wide ? 211 : 202), MeasureSpec.EXACTLY));
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.save();
        canvas.scale(density, density);
        float width = getWidth() / density;
        boolean wide = width >= 610;
        float scoreEdge = scoreEdge(width);
        float keyEdge = width - keyWidth(width);
        text(canvas, "AIR QUALITY", 0, 29, wide ? 21 : 15, INK, MONO_BOLD, Paint.Align.LEFT);
        text(canvas, stamp, width, 29, wide ? 13 : 11, MUTED, MONO, Paint.Align.RIGHT);

        drawScore(canvas, scoreEdge - 8, wide);
        line(canvas, scoreEdge, 57, scoreEdge, 181);
        line(canvas, keyEdge, 57, keyEdge, 181);
        drawLegend(canvas, keyEdge + 9, width - keyEdge - 9, wide);
        canvas.restore();
    }

    private int px(float dp) {
        return Math.round(density * dp);
    }

    private static float scoreEdge(float width) {
        return width * (width >= 610 ? .22f : .25f);
    }

    private static float keyWidth(float width) {
        return width >= 610 ? Math.min(193, width * .24f) : Math.max(89, width * .28f);
    }

    private void drawScore(Canvas canvas, float width, boolean wide) {
        float scale = Math.min(wide ? .95f : .68f, width / AngularDigits.units(number));
        paint.setColor(INK);
        float numberY = wide ? 62 : 64;
        AngularDigits.draw(canvas, paint, number, 0, numberY, scale);
        float labelY = numberY + 80 * scale + 17;
        String name = category.toUpperCase(java.util.Locale.ROOT);
        if (aqi >= 101 && aqi <= 150) {
            scoreLabel(canvas, "UNHEALTHY", labelY, width);
            scoreLabel(canvas, "FOR SENSITIVE", labelY + 13, width);
            scoreLabel(canvas, "GROUPS", labelY + 26, width);
            labelY += 26;
        } else if (aqi >= 201 && aqi <= 300 && !wide) {
            scoreLabel(canvas, "VERY", labelY, width);
            scoreLabel(canvas, "UNHEALTHY", labelY + 13, width);
            labelY += 13;
        } else {
            scoreLabel(canvas, name, labelY, width);
        }
        paint.setColor(color(aqi));
        canvas.drawRoundRect(0, labelY + 10, Math.min(width, wide ? 75 : 53), labelY + 14, 1.5f, 1.5f, paint);
    }

    private void scoreLabel(Canvas canvas, String label, float y, float width) {
        float size = Math.min(15, width / (label.length() * .61f));
        text(canvas, label, 0, y, size, INK, MONO_BOLD, Paint.Align.LEFT);
    }

    private void drawLegend(Canvas canvas, float x, float width, boolean wide) {
        int active = aqi < 0 ? -1 : band(aqi);
        for (int i = 0; i < LABELS.length; i++) {
            float y = 65 + i * 21.5f;
            float labelX = x + 11;
            paint.setColor(BAND_COLORS[i]);
            canvas.drawCircle(x + 3, y - 3, i == active ? 3.5f : 2.8f, paint);
            String label = LABELS[i].toUpperCase(java.util.Locale.ROOT);
            float labelSize = Math.min(wide ? 12 : 10.5f, (width - 11) / (label.length() * .61f));
            text(canvas, label, labelX, y, labelSize, INK,
                    i == active ? MONO_BOLD : MONO, Paint.Align.LEFT);
            text(canvas, RANGES[i], labelX, y + 10, wide ? 10 : 9, MUTED, MONO, Paint.Align.LEFT);
        }
    }

    private void line(Canvas canvas, float x, float y, float endX, float endY) {
        paint.setColor(RULE);
        paint.setStrokeWidth(.7f);
        canvas.drawLine(x, y, endX, endY, paint);
    }

    private void text(Canvas canvas, String value, float x, float y, float size, int color, Typeface type, Paint.Align align) {
        paint.setColor(color);
        paint.setTypeface(type);
        paint.setTextSize(size);
        paint.setTextAlign(align);
        canvas.drawText(value, x, y, paint);
    }
}
