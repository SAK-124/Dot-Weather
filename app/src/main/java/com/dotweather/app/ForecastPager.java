package com.dotweather.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ScrollView;

/** Owns the touch sequence only once its initial region and direction resolve to a weather gesture. */
@android.annotation.SuppressLint("ViewConstructor") // Built with navigation callbacks.
final class ForecastPager extends FrameLayout {
    interface Actions {
        void prepareDetails();
        void refresh();
        boolean refreshing();
        void pageChanged(boolean details);
    }

    private enum Drag {
        PENDING, PASS, PULL, PAGE, CANCELLED
    }

    private static final int EDGE_HOLD_MS = 420;
    private static final int EDGE_STEP_MS = 150;
    private final Actions actions;
    private final ScrollView home;
    private final View detail;
    private final PullSun hint;
    private final float density, slop;
    private Drag drag = Drag.PENDING;
    private PickerStrip strip;
    private java.util.function.IntConsumer commit;
    private float detentY;
    private int edge;
    private int pickerTop, pickerBottom;
    private float edgeAnchor;
    private boolean childExclusive, pointerDown;

    boolean pickerTouchActive() { return pointerDown && drag == Drag.PENDING; }
    private float startX, startY;
    private boolean armed, startedAtTop, showingDetail;

    ForecastPager(Context context, ScrollView home, View detail, Actions actions) {
        super(context);
        this.home = home;
        this.detail = detail;
        this.actions = actions;
        density = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        addView(home);
        addView(detail);
        detail.setVisibility(GONE);
        hint = new PullSun(context);
        LayoutParams params = new LayoutParams(dp(52), dp(52), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        params.topMargin = dp(8);
        addView(hint, params);
        hint.setVisibility(GONE);
    }

    private int dp(float value) {
        return Math.round(value * density);
    }

    void theme(WeatherPalette palette) {
        setBackgroundColor(palette.paper());
        hint.theme(palette);
    }

    boolean detailsOpen() {
        return showingDetail;
    }

    void open(boolean details, boolean animate) {
        if (details == showingDetail && drag != Drag.PAGE)
            return;
        stopMotion();
        if (details)
            actions.prepareDetails();
        if (details && detail.getVisibility() == GONE)
            detail.setTranslationX(getWidth());
        if (!details && home.getVisibility() == GONE)
            home.setTranslationX(-getWidth() * .24f);
        if (animate && showingDetail != details) TouchFeedback.tick(this);
        showingDetail = details;
        home.setVisibility(VISIBLE);
        detail.setVisibility(VISIBLE);
        actions.pageChanged(details);
        float detailX = details ? 0 : getWidth(), homeX = details ? -getWidth() * .24f : 0;
        Runnable finish = () -> {
            if (showingDetail == details)
                (details ? home : detail).setVisibility(GONE);
        };
        if (animate && ValueAnimator.areAnimatorsEnabled() && getWidth() > 0) {
            home.animate().translationX(homeX).setDuration(200).start();
            detail.animate().translationX(detailX).setDuration(200).withEndAction(finish).start();
        } else {
            home.setTranslationX(homeX);
            detail.setTranslationX(detailX);
            finish.run();
        }
    }

    void beginPicker(java.util.List<String> names, int current, java.util.function.IntPredicate animated,
            java.util.function.IntConsumer choose) {
        if (showingDetail || drag != Drag.PENDING || names.isEmpty() || strip != null)
            return;
        strip = new PickerStrip(getContext(), names, current, animated);
        commit = choose;
        LayoutParams lp = new LayoutParams(Math.min(dp(214), getWidth()-dp(24)), dp(104), Gravity.TOP | Gravity.RIGHT);
        lp.rightMargin = dp(12);
        lp.topMargin = Math.max(home.getPaddingTop(), Math.min(getHeight()-dp(118), (int) startY + dp(23)));
        addView(strip, lp);
        pickerTop = lp.topMargin;
        pickerBottom = pickerTop + dp(104);
        detentY = startY;
    }

    void closePicker() {
        removeCallbacks(edgeStep);
        edge = 0;
        if (strip != null)
            removeView(strip);
        strip = null;
        commit = null;
        pickerTop = pickerBottom = 0;
    }

    private final Runnable edgeStep = new Runnable() {
        public void run() {
            if (strip != null && edge != 0 && step(edge)) postDelayed(this, EDGE_STEP_MS);
            else edge = 0;
        }
    };

    private boolean step(int delta) {
        int index = Math.min(strip.names.size() - 1, Math.max(0, strip.index + delta));
        if (index == strip.index)
            return false;
        strip.select(index);
        TouchFeedback.tick(this);
        return true;
    }

    private void scrub(float y) {
        int stepSize = dp(30);
        int steps = Math.round((detentY - y) / stepSize);
        if (steps != 0) {
            step(steps);
            detentY -= steps * stepSize;
        }
        float fraction = (detentY - y) / stepSize;
        if ((strip.index == 0 && fraction < 0) || (strip.index == strip.names.size()-1 && fraction > 0)) {
            detentY = y;
            fraction = 0;
        }
        strip.offset(fraction);
        // A resting thumb at the picker's top or bottom edge keeps the list moving,
        // so long lists don't need a lift-and-drag for every screenful.
        int dir = edgeDirection(y);
        if (dir != edge) {
            edge = dir;
            removeCallbacks(edgeStep);
            if (dir != 0) {
                edgeAnchor = y;
                postDelayed(edgeStep, EDGE_HOLD_MS);
            }
        } else if (dir != 0 && Math.abs(y - edgeAnchor) > dp(2)) {
            edgeAnchor = y;
            removeCallbacks(edgeStep);
            postDelayed(edgeStep, EDGE_HOLD_MS);
        }
    }

    /** 1 or -1 when the thumb rests past the picker's top or bottom edge. */
    private int edgeDirection(float y) {
        int band = dp(16);
        if (y < pickerTop + band)
            return 1;
        if (y > pickerBottom - band)
            return -1;
        return 0;
    }

    @Override public void requestDisallowInterceptTouchEvent(boolean disallow) {
        childExclusive = disallow;
        super.requestDisallowInterceptTouchEvent(disallow);
    }

    @Override protected void onDetachedFromWindow() {
        closePicker();
        super.onDetachedFromWindow();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)
            pointerDown = false;
        if (action == MotionEvent.ACTION_DOWN) {
            pointerDown = true;
            closePicker();
            childExclusive = false;
        } else if (handlePickerTouch(e, action)) {
            return true;
        } else if (childExclusive) {
            super.dispatchTouchEvent(e);
            return true;
        }
        float dx = e.getX() - startX;
        float dy = e.getY() - startY;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                startX = e.getX();
                startY = e.getY();
                armed = false;
                startedAtTop = !home.canScrollVertically(-1);
                drag = Drag.PENDING;
                super.dispatchTouchEvent(e);
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN -> {
                cancelChild(e);
                if (drag == Drag.PAGE)
                    open(showingDetail, true);
                resetGesture();
                drag = Drag.CANCELLED;
                return true;
            }
            case MotionEvent.ACTION_MOVE -> {
                if (drag == Drag.PENDING && Math.max(Math.abs(dx), Math.abs(dy)) > slop) {
                    if (Math.abs(dx) > Math.abs(dy) * 1.3f) {
                        drag = (showingDetail ? dx > 0 : dx < 0) ? Drag.PAGE : Drag.PASS;
                    } else if (Math.abs(dy) > Math.abs(dx) * 1.3f) {
                        drag = !showingDetail && dy > 0 && startedAtTop && !actions.refreshing() ? Drag.PULL
                                                                                                    : Drag.PASS;
                    }
                    if (drag != Drag.PENDING && drag != Drag.PASS) {
                        cancelChild(e);
                        if (drag == Drag.PAGE && !showingDetail)
                            actions.prepareDetails();
                        stopMotion();
                    }
                }
                if (drag == Drag.PAGE) {
                    float w = getWidth();
                    float left = Math.max(0, Math.min(w, (showingDetail ? 0 : w) + dx));
                    home.setVisibility(VISIBLE);
                    detail.setVisibility(VISIBLE);
                    detail.setTranslationX(left);
                    home.setTranslationX((left - w) * .24f);
                } else if (drag == Drag.PULL) {
                    updatePullDrag(dy);
                }
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                boolean released = e.getActionMasked() == MotionEvent.ACTION_UP;
                if (drag == Drag.PAGE) {
                    float forward = showingDetail ? dx : -dx;
                    open(released && forward > Math.min(getWidth() * .22f, dp(80)) ? !showingDetail : showingDetail,
                            true);
                }
                if (drag == Drag.PULL && released && dy >= dp(74))
                    actions.refresh();
                boolean claimed = drag != Drag.PENDING && drag != Drag.PASS;
                resetGesture();
                if (claimed)
                    return true;
            }
        }
        if (drag == Drag.PENDING || drag == Drag.PASS)
            super.dispatchTouchEvent(e);
        return true;
    }

    /** Handles an active picker gesture and reports whether the picker owns the event. */
    private boolean handlePickerTouch(MotionEvent event, int action) {
        if (strip == null)
            return false;

        if (action == MotionEvent.ACTION_MOVE)
            scrub(event.getY());
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                || action == MotionEvent.ACTION_POINTER_DOWN) {
            int chosen = strip.index;
            boolean changed = chosen != strip.original;
            java.util.function.IntConsumer select = commit;
            cancelChild(event);
            closePicker();
            drag = Drag.CANCELLED;
            if (action == MotionEvent.ACTION_UP && changed)
                select.accept(chosen);
        }
        return true;
    }

    private void updatePullDrag(float dy) {
        home.setTranslationY(Math.min(dp(70), Math.max(0, dy) * .4f));
        hint.setTranslationY(home.getPaddingTop());
        hint.setVisibility(VISIBLE);
        boolean ready = dy >= dp(74);
        if (ready && !armed)
            TouchFeedback.tick(this);
        armed = ready;
        hint.pull(Math.max(0, dy - slop) / (dp(74) - slop));
    }

    private void cancelChild(MotionEvent source) {
        MotionEvent cancel = MotionEvent.obtain(source);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
    }

    private void resetGesture() {
        if (drag == Drag.PULL) {
            hint.setVisibility(GONE);
            home.animate().translationY(0).setDuration(150).start();
        }
        drag = Drag.PENDING;
    }

    private void stopMotion() {
        home.animate().cancel();
        detail.animate().cancel();
        home.setTranslationY(0);
    }
}
