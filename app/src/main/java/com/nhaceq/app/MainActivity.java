package com.nhaceq.app;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.util.UnstableApi;
import androidx.lifecycle.Lifecycle;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.nhaceq.app.download.DownloadStorage;
import com.nhaceq.app.time.NetworkTime;
import com.nhaceq.app.time.SystemClockFixer;
import com.nhaceq.app.update.UpdatePrompt;
import com.nhaceq.app.yt.GoogleAccount;
import com.nhaceq.app.yt.Youtube;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Màn hình chính: gợi ý và tìm kiếm, thịnh hành, thư viện, hàng đợi, cài đặt. */
@OptIn(markerClass = UnstableApi.class)
public final class MainActivity extends PlayerScreen implements TrackAdapter.Listener {
    /** Lệch quá mức này thì tự chỉnh; lệch nhiều mà không chỉnh được thì mới hỏi người dùng. */
    private static final long CLOCK_FIX_MS = 10 * 1000;
    private static final long CLOCK_WARN_MS = 2 * 60 * 1000;
    private static final long CLOCK_RETRY_MS = 10 * 1000;
    private static final int MENU_PLAY_NEXT = 1;
    private static final int MENU_ADD_QUEUE = 2;
    private static final int MENU_FAVORITE = 3;
    private static final int MENU_REMOVE = 4;
    private static final int MENU_DOWNLOAD = 5;

    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final TrackAdapter adapter = new TrackAdapter(R.layout.item_track, this);

    private final ActivityResultLauncher<Uri> folderPicker = registerForActivityResult(
            new ActivityResultContracts.OpenDocumentTree(), folder -> {
                if (folder != null) {
                    DownloadStorage.setFolder(this, folder);
                    showTab();
                }
            });

    private TrackStore store;
    private EditText input;
    private ChipGroup filters;
    private ChipGroup libraryFilters;
    private ChipGroup charts;
    private View searchBar;
    private Button action;
    private GoogleAccount account;
    private SettingsPanel settingsPanel;
    private TextView heading;
    private TextView message;
    private View progress;
    private RecyclerView list;
    private int tab = R.id.tab_home;

    /** Danh sách tải dần từ mạng. loadId tăng mỗi lượt để bỏ qua kết quả cũ. */
    private static final class Feed {
        int loadId;
        Youtube.Source source;
        boolean loading;
        boolean failed;
        List<Track> tracks = new ArrayList<>();

        void clear() {
            loadId++;
            source = null;
            loading = false;
            failed = false;
            tracks = new ArrayList<>();
        }
    }

