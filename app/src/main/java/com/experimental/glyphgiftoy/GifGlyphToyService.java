package com.experimental.glyphgiftoy;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.audiofx.Visualizer;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import com.experimental.glyphgiftoy.data.AppSettings;
import com.experimental.glyphgiftoy.data.CustomAnimationManager;
import com.experimental.glyphgiftoy.data.MusicVisualizationManager;
import com.experimental.glyphgiftoy.fluid.FluidMotionController;
import com.experimental.glyphgiftoy.fluid.FluidRenderer;
import com.experimental.glyphgiftoy.models.CustomAnimation;
import com.experimental.glyphgiftoy.models.MusicVisualizationMapping;
import com.nothing.ketchum.GlyphMatrixManager;
import com.experimental.glyphgiftoy.render.GlyphRenderer;
import com.experimental.glyphgiftoy.render.RawGlyphRenderer;
import com.experimental.glyphgiftoy.render.SdkGlyphRenderer;


public class GifGlyphToyService extends Service {

    public static int selectedAnimation = 0;
    public static CustomAnimation activeCustomAnimation = null;
    public static long activeCustomAnimationStartMs = 0;

    public static int musicSyncAnimationIndex = 0;
    public static float musicSyncSensitivity = 1.0f;
    public static float musicSyncSmoothing = 0.4f; // 0 = instant response, ~1 = very smooth/slow
    public static int musicDataPoints = 64; // number of samples/bins actually plotted

    public static String activeMusicVisualizationMappingId = null;
    /** false = slow/safe capture rate (matches built-in modes' feel), true = uncapped device max, for fast/breakcore-tempo material. Custom mappings only. */
    public static boolean customVizFastCapture = false;

    public static int currentMode = 0;
    public static boolean timerRunning = false;

    public static final int MODE_ANIMATION = 0;
    public static final int MODE_MUSIC_SYNC = 1;
    public static final int MODE_TIMER = 2;
    public static final int MODE_FLUID = 3;
    public static final int MODE_CUSTOM_MUSIC_VIZ = 4;

    public static final String ACTION_NEXT = "NEXT_ANIM";
    public static final String ACTION_STOP = "STOP";
    public static final String ACTION_TRIGGER_OVERRIDE = "TRIGGER_OVERRIDE";
    public static final String ACTION_SET_MODE = "SET_MODE";
    public static final String ACTION_SET_CUSTOM_ANIM = "SET_CUSTOM_ANIM";

    public static final String EXTRA_ANIM_INDEX = "extra_anim_index";
    public static final String EXTRA_DURATION_SEC = "extra_duration_sec";
    public static final String EXTRA_BRIGHTNESS = "extra_brightness";
    public static final String EXTRA_SCALE = "extra_scale";
    public static final String EXTRA_CUSTOM_ANIM_ID = "extra_custom_anim_id";
    public static final String EXTRA_MODE = "extra_mode";
    public static final String EXTRA_MUSIC_ANIM_INDEX = "extra_music_anim_index";
    public static final String EXTRA_MUSIC_SENSITIVITY = "extra_music_sensitivity";
    public static final String EXTRA_MUSIC_SMOOTHING = "extra_music_smoothing";
    public static final String EXTRA_MUSIC_DATA_POINTS = "extra_music_data_points";
    public static final String EXTRA_CUSTOM_VIZ_MAPPING_ID = "extra_custom_viz_mapping_id";
    public static final String EXTRA_CUSTOM_VIZ_FAST_CAPTURE = "extra_custom_viz_fast_capture";

    private static final String CHANNEL_ID = "glyph_channel";

    private GlyphMatrixManager mGM;
    private Handler mHandler;
    private boolean mRunning = false;
    private final AnimationGenerator mAnimGen = new AnimationGenerator();

    // Which renderer is actually in use for this service instance's
    // lifetime. Picked once in initGlyph() from AppSettings.rendererMode
    // (defaults to RAW — see AppSettings) and used for every frame this
    // instance sends, regardless of which module/animation is active
    // (built-in, custom, fluid, music-sync all funnel through the same
    // sendFrame call in startLoop()). Switching renderers means switching
    // this — see MainActivity's renderer toggle, which restarts the
    // service (stop, then start) so a fresh instance picks up the new
    // choice cleanly rather than trying to hot-swap it mid-session.
    private GlyphRenderer mRenderer;

    private int mTick = 0;
    private int mCurrentAnim = 0;
    private int mOverrideAnim = -1;
    private long mOverrideEndTime = 0;
    private int mOverrideBrightness = 255;
    private int mOverrideScale = 100;
    private CustomAnimation mOverrideCustomAnim = null;
    private long mOverrideCustomAnimStartMs = 0;

