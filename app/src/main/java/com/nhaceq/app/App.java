package com.nhaceq.app;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.nhaceq.app.time.ClockTrustManager;

import javax.net.ssl.HttpsURLConnection;

public final class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        // Ảnh bìa (Glide, thông báo) tải bằng HttpsURLConnection: cũng phải chạy được khi giờ máy sai
        HttpsURLConnection.setDefaultSSLSocketFactory(ClockTrustManager.INSTANCE.socketFactory());
        if (Build.VERSION.SDK_INT >= 35) {
            registerActivityLifecycleCallbacks(new SystemBarPadding());
        }
    }

    /** Từ Android 15 giao diện nằm dưới thanh hệ thống: chừa lề, trừ màn hình video toàn cảnh. */
    @RequiresApi(35)
    private static final class SystemBarPadding implements ActivityLifecycleCallbacks {
        @Override
        public void onActivityPostCreated(@NonNull Activity activity, @Nullable Bundle state) {
            if (activity instanceof VideoActivity) {
                return;
            }
            ViewCompat.setOnApplyWindowInsetsListener(activity.findViewById(android.R.id.content),
                    (view, insets) -> {
                        Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                                | WindowInsetsCompat.Type.displayCutout());
                        view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                        return WindowInsetsCompat.CONSUMED;
                    });
        }

        @Override
        public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {
        }

        @Override
        public void onActivityStarted(@NonNull Activity activity) {
        }

        @Override
        public void onActivityResumed(@NonNull Activity activity) {
        }

        @Override
        public void onActivityPaused(@NonNull Activity activity) {
        }

        @Override
        public void onActivityStopped(@NonNull Activity activity) {
        }

        @Override
        public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) {
        }

        @Override
        public void onActivityDestroyed(@NonNull Activity activity) {
        }
    }
}