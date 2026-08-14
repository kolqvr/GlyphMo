package com.experimental.glyphgiftoy.ui;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.experimental.glyphgiftoy.AnimationGenerator;
import com.experimental.glyphgiftoy.R;
import com.experimental.glyphgiftoy.data.CustomAnimationManager;
import com.experimental.glyphgiftoy.models.CustomAnimation;
import com.experimental.glyphgiftoy.models.CustomAnimationFrame;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.List;

/**
 * CREATE tab: pixel-by-pixel, frame-by-frame animation editor. Each frame is
 * a grayscale brightness grid (painted via PixelEditorView) rather than the
 * older vector DrawCommand format, matching the "brightness slider, not
 * color" requirement. Frames can be added, duplicated, deleted and
 * reordered by index; canvas resolution and playback fps are adjustable and
 * persist with the saved animation.
 */
public class CreateAnimationActivity extends AppCompatActivity {

    private PixelEditorView pixelEditor;
    private TextView frameCounterText;
    private TextInputEditText nameInput;
    private Slider brightnessSlider;
    private Slider resolutionSlider;
    private Slider fpsSlider;
    private MaterialSwitch prerenderSwitch;
    private MaterialSwitch previewPlaySwitch;
    private MaterialButton eraseToggleBtn;

    private final List<int[]> frames = new ArrayList<>();
    private int currentFrameIndex = 0;
    private int currentResolution = 13;
    private boolean eraseMode = false;
    private String editingAnimationId = null;

    private final Handler previewHandler = new Handler(Looper.getMainLooper());
    private int previewFrame = 0;
    private final AnimationGenerator previewGen = new AnimationGenerator();
    private final Runnable previewRunnable = new Runnable() {
        @Override
        public void run() {
            if (!previewPlaySwitch.isChecked() || frames.isEmpty()) return;
            previewFrame = (previewFrame + 1) % frames.size();
            pixelEditor.loadPixels(frames.get(previewFrame), currentResolution);
            int fps = (int) fpsSlider.getValue();
            previewHandler.postDelayed(this, 1000L / Math.max(1, fps));
        }
    };

