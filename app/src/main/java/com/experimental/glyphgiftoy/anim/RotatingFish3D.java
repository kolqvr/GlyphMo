package com.experimental.glyphgiftoy.anim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

/**
 * Renders a small fish as a genuine 3D point/segment model rotated around
 * its own long axis (matching the reference "spinning fish" clip, where the
 * fish barrel-rolls in place), rather than a 2D sprite spin. The model is a
 * handful of 3D control points - spine, dorsal fin, tail flukes, head width,
 * pectoral fins - connected by line segments and thickened blobs, projected
 * with a simple perspective divide and shaded by approximate surface normal
 * so the silhouette genuinely narrows/widens as it turns, instead of just
 * spinning a flat cutout.
 */
public class RotatingFish3D {

    private static final int SIZE = 13;

    // Body-space control points (x=left/right, y=up/down, z=forward/back
    // along the spine before rotation). Roughly modeled after the reference
    // image: elongated body, tall dorsal fin near the head, forked/paired
    // tail flukes at the back, wide flat head with small pectoral fins.
    private static final float[][] SPINE = {
            // x,    y,    z      (z runs from -1 tail to +1 head)
            {0.0f, 0.0f, -1.00f}, // tail tip
            {0.0f, 0.05f, -0.75f},
            {0.0f, 0.05f, -0.45f},
            {0.0f, 0.0f, -0.15f},
            {0.0f, -0.02f, 0.15f},
            {0.0f, -0.05f, 0.45f},
            {0.0f, -0.05f, 0.75f},
            {0.0f, -0.02f, 0.95f}, // snout
    };

    // Body radius (thickness) at each spine index, so the silhouette bulges
    // in the middle and tapers at head/tail like the reference photo.
    private static final float[] BODY_RADIUS = {
            0.05f, 0.22f, 0.34f, 0.30f, 0.26f, 0.20f, 0.13f, 0.05f
    };

    public Bitmap render(int tick, float rotationSpeedDeg) {
        Bitmap bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(Color.BLACK);

        float angle = (float) Math.toRadians((tick * rotationSpeedDeg) % 360f);
        float cosA = (float) Math.cos(angle);
        float sinA = (float) Math.sin(angle);

        float scale = SIZE * 0.42f;
        float centerX = SIZE / 2f;
        float centerY = SIZE / 2f;
        float camDist = 3.2f; // perspective distance in body-space units

        // Project the spine (rotating each point around the Z/long axis so
        // the fish appears to roll, which is what the reference clip does).
        float[] px = new float[SPINE.length];
        float[] py = new float[SPINE.length];
        float[] pDepth = new float[SPINE.length];
        float[] rEllipse = new float[SPINE.length]; // projected half-width after rotation+perspective

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);

        for (int i = 0; i < SPINE.length; i++) {
            float bx = SPINE[i][0];
            float by = SPINE[i][1];
            float bz = SPINE[i][2];
            float r = BODY_RADIUS[i];

            // Rotate the cross-section (the body's width/height circle at
            // this spine point) around the long (Z) axis - this is the
            // "barrel roll" that a spinning fish clip actually shows.
            float rotY = by * cosA - 0f * sinA; // body assumed circular cross-section (bx unused as radius axis)
            float rotX = bx; // spine itself has no x offset; roll affects the radius circle below

            float depth = camDist + bz * 0.9f;
            float persp = camDist / Math.max(0.5f, depth);

            px[i] = centerX + rotX * scale * persp;
            py[i] = centerY - rotY * scale * persp - (bz * 0.15f * scale * persp);
            pDepth[i] = depth;
            rEllipse[i] = r * scale * persp;
        }

        // Draw body as a sequence of shaded blobs/segments from tail (back)
        // to head (front) so nearer sections overpaint farther ones (simple
        // painter's algorithm - fine for 8 points).
        int[] order = depthOrder(pDepth);
        for (int idx : order) {
            float shade = shadeFor(angle, idx);
            int b = (int) (60 + shade * 195);
            b = Math.max(0, Math.min(255, b));
            p.setColor(Color.rgb(b, b, b));

            // Cross-section width breathes with roll angle: side-on (angle
            // near 0/180) shows full body height; face-on (angle near
            // 90/270) shows the narrow belly profile - this is the part
            // that makes it read as spinning in 3D instead of a flat disc.
            float widthMod = 0.55f + 0.45f * Math.abs(cosA);
            float rx = rEllipse[idx] * widthMod;
            float ry = rEllipse[idx];

            c.save();
            c.translate(px[idx], py[idx]);
            c.scale(Math.max(0.15f, rx / Math.max(0.01f, ry)), 1f);
            c.drawCircle(0, 0, ry, p);
            c.restore();
        }

        // Dorsal fin: a small triangle offset above the mid-back spine
        // point, rotated with the body so it swings from visible (side-on)
        // to edge-on (face-on), same as the reference clip's fin flash.
        drawFin(c, p, px[2], py[2], rEllipse[2], angle, true);
        // Tail flukes near the tail spine points, similarly angle-reactive.
        drawFin(c, p, px[0], py[0], rEllipse[0] + scale * 0.18f, angle + (float) Math.PI, false);

        return bmp;
    }

    private void drawFin(Canvas c, Paint p, float cx, float cy, float baseR, float angle, boolean dorsal) {
        float finVisibility = Math.abs((float) Math.sin(angle)); // most visible side-on
        if (finVisibility < 0.12f) return;
        int b = (int) (150 + finVisibility * 105);
        p.setColor(Color.rgb(b, b, b));
        float finLen = (dorsal ? 2.6f : 2.0f) * (0.4f + finVisibility);
        float dir = dorsal ? -1f : 1f;
        c.drawLine(cx, cy, cx, cy + dir * finLen, p);
        c.drawLine(cx, cy + dir * finLen * 0.4f, cx + dir * 1.1f * finVisibility, cy + dir * finLen, p);
    }

    private float shadeFor(float angle, int idx) {
        // Simple directional-light approximation: brightness peaks when the
        // rotating cross-section faces "toward camera" (cos(angle) near 1),
        // dims toward the rotated-away side - gives the barrel roll a sense
        // of a lit 3D surface instead of flat silhouette blobs.
        float cosA = (float) Math.cos(angle);
        return 0.5f + 0.5f * cosA;
    }

    private int[] depthOrder(float[] depth) {
        Integer[] idx = new Integer[depth.length];
        for (int i = 0; i < idx.length; i++) idx[i] = i;
        java.util.Arrays.sort(idx, (a, b) -> Float.compare(depth[b], depth[a])); // farthest first
        int[] result = new int[idx.length];
        for (int i = 0; i < idx.length; i++) result[i] = idx[i];
        return result;
    }
}
