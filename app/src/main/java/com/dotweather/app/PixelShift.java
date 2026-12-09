package com.dotweather.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Precomputed LED-to-LED routes. Each handoff lights at most two adjacent cells along its path. */
final class PixelShift {
    private static final int SIDE = MatrixFrame.SIDE;
    private static final int STEPS = 64;
    private record Track(int from, int to, int before, int after) {}
    private final List<Track> tracks = new ArrayList<>();
    private final MatrixFrame[] frames = new MatrixFrame[STEPS + 1];

    static PixelShift morph(MatrixFrame source, MatrixFrame target) {
        PixelShift shift = new PixelShift();
        byte[] left = source.levels.clone(), right = target.levels.clone();
        for (int i = 0; i < left.length; i++) shift.pair(left, right, i, i);
        // Match the brightest outlines first so shaded interiors don't consume their destinations.
        for (int threshold : new int[] {180, 75, 1}) {
            for (int i = 0; i < left.length; i++) {
                int tone = left[i] & 255;
                if (tone < threshold) continue;
                int best = -1, cost = Integer.MAX_VALUE;
                for (int j = 0; j < right.length; j++) {
                    int dest = right[j] & 255;
                    if (dest == 0) continue;
                    int candidate = distance(i, j) * 4 + Math.abs(dest - tone) / 4;
                    if (candidate < cost) {
                        best = j;
                        cost = candidate;
                    }
                }
                if (best >= 0) shift.pair(left, right, i, best);
            }
        }
        for (int i = 0; i < left.length; i++) {
            if (left[i] != 0) shift.tracks.add(new Track(i, nearestLit(i,target), left[i] & 255, 0));
            if (right[i] != 0) shift.tracks.add(new Track(nearestLit(i,source), i, 0, right[i] & 255));
        }
        return shift.bake(source, target);
    }

    private static int nearestLit(int cell, MatrixFrame frame) {
        int nearest=cell, best=Integer.MAX_VALUE;
        for (int i=0;i<frame.levels.length;i++) {
            if (frame.levels[i]==0) continue;
            int d=distance(cell,i);
            if (d<best) { best=d; nearest=i; }
        }
        return nearest;
    }

    static PixelShift scatter(MatrixFrame source) {
        PixelShift shift = new PixelShift();
        Random random = new Random(0xD074L);
        MatrixFrame spread = new MatrixFrame();
        // Rotate and fan out the shape, with an individual destination for every lit LED.
        for (int i = 0; i < source.levels.length; i++) {
            int tone = source.levels[i] & 255;
            if (tone == 0) continue;
            int x = i % SIDE - 15, y = i / SIDE - 15;
            double angle = Math.atan2(y, x) + .9 + random.nextDouble() * .8;
            double radius = Math.min(13.5, 3 + Math.hypot(x, y) * .94 + random.nextDouble() * 3);
            double px = 15 + radius * Math.cos(angle), py = 15 + radius * Math.sin(angle);
            int best = -1;
            double least = Double.POSITIVE_INFINITY;
            for (int j = 0; j < spread.levels.length; j++) {
                if (spread.levels[j] != 0 || distance(j, 15 * SIDE + 15) > 196 || distance(i, j) < 9)
                    continue;
                double dx = j % SIDE - px, dy = j / SIDE - py;
                double cost = dx * dx + dy * dy;
                if (cost < least) {
                    best = j;
                    least = cost;
                }
            }
            // In-flight retaps may contain more lit cells than an undisturbed glyph.
            if (best < 0) {
                for (int j = 0; j < spread.levels.length; j++) {
                    if (spread.levels[j] == 0 && distance(j, 15 * SIDE + 15) <= 225 && i != j) {
                        best = j;
                        break;
                    }
                }
            }
            if (best < 0) best = i;
            spread.levels[best] = (byte) tone;
            shift.tracks.add(new Track(i, best, tone, tone));
        }
        return shift.bake(source, spread);
    }

