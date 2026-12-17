package com.dotweather.app;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.util.LruCache;

import java.util.ArrayList;
import java.util.List;

final class DotGlyph {
    private static final int MATRIX_RADIUS = 15;
    private static final float DOT_RADIUS = .32f;
    static final float MATRIX_EDGE = MATRIX_RADIUS + DOT_RADIUS;

    // Rows map to the LED grid. + marks accents; o, : and , are dimmer levels.
    private static final Pattern SUN = new Pattern(-10, -10,
            "..........+",
            "..........+",
            "..+.......+.......+",
            "...+.............+",
            "....+...........+",
            ".........###",
            ".......##ooo##",
            "......#ooooooo#",
            "......#oooooo:#",
            ".....#oooooo:::#",
            "+++..#ooooo::::#..+++",
            ".....#oooo:::::#",
            "......#oo:::::#",
            "......#o::::::#",
            ".......##:::##",
            ".........###",
            "....+...........+",
            "...+.............+",
            "..+.......+.......+",
            "..........+",
            "..........+");
    private static final Pattern MOON = new Pattern(-7, -8,
            ".....#",
            "...##",
            "..#o#",
            ".#o#",
            ".#o#",
            "#oo#",
            "#oo#",
            "#oo#",
            "#oo#",
            "#ooo#",
            "#ooo#",
            "#oooo#",
            ".#oooo##",
            ".#ooo:::##...##",
            "..##::::::####",
            "....##::::##",
            "......####");
    // Broken horizon under the clear-night crescent.
    private static final Pattern HORIZON = new Pattern(-9, 9,
            "..::",
            ".:..::::.......:::,",
            ",.......:::::::");

