package com.experimental.glyphgiftoy.render;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.util.Log;

import com.experimental.glyphgiftoy.GlyphMatrixShape;
import com.nothing.ketchum.Glyph;
import com.nothing.ketchum.GlyphMatrixManager;

/**
 * The newer rendering method, matching how Glyph Museum's own app talks to
 * the hardware (confirmed by decompiling it: it calls
 * IGlyphService.setAppMatrixColors directly with a 137-element int[],
 * never touching setImageSource at all). Sends the 137 real LED brightness
 * values directly via GlyphMatrixManager.setAppMatrixFrame(int[]), skipping
 * the SDK's own bitmap-scaling/grayscale-conversion pipeline entirely.
 *
 * This is the default renderer (see AppSettings.rendererMode) since it's
 * what testing showed actually matches the in-app Live View preview
 * exactly, with no smearing/bleed and correct handling of the phone's
 * Glyph brightness setting.
 */
public class RawGlyphRenderer implements GlyphRenderer {

    private static final String TAG = "RawGlyphRenderer";

    @Override
    public String getLabel() {
        return "RAW (setAppMatrixFrame)";
    }

    @Override
    public void register(GlyphMatrixManager gm) {
        gm.register(Glyph.DEVICE_25111p);
    }

    @Override
    public void sendFrame(GlyphMatrixManager gm, Bitmap frame, int brightness, int scale) {
        int[] appFrame = bitmapToAppMatrixFrame(frame);

        // Fold in brightness manually here, since there's no
        // GlyphMatrixObject.Builder in this path to call setBrightness on.
        if (brightness < 255) {
            int b = Math.max(0, Math.min(255, brightness));
            for (int i = 0; i < appFrame.length; i++) {
                appFrame[i] = (appFrame[i] * b) / 255;
            }
        }
        // Note: scale (zoom) has no equivalent here since there's no
        // bitmap left to resize by this point — scale is only meaningful
        // under SdkGlyphRenderer's "show on Glyph now" preview path.

        try {
            gm.setAppMatrixFrame(appFrame);
        } catch (Exception e) {
            Log.e(TAG, "setAppMatrixFrame failed", e);
        }
    }

    /**
     * Converts a 13x13 ARGB bitmap into the raw 137-length "reading order"
     * brightness array that GlyphMatrixManager.setAppMatrixFrame(int[])
     * expects — the same array shape used by Glyph Museum's own JSON
     * export format and by its app internally.
     *
     * Each entry is a plain 0-255 brightness derived from the bitmap's RGB
     * using the same luma weights the SDK itself uses elsewhere
     * (299/587/114 per mille), so existing content (built-in animations,
     * custom animations, fluid, music-sync) needs no changes to work under
     * either renderer — only this final hop to hardware differs.
     */
    private int[] bitmapToAppMatrixFrame(Bitmap bmp13x13) {
        int[] out = new int[GlyphMatrixShape.ACTIVE_LED_COUNT];
        if (bmp13x13 == null || bmp13x13.getWidth() != GlyphMatrixShape.SIZE
                || bmp13x13.getHeight() != GlyphMatrixShape.SIZE) {
            return out;
        }
        int i = 0;
        for (int y = 0; y < GlyphMatrixShape.SIZE; y++) {
            int leds = GlyphMatrixShape.rowLedCount(y);
            int colStart = GlyphMatrixShape.rowStart(y);
            for (int x = colStart; x < colStart + leds; x++) {
                int argb = bmp13x13.getPixel(x, y);
                int alpha = Color.alpha(argb);
                int r = Color.red(argb);
                int g = Color.green(argb);
                int b = Color.blue(argb);
                int gray = (r * 299 + g * 587 + b * 114) / 1000;
                gray = Math.min(255, gray);
                // Fold alpha in the same spirit as the SDK's own low-alpha
                // cutoff, so masked/transparent pixels stay off.
                int brightness = (alpha < 10) ? 0 : (gray * alpha) / 255;
                out[i++] = Math.max(0, Math.min(255, brightness));
            }
        }
        return out;
    }
}
