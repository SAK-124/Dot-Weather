package com.dotweather.app;

/** The app's larger print-style illustration, sampled on the same fixed LED grid as the widget. */
final class PosterGlyph {
    private static final int COUNT = DotGlyph.Icon.values().length;
    private static final MatrixFrame[] CLOUDS = new MatrixFrame[COUNT];
    private static final MatrixFrame[] STILL = new MatrixFrame[COUNT];
    private static final MatrixFrame[][] LOOPS = new MatrixFrame[COUNT][];
    private static final int SAMPLES = 144;

    static boolean animated(DotGlyph.Icon icon) {
        return switch (icon) {
            case CLEAR, PARTLY_DAY, PARTLY_NIGHT, OVERCAST, MOSTLY_CLOUDY,
                    SPARSE_DRIZZLE, DRIZZLING, DENSE_DRIZZLE, LIGHT_RAIN, RAINY, HEAVY_RAIN,
                    LIGHT_SNOW, SNOWFALL, BLIZZARD -> true;
            default -> false;
        };
    }

    static MatrixFrame at(DotGlyph.Icon icon, long elapsed, boolean experimental) {
        int n = icon.ordinal();
        if (CLOUDS[n] == null) CLOUDS[n] = cloud(icon);
        if (!experimental || !animated(icon)) {
            if (STILL[n] == null) STILL[n] = compose(icon, icon.rest, 0, false);
            return STILL[n];
        }
        if (LOOPS[n] == null) LOOPS[n] = new MatrixFrame[SAMPLES];
        int step = (int) (Math.floorMod(elapsed, IdleMotion.PERIOD) * SAMPLES / IdleMotion.PERIOD);
        if (LOOPS[n][step] == null) {
            long time = step * IdleMotion.PERIOD / SAMPLES;
            LOOPS[n][step] = compose(icon, IdleMotion.at(icon, time), time, true);
        }
        return LOOPS[n][step];
    }

    static boolean accent(DotGlyph.Icon icon, int cell) {
        if (icon == DotGlyph.Icon.HAILSTORM || icon == DotGlyph.Icon.SEVERE_STORM)
            return cell / MatrixFrame.SIDE >= 17 && DotGlyph.Icon.STORM.rest.levels[cell] != 0;
        return icon != DotGlyph.Icon.CLEAR && icon != DotGlyph.Icon.LOADING
                && (CLOUDS[icon.ordinal()] == null || CLOUDS[icon.ordinal()].levels[cell] == 0);
    }

    private static MatrixFrame compose(DotGlyph.Icon icon, MatrixFrame base, long time, boolean animate) {
        boolean partly = icon == DotGlyph.Icon.PARTLY_DAY || icon == DotGlyph.Icon.PARTLY_NIGHT;
        boolean cloudOnly = icon == DotGlyph.Icon.OVERCAST || icon == DotGlyph.Icon.MOSTLY_CLOUDY;
        boolean clear =
                icon == DotGlyph.Icon.CLEAR || icon == DotGlyph.Icon.NIGHT || icon == DotGlyph.Icon.LOADING;
        if (clear) return base;
        MatrixFrame image = new MatrixFrame();
        System.arraycopy(base.levels, 0, image.levels, 0, base.levels.length);
        for (DotGlyph.Cell led : icon.cells)
            if (led.cloud()) image.levels[(led.y() + 15) * 31 + led.x() + 15] = 0;

        if (partly) {
            MatrixFrame tucked = new MatrixFrame();
            for (int y = 0; y < 30; y++)
                for (int x = 2; x < 31; x++) {
                    tucked.levels[(y + 1) * 31 + x - 2] = image.levels[y * 31 + x];
                }
            image = tucked;
        }
        MatrixFrame cloud = CLOUDS[icon.ordinal()];
        for (int i = 0; i < cloud.levels.length; i++) {
            int level = cloud.levels[i] & 255;
            if (level == 0) continue;
            if (animate && (partly || cloudOnly)) {
                double wave = .5
                        + .5
                                * Math.cos(2 * Math.PI * time / IdleMotion.PERIOD - .23 * (i % 31)
                                        - .13 * (i / 31));
                level = Math.min(255, level + (int) (18 * wave * wave * wave));
            }
            image.levels[i] = (byte) level;
        }
        return image;
    }

    private static MatrixFrame cloud(DotGlyph.Icon icon) {
        MatrixFrame result = new MatrixFrame();
        if (icon == DotGlyph.Icon.MOSTLY_CLOUDY) {
            for (DotGlyph.Cell cell : icon.cells)
                result.place(cell.x(), cell.y(), cell.y() < -3 ? .43f : .64f + cell.tone() * .32f);
            return result;
        }
        if (icon == DotGlyph.Icon.CLEAR || icon == DotGlyph.Icon.NIGHT || icon == DotGlyph.Icon.LOADING)
            return result;
        boolean partly = icon == DotGlyph.Icon.PARTLY_DAY || icon == DotGlyph.Icon.PARTLY_NIGHT;
        float scale = partly ? .80f : 1f;
        float cx = partly ? -2.8f : 0, cy = partly ? 4 : icon == DotGlyph.Icon.OVERCAST ? 0 : -4.8f;
        for (int y = -14; y <= 14; y++)
            for (int x = -14; x <= 14; x++) {
                float u = (x - cx) / scale, v = (y - cy) / scale;
                boolean body = circle(u + 8.5f, v - 3.1f, 3.9f) || circle(u + 6.6f, v - .2f, 4f)
                        || circle(u - 2.1f, v + 1.1f, 6.1f) || circle(u - 8.0f, v - 3.1f, 4.1f)
                        || (u >= -8.5f && u <= 8.2f && v >= 1.1f && v <= 6.6f);
                if (body && v <= 6.65f && x * x + y * y <= 225)
                    result.place(x, y, .77f - .008f * u - .013f * v);
            }
        return result;
    }

    private static boolean circle(float x, float y, float r) {
        return x * x + y * y <= r * r;
    }
}
