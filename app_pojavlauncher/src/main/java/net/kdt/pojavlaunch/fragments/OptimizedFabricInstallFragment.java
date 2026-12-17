package net.kdt.pojavlaunch.fragments;

import android.app.Activity;
import android.text.TextUtils;
import android.util.Log;

import com.kdt.mcgui.ProgressLayout;

import git.artdeell.mojo.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.instances.Instances;
import net.kdt.pojavlaunch.modloaders.FabriclikeUtils;
import net.kdt.pojavlaunch.utils.CrazeSmartAdjuster;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Fabric instance pre-configured with verified performance mods and device-tuned options.txt. */
public class OptimizedFabricInstallFragment extends FabriclikeInstallFragment {
    public static final String TAG = "OptimizedFabricInstallFragment";
    private static final int MAX_RETRIES = 3;

    /** Modrinth project slugs. */
    private static final String[] MODS = {
            "fabric-api", "sodium", "lithium", "ferrite-core", "immediatelyfast",
            "entityculling", "modernfix", "dynamic-fps", "moreculling", "cloth-config"
    };

    public OptimizedFabricInstallFragment() {
        super(FabriclikeUtils.FABRIC_UTILS, TAG);
    }

    @Override
    protected String getInstanceName(String gameVersion) {
        return "OptimizedFabric " + gameVersion;
    }

