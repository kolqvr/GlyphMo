package com.experimental.glyphgiftoy.fluid;

/**
 * Wraps FlipFluid with a dam-break style setup (a block of fluid released
 * under gravity, sloshing in a small tank) and produces a brightness grid
 * (0-255 per cell) for display, following the density-shading approach
 * mitxela.com describes ("The yellow plot is of density ... which helped
 * create some really cool visualisations"): brightness reflects each cell's
 * particle density relative to rest density, so sparsely-covered cells
 * render dim and denser ones render bright, rather than a hard on/off mask.
 *
 * Gravity is a full 2D vector (not just "down") so it can be driven by the
 * phone's accelerometer: tilting the phone tilts the gravity vector and the
 * water visibly flows/pools toward the low side, and a shake can inject a
 * velocity impulse - mirroring how the physical mitxela fluid pendant reacts
 * to being moved, since it's an accelerometer-driven device itself.
 */
public class FluidRenderer {

    private FlipFluid fluid;
    private int gridSize;
    private float speed = 1.0f;
    private float gravityX = 0f;
    private float gravityY = -9.8f;

    // Reasonable, stable defaults for a tiny grid at low iteration counts -
    // this needs to run every frame on a phone, so iteration counts are kept
    // much lower than the reference's desktop-oriented numPressureIters=100.
    private static final float FLIP_RATIO = 0.9f;
    private static final int PRESSURE_ITERS = 12;
    private static final int PARTICLE_ITERS = 2;
    private static final float OVER_RELAXATION = 1.9f;

    public FluidRenderer(int gridSize) {
        setup(gridSize);
    }

    /** (Re)initializes the simulation at the given grid resolution with a dam-break fluid block. */
    public synchronized void setup(int gridSize) {
        this.gridSize = Math.max(6, gridSize);
        int innerX = this.gridSize;
        int innerY = this.gridSize;

        float relWaterWidth = 0.5f;
        float relWaterHeight = 0.7f;
        float r = 0.3f; // particle radius, must match FlipFluid's internal radius
        float dx = 2.0f * r;
        float dy = (float) (Math.sqrt(3.0) / 2.0 * dx);

        int numX = (int) ((relWaterWidth * innerX - 2 * r) / dx);
        int numY = (int) ((relWaterHeight * innerY - 2 * r) / dy);
        numX = Math.max(1, numX);
        numY = Math.max(1, numY);
        int maxParticles = Math.max(16, numX * numY + 64); // headroom for future interactive spawns

        fluid = new FlipFluid(innerX, innerY, maxParticles);

        // Place the dam-break block in the lower-left area of the tank, same
        // arrangement as the reference's setupScene.
        for (int i = 0; i < numX; i++) {
            for (int j = 0; j < numY; j++) {
                float x = 1f + r + dx * i + (j % 2 == 0 ? 0f : r);
                float y = 1f + r + dy * j;
                fluid.addParticle(x, y, 0f, 0f);
            }
        }
    }

    public synchronized void setSpeed(float speed) {
        this.speed = Math.max(0.05f, Math.min(3.0f, speed));
    }

    /**
     * Sets gravity direction/magnitude in grid units. Typically driven by
     * the accelerometer: pass the device's tilt-projected gravity so the
     * fluid pools toward whichever edge is "down" as the phone is tilted.
     */
    public synchronized void setGravity(float gx, float gy) {
        this.gravityX = gx;
        this.gravityY = gy;
    }

    /** Injects a one-off velocity kick into every particle, e.g. from a shake gesture. */
    public synchronized void applyImpulse(float ix, float iy) {
        if (fluid != null) fluid.applyImpulse(ix, iy);
    }

    public int getGridSize() { return gridSize; }

    /** Advances the simulation by one frame at the given target fps. */
    public synchronized void step(int fps) {
        float dt = (1.0f / Math.max(1, fps)) * speed;
        fluid.simulate(dt, gravityX, gravityY, FLIP_RATIO, PRESSURE_ITERS, PARTICLE_ITERS,
                OVER_RELAXATION, true, true);
    }

    /**
     * Renders the current state into a brightness grid sized [gridSize][gridSize],
     * values 0-255, where brightness = relative density (particleDensity / restDensity),
     * clamped and scaled. Border/solid cells are always 0 (they hold no fluid).
     */
    public synchronized int[][] renderBrightness() {
        int[][] out = new int[gridSize][gridSize];
        float rest = fluid.getRestDensity();
        for (int x = 0; x < gridSize; x++) {
            for (int y = 0; y < gridSize; y++) {
                // FlipFluid's internal grid has a 1-cell solid border, so
                // interior cell (x,y) maps to internal index (x+1, y+1).
                int type = fluid.getCellType(x + 1, y + 1);
                if (type == 2 /* SOLID_CELL */) {
                    out[x][y] = 0;
                    continue;
                }
                float density = fluid.getCellDensity(x + 1, y + 1);
                float rel = rest > 0f ? (density / rest) : 0f;
                int brightness = (int) (Math.min(1.4f, rel) / 1.4f * 255f);
                out[x][y] = Math.max(0, Math.min(255, brightness));
            }
        }
        return out;
    }
}