    private static final Pattern CLOUD = new Pattern(-11, -5,
            "........#######",
            ".....###:::::::###",
            "....#:::::::::::::#",
            "....#::::::::::::,#",
            "....#:::::::::,,,,#",
            ".###:::::::,,,,,,,,###",
            "#::::::::,,,,,,,,,,,,,#",
            "#:::::,,,,,,,,,,,,,,,,#",
            "#::,,,,,,,,,,,,,,,,,,,#",
            ".#,,,,,,,,,,,,,,,,,,,#",
            "..###################");
    private static final Pattern OVERCAST_BANK = new Pattern(-13, -7,
            "...........######",
            ".........##########",
            "........############",
            "....###.############",
            "...##################..###",
            "..#########################",
            ".##########################",
            "###########################",
            ".##########################",
            ".##########oooo############",
            "..######ooooooooooo#######",
            "...###ooooooooooooooo####",
            ".....##################");
    private static final Pattern SMALL_CLOUD = new Pattern(-11, -1,
            ".....######",
            "....#::::::#",
            "...#::::::::#",
            "..#::::::::,,#",
            ".#:::::::,,,,,##",
            "#:::::,,,,,,,,,,#",
            "#::,,,,,,,,,,,,,#",
            "#,,,,,,,,,,,,,,,#",
            ".###############");
    private static final Pattern PARTLY_SUN = new Pattern(0, -12,
            "......+",
            "......+",
            "..+.......+",
            "...+.###.+",
            "....#ooo#",
            "...#oooo:#",
            "++.#ooo::#.++",
            "...#oo:::#",
            "....#:::#",
            "...+.###.+",
            "..+.......+",
            "......+",
            "......+");
    private static final Pattern PARTLY_MOON = new Pattern(2, -10,
            "...##",
            "..##",
            ".#o#",
            ".#o#",
            "#oo#",
            "#ooo#",
            ".#ooo#..#",
            "..##o:###",
            "....####");
    private static final Pattern DRIZZLE = new Pattern(-8, 4,
            "+....+.....+....+",
            "",
            "",
            "...+....+....+");
    private static final Pattern RAIN = new Pattern(-9, 3,
            "..+..............+",
            ".+.......+......+",
            "+.......+......+",
            ".......+",
            "",
            "......+.......+",
            ".....+.......+",
            "....+.......+");
    private static final Pattern SNOW = new Pattern(-9,3,
            "..+.............+",
            "+++++.........+++++",
            "..+.............+",
            "+++++....+....+++++",
            "..+...+..+..+...+",
            ".......+++++",
            ".........+",
            ".......+++++",
            "......+..+..+",
            ".........+");
    private static final Pattern LIGHT_FLAKES = new Pattern(-7, 3,
            ".+", "+++", ".+", "", "", ".............+", "............+++", ".............+");
    private static final Pattern SNOW_SQUALL = new Pattern(-10, 3,
            "..+...............+", ".+++.....+.......+++",
            "..+.....+++.......+", ".........+",
            ".....+........+", "....+++......+++", ".....+........+",
            "..+......+........+", "........+++",
            ".........+");
    private static final Pattern FOG = new Pattern(-10, 3,
            "..+++++++++++++++++",
            "",
            "+++++++++++++++++++++",
            "",
            "",
            "...+++++++++++++++");
    // Shaded rear cloud bank above the foreground cloud.
    private static final Pattern BANKS = new Pattern(-12, -9,
            ".......oooo",
            ".....oo::::oo",
            "....o::::::::o",
            "..oo::::::::::oo",
            ".o::::::::::::::o",
            "o:::::::,,,,:::::o",
            "o:::::,,,..######",
            ".oooooo..##::::::##",
            "........#::::::::::#",
            ".......#::::::::::::##",
            ".....##:::::::::::::::#",
            "....#:::::::::::::,,,,,#",
            "...#:::::::::::,,,,,,,,#",
            "...#:::::::,,,,,,,,,,,,#",
            "....#::,,,,,,,,,,,,,,,#",
            ".....#################");
    private static final Pattern DOWNPOUR = new Pattern(-10, 3,
            "..+......+......+",
            ".+....+.+....+.+....+",
            "+....+.+....+.+....+",
            "....+......+......+",
            "...+....+......+",
            "..+....+....+.+....+",
            ".+....+....+.+....+",
            ".....+....+......+",
            ".........+");
    // Broad upper stroke with a tapered diagonal tip.
    private static final Pattern BOLT = new Pattern(-4, 2,
            ".....++++", "....++++", "...++++", "..++++", ".+++++++",
            ".....++", "....++", "...++", "..++", ".+");
    private static final Pattern HAIL_BOLT = new Pattern(-10, 2,
            "...........++++", "..........++++", "...+.....++++", "........++++.......+",
            ".......+++++++", ".+.........++", "..........++.....+", ".....+...++",
            "........++", ".......+.......");
    private static final Pattern SEVERE_BOLT = new Pattern(-11, 2,
            "............++++", "....++.....++++", "....++....++++.....++",
            ".........++++......++", "........+++++++", "..++........++",
            "..++.......++....++", "......++..++.....++",
            "......++.++", "........+....++", ".............++");
    static final int MOSTLY_SUN_Y = -3;
    private static final Pattern SMALL_PUFFS = new Pattern(-13, 3,
            ".....###",
            "....#####",
            "..##o#####",
            ".##########........###",
            "############......#####",
            ".##########.....##.#####",
            "...............##########",
            "...............##########",
            "................########");
    private static final Pattern FROST = new Pattern(-10, 3,
            "..++++++++++....+","..............+.+.+","+++++++++++....+++","..............+.+.+",
            "....++++++++....+", "", "..++++++++++++++++");
    private static final Pattern MIST_DROPS = new Pattern(-6, 4, "+.......+", "", "", "....+.......+");
    private static final Pattern DENSE_DROPS = new Pattern(-9, 3,
            "+....+....+....+", "", "...+....+....+....+", "", "+....+....+....+");
    private static final Pattern LIGHT_DROPS = new Pattern(-7, 4,
            ".+..........+", "+..........+", ".......+", "......+", "", "...+", "..+");
    private static final Pattern ICE_DRIZZLE = new Pattern(-8, 3,
            "+.....+.......+", ".............+++", "..............+", "...+.....+", "", "+.....+");
    private static final Pattern DENSE_ICE_DRIZZLE = new Pattern(-9, 3,
            "+....+....+.....+", "...............+++", "..+....+....+...+", "", "+....+....+....+", "...+....+");
    private static final Pattern ICE_RAIN = new Pattern(-8, 3,
            "..+.....+......+", ".+.....+......+++", "+.....+........+", "...........+", "....+.....+", "...+.....+", "..+");
    private static final Pattern HEAVY_ICE_RAIN = new Pattern(-9, 3,
            "..+....+....+....+", ".+....+....+....+++", "+....+....+......+", "....+....+....+",
            "...+....+....+....+", "..+....+....+....+", ".+....+....+....+");
    private static final Pattern GRAIN_DOTS = new Pattern(-8, 3,
            "..+.......+....+", "......+", "+.............+", "....+....+", "................+", ".......+....+", "..+");
    private static final Pattern BRIEF_RAIN = new Pattern(-7, 3,
            "...+..+", "..+..+", ".+..+", "..........+..+", ".........+..+", "........+..+");
    private static final Pattern RAIN_BANDS = new Pattern(-9, 3,
            "...+..+..+.....+..+", "..+..+..+.....+..+", ".+..+..+.....+..+", "............+..+",
            ".....+..+..+", "....+..+..+", "...+..+..+");
    private static final Pattern SQUALL = new Pattern(-10, 3,
            "....+.++..+.++..+.++", "...+.++..+.++..+.++", "..+.++..+.++..+.++", ".+.++..+.++..+.++",
            "......+.++..+.++", ".....+.++..+.++", "....+.++..+.++", "...+.++..+.++");
    private static final Pattern FLURRY = new Pattern(-8, 3,
            "...+.........+", "..+++.......+++", "...+.........+", "........+", ".......+++", "........+");
    private static final Pattern FLURRIES = new Pattern(-10, 3,
            "..+.......+.......+", ".+++.....+++.....+++", "..+.......+.......+", "......+.......+",
            ".....+++.....+++", "......+.......+", "..+.......+", ".+++.....+++", "..+.......+");
    private static final Pattern DOUBLE_BOLT = new Pattern(-8, 2,
            ".....++++.....+++", "....++++.....+++", "...++++.....+++", "..++++.....+++++", ".+++++++......+",
            ".....++......+", "....++......+", "...++", "..++", ".+");
    private static final Pattern UNKNOWN = new Pattern(-4, 0,
            "+...+...+");
    private static final String[][] DIGITS = {
            {"01110","10001","10001","10001","10001","10001","01110"},
            {"010","110","010","010","010","010","111"},
            {"01110","10001","00001","00110","01000","10000","11111"},
            {"11110","00001","00001","01110","00001","00001","11110"},
            {"10010","10010","10010","11111","00010","00010","00010"},
            {"11111","10000","10000","11110","00001","00001","11110"},
            {"01110","10000","10000","11110","10001","10001","01110"},
            {"11111","00001","00010","00010","00100","00100","00100"},
            {"01110","10001","10001","01110","10001","10001","01110"},
            {"01110","10001","10001","01111","00001","00001","01110"},
            {"000","000","000","111","000","000","000"}
    };
    // Five columns per character, with the top pixel in the lowest bit.
    private static final int[][] LETTERS = {
            {126,17,17,17,126}, {127,73,73,73,54}, {62,65,65,65,34}, {127,65,65,34,28},
            {127,73,73,73,65}, {127,9,9,9,1}, {62,65,73,73,122}, {127,8,8,8,127},
            {0,65,127,65,0}, {32,64,65,63,1}, {127,8,20,34,65}, {127,64,64,64,64},
            {127,2,12,2,127}, {127,4,8,16,127}, {62,65,65,65,62}, {127,9,9,9,6},
            {62,65,81,33,94}, {127,9,25,41,70}, {38,73,73,73,50}, {1,1,127,1,1},
            {63,64,64,64,63}, {31,32,64,32,31}, {63,64,56,64,63}, {99,20,8,20,99},
            {7,8,112,8,7}, {97,81,73,69,67}
    };
    private static final int[] ELLIPSIS = {64,0,64,0,64};
    private final LruCache<String, int[]> labelText = new LruCache<>(32);
    private final LruCache<Integer, int[]> otherLetters = new LruCache<>(64);
    private static final String[] DEGREE = {"0110","1001","0110"};

