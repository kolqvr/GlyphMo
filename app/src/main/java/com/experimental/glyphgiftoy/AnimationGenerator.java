package com.experimental.glyphgiftoy;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

import com.experimental.glyphgiftoy.anim.RotatingFish3D;
import com.experimental.glyphgiftoy.audio.AudioAnalyzer;
import com.experimental.glyphgiftoy.audio.MusicVisualizationEngine;
import com.experimental.glyphgiftoy.data.AppSettings;
import com.experimental.glyphgiftoy.fluid.FluidRenderer;
import com.experimental.glyphgiftoy.models.CustomAnimation;
import com.experimental.glyphgiftoy.models.CustomAnimationFrame;
import com.experimental.glyphgiftoy.models.DrawCommand;
import com.experimental.glyphgiftoy.models.MusicVisualizationMapping;

import java.util.Map;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Renders every built-in animation, the music visualizer, the fluid
 * simulation module, and custom user animations to a 13x13 ARGB_8888
 * bitmap. Indices for getFrame() come from AnimationRegistry - do not
 * hardcode animation numbers elsewhere.
 */
public class AnimationGenerator {
    public static final int SIZE = 13;

    // Optional; set once by GifGlyphToyService so renderPixelFrame's
    // downsample mode (threshold vs box-filter) can follow the user's
    // Create-tab setting. Left null-safe so tests/other callers that never
    // set it still work (falls back to threshold, see renderPixelFrame).
    private AppSettings mSettings;

    public void setSettings(AppSettings settings) {
        this.mSettings = settings;
    }

    private final float[] smoothedHeights = new float[9];
    private static final float DECAY_FACTOR = 0.05f;

    private final RotatingFish3D fish = new RotatingFish3D();

    // Prerender cache for custom animations: animation id -> array of
    // Bitmaps, one per frame, built once and reused every tick instead of
    // re-walking DrawCommand lists or pixel grids every frame. Invalidate
    // (remove the entry) whenever a custom animation is edited/deleted.
    private final Map<String, Bitmap[]> prerenderCache = new HashMap<>();

    public void invalidateCustomCache(String animationId) {
        prerenderCache.remove(animationId);
    }

    public void clearCustomCache() {
        prerenderCache.clear();
    }

    // -----------------------------------------------------------------
    // Built-in animations
    // -----------------------------------------------------------------

    public Bitmap getFrame(int animIndex, int tick) {
        switch (animIndex) {
            case AnimationRegistry.ANIM_PULSE: return animPulse(tick);
            case AnimationRegistry.ANIM_SNOWFLAKES: return animSnowflakes(tick);
            case AnimationRegistry.ANIM_RAIN: return animRain(tick);
            case AnimationRegistry.ANIM_SPARKLES: return animSparkles(tick);
            case AnimationRegistry.ANIM_ROTATING_FISH: return fish.render(tick, 9f);
            case AnimationRegistry.ANIM_RIPPLE: return animRipple(tick);
            case AnimationRegistry.ANIM_ORBIT: return animOrbit(tick);
            case AnimationRegistry.ANIM_STARFIELD: return animStarfield(tick);
            case AnimationRegistry.ANIM_PLASMA: return animPlasma(tick);
            default: return animPulse(tick);
        }
    }

    private Bitmap createBitmap() {
        Bitmap bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(Color.BLACK);
        return bmp;
    }