    static PixelShift shuffle(MatrixFrame source, MatrixFrame target) {
        PixelShift outward = scatter(source);
        PixelShift inward = morph(outward.at(1), target);
        PixelShift route = new PixelShift();
        int split = STEPS * 7 / 16;
        for (int frame = 0; frame <= STEPS; frame++) {
            route.frames[frame] = frame <= split ? outward.at(frame / (float) split)
                    : inward.at((frame - split) / (float) (STEPS - split));
        }
        return route;
    }

    static PixelShift drift(MatrixFrame spread) {
        PixelShift loop = new PixelShift();
        loop.frames[0] = loop.frames[STEPS] = spread;
        for (int n = 1; n < STEPS; n++) {
            MatrixFrame frame = new MatrixFrame();
            double t = 2 * Math.PI * n / STEPS;
            for (int i = 0; i < spread.levels.length; i++) {
                int light = spread.levels[i] & 255;
                if (light == 0) continue;
                int x = i % SIDE - 15, y = i / SIDE - 15;
                // Adjacent rings shear in opposite directions and return exactly to the first pose.
                double radius = Math.hypot(x, y);
                double angle = .29 * Math.sin(t) * Math.cos(radius * .38)
                        + .20 * (1 - Math.cos(t)) * Math.sin(radius * .46);
                frame.place((float)(x * Math.cos(angle) - y * Math.sin(angle)),
                        (float)(x * Math.sin(angle) + y * Math.cos(angle)), light / 255f);
            }
            loop.frames[n] = frame;
        }
        return loop;
    }

    private void pair(byte[] left, byte[] right, int i, int j) {
        if (left[i] == 0 || right[j] == 0) return;
        tracks.add(new Track(i, j, left[i] & 255, right[j] & 255));
        left[i] = 0;
        right[j] = 0;
    }

    private PixelShift bake(MatrixFrame source, MatrixFrame target) {
        frames[0] = source;
        frames[STEPS] = target;
        for (int i = 1; i < STEPS; i++) {
            float t = i / (float) STEPS;
            float ease = t * t * (3 - 2 * t);
            MatrixFrame frame = new MatrixFrame();
            for (Track track : tracks) {
                int ax = track.from % SIDE, ay = track.from / SIDE;
                int dx = track.to % SIDE - ax, dy = track.to / SIDE - ay;
                int steps = Math.max(Math.abs(dx), Math.abs(dy));
                float visibility=ease;
                // Newly needed dots bud from the old silhouette as they travel to their own cells.
                if (track.before==0) visibility=ease*ease;
                if (track.after==0) visibility=1-(1-ease)*(1-ease);
                float level = track.before + (track.after - track.before) * visibility;
                if (steps == 0) {
                    light(frame, track.from, level);
                    continue;
                }
                float travel = ease * steps;
                int step = (int) travel;
                float mix = travel - step;
                light(frame, cellAlong(ax, ay, dx, dy, step, steps), level * (1 - mix));
                light(frame, cellAlong(ax, ay, dx, dy, Math.min(step + 1, steps), steps), level * mix);
            }
            frames[i] = frame;
        }
        tracks.clear();
        return this;
    }

    MatrixFrame at(float fraction) {
        return frames[Math.max(0, Math.min(STEPS, Math.round(fraction * STEPS)))];
    }

    private static void light(MatrixFrame frame, int i, float level) {
        if (distance(i, 15 * SIDE + 15) <= 225)
            frame.levels[i] = (byte) Math.max(frame.levels[i] & 255, Math.round(level));
    }

    private static int cellAlong(int x, int y, int dx, int dy, int step, int steps) {
        return (y + Math.round((float) dy * step / steps)) * SIDE + x + Math.round((float) dx * step / steps);
    }

    private static int distance(int a, int b) {
        int dx = a % SIDE - b % SIDE, dy = a / SIDE - b / SIDE;
        return dx * dx + dy * dy;
    }
}
