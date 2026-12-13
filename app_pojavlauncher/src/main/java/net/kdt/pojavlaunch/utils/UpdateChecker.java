package net.kdt.pojavlaunch.utils;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Checks GitHub releases (including pre-releases) for a newer CrazeLauncher release.
 * Matches the local release tag from assets/release.txt (currently v1) against the latest
 * non-draft GitHub release's release.txt/releases.txt asset (falling back to tag_name) and
 * shows a non-forced update notice when a newer version is available.
 */
public final class UpdateChecker {
    private static final String TAG = "UpdateChecker";
    private static final String RELEASES_API_URL =
            "https://api.github.com/repos/CrazeStudio/CrazeLauncher/releases?per_page=10";
    private static final String FALLBACK_RELEASES_URL =
            "https://github.com/CrazeStudio/CrazeLauncher/releases";
    private static final String DEFAULT_LOCAL_VERSION = "v1";
    private static final String PREFS_NAME = "craze_update_prefs";
    private static final String KEY_SKIPPED_TAG = "skipped_release_tag";
    private static final int TIMEOUT_MS = 6000;

    private static volatile boolean sCheckedThisSession = false;

    private UpdateChecker() {}

    public static void checkForUpdates(@NonNull Activity activity) {
        if (sCheckedThisSession) return;
        sCheckedThisSession = true;

        final Context appContext = activity.getApplicationContext();
        Thread worker = new Thread(() -> {
            try {
                String localVersion = readLocalVersion(appContext);
                ReleaseInfo latest = fetchLatestRelease();
                if (latest == null || latest.tag.isEmpty()) return;

                if (tagsMatch(localVersion, latest.tag)) return;

                SharedPreferences prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                String skippedTag = prefs.getString(KEY_SKIPPED_TAG, "");
                if (tagsMatch(skippedTag, latest.tag)) return;

                activity.runOnUiThread(() -> showUpdateDialog(activity, prefs, localVersion, latest));
            } catch (Throwable t) {
                Log.w(TAG, "Update check failed", t);
            }
        }, "CrazeUpdateChecker");
        worker.setDaemon(true);
        worker.start();
    }

    private static String readLocalVersion(@NonNull Context context) {
        try (InputStream is = context.getAssets().open("release.txt")) {
            String raw = readStream(is);
            ParsedReleaseTxt parsed = parseReleaseTxt(raw);
            if (!parsed.tag.isEmpty()) return parsed.tag;
        } catch (Exception e) {
            Log.d(TAG, "Using default local version", e);
        }
        return DEFAULT_LOCAL_VERSION;
    }

    @Nullable
    private static ReleaseInfo fetchLatestRelease() throws Exception {
        String json = httpGet(RELEASES_API_URL, true);
        if (json == null || json.isEmpty()) return null;

        JSONArray releases = new JSONArray(json);
        for (int i = 0; i < releases.length(); i++) {
            JSONObject release = releases.optJSONObject(i);
            if (release == null || release.optBoolean("draft", false)) continue;

            String apiTag = release.optString("tag_name", "").trim();
            boolean prerelease = release.optBoolean("prerelease", false);
            String htmlUrl = release.optString("html_url", FALLBACK_RELEASES_URL);
            String body = release.optString("body", "").trim();

            String releaseTxtUrl = findReleaseTxtAssetUrl(release.optJSONArray("assets"));
            String remoteTag = apiTag;
            String notes = body;

            if (releaseTxtUrl != null) {
                try {
                    String txtContent = httpGet(releaseTxtUrl, false);
                    ParsedReleaseTxt parsed = parseReleaseTxt(txtContent);
                    if (!parsed.tag.isEmpty()) {
                        remoteTag = parsed.tag;
                    }
                    if (!parsed.notes.isEmpty()) {
                        notes = parsed.notes;
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Failed to read release.txt asset, falling back to tag_name", e);
                }
            }

            if (remoteTag.isEmpty()) continue;
            return new ReleaseInfo(remoteTag, apiTag, prerelease, htmlUrl, notes);
        }
        return null;
    }

    @Nullable
    private static String findReleaseTxtAssetUrl(@Nullable JSONArray assets) {
        if (assets == null) return null;
        String fallbackUrl = null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.optJSONObject(i);
            if (asset == null) continue;
            String name = asset.optString("name", "").trim();
            String url = asset.optString("browser_download_url", "").trim();
            if (url.isEmpty()) continue;
            if ("release.txt".equalsIgnoreCase(name)) return url;
            if ("releases.txt".equalsIgnoreCase(name)) fallbackUrl = url;
        }
        return fallbackUrl;
    }