    private final Feed home = new Feed(); // gợi ý hoặc kết quả tìm kiếm
    private final Feed trending = new Feed();
    private final Feed playlists = new Feed();
    private final Feed playlistItems = new Feed();
    private boolean searching;
    private final UpdatePrompt updatePrompt = new UpdatePrompt(this);
    private boolean checkingClock;
    private final Runnable retryClock = () -> {
        if (getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) {
            checkClock();
        }
    };
    /** Mỗi lần mở app chỉ nhắc một lần. */
    private static boolean clockDialogShown;
    private Track openPlaylist;
    private final OnBackPressedCallback goBack = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            if (tab == R.id.tab_home) {
                input.setText("");
                loadSuggestions();
            } else {
                openPlaylist = null;
                showTab();
            }
        }
    };
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        store = TrackStore.get(this);
        input = findViewById(R.id.search_input);
        filters = findViewById(R.id.filters);
        searchBar = findViewById(R.id.search_bar);
        heading = findViewById(R.id.heading);
        message = findViewById(R.id.message);
        progress = findViewById(R.id.progress);
        list = findViewById(R.id.list);
        action = findViewById(R.id.action);
        account = GoogleAccount.get(this);
        libraryFilters = findViewById(R.id.library_filters);
        charts = findViewById(R.id.charts);
        settingsPanel = new SettingsPanel(this, findViewById(R.id.settings), this::pickFolder,
                updatePrompt::checkNow);
        getOnBackPressedDispatcher().addCallback(this, goBack);

        LinearLayoutManager layout = new LinearLayoutManager(this);
        list.setLayoutManager(layout);
        list.setAdapter(adapter);
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView view, int dx, int dy) {
                Feed feed = currentFeed();
                if (dy > 0 && feed != null && feed.source != null && !feed.loading
                        && layout.findLastVisibleItemPosition() >= adapter.getItemCount() - 5) {
                    loadMore(feed);
                }
            }
        });

        input.setOnEditorActionListener((v, action, event) -> {
            boolean enter = event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && event.getAction() == KeyEvent.ACTION_DOWN;
            if (action == EditorInfo.IME_ACTION_SEARCH || enter) {
                startSearch();
                return true;
            }
            return false;
        });
        findViewById(R.id.search_button).setOnClickListener(v -> startSearch());
        filters.setOnCheckedStateChangeListener((group, ids) -> {
            if (searching) {
                startSearch();
            }
        });
        libraryFilters.setOnCheckedStateChangeListener((group, ids) -> {
            openPlaylist = null;
            if (tab == R.id.tab_library) {
                showTab();
                list.scrollToPosition(0);
            }
        });
        charts.setOnCheckedStateChangeListener((group, ids) -> {
            trending.clear();
            if (tab == R.id.tab_trending) {
                showTab();
            }
        });
        action.setOnClickListener(v -> onAction());

        BottomNavigationView tabs = findViewById(R.id.tabs);
        tabs.setOnItemSelectedListener(item -> {
            tab = item.getItemId();
            showTab();
            list.scrollToPosition(0);
            return true;
        });
        // Chạm lại Trang chủ: bỏ tìm kiếm và làm mới gợi ý; chạm lại Thịnh hành: tải lại
        tabs.setOnItemReselectedListener(item -> {
            if (item.getItemId() == R.id.tab_home) {
                input.setText("");
                loadSuggestions();
            } else if (item.getItemId() == R.id.tab_trending) {
                loadTrending();
            }
        });

        findViewById(R.id.mini_player).setOnClickListener(
                v -> startActivity(new Intent(this, PlayerActivity.class)));
        findViewById(R.id.mini_play).setOnClickListener(v -> togglePlay());
        findViewById(R.id.mini_next).setOnClickListener(v -> {
            if (controller != null) {
                controller.seekToNext();
            }
        });
        findViewById(R.id.eq_button).setOnClickListener(
                v -> startActivity(new Intent(this, EqActivity.class)));

        if (state != null && state.getInt("tab") != R.id.tab_home) {
            tabs.setSelectedItemId(state.getInt("tab"));
        }
        startSearch(); // ô tìm kiếm trống thì tải gợi ý, xoay màn hình thì tìm lại từ khoá cũ
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 0);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("tab", tab);
    }

    @Override
    protected void onStart() {
        super.onStart();
        checkClock();
        updatePrompt.checkOnce();
    }

    /** So giờ máy với giờ mạng; lệch thì tự chỉnh nếu có root, không thì hướng dẫn người dùng. */
    private void checkClock() {
        if (checkingClock) {
            return;
        }
        checkingClock = true;
        main.removeCallbacks(retryClock);
        // Luồng riêng: hộp thoại xin quyền root có thể chờ lâu, không được chặn việc tải danh sách
        new Thread(() -> {
            try {
                long wrong = System.currentTimeMillis();
                long difference = Math.abs(NetworkTime.sync() - wrong);
                boolean fixed = difference >= CLOCK_FIX_MS && SystemClockFixer.fixWithRoot();
                main.post(() -> {
                    checkingClock = false;
                    if (fixed) {
                        Toast.makeText(this, getString(R.string.clock_fixed,
                                formatTime(NetworkTime.now())), Toast.LENGTH_LONG).show();
                    } else if (difference >= CLOCK_WARN_MS) {
                        showClockDialog(wrong);
                    }
                });
            } catch (IOException e) {
                android.util.Log.w("MainActivity", "Không lấy được giờ mạng", e);
                main.post(() -> {
                    checkingClock = false;
                    // Vừa mở máy thì mạng thường chưa kịp kết nối
                    main.postDelayed(retryClock, CLOCK_RETRY_MS);
                });
            }
        }, "clock").start();
    }

    private void showClockDialog(long wrong) {
        if (clockDialogShown || isFinishing()) {
            return;
        }
        clockDialogShown = true;
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.clock_wrong)
                .setMessage(getString(R.string.clock_wrong_message, formatTime(wrong),
                        formatTime(NetworkTime.now())))
                .setPositiveButton(R.string.clock_open_settings, (dialog, which) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_DATE_SETTINGS));
                    } catch (ActivityNotFoundException e) {
                        startActivity(new Intent(Settings.ACTION_SETTINGS));
                    }
                })
                .setNegativeButton(R.string.later, null)
                .show();
    }

    private static String formatTime(long time) {
        return new SimpleDateFormat("HH:mm dd/MM/yyyy", Locale.ROOT).format(new Date(time));
    }

    @Override
    protected void onResume() {
        super.onResume();
        showTab();
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        updatePrompt.stop();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // --- Gợi ý và tìm kiếm ---

    private interface SourceFactory {
        Youtube.Source create() throws Exception;
    }

    private void loadSuggestions() {
        List<String> ids = new ArrayList<>();
        for (Track track : store.recent()) {
            ids.add(track.id);
        }
        searching = false;
        load(home, () -> new Youtube.Suggestions(ids));
    }

    private void startSearch() {
        String query = input.getText().toString().trim();
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(input.getWindowToken(), 0);
        input.clearFocus();
        if (query.isEmpty()) {
            loadSuggestions();
            return;
        }
        String filter = filters.getCheckedChipId() == R.id.filter_videos
                ? Youtube.FILTER_VIDEOS : Youtube.FILTER_SONGS;
        searching = true;
        load(home, () -> Youtube.search(query, filter));
    }

    private void loadTrending() {
        boolean vietnam = charts.getCheckedChipId() != R.id.chart_global;
        load(trending, () -> Youtube.chart(vietnam));
    }

    private void loadPlaylists() {
        load(playlists, account::playlists);
    }

    private void loadPlaylistItems() {
        String id = openPlaylist.id;
        load(playlistItems, () -> account.playlistItems(id));
    }

    /** Danh sách mạng đang hiển thị, null nếu đang xem danh sách lưu trên máy. */
    @Nullable
    private Feed currentFeed() {
        if (tab == R.id.tab_home) {
            return home;
        }
        if (tab == R.id.tab_trending) {
            return trending;
        }
        if (tab == R.id.tab_library
                && libraryFilters.getCheckedChipId() == R.id.library_playlists) {
            return openPlaylist == null ? playlists : playlistItems;
        }
        return null;
    }

    private void load(Feed feed, SourceFactory factory) {
        feed.clear();
        feed.loading = true;
        int id = feed.loadId;
        showTab();
        executor.execute(() -> {
            try {
                Youtube.Source created = factory.create();
                List<Track> page = created.nextPage();
                main.post(() -> onPage(feed, id, created, page));
            } catch (Exception e) {
                main.post(() -> onLoadFailed(feed, id, e));
            }
        });
    }

    private void loadMore(Feed feed) {
        Youtube.Source source = feed.source;
        if (!source.hasMore()) {
            return;
        }
        feed.loading = true;
        int id = feed.loadId;
        executor.execute(() -> {
            try {
                List<Track> page = source.nextPage();
                main.post(() -> onPage(feed, id, source, page));
            } catch (Exception e) {
                main.post(() -> onLoadFailed(feed, id, e));
            }
        });
    }

    private void onPage(Feed feed, int id, Youtube.Source source, List<Track> page) {
        if (id != feed.loadId) {
            return;
        }
        boolean first = feed.source == null;
        feed.source = source;
        feed.loading = false;
        feed.tracks.addAll(page);
        if (feed == currentFeed()) {
            if (first) {
                showTab();
                list.scrollToPosition(0);
            } else {
                adapter.append(page);
            }
        }
    }

    private void onLoadFailed(Feed feed, int id, Exception e) {
        if (id != feed.loadId) {
            return;
        }
        android.util.Log.e("MainActivity", "Không tải được danh sách", e);
        feed.loading = false;
        if (feed.tracks.isEmpty()) {
            feed.failed = true;
            showTab();
        } else if (feed == currentFeed()) {
            Toast.makeText(this, R.string.error_load_more, Toast.LENGTH_SHORT).show();
        }
    }

    // --- Hiển thị ---

    private void showTab() {
        if (!account.isSignedIn()) {
            playlists.clear();
            playlistItems.clear();
            openPlaylist = null;
        }
        Feed feed = currentFeed();
        boolean onHome = tab == R.id.tab_home;
        boolean library = tab == R.id.tab_library;
        boolean settings = tab == R.id.tab_settings;
        boolean needSignIn = feed == playlists && !account.isSignedIn();
        if ((feed == playlists && !needSignIn || feed == trending)
                && feed.source == null && !feed.loading && !feed.failed) {
            // Mở lần đầu: tải dữ liệu, các hàm này gọi lại showTab
            if (feed == trending) {
                loadTrending();
            } else {
                loadPlaylists();
            }
            return;
        }
        charts.setVisibility(feed == trending ? View.VISIBLE : View.GONE);
        searchBar.setVisibility(onHome ? View.VISIBLE : View.GONE);
        filters.setVisibility(searching ? View.VISIBLE : View.GONE);
        libraryFilters.setVisibility(library ? View.VISIBLE : View.GONE);
        findViewById(R.id.content).setVisibility(settings ? View.GONE : View.VISIBLE);
        findViewById(R.id.settings).setVisibility(settings ? View.VISIBLE : View.GONE);
        goBack.setEnabled(onHome && searching || feed == playlistItems);

        List<Track> tracks;
        int empty;
        if (settings) {
            heading.setText(R.string.tab_settings);
            settingsPanel.refresh();
            tracks = new ArrayList<>();
            empty = R.string.empty_queue;
        } else if (onHome) {
            heading.setText(R.string.suggestions);
            tracks = feed.tracks;
            empty = searching ? R.string.empty_search : R.string.empty_suggestions;
        } else if (feed == trending) {
            heading.setText(R.string.tab_trending);
            tracks = feed.tracks;
            empty = R.string.empty_trending;
        } else if (feed != null) {
            heading.setText(openPlaylist == null
                    ? getString(R.string.tab_library) : openPlaylist.title);
            tracks = feed.tracks;
            empty = needSignIn ? R.string.playlists_sign_in
                    : openPlaylist == null ? R.string.empty_playlists : R.string.empty_playlist;
        } else if (library) {
            heading.setText(R.string.tab_library);
            boolean recent = libraryFilters.getCheckedChipId() == R.id.library_recent;
            tracks = recent ? store.recent() : store.favorites();
            empty = recent ? R.string.empty_recent : R.string.empty_favorites;
        } else {
            heading.setText(R.string.tab_queue);
            tracks = queue();
            empty = R.string.empty_queue;
        }
        heading.setVisibility(onHome && searching ? View.GONE : View.VISIBLE);
        adapter.setMenuVisible(feed != playlists);
        adapter.set(tracks);
        boolean busy = feed != null && feed.loading && tracks.isEmpty();
        boolean failed = feed != null && feed.failed;
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        message.setVisibility(tracks.isEmpty() && !busy ? View.VISIBLE : View.GONE);
        message.setText(failed ? R.string.error_load : empty);
        action.setVisibility(failed || needSignIn ? View.VISIBLE : View.GONE);
        action.setText(needSignIn ? R.string.sign_in : R.string.retry);
    }

    private void onAction() {
        Feed feed = currentFeed();
        if (feed == home) {
            startSearch();
        } else if (feed == trending) {
            loadTrending();
        } else if (feed == playlistItems) {
            loadPlaylistItems();
        } else if (account.isSignedIn()) {
            loadPlaylists();
        } else {
            startActivity(new Intent(this, LoginActivity.class));
        }
    }
    private List<Track> queue() {
        List<Track> tracks = new ArrayList<>();
        if (controller != null) {
            for (int i = 0; i < controller.getMediaItemCount(); i++) {
                tracks.add(Track.fromMediaItem(controller.getMediaItemAt(i)));
            }
        }
        return tracks;
    }

    @Override
    protected void onPlayerChanged() {
        MediaItem item = controller == null ? null : controller.getCurrentMediaItem();
        View mini = findViewById(R.id.mini_player);
        mini.setVisibility(item == null ? View.GONE : View.VISIBLE);
        adapter.setPlaying(item == null ? "" : item.mediaId);
        if (tab == R.id.tab_queue && controller != null && queueChanged()) {
            showTab();
        }
        if (item == null) {
            return;
        }
        Track track = Track.fromMediaItem(item);
        ((TextView) findViewById(R.id.mini_title)).setText(track.title);
        ((TextView) findViewById(R.id.mini_artist)).setText(track.artist);
        Glide.with(this).load(track.thumbnail).centerCrop()
                .placeholder(R.drawable.artwork_placeholder)
                .error(R.drawable.artwork_placeholder)
                .into((ImageView) findViewById(R.id.mini_image));
        ImageButton play = findViewById(R.id.mini_play);
        play.setImageResource(showsPause() ? R.drawable.ic_pause : R.drawable.ic_play);
        play.setContentDescription(getString(showsPause() ? R.string.pause : R.string.play));
    }

    private boolean queueChanged() {
        List<Track> shown = adapter.tracks();
        if (shown.size() != controller.getMediaItemCount()) {
            return true;
        }
        for (int i = 0; i < shown.size(); i++) {
            if (!shown.get(i).id.equals(controller.getMediaItemAt(i).mediaId)) {
                return true;
            }
        }
        return false;
    }

    private void pickFolder() {
        try {
            folderPicker.launch(DownloadStorage.folder(this));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.no_folder_picker, Toast.LENGTH_LONG).show();
        }
    }

    // --- Thao tác với bài nhạc ---

    @Override
    public void onClick(int position) {
        if (currentFeed() == playlists) {
            openPlaylist = adapter.tracks().get(position);
            loadPlaylistItems();
            return;
        }
        if (controller == null) {
            return;
        }
        if (tab == R.id.tab_queue) {
            controller.seekTo(position, C.TIME_UNSET);
        } else if (tab == R.id.tab_home) {
            // Tìm kiếm và gợi ý: phát bài này rồi tới các bài liên quan, không theo danh sách đang hiện
            controller.setMediaItem(adapter.tracks().get(position).toMixItem());
        } else {
            controller.setMediaItems(items(adapter.tracks()), position, C.TIME_UNSET);
        }
        controller.prepare();
        controller.play();
        if (PlaybackSettings.isVideo(this)) {
            startActivity(new Intent(this, VideoActivity.class));
        }
    }

    private static List<MediaItem> items(List<Track> tracks) {
        List<MediaItem> items = new ArrayList<>(tracks.size());
        for (Track track : tracks) {
            items.add(track.toMediaItem());
        }
        return items;
    }

    @Override
    public void onMenu(View anchor, int position) {
        Track track = adapter.tracks().get(position);
        PopupMenu popup = new PopupMenu(this, anchor);
        if (tab == R.id.tab_queue) {
            popup.getMenu().add(0, MENU_REMOVE, 0, R.string.remove_from_queue);
        } else {
            popup.getMenu().add(0, MENU_PLAY_NEXT, 0, R.string.play_next);
            popup.getMenu().add(0, MENU_ADD_QUEUE, 1, R.string.add_to_queue);
        }
        popup.getMenu().add(0, MENU_FAVORITE, 2, store.isFavorite(track.id)
                ? R.string.remove_favorite : R.string.add_favorite);
        popup.getMenu().add(0, MENU_DOWNLOAD, 3, R.string.download);
        popup.setOnMenuItemClickListener(item -> {
            onMenuAction(item.getItemId(), track, position);
            return true;
        });
        popup.show();
    }

    private void onMenuAction(int action, Track track, int position) {
        if (action == MENU_DOWNLOAD) {
            download(track);
            return;
        }
        if (action == MENU_FAVORITE) {
            store.toggleFavorite(track);
            if (tab == R.id.tab_library) {
                showTab();
            }
            return;
        }
        if (controller == null) {
            return;
        }
        if (action == MENU_REMOVE) {
            if (position < controller.getMediaItemCount()
                    && controller.getMediaItemAt(position).mediaId.equals(track.id)) {
                controller.removeMediaItem(position);
            }
            return;
        }
        boolean wasEmpty = controller.getMediaItemCount() == 0;
        int index = action == MENU_PLAY_NEXT && !wasEmpty
                ? controller.getCurrentMediaItemIndex() + 1 : controller.getMediaItemCount();
        controller.addMediaItem(index, track.toMediaItem());
        if (wasEmpty) {
            controller.prepare();
            controller.play();
        }
        Toast.makeText(this, R.string.added_to_queue, Toast.LENGTH_SHORT).show();
    }
}