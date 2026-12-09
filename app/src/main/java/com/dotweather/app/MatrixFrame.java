package com.dotweather.app;

/** LED intensities. Every frame uses the same physical emitters, including mid-shuffle. */
final class MatrixFrame {
    static final int RADIUS = 15;
    static final int SIDE = 2 * RADIUS + 1;
    final byte[] levels = new byte[SIDE * SIDE];

    void place(float x, float y, float level) {
        int left = (int) Math.floor(x), top = (int) Math.floor(y);
        float dx = x - left, dy = y - top;
        add(left, top, level * (1 - dx) * (1 - dy));
        add(left + 1, top, level * dx * (1 - dy));
        add(left, top + 1, level * (1 - dx) * dy);
        add(left + 1, top + 1, level * dx * dy);
    }

    private void add(int x, int y, float level) {
        if (level <= 0 || x*x + y*y > RADIUS*RADIUS) return;
        int index = (y + RADIUS) * SIDE + x + RADIUS;
        levels[index] = (byte) Math.min(255, (levels[index] & 255) + Math.round(level * 255));
    }

}
