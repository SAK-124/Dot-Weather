package com.dotweather.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.view.Gravity;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.LinearLayout;

/** A row of choices with one dotted outline that moves between them. */
final class DotChoices extends LinearLayout {
    private static final int DOT_COUNT = 32;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final float outlineWidth;
    private final float outlineHeight;
    private final float[] points = new float[DOT_COUNT * 2];
    private int selected;
    private float progress = 1f, startX;
    private ValueAnimator motion;

    DotChoices(Context context, int selected, int color, int width, int height) {
        super(context);
        this.selected = selected;
        density = getResources().getDisplayMetrics().density;
        outlineWidth = width * density;
        outlineHeight = height * density;
        paint.setColor(color);
        paint.setAlpha(170);
        setGravity(Gravity.CENTER_VERTICAL);
    }

    void addOption(View view, String label, Runnable onSelect) {
        int index = getChildCount();
        view.setContentDescription(label);
        view.setSelected(index == selected);
        view.setFocusable(true);
        view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        TouchFeedback.onClick(view, v -> {
            if (index == selected) return;
            moveTo(index);
            onSelect.run();
        });
        addView(view, new LayoutParams(0, -2, 1));
    }

    private float centerX(int index) {
        View option = getChildAt(index);
        return (option.getLeft() + option.getRight()) * .5f;
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        float halfWidth = Math.max(0, Math.min(outlineWidth, width / 2f - 10 * density)) * .5f;
        float halfHeight = Math.min(outlineHeight, height - 4 * density) * .5f;
        Path outline = new Path();
        // The control points flatten the sides without making sharp corners.
        outline.moveTo(0, -halfHeight);
        outline.cubicTo(.85f * halfWidth, -halfHeight, halfWidth, -.85f * halfHeight, halfWidth, 0);
        outline.cubicTo(halfWidth, .85f * halfHeight, .85f * halfWidth, halfHeight, 0, halfHeight);
        outline.cubicTo(-.85f * halfWidth, halfHeight, -halfWidth, .85f * halfHeight, -halfWidth, 0);
        outline.cubicTo(-halfWidth, -.85f * halfHeight, -.85f * halfWidth, -halfHeight, 0, -halfHeight);
        outline.close();
        PathMeasure distance = new PathMeasure(outline, true);
        float[] point = new float[2];
        for (int i = 0; i < DOT_COUNT; i++) {
            distance.getPosTan(i * distance.getLength() / DOT_COUNT, point, null);
            points[2 * i] = point[0];
            points[2 * i + 1] = point[1];
        }
    }

    private void moveTo(int index) {
        float destination = centerX(selected);
        startX = progress < 1 ? startX + (destination - startX) * ease(progress) : destination;
        if (motion != null) motion.cancel();
        getChildAt(selected).setSelected(false);
        selected = index;
        getChildAt(selected).setSelected(true);
        if (!ValueAnimator.areAnimatorsEnabled()) {
            progress = 1;
            invalidate();
            return;
        }
        progress = 0;
        motion = ValueAnimator.ofFloat(0, 1);
        motion.setDuration(360);
        motion.setInterpolator(new LinearInterpolator());
        motion.addUpdateListener(animator -> {
            progress = (float) animator.getAnimatedValue();
            invalidate();
        });
        motion.start();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (getChildCount() == 0) return;
        float centerY = getHeight() * .5f;
        float targetX = centerX(selected);
        for (int i = 0; i < DOT_COUNT; i++) {
            float delay = ((i * 7) % 11) * .011f;
            float t = ease(Math.max(0, Math.min(1, (progress - delay) / .88f)));
            float arc = 4 * t * (1 - t);
            float x = targetX + (startX - targetX) * (1 - t) + points[2 * i];
            float y = centerY + points[2 * i + 1] + ((i % 5) - 2) * density * 3 * arc;
            canvas.drawCircle(x, y, 1.18f * density, paint);
        }
    }

    private float ease(float t) { return t * t * (3 - 2 * t); }

    @Override
    protected void onDetachedFromWindow() {
        if (motion != null) motion.cancel();
        progress = 1;
        super.onDetachedFromWindow();
    }
}
