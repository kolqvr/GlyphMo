package com.experimental.glyphgiftoy.fluid;

import java.util.Arrays;

/**
 * FLIP (Fluid-Implicit-Particle) fluid simulation.
 *
 * This is a Java port of the algorithm described by Matthias Müller in his
 * "How to write a FLIP Water Simulator" Ten Minute Physics tutorial
 * (https://matthias-research.github.io/pages/tenMinutePhysics/18-flip.pdf,
 * reference implementation MIT licensed, matthias-research/pages repo on
 * GitHub). The structure below mirrors that reference implementation:
 * particle integration, spatial-hash particle separation, particle/obstacle
 * collision handling, particle<->grid velocity transfer (PIC/FLIP blend),
 * density-based incompressibility solve with overrelaxation and drift
 * compensation. It is not a line-for-line copy - loops and data layout were
 * adapted from the original's column-major (x*n+y) flat arrays and WebGL
 * particle count (thousands) down to something that comfortably fits a
 * small integer display grid (order 10-30 cells) and a few hundred
 * particles, which is the same scale-down mitxela.com describes doing for
 * the STM32-based fluid pendant that inspired this feature.
 *
 * Units are grid cells, not meters - "h" (cell size) is always 1.0 here,
 * which keeps the numbers simple for a display-only, non-physical use case.
 */
public class FlipFluid {

    private static final int FLUID_CELL = 0;
    private static final int AIR_CELL = 1;
    private static final int SOLID_CELL = 2;

    // ---- grid ----
    public final int numX, numY;
    private final int numCells;
    private final float h = 1.0f; // cell size, fixed at 1 grid unit

    private float[] u, v;         // MAC grid velocities (u: x-faces, v: y-faces)
    private float[] du, dv;       // accumulated weights during P2G transfer
    private float[] prevU, prevV; // velocity before pressure solve (for FLIP delta)
    private float[] p;            // pressure
    private float[] s;            // 1.0 = fluid/air cell, 0.0 = solid
    private int[] cellType;
    private float[] particleDensity;
    private float particleRestDensity = 0f;

    // ---- particles ----
    public int numParticles = 0;
    private final int maxParticles;
    private float[] particlePos;   // x,y pairs
    private float[] particleVel;   // u,v pairs
    private final float particleRadius;

    // spatial hash for pushParticlesApart
    private final float pInvSpacing;
    private final int pNumX, pNumY, pNumCells;
    private int[] numCellParticles;
    private int[] firstCellParticle;
    private int[] cellParticleIds;

    public FlipFluid(int numX, int numY, int maxParticles) {
        this.numX = numX + 2; // +2 for solid border cells, matches reference's tank walls
        this.numY = numY + 2;
        this.numCells = this.numX * this.numY;
        this.maxParticles = maxParticles;

        u = new float[numCells];
        v = new float[numCells];
        du = new float[numCells];
        dv = new float[numCells];
        prevU = new float[numCells];
        prevV = new float[numCells];
        p = new float[numCells];
        s = new float[numCells];
        cellType = new int[numCells];
        particleDensity = new float[numCells];

        particleRadius = 0.3f; // relative to h=1, matches reference's r = 0.3*h
        particlePos = new float[2 * maxParticles];
        particleVel = new float[2 * maxParticles];

        pInvSpacing = 1.0f / (2.2f * particleRadius);
        pNumX = (int) (this.numX * pInvSpacing) + 1;
        pNumY = (int) (this.numY * pInvSpacing) + 1;
        pNumCells = pNumX * pNumY;
        numCellParticles = new int[pNumCells];
        firstCellParticle = new int[pNumCells + 1];
        cellParticleIds = new int[maxParticles];

        setupBorderWalls();
    }

    private void setupBorderWalls() {
        for (int i = 0; i < numX; i++) {
            for (int j = 0; j < numY; j++) {
                float val = 1.0f; // fluid/air
                if (i == 0 || i == numX - 1 || j == 0 || j == numY - 1) val = 0.0f; // solid
                s[i * numY + j] = val;
            }
        }
    }

