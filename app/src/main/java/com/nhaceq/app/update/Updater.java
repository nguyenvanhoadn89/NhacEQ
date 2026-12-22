package com.nhaceq.app.update;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.annotation.Nullable;
import androidx.core.content.pm.PackageInfoCompat;

import com.nhaceq.app.BuildConfig;
import com.nhaceq.app.R;
import com.nhaceq.app.root.RootShell;
import com.nhaceq.app.time.ClockTrustManager;
import com.nhaceq.app.yt.HttpDownloader;

import org.json.JSONException;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Tìm, tải và cài bản mới từ GitHub Releases. Mọi hàm đều chặn, không gọi trên luồng giao diện. */
public final class Updater {
    public interface Progress {
        void onProgress(int percent);
    }

    private static final String ROOT_APK = "/data/local/tmp/nhaceq-update.apk";

    private final Context context;
    private final OkHttpClient client;
    private final String api;

    Updater(Context context, OkHttpClient client, String api) {
        this.context = context;
        this.client = client;
        this.api = api;
    }

    public static Updater create(Context context) throws IOException {
        return new Updater(context, client(context),
                "https://api.github.com/repos/" + BuildConfig.UPDATE_REPO + "/releases/latest");
    }

    /** False khi bản build không khai báo kho GitHub. */
    public static boolean isEnabled() {
        return !BuildConfig.UPDATE_REPO.isEmpty();
    }

    /** GitHub dùng chứng chỉ gốc mà Android 6 không có nên phải mang theo. */
    static OkHttpClient client(Context context) throws IOException {
        try (InputStream roots = context.getResources().openRawResource(R.raw.update_roots)) {
            ClockTrustManager trust = ClockTrustManager.withRoots(roots);
            return HttpDownloader.CLIENT.newBuilder()
                    .sslSocketFactory(trust.socketFactory(), trust).build();
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        }
    }

    /** Bản mới hơn bản đang chạy, null nếu không có. */
    @Nullable
    public Release check() throws IOException {
        Request request = new Request.Builder().url(api)
                .header("Accept", "application/vnd.github+json").build();
        try (Response response = client.newCall(request).execute()) {
            if (response.code() == 404) {
                return null; // chưa phát hành bản nào
            }
            if (!response.isSuccessful()) {
                throw new IOException("GitHub trả về HTTP " + response.code());
            }
            Release release = Release.parse(response.body().string());
            return release != null && Release.isNewer(release.version, BuildConfig.VERSION_NAME)
                    ? release : null;
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    /** Tải APK về bộ nhớ đệm và đối chiếu mã SHA-256. Ngắt luồng để huỷ. */
    public File download(Release release, Progress progress) throws IOException {
        File apk = new File(context.getCacheDir(), "update.apk");
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        long total = 0;
        try (Response response = client.newCall(
                new Request.Builder().url(release.url).build()).execute();
             OutputStream out = new FileOutputStream(apk)) {
            if (!response.isSuccessful()) {
                throw new IOException("GitHub trả về HTTP " + response.code());
            }
            InputStream in = response.body().byteStream();
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = in.read(buffer)) > 0) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedIOException();
                }
                out.write(buffer, 0, count);
                digest.update(buffer, 0, count);
                total += count;
                progress.onProgress((int) Math.min(100, total * 100 / Math.max(1, release.size)));
            }
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) {
            hex.append(String.format("%02x", b));
        }
        if (total != release.size
                || !release.sha256.isEmpty() && !release.sha256.equalsIgnoreCase(hex.toString())) {
            apk.delete();
            throw new IOException("Tệp cập nhật bị hỏng");
        }
        return apk;
    }

    /** Báo lỗi sớm nếu APK không phải bản mới của chính app này. Hệ thống vẫn kiểm tra lại khi cài. */
    @SuppressWarnings("deprecation") // cách mới cần Android 9
    public void verify(File apk) throws IOException {
        PackageManager packages = context.getPackageManager();
        PackageInfo update = packages.getPackageArchiveInfo(apk.getPath(), PackageManager.GET_SIGNATURES);
        PackageInfo current;
        try {
            current = packages.getPackageInfo(context.getPackageName(), PackageManager.GET_SIGNATURES);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IOException(e);
        }
        if (update == null || !update.packageName.equals(current.packageName)
                || PackageInfoCompat.getLongVersionCode(update)
                <= PackageInfoCompat.getLongVersionCode(current)) {
            throw new IOException("APK không phải bản mới của app");
        }
        if (update.signatures != null && !Arrays.equals(update.signatures, current.signatures)) {
            throw new IOException("APK ký bằng khoá khác");
        }
    }

    /**
     * Cài thẳng bằng root rồi tự mở lại app. Trả về false nếu không có root. Khi cài thành công, hệ
     * thống sẽ đóng app nên việc cài phải chạy tách khỏi app.
     */
    public boolean installWithRoot(File apk) {
        return installWithRoot(RootShell::execute, apk.getPath(), context.getPackageName());
    }

    static boolean installWithRoot(RootShell.Shell shell, String apk, String packageName) {
        RootShell root = RootShell.request(shell);
        // Chép ra ngoài vì trình cài đặt của hệ thống không đọc được thư mục riêng của app
        return root != null && root.run("cp " + apk + " " + ROOT_APK + " && chmod 644 " + ROOT_APK
                + " && (sh -c 'pm install -r " + ROOT_APK + "; rm -f " + ROOT_APK
                + "; am start -n " + packageName + "/com.nhaceq.app.MainActivity'"
                + " >/dev/null 2>&1 &) && echo started").contains("started");
    }

    /** Giao cho trình cài đặt của Android, người dùng phải bấm đồng ý. */
    public void installWithSystem(File apk) throws IOException {
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(context.getPackageName());
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(apk);
                 OutputStream out = session.openWrite("base.apk", 0, apk.length())) {
                byte[] buffer = new byte[64 * 1024];
                int count;
                while ((count = in.read(buffer)) > 0) {
                    out.write(buffer, 0, count);
                }
                session.fsync(out);
            }
            // Hệ thống phải điền thêm kết quả vào intent nên không được để bất biến
            session.commit(PendingIntent.getBroadcast(context, id,
                    new Intent(context, InstallReceiver.class), PendingIntent.FLAG_UPDATE_CURRENT
                            | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0))
                    .getIntentSender());
        }
    }
}