package com.nhaceq.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.Button;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.nhaceq.app.download.DownloadStorage;
import com.nhaceq.app.eq.EqConfig;
import com.nhaceq.app.eq.EqPresets;
import com.nhaceq.app.eq.EqStore;
import com.nhaceq.app.update.Updater;
import com.nhaceq.app.yt.GoogleAccount;

import java.io.IOException;

/** Trang cài đặt trong màn hình chính. */
@OptIn(markerClass = UnstableApi.class)
final class SettingsPanel {
    private final Activity activity;
    private final View root;
    private final RadioGroup modes;
    private final ChipGroup qualities;

    /** pickFolder mở trình chọn thư mục của hệ thống, checkUpdate tìm bản mới. */
    SettingsPanel(Activity activity, View root, Runnable pickFolder, Runnable checkUpdate) {
        this.activity = activity;
        this.root = root;
        modes = root.findViewById(R.id.modes);
        qualities = root.findViewById(R.id.qualities);
        root.findViewById(R.id.open_eq).setOnClickListener(
                v -> activity.startActivity(new Intent(activity, EqActivity.class)));
        root.findViewById(R.id.download_folder).setOnClickListener(v -> pickFolder.run());
        root.findViewById(R.id.download_folder_default).setOnClickListener(v -> {
            DownloadStorage.setFolder(activity, null);
            refresh();
        });
        ChipGroup formats = root.findViewById(R.id.formats);
        formats.check(DownloadStorage.format(activity).equals(DownloadStorage.M4A)
                ? R.id.format_m4a : R.id.format_mp3);
        formats.setOnCheckedStateChangeListener((group, ids) -> DownloadStorage.setFormat(activity,
                group.getCheckedChipId() == R.id.format_m4a
                        ? DownloadStorage.M4A : DownloadStorage.MP3));
        View update = root.findViewById(R.id.update_check);
        update.setVisibility(Updater.isEnabled() ? View.VISIBLE : View.GONE);
        update.setOnClickListener(v -> checkUpdate.run());
        ((TextView) root.findViewById(R.id.version)).setText(
                activity.getString(R.string.version, BuildConfig.VERSION_NAME));
        root.findViewById(R.id.author).setOnClickListener(v -> {
            try {
                activity.startActivity(new Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto",
                        activity.getString(R.string.author_email), null)));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(activity, R.string.no_email_app, Toast.LENGTH_SHORT).show();
            }
        });
        modes.setOnCheckedChangeListener((group, id) -> {
            boolean video = id == R.id.mode_video;
            if (video != PlaybackSettings.isVideo(activity)) {
                PlaybackSettings.setVideo(activity, video);
            }
        });
        for (int quality : PlaybackSettings.QUALITIES) {
            Chip chip = (Chip) activity.getLayoutInflater()
                    .inflate(R.layout.item_preset, qualities, false);
            chip.setText(activity.getString(R.string.quality_value, quality));
            chip.setOnClickListener(v -> {
                PlaybackSettings.setQuality(activity, quality);
                refresh();
            });
            qualities.addView(chip);
        }
    }

    private void signOut() {
        GoogleAccount account = GoogleAccount.get(activity);
        new Thread(() -> {
            try {
                account.signOut();
            } catch (IOException e) {
                android.util.Log.w("SettingsPanel", "Chưa thu hồi được quyền phía Google", e);
            }
            root.post(this::refresh);
        }).start();
    }

    void refresh() {
        ((TextView) root.findViewById(R.id.download_folder_name)).setText(
                DownloadStorage.folderName(activity));
        root.findViewById(R.id.download_folder_default).setVisibility(
                DownloadStorage.folder(activity) == null ? View.GONE : View.VISIBLE);
        boolean signedIn = GoogleAccount.get(activity).isSignedIn();
        ((TextView) root.findViewById(R.id.account_status)).setText(
                signedIn ? R.string.signed_in : R.string.signed_out);
        Button action = root.findViewById(R.id.account_action);
        action.setText(signedIn ? R.string.sign_out : R.string.sign_in);
        action.setOnClickListener(v -> {
            if (signedIn) {
                signOut();
            } else {
                activity.startActivity(new Intent(activity, LoginActivity.class));
            }
        });
        EqConfig config = EqStore.get(activity).config();
        int preset = EqPresets.match(config);
        String name = preset >= 0 ? EqPresets.NAMES[preset] : activity.getString(R.string.eq_custom);
        ((TextView) root.findViewById(R.id.eq_summary)).setText(config.enabled
                ? activity.getString(R.string.eq_on, name) : activity.getString(R.string.eq_off));
        modes.check(PlaybackSettings.isVideo(activity) ? R.id.mode_video : R.id.mode_audio);
        for (int i = 0; i < qualities.getChildCount(); i++) {
            ((Chip) qualities.getChildAt(i)).setChecked(
                    PlaybackSettings.QUALITIES[i] == PlaybackSettings.quality(activity));
        }
    }
}