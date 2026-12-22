package com.nhaceq.app;

import android.os.Bundle;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.media3.common.util.UnstableApi;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.nhaceq.app.eq.EqConfig;
import com.nhaceq.app.eq.EqPresets;
import com.nhaceq.app.eq.EqStore;

import java.util.Locale;

/** Màn hình chỉnh EQ. Mọi thay đổi có tác dụng ngay và được lưu lại. */
@OptIn(markerClass = UnstableApi.class)
public final class EqActivity extends AppCompatActivity {
    private interface Change {
        EqConfig apply(EqConfig config, int progress);
    }

    private EqStore store;
    private EqView bands;
    private ChipGroup presets;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_eq);
        store = EqStore.get(this);
        bands = findViewById(R.id.bands);
        presets = findViewById(R.id.presets);
        findViewById(R.id.back).setOnClickListener(v -> finish());

        SwitchCompat enabled = findViewById(R.id.enabled);
        enabled.setChecked(store.config().enabled);
        enabled.setOnCheckedChangeListener((v, checked) -> {
            store.update(store.config().withEnabled(checked));
            refresh();
        });

        for (int i = 0; i < EqPresets.NAMES.length; i++) {
            int index = i;
            Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_preset, presets, false);
            chip.setText(EqPresets.NAMES[i]);
            chip.setOnClickListener(v -> {
                store.update(store.config().withGains(EqPresets.gains(index)));
                refresh();
            });
            presets.addView(chip);
        }

        bands.setListener(gains -> {
            store.update(store.config().withGains(gains));
            refresh();
        });

        // Preamp và treble: 0..48 ứng với -12..+12 dB; bass: 0..24 ứng với 0..12 dB
        slider(R.id.preamp, (c, p) -> c.withPreamp((p - 24) / 2f));
        slider(R.id.bass, (c, p) -> c.withBass(p / 2f));
        slider(R.id.treble, (c, p) -> c.withTreble((p - 24) / 2f));
        slider(R.id.width, (c, p) -> c.withWidth(p / 100f));

        findViewById(R.id.reset).setOnClickListener(v -> {
            store.update(EqConfig.flat().withEnabled(store.config().enabled));
            refresh();
        });
        refresh();
    }

    private void slider(int id, Change change) {
        ((SeekBar) findViewById(id)).setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) {
                    store.update(change.apply(store.config(), progress));
                    refresh();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
            }
        });
    }

    private void refresh() {
        EqConfig config = store.config();
        bands.setGains(config.gains(), config.enabled);
        ((SeekBar) findViewById(R.id.preamp)).setProgress(Math.round(config.preamp * 2) + 24);
        ((SeekBar) findViewById(R.id.bass)).setProgress(Math.round(config.bass * 2));
        ((SeekBar) findViewById(R.id.treble)).setProgress(Math.round(config.treble * 2) + 24);
        ((SeekBar) findViewById(R.id.width)).setProgress(Math.round(config.width * 100));
        ((TextView) findViewById(R.id.preamp_value)).setText(
                String.format(Locale.ROOT, "%+.1f dB", config.preamp));
        ((TextView) findViewById(R.id.bass_value)).setText(
                String.format(Locale.ROOT, "%+.1f dB", config.bass));
        ((TextView) findViewById(R.id.treble_value)).setText(
                String.format(Locale.ROOT, "%+.1f dB", config.treble));
        ((TextView) findViewById(R.id.width_value)).setText(
                String.format(Locale.ROOT, "%d%%", Math.round(config.width * 100)));
        int preset = EqPresets.match(config);
        for (int i = 0; i < presets.getChildCount(); i++) {
            ((Chip) presets.getChildAt(i)).setChecked(i == preset);
        }
    }
}