    /** Removes all particles and resets fields, keeping grid size and walls. */
    public void reset() {
        numParticles = 0;
        Arrays.fill(u, 0f);
        Arrays.fill(v, 0f);
        Arrays.fill(p, 0f);
        Arrays.fill(particleDensity, 0f);
        particleRestDensity = 0f;
    }

    /** Spawns a particle at grid-space (x,y) with the given velocity, if there's room. */
    public void addParticle(float x, float y, float vx, float vy) {
        if (numParticles >= maxParticles) return;
        particlePos[2 * numParticles] = x;
        particlePos[2 * numParticles + 1] = y;
        particleVel[2 * numParticles] = vx;
        particleVel[2 * numParticles + 1] = vy;
        numParticles++;
    }

    // Exposed for rendering
    public float getParticleX(int i) { return particlePos[2 * i]; }
    public float getParticleY(int i) { return particlePos[2 * i + 1]; }
    public float getCellDensity(int xi, int yi) { return particleDensity[xi * numY + yi]; }
    public float getRestDensity() { return particleRestDensity; }
    public int getCellType(int xi, int yi) { return cellType[xi * numY + yi]; }

    /** Adds a uniform velocity kick to every particle - used to translate a phone shake into fluid motion. */
    public void applyImpulse(float ix, float iy) {
        for (int i = 0; i < numParticles; i++) {
            particleVel[2 * i] += ix;
            particleVel[2 * i + 1] += iy;
        }
    }

    // -----------------------------------------------------------------
    // Simulation step - same stage order as the reference implementation
    // -----------------------------------------------------------------

    public void simulate(float dt, float gravityX, float gravityY, float flipRatio, int numPressureIters,
                          int numParticleIters, float overRelaxation, boolean compensateDrift,
                          boolean separateParticles) {
        integrateParticles(dt, gravityX, gravityY);
        if (separateParticles) {
            pushParticlesApart(numParticleIters);
        }
        handleBoundaryCollisions();
        transferVelocitiesToGrid();
        updateParticleDensity();
        solveIncompressibility(numPressureIters, dt, overRelaxation, compensateDrift);
        transferVelocitiesToParticles(flipRatio);
    }

    private void integrateParticles(float dt, float gravityX, float gravityY) {
        for (int i = 0; i < numParticles; i++) {
            particleVel[2 * i] += dt * gravityX;
            particleVel[2 * i + 1] += dt * gravityY;
            particlePos[2 * i] += particleVel[2 * i] * dt;
            particlePos[2 * i + 1] += particleVel[2 * i + 1] * dt;
        }
    }

