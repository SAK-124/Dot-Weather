package com.dotweather.app;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;
import java.util.function.IntPredicate;

/** The strip follows fractional detents while its center highlight stays anchored. */
@android.annotation.SuppressLint("ViewConstructor") // Created for a live picker session.
final class PickerStrip extends FrameLayout {
    final List<String> names;
    final int original;
    int index;
    private final TextView[] labels = new TextView[5];
    private final TextView[] badges = new TextView[labels.length];
    private final View[] rows = new View[labels.length];
    private final IntPredicate animated;
    private final int row;

    PickerStrip(Context context, List<String> names, int original, IntPredicate animated) {
        super(context);
        this.names = names;
        this.original = original;
        this.animated = animated;
        row = dp(32);
        setBackground(plate(0xff232425, 16));
        setClipToOutline(true);
        setElevation(dp(8));
        View band = new View(context);
        band.setBackground(plate(0xffffa45d, 10));
        LayoutParams slot = new LayoutParams(-1, row, Gravity.CENTER);
        slot.leftMargin = slot.rightMargin = dp(6);
        addView(band, slot);
        for (int i = 0; i < labels.length; i++) {
            LinearLayout line = new LinearLayout(context);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(dp(17), 0, dp(13), 0);
            rows[i] = line;
            TextView t = labels[i] = new TextView(context);
            t.setSingleLine();
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setTextSize(14);
            t.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            line.addView(t, new LinearLayout.LayoutParams(0, -1, 1));
            TextView badge = badges[i] = new TextView(context);
            badge.setText("Animated");
            badge.setTextSize(10);
            badge.setSingleLine(true);
            badge.setPadding(dp(5), 0, 0, 0);
            line.addView(badge);
            addView(line, new LayoutParams(-1, row, Gravity.CENTER));
        }
        select(original);
    }

    private GradientDrawable plate(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        return background;
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    void select(int value) {
        index = value;
        for (int i = 0; i < labels.length; i++) {
            int at = index + i - 2;
            boolean valid = at >= 0 && at < names.size();
            labels[i].setText(valid ? names.get(at) : "");
            labels[i].setTextColor(i == 2 ? 0xff211f1c : 0xffc6c6bf);
            badges[i].setVisibility(valid && animated.test(at) ? VISIBLE : GONE);
            badges[i].setTextColor(i == 2 ? 0xff382619 : 0xffc6c6bf);
        }
        offset(0);
    }

    void offset(float fraction) {
        for (int i = 0; i < rows.length; i++) rows[i].setTranslationY((i - 2 - fraction) * row);
    }
}
