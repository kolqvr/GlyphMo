package com.experimental.glyphgiftoy.ui;

import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.experimental.glyphgiftoy.R;
import com.experimental.glyphgiftoy.data.MusicVisualizationManager;
import com.experimental.glyphgiftoy.models.MusicVisualizationMapping;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.TextInputEditText;

import java.util.List;

/**
 * Editor for a MusicVisualizationMapping: a flat list of FrequencyLayer
 * entries (not sequential frames - all active layers render together, see
 * AnimationGenerator#renderMusicVisualizationMapping), each with its own
 * Hz reaction range and hand-drawn 13x13 sprite ("sprite" rather than
 * "frame" here since layers stack simultaneously instead of playing in
 * sequence like CustomAnimation's frames do).
 */
public class MusicVizEditorActivity extends AppCompatActivity {

    private TextInputEditText mappingNameInput;
    private android.widget.LinearLayout layerList;
    private MaterialCardView layerEditorCard;
    private TextInputEditText layerLabelInput;
    private TextInputEditText layerMinHzInput;
    private TextInputEditText layerMaxHzInput;
    private Slider layerSensitivitySlider;
    private Slider layerFadeSlider;
    private PixelEditorView layerPixelEditor;
    private Slider layerBrightnessSlider;
    private MaterialButton layerEraseToggleBtn;

    private MusicVisualizationMapping mapping;
    private int editingLayerIndex = -1; // -1 = no layer currently open for editing
    private boolean eraseMode = false;

