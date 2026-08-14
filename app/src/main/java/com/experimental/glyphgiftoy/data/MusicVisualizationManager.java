package com.experimental.glyphgiftoy.data;

import android.content.Context;
import android.util.Log;

import com.experimental.glyphgiftoy.models.MusicVisualizationMapping;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.File;
import java.io.FileFilter;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.List;

/**
 * Persists custom music visualization mappings as individual JSON files
 * under getFilesDir()/music_mappings/<id>.json, mirroring
 * CustomAnimationManager's storage approach.
 */
public class MusicVisualizationManager {
    private static final String TAG = "MusicVisualizationManager";
    private static final String MAPPINGS_DIR = "music_mappings";

    private static MusicVisualizationManager instance;

    private final Context appContext;
    private final Gson gson;
    private final File mappingsDir;
    private List<MusicVisualizationMapping> cache;

    private MusicVisualizationManager(Context context) {
        this.appContext = context.getApplicationContext();
        this.gson = new GsonBuilder().setPrettyPrinting().create();
        this.mappingsDir = new File(appContext.getFilesDir(), MAPPINGS_DIR);
        if (!mappingsDir.exists()) {
            mappingsDir.mkdirs();
        }
    }

    public static synchronized MusicVisualizationManager getInstance(Context context) {
        if (instance == null) {
            instance = new MusicVisualizationManager(context);
        }
        return instance;
    }

    public synchronized List<MusicVisualizationMapping> getMappings() {
        if (cache != null) return new ArrayList<>(cache);

        List<MusicVisualizationMapping> result = new ArrayList<>();
        File[] files = mappingsDir.listFiles((FileFilter) f -> f.isFile() && f.getName().endsWith(".json"));
        if (files != null) {
            for (File f : files) {
                MusicVisualizationMapping mapping = readFile(f);
                if (mapping != null) {
                    mapping.ensureId();
                    if (mapping.getLayers() != null) {
                        for (MusicVisualizationMapping.FrequencyLayer layer : mapping.getLayers()) {
                            layer.ensureId();
                        }
                    }
                    result.add(mapping);
                }
            }
        }
        cache = result;
        return new ArrayList<>(result);
    }

    public synchronized MusicVisualizationMapping getMapping(String id) {
        if (id == null) return null;
        for (MusicVisualizationMapping m : getMappings()) {
            if (id.equals(m.getId())) return m;
        }
        return null;
    }

    public synchronized void addMapping(MusicVisualizationMapping mapping) {
        if (mapping == null) return;
        mapping.ensureId();
        writeFile(mapping);
        cache = null;
    }

    public synchronized void deleteMapping(String id) {
        if (id == null) return;
        File f = fileFor(id);
        if (f.exists()) f.delete();
        cache = null;
    }

    private File fileFor(String id) {
        return new File(mappingsDir, id + ".json");
    }

    private void writeFile(MusicVisualizationMapping mapping) {
        File f = fileFor(mapping.getId());
        try (FileWriter writer = new FileWriter(f)) {
            gson.toJson(mapping, writer);
        } catch (Exception e) {
            Log.e(TAG, "Failed to write mapping " + mapping.getId(), e);
        }
    }

    private MusicVisualizationMapping readFile(File f) {
        try (FileReader reader = new FileReader(f)) {
            return gson.fromJson(reader, MusicVisualizationMapping.class);
        } catch (Exception e) {
            Log.e(TAG, "Failed to read mapping file " + f.getName(), e);
            return null;
        }
    }
}
