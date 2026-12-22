package com.nhaceq.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Build;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.datasource.DataSpec;
import androidx.media3.session.MediaSessionService;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.nhaceq.app.eq.EqPresets;
import com.nhaceq.app.eq.EqStore;
import com.nhaceq.app.yt.YoutubeDataSource;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;
import java.util.function.BooleanSupplier;

/** Chạy trên framework Android 6.0 (API 23) mô phỏng. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 23)
public class Android6Test {
    private ServiceController<PlayerService> service;

    @Before
    public void connectPlayerService() {
        // Robolectric tạo Application mới cho mỗi test nên singleton cũng phải tạo lại
        ReflectionHelpers.setStaticField(EqStore.class, "instance", null);
        ReflectionHelpers.setStaticField(TrackStore.class, "instance", null);
        service = Robolectric.buildService(PlayerService.class).create();
        Application app = ApplicationProvider.getApplicationContext();
        ComponentName name = new ComponentName(app, PlayerService.class);
        shadowOf(app).setComponentNameAndServiceForBindService(name,
                service.get().onBind(new Intent(MediaSessionService.SERVICE_INTERFACE)));
    }

    @After
    public void destroyPlayerService() {
        service.destroy();
    }

    @Test
    public void allScreensOpen() {
        assertEquals(23, Build.VERSION.SDK_INT);
        assertNotNull(Robolectric.buildActivity(MainActivity.class).setup().get().findViewById(R.id.list));
        assertNotNull(Robolectric.buildActivity(PlayerActivity.class).setup().get().findViewById(R.id.seek));
        assertNotNull(Robolectric.buildActivity(VideoActivity.class).setup().get().findViewById(R.id.video));
        assertNotNull(Robolectric.buildActivity(EqActivity.class).setup().get().findViewById(R.id.bands));
    }

    @Test
    public void tappingTrackSendsWholeListToService() throws Exception {
        TrackStore store = TrackStore.get(ApplicationProvider.getApplicationContext());
        store.addRecent(new Track("id2", "Bài hai", "Ca sĩ", "", 100));
        store.addRecent(new Track("id1", "Bài một", "Ca sĩ", "", 100));
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        waitFor(() -> activity.controller != null);
        ((BottomNavigationView) activity.findViewById(R.id.tabs)).setSelectedItemId(R.id.tab_library);
        ((ChipGroup) activity.findViewById(R.id.library_filters)).check(R.id.library_recent);
        shadowOf(Looper.getMainLooper()).idle();
        activity.onClick(1);
        Player player = service.get().onGetSession(null).getPlayer();
        waitFor(() -> player.getMediaItemCount() == 2);
        assertEquals("id2", player.getCurrentMediaItem().mediaId);
        assertEquals("nhaceq:id2",
                player.getCurrentMediaItem().localConfiguration.uri.toString());
        assertTrue(player.getPlayWhenReady());
        waitFor(() -> activity.findViewById(R.id.mini_player).getVisibility() == View.VISIBLE);
        assertEquals("Bài hai",
                ((TextView) activity.findViewById(R.id.mini_title)).getText().toString());
    }

    /** Tìm thật rồi bấm kết quả thứ hai: hàng đợi phải là bài đó và các bài liên quan. */
    @Test
    public void tappingSearchResultQueuesRelatedTracks() throws Exception {
        assumeTrue(Boolean.getBoolean("live"));
        PlaybackSettings.setVideo(ApplicationProvider.getApplicationContext(), false);
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        waitFor(() -> activity.controller != null);
        ((TextView) activity.findViewById(R.id.search_input)).setText("lạc trôi");
        activity.findViewById(R.id.search_button).performClick();
        androidx.recyclerview.widget.RecyclerView list = activity.findViewById(R.id.list);
        TrackAdapter adapter = (TrackAdapter) list.getAdapter();
        waitFor(() -> adapter.getItemCount() > 3);
        String chosen = adapter.tracks().get(1).id;
        activity.onClick(1);
        Player player = service.get().onGetSession(null).getPlayer();
        waitFor(() -> player.getMediaItemCount() > 5);
        assertEquals(chosen, player.getMediaItemAt(0).mediaId);
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (int i = 0; i < player.getMediaItemCount(); i++) {
            assertTrue(ids.add(player.getMediaItemAt(i).mediaId));
            if (i < 6) {
                System.out.println("hàng đợi " + player.getMediaItemAt(i).mediaMetadata.title);
            }
        }
    }

    @Test
    public void tappingTrackOpensFullscreenOnlyInVideoMode() throws Exception {
        Application app = ApplicationProvider.getApplicationContext();
        TrackStore.get(app).addRecent(new Track("id1", "Bài một", "Ca sĩ", "", 100));
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        waitFor(() -> activity.controller != null);
        ((BottomNavigationView) activity.findViewById(R.id.tabs)).setSelectedItemId(R.id.tab_library);
        ((ChipGroup) activity.findViewById(R.id.library_filters)).check(R.id.library_recent);
        shadowOf(Looper.getMainLooper()).idle();

        PlaybackSettings.setVideo(app, false);
        activity.onClick(0);
        assertNull(shadowOf(activity).getNextStartedActivity());

        PlaybackSettings.setVideo(app, true);
        activity.onClick(0);
        assertEquals(VideoActivity.class.getName(),
                shadowOf(activity).getNextStartedActivity().getComponent().getClassName());
        Player player = service.get().onGetSession(null).getPlayer();
        waitFor(() -> player.getMediaItemCount() == 1 && player.getPlayWhenReady());
    }

    @Test
    public void settingsTabOpensEqWithoutPlayingAnything() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        ((BottomNavigationView) activity.findViewById(R.id.tabs)).setSelectedItemId(R.id.tab_settings);
        assertEquals(View.VISIBLE, activity.findViewById(R.id.settings).getVisibility());
        activity.findViewById(R.id.open_eq).performClick();
        assertEquals(EqActivity.class.getName(),
                shadowOf(activity).getNextStartedActivity().getComponent().getClassName());
    }

    /** Mở luồng thật ở cả hai chế độ rồi bấm Home: nhạc phải phát tiếp, hình phải ngừng. */
    @Test
    public void switchesModeAndKeepsPlayingAfterHome() throws Exception {
        assumeTrue(Boolean.getBoolean("live"));
        Application app = ApplicationProvider.getApplicationContext();
        PlaybackSettings.setVideo(app, false);
        Player player = service.get().onGetSession(null).getPlayer();
        player.setMediaItem(new Track("KIvToUOc2Tc", "SUPERCAR", "Sơn Tùng M-TP", "", 173)
                .toMediaItem().buildUpon().setUri(YoutubeDataSource.uriFor("KIvToUOc2Tc")).build());
        player.prepare();
        player.play();
        waitFor(() -> hasTrack(player, C.TRACK_TYPE_AUDIO));
        assertFalse(hasTrack(player, C.TRACK_TYPE_VIDEO));

        ActivityController<PlayerActivity> screen =
                Robolectric.buildActivity(PlayerActivity.class).setup();
        waitFor(() -> screen.get().controller != null);
        ((ChipGroup) screen.get().findViewById(R.id.modes)).check(R.id.mode_video);
        waitFor(() -> hasTrack(player, C.TRACK_TYPE_VIDEO) && hasTrack(player, C.TRACK_TYPE_AUDIO));
        assertEquals("KIvToUOc2Tc", player.getCurrentMediaItem().mediaId);
        assertEquals(View.VISIBLE, screen.get().findViewById(R.id.video_frame).getVisibility());
        waitFor(() -> !videoDisabled(player));

        screen.pause().stop();
        waitFor(() -> videoDisabled(player));
        assertTrue(player.getPlayWhenReady());
        assertEquals(1, player.getMediaItemCount());

        screen.restart().start().resume();
        waitFor(() -> !videoDisabled(player));
        PlaybackSettings.setVideo(app, false);
    }

    private static void drag(View view, float fromY, float toY) {
        view.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 200, fromY, 0));
        for (int i = 1; i <= 4; i++) {
            view.dispatchTouchEvent(MotionEvent.obtain(0, i * 20, MotionEvent.ACTION_MOVE, 200,
                    fromY + (toY - fromY) * i / 4, 0));
        }
        view.dispatchTouchEvent(MotionEvent.obtain(0, 100, MotionEvent.ACTION_UP, 200, toY, 0));
    }

    @Test
    public void fullscreenGesturesShowToolbarAndSuggestions() throws Exception {
        VideoActivity activity = Robolectric.buildActivity(VideoActivity.class).setup().get();
        View touch = activity.findViewById(R.id.touch);
        View toolbar = activity.findViewById(R.id.toolbar);
        View suggestions = activity.findViewById(R.id.suggestions);
        drag(touch, 50, 250); // vuốt xuống
        assertEquals(View.GONE, toolbar.getVisibility());
        drag(touch, 200, 200); // chạm
        assertEquals(View.VISIBLE, toolbar.getVisibility());
        assertEquals(View.GONE, suggestions.getVisibility());
        drag(touch, 50, 250);
        drag(touch, 250, 50); // vuốt lên
        assertEquals(View.VISIBLE, toolbar.getVisibility());
        assertEquals(View.VISIBLE, suggestions.getVisibility());
        activity.getOnBackPressedDispatcher().onBackPressed();
        assertEquals(View.GONE, suggestions.getVisibility());
        assertFalse(activity.isFinishing());
    }

    @Test
    public void choosingFullscreenSuggestionPlaysItAndKeepsQueue() throws Exception {
        assumeTrue(Boolean.getBoolean("live"));
        Player player = service.get().onGetSession(null).getPlayer();
        for (String id : new String[]{"KIvToUOc2Tc", "L9igl6Q7LM4"}) {
            player.addMediaItem(new Track(id, id, "", "", 0).toMediaItem().buildUpon()
                    .setUri(YoutubeDataSource.uriFor(id)).build());
        }
        VideoActivity activity = Robolectric.buildActivity(VideoActivity.class).setup().get();
        waitFor(() -> activity.controller != null
                && activity.controller.getMediaItemCount() == 2);
        drag(activity.findViewById(R.id.touch), 250, 50);
        RecyclerView list = activity.findViewById(R.id.suggestions_list);
        waitFor(() -> list.getAdapter().getItemCount() > 5);
        list.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(136, View.MeasureSpec.EXACTLY));
        list.layout(0, 0, 800, 136);
        String chosen = ((TrackAdapter) list.getAdapter()).tracks().get(0).id;
        list.getChildAt(0).performClick();
        waitFor(() -> player.getMediaItemCount() == 3);
        waitFor(() -> player.getCurrentMediaItem().mediaId.equals(chosen));
        assertEquals("L9igl6Q7LM4", player.getMediaItemAt(2).mediaId);
        assertTrue(player.getPlayWhenReady());
    }

    private static boolean videoDisabled(Player player) {
        return player.getTrackSelectionParameters().disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO);
    }

    private static boolean hasTrack(Player player, int type) {
        for (Tracks.Group group : player.getCurrentTracks().getGroups()) {
            if (group.getType() == type) {
                return true;
            }
        }
        return false;
    }

    private static void waitFor(BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 400 && !condition.getAsBoolean(); i++) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
            Thread.sleep(50);
        }
        assertTrue(condition.getAsBoolean());
    }

    @Test
    public void eqScreenChangesAndSavesSettings() {
        EqActivity activity = Robolectric.buildActivity(EqActivity.class).setup().get();
        EqStore store = EqStore.get(activity);
        ViewGroup presets = activity.findViewById(R.id.presets);
        presets.getChildAt(1).performClick();
        assertEquals(1, EqPresets.match(store.config()));
        assertTrue(((Chip) presets.getChildAt(1)).isChecked());

        View bands = activity.findViewById(R.id.bands);
        bands.layout(0, 0, 480, 280);
        bands.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 24, 0, 0));
        bands.dispatchTouchEvent(MotionEvent.obtain(0, 10, MotionEvent.ACTION_UP, 24, 0, 0));
        assertEquals(12, store.config().gain(0), 0);
        assertEquals(-1, EqPresets.match(store.config()));
        assertEquals(12, activity.getSharedPreferences("eq", 0).getFloat("band0", 0), 0);

        store.update(store.config().withTreble(-6));
        assertEquals(-6, activity.getSharedPreferences("eq", 0).getFloat("treble", 0), 0);
        EqActivity reopened = Robolectric.buildActivity(EqActivity.class).setup().get();
        assertEquals("-6.0 dB",
                ((TextView) reopened.findViewById(R.id.treble_value)).getText().toString());
        assertEquals(12, ((android.widget.SeekBar) reopened.findViewById(R.id.treble)).getProgress());

        activity.findViewById(R.id.enabled).performClick();
        assertFalse(store.config().enabled);
    }

    @Test
    public void favoritesAreStored() {
        TrackStore store = TrackStore.get(Robolectric.buildActivity(EqActivity.class).get());
        Track track = new Track("abc", "Tên bài", "Ca sĩ", "https://example.com/a.jpg", 200);
        assertTrue(store.toggleFavorite(track));
        assertTrue(store.isFavorite("abc"));
        Track restored = Track.fromMediaItem(track.toMediaItem());
        assertEquals("Tên bài", restored.title);
        assertEquals(200, restored.durationSeconds);
        assertFalse(store.toggleFavorite(track));
    }

    @Test
    public void readsWholeSongAcrossChunks() throws Exception {
        assumeTrue(Boolean.getBoolean("live"));
        YoutubeDataSource source = (YoutubeDataSource) new YoutubeDataSource.Factory().createDataSource();
        long started = System.nanoTime();
        long length = source.open(new DataSpec(YoutubeDataSource.uriFor("L9igl6Q7LM4")));
        byte[] song = new byte[(int) length];
        byte[] buffer = new byte[65536];
        int total = 0;
        int count;
        while ((count = source.read(buffer, 0, buffer.length)) != C.RESULT_END_OF_INPUT) {
            System.arraycopy(buffer, 0, song, total, count);
            total += count;
        }
        source.close();
        assertEquals(length, total);
        System.out.println("Tải trọn " + total + " byte trong "
                + (System.nanoTime() - started) / 1_000_000 + " ms");

        // Tua vào giữa bài phải cho đúng dữ liệu
        long middle = length / 2;
        assertEquals(length - middle, source.open(new DataSpec.Builder()
                .setUri(YoutubeDataSource.uriFor("L9igl6Q7LM4")).setPosition(middle).build()));
        count = source.read(buffer, 0, 1000);
        for (int i = 0; i < count; i++) {
            assertEquals(song[(int) middle + i], buffer[i]);
        }
        source.close();
    }
}