    private record Pattern(int left, int top, String... rows) {
        Pattern higher(int rowsUp) { return new Pattern(left, top - rowsUp, rows); }
    }
    record Cell(int x, int y, boolean accent, boolean cloud, float tone) {}

    enum Icon {
        CLEAR(null, 0, SUN), NIGHT(null, 0, MOON, HORIZON),
        MOSTLY_SUNNY(SMALL_PUFFS, 0, SUN.higher(-MOSTLY_SUN_Y)),
        MOSTLY_CLEAR(SMALL_PUFFS, 0, MOON.higher(3)),
        PARTLY_DAY(SMALL_CLOUD, 0, PARTLY_SUN), PARTLY_NIGHT(SMALL_CLOUD, 0, PARTLY_MOON),
        MOSTLY_CLOUDY(BANKS, 0),
        OVERCAST(OVERCAST_BANK, 0),
        MIST(CLOUD, -6, FOG),
        RIME(CLOUD, -6, FROST),
        SPARSE_DRIZZLE(CLOUD, -6, MIST_DROPS),
        DRIZZLING(CLOUD, -6, DRIZZLE),
        DENSE_DRIZZLE(CLOUD, -6, DENSE_DROPS),
        FREEZING_DRIZZLE(CLOUD, -6, ICE_DRIZZLE),
        DENSE_FREEZING_DRIZZLE(CLOUD, -6, DENSE_ICE_DRIZZLE),
        LIGHT_RAIN(CLOUD, -6, LIGHT_DROPS),
        RAINY(CLOUD, -6, RAIN),
        HEAVY_RAIN(CLOUD, -6, DOWNPOUR),
        FREEZING_RAIN(CLOUD, -6, ICE_RAIN),
        HEAVY_FREEZING_RAIN(CLOUD, -6, HEAVY_ICE_RAIN),
        LIGHT_SNOW(CLOUD, -6, LIGHT_FLAKES),
        SNOWFALL(CLOUD, -6, SNOW),
        BLIZZARD(CLOUD, -6, SNOW_SQUALL),
        GRAINS(CLOUD, -6, GRAIN_DOTS),
        LIGHT_SHOWERS(CLOUD, -6, BRIEF_RAIN),
        SHOWERS(CLOUD, -6, RAIN_BANDS),
        VIOLENT_SHOWERS(CLOUD, -6, SQUALL),
        SNOW_SHOWERS(CLOUD, -6, FLURRY),
        HEAVY_SNOW_SHOWERS(CLOUD, -6, FLURRIES),
        STORM(CLOUD, -6, BOLT),
        HAILSTORM(CLOUD, -6, HAIL_BOLT),
        HEAVY_STORM(CLOUD, -6, DOUBLE_BOLT),
        SEVERE_STORM(CLOUD, -6, SEVERE_BOLT),
        LOADING(null, 0, UNKNOWN);