    /** Spatial-hash based particle separation, ported from the reference's pushParticlesApart. */
    private void pushParticlesApart(int numIters) {
        Arrays.fill(numCellParticles, 0);
        for (int i = 0; i < numParticles; i++) {
            int xi = clampInt((int) (particlePos[2 * i] * pInvSpacing), 0, pNumX - 1);
            int yi = clampInt((int) (particlePos[2 * i + 1] * pInvSpacing), 0, pNumY - 1);
            numCellParticles[xi * pNumY + yi]++;
        }
        int first = 0;
        for (int i = 0; i < pNumCells; i++) {
            first += numCellParticles[i];
            firstCellParticle[i] = first;
        }
        firstCellParticle[pNumCells] = first;

        for (int i = 0; i < numParticles; i++) {
            int xi = clampInt((int) (particlePos[2 * i] * pInvSpacing), 0, pNumX - 1);
            int yi = clampInt((int) (particlePos[2 * i + 1] * pInvSpacing), 0, pNumY - 1);
            int cellNr = xi * pNumY + yi;
            firstCellParticle[cellNr]--;
            cellParticleIds[firstCellParticle[cellNr]] = i;
        }

        float minDist = 2.0f * particleRadius;
        float minDist2 = minDist * minDist;

        for (int iter = 0; iter < numIters; iter++) {
            for (int i = 0; i < numParticles; i++) {
                float px = particlePos[2 * i];
                float py = particlePos[2 * i + 1];
                int pxi = (int) (px * pInvSpacing);
                int pyi = (int) (py * pInvSpacing);
                int x0 = Math.max(pxi - 1, 0);
                int y0 = Math.max(pyi - 1, 0);
                int x1 = Math.min(pxi + 1, pNumX - 1);
                int y1 = Math.min(pyi + 1, pNumY - 1);

                for (int xi = x0; xi <= x1; xi++) {
                    for (int yi = y0; yi <= y1; yi++) {
                        int cellNr = xi * pNumY + yi;
                        int firstIdx = firstCellParticle[cellNr];
                        int last = firstCellParticle[cellNr + 1];
                        for (int j = firstIdx; j < last; j++) {
                            int id = cellParticleIds[j];
                            if (id == i) continue;
                            float qx = particlePos[2 * id];
                            float qy = particlePos[2 * id + 1];
                            float dx = qx - px;
                            float dy = qy - py;
                            float d2 = dx * dx + dy * dy;
                            if (d2 > minDist2 || d2 == 0f) continue;
                            float d = (float) Math.sqrt(d2);
                            float sMove = 0.5f * (minDist - d) / d;
                            dx *= sMove;
                            dy *= sMove;
                            particlePos[2 * i] -= dx;
                            particlePos[2 * i + 1] -= dy;
                            particlePos[2 * id] += dx;
                            particlePos[2 * id + 1] += dy;
                        }
                    }
                }
            }
        }
    }

    /** Simplified from reference's handleParticleCollisions - no moving obstacle, just tank walls. */
    private void handleBoundaryCollisions() {
        float r = particleRadius;
        float minX = h + r;
        float maxX = (numX - 1) * h - r;
        float minY = h + r;
        float maxY = (numY - 1) * h - r;

        for (int i = 0; i < numParticles; i++) {
            float x = particlePos[2 * i];
            float y = particlePos[2 * i + 1];

            if (x < minX) { x = minX; particleVel[2 * i] = 0f; }
            if (x > maxX) { x = maxX; particleVel[2 * i] = 0f; }
            if (y < minY) { y = minY; particleVel[2 * i + 1] = 0f; }
            if (y > maxY) { y = maxY; particleVel[2 * i + 1] = 0f; }

            particlePos[2 * i] = x;
            particlePos[2 * i + 1] = y;
        }
    }

    /** Bilinear particle -> grid density transfer, ported from reference's updateParticleDensity. */
    private void updateParticleDensity() {
        int n = numY;
        float h1 = 1.0f / h;
        float h2 = 0.5f * h;
        Arrays.fill(particleDensity, 0f);

        for (int i = 0; i < numParticles; i++) {
            float x = clampFloat(particlePos[2 * i], h, (numX - 1) * h);
            float y = clampFloat(particlePos[2 * i + 1], h, (numY - 1) * h);

            int x0 = (int) ((x - h2) * h1);
            float tx = ((x - h2) - x0 * h) * h1;
            int x1 = Math.min(x0 + 1, numX - 2);
            int y0 = (int) ((y - h2) * h1);
            float ty = ((y - h2) - y0 * h) * h1;
            int y1 = Math.min(y0 + 1, numY - 2);

            float sx = 1.0f - tx;
            float sy = 1.0f - ty;

            if (x0 < numX && y0 < numY) particleDensity[x0 * n + y0] += sx * sy;
            if (x1 < numX && y0 < numY) particleDensity[x1 * n + y0] += tx * sy;
            if (x1 < numX && y1 < numY) particleDensity[x1 * n + y1] += tx * ty;
            if (x0 < numX && y1 < numY) particleDensity[x0 * n + y1] += sx * ty;
        }

        if (particleRestDensity == 0f) {
            float sum = 0f;
            int numFluidCells = 0;
            for (int i = 0; i < numCells; i++) {
                if (cellType[i] == FLUID_CELL) {
                    sum += particleDensity[i];
                    numFluidCells++;
                }
            }
            if (numFluidCells > 0) particleRestDensity = sum / numFluidCells;
        }
    }

