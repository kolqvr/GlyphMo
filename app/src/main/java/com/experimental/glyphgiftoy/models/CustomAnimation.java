package com.experimental.glyphgiftoy.models;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class CustomAnimation {
    private String id;
    private String name;
    private int frameCount;
    private List<CustomAnimationFrame> frames;

    // Default playback speed for frames that don't set their own fps.
    private int defaultFps = 12;

    // Grid resolution this animation was authored at (13 = native matrix res,
    // can be larger for a finer canvas that gets downsampled at render time).
    private int gridSize = 13;

    // Whether frames should be prerendered to Bitmap and cached on load
    // rather than rebuilt from draw commands every tick. Prerendering costs
    // memory (one Bitmap per frame) but avoids repeating vector rendering
    // work every playback loop; pixel-grid frames render fast either way,
    // so this mainly matters for command-based (vector) frames.
    private boolean prerender = true;

    // Whether this animation is hidden from the Live View picker without
    // being deleted (kept in storage so it can be un-hidden later).
    private boolean hidden = false;

    public CustomAnimation(String name, int frameCount, List<CustomAnimationFrame> frames) {
        this.id = UUID.randomUUID().toString();
        this.name = name;
        this.frameCount = frameCount;
        this.frames = frames != null ? frames : new ArrayList<>();
    }

    public void ensureId() {
        if (id == null) id = UUID.randomUUID().toString();
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public int getFrameCount() { return frames != null ? frames.size() : frameCount; }
    public void setFrameCount(int frameCount) { this.frameCount = frameCount; }

    public List<CustomAnimationFrame> getFrames() { return frames; }
    public void setFrames(List<CustomAnimationFrame> frames) {
        this.frames = frames != null ? frames : new ArrayList<>();
        this.frameCount = this.frames.size();
    }

    public void addFrame(CustomAnimationFrame frame) {
        if (frames == null) frames = new ArrayList<>();
        frames.add(frame);
        frameCount = frames.size();
    }

    public void insertFrame(int index, CustomAnimationFrame frame) {
        if (frames == null) frames = new ArrayList<>();
        int clamped = Math.max(0, Math.min(index, frames.size()));
        frames.add(clamped, frame);
        frameCount = frames.size();
    }

    public void removeFrame(int index) {
        if (frames == null || index < 0 || index >= frames.size()) return;
        frames.remove(index);
        frameCount = frames.size();
    }

    public int getDefaultFps() { return defaultFps; }
    public void setDefaultFps(int defaultFps) { this.defaultFps = Math.max(1, defaultFps); }

    public int getGridSize() { return gridSize; }
    public void setGridSize(int gridSize) { this.gridSize = gridSize; }

    public boolean isPrerender() { return prerender; }
    public void setPrerender(boolean prerender) { this.prerender = prerender; }

    public boolean isHidden() { return hidden; }
    public void setHidden(boolean hidden) { this.hidden = hidden; }

    /**
     * Effective fps for a given frame index: the frame's own override if
     * set, otherwise the animation's default.
     */
    public int fpsForFrame(int frameIndex) {
        if (frames != null && frameIndex >= 0 && frameIndex < frames.size()) {
            int f = frames.get(frameIndex).getFps();
            if (f > 0) return f;
        }
        return defaultFps;
    }
}