        final Cell[] cells;
        final MatrixFrame rest = new MatrixFrame();

        Icon(Pattern cloud, int offset, Pattern... details) {
            List<Cell> points = new ArrayList<>();
            if (cloud != null) add(points, cloud, offset, true);
            for (Pattern detail : details) add(points, detail, 0, false);
            cells = points.toArray(new Cell[0]);
            for (Cell cell : cells) rest.place(cell.x(), cell.y(), cell.tone());
        }

        private static void add(List<Cell> cells, Pattern pattern, int offsetY, boolean cloud) {
            for (int row = 0; row < pattern.rows.length; row++) {
                String patternRow = pattern.rows[row];
                for (int column = 0; column < patternRow.length(); column++) {
                    char pixel = patternRow.charAt(column);
                    float tone = switch (pixel) {
                        case '#', '+' -> 1f;
                        case 'o' -> .66f;
                        case ':' -> .34f;
                        case ',' -> .19f;
                        default -> 0f;
                    };
                    if (tone > 0f) {
                        cells.add(new Cell(pattern.left + column, pattern.top + row + offsetY,
                                pixel == '+', cloud, tone));
                    }
                }
            }
        }
    }

    static Icon icon(int code, boolean day) {
        return switch (code) {
            case 0 -> day ? Icon.CLEAR : Icon.NIGHT;
            case 1 -> day ? Icon.MOSTLY_SUNNY : Icon.MOSTLY_CLEAR;
            case 2 -> day ? Icon.PARTLY_DAY : Icon.PARTLY_NIGHT;
            case WeatherData.MOSTLY_CLOUDY -> Icon.MOSTLY_CLOUDY;
            case 3 -> Icon.OVERCAST;
            case 45 -> Icon.MIST;
            case 48 -> Icon.RIME;
            case 51 -> Icon.SPARSE_DRIZZLE;
            case 53 -> Icon.DRIZZLING;
            case 55 -> Icon.DENSE_DRIZZLE;
            case 56 -> Icon.FREEZING_DRIZZLE;
            case 57 -> Icon.DENSE_FREEZING_DRIZZLE;
            case 61 -> Icon.LIGHT_RAIN;
            case 63 -> Icon.RAINY;
            case 65 -> Icon.HEAVY_RAIN;
            case 66 -> Icon.FREEZING_RAIN;
            case 67 -> Icon.HEAVY_FREEZING_RAIN;
            case 71 -> Icon.LIGHT_SNOW;
            case 73 -> Icon.SNOWFALL;
            case 75 -> Icon.BLIZZARD;
            case 77 -> Icon.GRAINS;
            case 80 -> Icon.LIGHT_SHOWERS;
            case 81 -> Icon.SHOWERS;
            case 82 -> Icon.VIOLENT_SHOWERS;
            case 85 -> Icon.SNOW_SHOWERS;
            case 86 -> Icon.HEAVY_SNOW_SHOWERS;
            case 95 -> Icon.STORM;
            case 96 -> Icon.HAILSTORM;
            case 97 -> Icon.HEAVY_STORM;
            case 99 -> Icon.SEVERE_STORM;
            default -> Icon.LOADING;
        };
    }

