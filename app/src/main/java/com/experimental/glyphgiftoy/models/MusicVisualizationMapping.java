package com.experimental.glyphgiftoy.models;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A user-created, frequency-reactive music visualization: a named
 * collection of FrequencyLayer entries that each light up their own sprite
 * whenever real audio energy is detected in that layer's chosen Hz range.
 * Layers stack (render together, not sequentially like CustomAnimation's
 * frames), so several can be combined - e.g. one layer tuned to bass drum
 * frequencies, another to vocal range, another to cymbals/hi-hats - each
 * with its own hand-drawn sprite and its own reaction range.
 */
public class MusicVisualizationMapping {
    private String id;
    private String name;
    private List<FrequencyLayer> layers;

    // Global fallback for layers that don't set their own threshold/fade
    // (see FrequencyLayer's own fields, which take priority when set).
    private float defaultSensitivity = 1.0f;
    private int defaultFadeMs = 100;

    public MusicVisualizationMapping(String name) {
        this.id = UUID.randomUUID().toString();
        this.name = name;
        this.layers = new ArrayList<>();
    }

    public void ensureId() {
        if (id == null) id = UUID.randomUUID().toString();
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public List<FrequencyLayer> getLayers() { return layers; }
    public void setLayers(List<FrequencyLayer> layers) { this.layers = layers != null ? layers : new ArrayList<>(); }

    public void addLayer(FrequencyLayer layer) {
        if (layers == null) layers = new ArrayList<>();
        layers.add(layer);
    }

    public void removeLayer(int index) {
        if (layers != null && index >= 0 && index < layers.size()) {
            layers.remove(index);
        }
    }

    public float getDefaultSensitivity() { return defaultSensitivity; }
    public void setDefaultSensitivity(float v) { this.defaultSensitivity = v; }

    public int getDefaultFadeMs() { return defaultFadeMs; }
    public void setDefaultFadeMs(int v) { this.defaultFadeMs = Math.max(16, v); }

    /**
     * One frequency-reactive layer: a Hz range to listen to, a hand-drawn
     * 13x13 grayscale sprite (matrix-native resolution only, per design -
     * no scaling), and its own optional sensitivity/fade override.
     *
     * Playback behavior (attack/sustain/release, not a fixed one-shot
     * flash): while energy in [minHz, maxHz] stays above the threshold,
     * the sprite is held at full brightness (sustain) - it does not
     * re-flash or reset for a continuous/long tone. Once the energy drops
     * back below threshold, brightness fades linearly to 0 over fadeMs.
     * This state (whether it's currently active, and the fade-out start
     * time/brightness) is tracked at runtime, not stored in this model -
     * see MusicVisualizationEngine.LayerRuntimeState.
     */
    public static class FrequencyLayer {
        private String id;
        private String label; // user-facing name, e.g. "Kick drum", "Vocals"
        private float minHz;
        private float maxHz;
        private int[] pixels;       // row-major grayscale brightness 0-255, length 13*13
        private static final int GRID_SIZE = 13; // fixed matrix-native resolution, no scaling

        // <= 0 means "use the mapping's default"
        private float sensitivity = -1f;
        private int fadeMs = -1;

        public FrequencyLayer(String label, float minHz, float maxHz) {
            this.id = UUID.randomUUID().toString();
            this.label = label;
            this.minHz = minHz;
            this.maxHz = maxHz;
            this.pixels = new int[GRID_SIZE * GRID_SIZE];
        }

        public void ensureId() {
            if (id == null) id = UUID.randomUUID().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }

        public String getLabel() { return label; }
        public void setLabel(String label) { this.label = label; }

        public float getMinHz() { return minHz; }
        public void setMinHz(float minHz) { this.minHz = minHz; }

        public float getMaxHz() { return maxHz; }
        public void setMaxHz(float maxHz) { this.maxHz = maxHz; }

        public int[] getPixels() { return pixels; }
        public void setPixels(int[] pixels) { this.pixels = pixels; }

        public static int getGridSize() { return GRID_SIZE; }

        public float getSensitivity() { return sensitivity; }
        public void setSensitivity(float sensitivity) { this.sensitivity = sensitivity; }
        public float effectiveSensitivity(float mappingDefault) {
            return sensitivity > 0 ? sensitivity : mappingDefault;
        }

        public int getFadeMs() { return fadeMs; }
        public void setFadeMs(int fadeMs) { this.fadeMs = fadeMs; }
        public int effectiveFadeMs(int mappingDefault) {
            return fadeMs > 0 ? fadeMs : mappingDefault;
        }
    }
}
