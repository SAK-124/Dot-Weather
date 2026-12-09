package com.dotweather.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared context-bound view factories for activity panels and bottom sheets. */
final class SheetUi {
    private final Context context;
    private final int ink, line;

    SheetUi(Context context, int ink, int line) {
        this.context = context;
        this.ink = ink;
        this.line = line;
    }

    TextView label(String value, float size, int color, Typeface typeface) {
        TextView label = new TextView(context);
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        label.setIncludeFontPadding(false);
        if (typeface != null) label.setTypeface(typeface);
        return label;
    }

    void rule(LinearLayout parent, int top, int bottom) {
        View lineView = new View(context);
        lineView.setBackgroundColor(line);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, Math.max(1, dp(.65f)));
        params.topMargin = dp(top);
        params.bottomMargin = dp(bottom);
        parent.addView(lineView, params);
    }

    GradientDrawable surface(int fill, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setCornerRadius(dp(radius));
        drawable.setColor(fill);
        if (stroke != Color.TRANSPARENT) drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    RippleDrawable touchSurface(int fill, int stroke, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(fill == ink ? 0x3DFFFFFF : 0x29181A17),
                surface(fill, stroke, radius), surface(Color.WHITE, Color.TRANSPARENT, radius));
    }

    LinearLayout row() {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    LinearLayout column() {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    static LinearLayout.LayoutParams fillWrap() {
        return new LinearLayout.LayoutParams(-1, -2);
    }

    static LinearLayout.LayoutParams weighted(float weight) {
        return new LinearLayout.LayoutParams(0, -2, weight);
    }

    int dp(float dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }
}
