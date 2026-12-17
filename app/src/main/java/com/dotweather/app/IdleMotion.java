package com.dotweather.app;

/** Opt-in idle choreography on a stationary LED grid. */
final class IdleMotion {
    static final int KEYFRAMES = 24;
    static final int STEP_MS = 200;
    static final long PERIOD = KEYFRAMES * STEP_MS;
    private static final int SAMPLES = 192;
    private static final MatrixFrame[][] LOOPS = new MatrixFrame[DotGlyph.Icon.values().length][];

    static boolean rain(DotGlyph.Icon icon) {
        return switch (icon) {
            case SPARSE_DRIZZLE, DRIZZLING, DENSE_DRIZZLE, FREEZING_DRIZZLE, DENSE_FREEZING_DRIZZLE,
                    LIGHT_RAIN, RAINY, HEAVY_RAIN, FREEZING_RAIN, HEAVY_FREEZING_RAIN,
                    LIGHT_SHOWERS, SHOWERS, VIOLENT_SHOWERS -> true;
            default -> false;
        };
    }

    static boolean snow(DotGlyph.Icon icon) {
        return switch (icon) {
            case LIGHT_SNOW, SNOWFALL, BLIZZARD, GRAINS, SNOW_SHOWERS, HEAVY_SNOW_SHOWERS -> true;
            default -> false;
        };
    }

    static boolean animated(DotGlyph.Icon icon) {
        return icon != DotGlyph.Icon.NIGHT && icon != DotGlyph.Icon.LOADING;
    }

    static MatrixFrame at(DotGlyph.Icon icon, long elapsed) {
        MatrixFrame[] loop = LOOPS[icon.ordinal()];
        if (loop == null) {
            loop = new MatrixFrame[animated(icon) ? SAMPLES : 1];
            LOOPS[icon.ordinal()] = loop;
        }
        int step = (int) (Math.floorMod(elapsed, PERIOD) * loop.length / PERIOD);
        if (loop[step] == null) loop[step] = pose(icon, step / (float) loop.length);
        return loop[step];
    }

    private static MatrixFrame pose(DotGlyph.Icon icon, float phase) {
        MatrixFrame frame = new MatrixFrame();
        boolean rain = rain(icon);
        boolean snow = snow(icon);
        for (DotGlyph.Cell cell : icon.cells) {
            float x = cell.x(), y = cell.y(), tone = cell.tone();
            if (cell.cloud()) {
                // A quiet change in reflection on dry clouds. Precipitation clouds are fully static.
                if (!rain && !snow && tone < 1f) {
                    double wave = .5 + .5 * Math.cos(2 * Math.PI * phase - .26 * x - .12 * y);
                    tone += .10f * (float) (wave * wave * wave);
                }
            } else if ((icon == DotGlyph.Icon.CLEAR || icon == DotGlyph.Icon.MOSTLY_SUNNY || icon == DotGlyph.Icon.PARTLY_DAY) && cell.accent()) {
                ray(frame, x, y, icon, phase);
                continue;
            } else if (snow && y >= 2) {
                int centerX = x < -3 ? -7 : x > 3 ? 7 : 0;
                int centerY = centerX == 0 ? 9 : 5;
                if (icon == DotGlyph.Icon.LIGHT_SNOW) centerY = centerX < 0 ? 4 : 9;
                if (icon == DotGlyph.Icon.BLIZZARD || icon == DotGlyph.Icon.HEAVY_SNOW_SHOWERS) {
                    // Each small crystal travels as a group through its own falling cycle.
                    centerY = (Math.abs(x) >= 6 && y <= 6) ? 4
                            : (Math.abs(x) <= 2 && y <= 6) ? 5 : Math.abs(x) <= 2 && y >= 10 ? 11 : 8;
                }
                if (icon == DotGlyph.Icon.GRAINS) centerY = (int) y;
                float travel = (centerY - 3 + phase * 8) % 8;
                int row = (int)travel;
                float mix = softStep(travel-row);
                float light = Math.min(1, Math.min(travel, 8-travel)/1.2f);
                float offset = y-centerY+3+row;
                frame.place(x,offset,tone*light*(1-mix));
                frame.place(x,offset+1,tone*light*mix);
                continue;
            } else if (rain && y >= 2) {
                float travel = (y - 2 + phase * 9) % 9;
                int row = (int) travel;
                float mix = softStep((travel - row - .23f) / .54f);
                int lane = cell.x();
                tone *= edgeFade(travel);
                frame.place(lane, 2 + row, tone * (1 - mix));
                frame.place(lane, 3 + row, tone * mix);
                continue;
            }
            frame.place(x, y, tone);
        }
        return frame;
    }

    private static float softStep(float t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    private static void ray(MatrixFrame frame, float x, float y, DotGlyph.Icon icon, float phase) {
        boolean small = icon == DotGlyph.Icon.PARTLY_DAY;
        int cx = small ? 6 : 0;
        int cy = small ? -6 : icon == DotGlyph.Icon.MOSTLY_SUNNY ? DotGlyph.MOSTLY_SUN_Y : 0;
        int dx = (int) x - cx, dy = (int) y - cy;
        boolean diagonal = dx != 0 && dy != 0;
        int ring = Math.max(Math.abs(dx), Math.abs(dy)) - (diagonal ? (small ? 3 : 6) : (small ? 5 : 8));
        double axial = (small ? 5 : 8) + ring;
        double diag = ((small ? 3 : 6) + ring) * Math.sqrt(2);
        double start = Math.atan2(dy, dx);
        // Eight hand-drawn rays trade places every 45 degrees. Adjacent angular samples
        // hand off their light on the fixed grid, keeping the rays narrow at every scale.
        float travel = phase * 8;
        int first = (int) travel;
        float mix = travel - first;
        for (int i = 0; i < 2; i++) {
            double t = (first + i) / 8.0;
            double r = diagonal ? diag + (axial - diag) * t : axial + (diag - axial) * t;
            double angle = start + Math.PI / 4 * t;
            frame.place(cx + Math.round(r * Math.cos(angle)), cy + Math.round(r * Math.sin(angle)),
                    i == 0 ? 1 - mix : mix);
        }
    }

    private static float edgeFade(float travel) {
        float edge = Math.min(1, Math.min(travel, 9 - travel) / 1.5f);
        return edge * edge * (3 - 2 * edge);
    }
}