    public static final String EXTRA_EDIT_ANIMATION_ID = "extra_edit_animation_id";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_create_animation);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        toolbar.setNavigationOnClickListener(v -> finish());

        pixelEditor = findViewById(R.id.pixelEditor);
        frameCounterText = findViewById(R.id.frameCounterText);
        nameInput = findViewById(R.id.animNameInput);
        brightnessSlider = findViewById(R.id.brightnessSlider);
        resolutionSlider = findViewById(R.id.resolutionSlider);
        fpsSlider = findViewById(R.id.fpsSlider);
        prerenderSwitch = findViewById(R.id.prerenderSwitch);
        previewPlaySwitch = findViewById(R.id.previewPlaySwitch);
        eraseToggleBtn = findViewById(R.id.eraseToggleBtn);

        editingAnimationId = getIntent().getStringExtra(EXTRA_EDIT_ANIMATION_ID);
        if (editingAnimationId != null) {
            loadExisting(editingAnimationId);
        } else {
            frames.add(new int[currentResolution * currentResolution]);
        }

        pixelEditor.setGridSize(currentResolution);
        pixelEditor.loadPixels(frames.get(currentFrameIndex), currentResolution);
        pixelEditor.setPaintBrightness((int) brightnessSlider.getValue());

        pixelEditor.setOnPixelChangedListener((x, y, brightness) -> {
            // PixelEditorView owns the array in-place for the active frame,
            // but we hold our own list of frame arrays, so keep them in sync
            // by re-reading the view's full grid back into our list.
            frames.set(currentFrameIndex, pixelEditor.getPixels());
        });

        brightnessSlider.addOnChangeListener((slider, value, fromUser) ->
                pixelEditor.setPaintBrightness((int) value));

        resolutionSlider.addOnChangeListener((slider, value, fromUser) -> {
            if (!fromUser) return;
            int newRes = (int) value;
            resizeAllFrames(newRes);
        });

        eraseToggleBtn.setOnClickListener(v -> {
            eraseMode = !eraseMode;
            pixelEditor.setEraseMode(eraseMode);
            eraseToggleBtn.setText(eraseMode ? "Erase Mode: ON" : "Erase Mode");
        });

        findViewById(R.id.clearFrameBtn).setOnClickListener(v -> {
            pixelEditor.clearAll();
            frames.set(currentFrameIndex, pixelEditor.getPixels());
        });

        findViewById(R.id.addFrameBtn).setOnClickListener(v -> {
            commitCurrentFrame();
            frames.add(currentFrameIndex + 1, new int[currentResolution * currentResolution]);
            currentFrameIndex++;
            showFrame(currentFrameIndex);
        });

        findViewById(R.id.duplicateFrameBtn).setOnClickListener(v -> {
            commitCurrentFrame();
            frames.add(currentFrameIndex + 1, frames.get(currentFrameIndex).clone());
            currentFrameIndex++;
            showFrame(currentFrameIndex);
        });

        findViewById(R.id.deleteFrameBtn).setOnClickListener(v -> {
            if (frames.size() <= 1) {
                Toast.makeText(this, "An animation needs at least one frame", Toast.LENGTH_SHORT).show();
                return;
            }
            frames.remove(currentFrameIndex);
            if (currentFrameIndex >= frames.size()) currentFrameIndex = frames.size() - 1;
            showFrame(currentFrameIndex);
        });

        findViewById(R.id.prevFrameBtn).setOnClickListener(v -> {
            commitCurrentFrame();
            currentFrameIndex = (currentFrameIndex - 1 + frames.size()) % frames.size();
            showFrame(currentFrameIndex);
        });

        findViewById(R.id.nextFrameBtn).setOnClickListener(v -> {
            commitCurrentFrame();
            currentFrameIndex = (currentFrameIndex + 1) % frames.size();
            showFrame(currentFrameIndex);
        });

        previewPlaySwitch.setOnCheckedChangeListener((btn, checked) -> {
            if (checked) {
                commitCurrentFrame();
                previewFrame = currentFrameIndex;
                previewHandler.post(previewRunnable);
            } else {
                previewHandler.removeCallbacks(previewRunnable);
                showFrame(currentFrameIndex);
            }
        });

        findViewById(R.id.saveAnimationBtn).setOnClickListener(v -> saveAnimation());

        updateFrameCounter();
    }

    private void loadExisting(String id) {
        CustomAnimation anim = CustomAnimationManager.getInstance(this).getAnimation(id);
        if (anim == null) return;

        nameInput.setText(anim.getName());
        currentResolution = anim.getGridSize() > 0 ? anim.getGridSize() : 13;
        resolutionSlider.setValue(clampSlider(resolutionSlider, currentResolution));
        fpsSlider.setValue(clampSlider(fpsSlider, anim.getDefaultFps()));
        prerenderSwitch.setChecked(anim.isPrerender());

        frames.clear();
        for (CustomAnimationFrame f : anim.getFrames()) {
            if (f.hasPixelData()) {
                frames.add(f.getPixels().clone());
            } else {
                // Legacy vector-command frame being opened in the pixel
                // editor: render it once to a bitmap at the current
                // resolution and sample brightness, so old animations are
                // still editable here rather than silently discarded.
                frames.add(rasterizeLegacyFrame(f, currentResolution));
            }
        }
        if (frames.isEmpty()) frames.add(new int[currentResolution * currentResolution]);
    }

    private int[] rasterizeLegacyFrame(CustomAnimationFrame frame, int resolution) {
        // Render through the existing command renderer at native 13x13,
        // then nearest-sample into the requested resolution.
        AnimationGenerator gen = new AnimationGenerator();
        CustomAnimation temp = new CustomAnimation("temp", 1, java.util.Collections.singletonList(frame));
        android.graphics.Bitmap bmp = gen.renderCustom(temp, 0);
        int[] out = new int[resolution * resolution];
        for (int x = 0; x < resolution; x++) {
            for (int y = 0; y < resolution; y++) {
                int sx = Math.min(12, x * 13 / resolution);
                int sy = Math.min(12, y * 13 / resolution);
                int color = bmp.getPixel(sx, sy);
                int brightness = (android.graphics.Color.red(color) + android.graphics.Color.green(color) + android.graphics.Color.blue(color)) / 3;
                out[y * resolution + x] = brightness;
            }
        }
        return out;
    }

    private float clampSlider(Slider slider, float value) {
        return Math.max(slider.getValueFrom(), Math.min(slider.getValueTo(), value));
    }

    private void resizeAllFrames(int newResolution) {
        commitCurrentFrame();
        List<int[]> resized = new ArrayList<>();
        for (int[] frame : frames) {
            int[] newFrame = new int[newResolution * newResolution];
            for (int x = 0; x < newResolution; x++) {
                for (int y = 0; y < newResolution; y++) {
                    int sx = Math.min(currentResolution - 1, x * currentResolution / newResolution);
                    int sy = Math.min(currentResolution - 1, y * currentResolution / newResolution);
                    newFrame[y * newResolution + x] = frame[sy * currentResolution + sx];
                }
            }
            resized.add(newFrame);
        }
        frames.clear();
        frames.addAll(resized);
        currentResolution = newResolution;
        pixelEditor.setGridSize(currentResolution);
        showFrame(currentFrameIndex);
    }

    private void commitCurrentFrame() {
        frames.set(currentFrameIndex, pixelEditor.getPixels());
    }

    private void showFrame(int index) {
        pixelEditor.loadPixels(frames.get(index), currentResolution);
        updateFrameCounter();
    }

    private void updateFrameCounter() {
        frameCounterText.setText("Frame " + (currentFrameIndex + 1) + " / " + frames.size());
    }

    private void saveAnimation() {
        commitCurrentFrame();
        String name = nameInput.getText() != null ? nameInput.getText().toString().trim() : "";
        if (name.isEmpty()) {
            Toast.makeText(this, "Please enter a name", Toast.LENGTH_SHORT).show();
            return;
        }

        List<CustomAnimationFrame> animFrames = new ArrayList<>();
        for (int[] pixels : frames) {
            animFrames.add(new CustomAnimationFrame(pixels, currentResolution));
        }

        CustomAnimation anim;
        CustomAnimationManager manager = CustomAnimationManager.getInstance(this);
        if (editingAnimationId != null) {
            CustomAnimation existing = manager.getAnimation(editingAnimationId);
            anim = existing != null ? existing : new CustomAnimation(name, animFrames.size(), animFrames);
        } else {
            anim = new CustomAnimation(name, animFrames.size(), animFrames);
        }
        anim.setName(name);
        anim.setFrames(animFrames);
        anim.setGridSize(currentResolution);
        anim.setDefaultFps((int) fpsSlider.getValue());
        anim.setPrerender(prerenderSwitch.isChecked());

        manager.addAnimation(anim);
        Toast.makeText(this, "Saved: " + name, Toast.LENGTH_SHORT).show();
        setResult(RESULT_OK);
        finish();
    }

    @Override
    protected void onPause() {
        super.onPause();
        previewHandler.removeCallbacks(previewRunnable);
    }
}