    private void transferVelocitiesToGrid() {
        int n = numY;
        Arrays.fill(prevU, 0f); System.arraycopy(u, 0, prevU, 0, numCells);
        Arrays.fill(prevV, 0f); System.arraycopy(v, 0, prevV, 0, numCells);
        Arrays.fill(du, 0f);
        Arrays.fill(dv, 0f);
        Arrays.fill(u, 0f);
        Arrays.fill(v, 0f);

        for (int i = 0; i < numCells; i++) {
            cellType[i] = (s[i] == 0f) ? SOLID_CELL : AIR_CELL;
        }
        for (int i = 0; i < numParticles; i++) {
            int xi = clampInt((int) (particlePos[2 * i] * (1.0f / h)), 0, numX - 1);
            int yi = clampInt((int) (particlePos[2 * i + 1] * (1.0f / h)), 0, numY - 1);
            int cellNr = xi * n + yi;
            if (cellType[cellNr] == AIR_CELL) cellType[cellNr] = FLUID_CELL;
        }

        transferComponent(true, 0, 0f);
    }

    private void transferVelocitiesToParticles(float flipRatio) {
        transferComponent(false, 0, flipRatio);
    }

    /**
     * Handles one velocity component transfer, either P2G (toGrid=true) or
     * G2P with PIC/FLIP blend (toGrid=false). Ported from reference's
     * transferVelocities, split into two calls for clarity since this Java
     * port always transfers both components together on each call.
     */
    private void transferComponent(boolean toGrid, int unused, float flipRatio) {
        int n = numY;
        float h1 = 1.0f / h;
        float h2 = 0.5f * h;

        for (int component = 0; component < 2; component++) {
            float dx = (component == 0) ? 0f : h2;
            float dy = (component == 0) ? h2 : 0f;
            float[] f = (component == 0) ? u : v;
            float[] prevF = (component == 0) ? prevU : prevV;
            float[] d = (component == 0) ? du : dv;

            for (int i = 0; i < numParticles; i++) {
                float x = clampFloat(particlePos[2 * i], h, (numX - 1) * h);
                float y = clampFloat(particlePos[2 * i + 1], h, (numY - 1) * h);

                int x0 = Math.min((int) ((x - dx) * h1), numX - 2);
                float tx = ((x - dx) - x0 * h) * h1;
                int x1 = Math.min(x0 + 1, numX - 2);
                int y0 = Math.min((int) ((y - dy) * h1), numY - 2);
                float ty = ((y - dy) - y0 * h) * h1;
                int y1 = Math.min(y0 + 1, numY - 2);

                float sx = 1.0f - tx;
                float sy = 1.0f - ty;
                float d0 = sx * sy, d1 = tx * sy, d2 = tx * ty, d3 = sx * ty;

                int nr0 = x0 * n + y0, nr1 = x1 * n + y0, nr2 = x1 * n + y1, nr3 = x0 * n + y1;

                if (toGrid) {
                    float pv = particleVel[2 * i + component];
                    f[nr0] += pv * d0; d[nr0] += d0;
                    f[nr1] += pv * d1; d[nr1] += d1;
                    f[nr2] += pv * d2; d[nr2] += d2;
                    f[nr3] += pv * d3; d[nr3] += d3;
                } else {
                    int offset = (component == 0) ? n : 1;
                    float valid0 = (cellType[nr0] != AIR_CELL || cellType[nr0 - offset] != AIR_CELL) ? 1f : 0f;
                    float valid1 = (cellType[nr1] != AIR_CELL || cellType[nr1 - offset] != AIR_CELL) ? 1f : 0f;
                    float valid2 = (cellType[nr2] != AIR_CELL || cellType[nr2 - offset] != AIR_CELL) ? 1f : 0f;
                    float valid3 = (cellType[nr3] != AIR_CELL || cellType[nr3 - offset] != AIR_CELL) ? 1f : 0f;

                    float vOld = particleVel[2 * i + component];
                    float wSum = valid0 * d0 + valid1 * d1 + valid2 * d2 + valid3 * d3;
                    if (wSum > 0f) {
                        float picV = (valid0 * d0 * f[nr0] + valid1 * d1 * f[nr1]
                                + valid2 * d2 * f[nr2] + valid3 * d3 * f[nr3]) / wSum;
                        float corr = (valid0 * d0 * (f[nr0] - prevF[nr0]) + valid1 * d1 * (f[nr1] - prevF[nr1])
                                + valid2 * d2 * (f[nr2] - prevF[nr2]) + valid3 * d3 * (f[nr3] - prevF[nr3])) / wSum;
                        float flipV = vOld + corr;
                        particleVel[2 * i + component] = (1.0f - flipRatio) * picV + flipRatio * flipV;
                    }
                }
            }

            if (toGrid) {
                for (int i = 0; i < f.length; i++) {
                    if (d[i] > 0f) f[i] /= d[i];
                }
                for (int i = 0; i < numX; i++) {
                    for (int j = 0; j < numY; j++) {
                        boolean solid = cellType[i * n + j] == SOLID_CELL;
                        if (solid || (i > 0 && cellType[(i - 1) * n + j] == SOLID_CELL)) {
                            u[i * n + j] = prevU[i * n + j];
                        }
                        if (solid || (j > 0 && cellType[i * n + j - 1] == SOLID_CELL)) {
                            v[i * n + j] = prevV[i * n + j];
                        }
                    }
                }
            }
        }
    }