    private Paint whitePaint() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        return p;
    }

    /** Original implementation, left unchanged as requested. */
    private Bitmap animPulse(int tick) {
        Bitmap bmp = createBitmap();
        Canvas c = new Canvas(bmp);
        Paint p = whitePaint();
        float phase = (float) (Math.sin(tick * 0.15)) * 0.5f + 0.5f;
        c.drawCircle(SIZE / 2f, SIZE / 2f, 1.5f + phase * 4.5f, p);
        return bmp;
    }

    /**
     * Falling snow. Each of the 8 flakes has a fixed per-flake seed so its
     * horizontal wobble and fall timing stay consistent frame to frame
     * instead of jumping around randomly.
     */
    private Bitmap animSnowflakes(int tick) {
        Bitmap bmp = createBitmap();
        Canvas c = new Canvas(bmp);
        Paint p = whitePaint();

        for (int i = 0; i < 8; i++) {
            int seed = i * 17;
            float baseX = seed % SIZE;
            float y = ((tick * 0.5f + i * 2) % (SIZE * 2)) - SIZE;
            float wobble = (float) Math.sin(seed * 0.1f + tick * 0.05f) * 2f;
            float x = baseX + wobble;

            if (y >= 0 && y < SIZE) {
                int ix = (int) x;
                int iy = (int) y;
                if (ix >= 0 && ix < SIZE) {
                    c.drawRect(ix, iy, ix + 1, iy + 1, p);
                }
            }
        }
        return bmp;
    }

    /** Straight-falling rain streaks with per-drop speed variation and a short trail. */
    private Bitmap animRain(int tick) {
        Bitmap bmp = createBitmap();
        Canvas c = new Canvas(bmp);

        for (int i = 0; i < 10; i++) {
            int seed = i * 29;
            float x = seed % SIZE;
            float speed = 0.7f + (seed % 5) * 0.15f;
            float y = ((tick * speed) + (seed % SIZE)) % (SIZE + 4) - 2;

            for (int trail = 0; trail < 3; trail++) {
                float ty = y - trail;
                if (ty >= 0 && ty < SIZE) {
                    int brightness = 255 - trail * 80;
                    if (brightness < 0) continue;
                    Paint p = new Paint();
                    p.setColor(Color.rgb(brightness, brightness, brightness));
                    c.drawRect((int) x, (int) ty, (int) x + 1, (int) ty + 1, p);
                }
            }
        }
        return bmp;
    }

    /** Twinkling stars: fixed positions, brightness pulses independently per star. */
    private Bitmap animSparkles(int tick) {
        Bitmap bmp = createBitmap();
        Canvas c = new Canvas(bmp);

        for (int i = 0; i < 14; i++) {
            int seed = i * 37;
            int x = (seed * 7) % SIZE;
            int y = (seed * 11) % SIZE;

            float twinkle = (float) Math.abs(Math.sin(tick * 0.1f + i * 0.7f));
            int brightness = (int) (twinkle * twinkle * 255); // squared for punchier on/off contrast
            if (brightness < 8) continue;

            Paint p = new Paint();
            p.setColor(Color.rgb(brightness, brightness, brightness));
            c.drawRect(x, y, x + 1, y + 1, p);
        }
        return bmp;
    }

    /** Concentric rings expanding outward and fading, like a droplet impact. */
    private Bitmap animRipple(int tick) {
        Bitmap bmp = createBitmap();
        Canvas c = new Canvas(bmp);
        float cx = SIZE / 2f;
        float cy = SIZE / 2f;

        for (int ring = 0; ring < 3; ring++) {
            float phase = ((tick * 0.4f) + ring * 3.5f) % 10f;
            float radius = phase * 0.85f;
            int brightness = (int) (255 * Math.max(0, 1f - phase / 10f));
            if (brightness <= 0) continue;
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1f);
            p.setColor(Color.rgb(brightness, brightness, brightness));
            c.drawCircle(cx, cy, radius, p);
        }
        return bmp;
    }

    /** Two dots orbiting the center on offset paths, trailing slightly. */
    private Bitmap animOrbit(int tick) {
        Bitmap bmp = createBitmap();
        Canvas c = new Canvas(bmp);
        float cx = SIZE / 2f;
        float cy = SIZE / 2f;
        float r = SIZE * 0.36f;

        for (int body = 0; body < 2; body++) {
            double angle = Math.toRadians(tick * (body == 0 ? 8 : -13) + body * 180);
            float x = cx + (float) Math.cos(angle) * r;
            float y = cy + (float) Math.sin(angle) * r * 0.6f; // slightly elliptical path
            Paint p = whitePaint();
            c.drawCircle(x, y, 1.1f, p);
        }
        Paint centerP = new Paint();
        centerP.setColor(Color.rgb(60, 60, 60));
        c.drawCircle(cx, cy, 0.8f, centerP);
        return bmp;
    }

    /** Simple depth-simulated starfield: points move outward from center and reset. */
    private static final float[][] STARFIELD_SEEDS = buildStarSeeds(10);

    private static float[][] buildStarSeeds(int count) {
        float[][] seeds = new float[count][3]; // angle, startOffset, speed
        for (int i = 0; i < count; i++) {
            seeds[i][0] = (float) ((i * 137.5) % 360.0); // golden-angle spread
            seeds[i][1] = (i * 0.37f) % 1f;
            seeds[i][2] = 0.6f + (i % 4) * 0.15f;
        }
        return seeds;
    }

    private Bitmap animStarfield(int tick) {
        Bitmap bmp = createBitmap();
        Canvas c = new Canvas(bmp);
        float cx = SIZE / 2f;
        float cy = SIZE / 2f;
        float maxDist = SIZE * 0.75f;

        for (float[] seed : STARFIELD_SEEDS) {
            double angleRad = Math.toRadians(seed[0]);
            float dist = ((tick * 0.12f * seed[2]) + seed[1] * maxDist) % maxDist;
            float x = cx + (float) Math.cos(angleRad) * dist;
            float y = cy + (float) Math.sin(angleRad) * dist;
            int brightness = (int) (60 + (dist / maxDist) * 195); // brighter as it moves outward = "closer"
            if (x < 0 || x >= SIZE || y < 0 || y >= SIZE) continue;
            Paint p = new Paint();
            p.setColor(Color.rgb(brightness, brightness, brightness));
            c.drawRect((int) x, (int) y, (int) x + 1, (int) y + 1, p);
        }
        return bmp;
    }

    /** Classic plasma-style interference pattern from summed sine fields. */
    private Bitmap animPlasma(int tick) {
        Bitmap bmp = createBitmap();
        Canvas c = new Canvas(bmp);
        float t = tick * 0.08f;

        for (int x = 0; x < SIZE; x++) {
            for (int y = 0; y < SIZE; y++) {
                double v = Math.sin(x * 0.5 + t)
                        + Math.sin(y * 0.5 + t * 1.3)
                        + Math.sin((x + y) * 0.35 + t * 0.7)
                        + Math.sin(Math.sqrt((x - 6) * (x - 6) + (y - 6) * (y - 6)) * 0.6 - t);
                double norm = (v + 4) / 8.0; // v ranges roughly -4..4
                int brightness = (int) Math.max(0, Math.min(255, norm * 255));
                Paint p = new Paint();
                p.setColor(Color.rgb(brightness, brightness, brightness));
                c.drawRect(x, y, x + 1, y + 1, p);
            }
        }
        return bmp;
    }

    // -----------------------------------------------------------------
    // Music visualizer - all modes are driven directly by real captured
    // audio data (raw waveform samples or FFT magnitudes), not by
    // synthesized/invented signal shapes.
    // -----------------------------------------------------------------

    public static final int MUSIC_MODE_OSCILLOSCOPE = 0;
    public static final int MUSIC_MODE_BARS = 1;
    public static final int MUSIC_MODE_RIPPLE = 2;

    private final AudioAnalyzer.BeatDetector bassBeatDetector = new AudioAnalyzer.BeatDetector(43); // ~1s history at 1024-sample/43fps windows, per the Patin algorithm
    private final java.util.List<Float> ripplePulses = new java.util.ArrayList<>(); // active ripple radii, one per recent beat

    /**
     * @param waveform raw Visualizer waveform bytes (unsigned 8-bit PCM), used by Oscilloscope mode.
     * @param fft raw Visualizer FFT bytes, used by every other mode.
     * @param animationIndex one of MUSIC_MODE_*.
     * @param sensitivity gain applied before thresholding/scaling.
     * @param dataPoints number of samples/bins to actually plot (lets the display be denser or sparser than the raw capture).
     */
    public Bitmap animMusicSync(byte[] waveform, byte[] fft, int animationIndex, int tick,
                                 float sensitivity, float smoothing, int dataPoints) {
        Bitmap bmp = createBitmap();
        Canvas c = new Canvas(bmp);
        Paint p = whitePaint();

        switch (animationIndex) {
            case MUSIC_MODE_OSCILLOSCOPE:
                renderOscilloscope(c, p, waveform, sensitivity, dataPoints);
                break;
            case MUSIC_MODE_BARS: {
                float[] magnitudes = AudioAnalyzer.decodeFftMagnitudes(fft);
                renderBars(c, p, magnitudes, magnitudes.length, sensitivity, smoothing);
                break;
            }
            case MUSIC_MODE_RIPPLE: {
                float[] magnitudes = AudioAnalyzer.decodeFftMagnitudes(fft);
                renderBeatRipple(c, p, magnitudes, sensitivity);
                break;
            }
            default: {
                float[] magnitudes = AudioAnalyzer.decodeFftMagnitudes(fft);
                renderBars(c, p, magnitudes, magnitudes.length, sensitivity, smoothing);
            }
        }
        return bmp;
    }

    /**
     * True oscilloscope: plots the actual time-domain waveform samples
     * directly, left to right, amplitude as vertical position - exactly
     * the technique used by real oscilloscopes and by every reference
     * (JS--Oscilloscope, webguysllc's audio_visualizer). Whatever waveform
     * shape the source audio actually has appears here automatically.
     */
    private void renderOscilloscope(Canvas c, Paint p, byte[] waveform, float sensitivity, int dataPoints) {
        float[] samples = AudioAnalyzer.decodeWaveform(waveform);
        if (samples.length == 0) return;

        int points = Math.max(2, Math.min(dataPoints, samples.length));
        p.setStrokeWidth(1f);
        float midY = SIZE / 2f;

        Float prevX = null, prevY = null;
        for (int i = 0; i < points; i++) {
            // Evenly sample across the captured buffer regardless of how
            // many raw bytes came back vs how many points we want to draw.
            int sampleIdx = (int) ((long) i * (samples.length - 1) / Math.max(1, points - 1));
            float amplitude = samples[sampleIdx] * sensitivity;
            float x = (float) i / (points - 1) * (SIZE - 1);
            float y = midY - amplitude * (SIZE / 2f - 0.5f);
            y = Math.max(0, Math.min(SIZE - 1, y));

            if (prevX != null) {
                c.drawLine(prevX, prevY, x, y, p);
            } else {
                c.drawPoint(x, y, p);
            }
            prevX = x;
            prevY = y;
        }
    }

    /**
     * Frequency spectrum bars from real FFT magnitude data. Logarithmic
     * bin grouping (each bar covers a wider frequency range than the last)
     * matches how the ear perceives pitch and how virtually every spectrum
     * analyzer groups bins.
     */
    private void renderBars(Canvas c, Paint p, float[] magnitudes, int n, float sensitivity, float smoothing) {
        if (n == 0) return;
        int numBars = 9;
        int barWidth = 1;
        int spacing = 1;
        int startX = (SIZE - (numBars * barWidth + (numBars - 1) * spacing)) / 2;

        // Smoothing factor is user-controlled: higher = smoother/slower
        // response, lower = snappier/more jittery, matching the "smoothing"
        // control referenced from the webguysllc visualizer.
        float smoothFactor = 1f - Math.max(0.01f, Math.min(0.95f, smoothing));

        for (int i = 0; i < numBars; i++) {
            int startBin = Math.min(n - 1, (int) Math.pow(1.6, i + 1));
            int endBin = Math.min(n, (int) Math.pow(1.6, i + 2));
            if (startBin >= endBin) endBin = startBin + 1;

            float maxMag = 0;
            for (int k = startBin; k < endBin && k < n; k++) {
                if (magnitudes[k] > maxMag) maxMag = magnitudes[k];
            }
            maxMag *= sensitivity;

            // Empirically, real-device FFT magnitude for normal listening
            // volume tends to sit roughly in the 0-40 range per bin (varies
            // by device/volume), so the divisor is tuned against that rather
            // than an arbitrary guess.
            float targetHeight = Math.min(SIZE, (maxMag / 20.0f) * SIZE);

            if (targetHeight > smoothedHeights[i]) {
                smoothedHeights[i] = smoothedHeights[i] * smoothFactor + targetHeight * (1 - smoothFactor);
            } else {
                smoothedHeights[i] -= DECAY_FACTOR * SIZE;
                if (smoothedHeights[i] < targetHeight) smoothedHeights[i] = targetHeight;
            }
            if (smoothedHeights[i] < 0) smoothedHeights[i] = 0;

            int h = (int) smoothedHeights[i];
            if (h < 1 && maxMag > 2) h = 1;

            c.drawRect(startX + i * (barWidth + spacing), SIZE - h,
                    startX + i * (barWidth + spacing) + barWidth, SIZE, p);
        }
    }

    /**
     * Concentric rings that spawn on detected beats and expand outward,
     * fading as they grow - each ring corresponds to a real detected beat
     * event, not a fixed timer.
     */
    private void renderBeatRipple(Canvas c, Paint p, float[] magnitudes, float sensitivity) {
        if (magnitudes.length == 0) return;
        int bassEnd = Math.max(1, magnitudes.length / 8);
        boolean beat = bassBeatDetector.isBeat(magnitudes, 0, bassEnd);

        if (beat) {
            ripplePulses.add(0f);
        }

        float maxRadius = SIZE / 2f;
        java.util.Iterator<Float> it = ripplePulses.iterator();
        java.util.List<Float> updated = new java.util.ArrayList<>();
        while (it.hasNext()) {
            float r = it.next() + 0.6f * sensitivity;
            if (r <= maxRadius) updated.add(r);
        }
        ripplePulses.clear();
        ripplePulses.addAll(updated);

        for (float r : ripplePulses) {
            int brightness = (int) (255 * (1f - r / maxRadius));
            brightness = Math.max(0, Math.min(255, brightness));
            Paint rp = new Paint(Paint.ANTI_ALIAS_FLAG);
            rp.setStyle(Paint.Style.STROKE);
            rp.setStrokeWidth(1f);
            rp.setColor(Color.rgb(brightness, brightness, brightness));
            c.drawCircle(SIZE / 2f, SIZE / 2f, r, rp);
        }
    }

    // -----------------------------------------------------------------
    // Fluid simulation module (not music-driven, standalone Modules entry)
    // -----------------------------------------------------------------

    /** Renders a FluidRenderer's current brightness grid to a matrix-sized bitmap, nearest-sampling if gridSize != SIZE. */
    public Bitmap renderFluid(FluidRenderer fluidRenderer) {
        Bitmap bmp = createBitmap();
        Canvas c = new Canvas(bmp);
        int[][] brightness = fluidRenderer.renderBrightness();
        int gridSize = fluidRenderer.getGridSize();

        // FlipFluid's own solver labels increasing internal y-index as "up"
        // (see FlipFluid's transferComponent: j+1 is named "top", j-1 is
        // named "bottom"), matching the math/physics convention the ported
        // algorithm was written in. Bitmap/Canvas rows increase downward on
        // screen, the opposite sense. Sample with the row flipped so fluid
        // that physically rises renders toward the top of the matrix, and
        // fluid pulled "down" by gravity renders toward the bottom.
        for (int x = 0; x < SIZE; x++) {
            for (int y = 0; y < SIZE; y++) {
                int sx = Math.min(gridSize - 1, x * gridSize / SIZE);
                int fluidY = gridSize - 1 - (y * gridSize / SIZE);
                int sy = Math.max(0, Math.min(gridSize - 1, fluidY));
                int b = brightness[sx][sy];
                Paint p = new Paint();
                p.setColor(Color.rgb(b, b, b));
                c.drawRect(x, y, x + 1, y + 1, p);
            }
        }
        return bmp;
    }

    // -----------------------------------------------------------------
    // Custom user-created music visualizations (frequency-range layers,
    // see MusicVisualizationEngine for the attack/sustain/release logic
    // and MusicVisualizationMapping for the data model). Fixed at native
    // 13x13 - no scaling - per design.
    // -----------------------------------------------------------------

    private final MusicVisualizationEngine musicVizEngine = new MusicVisualizationEngine();

    /** Call when switching to a different mapping so stale per-layer envelope state doesn't leak in. */
    public void resetMusicVisualizationEngine() {
        musicVizEngine.reset();
    }

    /**
     * Renders one frame of a custom frequency-reactive mapping: every
     * layer's sprite is composited together, each scaled by its own
     * current attack/sustain/release brightness (0 = fully faded/off,
     * 1 = fully lit), so multiple layers can overlap and combine on the
     * same 13x13 grid.
     */
    public Bitmap renderMusicVisualizationMapping(MusicVisualizationMapping mapping, byte[] fft,
                                                    int samplingRateMilliHz, int fftByteLength, long nowMs) {
        Bitmap bmp = createBitmap();
        if (mapping == null || mapping.getLayers() == null || mapping.getLayers().isEmpty()) {
            return bmp;
        }
        Canvas c = new Canvas(bmp);

        float[] magnitudes = AudioAnalyzer.decodeFftMagnitudes(fft);
        Map<String, Float> brightnessByLayerId = musicVizEngine.update(
                mapping, magnitudes, samplingRateMilliHz, fftByteLength, nowMs);

        int gridSize = MusicVisualizationMapping.FrequencyLayer.getGridSize();
        // Accumulate the brightest contribution per cell across all layers
        // (rather than additively summing, which could blow out to white
        // noise with several overlapping layers) so overlapping sprites
        // combine sensibly.
        int[] combined = new int[gridSize * gridSize];

        for (MusicVisualizationMapping.FrequencyLayer layer : mapping.getLayers()) {
            Float brightnessMul = brightnessByLayerId.get(layer.getId());
            if (brightnessMul == null || brightnessMul <= 0f) continue;
            int[] pixels = layer.getPixels();
            if (pixels == null) continue;

            for (int i = 0; i < pixels.length && i < combined.length; i++) {
                int scaled = Math.round(pixels[i] * brightnessMul);
                if (scaled > combined[i]) combined[i] = scaled;
            }
        }

        Paint p = new Paint();
        for (int x = 0; x < gridSize && x < SIZE; x++) {
            for (int y = 0; y < gridSize && y < SIZE; y++) {
                int b = Math.max(0, Math.min(255, combined[y * gridSize + x]));
                if (b == 0) continue;
                p.setColor(Color.rgb(b, b, b));
                c.drawRect(x, y, x + 1, y + 1, p);
            }
        }
        return bmp;
    }

    // -----------------------------------------------------------------
    // Countdown timer ring (unrelated to the animation set above, used by
    // GifGlyphToyService's MODE_TIMER). Preserved unchanged from original.
    // -----------------------------------------------------------------

    public Bitmap animTimer(float progress) {
        Bitmap bmp = createBitmap();
        Canvas c = new Canvas(bmp);
        Paint p = whitePaint();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.0f);

        float cx = SIZE / 2f;
        float cy = SIZE / 2f;
        float radius = SIZE / 2f - 0.5f;

        float angle = 360 * progress;
        c.drawArc(cx - radius, cy - radius, cx + radius, cy + radius, -90, angle, false, p);

        p.setStyle(Paint.Style.FILL);
        double rad = Math.toRadians(angle - 90);
        float dotX = cx + (float) Math.cos(rad) * radius;
        float dotY = cy + (float) Math.sin(rad) * radius;
        c.drawCircle(dotX, dotY, 1.0f, p);

        return bmp;
    }

    // -----------------------------------------------------------------
    // Custom animation rendering (vector commands or pixel grid), with
    // per-frame fps and optional prerender caching.
    // -----------------------------------------------------------------

    /**
     * Renders the correct frame of a custom animation for the given elapsed
     * time. Unlike the old tick-indexed approach, this respects each frame's
     * own fps (or the animation's default) so frames can play at different
     * speeds within one animation.
     *
     * @param elapsedMs milliseconds since this animation started playing.
     */
    public Bitmap renderCustom(CustomAnimation anim, long elapsedMs) {
        if (anim == null || anim.getFrames() == null || anim.getFrames().isEmpty()) {
            return createBitmap();
        }

        if (anim.isPrerender()) {
            Bitmap[] frames = prerenderCache.get(anim.getId());
            if (frames == null) {
                frames = prerenderAll(anim);
                prerenderCache.put(anim.getId(), frames);
            }
            int frameIndex = frameIndexForElapsed(anim, elapsedMs);
            if (frameIndex >= frames.length) frameIndex = frames.length - 1;
            return frames[frameIndex];
        }

        int frameIndex = frameIndexForElapsed(anim, elapsedMs);
        return renderSingleFrame(anim.getFrames().get(frameIndex));
    }

    /** Total playback duration of one full loop through all frames, in ms. */
    public long totalDurationMs(CustomAnimation anim) {
        long total = 0;
        int count = anim.getFrameCount();
        for (int i = 0; i < count; i++) {
            int fps = anim.fpsForFrame(i);
            total += 1000L / Math.max(1, fps);
        }
        return Math.max(1, total);
    }

    private int frameIndexForElapsed(CustomAnimation anim, long elapsedMs) {
        long loopMs = elapsedMs % totalDurationMs(anim);
        long acc = 0;
        int count = anim.getFrameCount();
        for (int i = 0; i < count; i++) {
            int fps = anim.fpsForFrame(i);
            long frameDur = 1000L / Math.max(1, fps);
            acc += frameDur;
            if (loopMs < acc) return i;
        }
        return Math.max(0, count - 1);
    }

    private Bitmap[] prerenderAll(CustomAnimation anim) {
        List<CustomAnimationFrame> frames = anim.getFrames();
        Bitmap[] out = new Bitmap[frames.size()];
        for (int i = 0; i < frames.size(); i++) {
            out[i] = renderSingleFrame(frames.get(i));
        }
        return out;
    }

    private Bitmap renderSingleFrame(CustomAnimationFrame frame) {
        Bitmap bmp = createBitmap();
        Canvas c = new Canvas(bmp);

        if (frame.hasPixelData()) {
            renderPixelFrame(c, frame);
        } else {
            renderCommandFrame(c, frame);
        }
        return bmp;
    }

    /**
     * Renders a grayscale brightness-grid frame from the CREATE tab pixel
     * editor down to the matrix-native 13x13 grid.
     *
     * When the editor's resolution is exactly 13, this is a plain 1:1 copy.
     * When it's higher (the resolution slider allows finer authoring), how
     * to downsample is a real style choice, not just a bug fix:
     *
     * - Naive nearest-neighbor point-sampling (the original approach)
     *   aliases badly on fine repeating detail — a checkerboard is the
     *   worst case, since depending on the exact ratio between the source
     *   and 13, the sampler can land on the same color twice in a row
     *   (an unwanted extra lit cell) or skip a color entirely (a lost dark
     *   cell).
     * - Box-filtering (averaging every source cell inside each destination
     *   cell's footprint) removes that aliasing but produces genuine
     *   intermediate gray values at edges — soft/anti-aliased, closer to
     *   a shrunk photo than pixel art. Under the SDK renderer this was
     *   invisible because setImageSource's own forced bilinear filtering
     *   was already smoothing everything; under RAW (no such filtering)
     *   it shows up as visible blur on any high-resolution drawing.
     * - Thresholding (majority-vote per destination cell, snapping back to
     *   fully on/off) keeps output pixel-art-crisp, matching art that was
     *   drawn in pure black/white — at the cost of reintroducing a milder,
     *   more predictable form of the original aliasing on genuinely
     *   fine/anti-aliased source art.
     *
     * DOWNSAMPLE_THRESHOLD is the default since custom animations are
     * typically drawn in pure on/off; AppSettings.pixelDownsampleMode lets
     * this be switched to DOWNSAMPLE_BOX from the Create tab if someone
     * wants softer gradients instead.
     */
    private void renderPixelFrame(Canvas c, CustomAnimationFrame frame) {
        int grid = frame.getGridSize();
        int[] pixels = frame.getPixels();
        if (grid <= 0 || pixels == null || pixels.length < grid * grid) return;

        if (grid == SIZE) {
            // Fast path: already native resolution, no resampling needed.
            for (int y = 0; y < SIZE; y++) {
                for (int x = 0; x < SIZE; x++) {
                    int brightness = clamp255(pixels[y * grid + x]);
                    if (brightness == 0) continue;
                    drawSolidCell(c, x, y, brightness);
                }
            }
            return;
        }

        boolean threshold = mSettings == null
                || mSettings.pixelDownsampleMode == AppSettings.DOWNSAMPLE_THRESHOLD;

        for (int y = 0; y < SIZE; y++) {
            double srcY0 = (double) y * grid / SIZE;
            double srcY1 = (double) (y + 1) * grid / SIZE;
            int sy0 = (int) Math.floor(srcY0);
            int sy1 = Math.min(grid, (int) Math.ceil(srcY1));
            if (sy1 <= sy0) sy1 = sy0 + 1;

            for (int x = 0; x < SIZE; x++) {
                double srcX0 = (double) x * grid / SIZE;
                double srcX1 = (double) (x + 1) * grid / SIZE;
                int sx0 = (int) Math.floor(srcX0);
                int sx1 = Math.min(grid, (int) Math.ceil(srcX1));
                if (sx1 <= sx0) sx1 = sx0 + 1;

                long sum = 0;
                int maxVal = 0;
                int count = 0;
                for (int sy = sy0; sy < sy1 && sy < grid; sy++) {
                    for (int sx = sx0; sx < sx1 && sx < grid; sx++) {
                        int v = clamp255(pixels[sy * grid + sx]);
                        sum += v;
                        if (v > maxVal) maxVal = v;
                        count++;
                    }
                }
                if (count == 0) continue;

                int brightness;
                if (threshold) {
                    // Majority-vote against the average: if the footprint
                    // is "mostly on" snap to the brightest source cell in
                    // it (crisp), otherwise off. Keeps binary art binary.
                    double avg = sum / (double) count;
                    brightness = (avg >= 127.5) ? maxVal : 0;
                } else {
                    brightness = (int) Math.round(sum / (double) count);
                }
                if (brightness <= 0) continue;
                drawSolidCell(c, x, y, brightness);
            }
        }
    }

    private static int clamp255(int v) {
        return Math.max(0, Math.min(255, v));
    }

    private void drawSolidCell(Canvas c, int x, int y, int brightness) {
        Paint p = new Paint();
        p.setColor(Color.rgb(brightness, brightness, brightness));
        c.drawRect(x, y, x + 1, y + 1, p);
    }

    private void renderCommandFrame(Canvas c, CustomAnimationFrame frame) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (DrawCommand cmd : frame.getCommands()) {
            p.reset();
            p.setAntiAlias(true);
            try {
                p.setColor(Color.parseColor(cmd.getColor()));
            } catch (Exception e) {
                p.setColor(Color.WHITE);
            }
            float[] params = cmd.getParams();

            switch (cmd.getAction().toLowerCase()) {
                case "clear":
                    c.drawColor(p.getColor());
                    break;
                case "rect":
                    if (params.length >= 4) {
                        c.drawRect(params[0], params[1], params[2], params[3], p);
                    }
                    break;
                case "circle":
                    if (params.length >= 3) {
                        c.drawCircle(params[0], params[1], params[2], p);
                    }
                    break;
                case "line":
                    if (params.length >= 4) {
                        c.drawLine(params[0], params[1], params[2], params[3], p);
                    }
                    break;
                case "point":
                    if (params.length >= 2) {
                        c.drawPoint(params[0], params[1], p);
                    }
                    break;
            }
        }
    }
}
