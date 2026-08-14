package com.experimental.glyphgiftoy.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.experimental.glyphgiftoy.models.CustomAnimation;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.File;
import java.io.FileFilter;
import java.io.FileReader;
import java.io.FileWriter;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

/**
 * Persists custom animations as individual JSON files under the app's
 * private files directory (getFilesDir()/animations/<id>.json), rather than
 * a single SharedPreferences blob. Each animation is its own file so it can
 * be inspected, backed up, or shared independently.
 *
 * On first run after upgrading from the old SharedPreferences-only storage,
 * any animations found there are migrated into individual files and the old
 * pref entry is cleared, so nothing already saved is lost.
 */
public class CustomAnimationManager {
    private static final String TAG = "CustomAnimationManager";
    private static final String ANIMATIONS_DIR = "animations";

    // Legacy SharedPreferences location, kept only for one-time migration.
    private static final String LEGACY_PREF_NAME = "custom_animations";
    private static final String LEGACY_KEY_ANIMS = "animations";

    private static CustomAnimationManager instance;

    private final Context appContext;
    private final Gson gson;
    private final File animationsDir;

    // In-memory cache so repeated getAnimations() calls in one session don't
    // re-read every file from disk; invalidated on any write.
    private List<CustomAnimation> cache;

    private CustomAnimationManager(Context context) {
        this.appContext = context.getApplicationContext();
        this.gson = new GsonBuilder().setPrettyPrinting().create();
        this.animationsDir = new File(appContext.getFilesDir(), ANIMATIONS_DIR);
        if (!animationsDir.exists()) {
            animationsDir.mkdirs();
        }
        migrateLegacyIfNeeded();
    }

    public static synchronized CustomAnimationManager getInstance(Context context) {
        if (instance == null) {
            instance = new CustomAnimationManager(context);
        }
        return instance;
    }

    // ---------------------------------------------------------------
    // Public API (kept compatible with the previous SharedPreferences
    // -backed version so existing call sites don't need to change)
    // ---------------------------------------------------------------

    public synchronized List<CustomAnimation> getAnimations() {
        if (cache != null) return new ArrayList<>(cache);

        List<CustomAnimation> result = new ArrayList<>();
        File[] files = animationsDir.listFiles((FileFilter) f -> f.isFile() && f.getName().endsWith(".json"));
        if (files != null) {
            for (File f : files) {
                CustomAnimation anim = readFile(f);
                if (anim != null) {
                    anim.ensureId();
                    result.add(anim);
                }
            }
        }
        cache = result;
        return new ArrayList<>(result);
    }

    /** Only non-hidden animations - what the Live View picker should show. */
    public synchronized List<CustomAnimation> getVisibleAnimations() {
        List<CustomAnimation> all = getAnimations();
        List<CustomAnimation> visible = new ArrayList<>();
        for (CustomAnimation a : all) {
            if (!a.isHidden()) visible.add(a);
        }
        return visible;
    }

    public synchronized CustomAnimation getAnimation(String id) {
        if (id == null) return null;
        for (CustomAnimation anim : getAnimations()) {
            if (id.equals(anim.getId())) {
                return anim;
            }
        }
        return null;
    }

    /** Replaces the entire animation set with the given list (used by callers migrating in bulk). */
    public synchronized void saveAnimations(List<CustomAnimation> animations) {
        // Clear existing files first so deletions in the passed list are respected.
        File[] files = animationsDir.listFiles((FileFilter) f -> f.isFile() && f.getName().endsWith(".json"));
        if (files != null) {
            for (File f : files) f.delete();
        }
        if (animations != null) {
            for (CustomAnimation anim : animations) {
                anim.ensureId();
                writeFile(anim);
            }
        }
        cache = null;
    }

    /** Adds or updates a single animation (writes just its one file). */
    public synchronized void addAnimation(CustomAnimation anim) {
        if (anim == null) return;
        anim.ensureId();
        writeFile(anim);
        cache = null;
    }

    /** Alias for addAnimation - overwrites the existing file for this id if present. */
    public synchronized void updateAnimation(CustomAnimation anim) {
        addAnimation(anim);
    }

    public synchronized void deleteAnimation(String id) {
        if (id == null) return;
        File f = fileFor(id);
        if (f.exists()) f.delete();
        cache = null;
    }

    public synchronized void setHidden(String id, boolean hidden) {
        CustomAnimation anim = getAnimation(id);
        if (anim != null) {
            anim.setHidden(hidden);
            addAnimation(anim);
        }
    }

    // ---------------------------------------------------------------
    // Internals
    // ---------------------------------------------------------------

    private File fileFor(String id) {
        return new File(animationsDir, id + ".json");
    }

    private void writeFile(CustomAnimation anim) {
        File f = fileFor(anim.getId());
        try (FileWriter writer = new FileWriter(f)) {
            gson.toJson(anim, writer);
        } catch (Exception e) {
            Log.e(TAG, "Failed to write animation " + anim.getId(), e);
        }
    }

    private CustomAnimation readFile(File f) {
        try (FileReader reader = new FileReader(f)) {
            return gson.fromJson(reader, CustomAnimation.class);
        } catch (Exception e) {
            Log.e(TAG, "Failed to read animation file " + f.getName(), e);
            return null;
        }
    }

    private void migrateLegacyIfNeeded() {
        SharedPreferences legacyPrefs = appContext.getSharedPreferences(LEGACY_PREF_NAME, Context.MODE_PRIVATE);
        String json = legacyPrefs.getString(LEGACY_KEY_ANIMS, null);
        if (json == null) return;

        try {
            Type type = new TypeToken<ArrayList<CustomAnimation>>() {}.getType();
            List<CustomAnimation> legacyAnims = gson.fromJson(json, type);
            if (legacyAnims != null) {
                for (CustomAnimation anim : legacyAnims) {
                    anim.ensureId();
                    // Don't overwrite a file that migration may have already created.
                    if (!fileFor(anim.getId()).exists()) {
                        writeFile(anim);
                    }
                }
                Log.i(TAG, "Migrated " + legacyAnims.size() + " animation(s) from legacy storage");
            }
        } catch (Exception e) {
            Log.e(TAG, "Legacy animation migration failed", e);
        } finally {
            legacyPrefs.edit().remove(LEGACY_KEY_ANIMS).apply();
        }
    }
}