    private final Paint paint = new Paint();
    private final LruCache<Integer, Bitmap> dotStamps = new LruCache<>(24);
    private int tint = Color.WHITE;
    private Bitmap emptyGrid;
    private int emptyGridPitch;
    private int emptyGridColor;

    void inactiveGrid(Canvas canvas, int cx, int cy, int pitch, int unlit) {
        if (emptyGrid == null || emptyGridPitch != pitch || emptyGridColor != unlit) {
            Bitmap dotStamp = stamp(pitch, false);
            int dotHalfSize = dotStamp.getWidth() / 2;
            int gridCenter = MATRIX_RADIUS * pitch + dotHalfSize;
            emptyGrid = Bitmap.createBitmap(gridCenter * 2 + 1, gridCenter * 2 + 1, Bitmap.Config.ARGB_8888);
            emptyGrid.setDensity(Bitmap.DENSITY_NONE);
            emptyGridPitch = pitch;
            emptyGridColor = unlit;
            Canvas gridCanvas = new Canvas(emptyGrid);
            setTint(unlit);
            paint.setAlpha(Color.alpha(unlit));
            for (int y = -MATRIX_RADIUS; y <= MATRIX_RADIUS; y++) {
                for (int x = -MATRIX_RADIUS; x <= MATRIX_RADIUS; x++) {
                    if (x*x + y*y <= MATRIX_RADIUS*MATRIX_RADIUS) {
                        gridCanvas.drawBitmap(dotStamp, gridCenter + x*pitch - dotHalfSize,
                                gridCenter + y*pitch - dotHalfSize, paint);
                    }
                }
            }
        }
        int gridHalfSize = emptyGrid.getWidth() / 2;
        canvas.drawBitmap(emptyGrid, cx - gridHalfSize, cy - gridHalfSize, null);
    }

