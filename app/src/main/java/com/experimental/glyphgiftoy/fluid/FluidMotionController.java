package com.experimental.glyphgiftoy.fluid;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

/**
 * Bridges the phone's motion sensors into FluidRenderer's gravity vector and
 * shake impulses, so the FLIP simulation actually responds to how the phone
 * is held/moved - mirroring the mitxela fluid pendant, which is itself an
 * accelerometer-driven physical object.
 *
 * No runtime permission is required for TYPE_ACCELEROMETER or
 * TYPE_GYROSCOPE (unlike location); registering the listener is enough.
 *
 *  - Accelerometer: low-pass filtered to isolate the gravity component,
 *    which is projected onto the screen plane and fed to the simulation as
 *    its gravity vector, so tilting the phone tilts which way the water
 *    pools - the primary control.
 *  - Same accelerometer signal, high-pass filtered (raw minus gravity),
 *    is used to detect shakes: when the isolated linear-acceleration
 *    magnitude spikes above a threshold, an impulse is applied once per
 *    shake so flicking the phone splashes the water.
 *  - Gyroscope (rotation rate around the screen's Z axis) adds a small
 *    swirl impulse proportional to how fast the phone is being twisted,
 *    which reads naturally as "spinning" the water.
 */
public class FluidMotionController implements SensorEventListener {

    public interface Callback {
        void onGravityChanged(float gx, float gy);
        void onShake(float ix, float iy);
    }

    private final SensorManager sensorManager;
    private final Sensor accelerometer;
    private final Sensor gyroscope;
    private final Callback callback;

    // Low-pass filtered gravity estimate (standard alpha=0.8 accelerometer
    // gravity-isolation filter, the same technique used for tilt/orientation).
    private final float[] gravityEstimate = new float[3];
    private static final float LOW_PASS_ALPHA = 0.8f;

    private float lastLinearMagnitude = 0f;
    private static final float SHAKE_THRESHOLD = 12.0f; // m/s^2 of linear (gravity-removed) acceleration
    private long lastShakeTimeMs = 0;
    private static final long SHAKE_COOLDOWN_MS = 400;

    private float swirlZ = 0f;

    // World gravity magnitude used to scale the projected tilt vector into
    // the simulation's own gravity units (FluidRenderer defaults to ~9.8).
    private static final float GRAVITY_SCALE = 1.0f;

    public FluidMotionController(Context context, Callback callback) {
        this.callback = callback;
        sensorManager = (SensorManager) context.getApplicationContext()
                .getSystemService(Context.SENSOR_SERVICE);
        accelerometer = sensorManager != null ? sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) : null;
        gyroscope = sensorManager != null ? sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE) : null;
    }

    public boolean hasAccelerometer() { return accelerometer != null; }

    public void start() {
        if (sensorManager == null) return;
        if (accelerometer != null) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME);
        }
        if (gyroscope != null) {
            sensorManager.registerListener(this, gyroscope, SensorManager.SENSOR_DELAY_GAME);
        }
    }

    public void stop() {
        if (sensorManager != null) sensorManager.unregisterListener(this);
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            handleAccelerometer(event.values);
        } else if (event.sensor.getType() == Sensor.TYPE_GYROSCOPE) {
            handleGyroscope(event.values);
        }
    }

    private void handleAccelerometer(float[] values) {
        // Isolate gravity with a standard low-pass filter.
        gravityEstimate[0] = LOW_PASS_ALPHA * gravityEstimate[0] + (1 - LOW_PASS_ALPHA) * values[0];
        gravityEstimate[1] = LOW_PASS_ALPHA * gravityEstimate[1] + (1 - LOW_PASS_ALPHA) * values[1];
        gravityEstimate[2] = LOW_PASS_ALPHA * gravityEstimate[2] + (1 - LOW_PASS_ALPHA) * values[2];

        // Linear (shake) component = raw minus the isolated gravity.
        float linX = values[0] - gravityEstimate[0];
        float linY = values[1] - gravityEstimate[1];
        float linZ = values[2] - gravityEstimate[2];
        float linMag = (float) Math.sqrt(linX * linX + linY * linY + linZ * linZ);

        // Project gravity onto the screen plane as the fluid's 2D gravity
        // direction. Standard sensor coordinates: positive x = device
        // tilted/pushed toward its right, positive y = device tilted/pushed
        // toward its top (see Android's motion sensor docs). FluidRenderer's
        // gravityX maps 1:1 onto increasing screen-x (no flip needed - see
        // AnimationGenerator.renderFluid), so raw x is used directly: tilt
        // right -> positive x -> water flows right. gravityY is inverted
        // because the FLIP solver's own "top"/"bottom" cell labeling treats
        // increasing internal y as "up" while positive accelerometer y also
        // means "tilted up/back", so without inversion water would rise
        // toward a raised edge instead of pooling toward the lowered one.
        float gx = gravityEstimate[0] * GRAVITY_SCALE;
        float gy = -gravityEstimate[1] * GRAVITY_SCALE;
        if (callback != null) callback.onGravityChanged(gx, gy);

        long now = System.currentTimeMillis();
        if (linMag > SHAKE_THRESHOLD && lastLinearMagnitude <= SHAKE_THRESHOLD
                && (now - lastShakeTimeMs) > SHAKE_COOLDOWN_MS) {
            lastShakeTimeMs = now;
            // Same axis mapping as the gravity projection above: raw x
            // passes through directly, y is inverted for the FLIP solver's
            // "increasing y = up" convention.
            float ix = linX * 0.15f;
            float iy = -linY * 0.15f;
            if (callback != null) callback.onShake(ix, iy);
        }
        lastLinearMagnitude = linMag;
    }

    private void handleGyroscope(float[] values) {
        // values[2] = rotation rate around the Z axis (screen-perpendicular,
        // i.e. twisting the phone flat on a table) in rad/s. Positive is
        // counter-clockwise viewed from the positive Z axis (looking at the
        // screen face), per Android's standard sensor coordinate system.
        swirlZ = values[2];
        // Report a swirl impulse only above a deliberate-twist threshold so
        // natural hand tremor doesn't constantly perturb the fluid. ~1.2
        // rad/s (~70 deg/s) is a brisk but achievable wrist twist; the
        // earlier 4.0 rad/s threshold was high enough that an ordinary test
        // twist would rarely cross it at all.
        if (Math.abs(swirlZ) > 1.2f && callback != null) {
            // Tangential velocity contribution matching the same corrected
            // x/y convention as the gravity and shake mappings above.
            float ix = -swirlZ * 0.05f;
            float iy = -swirlZ * 0.05f;
            callback.onShake(ix, iy);
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
