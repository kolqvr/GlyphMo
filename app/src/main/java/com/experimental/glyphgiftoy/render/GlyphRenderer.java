package com.experimental.glyphgiftoy.render;

import android.graphics.Bitmap;
import com.nothing.ketchum.GlyphMatrixManager;

/**
 * Abstracts the one thing that actually differs between the two rendering
 * methods this app supports: how a finished 13x13 frame bitmap gets handed
 * to the hardware. Everything else — animation generation, music sync,
 * fluid simulation, timers, custom animation playback, the render loop
 * itself — is identical regardless of which renderer is active, and stays
 * in GifGlyphToyService untouched.
 *
 * There is deliberately only ever one GifGlyphToyService instance and one
 * GlyphRenderer in use at a time — the service asks AppSettings which
 * renderer to use on every frame (see AppSettings.rendererMode), so there
 * is no separate service/process to keep in sync and no risk of the
 * renderer "forgetting" state: whichever mode is selected applies equally
 * to built-in animations, custom animations, fluid, and music-sync, since
 * they all funnel through the same single send call.
 */
public interface GlyphRenderer {

    /**
     * Short, unambiguous label for this renderer, shown in the persistent
     * notification while the toy is running. This exists so it's possible
     * to confirm which renderer is actually active straight from the
     * notification shade — the ground truth of which class got
     * instantiated — without needing to trust the Modules tab toggle's
     * visual state or dig through logcat.
     */
    String getLabel();

    /**
     * Registers this renderer's device with the SDK. Called once, from
     * GlyphMatrixManager.Callback#onServiceConnected.
     */
    void register(GlyphMatrixManager gm);

    /**
     * Sends one finished 13x13 ARGB_8888 frame to the hardware.
     *
     * @param gm         the shared GlyphMatrixManager instance
     * @param frame      the 13x13 frame bitmap for this tick
     * @param brightness 0-255 global brightness override (255 = no override)
     * @param scale      0-100+ zoom override, only meaningful to renderers
     *                   that go through GlyphMatrixObject (SDK); RAW has no
     *                   equivalent since there's no bitmap left to resize
     *                   by the time it builds its raw array.
     */
    void sendFrame(GlyphMatrixManager gm, Bitmap frame, int brightness, int scale);
}
