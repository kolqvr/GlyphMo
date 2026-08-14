package com.experimental.glyphgiftoy.models;

import java.util.ArrayList;
import java.util.List;

/**
 * A single frame of a custom animation.
 *
 * Two representations are supported so old imports keep working:
 *  - "commands": the original vector draw-command list (rect/circle/line/point).
 *  - "pixels": a flat row-major grayscale brightness grid (0-255 per cell),
 *    used by the CREATE tab's pixel-art editor. Present only when the frame
 *    was made with the pixel editor; null/empty otherwise.
 *
 * If both are present, pixels take priority when rendering (pixels is the
 * newer, denser format the editor produces).
 */
public class CustomAnimationFrame {
    private List<DrawCommand> commands;

    // Pixel-grid representation (grayscale, brightness 0-255 per cell)
    private int[] pixels;      // row-major, length == gridSize * gridSize
    private int gridSize;      // resolution this frame was drawn at (e.g. 13)

    // Per-frame override of playback speed. <= 0 means "use the animation's
    // default fps" (see CustomAnimation#getDefaultFps).
    private int fps;

    public CustomAnimationFrame(List<DrawCommand> commands) {
        this.commands = commands != null ? commands : new ArrayList<>();
        this.fps = 0;
    }

    public CustomAnimationFrame(int[] pixels, int gridSize) {
        this.commands = new ArrayList<>();
        this.pixels = pixels;
        this.gridSize = gridSize;
        this.fps = 0;
    }

    public List<DrawCommand> getCommands() {
        return commands != null ? commands : new ArrayList<>();
    }

    public void setCommands(List<DrawCommand> commands) {
        this.commands = commands;
    }

    public int[] getPixels() { return pixels; }
    public void setPixels(int[] pixels) { this.pixels = pixels; }

    public int getGridSize() { return gridSize; }
    public void setGridSize(int gridSize) { this.gridSize = gridSize; }

    public boolean hasPixelData() {
        return pixels != null && pixels.length > 0 && gridSize > 0;
    }

    public int getFps() { return fps; }
    public void setFps(int fps) { this.fps = fps; }
}

