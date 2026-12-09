package com.dotweather.app;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.util.List;

/** The strip follows fractional detents while its center highlight stays anchored. */
@android.annotation.SuppressLint("ViewConstructor") // Created for a live picker session.
final class PickerStrip extends FrameLayout {
    final List<String> names;
    final int original;
    int index;
    private final TextView[] labels = new TextView[5];
    private final int row;

    PickerStrip(Context context, List<String> names, int original) {
        super(context);
        this.names = names;
        this.original = original;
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
            TextView t = labels[i] = new TextView(context);
            t.setSingleLine();
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(dp(17), 0, dp(12), 0);
            t.setTextSize(14);
            t.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            addView(t, new LayoutParams(-1, row, Gravity.CENTER));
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
            labels[i].setText(at < 0 || at >= names.size() ? "" : names.get(at));
            labels[i].setTextColor(i == 2 ? 0xff211f1c : 0xffc6c6bf);
        }
        offset(0);
    }

    void offset(float fraction) {
        for (int i=0; i<labels.length; i++) labels[i].setTranslationY((i-2-fraction)*row);
    }
}