    private Visualizer mVisualizer;
    private byte[] mFFT;
    private byte[] mWaveform;
    private int mSamplingRateMilliHz = 44100000; // default assumption until the real Visualizer reports its own rate
    private int mFftByteLength = 1024;
    private long mTimerEndTime = 0;
    private int mTimerTotalDuration = 0;

    // Fluid module state
    private FluidRenderer mFluidRenderer;
    private FluidMotionController mFluidMotion;
    private AppSettings mSettings;

    // Custom music visualization mapping, cached and only re-loaded from
    // disk when activeMusicVisualizationMappingId actually changes - the
    // render loop runs at ~33fps and shouldn't hit the filesystem that
    // often.
    private MusicVisualizationMapping mCachedMapping;
    private String mCachedMappingId;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {

        if (intent != null) {
            String action = intent.getAction();
            if (ACTION_STOP.equals(action)) {
                stopSelf();
                return START_NOT_STICKY;
            } else if (ACTION_NEXT.equals(action)) {
                mCurrentAnim = (mCurrentAnim + 1) % AnimationRegistry.COUNT;
                mTick = 0;
                return START_NOT_STICKY;
            } else if (ACTION_TRIGGER_OVERRIDE.equals(action)) {
                mOverrideAnim = intent.getIntExtra(EXTRA_ANIM_INDEX, 0);
                String customId = intent.getStringExtra(EXTRA_CUSTOM_ANIM_ID);
                if (customId != null) {
                    mOverrideCustomAnim = CustomAnimationManager.getInstance(this).getAnimation(customId);
                    mOverrideCustomAnimStartMs = System.currentTimeMillis();
                } else {
                    mOverrideCustomAnim = null;
                }
                int durationSec = intent.getIntExtra(EXTRA_DURATION_SEC, 3);
                mOverrideBrightness = intent.getIntExtra(EXTRA_BRIGHTNESS, 255);
                mOverrideScale = intent.getIntExtra(EXTRA_SCALE, 100);
                mOverrideEndTime = System.currentTimeMillis() + (durationSec * 1000L);
                mTick = 0; // Reset tick for the override animation
                return START_NOT_STICKY;
            } else if (ACTION_SET_MODE.equals(action)) {
                int mode = intent.getIntExtra(EXTRA_MODE, MODE_ANIMATION);
                setMode(mode, intent);
                return START_NOT_STICKY;
            } else if (ACTION_SET_CUSTOM_ANIM.equals(action)) {
                // The CustomAnimation object is usually set via the static field
                // but we trigger a tick/start-time reset here.
                mTick = 0;
                activeCustomAnimationStartMs = System.currentTimeMillis();
                return START_NOT_STICKY;
            }
        }

        // Load settings, and pick the renderer, before building the
        // notification — so the notification text can show which renderer
        // actually got instantiated (ground truth), not just what the
        // Modules tab toggle visually shows.
        mSettings = AppSettings.getInstance(this);
        mAnimGen.setSettings(mSettings);

        int rendererMode = (mSettings != null) ? mSettings.rendererMode : AppSettings.RENDERER_RAW;
        mRenderer = (rendererMode == AppSettings.RENDERER_SDK)
                ? new SdkGlyphRenderer(getApplicationContext())
                : new RawGlyphRenderer();

        startForeground(1, buildNotification());

        initGlyph();

        return START_NOT_STICKY;
    }

