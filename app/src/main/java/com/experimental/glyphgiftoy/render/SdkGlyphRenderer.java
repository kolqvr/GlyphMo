package com.experimental.glyphgiftoy.render;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.Log;

import com.nothing.ketchum.Glyph;
import com.nothing.ketchum.GlyphMatrixFrame;
import com.nothing.ketchum.GlyphMatrixManager;
import com.nothing.ketchum.GlyphMatrixObject;

/**
 * The original rendering method this app used (from the very first fork):
 * GlyphMatrixObject.Builder().setImageSource(bitmap), sent via
 * GlyphMatrixFrame/setMatrixFrame.
 *
 * This goes through the SDK's own GlyphMatrixUtils.convertToGlyphMatrix,
 * which internally rescales the bitmap through an always-filtered
 * (bilinear) Matrix transform and a luma-weighted grayscale conversion —
 * machinery meant for arbitrary photos/drawables, not pixel-exact 1:1
 * matrix art. Kept as a selectable option (Modules > Renderer > SDK) for
 * comparison; RawGlyphRenderer is the default and generally the better
 * choice on real hardware (see RawGlyphRenderer's docs).
 */
public class SdkGlyphRenderer implements GlyphRenderer {

    private static final String TAG = "SdkGlyphRenderer";
    private final Context mAppContext;

    public SdkGlyphRenderer(Context appContext) {
        mAppContext = appContext.getApplicationContext();
    }

    @Override
    public String getLabel() {
        return "SDK (setImageSource)";
    }

    @Override
    public void register(GlyphMatrixManager gm) {
        // DEVICE_25111p is the Phone (4a) Pro's Glyph Matrix (13x13/137
        // LEDs). DEVICE_23112 (what the original fork used) is the Phone
        // (3)'s different 25x25/489 matrix — registering as the wrong
        // device was a likely contributor to pixel bleed/ghosting, since
        // the SDK's internal per-device scaling/shape logic would have
        // been running against the wrong device's dimensions on every
        // single frame.
        gm.register(Glyph.DEVICE_25111p);
    }

    @Override
    public void sendFrame(GlyphMatrixManager gm, Bitmap frame, int brightness, int scale) {
        GlyphMatrixObject obj = new GlyphMatrixObject.Builder()
                .setImageSource(frame)
                .setPosition(0, 0)
                .setScale(scale)
                .setBrightness(Math.max(0, Math.min(255, brightness)))
                .build();

        GlyphMatrixFrame matrixFrame = new GlyphMatrixFrame.Builder()
                .addTop(obj)
                .build(mAppContext);

        try {
            gm.setMatrixFrame(matrixFrame);
        } catch (Exception e) {
            Log.e(TAG, "setMatrixFrame failed", e);
        }
    }
}
