package com.nhaceq.app;

import android.Manifest;
import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.media3.common.C;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import androidx.media3.ui.PlayerView;

import com.google.common.util.concurrent.ListenableFuture;
import com.nhaceq.app.download.DownloadService;
import com.nhaceq.app.download.DownloadStorage;

import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;

/** Màn hình có kết nối tới {@link PlayerService} trong lúc đang hiển thị. */
@OptIn(markerClass = UnstableApi.class)
public abstract class PlayerScreen extends AppCompatActivity {
    private static final int REQUEST_STORAGE = 10;

    /** Null khi chưa kết nối xong. */
    @Nullable
    protected MediaController controller;
    private ListenableFuture<MediaController> pending;
    private boolean resumed;
    @Nullable
    private Track waitingForPermission;

    private final Player.Listener listener = new Player.Listener() {
        @Override
        public void onEvents(@NonNull Player player, @NonNull Player.Events events) {
            onPlayerChanged();
        }

        @Override
        public void onPlayerError(@NonNull PlaybackException error) {
            Toast.makeText(PlayerScreen.this, R.string.error_playback, Toast.LENGTH_LONG).show();
        }
    };

    /** Tải bài về máy, xin quyền ghi bộ nhớ trước nếu cần. */
    protected void download(Track track) {
        if (DownloadStorage.needsPermission(this)) {
            waitingForPermission = track;
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    REQUEST_STORAGE);
        } else {
            DownloadService.start(this, track);
        }
    }

    @Override
    public void onRequestPermissionsResult(int request, @NonNull String[] permissions,
            @NonNull int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != REQUEST_STORAGE || waitingForPermission == null) {
            return;
        }
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            DownloadService.start(this, waitingForPermission);
        } else {
            Toast.makeText(this, R.string.download_no_permission, Toast.LENGTH_LONG).show();
        }
        waitingForPermission = null;
    }

    /** Khung hiển thị video của màn hình này, null nếu không có. */
    @Nullable
    protected PlayerView videoView() {
        return null;
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        attachVideo();
    }

    @Override
    protected void onPause() {
        // Nhả khung hình ở onPause để màn hình kế tiếp nhận được ngay, không giành nhau
        resumed = false;
        if (videoView() != null) {
            videoView().setPlayer(null);
            setVideoEnabled(false);
        }
        super.onPause();
    }

    private void attachVideo() {
        if (resumed && controller != null && videoView() != null) {
            videoView().setPlayer(controller);
            setVideoEnabled(true);
        }
    }

    private void setVideoEnabled(boolean enabled) {
        if (controller != null) {
            controller.setTrackSelectionParameters(controller.getTrackSelectionParameters()
                    .buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !enabled).build());
        }
    }

    /** Cập nhật giao diện theo trạng thái trình phát. */
    protected abstract void onPlayerChanged();

    @Override
    protected void onStart() {
        super.onStart();
        ListenableFuture<MediaController> future = new MediaController.Builder(this,
                new SessionToken(this, new ComponentName(this, PlayerService.class))).buildAsync();
        pending = future;
        future.addListener(() -> {
            if (pending != future) {
                return;
            }
            try {
                controller = future.get();
                controller.addListener(listener);
                attachVideo();
                onPlayerChanged();
            } catch (ExecutionException | InterruptedException | CancellationException e) {
                android.util.Log.e("PlayerScreen", "Không kết nối được trình phát", e);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    @Override
    protected void onStop() {
        if (controller != null) {
            controller.removeListener(listener);
            controller = null;
        }
        MediaController.releaseFuture(pending);
        pending = null;
        super.onStop();
    }

    protected void togglePlay() {
        if (controller == null) {
            return;
        }
        if (controller.getPlayWhenReady() && controller.getPlaybackState() != Player.STATE_IDLE
                && controller.getPlaybackState() != Player.STATE_ENDED) {
            controller.pause();
            return;
        }
        if (controller.getPlaybackState() == Player.STATE_IDLE) {
            controller.prepare(); // sau khi gặp lỗi mạng
        } else if (controller.getPlaybackState() == Player.STATE_ENDED) {
            controller.seekToDefaultPosition();
        }
        controller.play();
    }

    /** Nút phát hiển thị "tạm dừng" cả khi đang tải đệm. */
    protected boolean showsPause() {
        return controller != null && controller.getPlayWhenReady()
                && controller.getPlaybackState() != Player.STATE_IDLE
                && controller.getPlaybackState() != Player.STATE_ENDED;
    }
}