    @Override
    protected void onInstanceCreated(Instance instance, String gameVersion) throws IOException {
        Activity activity = getActivity();
        // Sodium refuses to start on Pojav-based launchers unless this check is turned off
        instance.jvmArgs = "-Dsodium.checks.issue2561=false";
        instance.argsMode = Instance.ARGS_MODE_MERGE_DEFAULT_FIRST;
        instance.write();
        Instances.setSelectedInstance(instance);

        File gameDir = instance.getGameDirectory();
        File modsDir = new File(gameDir, "mods");
        if (!modsDir.isDirectory() && !modsDir.mkdirs()) {
            throw new IOException("Could not create the mods folder");
        }

        // Pre-tune Minecraft options.txt for this device
        if (activity != null) {
            CrazeSmartAdjuster.applyOptimalOptions(activity, gameDir, CrazeSmartAdjuster.Profile.AUTO);
        }

        ArrayDeque<String> queue = new ArrayDeque<>(Arrays.asList(MODS));
        Set<String> done = new HashSet<>();
        List<String> skipped = new ArrayList<>();
        int processed = 0;
        try {
            while (!queue.isEmpty()) {
                String project = queue.poll();
                if (project == null || done.contains(project)) continue;
                int totalEstimate = Math.max(1, processed + queue.size() + 1);
                int percent = Math.min(99, (processed * 100) / totalEstimate);
                ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, percent,
                        R.string.optimized_fabric_downloading, project);
                processed++;
                try {
                    installMod(project, gameVersion, modsDir, queue, done, skipped);
                } catch (Exception e) {
                    Log.e(TAG, "Failed to install " + project, e);
                    skipped.add(project);
                }
            }
            ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, 100,
                    R.string.optimized_fabric_downloading, "Complete");
        } finally {
            ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
        }

        if (!skipped.isEmpty() && activity != null) {
            Tools.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                Tools.dialog(activity, activity.getString(R.string.optimized_fabric_title),
                        activity.getString(R.string.optimized_fabric_skipped, gameVersion,
                                TextUtils.join("\n", skipped)));
            });
        }
    }

    private void installMod(String project, String gameVersion, File modsDir,
                            ArrayDeque<String> queue, Set<String> done, List<String> skipped) throws Exception {
        String url = "https://api.modrinth.com/v2/project/" + URLEncoder.encode(project, "UTF-8")
                + "/version?loaders=" + URLEncoder.encode("[\"fabric\"]", "UTF-8")
                + "&game_versions=" + URLEncoder.encode("[\"" + gameVersion + "\"]", "UTF-8");
        String body = downloadStringWithRetry(url);
        JSONArray versions = new JSONArray(body);
        if (versions.length() == 0) {
            skipped.add(project);
            return;
        }

        // Prefer newest stable release; fall back to newest beta/alpha
        JSONObject version = versions.getJSONObject(0);
        for (int i = 0; i < versions.length(); i++) {
            JSONObject candidate = versions.getJSONObject(i);
            if ("release".equalsIgnoreCase(candidate.optString("version_type"))) {
                version = candidate;
                break;
            }
        }
        String projectId = version.optString("project_id", project);
        if (done.contains(projectId)) {
            done.add(project);
            return;
        }

        JSONArray files = version.optJSONArray("files");
        if (files == null || files.length() == 0) {
            skipped.add(project);
            return;
        }
        JSONObject file = files.getJSONObject(0);
        for (int i = 0; i < files.length(); i++) {
            JSONObject candidateFile = files.getJSONObject(i);
            if (candidateFile.optBoolean("primary")) {
                file = candidateFile;
                break;
            }
        }
        String fileName = new File(file.getString("filename")).getName();
        File target = new File(modsDir, fileName);
        if (!target.exists() || target.length() == 0L) {
            File partial = new File(modsDir, fileName + ".part");
            try {
                downloadFileWithRetry(file.getString("url"), partial);
            } catch (IOException e) {
                partial.delete();
                throw e;
            }
            if (target.exists()) target.delete();
            if (!partial.renameTo(target)) throw new IOException("Could not save " + fileName);
        }
        done.add(project);
        done.add(projectId);

        JSONArray dependencies = version.optJSONArray("dependencies");
        if (dependencies == null) return;
        for (int i = 0; i < dependencies.length(); i++) {
            JSONObject dependency = dependencies.getJSONObject(i);
            if (!"required".equals(dependency.optString("dependency_type"))
                    || dependency.isNull("project_id")) continue;
            String id = dependency.optString("project_id", "");
            if (!id.isEmpty() && !done.contains(id)) queue.add(id);
        }
    }

    private static String downloadStringWithRetry(String url) throws IOException {
        IOException lastError = null;
        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try {
                download(url, out);
                return out.toString("UTF-8");
            } catch (IOException e) {
                lastError = e;
                if (attempt == MAX_RETRIES) break;
                sleepBackoff(attempt, e);
            }
        }
        throw lastError != null ? lastError : new IOException("Download failed: " + url);
    }

    private static void downloadFileWithRetry(String url, File destination) throws IOException {
        IOException lastError = null;
        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            try (OutputStream out = new FileOutputStream(destination, false)) {
                download(url, out);
                return;
            } catch (IOException e) {
                destination.delete();
                lastError = e;
                if (attempt == MAX_RETRIES) break;
                sleepBackoff(attempt, e);
            }
        }
        throw lastError != null ? lastError : new IOException("Download failed: " + url);
    }

    private static void sleepBackoff(int attempt, IOException cause) throws IOException {
        try {
            Thread.sleep(750L * attempt);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw cause;
        }
    }

    private static void download(String url, OutputStream out) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "CrazeStudio/CrazeLauncher");
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        try {
            int code = connection.getResponseCode();
            if (code == 429) {
                String retryAfter = connection.getHeaderField("Retry-After");
                if (retryAfter != null) {
                    try {
                        long waitMs = Math.min(5000L, Long.parseLong(retryAfter.trim()) * 1000L);
                        Thread.sleep(waitMs);
                    } catch (NumberFormatException | InterruptedException ignored) {
                    }
                }
                throw new IOException("HTTP 429 rate-limited for " + url);
            }
            if (code != 200) {
                throw new IOException("HTTP " + code + " for " + url);
            }
            try (InputStream in = connection.getInputStream()) {
                byte[] buffer = new byte[16384];
                int read;
                while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            }
        } finally {
            connection.disconnect();
        }
    }
}