    private static ParsedReleaseTxt parseReleaseTxt(@Nullable String content) {
        if (content == null || content.trim().isEmpty()) {
            return new ParsedReleaseTxt("", "");
        }
        String[] lines = content.replace("\r\n", "\n").split("\n");
        String tag = "";
        StringBuilder notes = new StringBuilder();
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            if (tag.isEmpty()) {
                if (line.toLowerCase().startsWith("tag=")) {
                    tag = line.substring(4).trim();
                } else {
                    tag = line;
                }
            } else {
                if (notes.length() > 0) notes.append('\n');
                notes.append(line);
            }
        }
        return new ParsedReleaseTxt(tag, notes.toString());
    }

    private static boolean tagsMatch(@Nullable String a, @Nullable String b) {
        if (a == null || b == null) return false;
        return a.trim().equalsIgnoreCase(b.trim());
    }

    private static void showUpdateDialog(
            @NonNull Activity activity,
            @NonNull SharedPreferences prefs,
            @NonNull String currentVersion,
            @NonNull ReleaseInfo latest) {
        if (activity.isFinishing() || activity.isDestroyed()) return;

        String title = latest.prerelease
                ? "Pre-release Update Available"
                : "Update Available";

        StringBuilder msg = new StringBuilder();
        msg.append("Current version: ").append(currentVersion).append('\n');
        msg.append("Latest version: ").append(latest.tag);
        if (latest.prerelease) msg.append(" (Pre-release)");
        msg.append("\n\nA new release is available on GitHub. Updating is optional.");

        if (!latest.notes.isEmpty()) {
            String trimmedNotes = latest.notes.length() > 360
                    ? latest.notes.substring(0, 357).trim() + "..."
                    : latest.notes;
            msg.append("\n\n").append(trimmedNotes);
        }

        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setMessage(msg.toString())
                .setPositiveButton("Download", (dialog, which) -> {
                    try {
                        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(latest.htmlUrl));
                        activity.startActivity(intent);
                    } catch (Exception e) {
                        Log.w(TAG, "Unable to open release URL", e);
                    }
                })
                .setNeutralButton("Later", null)
                .setNegativeButton("Skip version", (dialog, which) ->
                        prefs.edit().putString(KEY_SKIPPED_TAG, latest.tag).apply())
                .setCancelable(true)
                .show();
    }

    @Nullable
    private static String httpGet(@NonNull String urlStr, boolean githubApi) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(TIMEOUT_MS);
        conn.setReadTimeout(TIMEOUT_MS);
        conn.setRequestMethod("GET");
        conn.setRequestProperty("User-Agent", "CrazeLauncher");
        if (githubApi) {
            conn.setRequestProperty("Accept", "application/vnd.github+json");
        }
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) return null;
            try (InputStream is = conn.getInputStream()) {
                return readStream(is);
            }
        } finally {
            conn.disconnect();
        }
    }

    private static String readStream(@NonNull InputStream is) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(line);
            }
        }
        return sb.toString();
    }

    private static final class ParsedReleaseTxt {
        final String tag;
        final String notes;

        ParsedReleaseTxt(String tag, String notes) {
            this.tag = tag;
            this.notes = notes;
        }
    }

    private static final class ReleaseInfo {
        final String tag;
        final String apiTag;
        final boolean prerelease;
        final String htmlUrl;
        final String notes;

        ReleaseInfo(String tag, String apiTag, boolean prerelease, String htmlUrl, String notes) {
            this.tag = tag;
            this.apiTag = apiTag;
            this.prerelease = prerelease;
            this.htmlUrl = htmlUrl;
            this.notes = notes;
        }
    }
}
