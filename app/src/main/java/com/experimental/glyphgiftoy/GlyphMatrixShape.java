package com.experimental.glyphgiftoy;

/**
 * The Nothing Phone (4a) Pro Glyph Matrix is a circle of 137 real LEDs cut out
 * of a 13x13 square grid — not a full 169-cell square. Each row is centered
 * inside the grid and only holds a fixed number of LEDs:
 *
 *   row:  0  1  2  3  4  5  6  7  8  9 10 11 12
 *   LEDs: 5  9 11 11 13 13 13 13 13 11 11  9  5   (sums to 137)
 *
 * This matches the Glyph Museum open format spec (glyphmuseum.com/developers,
 * v=4 resolution) and is the same layout the physical hardware exposes.
 *
 * Every place in this app that builds a 13x13 bitmap for the hardware, or
 * draws a 13x13 preview, should mask against this shape. Cells outside the
 * mask are not just "off" — they don't correspond to a physical LED at all,
 * so feeding them non-zero data is what was causing pixels to bleed/double
 * onto neighboring real LEDs when the SDK reconciled the square bitmap down
 * to its native 137-LED buffer.
 */
public final class GlyphMatrixShape {

    public static final int SIZE = 13;

    // LEDs per row, top to bottom. Sums to 137.
    public static final int[] ROW_LED_COUNTS = {
            5, 9, 11, 11, 13, 13, 13, 13, 13, 11, 11, 9, 5
    };

    public static final int ACTIVE_LED_COUNT = 137;

    // mask[y * SIZE + x] == true if that cell is a real, physically addressable LED.
    private static final boolean[] MASK = buildMask();

    private GlyphMatrixShape() {}

    private static boolean[] buildMask() {
        boolean[] mask = new boolean[SIZE * SIZE];
        int total = 0;
        for (int y = 0; y < SIZE; y++) {
            int leds = ROW_LED_COUNTS[y];
            int colStart = (SIZE - leds) / 2; // rows are centered
            for (int x = colStart; x < colStart + leds; x++) {
                mask[y * SIZE + x] = true;
            }
            total += leds;
        }
        if (total != ACTIVE_LED_COUNT) {
            throw new IllegalStateException("GlyphMatrixShape row pattern does not sum to 137: " + total);
        }
        return mask;
    }

    /** True if (x, y) is a real LED on the physical matrix. */
    public static boolean isActive(int x, int y) {
        if (x < 0 || x >= SIZE || y < 0 || y >= SIZE) return false;
        return MASK[y * SIZE + x];
    }

    /** First active column in the given row, or -1 if the row index is invalid. */
    public static int rowStart(int y) {
        if (y < 0 || y >= SIZE) return -1;
        int leds = ROW_LED_COUNTS[y];
        return (SIZE - leds) / 2;
    }

    /** Number of active LEDs in the given row, or 0 if the row index is invalid. */
    public static int rowLedCount(int y) {
        if (y < 0 || y >= SIZE) return 0;
        return ROW_LED_COUNTS[y];
    }

    /**
     * Zeroes out (sets alpha/brightness to 0) every pixel in a 13x13
     * ARGB_8888 bitmap that falls outside the physical LED mask. Call this
     * right before handing a bitmap to GlyphMatrixObject.Builder.setImageSource
     * so the SDK never has to fold "phantom" corner data onto real LEDs.
     */
    public static void applyMask(android.graphics.Bitmap bmp13x13) {
        if (bmp13x13 == null) return;
        if (bmp13x13.getWidth() != SIZE || bmp13x13.getHeight() != SIZE) return;
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                if (!isActive(x, y)) {
                    bmp13x13.setPixel(x, y, android.graphics.Color.TRANSPARENT);
                }
            }
        }
    }

    /**
     * Masks a flat row-major brightness array (length SIZE*SIZE) in place,
     * zeroing cells outside the physical LED shape. Used for the pixel-grid
     * (CustomAnimationFrame) representation.
     */
    public static void applyMask(int[] rowMajorBrightness) {
        if (rowMajorBrightness == null || rowMajorBrightness.length < SIZE * SIZE) return;
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                if (!isActive(x, y)) {
                    rowMajorBrightness[y * SIZE + x] = 0;
                }
            }
        }
    }

    /**
     * Flattens a 13x13 row-major brightness array into the 137-length
     * "reading order" array used by the Glyph Museum JSON format (row by
     * row, left to right within each row's active span).
     */
    public static int[] toFlat137(int[] rowMajor13x13) {
        int[] out = new int[ACTIVE_LED_COUNT];
        int i = 0;
        for (int y = 0; y < SIZE; y++) {
            int leds = ROW_LED_COUNTS[y];
            int colStart = (SIZE - leds) / 2;
            for (int x = colStart; x < colStart + leds; x++) {
                int v = 0;
                if (rowMajor13x13 != null && rowMajor13x13.length >= SIZE * SIZE) {
                    v = rowMajor13x13[y * SIZE + x];
                }
                out[i++] = Math.max(0, Math.min(255, v));
            }
        }
        return out;
    }

    /**
     * Expands a flat 137-length "reading order" array (Glyph Museum format)
     * back onto a 13x13 row-major grid. Cells outside the mask are left at 0.
     */
    public static int[] fromFlat137(int[] flat137) {
        int[] out = new int[SIZE * SIZE];
        if (flat137 == null) return out;
        int i = 0;
        for (int y = 0; y < SIZE && i < flat137.length; y++) {
            int leds = ROW_LED_COUNTS[y];
            int colStart = (SIZE - leds) / 2;
            for (int x = colStart; x < colStart + leds && i < flat137.length; x++) {
                out[y * SIZE + x] = flat137[i++];
            }
        }
        return out;
    }
}
