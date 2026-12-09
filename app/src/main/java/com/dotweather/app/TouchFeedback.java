package com.dotweather.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.View;

final class TouchFeedback {
    private static final AudioAttributes TOUCH = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();

    private TouchFeedback() {}

    static void tick(View view) {
        if (!haptics(view.getContext())) return;
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }

    static boolean haptics(Context context) {
        return new WeatherData(context.getApplicationContext()).haptics();
    }

    static void onClick(View view, View.OnClickListener action) {
        view.setOnClickListener(v -> { tick(v); action.onClick(v); });
    }

    static void widgetTick(Context context) {
        vibrate(context, null, null);
    }

    static void shuffle(Context context, boolean gathering) {
        // Sample the velocity of PixelShift's smoothstep travel. Haptics peak halfway
        // through the move, and the final gathering pulse marks the dots settling.
        int grains = 12;
        long[] times = new long[grains * 2];
        int[] strengths = new int[times.length];
        long beat = GlyphPlayback.CHANGE_MS / grains;
        for (int i = 0; i < grains; i++) {
            float t = (i + .5f) / grains;
            float speed = 4 * t * (1 - t);
            long pulse = 9 + Math.round(18 * speed);
            times[2 * i] = pulse;
            times[2 * i + 1] = beat - pulse;
            strengths[2 * i] = Math.round(24 + speed * (gathering ? 48 : 63));
        }
        if (gathering) strengths[strengths.length - 2] = 68;
        vibrate(context, times, strengths);
    }

    private static void vibrate(Context context, long[] times, int[] strengths) {
        if (!haptics(context)) return;
        Vibrator motor = context.getSystemService(Vibrator.class);
        if (motor == null || !motor.hasVibrator() ||
                Settings.System.getInt(context.getContentResolver(), Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0) return;
        VibrationEffect effect;
        if (times != null && motor.hasAmplitudeControl()) {
            effect = VibrationEffect.createWaveform(times, strengths, -1);
        } else if (times != null) {
            // Motors with fixed strength can still reproduce the rhythm with short on/off pulses.
            long[] rhythm = new long[times.length + 1];
            System.arraycopy(times, 0, rhythm, 1, times.length);
            effect = VibrationEffect.createWaveform(rhythm, -1);
        } else if (Build.VERSION.SDK_INT >= 29) {
            effect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK);
        } else {
            effect = VibrationEffect.createOneShot(12, VibrationEffect.DEFAULT_AMPLITUDE);
        }
        motor.vibrate(effect, TOUCH);
    }
}
