package com.dotweather.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Random;

/** A stylized atmosphere whose color and motion follow the AQI. */
@android.annotation.SuppressLint("ViewConstructor")
final class AirQualityParticles extends View {
    private record Particle(float x, float y, float z, float phase, float pace, float colorOrder) {}

    private static final float GOOD_AQI = 50f;
    private static final float MAX_MOTION_AQI = 350f;
    private static final Particle[] PARTICLES = makeParticles();
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect visible = new Rect();
    private float severity;
    private int tint;
    private boolean available;
    private ValueAnimator shift;

    AirQualityParticles(Context context, int score) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        available = score >= 0;
        severity = severity(score);
        tint = AirQualitySummary.color(score);
    }

    void setScore(int score) {
        if (shift != null) shift.cancel();
        available = score >= 0;
        float target = severity(score);
        int targetTint = AirQualitySummary.color(score);
        if (!ValueAnimator.areAnimatorsEnabled()) {
            severity = target;
            tint = targetTint;
            invalidate();
            return;
        }
        float start = severity;
        int startTint = tint;
        shift = ValueAnimator.ofFloat(0, 1);
        shift.setDuration(450);
        shift.addUpdateListener(frame -> {
            float progress = (float) frame.getAnimatedValue();
            severity = start + (target - start) * progress;
            tint = WeatherPalette.mix(startTint, targetTint, progress);
            invalidate();
        });
        shift.start();
    }

    private static float severity(int score) {
        return Math.min(1, Math.max(0, score) / MAX_MOTION_AQI);
    }

    @Override protected void onDraw(Canvas canvas) {
        boolean moving = available && ValueAnimator.areAnimatorsEnabled() && isShown()
                && getWindowVisibility() == VISIBLE && getLocalVisibleRect(visible);
        double time = moving ? SystemClock.uptimeMillis() / 1000d : 0;
        float radius = Math.min(getWidth(), getHeight()) * .44f;
        // The whole sphere breathes at the same pace. Colored dots gain extra motion above Good.
        float aboveGood = Math.max(0, severity * MAX_MOTION_AQI - GOOD_AQI);
        float motion = (float) Math.sqrt(aboveGood / (MAX_MOTION_AQI - GOOD_AQI));
        float breathing = 1 + .066f * (float) Math.sin(time * 1.13);
        float coloredShare = available ? .05f + .88f * severity : 0;
        float centerX = getWidth() * .5f;
        float centerY = getHeight() * .5f;
        for (Particle particle : PARTICLES) {
            float depth = (particle.z() + 1) * .5f;
            float color = Math.max(0, Math.min(1, (coloredShare - particle.colorOrder()) * 30 + .5f));
            double phase = time * particle.pace() + particle.phase();
            float drift = .014f + color * (.009f + .035f * motion);
            float flutter = color * (.004f + .019f * motion);
            float x = particle.x() * breathing
                    + drift * (float) Math.sin(phase) + flutter * (float) Math.sin(phase * 3.1 + .8);
            float y = particle.y() * breathing
                    + drift * (float) Math.cos(phase * .83) + flutter * (float) Math.sin(phase * 4.3);
            float light = available ? .23f + .71f * depth : .25f;
            dot.setColor(WeatherPalette.mix(AirQualitySummary.SURFACE,
                    WeatherPalette.mix(AirQualitySummary.INK, tint, color), light));
            canvas.drawCircle(centerX + radius * x, centerY + radius * y,
                    radius * (.018f + .022f * depth) * (1 + .08f * color), dot);
        }
        if (moving) postInvalidateOnAnimation();
    }

    private final android.view.ViewTreeObserver.OnScrollChangedListener onScroll = () -> {
        if (getLocalVisibleRect(visible)) invalidate();
    };

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnScrollChangedListener(onScroll);
    }

    @Override protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnScrollChangedListener(onScroll);
        if (shift != null) shift.end();
        super.onDetachedFromWindow();
    }

    private static Particle[] makeParticles() {
        Random random = new Random(1543);
        Particle[] result = new Particle[156];
        // A golden-angle spiral spaces points around the sphere. A third sit deeper inside it.
        double goldenAngle = Math.PI * (3 - Math.sqrt(5));
        for (int i = 0; i < result.length; i++) {
            double z = 1 - 2 * (i + .5) / result.length;
            double ring = Math.sqrt(1 - z * z);
            double angle = goldenAngle * i + random.nextDouble() * .16;
            double distance = i % 3 == 0 ? .45 + .37 * random.nextDouble() : .87 + .13 * random.nextDouble();
            result[i] = new Particle((float) (ring * Math.cos(angle) * distance),
                    (float) (ring * Math.sin(angle) * distance), (float) (z * distance),
                    random.nextFloat() * 6.28f, .6f + random.nextFloat() * .95f, random.nextFloat());
        }
        Arrays.sort(result, Comparator.comparingDouble(Particle::z));
        return result;
    }
}
