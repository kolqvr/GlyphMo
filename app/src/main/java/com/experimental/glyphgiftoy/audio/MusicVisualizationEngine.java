package com.experimental.glyphgiftoy.audio;

import com.experimental.glyphgiftoy.models.MusicVisualizationMapping;

import java.util.HashMap;
import java.util.Map;

/**
 * Drives playback of a MusicVisualizationMapping: for each FrequencyLayer,
 * tracks whether its Hz range currently has energy above threshold, and
 * produces a per-layer brightness multiplier following an attack/sustain/
 * release envelope:
 *
 *  - Attack: as soon as the layer's band crosses the threshold, its
 *    brightness multiplier jumps to 1.0 immediately (a flash-on).
 *  - Sustain: while the band stays above threshold on every subsequent
 *    frame, brightness is held at 1.0 - a long/continuous tone does NOT
 *    re-flash or reset, it just stays lit.
 *  - Release: once the band drops back below threshold, brightness fades
 *    linearly from 1.0 to 0.0 over the layer's fadeMs, then stays off
 *    until the next attack. This is what keeps a short transient (like a
 *    drum hit) from feeling like a single-frame flicker, while a long tone
 *    correctly stays solidly lit instead of flashing repeatedly.
 *
 * One LayerState per layer id persists across calls (held in this engine
 * instance, which the caller should keep alive for the lifetime of a
 * mapping being played, not recreate per frame).
 */
public class MusicVisualizationEngine {

    private static class LayerState {
        boolean active = false;
        long releaseStartMs = -1; // when release began, or -1 if not releasing
        float brightnessAtReleaseStart = 0f;
    }

    private final Map<String, LayerState> states = new HashMap<>();

    /**
     * Call once per rendered frame with the current mapping and decoded FFT
     * magnitudes. Returns a brightness multiplier (0-1) per layer id.
     */
    public Map<String, Float> update(MusicVisualizationMapping mapping, float[] magnitudes,
                                      int samplingRateMilliHz, int fftByteLength, long nowMs) {
        Map<String, Float> result = new HashMap<>();
        if (mapping == null || mapping.getLayers() == null) return result;

        for (MusicVisualizationMapping.FrequencyLayer layer : mapping.getLayers()) {
            layer.ensureId();
            LayerState state = states.get(layer.getId());
            if (state == null) {
                state = new LayerState();
                states.put(layer.getId(), state);
            }

            float energy = bandEnergy(magnitudes, layer.getMinHz(), layer.getMaxHz(),
                    samplingRateMilliHz, fftByteLength);
            float sensitivity = layer.effectiveSensitivity(mapping.getDefaultSensitivity());
            boolean aboveThreshold = (energy * sensitivity) > THRESHOLD;

            float brightness;
            if (aboveThreshold) {
                // Attack or continued sustain: full brightness, and clear
                // any in-progress release so a re-trigger before the fade
                // finishes snaps back to full rather than continuing a
                // stale fade-out.
                state.active = true;
                state.releaseStartMs = -1;
                brightness = 1.0f;
            } else if (state.active) {
                // Just dropped below threshold this frame: begin release.
                state.active = false;
                state.releaseStartMs = nowMs;
                state.brightnessAtReleaseStart = 1.0f;
                brightness = 1.0f;
            } else if (state.releaseStartMs >= 0) {
                // Mid-release: fade linearly from the brightness at the
                // moment release started down to 0 over fadeMs.
                int fadeMs = layer.effectiveFadeMs(mapping.getDefaultFadeMs());
                long elapsed = nowMs - state.releaseStartMs;
                if (elapsed >= fadeMs) {
                    brightness = 0f;
                    state.releaseStartMs = -1;
                } else {
                    float t = elapsed / (float) fadeMs;
                    brightness = state.brightnessAtReleaseStart * (1f - t);
                }
            } else {
                brightness = 0f;
            }

            result.put(layer.getId(), brightness);
        }
        return result;
    }

    /** Resets all layer envelope state, e.g. when switching to a different mapping. */
    public void reset() {
        states.clear();
    }

    // Energy threshold is compared against sum-of-squared magnitude in the
    // band (same units as AudioAnalyzer.BeatDetector's instant energy), not
    // an absolute magnitude - keeps the scale consistent with the rest of
    // the audio pipeline's energy-based detection.
    private static final float THRESHOLD = 4.0f;

    private float bandEnergy(float[] magnitudes, float minHz, float maxHz,
                              int samplingRateMilliHz, int fftByteLength) {
        if (magnitudes.length == 0) return 0f;
        int minBin = Math.max(0, AudioAnalyzer.frequencyHzToBin(minHz, samplingRateMilliHz, fftByteLength));
        int maxBin = Math.min(magnitudes.length - 1, AudioAnalyzer.frequencyHzToBin(maxHz, samplingRateMilliHz, fftByteLength));
        if (minBin > maxBin) return 0f;

        float energy = 0f;
        for (int k = minBin; k <= maxBin; k++) {
            energy += magnitudes[k] * magnitudes[k];
        }
        // Normalize by band width so a wide band (e.g. 20Hz-2000Hz) isn't
        // automatically "louder" than a narrow one purely from summing more
        // bins - otherwise wide bands would need a totally different
        // threshold than narrow ones for no musical reason.
        int bandWidth = Math.max(1, maxBin - minBin + 1);
        return energy / bandWidth;
    }
}
