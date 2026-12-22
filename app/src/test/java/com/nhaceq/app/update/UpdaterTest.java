package com.nhaceq.app.update;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.Signature;

import androidx.test.core.app.ApplicationProvider;

import com.nhaceq.app.BuildConfig;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 23)
public class UpdaterTest {
    private static final String ABC_SHA256 =
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    private final Context context = ApplicationProvider.getApplicationContext();
    private final MockWebServer server = new MockWebServer();
    private Updater updater;

    @Before
    public void start() throws IOException {
        server.start();
        updater = new Updater(context, new OkHttpClient(), server.url("/latest").toString());
    }

    @After
    public void stop() throws IOException {
        server.shutdown();
    }

    private void release(String tag, int size, String digest) {
        server.enqueue(new MockResponse().setBody("{\"tag_name\":\"" + tag + "\",\"body\":\"Sửa lỗi\","
                + "\"assets\":[{\"name\":\"nguon.zip\"},{\"name\":\"NhacYoutubeEQ.apk\",\"size\":" + size
                + ",\"digest\":" + digest + ",\"browser_download_url\":\"" + server.url("/apk") + "\"}]}"));
    }

    @Test
    public void downloadsNewerRelease() throws Exception {
        release("v99.0", 3, "\"sha256:" + ABC_SHA256 + "\"");
        server.enqueue(new MockResponse().setBody("abc"));
        Release release = updater.check();
        assertEquals("99.0", release.version);
        assertEquals("Sửa lỗi", release.notes);
        int[] percent = {0};
        File apk = updater.download(release, p -> percent[0] = p);
        assertArrayEquals(new byte[]{'a', 'b', 'c'}, Files.readAllBytes(apk.toPath()));
        assertEquals(100, percent[0]);
    }

    private void verify(String packageName, int versionCode, String signature) throws IOException {
        PackageInfo info = new PackageInfo();
        info.packageName = packageName;
        info.versionCode = versionCode;
        info.signatures = new Signature[]{new Signature(signature)};
        File apk = new File(context.getCacheDir(), "update.apk");
        Shadows.shadowOf(context.getPackageManager()).setPackageArchiveInfo(apk.getPath(), info);
        updater.verify(apk);
    }

    @Test
    public void acceptsOnlyNewerApkOfThisAppWithSameKey() throws Exception {
        String app = context.getPackageName();
        PackageInfo installed = Shadows.shadowOf(context.getPackageManager())
                .getInternalMutablePackageInfo(app);
        installed.versionCode = 7;
        installed.signatures = new Signature[]{new Signature("aa")};
        verify(app, 8, "aa");
        assertThrows(IOException.class, () -> verify("com.khac", 8, "aa"));
        assertThrows(IOException.class, () -> verify(app, 7, "aa"));
        assertThrows(IOException.class, () -> verify(app, 8, "bb"));
    }

    @Test
    public void rejectsDamagedFile() throws Exception {
        release("v99.0", 3, "\"sha256:" + ABC_SHA256 + "\"");
        server.enqueue(new MockResponse().setBody("abd"));
        Release changed = updater.check();
        assertThrows(IOException.class, () -> updater.download(changed, p -> { }));
        release("v99.0", 4, "null");
        server.enqueue(new MockResponse().setBody("abc"));
        Release cut = updater.check();
        assertThrows(IOException.class, () -> updater.download(cut, p -> { }));
    }

    @Test
    public void ignoresCurrentVersionAndEmptyRepository() throws Exception {
        release("v" + BuildConfig.VERSION_NAME, 3, "null");
        assertNull(updater.check());
        server.enqueue(new MockResponse().setResponseCode(404));
        assertNull(updater.check());
        server.enqueue(new MockResponse().setResponseCode(500));
        assertThrows(IOException.class, updater::check);
    }

    @Test
    public void comparesVersionsByNumber() {
        assertTrue(Release.isNewer("1.10", "1.9"));
        assertTrue(Release.isNewer("2", "1.9.9"));
        assertTrue(Release.isNewer("1.6.1", "1.6"));
        assertFalse(Release.isNewer("1.6", "1.6.0"));
        assertFalse(Release.isNewer("1.5", "1.6"));
    }

    @Test
    public void installsWithRootOnlyWhenGranted() {
        List<String> log = new ArrayList<>();
        assertTrue(Updater.installWithRoot(command -> {
            log.add(String.join(" ", command));
            return log.size() == 1 ? "uid=0(root)" : "started\n";
        }, "/cache/update.apk", "com.nhaceq.app"));
        assertEquals(Arrays.asList("su -c id", "su -c cp /cache/update.apk /data/local/tmp/nhaceq-update.apk"
                + " && chmod 644 /data/local/tmp/nhaceq-update.apk && (sh -c 'pm install -r"
                + " /data/local/tmp/nhaceq-update.apk; rm -f /data/local/tmp/nhaceq-update.apk; am start -n"
                + " com.nhaceq.app/com.nhaceq.app.MainActivity' >/dev/null 2>&1 &) && echo started"), log);
        assertFalse(Updater.installWithRoot(command -> {
            throw new IOException("chưa root");
        }, "/cache/update.apk", "com.nhaceq.app"));
    }

    /** Tải thật từ một kho công khai có phát hành APK, kèm kiểm tra mã SHA-256. */
    @Test
    public void downloadsFromRealGitHub() throws Exception {
        assumeTrue(Boolean.getBoolean("live"));
        Updater github = new Updater(context, Updater.client(context),
                "https://api.github.com/repos/TeamNewPipe/NewPipe/releases/latest");
        Release release = Release.parse(Updater.client(context).newCall(new okhttp3.Request.Builder()
                .url("https://api.github.com/repos/TeamNewPipe/NewPipe/releases/latest").build())
                .execute().body().string());
        File apk = github.download(release, p -> { });
        assertEquals(release.size, apk.length());
        System.out.println("GitHub: " + release.version + ", " + release.size + " byte, sha256 "
                + release.sha256);
    }
}