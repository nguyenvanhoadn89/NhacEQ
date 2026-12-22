package com.nhaceq.app.update;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.nhaceq.app.BuildConfig;
import com.nhaceq.app.R;

import java.io.File;
import java.io.IOException;

/** Hỏi người dùng rồi tải và cài bản mới. */
public final class UpdatePrompt {
    /** Cài bằng root thường xong trong vài giây; quá hạn thì chuyển sang trình cài đặt thường. */
    private static final long ROOT_INSTALL_MS = 90_000;
    /** Mỗi lần mở app chỉ tự kiểm tra một lần. */
    private static boolean checked;

    private final Activity activity;
    @Nullable
    private Thread worker;
    @Nullable
    private AlertDialog dialog;

    public UpdatePrompt(Activity activity) {
        this.activity = activity;
    }

    /** Kiểm tra khi mở app: không có bản mới hoặc lỗi mạng thì im lặng. */
    public void checkOnce() {
        if (!checked && Updater.isEnabled()) {
            check(false);
        }
    }

    /** Người dùng tự bấm kiểm tra: luôn báo kết quả. */
    public void checkNow() {
        Toast.makeText(activity, R.string.update_checking, Toast.LENGTH_SHORT).show();
        check(true);
    }

    private void check(boolean manual) {
        if (worker != null && worker.isAlive()) {
            return;
        }
        run(() -> {
            try {
                Release release = Updater.create(activity).check();
                checked = true;
                post(() -> {
                    if (release != null) {
                        ask(release);
                    } else if (manual) {
                        toast(R.string.update_none);
                    }
                });
            } catch (IOException e) {
                android.util.Log.w("UpdatePrompt", "Không kiểm tra được bản mới", e);
                if (manual) {
                    post(() -> toast(R.string.update_check_failed));
                }
            }
        });
    }

    private void ask(Release release) {
        String current = activity.getString(R.string.update_current, BuildConfig.VERSION_NAME);
        show(new MaterialAlertDialogBuilder(activity)
                .setTitle(activity.getString(R.string.update_available, release.version))
                .setMessage(release.notes.isEmpty() ? current : current + "\n\n" + release.notes)
                .setPositiveButton(R.string.update_install, (d, which) -> install(release))
                .setNegativeButton(R.string.later, null));
    }

    private void install(Release release) {
        // Xoay màn hình sẽ tạo lại trang và làm đứt việc tải
        activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LOCKED);
        show(new MaterialAlertDialogBuilder(activity)
                .setTitle(activity.getString(R.string.update_available, release.version))
                .setMessage(activity.getString(R.string.update_downloading, 0))
                .setCancelable(false)
                .setNegativeButton(R.string.cancel, (d, which) -> stop()));
        run(() -> {
            try {
                Updater updater = Updater.create(activity);
                int[] shown = {0};
                File apk = updater.download(release, percent -> {
                    if (percent != shown[0]) {
                        shown[0] = percent;
                        message(activity.getString(R.string.update_downloading, percent));
                    }
                });
                updater.verify(apk);
                message(activity.getString(R.string.update_installing));
                if (updater.installWithRoot(apk)) {
                    Thread.sleep(ROOT_INSTALL_MS); // cài xong thì app bị đóng ngay tại đây
                }
                updater.installWithSystem(apk);
                post(this::finish);
            } catch (InterruptedException e) {
                // người dùng đã huỷ
            } catch (IOException e) {
                if (Thread.currentThread().isInterrupted()) {
                    return;
                }
                android.util.Log.e("UpdatePrompt", "Cập nhật thất bại", e);
                post(() -> {
                    finish();
                    toast(R.string.update_failed);
                });
            }
        });
    }

    /** Dừng việc đang làm, gọi khi đóng trang. */
    public void stop() {
        if (worker != null) {
            worker.interrupt();
        }
        finish();
    }

    private void finish() {
        if (dialog != null) {
            dialog.dismiss();
            dialog = null;
        }
        activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
    }

    private void show(MaterialAlertDialogBuilder builder) {
        dialog = builder.show();
    }

    private void message(String text) {
        post(() -> {
            if (dialog != null) {
                dialog.setMessage(text);
            }
        });
    }

    private void toast(int text) {
        Toast.makeText(activity, text, Toast.LENGTH_LONG).show();
    }

    private void run(Runnable task) {
        worker = new Thread(task, "update");
        worker.start();
    }

    private void post(Runnable task) {
        activity.runOnUiThread(() -> {
            if (!activity.isDestroyed()) {
                task.run();
            }
        });
    }
}