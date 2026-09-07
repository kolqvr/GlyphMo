package com.experimental.glyphgiftoy.data;

import android.content.Context;
import android.util.Log;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;

/**
 * App-wide settings persisted as a single JSON file at
 * getFilesDir()/settings.json. Covers things that aren't tied to a specific
 * custom animation: music visualizer mode/settings and the fluid simulation
 * module's tunables.
 */
public class AppSettings {
    private static final String TAG = "AppSettings";
    private static final String SETTINGS_FILE = "settings.json";

    private static AppSettings instance;

    // ---- Music visualizer ----
    /** 0=Bars, 1=Sphere(legacy), 2=Ripple(legacy), 3=Vortex(legacy), 4=Waveform */
    public int musicVizMode = 0;
    /** Waveform shape used by the waveform visualizer: 0=sine 1=square 2=triangle 3=sawtooth 4=combined(auto per-bin) */
    public int waveformShape = 0;
    public float musicSensitivity = 1.0f;
    public float musicIntensity = 1.0f;
    /** Number of harmonics/bins summed into the waveform line. */
    public int waveformHarmonics = 24;

    // ---- Fluid simulation module ----
    public int fluidGridSize = 16;      // simulation grid resolution (can exceed 13; downsampled to matrix)
    public int fluidFps = 30;
    public float fluidSpeed = 1.0f;     // time-scale multiplier applied to dt
    public float fluidGravity = -9.8f;

    // ---- Custom animation editor defaults ----
    public int editorDefaultResolution = 13;
    public int editorDefaultFps = 12;
    public boolean editorPrerenderDefault = true;

    // ---- Renderer ----
    /**
     * Which path GifGlyphToyService uses to send frames to the hardware.
     * RENDERER_SDK: GlyphMatrixObject.Builder().setImageSource(bitmap) —
     *   goes through the SDK's own GlyphMatrixUtils.convertToGlyphMatrix,
     *   which rescales through a filtered (bilinear) Matrix transform and
     *   a luma-weighted grayscale+alpha conversion.
     * RENDERER_RAW: GlyphMatrixManager.setAppMatrixFrame(int[137]) — the
     *   137 real LED brightness values sent directly, the same approach
     *   Glyph Museum's own app uses internally, skipping the SDK's bitmap
     *   scaling/grayscale step entirely.
     */
    public static final int RENDERER_SDK = 0;
    public static final int RENDERER_RAW = 1;
    public int rendererMode = RENDERER_RAW;

    // ---- Custom animation downsampling (only matters above native 13x13) ----
    /**
     * THRESHOLD (default): majority-vote per destination cell, snapping
     *   back to fully on/off — keeps pixel art crisp, matches art drawn in
     *   pure black/white. Best paired with RENDERER_RAW, which has no
     *   filtering of its own to soften edges.
     * BOX: plain averaging — softer, produces real intermediate gray
     *   values at edges. Was the only behavior before this setting existed;
     *   kept as an option for anyone who wants that softer look on purpose.
     */
    public static final int DOWNSAMPLE_THRESHOLD = 0;
    public static final int DOWNSAMPLE_BOX = 1;
    public int pixelDownsampleMode = DOWNSAMPLE_THRESHOLD;

    private transient Context appContext;
    private transient Gson gson;

    private AppSettings() {}

    public static synchronized AppSettings getInstance(Context context) {
        if (instance == null) {
            instance = load(context);
        }
        return instance;
    }

    private static AppSettings load(Context context) {
        Context appContext = context.getApplicationContext();
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        File f = new File(appContext.getFilesDir(), SETTINGS_FILE);

        AppSettings settings = null;
        if (f.exists()) {
            try (FileReader reader = new FileReader(f)) {
                settings = gson.fromJson(reader, AppSettings.class);
            } catch (Exception e) {
                Log.e(TAG, "Failed to read settings, using defaults", e);
            }
        }
        if (settings == null) {
            settings = new AppSettings();
        }
        settings.appContext = appContext;
        settings.gson = gson;
        return settings;
    }

    public synchronized void save() {
        if (appContext == null) return;
        File f = new File(appContext.getFilesDir(), SETTINGS_FILE);
        try (FileWriter writer = new FileWriter(f)) {
            gson.toJson(this, writer);
        } catch (Exception e) {
            Log.e(TAG, "Failed to save settings", e);
        }
    }
}