    private void setMode(int mode, Intent intent) {
        int previousMode = currentMode;
        currentMode = mode;
        if (intent != null && intent.hasExtra(EXTRA_MUSIC_ANIM_INDEX)) {
            musicSyncAnimationIndex = intent.getIntExtra(EXTRA_MUSIC_ANIM_INDEX, 0);
        }
        if (intent != null && intent.hasExtra(EXTRA_MUSIC_SENSITIVITY)) {
            musicSyncSensitivity = intent.getFloatExtra(EXTRA_MUSIC_SENSITIVITY, 1.0f);
        }
        if (intent != null && intent.hasExtra(EXTRA_MUSIC_SMOOTHING)) {
            musicSyncSmoothing = intent.getFloatExtra(EXTRA_MUSIC_SMOOTHING, 0.4f);
        }
        if (intent != null && intent.hasExtra(EXTRA_MUSIC_DATA_POINTS)) {
            musicDataPoints = intent.getIntExtra(EXTRA_MUSIC_DATA_POINTS, 64);
        }
        if (intent != null && intent.hasExtra(EXTRA_CUSTOM_VIZ_MAPPING_ID)) {
            activeMusicVisualizationMappingId = intent.getStringExtra(EXTRA_CUSTOM_VIZ_MAPPING_ID);
        }

        boolean fastCaptureChanged = false;
        if (intent != null && intent.hasExtra(EXTRA_CUSTOM_VIZ_FAST_CAPTURE)) {
            boolean newValue = intent.getBooleanExtra(EXTRA_CUSTOM_VIZ_FAST_CAPTURE, false);
            fastCaptureChanged = newValue != customVizFastCapture;
            customVizFastCapture = newValue;
        }

        boolean modeActuallyChanged = previousMode != mode;
        boolean usesVisualizer = mode == MODE_MUSIC_SYNC || mode == MODE_CUSTOM_MUSIC_VIZ;
        boolean wasUsingVisualizer = previousMode == MODE_MUSIC_SYNC || previousMode == MODE_CUSTOM_MUSIC_VIZ;

        if (wasUsingVisualizer && !usesVisualizer) {
            stopVisualizer();
        }
        if (previousMode == MODE_FLUID && mode != MODE_FLUID) {
            stopFluidMotion();
        }
        // Only clear a running timer if we're actually leaving timer mode
        // or starting a new timer - not on every unrelated setMode() call
        // (e.g. a music settings slider resync while in MODE_TIMER would
        // otherwise silently cancel the countdown).
        if (mode != MODE_TIMER && previousMode == MODE_TIMER) {
            timerRunning = false;
        }

        // Only (re)start the visualizer/fluid controller when actually
        // entering that mode, not on every call - repeatedly tearing down
        // and recreating the Visualizer (e.g. once per slider drag tick, or
        // once per Activity recreation on rotation) drops audio capture
        // mid-stream and resets all smoothing/beat-detection state, which
        // is what caused music sync to visibly freeze on rotation or on any
        // settings change. The one exception is the custom-viz capture
        // speed toggle, which genuinely requires a restart since the rate
        // is fixed at setDataCaptureListener() time and can't be changed
        // on a running Visualizer.
        if (usesVisualizer && (modeActuallyChanged || mVisualizer == null
                || (mode == MODE_CUSTOM_MUSIC_VIZ && fastCaptureChanged))) {
            startVisualizer();
        } else if (mode == MODE_TIMER && modeActuallyChanged) {
            int durationSec = intent.getIntExtra(EXTRA_DURATION_SEC, 30);
            mTimerTotalDuration = durationSec;
            mTimerEndTime = System.currentTimeMillis() + (durationSec * 1000L);
            timerRunning = true;
        } else if (mode == MODE_FLUID && (modeActuallyChanged || mFluidMotion == null)) {
            startFluidMotion();
        }

        if (mode == MODE_CUSTOM_MUSIC_VIZ && intent != null && intent.hasExtra(EXTRA_CUSTOM_VIZ_MAPPING_ID)) {
            String newMappingId = intent.getStringExtra(EXTRA_CUSTOM_VIZ_MAPPING_ID);
            boolean mappingChanged = newMappingId != null && !newMappingId.equals(mCachedMappingId);
            if (modeActuallyChanged || mappingChanged) {
                mAnimGen.resetMusicVisualizationEngine();
            }
        } else if (mode == MODE_CUSTOM_MUSIC_VIZ && modeActuallyChanged) {
            mAnimGen.resetMusicVisualizationEngine();
        }
    }