    public static final String EXTRA_EDIT_MAPPING_ID = "extra_edit_mapping_id";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_music_viz_editor);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        toolbar.setNavigationOnClickListener(v -> {
            commitCurrentLayerEdits();
            finish();
        });

        mappingNameInput = findViewById(R.id.mappingNameInput);
        layerList = findViewById(R.id.layerList);
        layerEditorCard = findViewById(R.id.layerEditorCard);
        layerLabelInput = findViewById(R.id.layerLabelInput);
        layerMinHzInput = findViewById(R.id.layerMinHzInput);
        layerMaxHzInput = findViewById(R.id.layerMaxHzInput);
        layerSensitivitySlider = findViewById(R.id.layerSensitivitySlider);
        layerFadeSlider = findViewById(R.id.layerFadeSlider);
        layerPixelEditor = findViewById(R.id.layerPixelEditor);
        layerBrightnessSlider = findViewById(R.id.layerBrightnessSlider);
        layerEraseToggleBtn = findViewById(R.id.layerEraseToggleBtn);

        String editId = getIntent().getStringExtra(EXTRA_EDIT_MAPPING_ID);
        if (editId != null) {
            mapping = MusicVisualizationManager.getInstance(this).getMapping(editId);
        }
        if (mapping == null) {
            mapping = new MusicVisualizationMapping("New Visualization");
        }
        mappingNameInput.setText(mapping.getName());

        layerPixelEditor.setPaintBrightness((int) layerBrightnessSlider.getValue());
        layerBrightnessSlider.addOnChangeListener((slider, value, fromUser) ->
                layerPixelEditor.setPaintBrightness((int) value));

        layerEraseToggleBtn.setOnClickListener(v -> {
            eraseMode = !eraseMode;
            layerPixelEditor.setEraseMode(eraseMode);
            layerEraseToggleBtn.setText(eraseMode ? "Erase Mode: ON" : "Erase Mode");
        });

        findViewById(R.id.layerClearBtn).setOnClickListener(v -> layerPixelEditor.clearAll());

        findViewById(R.id.addLayerBtn).setOnClickListener(v -> {
            commitCurrentLayerEdits();
            MusicVisualizationMapping.FrequencyLayer layer =
                    new MusicVisualizationMapping.FrequencyLayer("New Layer", 60f, 250f);
            layer.setSensitivity(1.0f);
            layer.setFadeMs(100);
            mapping.addLayer(layer);
            refreshLayerList();
            openLayerForEditing(mapping.getLayers().size() - 1);
        });

        findViewById(R.id.deleteLayerBtn).setOnClickListener(v -> {
            if (editingLayerIndex < 0) return;
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Delete Layer")
                    .setMessage("Remove this frequency layer?")
                    .setPositiveButton("Delete", (dialog, which) -> {
                        mapping.removeLayer(editingLayerIndex);
                        editingLayerIndex = -1;
                        layerEditorCard.setVisibility(android.view.View.GONE);
                        refreshLayerList();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });

        findViewById(R.id.saveMappingBtn).setOnClickListener(v -> saveMapping());

        refreshLayerList();
    }

    private void refreshLayerList() {
        layerList.removeAllViews();
        List<MusicVisualizationMapping.FrequencyLayer> layers = mapping.getLayers();
        if (layers == null) return;

        for (int i = 0; i < layers.size(); i++) {
            MusicVisualizationMapping.FrequencyLayer layer = layers.get(i);
            android.view.View itemView = getLayoutInflater().inflate(R.layout.item_animation, layerList, false);
            TextView nameText = itemView.findViewById(R.id.animNameText);
            android.widget.RadioButton rb = itemView.findViewById(R.id.animRadioButton);
            android.view.View hideBtn = itemView.findViewById(R.id.animHideButton);
            android.view.View deleteBtn = itemView.findViewById(R.id.animDeleteButton);
            hideBtn.setVisibility(android.view.View.GONE);
            deleteBtn.setVisibility(android.view.View.GONE); // deletion happens from inside the open layer editor

            nameText.setText(layer.getLabel() + "  (" + formatHz(layer.getMinHz()) + " - " + formatHz(layer.getMaxHz()) + ")");
            rb.setChecked(i == editingLayerIndex);

            final int index = i;
            itemView.setOnClickListener(view -> {
                commitCurrentLayerEdits();
                openLayerForEditing(index);
            });
            layerList.addView(itemView);
        }
    }

    private String formatHz(float hz) {
        if (hz >= 1000f) return String.format("%.1fkHz", hz / 1000f);
        return String.format("%.0fHz", hz);
    }

    private void openLayerForEditing(int index) {
        commitCurrentLayerEdits();
        editingLayerIndex = index;
        MusicVisualizationMapping.FrequencyLayer layer = mapping.getLayers().get(index);

        layerLabelInput.setText(layer.getLabel());
        layerMinHzInput.setText(String.valueOf((int) layer.getMinHz()));
        layerMaxHzInput.setText(String.valueOf((int) layer.getMaxHz()));
        layerSensitivitySlider.setValue(clamp(layerSensitivitySlider,
                layer.getSensitivity() > 0 ? layer.getSensitivity() : 1.0f));
        layerFadeSlider.setValue(clamp(layerFadeSlider,
                layer.getFadeMs() > 0 ? layer.getFadeMs() : 100));
        layerPixelEditor.loadPixels(layer.getPixels(), MusicVisualizationMapping.FrequencyLayer.getGridSize());

        layerEditorCard.setVisibility(android.view.View.VISIBLE);
        refreshLayerList();
    }

    /** Writes whatever is currently in the open layer's editor fields back into the model before switching away from it. */
    private void commitCurrentLayerEdits() {
        if (editingLayerIndex < 0 || mapping.getLayers() == null || editingLayerIndex >= mapping.getLayers().size()) return;
        MusicVisualizationMapping.FrequencyLayer layer = mapping.getLayers().get(editingLayerIndex);

        String label = layerLabelInput.getText() != null ? layerLabelInput.getText().toString().trim() : "";
        layer.setLabel(label.isEmpty() ? "Layer" : label);

        try {
            float minHz = Float.parseFloat(layerMinHzInput.getText().toString());
            float maxHz = Float.parseFloat(layerMaxHzInput.getText().toString());
            if (minHz > maxHz) { float t = minHz; minHz = maxHz; maxHz = t; } // tolerate the fields being entered backwards
            layer.setMinHz(Math.max(0f, minHz));
            layer.setMaxHz(Math.max(layer.getMinHz() + 1f, maxHz));
        } catch (NumberFormatException ignored) {
            // Leave the layer's existing Hz range untouched if the input isn't parseable yet.
        }

        layer.setSensitivity(layerSensitivitySlider.getValue());
        layer.setFadeMs((int) layerFadeSlider.getValue());
        layer.setPixels(layerPixelEditor.getPixels());
    }

    private float clamp(Slider slider, float value) {
        return Math.max(slider.getValueFrom(), Math.min(slider.getValueTo(), value));
    }

    private void saveMapping() {
        commitCurrentLayerEdits();
        String name = mappingNameInput.getText() != null ? mappingNameInput.getText().toString().trim() : "";
        if (name.isEmpty()) {
            Toast.makeText(this, "Please enter a name", Toast.LENGTH_SHORT).show();
            return;
        }
        if (mapping.getLayers() == null || mapping.getLayers().isEmpty()) {
            Toast.makeText(this, "Add at least one layer first", Toast.LENGTH_SHORT).show();
            return;
        }

        mapping.setName(name);
        MusicVisualizationManager.getInstance(this).addMapping(mapping);
        Toast.makeText(this, "Saved: " + name, Toast.LENGTH_SHORT).show();
        setResult(RESULT_OK);
        finish();
    }

    @Override
    public void onBackPressed() {
        commitCurrentLayerEdits();
        super.onBackPressed();
    }
}
