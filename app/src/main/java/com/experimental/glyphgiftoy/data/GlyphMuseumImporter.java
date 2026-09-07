package com.experimental.glyphgiftoy.data;

import com.experimental.glyphgiftoy.GlyphMatrixShape;
import com.experimental.glyphgiftoy.models.CustomAnimation;
import com.experimental.glyphgiftoy.models.CustomAnimationFrame;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;

/**
 * Imports designs exported from Glyph Museum (glyphmuseum.com), an open,
 * documented JSON format for Nothing Glyph Matrix art, distinct from this
 * app's own CustomAnimation save format.
 *
 * Format (see glyphmuseum.com/developers):
 * {
 *   "v": 4,                                  // 1 = Phone(3)/25x25/489 LEDs, 4 = Phone(4a)Pro/13x13/137 LEDs
 *   "meta": {"author": "...", "postId": 123, "url": "..."},   // optional
 *   "frames": [ { "d": 100, "p": [ ... brightness 0-255, reading order ... ] }, ... ]
 * }
 *
 * `p` holds only the LEDs that physically exist (137 or 489), walked row by
 * row, left to right within each row's active span, not a full square. This
 * importer expands that back onto the 13x13 (or 25x25) grid using the same
 * row-centering rule as GlyphMatrixShape, then stores the result as a
 * CustomAnimationFrame pixel grid — the same representation the CREATE tab's
 * pixel editor produces — so imported designs are editable, playable, and
 * saved exactly like anything made in-app.
 *
 * This is for personal use: attribution metadata is read (and can be shown
 * in the UI if wanted later) but nothing here enforces or checks Glyph
 * Museum's redistribution terms.
 */
public final class GlyphMuseumImporter {

    // LEDs per row for the Phone (3) 25x25 matrix (489 total), same rule as
    // GlyphMatrixShape.ROW_LED_COUNTS but for the bigger device. Only needed
    // here since GlyphMatrixShape itself models the (4a) Pro's 13x13/137.
    private static final int[] ROWS_25 = {
            7, 11, 15, 17, 19, 21, 21, 23, 23, 25, 25, 25, 25,
            25, 25, 25, 23, 23, 21, 21, 19, 17, 15, 11, 7
    };
    private static final int SIZE_25 = 25;
    private static final int ACTIVE_25 = 489;

    public static class ImportResult {
        public final CustomAnimation animation;
        public final String author;   // null if absent
        public final Long postId;     // null if absent
        public final String sourceUrl; // null if absent

        ImportResult(CustomAnimation animation, String author, Long postId, String sourceUrl) {
            this.animation = animation;
            this.author = author;
            this.postId = postId;
            this.sourceUrl = sourceUrl;
        }
    }

    private GlyphMuseumImporter() {}

