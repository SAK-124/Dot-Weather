package com.dotweather.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

final class WeatherStage extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path panel = new Path();
    private final Path frame = new Path();
    private final Path wedge = new Path();
    private final Path accent = new Path();
    private final Shader background = new LinearGradient(0, 0, 640, 390, 0xFF363A3D, 0xFF17191B, Shader.TileMode.CLAMP);
    private final boolean poster;
    private final Paint leds = new Paint(Paint.ANTI_ALIAS_FLAG);
    private WeatherPalette colors = WeatherPalette.of(DotGlyph.Icon.LOADING);
    private MatrixFrame painted;
    private boolean startOnDraw;
    private DotGlyph.Icon pendingReform;
    private boolean pendingIdle;
    private final float[] accents = new float[31*31], oldAccents = new float[31*31];
    private long roleStart;
    void palette(WeatherPalette next) { colors=next; invalidate(); }
    private WidgetArt art;
    private WeatherData.Display display;
    private String city = "";
    private String temperature = "—";
    private String condition = "Loading weather…";
    private DotGlyph.Icon icon = DotGlyph.Icon.LOADING;
    private GlyphPlayback playback = GlyphPlayback.idle(icon, false);

    WeatherStage(Context context) {
        this(context, false);
    }

    WeatherStage(Context context, boolean poster) {
        super(context);
        this.poster = poster;
        panel.moveTo(-125, 370);
        panel.lineTo(640, 105);
        panel.lineTo(640, 390);
        panel.lineTo(-125, 390);
        panel.close();
        wedge.moveTo(411, 390);
        wedge.lineTo(640, 235);
        wedge.lineTo(640, 390);
        wedge.close();
        accent.moveTo(525, 390);
        accent.lineTo(640, 296);
        accent.lineTo(640, 390);
        accent.close();
    }

    private boolean refreshTouch;
    private long vibrationUntil;
    private boolean awaitingSelection;

    void expectWeatherSelection() {
        startRefresh();
        awaitingSelection = true;
    }

    private final Runnable gatherTouch = () -> {
        if (refreshTouch && isShown() && hasWindowFocus()) shuffleTouch(true);
        refreshTouch = false;
    };

    private void shuffleTouch(boolean gathering) {
        TouchFeedback.shuffle(getContext(), gathering);
        vibrationUntil = SystemClock.uptimeMillis() + GlyphPlayback.CHANGE_MS;
    }

    void stopRefreshFeedback() {
        if (vibrationUntil > SystemClock.uptimeMillis()) {
            android.os.Vibrator motor = getContext().getSystemService(android.os.Vibrator.class);
            if (motor != null) motor.cancel();
        }
        vibrationUntil = 0;
        refreshTouch = false;
        awaitingSelection = false;
        pendingReform = null;
        removeCallbacks(gatherTouch);
    }

    @Override protected void onDetachedFromWindow() {
        stopRefreshFeedback();
        super.onDetachedFromWindow();
    }

    void startRefresh() {
        stopRefreshFeedback();
        refreshTouch = poster && isShown() && getWindowVisibility() == VISIBLE;
        if (refreshTouch) {
            if (ValueAnimator.areAnimatorsEnabled()) shuffleTouch(false);
            else TouchFeedback.tick(this);
        }
        if (ValueAnimator.areAnimatorsEnabled()) {
            playback = poster && painted != null ? playback.scatterFrom(painted) : playback.scatter();
            startOnDraw = poster;
            invalidate();
        }
    }

    void update(WeatherData.City city, WeatherData.Reading reading, WeatherData.Display nextDisplay,
                boolean refreshed, WeatherData.Day selected, boolean animateIdle) {
        boolean first = display == null;
        boolean cityChanged = !this.city.equals(city.name());
        if (!nextDisplay.equals(display)) {
            display = nextDisplay;
            if (!poster) art = new WidgetArt(display);
        }
        WeatherData.Forecast forecast = reading.forecast();
        this.city = city.name();
        temperature = forecast == null ? "—" : display.degrees(selected == null ? forecast.temperature() : selected.high());
        int code = selected != null ? selected.code() : forecast == null ? -1 : forecast.code();
        boolean day = selected != null || (forecast != null && forecast.day());
        condition = forecast == null ? (reading.failed() ? "Weather unavailable" : "Loading weather…")
                : WeatherData.condition(code, day);
        DotGlyph.Icon nextIcon = forecast == null ? DotGlyph.Icon.LOADING : DotGlyph.icon(code, day);
        boolean selectionReady = awaitingSelection && (forecast != null || reading.failed());
        if (selectionReady) awaitingSelection = false;
        if (first || !ValueAnimator.areAnimatorsEnabled()) {
            playback = GlyphPlayback.idle(nextIcon, animateIdle, poster);
            startOnDraw = false;
            pendingReform = null;
        } else if (!awaitingSelection && (nextIcon != icon || (playback.scattering && (refreshed || selectionReady || cityChanged)))) {
            if ((refreshed || selectionReady) && playback.scattering) {
                if (startOnDraw) {
                    // A cached answer can arrive before the first scatter frame is drawn.
                    pendingReform = nextIcon;
                    pendingIdle = animateIdle;
                } else {
                    reform(nextIcon, animateIdle);
                }
            } else {
                stopRefreshFeedback();
                playback = painted != null && poster ? playback.fromVisible(painted, nextIcon, animateIdle)
                        : playback.change(nextIcon, animateIdle);
                startOnDraw=poster;
            }
        } else if (playback.experimental != animateIdle) {
            playback = GlyphPlayback.idle(nextIcon, animateIdle, poster);
        }
        if (poster && (first || nextIcon != icon)) {
            System.arraycopy(accents,0,oldAccents,0,accents.length);
            roleStart=first?0:SystemClock.uptimeMillis();
        }
        icon = nextIcon;
        setContentDescription(this.city + ", " + temperature + ", " + condition);
        invalidate();
    }

    private void reform(DotGlyph.Icon target, boolean animateIdle) {
        playback = playback.reform(target, animateIdle);
        if (refreshTouch) postDelayed(gatherTouch, Math.max(0, playback.started - SystemClock.uptimeMillis()));
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        frame.reset();
        float radius = 12 * getResources().getDisplayMetrics().density;
        frame.addRoundRect(0, 0, width, height, radius, radius, Path.Direction.CW);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (poster) {
            long now = SystemClock.uptimeMillis();
            boolean motion = ValueAnimator.areAnimatorsEnabled();
            if (startOnDraw) {
                playback = playback.startAt(now);
                roleStart = now;
                startOnDraw = false;
                if (pendingReform != null) {
                    reform(pendingReform, pendingIdle);
                    pendingReform = null;
                }
            }
            MatrixFrame current = motion ? playback.at(now) : PosterGlyph.at(icon,0,false);
            painted=current;
            float roleMix=motion ? Math.min(1,(now-roleStart)/360f) : 1;
            // A refresh can light the outermost row, even when the resting art is small.
            float pitch = (Math.min(getWidth(), getHeight()) - 2f) / MatrixFrame.SIDE;
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            for (int i=0; i<current.levels.length; i++) {
                int level = current.levels[i] & 255;
                if (level == 0) continue;
                boolean colored = PosterGlyph.accent(icon,i);
                accents[i]=oldAccents[i]+((colored?1:0)-oldAccents[i])*roleMix;
                leds.setColor(WeatherPalette.mix(colors.ink(),colors.light(),accents[i]));
                leds.setAlpha(Math.round(255 * (float) Math.pow(level / 255f, .78)));
                canvas.drawCircle(cx + (i % 31 - 15) * pitch, cy + (i / 31 - 15) * pitch, pitch * .385f, leds);
            }
            if (motion && playback.movingAt(now) && isShown() && getWindowVisibility() == VISIBLE) postInvalidateOnAnimation();
            return;
        }
        canvas.save();
        canvas.clipPath(frame);
        canvas.save();
        canvas.scale(getWidth() / 640f, getHeight() / 390f);
        paint.setShader(background);
        canvas.drawRect(0, 0, 640, 390, paint);
        paint.setShader(null);
        paint.setColor(0xFF434444);
        canvas.drawPath(panel, paint);
        paint.setColor(0xFF555653);
        canvas.drawPath(wedge, paint);
        paint.setColor(0xFF191B1D);
        paint.setStrokeWidth(2.1f);
        canvas.drawLine(0, 325, 640, 105, paint);
        canvas.drawLine(0, 382, 640, 163, paint);
        paint.setColor(0xFFB2653B);
        canvas.drawPath(accent, paint);
        paint.setColor(0xFF202223);
        canvas.drawCircle(37, 338, 3, paint);
        canvas.drawCircle(600, 146, 3, paint);
        canvas.drawCircle(522, 313, 3, paint);
        canvas.restore();
        if (art != null) {
            float scale = Math.min(getWidth() * .935f / WidgetArt.WIDTH, getHeight() * .92f / WidgetArt.HEIGHT);
            float left = (getWidth() - WidgetArt.WIDTH * scale) / 2;
            float top = (getHeight() - WidgetArt.HEIGHT * scale) / 2;
            boolean animate = ValueAnimator.areAnimatorsEnabled();
            long now = SystemClock.uptimeMillis();
            art.draw(canvas, left, top, scale, city, temperature, condition,
                    animate ? playback.at(now) : icon.rest);
            if (animate && playback.movingAt(now) && isShown() && getWindowVisibility() == VISIBLE) postInvalidateOnAnimation();
        }
        canvas.restore();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) invalidate();
    }
}
