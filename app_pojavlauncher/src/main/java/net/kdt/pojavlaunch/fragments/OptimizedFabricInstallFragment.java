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

/** Fabric instance with a set of performance mods matching the chosen Minecraft version. */
public class OptimizedFabricInstallFragment extends FabriclikeInstallFragment {
    public static final String TAG = "OptimizedFabricInstallFragment";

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

        File modsDir = new File(instance.getGameDirectory(), "mods");
        if (!modsDir.isDirectory() && !modsDir.mkdirs()) {
            throw new IOException("Could not create the mods folder");
        }

        ArrayDeque<String> queue = new ArrayDeque<>(Arrays.asList(MODS));
        Set<String> done = new HashSet<>();
        List<String> skipped = new ArrayList<>();
        int processed = 0;
        try {
            while (!queue.isEmpty()) {
                String project = queue.poll();
                if (done.contains(project)) continue;
                int percent = processed * 100 / (processed + queue.size() + 1);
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
        } finally {
            ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
        }

        if (!skipped.isEmpty() && activity != null) {
            Tools.runOnUiThread(() -> {
                if (activity.isFinishing()) return;
                Tools.dialog(activity, activity.getString(R.string.optimized_fabric_title),
                        activity.getString(R.string.optimized_fabric_skipped, gameVersion,
                                TextUtils.join("\n", skipped)));
            });
        }
    }

    private void installMod(String project, String gameVersion, File modsDir,
                            ArrayDeque<String> queue, Set<String> done, List<String> skipped) throws Exception {
        String url = "https://api.modrinth.com/v2/project/" + project + "/version?loaders="
                + URLEncoder.encode("[\"fabric\"]", "UTF-8") + "&game_versions="
                + URLEncoder.encode("[\"" + gameVersion + "\"]", "UTF-8");
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        download(url, body);
        JSONArray versions = new JSONArray(body.toString("UTF-8"));
        if (versions.length() == 0) {
            skipped.add(project);
            return;
        }

        // Newest release if there is one, otherwise the newest beta/alpha
        JSONObject version = versions.getJSONObject(0);
        for (int i = 0; i < versions.length(); i++) {
            if ("release".equals(versions.getJSONObject(i).optString("version_type"))) {
                version = versions.getJSONObject(i);
                break;
            }
        }
        String projectId = version.getString("project_id");
        if (done.contains(projectId)) return;

        JSONArray files = version.getJSONArray("files");
        JSONObject file = files.getJSONObject(0);
        for (int i = 0; i < files.length(); i++) {
            if (files.getJSONObject(i).optBoolean("primary")) file = files.getJSONObject(i);
        }
        String fileName = new File(file.getString("filename")).getName();
        File target = new File(modsDir, fileName);
        File partial = new File(modsDir, fileName + ".part");
        try (OutputStream out = new FileOutputStream(partial)) {
            download(file.getString("url"), out);
        } catch (IOException e) {
            partial.delete();
            throw e;
        }
        if (!partial.renameTo(target)) throw new IOException("Could not save " + fileName);
        done.add(project);
        done.add(projectId);

        JSONArray dependencies = version.optJSONArray("dependencies");
        if (dependencies == null) return;
        for (int i = 0; i < dependencies.length(); i++) {
            JSONObject dependency = dependencies.getJSONObject(i);
            if (!"required".equals(dependency.optString("dependency_type"))
                    || dependency.isNull("project_id")) continue;
            String id = dependency.getString("project_id");
            if (!done.contains(id)) queue.add(id);
        }
    }

    private static void download(String url, OutputStream out) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setRequestProperty("User-Agent", "CrazeStudio/CrazeLauncher");
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        try {
            if (connection.getResponseCode() != 200) {
                throw new IOException("HTTP " + connection.getResponseCode() + " for " + url);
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