    void drawFrame(Canvas canvas, int cx, int cy, int pitch, int lit, MatrixFrame frame) {
        Bitmap dotStamp = stamp(pitch, false);
        setTint(lit);
        for (int i = 0; i < frame.levels.length; i++) {
            int brightness = frame.levels[i] & 255;
            if (brightness == 0) continue;
            int cellX = i % MatrixFrame.SIDE - MatrixFrame.RADIUS;
            int cellY = i / MatrixFrame.SIDE - MatrixFrame.RADIUS;
            if (cellX*cellX + cellY*cellY > MATRIX_RADIUS*MATRIX_RADIUS) continue;
            drawDot(canvas, dotStamp, cx + cellX * pitch, cy + cellY * pitch,
                    brightness * Color.alpha(lit) / 255);
        }
    }

    void temperature(Canvas canvas, String temperature, float x, float y, float scale, int color) {
        String digitsText = temperature.replace("°", "");
        boolean showDegree = temperature.endsWith("°");
        int pitch = Math.max(1, (int) (9.5f * scale));
        Bitmap stamp = stamp(pitch, true);
        setTint(color);
        paint.setAlpha(Color.alpha(color));
        int degreeLeft = Math.round(x) - stamp.getWidth() / 2;
        int left = degreeLeft - digitsText.length() * 6 * pitch;
        int top = Math.round(y) - 3 * pitch - stamp.getHeight() / 2;
        for (int i = 0; i < digitsText.length(); i++) {
            char character = digitsText.charAt(i);
            int digit = character == '-' || character == '—' ? 10 : character - '0';
            if (digit < 0 || digit > 10) continue;
            String[] digitRows = DIGITS[digit];
            int inset = digit == 10 ? 2 : (5 - digitRows[0].length()) / 2;
            drawNumeral(canvas, stamp, digitRows, left + inset * pitch, top, pitch);
            left += 6 * pitch;
        }
        if (showDegree) drawNumeral(canvas, stamp, DEGREE, left, top, pitch);
    }

    void label(Canvas canvas, String value, float x, float y, float scale, int color) {
        int[] letters = labelText.get(value);
        if (letters == null) {
            String normalizedText = java.text.Normalizer.normalize(value.toUpperCase(java.util.Locale.ROOT),
                    java.text.Normalizer.Form.NFC);
            letters = normalizedText.codePoints().toArray();
            labelText.put(value, letters);
        }
        int pitch = Math.max(1, Math.min(Math.round(2.5f * scale), (int) (198 * scale / (13 * 6))));
        int capacity = Math.max(1, (int) (198 * scale / (6 * pitch)));
        Bitmap stamp = stamp(pitch, true);
        setTint(color);
        int count = Math.min(capacity, letters.length);
        for (int i = 0; i < count; i++) {
            int codePoint = letters[i];
            boolean truncated = i == count - 1 && count < letters.length;
            if (codePoint == ' ' && !truncated) continue;
            int[] columns = truncated ? ELLIPSIS
                    : codePoint >= 'A' && codePoint <= 'Z'
                            ? LETTERS[codePoint - 'A'] : systemLetter(codePoint);
            for (int column = 0; column < 5; column++) {
                for (int row = 0; row < 7; row++) {
                    if ((columns[column] & (1 << row)) != 0) {
                        drawDot(canvas, stamp, Math.round(x) + (i * 6 + column) * pitch,
                                Math.round(y) + row * pitch, Color.alpha(color));
                    }
                }
            }
        }
    }