    /**
     * True if the given raw JSON text looks like a Glyph Museum export
     * rather than this app's own CustomAnimation format. Check this before
     * falling back to Gson().fromJson(json, CustomAnimation.class), since
     * the two formats are shaped completely differently and each will
     * silently produce garbage/nulls if parsed as the other.
     */
    public static boolean looksLikeMuseumFormat(String rawJson) {
        try {
            JsonElement root = JsonParser.parseString(rawJson);
            if (!root.isJsonObject()) return false;
            JsonObject obj = root.getAsJsonObject();
            // Museum format always has "v" (a number) and "frames" (an array
            // of {d?, p} objects). Our own CustomAnimation format has no "v"
            // field and its "frames" objects look like {commands, pixels,
            // gridSize, fps} — never a bare "p" array.
            if (!obj.has("v") || !obj.has("frames")) return false;
            if (!obj.get("v").isJsonPrimitive()) return false;
            JsonElement framesEl = obj.get("frames");
            if (!framesEl.isJsonArray() || framesEl.getAsJsonArray().size() == 0) return false;
            JsonElement first = framesEl.getAsJsonArray().get(0);
            if (!first.isJsonObject()) return false;
            return first.getAsJsonObject().has("p");
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Parses a Glyph Museum export and converts it into a CustomAnimation
     * ready to hand to CustomAnimationManager.addAnimation(). Returns null
     * if the JSON doesn't parse or doesn't contain any usable frames.
     *
     * @param rawJson  the raw file contents
     * @param name     display name to give the imported animation (e.g. derived from the filename)
     */
    public static ImportResult importJson(String rawJson, String name) {
        JsonObject root;
        try {
            root = JsonParser.parseString(rawJson).getAsJsonObject();
        } catch (Exception e) {
            return null;
        }

        int version = root.has("v") && root.get("v").isJsonPrimitive() ? root.get("v").getAsInt() : 4;
        JsonArray framesArr = root.has("frames") && root.get("frames").isJsonArray()
                ? root.get("frames").getAsJsonArray() : null;
        if (framesArr == null || framesArr.size() == 0) return null;

        // Reading order -> 13x13 (or 25x25) row-major expansion depends on
        // which device this design targets. v=1 is Phone(3)/25x25/489,
        // v=4 is Phone(4a) Pro/13x13/137. Anything else: guess from the
        // length of the first frame's p array, since that's unambiguous
        // (documented explicitly by Glyph Museum itself).
        boolean isPhone3 = (version == 1);
        if (version != 1 && version != 4) {
            JsonObject firstFrame = framesArr.get(0).getAsJsonObject();
            int len = firstFrame.has("p") ? firstFrame.getAsJsonArray("p").size() : 0;
            isPhone3 = (len == ACTIVE_25);
        }

        List<CustomAnimationFrame> outFrames = new ArrayList<>();
        int targetGrid = isPhone3 ? SIZE_25 : GlyphMatrixShape.SIZE;

        for (JsonElement fe : framesArr) {
            if (!fe.isJsonObject()) continue;
            JsonObject fo = fe.getAsJsonObject();
            if (!fo.has("p") || !fo.get("p").isJsonArray()) continue;

            JsonArray pArr = fo.getAsJsonArray("p");
            int[] flat = new int[pArr.size()];
            for (int i = 0; i < pArr.size(); i++) {
                flat[i] = clamp255(pArr.get(i).getAsInt());
            }

            int[] rowMajor = isPhone3
                    ? expandFlatToGrid(flat, SIZE_25, ROWS_25)
                    : GlyphMatrixShape.fromFlat137(flat);

            CustomAnimationFrame caf = new CustomAnimationFrame(rowMajor, targetGrid);

            // "d" is a duration in ms; CustomAnimationFrame stores an fps
            // override instead, so convert (fps <= 0 means "use default").
            if (fo.has("d") && fo.get("d").isJsonPrimitive()) {
                int durationMs = Math.max(1, fo.get("d").getAsInt());
                int fps = Math.max(1, Math.round(1000f / durationMs));
                caf.setFps(fps);
            }

            outFrames.add(caf);
        }

        if (outFrames.isEmpty()) return null;

        CustomAnimation anim = new CustomAnimation(name, outFrames.size(), outFrames);
        anim.setGridSize(targetGrid);
        // Museum imports arrive as pre-expanded pixel grids already at
        // native resolution, so plain per-frame prerendering is cheap and
        // correct; no reason to disable it.
        anim.setPrerender(true);

        String author = null;
        Long postId = null;
        String url = null;
        if (root.has("meta") && root.get("meta").isJsonObject()) {
            JsonObject meta = root.getAsJsonObject("meta");
            // Read defensively per the format's own spec: drop anything
            // that doesn't fit rather than failing the whole import.
            if (meta.has("author") && meta.get("author").isJsonPrimitive()) {
                try { author = meta.get("author").getAsString(); } catch (Exception ignored) {}
            }
            if (meta.has("postId") && meta.get("postId").isJsonPrimitive()) {
                try { postId = meta.get("postId").getAsLong(); } catch (Exception ignored) {}
            }
            if (meta.has("url") && meta.get("url").isJsonPrimitive()) {
                try { url = meta.get("url").getAsString(); } catch (Exception ignored) {}
            }
        }

        return new ImportResult(anim, author, postId, url);
    }

    private static int clamp255(int v) {
        return Math.max(0, Math.min(255, v));
    }

    /** General row-centered flat-array expansion, used for the Phone (3) 25x25/489 case. */
    private static int[] expandFlatToGrid(int[] flat, int gridSize, int[] rowLedCounts) {
        int[] out = new int[gridSize * gridSize];
        int i = 0;
        for (int y = 0; y < gridSize && i < flat.length; y++) {
            int leds = rowLedCounts[y];
            int colStart = (gridSize - leds) / 2;
            for (int x = colStart; x < colStart + leds && i < flat.length; x++) {
                out[y * gridSize + x] = flat[i++];
            }
        }
        return out;
    }
}
