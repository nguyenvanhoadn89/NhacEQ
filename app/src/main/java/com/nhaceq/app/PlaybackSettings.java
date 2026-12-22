package com.nhaceq.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Chế độ phát (video hoặc chỉ nghe nhạc) và chất lượng video. */
public final class PlaybackSettings {
    public static final int[] QUALITIES = {240, 360, 480, 720};
    private static final int DEFAULT_QUALITY = 480;

    private PlaybackSettings() {
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("playback", Context.MODE_PRIVATE);
    }

    public static boolean isVideo(Context context) {
        return prefs(context).getBoolean("video", false);
    }

    public static void setVideo(Context context, boolean video) {
        prefs(context).edit().putBoolean("video", video).apply();
    }

    /** Chiều cao video tối đa, tính bằng điểm ảnh. */
    public static int quality(Context context) {
        return prefs(context).getInt("quality", DEFAULT_QUALITY);
    }

    public static void setQuality(Context context, int quality) {
        prefs(context).edit().putInt("quality", quality).apply();
    }
}