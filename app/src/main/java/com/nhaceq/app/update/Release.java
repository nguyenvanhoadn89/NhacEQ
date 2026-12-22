package com.nhaceq.app.update;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Một bản phát hành trên GitHub có kèm tệp APK. */
public final class Release {
    public final String version;
    public final String notes;
    final String url;
    final long size;
    /** Mã SHA-256 dạng hex, rỗng nếu GitHub không cung cấp. */
    final String sha256;

    private Release(String version, String notes, String url, long size, String sha256) {
        this.version = version;
        this.notes = notes;
        this.url = url;
        this.size = size;
        this.sha256 = sha256;
    }

    /** Trả về null nếu bản phát hành không kèm APK. */
    @Nullable
    static Release parse(String json) throws JSONException {
        JSONObject release = new JSONObject(json);
        JSONArray assets = release.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            if (asset.getString("name").endsWith(".apk")) {
                String digest = asset.isNull("digest") ? "" : asset.optString("digest");
                return new Release(release.getString("tag_name").replaceFirst("^[vV]", ""),
                        release.isNull("body") ? "" : release.optString("body").trim(),
                        asset.getString("browser_download_url"), asset.getLong("size"),
                        digest.startsWith("sha256:") ? digest.substring(7) : "");
            }
        }
        return null;
    }

    /** So từng số một: 1.10 mới hơn 1.9. */
    static boolean isNewer(String version, String current) {
        String[] a = version.split("\\.");
        String[] b = current.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int difference = number(a, i) - number(b, i);
            if (difference != 0) {
                return difference > 0;
            }
        }
        return false;
    }

    private static int number(String[] parts, int index) {
        String digits = index < parts.length ? parts[index].replaceAll("\\D.*", "") : "";
        return digits.isEmpty() || digits.length() > 9 ? 0 : Integer.parseInt(digits);
    }
}