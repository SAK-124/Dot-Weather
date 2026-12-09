package com.dotweather.app;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Bottom anchored sheet shared by the activity's settings, city, and preview panels. */
final class BottomSheet {
    final Dialog dialog;
    private final Context context;
    private final SheetUi ui;
    private int fixedContentHeight;
    private final LinearLayout container;
    Runnable doneAction;
    Runnable cancelAction;
    final ScrollView scroll;
    final LinearLayout body;

    BottomSheet(Context context, String title, int paper, int ink, int line, Typeface medium) {
        this.context = context;
        ui = new SheetUi(context, ink, line);
        dialog = new Dialog(context);
        scroll = new ScrollView(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int available = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED
                        ? Integer.MAX_VALUE : MeasureSpec.getSize(heightSpec);
                if (fixedContentHeight > 0) {
                    int height = Math.min(fixedContentHeight, available);
                    super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
                } else {
                    int height = Math.min(context.getResources().getDisplayMetrics().heightPixels * 62 / 100,
                            available);
                    super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST));
                }
            }
        };
        body = ui.column();

        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        container = ui.column();
        container.setPadding(ui.dp(22), ui.dp(12), ui.dp(22), ui.dp(18));
        container.setBackground(ui.surface(paper, Color.TRANSPARENT, 16));
        container.setFocusableInTouchMode(true);
        LinearLayout header = ui.row();
        header.addView(ui.label(title, 22, ink, medium), SheetUi.weighted(1));
        TextView done = ui.label("Done", 14, ink, medium);
        done.setPadding(ui.dp(11), 0, ui.dp(11), 0);
        done.setGravity(android.view.Gravity.CENTER);
        done.setMinimumHeight(ui.dp(44));
        done.setBackground(ui.touchSurface(Color.TRANSPARENT, line, 7));
        TouchFeedback.onClick(done, view -> {
            dialog.dismiss();
            if (doneAction != null) doneAction.run();
        });
        header.addView(done);
        container.addView(header, SheetUi.fillWrap());
        ui.rule(container, 8, 12);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        container.addView(scroll, SheetUi.fillWrap());
        dialog.setContentView(container);
        Window window = dialog.getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setGravity(Gravity.BOTTOM);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        window.setDimAmount(.46f);
        dialog.setOnCancelListener(ignored -> {
            if (cancelAction != null) cancelAction.run();
        });
    }

    void open() {
        dialog.show();
        dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    void pinAboveScroll(View view) {
        container.addView(view, container.indexOfChild(scroll), SheetUi.fillWrap());
    }

    void fixedContentHeight(float screenFraction) {
        fixedContentHeight = Math.round(context.getResources().getDisplayMetrics().heightPixels * screenFraction);
        scroll.requestLayout();
    }

}
