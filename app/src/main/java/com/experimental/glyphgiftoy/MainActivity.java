package com.experimental.glyphgiftoy;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;

import com.experimental.glyphgiftoy.data.AppSettings;
import com.experimental.glyphgiftoy.data.CustomAnimationManager;
import com.experimental.glyphgiftoy.data.RuleManager;
import com.experimental.glyphgiftoy.models.CustomAnimation;
import com.experimental.glyphgiftoy.ui.AddRuleActivity;
import com.experimental.glyphgiftoy.ui.CreateAnimationActivity;
import com.experimental.glyphgiftoy.ui.PixelMatrixView;
import com.experimental.glyphgiftoy.ui.RuleAdapter;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;
import com.google.android.material.textfield.TextInputEditText;
import com.google.gson.Gson;

public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        TabLayout tabLayout = findViewById(R.id.tabLayout);
        ViewPager2 viewPager = findViewById(R.id.viewPager);

        viewPager.setAdapter(new FragmentStateAdapter(this) {
            @NonNull
            @Override
            public Fragment createFragment(int position) {
                switch (position) {
                    case 0: return new LiveViewFragment();
                    case 1: return new ModulesFragment();
                    case 2: return new CreateTabFragment();
                    default: return new RulesFragment();
                }
            }

            @Override
            public int getItemCount() {
                return 4;
            }
        });

        new TabLayoutMediator(tabLayout, viewPager, (tab, position) -> {
            switch (position) {
                case 0: tab.setText("LIVE VIEW"); break;
                case 1: tab.setText("MODULES"); break;
                case 2: tab.setText("CREATE"); break;
                case 3: tab.setText("GLYPH RULES"); break;
            }
        }).attach();
    }

    // =====================================================================
    // MODULES TAB - music sync (oscilloscope, spectrum, beat-reactive modes), fluid simulation, timer
    // =====================================================================

    public static class ModulesFragment extends Fragment {
        private MaterialSwitch musicSyncSwitch;
        private ChipGroup musicAnimChipGroup;
        private View musicAdvancedSettings;
        private TextView musicAdvancedToggle;
        private com.google.android.material.slider.Slider musicSensitivitySlider;
        private com.google.android.material.slider.Slider musicSmoothingSlider;
        private com.google.android.material.slider.Slider musicDataPointsSlider;
        private TextInputEditText timerMinInput;
        private TextInputEditText timerSecInput;
        private Button timerActionBtn;
        private ActivityResultLauncher<String> audioPermissionLauncher;

        private MaterialSwitch fluidSyncSwitch;
        private com.google.android.material.slider.Slider fluidResolutionSlider;
        private com.google.android.material.slider.Slider fluidSpeedSlider;
        private com.google.android.material.slider.Slider fluidFpsSlider;

        private ViewGroup customVizMappingList;
        private TextView customVizEmptyText;
        private ChipGroup customVizSpeedChipGroup;
        private String selectedMappingId = null;

        @Nullable
        @Override
        public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
            View v = inflater.inflate(R.layout.fragment_modules, container, false);

            setupRendererToggle(v);

            musicSyncSwitch = v.findViewById(R.id.musicSyncSwitch);
            musicAnimChipGroup = v.findViewById(R.id.musicAnimChipGroup);
            musicAdvancedSettings = v.findViewById(R.id.musicAdvancedSettings);
            musicAdvancedToggle = v.findViewById(R.id.musicAdvancedToggle);
            musicSensitivitySlider = v.findViewById(R.id.musicSensitivitySlider);
            musicSmoothingSlider = v.findViewById(R.id.musicSmoothingSlider);
            musicDataPointsSlider = v.findViewById(R.id.musicDataPointsSlider);
            timerMinInput = v.findViewById(R.id.timerMinInput);
            timerSecInput = v.findViewById(R.id.timerSecInput);
            timerActionBtn = v.findViewById(R.id.timerActionBtn);

            fluidSyncSwitch = v.findViewById(R.id.fluidSyncSwitch);
            fluidResolutionSlider = v.findViewById(R.id.fluidResolutionSlider);
            fluidSpeedSlider = v.findViewById(R.id.fluidSpeedSlider);
            fluidFpsSlider = v.findViewById(R.id.fluidFpsSlider);

            customVizMappingList = v.findViewById(R.id.customVizMappingList);
            customVizEmptyText = v.findViewById(R.id.customVizEmptyText);
            customVizSpeedChipGroup = v.findViewById(R.id.customVizSpeedChipGroup);

            audioPermissionLauncher = registerForActivityResult(
                    new ActivityResultContracts.RequestPermission(),
                    granted -> {
                        if (granted) {
                            toggleMusicSync(true);
                        } else {
                            musicSyncSwitch.setChecked(false);
                            Toast.makeText(getContext(), "Audio permission required for Music Sync", Toast.LENGTH_SHORT).show();
                        }
                    }
            );

            musicSyncSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isChecked) {
                    if (fluidSyncSwitch.isChecked()) fluidSyncSwitch.setChecked(false);
                    if (GifGlyphToyService.currentMode == GifGlyphToyService.MODE_CUSTOM_MUSIC_VIZ) {
                        stopCustomViz();
                        refreshCustomVizList(LayoutInflater.from(getContext()));
                    }
                    if (ContextCompat.checkSelfPermission(getContext(), Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                        audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO);
                    } else {
                        toggleMusicSync(true);
                    }
                } else {
                    toggleMusicSync(false);
                }
            });

            musicAnimChipGroup.setOnCheckedChangeListener((group, checkedId) -> {
                if (checkedId != View.NO_ID) {
                    int index = AnimationGenerator.MUSIC_MODE_OSCILLOSCOPE;
                    if (checkedId == R.id.chipOscilloscope) index = AnimationGenerator.MUSIC_MODE_OSCILLOSCOPE;
                    else if (checkedId == R.id.chipBars) index = AnimationGenerator.MUSIC_MODE_BARS;
                    else if (checkedId == R.id.chipRipple) index = AnimationGenerator.MUSIC_MODE_RIPPLE;

                    GifGlyphToyService.musicSyncAnimationIndex = index;
                    if (musicSyncSwitch.isChecked()) {
                        toggleMusicSync(true);
                    }
                }
            });

            musicAdvancedToggle.setOnClickListener(view -> {
                if (musicAdvancedSettings.getVisibility() == View.VISIBLE) {
                    musicAdvancedSettings.setVisibility(View.GONE);
                    musicAdvancedToggle.setText("Advanced Settings ▼");
                } else {
                    musicAdvancedSettings.setVisibility(View.VISIBLE);
                    musicAdvancedToggle.setText("Advanced Settings ▲");
                }
            });

            musicSensitivitySlider.addOnChangeListener((slider, value, fromUser) -> {
                GifGlyphToyService.musicSyncSensitivity = value;
                if (musicSyncSwitch.isChecked()) {
                    toggleMusicSync(true);
                }
            });

            musicSmoothingSlider.addOnChangeListener((slider, value, fromUser) -> {
                GifGlyphToyService.musicSyncSmoothing = value;
                if (musicSyncSwitch.isChecked()) {
                    toggleMusicSync(true);
                }
            });

            musicDataPointsSlider.addOnChangeListener((slider, value, fromUser) -> {
                GifGlyphToyService.musicDataPoints = (int) value;
                if (musicSyncSwitch.isChecked()) {
                    toggleMusicSync(true);
                }
            });

            fluidSyncSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isChecked) {
                    if (musicSyncSwitch.isChecked()) musicSyncSwitch.setChecked(false);
                    if (GifGlyphToyService.currentMode == GifGlyphToyService.MODE_CUSTOM_MUSIC_VIZ) {
                        stopCustomViz();
                        refreshCustomVizList(LayoutInflater.from(getContext()));
                    }
                    toggleFluidSim(true);
                } else {
                    toggleFluidSim(false);
                }
            });

            fluidResolutionSlider.addOnChangeListener((slider, value, fromUser) -> {
                AppSettings settings = AppSettings.getInstance(getContext());
                settings.fluidGridSize = (int) value;
                settings.save();
                if (fluidSyncSwitch.isChecked()) toggleFluidSim(true);
            });

            fluidSpeedSlider.addOnChangeListener((slider, value, fromUser) -> {
                AppSettings settings = AppSettings.getInstance(getContext());
                settings.fluidSpeed = value;
                settings.save();
                if (fluidSyncSwitch.isChecked()) toggleFluidSim(true);
            });

            fluidFpsSlider.addOnChangeListener((slider, value, fromUser) -> {
                AppSettings settings = AppSettings.getInstance(getContext());
                settings.fluidFps = (int) value;
                settings.save();
                if (fluidSyncSwitch.isChecked()) toggleFluidSim(true);
            });

            timerActionBtn.setOnClickListener(view -> {
                if (GifGlyphToyService.timerRunning) {
                    stopTimer();
                } else {
                    startTimer();
                }
            });

            customVizSpeedChipGroup.setOnCheckedChangeListener((group, checkedId) -> {
                if (checkedId == View.NO_ID) return;
                boolean fast = checkedId == R.id.chipVizSpeedFast;
                GifGlyphToyService.customVizFastCapture = fast;
                if (GifGlyphToyService.currentMode == GifGlyphToyService.MODE_CUSTOM_MUSIC_VIZ) {
                    playSelectedMapping();
                }
            });

            refreshCustomVizList(inflater);

            return v;
        }

        /**
         * Wires up the SDK/RAW renderer toggle. This only flips a value in
         * AppSettings (a singleton), which GifGlyphToyService reads fresh
         * on every frame — no service restart needed for it to take effect.
         */
        private void setupRendererToggle(View v) {
            com.google.android.material.button.MaterialButtonToggleGroup group =
                    v.findViewById(R.id.rendererToggleGroup);
            View sdkButton = v.findViewById(R.id.rendererSdkButton);
            View rawButton = v.findViewById(R.id.rendererRawButton);
            TextView explainer = v.findViewById(R.id.rendererExplainerText);
            if (group == null || getContext() == null) return;

            AppSettings settings = AppSettings.getInstance(getContext());

            Runnable updateExplainer = () -> explainer.setText(
                    settings.rendererMode == AppSettings.RENDERER_SDK
                            ? R.string.renderer_explainer_sdk
                            : R.string.renderer_explainer_raw
            );

            // Reflect the saved setting without firing the listener.
            group.check(settings.rendererMode == AppSettings.RENDERER_SDK
                    ? sdkButton.getId() : rawButton.getId());
            updateExplainer.run();

            group.addOnButtonCheckedListener((grp, checkedId, isChecked) -> {
                if (!isChecked) return;
                int newMode = (checkedId == sdkButton.getId())
                        ? AppSettings.RENDERER_SDK : AppSettings.RENDERER_RAW;
                if (newMode == settings.rendererMode) return; // programmatic re-check, not a real switch
                settings.rendererMode = newMode;
                settings.save();
                updateExplainer.run();
                restartToyForRendererSwitch();
            });

            com.google.android.material.button.MaterialButtonToggleGroup downsampleGroup =
                    v.findViewById(R.id.downsampleToggleGroup);
            View thresholdButton = v.findViewById(R.id.downsampleThresholdButton);
            View boxButton = v.findViewById(R.id.downsampleBoxButton);
            if (downsampleGroup != null) {
                downsampleGroup.check(settings.pixelDownsampleMode == AppSettings.DOWNSAMPLE_BOX
                        ? boxButton.getId() : thresholdButton.getId());
                downsampleGroup.addOnButtonCheckedListener((grp2, checkedId2, isChecked2) -> {
                    if (!isChecked2) return;
                    settings.pixelDownsampleMode = (checkedId2 == boxButton.getId())
                            ? AppSettings.DOWNSAMPLE_BOX : AppSettings.DOWNSAMPLE_THRESHOLD;
                    settings.save();
                });
            }
        }

        /**
         * Fully restarts the background toy service after a renderer
         * switch: stops it (same as the Stop button — clears the matrix
         * and tears the service down via onDestroy, releasing/uninitializing
         * GlyphMatrixManager), waits briefly for that teardown to actually
         * finish (ACTION_STOP triggers stopSelf(), which is asynchronous —
         * starting a new instance immediately risks racing the old one's
         * onDestroy()), then starts it fresh (same as the Start button).
         *
         * This mirrors exactly what tapping Stop then Start does manually,
         * automated so switching SDK/RAW doesn't require doing that by hand
         * every time — the two renderers use different SDK send calls on
         * the same underlying GlyphMatrixManager, so a clean restart is the
         * reliable way to switch between them.
         */
        private void restartToyForRendererSwitch() {
            if (getContext() == null) return;
            Context appContext = getContext().getApplicationContext();

            Intent stopIntent = new Intent(appContext, GifGlyphToyService.class);
            stopIntent.setAction(GifGlyphToyService.ACTION_STOP);
            appContext.startService(stopIntent);

            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                Intent startIntent = new Intent(appContext, GifGlyphToyService.class);
                appContext.startForegroundService(startIntent);
            }, 400);
        }

        private void toggleMusicSync(boolean enable) {
            Intent i = new Intent(getContext(), GifGlyphToyService.class);
            i.setAction(GifGlyphToyService.ACTION_SET_MODE);
            i.putExtra(GifGlyphToyService.EXTRA_MODE, enable ? GifGlyphToyService.MODE_MUSIC_SYNC : GifGlyphToyService.MODE_ANIMATION);
            i.putExtra(GifGlyphToyService.EXTRA_MUSIC_ANIM_INDEX, GifGlyphToyService.musicSyncAnimationIndex);
            i.putExtra(GifGlyphToyService.EXTRA_MUSIC_SENSITIVITY, GifGlyphToyService.musicSyncSensitivity);
            i.putExtra(GifGlyphToyService.EXTRA_MUSIC_SMOOTHING, GifGlyphToyService.musicSyncSmoothing);
            i.putExtra(GifGlyphToyService.EXTRA_MUSIC_DATA_POINTS, GifGlyphToyService.musicDataPoints);
            getContext().startService(i);
        }

        private void toggleFluidSim(boolean enable) {
            Intent i = new Intent(getContext(), GifGlyphToyService.class);
            i.setAction(GifGlyphToyService.ACTION_SET_MODE);
            i.putExtra(GifGlyphToyService.EXTRA_MODE, enable ? GifGlyphToyService.MODE_FLUID : GifGlyphToyService.MODE_ANIMATION);
            getContext().startService(i);
            if (enable) {
                getContext().startForegroundService(new Intent(getContext(), GifGlyphToyService.class));
            }
        }

        private void refreshCustomVizList(LayoutInflater inflater) {
            customVizMappingList.removeAllViews();
            List<com.experimental.glyphgiftoy.models.MusicVisualizationMapping> mappings =
                    com.experimental.glyphgiftoy.data.MusicVisualizationManager.getInstance(getContext()).getMappings();

            customVizEmptyText.setVisibility(mappings.isEmpty() ? View.VISIBLE : View.GONE);

            for (com.experimental.glyphgiftoy.models.MusicVisualizationMapping mapping : mappings) {
                View itemView = inflater.inflate(R.layout.item_animation, customVizMappingList, false);
                TextView nameText = itemView.findViewById(R.id.animNameText);
                RadioButton rb = itemView.findViewById(R.id.animRadioButton);
                View hideBtn = itemView.findViewById(R.id.animHideButton);
                View deleteBtn = itemView.findViewById(R.id.animDeleteButton);
                hideBtn.setVisibility(View.GONE); // no hide concept for mappings, just delete
                deleteBtn.setVisibility(View.VISIBLE);

                int layerCount = mapping.getLayers() != null ? mapping.getLayers().size() : 0;
                nameText.setText(mapping.getName() + " (" + layerCount + " layer" + (layerCount == 1 ? "" : "s") + ")");
                rb.setChecked(mapping.getId().equals(selectedMappingId)
                        && GifGlyphToyService.currentMode == GifGlyphToyService.MODE_CUSTOM_MUSIC_VIZ);

                itemView.setOnClickListener(view -> {
                    selectedMappingId = mapping.getId();
                    if (musicSyncSwitch.isChecked()) musicSyncSwitch.setChecked(false);
                    if (fluidSyncSwitch.isChecked()) fluidSyncSwitch.setChecked(false);
                    playSelectedMapping();
                    refreshCustomVizList(inflater);
                });

                deleteBtn.setOnClickListener(view -> {
                    new MaterialAlertDialogBuilder(getContext())
                            .setTitle("Delete Visualization")
                            .setMessage("Are you sure you want to delete '" + mapping.getName() + "'?")
                            .setPositiveButton("Delete", (dialog, which) -> {
                                if (mapping.getId().equals(selectedMappingId)) {
                                    stopCustomViz();
                                    selectedMappingId = null;
                                }
                                com.experimental.glyphgiftoy.data.MusicVisualizationManager
                                        .getInstance(getContext()).deleteMapping(mapping.getId());
                                refreshCustomVizList(inflater);
                            })
                            .setNegativeButton("Cancel", null)
                            .show();
                });

                customVizMappingList.addView(itemView);
            }
        }

        private void playSelectedMapping() {
            if (selectedMappingId == null) return;
            Intent i = new Intent(getContext(), GifGlyphToyService.class);
            i.setAction(GifGlyphToyService.ACTION_SET_MODE);
            i.putExtra(GifGlyphToyService.EXTRA_MODE, GifGlyphToyService.MODE_CUSTOM_MUSIC_VIZ);
            i.putExtra(GifGlyphToyService.EXTRA_CUSTOM_VIZ_MAPPING_ID, selectedMappingId);
            i.putExtra(GifGlyphToyService.EXTRA_CUSTOM_VIZ_FAST_CAPTURE, GifGlyphToyService.customVizFastCapture);
            getContext().startService(i);
            getContext().startForegroundService(new Intent(getContext(), GifGlyphToyService.class));
        }

        private void stopCustomViz() {
            Intent i = new Intent(getContext(), GifGlyphToyService.class);
            i.setAction(GifGlyphToyService.ACTION_SET_MODE);
            i.putExtra(GifGlyphToyService.EXTRA_MODE, GifGlyphToyService.MODE_ANIMATION);
            getContext().startService(i);
        }

        private void startTimer() {
            String minStr = timerMinInput.getText().toString();
            String secStr = timerSecInput.getText().toString();
            int mins = minStr.isEmpty() ? 0 : Integer.parseInt(minStr);
            int secs = secStr.isEmpty() ? 0 : Integer.parseInt(secStr);
            int totalSecs = mins * 60 + secs;

            if (totalSecs <= 0) {
                Toast.makeText(getContext(), "Please set a duration", Toast.LENGTH_SHORT).show();
                return;
            }

            Intent i = new Intent(getContext(), GifGlyphToyService.class);
            i.setAction(GifGlyphToyService.ACTION_SET_MODE);
            i.putExtra(GifGlyphToyService.EXTRA_MODE, GifGlyphToyService.MODE_TIMER);
            i.putExtra(GifGlyphToyService.EXTRA_DURATION_SEC, totalSecs);
            getContext().startService(i);

            updateTimerUI(true);
        }

        private void stopTimer() {
            Intent i = new Intent(getContext(), GifGlyphToyService.class);
            i.setAction(GifGlyphToyService.ACTION_SET_MODE);
            i.putExtra(GifGlyphToyService.EXTRA_MODE, GifGlyphToyService.MODE_ANIMATION);
            getContext().startService(i);

            updateTimerUI(false);
        }

        private void updateTimerUI(boolean running) {
            timerActionBtn.setText(running ? R.string.stop_timer : R.string.start_timer);
            timerMinInput.setEnabled(!running);
            timerSecInput.setEnabled(!running);
        }

        @Override
        public void onResume() {
            super.onResume();
            // setChecked() fires the switch's OnCheckedChangeListener even
            // when called programmatically, so setting it unconditionally
            // here re-sent a mode-change intent to the service on every
            // fragment recreation (e.g. screen rotation) or even a plain
            // tab revisit - tearing down and rebuilding the Visualizer each
            // time, which is what caused music sync to freeze on rotation.
            // Only touch the switch (and therefore only fire its listener)
            // when its state genuinely doesn't match the service already.
            boolean shouldBeMusicSync = GifGlyphToyService.currentMode == GifGlyphToyService.MODE_MUSIC_SYNC;
            if (musicSyncSwitch.isChecked() != shouldBeMusicSync) {
                musicSyncSwitch.setChecked(shouldBeMusicSync);
            }
            boolean shouldBeFluid = GifGlyphToyService.currentMode == GifGlyphToyService.MODE_FLUID;
            if (fluidSyncSwitch.isChecked() != shouldBeFluid) {
                fluidSyncSwitch.setChecked(shouldBeFluid);
            }

            int index = GifGlyphToyService.musicSyncAnimationIndex;
            int expectedChipId = R.id.chipOscilloscope;
            if (index == AnimationGenerator.MUSIC_MODE_OSCILLOSCOPE) expectedChipId = R.id.chipOscilloscope;
            else if (index == AnimationGenerator.MUSIC_MODE_BARS) expectedChipId = R.id.chipBars;
            else if (index == AnimationGenerator.MUSIC_MODE_RIPPLE) expectedChipId = R.id.chipRipple;
            if (musicAnimChipGroup.getCheckedChipId() != expectedChipId) {
                musicAnimChipGroup.check(expectedChipId);
            }

            musicSensitivitySlider.setValue(GifGlyphToyService.musicSyncSensitivity);
            musicSmoothingSlider.setValue(clamp(musicSmoothingSlider, GifGlyphToyService.musicSyncSmoothing));
            musicDataPointsSlider.setValue(clamp(musicDataPointsSlider, GifGlyphToyService.musicDataPoints));

            AppSettings settings = AppSettings.getInstance(getContext());
            fluidResolutionSlider.setValue(clamp(fluidResolutionSlider, settings.fluidGridSize));
            fluidSpeedSlider.setValue(clamp(fluidSpeedSlider, settings.fluidSpeed));
            fluidFpsSlider.setValue(clamp(fluidFpsSlider, settings.fluidFps));

            int expectedSpeedChipId = GifGlyphToyService.customVizFastCapture ? R.id.chipVizSpeedFast : R.id.chipVizSpeedSlow;
            if (customVizSpeedChipGroup.getCheckedChipId() != expectedSpeedChipId) {
                customVizSpeedChipGroup.check(expectedSpeedChipId);
            }
            if (GifGlyphToyService.currentMode == GifGlyphToyService.MODE_CUSTOM_MUSIC_VIZ) {
                selectedMappingId = GifGlyphToyService.activeMusicVisualizationMappingId;
            }
            refreshCustomVizList(LayoutInflater.from(getContext()));

            updateTimerUI(GifGlyphToyService.timerRunning);
        }

        private float clamp(com.google.android.material.slider.Slider slider, float value) {
            return Math.max(slider.getValueFrom(), Math.min(slider.getValueTo(), value));
        }
    }

    // =====================================================================
    // CREATE TAB - launches the pixel editor activity; kept as a thin
    // fragment (rather than folding the editor inline) so the editor gets
    // full-screen space and its own toolbar/back navigation.
    // =====================================================================

    public static class CreateTabFragment extends Fragment {
        private ActivityResultLauncher<Intent> createLauncher;
        private ActivityResultLauncher<Intent> musicVizLauncher;

        @Nullable
        @Override
        public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
            View v = inflater.inflate(R.layout.fragment_create, container, false);

            createLauncher = registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> refreshList(inflater, v)
            );
            musicVizLauncher = registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> refreshMusicVizList(inflater, v)
            );

            v.findViewById(R.id.newAnimationBtn).setOnClickListener(view ->
                    createLauncher.launch(new Intent(getContext(), CreateAnimationActivity.class)));
            v.findViewById(R.id.newMusicVizBtn).setOnClickListener(view ->
                    musicVizLauncher.launch(new Intent(getContext(), com.experimental.glyphgiftoy.ui.MusicVizEditorActivity.class)));

            refreshList(inflater, v);
            refreshMusicVizList(inflater, v);
            return v;
        }

        @Override
        public void onResume() {
            super.onResume();
            View v = getView();
            if (v != null) {
                refreshList(LayoutInflater.from(getContext()), v);
                refreshMusicVizList(LayoutInflater.from(getContext()), v);
            }
        }

        private void refreshList(LayoutInflater inflater, View root) {
            ViewGroup container = root.findViewById(R.id.createdAnimList);
            container.removeAllViews();

            List<CustomAnimation> customAnims = CustomAnimationManager.getInstance(getContext()).getAnimations();
            TextView emptyText = root.findViewById(R.id.emptyStateText);
            emptyText.setVisibility(customAnims.isEmpty() ? View.VISIBLE : View.GONE);

            for (CustomAnimation anim : customAnims) {
                View itemView = inflater.inflate(R.layout.item_animation, container, false);
                TextView nameText = itemView.findViewById(R.id.animNameText);
                RadioButton rb = itemView.findViewById(R.id.animRadioButton);
                rb.setVisibility(View.GONE);
                nameText.setText(anim.getName() + " (" + anim.getFrameCount() + " frames, " + anim.getGridSize() + "x" + anim.getGridSize() + ")");

                View hideBtn = itemView.findViewById(R.id.animHideButton);
                View deleteBtn = itemView.findViewById(R.id.animDeleteButton);
                hideBtn.setVisibility(View.VISIBLE);
                deleteBtn.setVisibility(View.VISIBLE);

                itemView.setOnClickListener(view -> {
                    Intent i = new Intent(getContext(), CreateAnimationActivity.class);
                    i.putExtra(CreateAnimationActivity.EXTRA_EDIT_ANIMATION_ID, anim.getId());
                    createLauncher.launch(i);
                });

                hideBtn.setOnClickListener(view -> {
                    CustomAnimationManager.getInstance(getContext()).setHidden(anim.getId(), !anim.isHidden());
                    refreshList(inflater, root);
                });

                deleteBtn.setOnClickListener(view -> {
                    new MaterialAlertDialogBuilder(getContext())
                            .setTitle("Delete Animation")
                            .setMessage("Are you sure you want to delete '" + anim.getName() + "'?")
                            .setPositiveButton("Delete", (dialog, which) -> {
                                CustomAnimationManager.getInstance(getContext()).deleteAnimation(anim.getId());
                                if (GifGlyphToyService.activeCustomAnimation != null
                                        && anim.getId().equals(GifGlyphToyService.activeCustomAnimation.getId())) {
                                    GifGlyphToyService.activeCustomAnimation = null;
                                    GifGlyphToyService.selectedAnimation = 0;
                                }
                                refreshList(inflater, root);
                            })
                            .setNegativeButton("Cancel", null)
                            .show();
                });

                container.addView(itemView);
            }
        }

        private void refreshMusicVizList(LayoutInflater inflater, View root) {
            ViewGroup container = root.findViewById(R.id.createdMusicVizList);
            container.removeAllViews();

            List<com.experimental.glyphgiftoy.models.MusicVisualizationMapping> mappings =
                    com.experimental.glyphgiftoy.data.MusicVisualizationManager.getInstance(getContext()).getMappings();
            TextView emptyText = root.findViewById(R.id.emptyStateMusicVizText);
            emptyText.setVisibility(mappings.isEmpty() ? View.VISIBLE : View.GONE);

            for (com.experimental.glyphgiftoy.models.MusicVisualizationMapping mapping : mappings) {
                View itemView = inflater.inflate(R.layout.item_animation, container, false);
                TextView nameText = itemView.findViewById(R.id.animNameText);
                RadioButton rb = itemView.findViewById(R.id.animRadioButton);
                rb.setVisibility(View.GONE);
                int layerCount = mapping.getLayers() != null ? mapping.getLayers().size() : 0;
                nameText.setText(mapping.getName() + " (" + layerCount + " layer" + (layerCount == 1 ? "" : "s") + ")");

                View hideBtn = itemView.findViewById(R.id.animHideButton);
                View deleteBtn = itemView.findViewById(R.id.animDeleteButton);
                hideBtn.setVisibility(View.GONE); // no hide concept for mappings
                deleteBtn.setVisibility(View.VISIBLE);

                itemView.setOnClickListener(view -> {
                    Intent i = new Intent(getContext(), com.experimental.glyphgiftoy.ui.MusicVizEditorActivity.class);
                    i.putExtra(com.experimental.glyphgiftoy.ui.MusicVizEditorActivity.EXTRA_EDIT_MAPPING_ID, mapping.getId());
                    musicVizLauncher.launch(i);
                });

                deleteBtn.setOnClickListener(view -> {
                    new MaterialAlertDialogBuilder(getContext())
                            .setTitle("Delete Visualization")
                            .setMessage("Are you sure you want to delete '" + mapping.getName() + "'?")
                            .setPositiveButton("Delete", (dialog, which) -> {
                                if (mapping.getId().equals(GifGlyphToyService.activeMusicVisualizationMappingId)
                                        && GifGlyphToyService.currentMode == GifGlyphToyService.MODE_CUSTOM_MUSIC_VIZ) {
                                    Intent stopIntent = new Intent(getContext(), GifGlyphToyService.class);
                                    stopIntent.setAction(GifGlyphToyService.ACTION_SET_MODE);
                                    stopIntent.putExtra(GifGlyphToyService.EXTRA_MODE, GifGlyphToyService.MODE_ANIMATION);
                                    getContext().startService(stopIntent);
                                }
                                com.experimental.glyphgiftoy.data.MusicVisualizationManager
                                        .getInstance(getContext()).deleteMapping(mapping.getId());
                                refreshMusicVizList(inflater, root);
                            })
                            .setNegativeButton("Cancel", null)
                            .show();
                });

                container.addView(itemView);
            }
        }
    }

    // =====================================================================
    // LIVE VIEW TAB - built-in + custom animation picker and live preview
    // =====================================================================

    public static class LiveViewFragment extends Fragment {
        private PixelMatrixView pixelMatrixView;
        private AnimationGenerator animGen = new AnimationGenerator();
        private Handler handler = new Handler(Looper.getMainLooper());
        private int tick = 0;
        private boolean isResumed = false;
        private List<RadioButton> radioButtons = new ArrayList<>();
        private ViewGroup animListContainer;
        private String selectedCustomId = null;

        private ActivityResultLauncher<String> permissionLauncher;
        private ActivityResultLauncher<String> jsonFilePickerLauncher;

        @Override
        public void onAttach(@NonNull android.content.Context context) {
            super.onAttach(context);
            jsonFilePickerLauncher = registerForActivityResult(
                    new ActivityResultContracts.GetContent(),
                    uri -> {
                        if (uri != null) {
                            try {
                                InputStream inputStream = context.getContentResolver().openInputStream(uri);
                                BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream));
                                StringBuilder stringBuilder = new StringBuilder();
                                String line;
                                while ((line = reader.readLine()) != null) {
                                    stringBuilder.append(line);
                                }
                                inputStream.close();
                                String json = stringBuilder.toString();

                                // Two possible shapes: this app's own
                                // CustomAnimation export, or a Glyph Museum
                                // design ({v, frames:[{d,p}], meta}). These
                                // look nothing alike, so detect which one
                                // this is before parsing rather than trying
                                // one and silently getting garbage back.
                                if (com.experimental.glyphgiftoy.data.GlyphMuseumImporter.looksLikeMuseumFormat(json)) {
                                    String guessedName = guessNameFromUri(uri);
                                    com.experimental.glyphgiftoy.data.GlyphMuseumImporter.ImportResult result =
                                            com.experimental.glyphgiftoy.data.GlyphMuseumImporter.importJson(json, guessedName);
                                    if (result != null && result.animation != null) {
                                        String toast = "Imported from Glyph Museum";
                                        if (result.author != null) toast += " · by " + result.author;
                                        Toast.makeText(getContext(), toast, Toast.LENGTH_SHORT).show();
                                        showSaveDialog(result.animation);
                                    } else {
                                        Toast.makeText(getContext(), "Couldn't read that Glyph Museum file", Toast.LENGTH_SHORT).show();
                                    }
                                } else {
                                    CustomAnimation anim = new Gson().fromJson(json, CustomAnimation.class);
                                    if (anim != null) {
                                        showSaveDialog(anim);
                                    } else {
                                        Toast.makeText(getContext(), "Unrecognized file format", Toast.LENGTH_SHORT).show();
                                    }
                                }
                            } catch (Exception e) {
                                Toast.makeText(getContext(), "Error reading file", Toast.LENGTH_SHORT).show();
                            }
                        }
                    }
            );
        }

        /** Best-effort display name derived from the picked file's URI, used as the default when importing. */
        private String guessNameFromUri(android.net.Uri uri) {
            String name = "Imported Animation";
            try {
                String path = uri.getLastPathSegment();
                if (path != null) {
                    String fileName = path.contains("/") ? path.substring(path.lastIndexOf('/') + 1) : path;
                    fileName = fileName.replaceAll("(?i)\\.json$", "").replace('_', ' ').trim();
                    if (!fileName.isEmpty()) name = fileName;
                }
            } catch (Exception ignored) {}
            return name;
        }

        @Nullable
        @Override
        public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
            View v = inflater.inflate(R.layout.fragment_live_view, container, false);
            pixelMatrixView = v.findViewById(R.id.pixelMatrixView);
            animListContainer = v.findViewById(R.id.animList);

            permissionLauncher = registerForActivityResult(
                    new ActivityResultContracts.RequestPermission(),
                    granted -> { if (granted) startGlyph(); }
            );

            v.findViewById(R.id.startBtn).setOnClickListener(view -> requestAndStart());
            v.findViewById(R.id.stopBtn).setOnClickListener(view -> stopGlyph());
            v.findViewById(R.id.importBtn).setOnClickListener(view -> jsonFilePickerLauncher.launch("application/json"));

            refreshAnimationList(inflater);

            return v;
        }

        private void refreshAnimationList(LayoutInflater inflater) {
            animListContainer.removeAllViews();
            radioButtons.clear();

            // Built-in animations
            for (int i = 0; i < AnimationRegistry.NAMES.length; i++) {
                View itemView = inflater.inflate(R.layout.item_animation, animListContainer, false);
                TextView nameText = itemView.findViewById(R.id.animNameText);
                RadioButton rb = itemView.findViewById(R.id.animRadioButton);

                nameText.setText(AnimationRegistry.NAMES[i]);
                radioButtons.add(rb);

                int index = i;
                itemView.setOnClickListener(view -> {
                    GifGlyphToyService.selectedAnimation = index;
                    GifGlyphToyService.activeCustomAnimation = null;
                    selectedCustomId = null;
                    updateRadioButtons(index, null);
                    startGlyph();
                });
                animListContainer.addView(itemView);
            }

            // Custom animations (hidden ones excluded from this picker, but
            // still visible/manageable from the CREATE tab)
            List<CustomAnimation> customAnims = CustomAnimationManager.getInstance(getContext()).getVisibleAnimations();
            if (!customAnims.isEmpty()) {
                View divider = new View(getContext());
                divider.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 2));
                divider.setBackgroundColor(getResources().getColor(R.color.nothing_grey_2, null));
                animListContainer.addView(divider);

                TextView customHeader = new TextView(getContext());
                customHeader.setText("CUSTOM");
                customHeader.setPadding(0, 32, 0, 16);
                customHeader.setTextColor(getResources().getColor(R.color.nothing_grey_4, null));
                customHeader.setTextSize(12);
                customHeader.setLetterSpacing(0.2f);
                animListContainer.addView(customHeader);

                for (CustomAnimation anim : customAnims) {
                    View itemView = inflater.inflate(R.layout.item_animation, animListContainer, false);
                    TextView nameText = itemView.findViewById(R.id.animNameText);
                    RadioButton rb = itemView.findViewById(R.id.animRadioButton);

                    nameText.setText(anim.getName());
                    radioButtons.add(rb);

                    View hideBtn = itemView.findViewById(R.id.animHideButton);
                    View deleteBtn = itemView.findViewById(R.id.animDeleteButton);
                    hideBtn.setVisibility(View.VISIBLE);
                    deleteBtn.setVisibility(View.VISIBLE);

                    itemView.setOnClickListener(view -> {
                        GifGlyphToyService.activeCustomAnimation = anim;
                        GifGlyphToyService.activeCustomAnimationStartMs = System.currentTimeMillis();
                        selectedCustomId = anim.getId();
                        updateRadioButtons(-1, anim.getId());
                        startGlyph();
                    });

                    hideBtn.setOnClickListener(view -> {
                        CustomAnimationManager.getInstance(getContext()).setHidden(anim.getId(), true);
                        if (anim.getId().equals(selectedCustomId)) {
                            GifGlyphToyService.activeCustomAnimation = null;
                            selectedCustomId = null;
                            GifGlyphToyService.selectedAnimation = 0;
                        }
                        refreshAnimationList(inflater);
                    });

                    deleteBtn.setOnClickListener(view -> {
                        new MaterialAlertDialogBuilder(getContext())
                                .setTitle("Delete Animation")
                                .setMessage("Are you sure you want to delete '" + anim.getName() + "'?")
                                .setPositiveButton("Delete", (dialog, which) -> {
                                    CustomAnimationManager.getInstance(getContext()).deleteAnimation(anim.getId());
                                    animGen.invalidateCustomCache(anim.getId());
                                    if (anim.getId().equals(selectedCustomId)) {
                                        GifGlyphToyService.activeCustomAnimation = null;
                                        selectedCustomId = null;
                                        GifGlyphToyService.selectedAnimation = 0;
                                    }
                                    refreshAnimationList(inflater);
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                    });

                    itemView.setOnLongClickListener(view -> {
                        deleteBtn.performClick();
                        return true;
                    });
                    animListContainer.addView(itemView);
                }
            }
            updateRadioButtons(GifGlyphToyService.selectedAnimation, selectedCustomId);
        }

        private void showSaveDialog(CustomAnimation anim) {
            final TextInputEditText input = new TextInputEditText(getContext());
            input.setText(anim.getName());
            input.setHint("Animation Name");

            LinearLayout container = new LinearLayout(getContext());
            container.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            int margin = (int) (16 * getResources().getDisplayMetrics().density);
            lp.setMargins(margin, margin, margin, margin);
            input.setLayoutParams(lp);
            container.addView(input);

            new MaterialAlertDialogBuilder(getContext())
                    .setTitle("Save Custom Animation")
                    .setView(container)
                    .setPositiveButton("Save", (dialog, which) -> {
                        String name = Objects.requireNonNull(input.getText()).toString();
                        if (name.isEmpty()) {
                            Toast.makeText(getContext(), "Name cannot be empty", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        anim.setName(name);
                        CustomAnimationManager.getInstance(getContext()).addAnimation(anim);
                        refreshAnimationList(LayoutInflater.from(getContext()));
                        Toast.makeText(getContext(), "Animation saved: " + name, Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        }

        private void updateRadioButtons(int selectedIndex, String customId) {
            int builtinCount = AnimationRegistry.NAMES.length;
            List<CustomAnimation> customAnims = CustomAnimationManager.getInstance(getContext()).getVisibleAnimations();

            for (int i = 0; i < builtinCount; i++) {
                if (i < radioButtons.size())
                    radioButtons.get(i).setChecked(i == selectedIndex && customId == null);
            }

            for (int i = 0; i < customAnims.size(); i++) {
                int rbIndex = builtinCount + i;
                if (rbIndex < radioButtons.size()) {
                    radioButtons.get(rbIndex).setChecked(customAnims.get(i).getId().equals(customId));
                }
            }
        }

        private Runnable animRunnable = new Runnable() {
            @Override
            public void run() {
                if (!isResumed) return;
                Bitmap frame;
                if (GifGlyphToyService.activeCustomAnimation != null) {
                    long elapsed = System.currentTimeMillis() - GifGlyphToyService.activeCustomAnimationStartMs;
                    frame = animGen.renderCustom(GifGlyphToyService.activeCustomAnimation, elapsed);
                } else {
                    frame = animGen.getFrame(GifGlyphToyService.selectedAnimation, tick++);
                }
                pixelMatrixView.setFrame(frame);
                // Matches the real matrix hardware loop rate (see
                // GifGlyphToyService.startLoop, 30ms ~= 33fps) so the
                // preview looks the same speed as the device.
                handler.postDelayed(this, 30);
            }
        };

        @Override
        public void onResume() {
            super.onResume();
            isResumed = true;
            refreshAnimationList(LayoutInflater.from(getContext()));
            handler.post(animRunnable);
        }

        @Override
        public void onPause() {
            super.onPause();
            isResumed = false;
            handler.removeCallbacks(animRunnable);
        }

        private void requestAndStart() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (ContextCompat.checkSelfPermission(getContext(), Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
                    return;
                }
            }
            startGlyph();
        }

        private void startGlyph() {
            Intent i = new Intent(getContext(), GifGlyphToyService.class);
            getContext().startForegroundService(i);
        }

        private void stopGlyph() {
            Intent i = new Intent(getContext(), GifGlyphToyService.class);
            i.setAction(GifGlyphToyService.ACTION_STOP);
            getContext().startService(i);
        }
    }

    // =====================================================================
    // GLYPH RULES TAB - unchanged from original besides AnimationRegistry
    // usage inside RuleAdapter/AddRuleActivity
    // =====================================================================

    public static class RulesFragment extends Fragment {
        private RuleAdapter adapter;
        private Button permissionBtn;

        @Nullable
        @Override
        public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
            View v = inflater.inflate(R.layout.fragment_rules, container, false);
            RecyclerView rv = v.findViewById(R.id.rulesRecyclerView);
            permissionBtn = v.findViewById(R.id.permissionBtn);

            rv.setLayoutManager(new LinearLayoutManager(getContext()));
            adapter = new RuleAdapter(RuleManager.getInstance(getContext()).getRules(), rule -> {
                RuleManager.getInstance(getContext()).deleteRule(rule.getId());
                refreshRules();
            });
            rv.setAdapter(adapter);

            v.findViewById(R.id.addRuleFab).setOnClickListener(view -> {
                startActivity(new Intent(getContext(), AddRuleActivity.class));
            });

            permissionBtn.setOnClickListener(view -> {
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            });

            return v;
        }

        @Override
        public void onResume() {
            super.onResume();
            refreshRules();
            checkNotificationPermission();
        }

        private void refreshRules() {
            if (adapter != null) {
                adapter.updateRules(RuleManager.getInstance(getContext()).getRules());
            }
        }

        private void checkNotificationPermission() {
            if (getContext() == null) return;
            boolean enabled = NotificationManagerCompat.getEnabledListenerPackages(getContext())
                    .contains(getContext().getPackageName());
            permissionBtn.setVisibility(enabled ? View.GONE : View.VISIBLE);
        }
    }
}
