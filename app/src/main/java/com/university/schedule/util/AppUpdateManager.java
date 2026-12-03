package com.university.schedule.util;

import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.university.schedule.BuildConfig;
import com.university.schedule.R;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * In-app updater backed by GitHub Releases API.
 * Queries latest release, compares semver tags, rate-limits background checks to 48 hours,
 * downloads APK via DownloadManager (with OkHttp cache fallback), and launches system installer via FileProvider.
 */
public final class AppUpdateManager {

    private static final String TAG = "AppUpdateManager";
    public static final String GITHUB_LATEST_RELEASE_URL =
            "https://api.github.com/repos/Lowstil/xRSATUx-Schedule/releases/latest";
    public static final String GITHUB_RELEASES_PAGE_URL =
            "https://github.com/Lowstil/xRSATUx-Schedule/releases";
    public static final long AUTO_CHECK_INTERVAL_MS = 48L * 60L * 60L * 1000L;
    private static final long MAX_APK_BYTES = 150L * 1024L * 1024L;

    private static volatile ExecutorService executor;
    private static volatile Handler mainHandler;
    private static volatile OkHttpClient httpClient;

    private AppUpdateManager() {
    }

    private static ExecutorService getExecutor() {
        if (executor == null) {
            synchronized (AppUpdateManager.class) {
                if (executor == null) {
                    executor = Executors.newSingleThreadExecutor();
                }
            }
        }
        return executor;
    }

    private static void postToMain(@NonNull Runnable action) {
        if (mainHandler == null) {
            synchronized (AppUpdateManager.class) {
                if (mainHandler == null) {
                    mainHandler = new Handler(Looper.getMainLooper());
                }
            }
        }
        mainHandler.post(action);
    }

    public static final class ReleaseInfo {
        public final String tagName;
        public final String releaseName;
        public final String changelog;
        public final String apkDownloadUrl;
        public final String apkFileName;
        public final long apkSizeBytes;
        public final String htmlUrl;

        public ReleaseInfo(
                @NonNull String tagName,
                @Nullable String releaseName,
                @Nullable String changelog,
                @Nullable String apkDownloadUrl,
                @Nullable String apkFileName,
                long apkSizeBytes,
                @Nullable String htmlUrl) {
            this.tagName = tagName;
            this.releaseName = releaseName != null ? releaseName : "";
            this.changelog = changelog != null ? changelog : "";
            this.apkDownloadUrl = apkDownloadUrl != null ? apkDownloadUrl : "";
            this.apkFileName = apkFileName != null ? apkFileName : "";
            this.apkSizeBytes = Math.max(0L, apkSizeBytes);
            this.htmlUrl = (htmlUrl != null && !htmlUrl.trim().isEmpty())
                    ? htmlUrl.trim() : GITHUB_RELEASES_PAGE_URL;
        }

        public boolean hasApkAsset() {
            return !apkDownloadUrl.isEmpty();
        }

        @NonNull
        public String getDisplayVersion() {
            String trimmed = tagName.trim();
            if (trimmed.startsWith("v") || trimmed.startsWith("V")) {
                return "v" + trimmed.substring(1);
            }
            return "v" + trimmed;
        }
    }

    public interface CheckCallback {
        void onUpdateAvailable(@NonNull ReleaseInfo release);

        void onUpToDate();

        void onError(@NonNull String message);
    }

    private static OkHttpClient getHttpClient() {
        if (httpClient == null) {
            synchronized (AppUpdateManager.class) {
                if (httpClient == null) {
                    httpClient = new OkHttpClient.Builder()
                            .connectTimeout(8, TimeUnit.SECONDS)
                            .readTimeout(10, TimeUnit.SECONDS)
                            .writeTimeout(10, TimeUnit.SECONDS)
                            .callTimeout(15, TimeUnit.SECONDS)
                            .followRedirects(true)
                            .build();
                }
            }
        }
        return httpClient;
    }

