package com.nhaceq.app;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.MergingMediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import com.nhaceq.app.eq.EqStore;
import com.nhaceq.app.yt.Youtube;
import com.nhaceq.app.yt.YoutubeDataSource;

import java.util.ArrayList;
import java.util.List;

/** Phát nhạc nền: giữ ExoPlayer, thông báo điều khiển và phím tai nghe. */
@UnstableApi
public final class PlayerService extends MediaSessionService {
    private static final int MAX_CONSECUTIVE_ERRORS = 3;

    // Phải giữ tham chiếu vì SharedPreferences chỉ giữ tham chiếu yếu
    private final SharedPreferences.OnSharedPreferenceChangeListener settingsListener =
            (prefs, key) -> {
                if ("video".equals(key) || PlaybackSettings.isVideo(this)) {
                    reloadQueue();
                }
            };

    private MediaSession session;
    private AutoPlay autoPlay;
    private int consecutiveErrors;

    @Override
    public void onCreate() {
        super.onCreate();
        ExoPlayer player = new ExoPlayer.Builder(this, new EqRenderersFactory(this))
                .setMediaSourceFactory(new SourceFactory(this))
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(), true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build();
        // Chỉ tải hình khi có màn hình đang hiển thị video, xem PlayerScreen
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build());
        PlaybackSettings.prefs(this).registerOnSharedPreferenceChangeListener(settingsListener);
        player.addListener(new Player.Listener() {
            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                MediaItem item = player.getCurrentMediaItem();
                if (isPlaying && item != null) {
                    consecutiveErrors = 0;
                    TrackStore.get(PlayerService.this).addRecent(Track.fromMediaItem(item));
                }
            }

            @Override
            public void onMediaItemTransition(@Nullable MediaItem item, int reason) {
                if (item != null && player.isPlaying()) {
                    TrackStore.get(PlayerService.this).addRecent(Track.fromMediaItem(item));
                }
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                android.util.Log.e("PlayerService", "Lỗi phát nhạc", error);
                // Bài bị chặn hoặc đã xoá: chuyển bài kế tiếp, nhưng không lặp vô hạn khi mất mạng
                if (error.getCause() instanceof Youtube.UnavailableException
                        && player.hasNextMediaItem()
                        && ++consecutiveErrors < MAX_CONSECUTIVE_ERRORS) {
                    player.seekToNextMediaItem();
                    player.prepare();
                }
            }
        });
        autoPlay = new AutoPlay(player, Youtube::mix);
        player.addListener(autoPlay);
        session = new MediaSession.Builder(this, player)
                .setSessionActivity(PendingIntent.getActivity(this, 0,
                        new Intent(this, PlayerActivity.class),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setCallback(new MediaSession.Callback() {
                    @Override
                    public ListenableFuture<List<MediaItem>> onAddMediaItems(MediaSession mediaSession,
                            MediaSession.ControllerInfo controller, List<MediaItem> items) {
                        List<MediaItem> resolved = new ArrayList<>(items.size());
                        for (MediaItem item : items) {
                            resolved.add(item.buildUpon()
                                    .setUri(YoutubeDataSource.uriFor(item.mediaId)).build());
                        }
                        return Futures.immediateFuture(resolved);
                    }
                })
                .build();
    }

    @Nullable
    @Override
    public MediaSession onGetSession(MediaSession.ControllerInfo controllerInfo) {
        return session;
    }

    /** Mở lại hàng đợi theo chế độ mới, giữ nguyên bài và vị trí đang phát. */
    private void reloadQueue() {
        Player player = session.getPlayer();
        if (player.getMediaItemCount() == 0) {
            return;
        }
        List<MediaItem> items = new ArrayList<>();
        for (int i = 0; i < player.getMediaItemCount(); i++) {
            items.add(player.getMediaItemAt(i));
        }
        player.setMediaItems(items, player.getCurrentMediaItemIndex(), player.getCurrentPosition());
        player.prepare();
    }

    @Override
    public void onDestroy() {
        PlaybackSettings.prefs(this).unregisterOnSharedPreferenceChangeListener(settingsListener);
        autoPlay.release();
        session.getPlayer().release();
        session.release();
        super.onDestroy();
    }

    /** Chế độ nghe nhạc chỉ mở luồng tiếng; chế độ video ghép luồng hình với luồng tiếng. */
    private static final class SourceFactory implements MediaSource.Factory {
        private final Context context;
        private final ProgressiveMediaSource.Factory factory =
                new ProgressiveMediaSource.Factory(new YoutubeDataSource.Factory());

        SourceFactory(Context context) {
            this.context = context;
        }

        @Override
        public MediaSource createMediaSource(MediaItem item) {
            MediaSource audio = factory.createMediaSource(item);
            if (!PlaybackSettings.isVideo(context)) {
                return audio;
            }
            MediaSource video = factory.createMediaSource(item.buildUpon()
                    .setUri(YoutubeDataSource.videoUriFor(item.mediaId,
                            PlaybackSettings.quality(context))).build());
            return new MergingMediaSource(true, true, video, audio);
        }

        @Override
        public MediaSource.Factory setDrmSessionManagerProvider(DrmSessionManagerProvider provider) {
            factory.setDrmSessionManagerProvider(provider);
            return this;
        }

        @Override
        public MediaSource.Factory setLoadErrorHandlingPolicy(LoadErrorHandlingPolicy policy) {
            factory.setLoadErrorHandlingPolicy(policy);
            return this;
        }

        @Override
        public int[] getSupportedTypes() {
            return factory.getSupportedTypes();
        }
    }

    /** Chèn bộ EQ vào đường ra âm thanh. */
    private static final class EqRenderersFactory extends DefaultRenderersFactory {
        EqRenderersFactory(Context context) {
            super(context);
        }

        @Override
        protected AudioSink buildAudioSink(Context context, boolean enableFloatOutput,
                boolean enableAudioOutputPlaybackParams) {
            return new DefaultAudioSink.Builder(context)
                    .setAudioProcessors(new AudioProcessor[]{EqStore.get(context).processor()})
                    .build();
        }
    }
}