    private void startVisualizer() {
        // Always release any existing instance first - starting a new
        // Visualizer without releasing the previous one leaks the system
        // audio-effect resource it holds.
        stopVisualizer();
        try {
            mVisualizer = new Visualizer(0);
            int captureSize = Visualizer.getCaptureSizeRange()[1];
            mVisualizer.setCaptureSize(captureSize);
            mFftByteLength = captureSize; // getFft returns captureSize bytes; needed for Hz<->bin math
            mSamplingRateMilliHz = mVisualizer.getSamplingRate();
            mVisualizer.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override
                public void onWaveFormDataCapture(Visualizer visualizer, byte[] waveform, int samplingRate) {
                    // Per Android's Visualizer.OnDataCaptureListener docs: "Data in
                    // the waveform buffer is valid only within the scope of the
                    // callback. Applications which need access to the waveform
                    // data after returning from the callback should make a copy."
                    // The render loop reads mWaveform later, outside this
                    // callback, so it must be a copy, not the same array
                    // reference (which could be mutated/reused/invalidated by
                    // the time it's read).
                    if (mWaveform == null || mWaveform.length != waveform.length) {
                        mWaveform = new byte[waveform.length];
                    }
                    System.arraycopy(waveform, 0, mWaveform, 0, waveform.length);
                }

                @Override
                public void onFftDataCapture(Visualizer visualizer, byte[] fft, int samplingRate) {
                    // Same "valid only within the callback" rule applies to fft.
                    if (mFFT == null || mFFT.length != fft.length) {
                        mFFT = new byte[fft.length];
                    }
                    System.arraycopy(fft, 0, mFFT, 0, fft.length);
                }
            }, captureRateMilliHz(), true, true);
            mVisualizer.setEnabled(true);
            Log.d("GlyphMoService", "Visualizer initialized: captureSize=" + captureSize
                    + " samplingRateMilliHz=" + mSamplingRateMilliHz
                    + " captureRateMilliHz=" + captureRateMilliHz());
        } catch (Exception e) {
            Log.e("GlyphMoService", "Error starting visualizer", e);
            mVisualizer = null;
        }
    }

    /**
     * Capture callback rate: the built-in oscilloscope/bars/ripple modes
     * keep the conservative halved rate (matches how those were tuned and
     * tested), while custom frequency-mapping visualizations can opt into
     * the true device-reported maximum for fast-tempo material (e.g.
     * breakcore, ~150+ BPM) where a slower capture rate would visibly miss
     * or blur together closely-spaced hits. getMaxCaptureRate() is itself
     * the OS-enforced ceiling (see the AOSP native source, which documents
     * it as "the maximum value for the rate parameter"), so requesting it
     * directly cannot exceed what the platform already allows.
     */
    private int captureRateMilliHz() {
        int max = Visualizer.getMaxCaptureRate();
        if (currentMode == MODE_CUSTOM_MUSIC_VIZ && customVizFastCapture) {
            return max;
        }
        return max / 2;
    }

    private void stopVisualizer() {
        if (mVisualizer != null) {
            mVisualizer.setEnabled(false);
            mVisualizer.release();
            mVisualizer = null;
        }
        mFFT = null;
        mWaveform = null;
    }

    private void startFluidMotion() {
        mSettings = AppSettings.getInstance(this);
        if (mFluidRenderer == null || mFluidRenderer.getGridSize() != mSettings.fluidGridSize) {
            mFluidRenderer = new FluidRenderer(mSettings.fluidGridSize);
        }
        mFluidRenderer.setSpeed(mSettings.fluidSpeed);

        if (mFluidMotion == null) {
            mFluidMotion = new FluidMotionController(this, new FluidMotionController.Callback() {
                @Override
                public void onGravityChanged(float gx, float gy) {
                    if (mFluidRenderer != null && mSettings != null) {
                        mFluidRenderer.setGravity(gx * Math.abs(mSettings.fluidGravity), gy * Math.abs(mSettings.fluidGravity));
                    }
                }

                @Override
                public void onShake(float ix, float iy) {
                    if (mFluidRenderer != null) {
                        mFluidRenderer.applyImpulse(ix, iy);
                    }
                }
            });
        }
        if (!mFluidMotion.hasAccelerometer()) {
            // No accelerometer on this device: keep a fixed downward gravity
            // so the module still renders sensibly.
            mFluidRenderer.setGravity(0f, -Math.abs(mSettings.fluidGravity));
        }
        mFluidMotion.start();
    }

    private void stopFluidMotion() {
        if (mFluidMotion != null) {
            mFluidMotion.stop();
        }
    }

    @Override
    public void onDestroy() {
        mRunning = false;
        stopVisualizer();
        stopFluidMotion();

        if (mHandler != null)
            mHandler.removeCallbacksAndMessages(null);

        if (mGM != null) {
            // NOTE: deliberately NOT calling mGM.closeAppMatrix() here.
            // Testing showed that once closeAppMatrix() is called, the
            // app-matrix channel (used by setAppMatrixFrame) does not come
            // back on a fresh init()/register() on the same process — only
            // toggling Settings > Glyph Interface off/on (which restarts
            // the whole system-side IGlyphService) recovers it. There is
            // no separate "open app matrix" call in the SDK to pair with
            // closeAppMatrix(), so it's a one-way door for this process's
            // lifetime: skip it and just turn off / unInit, which is what
            // worked reliably before RAW mode was added.
            mGM.turnOff();
            mGM.unInit();
        }

        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void initGlyph() {

        mHandler = new Handler(Looper.getMainLooper());

        mGM = GlyphMatrixManager.getInstance(getApplicationContext());

        // mRenderer is already picked in onStartCommand, before the
        // notification is built, so its label can be shown there.

        mGM.init(new GlyphMatrixManager.Callback() {

            @Override
            public void onServiceConnected(ComponentName name) {

                mRenderer.register(mGM);

                mRunning = true;

                startLoop();
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
                mRunning = false;
            }
        });
    }

    private void startLoop() {

        mHandler.post(new Runnable() {

            @Override
            public void run() {

                if (!mRunning || mGM == null)
                    return;

                Bitmap frame;

                int brightness = 255;
                int scale = 100;

                if (System.currentTimeMillis() < mOverrideEndTime) {
                    brightness = mOverrideBrightness;
                    scale = mOverrideScale;
                    if (mOverrideCustomAnim != null) {
                        long elapsed = System.currentTimeMillis() - mOverrideCustomAnimStartMs;
                        frame = mAnimGen.renderCustom(mOverrideCustomAnim, elapsed);
                    } else {
                        frame = mAnimGen.getFrame(mOverrideAnim, mTick);
                    }
                } else if (currentMode == MODE_MUSIC_SYNC) {
                    frame = mAnimGen.animMusicSync(mWaveform, mFFT, musicSyncAnimationIndex, mTick,
                            musicSyncSensitivity, musicSyncSmoothing, musicDataPoints);
                } else if (currentMode == MODE_TIMER) {
                    long remaining = mTimerEndTime - System.currentTimeMillis();
                    if (remaining <= 0) {
                        timerRunning = false;
                        currentMode = MODE_ANIMATION;
                        frame = mAnimGen.getFrame(selectedAnimation, mTick);
                    } else {
                        float progress = 1.0f - ((float) remaining / (mTimerTotalDuration * 1000f));
                        frame = mAnimGen.animTimer(progress);
                    }
                } else if (currentMode == MODE_FLUID) {
                    int fps = mSettings != null ? mSettings.fluidFps : 30;
                    if (mFluidRenderer != null) {
                        mFluidRenderer.step(fps);
                        frame = mAnimGen.renderFluid(mFluidRenderer);
                    } else {
                        frame = null;
                    }
                } else if (currentMode == MODE_CUSTOM_MUSIC_VIZ) {
                    if (activeMusicVisualizationMappingId != null
                            && !activeMusicVisualizationMappingId.equals(mCachedMappingId)) {
                        mCachedMapping = MusicVisualizationManager.getInstance(getApplicationContext())
                                .getMapping(activeMusicVisualizationMappingId);
                        mCachedMappingId = activeMusicVisualizationMappingId;
                    }
                    frame = mAnimGen.renderMusicVisualizationMapping(
                            mCachedMapping, mFFT, mSamplingRateMilliHz, mFftByteLength,
                            System.currentTimeMillis());
                } else if (activeCustomAnimation != null) {
                    long elapsed = System.currentTimeMillis() - activeCustomAnimationStartMs;
                    frame = mAnimGen.renderCustom(activeCustomAnimation, elapsed);
                } else {
                    frame = mAnimGen.getFrame(selectedAnimation, mTick);
                }

                if (frame == null) {
                    frame = Bitmap.createBitmap(AnimationGenerator.SIZE, AnimationGenerator.SIZE, Bitmap.Config.ARGB_8888);
                }

                // Every frame passes through here regardless of source
                // (built-in, custom, fluid, music-sync) — mRenderer was
                // picked once in initGlyph() from AppSettings.rendererMode
                // and is used for this whole service instance's lifetime.
                // See the GlyphRenderer implementations (render/ package)
                // for what each one actually does.
                mRenderer.sendFrame(mGM, frame, brightness, scale);

                mTick++;

                // Fluid module runs at its own configurable fps; everything
                // else keeps the original 30ms (~33fps) native matrix rate.
                int delayMs = (currentMode == MODE_FLUID && mSettings != null)
                        ? Math.max(16, 1000 / Math.max(1, mSettings.fluidFps))
                        : 30;
                mHandler.postDelayed(this, delayMs);
            }
        });
    }

    // =========================================================
    // NOTIFICATION
    // =========================================================

    private Notification buildNotification() {

        NotificationChannel ch =
                new NotificationChannel(
                        CHANNEL_ID,
                        "Glyph Mo",
                        NotificationManager.IMPORTANCE_LOW
                );

        ((NotificationManager)
                getSystemService(NOTIFICATION_SERVICE))
                .createNotificationChannel(ch);

        return new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Glyph Mo Active")
                .setContentText("Renderer: " + (mRenderer != null ? mRenderer.getLabel() : "?"))
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .build();
    }
}