    /**
     * Checks GitHub Releases for a newer version.
     *
     * @param context  any context (application context is retained)
     * @param manual   true when triggered by user in Settings (bypasses 48h rate limit and skipped version)
     * @param callback results delivered on the main thread
     */
    public static void checkForUpdate(
            @NonNull Context context,
            boolean manual,
            @NonNull CheckCallback callback) {
        final Context appCtx = context.getApplicationContext();
        getExecutor().execute(() -> {
            PrefsManager prefs = new PrefsManager(appCtx);
            long now = System.currentTimeMillis();
            if (!manual && !shouldAutoCheck(prefs.getLastUpdateCheckTs(), now)) {
                return;
            }
            prefs.setLastUpdateCheckTs(now);

            Request request = new Request.Builder()
                    .url(GITHUB_LATEST_RELEASE_URL)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "xRSATUx-Schedule/" + BuildConfig.VERSION_NAME)
                    .build();

            try (Response response = getHttpClient().newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    postError(callback, "GitHub API HTTP " + response.code());
                    return;
                }
                ResponseBody body = response.body();
                if (body == null) {
                    postError(callback, "Пустой ответ от сервера обновлений");
                    return;
                }
                String json = body.string();
                ReleaseInfo release = parseReleaseJson(json);
                if (release == null) {
                    postError(callback, "Не удалось разобрать данные релиза");
                    return;
                }

                if (!isNewerVersion(BuildConfig.VERSION_NAME, release.tagName)) {
                    postUpToDate(callback);
                    return;
                }

                if (!manual && isVersionSkipped(prefs.getSkippedUpdateVersion(), release.tagName)) {
                    postUpToDate(callback);
                    return;
                }

                postToMain(() -> callback.onUpdateAvailable(release));
            } catch (Exception e) {
                Log.w(TAG, "Update check failed: " + e.getMessage());
                postError(callback, "Не удалось проверить обновления. Проверьте интернет.");
            }
        });
    }

    private static void postUpToDate(@NonNull CheckCallback callback) {
        postToMain(callback::onUpToDate);
    }

    private static void postError(@NonNull CheckCallback callback, @NonNull String message) {
        postToMain(() -> callback.onError(message));
    }

    /**
     * Downloads the release APK using Android DownloadManager (or OkHttp fallback) and triggers package installation.
     */
    public static void downloadAndInstall(@NonNull Context context, @NonNull ReleaseInfo release) {
        final Context appCtx = context.getApplicationContext();
        if (!release.hasApkAsset()) {
            openReleasePageInBrowser(appCtx, release.htmlUrl);
            return;
        }

        String safeFileName = sanitizeApkFileName(release.apkFileName, release.tagName);
        DownloadManager dm = (DownloadManager) appCtx.getSystemService(Context.DOWNLOAD_SERVICE);
        File extDownloadsDir = appCtx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);

        if (dm != null && extDownloadsDir != null) {
            try {
                File targetFile = new File(extDownloadsDir, safeFileName);
                if (targetFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    targetFile.delete();
                }

                DownloadManager.Request req = new DownloadManager.Request(Uri.parse(release.apkDownloadUrl))
                        .setTitle("Расписание РГАТУ " + release.getDisplayVersion())
                        .setDescription("Загрузка обновления")
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        .setMimeType("application/vnd.android.package-archive")
                        .setDestinationInExternalFilesDir(appCtx, Environment.DIRECTORY_DOWNLOADS, safeFileName);

                final long downloadId = dm.enqueue(req);
                registerDownloadReceiver(appCtx, dm, downloadId, targetFile, release.htmlUrl);
                Toast.makeText(appCtx, R.string.update_download_started, Toast.LENGTH_SHORT).show();
                return;
            } catch (Exception e) {
                Log.w(TAG, "DownloadManager failed, falling back to direct stream: " + e.getMessage());
            }
        }

        // Fallback: stream APK to cache/updates/ via OkHttp
        Toast.makeText(appCtx, R.string.update_download_started, Toast.LENGTH_SHORT).show();
        getExecutor().execute(() -> downloadViaOkHttpAndInstall(appCtx, release, safeFileName));
    }

    private static void registerDownloadReceiver(
            @NonNull Context appCtx,
            @NonNull DownloadManager dm,
            long downloadId,
            @NonNull File expectedFile,
            @NonNull String fallbackUrl) {
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context ctx, Intent intent) {
                long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L);
                if (id != downloadId) return;
                try {
                    appCtx.unregisterReceiver(this);
                } catch (Exception ignored) {
                }

                DownloadManager.Query query = new DownloadManager.Query().setFilterById(downloadId);
                try (Cursor cursor = dm.query(query)) {
                    if (cursor != null && cursor.moveToFirst()) {
                        int statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS);
                        int status = statusIdx >= 0 ? cursor.getInt(statusIdx) : DownloadManager.STATUS_FAILED;
                        if (status == DownloadManager.STATUS_SUCCESSFUL && expectedFile.exists()) {
                            installApkFile(appCtx, expectedFile, fallbackUrl);
                            return;
                        }
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Failed querying DownloadManager status: " + e.getMessage());
                }

                postToMain(() ->
                        Toast.makeText(appCtx, R.string.update_download_failed, Toast.LENGTH_LONG).show());
            }
        };

        ContextCompat.registerReceiver(
                appCtx,
                receiver,
                new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
                ContextCompat.RECEIVER_EXPORTED
        );
    }

    private static void downloadViaOkHttpAndInstall(
            @NonNull Context appCtx,
            @NonNull ReleaseInfo release,
            @NonNull String safeFileName) {
        File updatesDir = new File(appCtx.getCacheDir(), "updates");
        if (!updatesDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            updatesDir.mkdirs();
        }
        File targetFile = new File(updatesDir, safeFileName);
        File tmpFile = new File(updatesDir, safeFileName + ".tmp");

        OkHttpClient downloadClient = getHttpClient().newBuilder()
                .readTimeout(60, TimeUnit.SECONDS)
                .callTimeout(120, TimeUnit.SECONDS)
                .build();

        Request req = new Request.Builder()
                .url(release.apkDownloadUrl)
                .header("User-Agent", "xRSATUx-Schedule/" + BuildConfig.VERSION_NAME)
                .build();

        try (Response resp = downloadClient.newCall(req).execute()) {
            if (!resp.isSuccessful() || resp.body() == null) {
                throw new IOException("HTTP " + resp.code());
            }
            long total = 0L;
            try (InputStream is = resp.body().byteStream();
                 OutputStream os = new FileOutputStream(tmpFile)) {
                byte[] buf = new byte[8192];
                int len;
                while ((len = is.read(buf)) != -1) {
                    total += len;
                    if (total > MAX_APK_BYTES) {
                        throw new IOException("APK exceeds max allowed size");
                    }
                    os.write(buf, 0, len);
                }
                os.flush();
            }
            if (targetFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                targetFile.delete();
            }
            if (!tmpFile.renameTo(targetFile)) {
                throw new IOException("Failed to finalize APK file");
            }
            postToMain(() -> installApkFile(appCtx, targetFile, release.htmlUrl));
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            tmpFile.delete();
            Log.w(TAG, "Direct APK download failed: " + e.getMessage());
            postToMain(() ->
                    Toast.makeText(appCtx, R.string.update_download_failed, Toast.LENGTH_LONG).show());
        }
    }

    private static void installApkFile(
            @NonNull Context appCtx,
            @NonNull File apkFile,
            @NonNull String fallbackUrl) {
        try {
            Uri apkUri = FileProvider.getUriForFile(
                    appCtx,
                    appCtx.getPackageName() + ".fileprovider",
                    apkFile
            );
            Intent installIntent = new Intent(Intent.ACTION_VIEW);
            installIntent.setDataAndType(apkUri, "application/vnd.android.package-archive");
            installIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            appCtx.startActivity(installIntent);
        } catch (Exception e) {
            Log.w(TAG, "Failed to launch APK installer: " + e.getMessage());
            openReleasePageInBrowser(appCtx, fallbackUrl);
        }
    }

    private static void openReleasePageInBrowser(@NonNull Context appCtx, @NonNull String url) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            appCtx.startActivity(intent);
        } catch (Exception e) {
            postToMain(() ->
                    Toast.makeText(appCtx, "Не удалось открыть страницу релиза", Toast.LENGTH_SHORT).show());
        }
    }

    @NonNull
    static String sanitizeApkFileName(@Nullable String rawName, @Nullable String tagName) {
        String candidate = (rawName != null && !rawName.trim().isEmpty())
                ? rawName.trim()
                : "xRSATUx-Schedule-" + (tagName != null ? tagName.trim() : "update") + ".apk";
        candidate = candidate.replaceAll("[^A-Za-z0-9._-]", "_");
        if (!candidate.toLowerCase(Locale.ROOT).endsWith(".apk")) {
            candidate = candidate + ".apk";
        }
        return candidate;
    }

    // -------------------------------------------------------------------------
    // Pure-Java testable logic
    // -------------------------------------------------------------------------

    public static boolean shouldAutoCheck(long lastCheckTs, long nowMs) {
        if (lastCheckTs <= 0L) return true;
        return (nowMs - lastCheckTs) >= AUTO_CHECK_INTERVAL_MS;
    }

    public static boolean isVersionSkipped(@Nullable String skippedVersion, @Nullable String remoteTag) {
        if (skippedVersion == null || remoteTag == null) return false;
        String s = normalizeTag(skippedVersion);
        String r = normalizeTag(remoteTag);
        if (s.isEmpty() || r.isEmpty()) return false;
        if (s.equalsIgnoreCase(r)) return true;
        ParsedVersion ps = parseVersion(s);
        ParsedVersion pr = parseVersion(r);
        return ps != null && pr != null && compareParsed(ps, pr) == 0;
    }

    /**
     * Returns true iff {@code remote} is strictly newer than {@code current} according to semver rules.
     * Returns false for null, empty, or malformed version strings.
     */
    public static boolean isNewerVersion(@Nullable String current, @Nullable String remote) {
        ParsedVersion cur = parseVersion(current);
        ParsedVersion rem = parseVersion(remote);
        if (cur == null || rem == null) {
            return false;
        }
        return compareParsed(rem, cur) > 0;
    }

    /**
     * Parses a GitHub Release JSON payload and extracts tag, release name, changelog, and first .apk asset.
     */
    @Nullable
    public static ReleaseInfo parseReleaseJson(@Nullable String json) {
        if (json == null || json.trim().isEmpty()) {
            return null;
        }
        try {
            JSONObject obj = new JSONObject(json);
            String tagName = obj.optString("tag_name", "").trim();
            if (tagName.isEmpty()) {
                return null;
            }
            String releaseName = obj.optString("name", "").trim();
            String body = obj.optString("body", "");
            String htmlUrl = obj.optString("html_url", GITHUB_RELEASES_PAGE_URL);

            String apkUrl = "";
            String apkName = "";
            long apkSize = 0L;

            JSONArray assets = obj.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject asset = assets.optJSONObject(i);
                    if (asset == null) continue;
                    String name = asset.optString("name", "").trim();
                    String downloadUrl = asset.optString("browser_download_url", "").trim();
                    if (!downloadUrl.isEmpty() && name.toLowerCase(Locale.ROOT).endsWith(".apk")) {
                        apkName = name;
                        apkUrl = downloadUrl;
                        apkSize = asset.optLong("size", 0L);
                        break;
                    }
                }
            }

            return new ReleaseInfo(tagName, releaseName, body, apkUrl, apkName, apkSize, htmlUrl);
        } catch (Exception e) {
            return null;
        }
    }

    @NonNull
    public static String formatFileSize(long bytes) {
        if (bytes <= 0L) return "";
        if (bytes < 1024L) {
            return bytes + " Б";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024.0) {
            return String.format(Locale.US, "%.0f КБ", kb);
        }
        double mb = kb / 1024.0;
        return String.format(Locale.US, "%.1f МБ", mb);
    }

    @NonNull
    public static String formatChangelog(@Nullable String rawBody) {
        if (rawBody == null || rawBody.trim().isEmpty()) {
            return "";
        }
        String[] lines = rawBody.replace("\r\n", "\n").split("\n");
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') {
                    sb.append('\n');
                }
                continue;
            }
            if (trimmed.startsWith("### ")) {
                trimmed = trimmed.substring(4).trim();
            } else if (trimmed.startsWith("## ")) {
                trimmed = trimmed.substring(3).trim();
            } else if (trimmed.startsWith("# ")) {
                trimmed = trimmed.substring(2).trim();
            } else if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
                trimmed = "• " + trimmed.substring(2).trim();
            }
            trimmed = trimmed.replace("**", "").replace("__", "");
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(trimmed);
        }
        return sb.toString().trim();
    }

    private static String normalizeTag(@NonNull String raw) {
        String s = raw.trim();
        if (s.startsWith("v") || s.startsWith("V")) {
            s = s.substring(1).trim();
        }
        return s;
    }

    private static final class ParsedVersion {
        final int[] numbers;
        @Nullable
        final String[] prerelease;

        ParsedVersion(int[] numbers, @Nullable String[] prerelease) {
            this.numbers = numbers;
            this.prerelease = prerelease;
        }
    }

    @Nullable
    private static ParsedVersion parseVersion(@Nullable String raw) {
        if (raw == null) return null;
        String s = normalizeTag(raw);
        if (s.isEmpty()) return null;

        // Strip build metadata (+...)
        int plusIdx = s.indexOf('+');
        if (plusIdx >= 0) {
            s = s.substring(0, plusIdx);
        }

        // Split prerelease (-...)
        String corePart = s;
        String[] prereleaseParts = null;
        int dashIdx = s.indexOf('-');
        if (dashIdx >= 0) {
            corePart = s.substring(0, dashIdx);
            String pre = s.substring(dashIdx + 1).trim();
            if (pre.isEmpty()) {
                return null;
            }
            prereleaseParts = pre.split("\\.");
        }

        if (corePart.isEmpty()) return null;
        String[] segments = corePart.split("\\.", -1);
        List<Integer> nums = new ArrayList<>(segments.length);
        for (String seg : segments) {
            if (seg.isEmpty()) return null;
            for (int i = 0; i < seg.length(); i++) {
                char c = seg.charAt(i);
                if (c < '0' || c > '9') return null;
            }
            try {
                nums.add(Integer.parseInt(seg));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        int[] arr = new int[nums.size()];
        for (int i = 0; i < nums.size(); i++) {
            arr[i] = nums.get(i);
        }
        return new ParsedVersion(arr, prereleaseParts);
    }

    private static int compareParsed(@NonNull ParsedVersion a, @NonNull ParsedVersion b) {
        int maxLen = Math.max(a.numbers.length, b.numbers.length);
        for (int i = 0; i < maxLen; i++) {
            int va = i < a.numbers.length ? a.numbers[i] : 0;
            int vb = i < b.numbers.length ? b.numbers[i] : 0;
            if (va != vb) {
                return Integer.compare(va, vb);
            }
        }
        // Core versions are equal; compare prerelease per semver
        if (a.prerelease == null && b.prerelease == null) return 0;
        if (a.prerelease == null) return 1;  // release > prerelease
        if (b.prerelease == null) return -1; // prerelease < release

        int minPre = Math.min(a.prerelease.length, b.prerelease.length);
        for (int i = 0; i < minPre; i++) {
            String pa = a.prerelease[i];
            String pb = b.prerelease[i];
            if (pa.equals(pb)) continue;
            boolean aNum = isAllDigits(pa);
            boolean bNum = isAllDigits(pb);
            if (aNum && bNum) {
                try {
                    return Long.compare(Long.parseLong(pa), Long.parseLong(pb));
                } catch (NumberFormatException ignored) {
                }
            }
            if (aNum != bNum) {
                return aNum ? -1 : 1;
            }
            return pa.compareToIgnoreCase(pb);
        }
        return Integer.compare(a.prerelease.length, b.prerelease.length);
    }

    private static boolean isAllDigits(@NonNull String s) {
        if (s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }
}