    // Use the system font for characters outside the Latin glyph set.
    private int[] systemLetter(int codePoint) {
        int[] glyphColumns = otherLetters.get(codePoint);
        if (glyphColumns != null) return glyphColumns;
        if (codePoint == '…') return ELLIPSIS;
        glyphColumns = new int[5];
        Bitmap mask = Bitmap.createBitmap(5, 7, Bitmap.Config.ARGB_8888);
        Paint glyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        glyphPaint.setColor(Color.WHITE);
        glyphPaint.setTextSize(24);
        String glyph = new String(Character.toChars(codePoint));
        android.graphics.Rect bounds = new android.graphics.Rect();
        glyphPaint.getTextBounds(glyph, 0, glyph.length(), bounds);
        if (!bounds.isEmpty()) {
            Canvas canvas = new Canvas(mask);
            canvas.scale(5f / bounds.width(), 7f / bounds.height());
            canvas.drawText(glyph, -bounds.left, -bounds.top, glyphPaint);
            for (int column = 0; column < 5; column++) for (int row = 0; row < 7; row++) {
                if (Color.alpha(mask.getPixel(column, row)) >= 80) {
                    glyphColumns[column] |= 1 << row;
                }
            }
        }
        otherLetters.put(codePoint, glyphColumns);
        return glyphColumns;
    }

    private void drawNumeral(Canvas canvas, Bitmap stamp, String[] rows, int left, int top, int pitch) {
        for (int row = 0; row < rows.length; row++) {
            for (int column = 0; column < rows[row].length(); column++) {
                if (rows[row].charAt(column) == '1') {
                    canvas.drawBitmap(stamp, left + column * pitch, top + row * pitch, paint);
                }
            }
        }
    }

    private Bitmap stamp(int pitch, boolean bold) {
        int cacheKey = pitch * 2 + (bold ? 1 : 0);
        Bitmap dotStamp = dotStamps.get(cacheKey);
        if (dotStamp != null) return dotStamp;

        float dotRadius = pitch * (bold ? .43f : DOT_RADIUS);
        int halfSize = (int) Math.ceil(dotRadius);
        dotStamp = Bitmap.createBitmap(halfSize * 2 + 1, halfSize * 2 + 1, Bitmap.Config.ARGB_8888);
        dotStamp.setDensity(Bitmap.DENSITY_NONE);
        // Build one antialiased circle mask and reuse it for every dot.
        int side = dotStamp.getWidth();
        int[] pixels = new int[side * side];
        int samplesPerAxis = 16;
        float squaredRadius = dotRadius * dotRadius;
        for (int pixelY = 0; pixelY < side; pixelY++) {
            for (int pixelX = 0; pixelX < side; pixelX++) {
                int covered = 0;
                for (int sampleY = 0; sampleY < samplesPerAxis; sampleY++) {
                    float dy = pixelY - halfSize + (sampleY + .5f) / samplesPerAxis - .5f;
                    for (int sampleX = 0; sampleX < samplesPerAxis; sampleX++) {
                        float dx = pixelX - halfSize + (sampleX + .5f) / samplesPerAxis - .5f;
                        if (dx * dx + dy * dy <= squaredRadius) covered++;
                    }
                }
                int alpha = (covered * 255 + samplesPerAxis * samplesPerAxis / 2)
                        / (samplesPerAxis * samplesPerAxis);
                pixels[pixelY * side + pixelX] = (alpha << 24) | 0x00FFFFFF;
            }
        }
        dotStamp.setPixels(pixels, 0, side, 0, 0, side, side);
        dotStamps.put(cacheKey, dotStamp);
        return dotStamp;
    }

    private void drawDot(Canvas canvas, Bitmap stamp, int x, int y, int alpha) {
        if (alpha == 0) return;
        paint.setAlpha(alpha);
        int dotHalfSize = stamp.getWidth() / 2;
        canvas.drawBitmap(stamp, x - dotHalfSize, y - dotHalfSize, paint);
    }

    private void setTint(int color) {
        int rgb = color | 0xFF000000;
        if (rgb == tint) return;
        tint = rgb;
        paint.setColorFilter(rgb == Color.WHITE ? null : new PorterDuffColorFilter(rgb, PorterDuff.Mode.SRC_IN));
    }

    static int mix(int from, int to, float amount) {
        return Color.argb(Math.round(Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * amount),
                Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * amount),
                Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * amount),
                Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * amount));
    }
}