    /** Gauss-Seidel pressure solve with overrelaxation and drift compensation, ported from reference. */
    private void solveIncompressibility(int numIters, float dt, float overRelaxation, boolean compensateDrift) {
        Arrays.fill(p, 0f);
        System.arraycopy(u, 0, prevU, 0, numCells);
        System.arraycopy(v, 0, prevV, 0, numCells);

        int n = numY;
        float cp = 1.0f * h / dt; // density (=1 in these units) * h / dt

        for (int iter = 0; iter < numIters; iter++) {
            for (int i = 1; i < numX - 1; i++) {
                for (int j = 1; j < numY - 1; j++) {
                    if (cellType[i * n + j] != FLUID_CELL) continue;

                    int center = i * n + j;
                    int left = (i - 1) * n + j;
                    int right = (i + 1) * n + j;
                    int bottom = i * n + j - 1;
                    int top = i * n + j + 1;

                    float sx0 = s[left], sx1 = s[right], sy0 = s[bottom], sy1 = s[top];
                    float sSum = sx0 + sx1 + sy0 + sy1;
                    if (sSum == 0f) continue;

                    float div = u[right] - u[center] + v[top] - v[center];

                    if (particleRestDensity > 0f && compensateDrift) {
                        float compression = particleDensity[i * n + j] - particleRestDensity;
                        if (compression > 0f) div -= compression;
                    }

                    float pr = -div / sSum;
                    pr *= overRelaxation;
                    p[center] += cp * pr;

                    u[center] -= sx0 * pr;
                    u[right] += sx1 * pr;
                    v[center] -= sy0 * pr;
                    v[top] += sy1 * pr;
                }
            }
        }
    }

    private static int clampInt(int x, int min, int max) {
        return Math.max(min, Math.min(max, x));
    }

    private static float clampFloat(float x, float min, float max) {
        return Math.max(min, Math.min(max, x));
    }
}
