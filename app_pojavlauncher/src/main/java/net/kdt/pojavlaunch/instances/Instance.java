package net.kdt.pojavlaunch.instances;

import android.graphics.Bitmap;
import android.os.Build;
import android.util.Log;

import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.tasks.MoJsonExtras;
import net.kdt.pojavlaunch.utils.JSONUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Instance extends DisplayInstance {
    public static final int ARGS_MODE_REPLACE = 0;
    public static final int ARGS_MODE_MERGE_DEFAULT_FIRST = 1;
    public static final int ARGS_MODE_MERGE_INSTANCE_FIRST = 2;
    public static final int ARGS_MODE_LAST = ARGS_MODE_MERGE_INSTANCE_FIRST;

    public static final String VERSION_LATEST_RELEASE = "latest_release";
    public static final String VERSION_LATEST_SNAPSHOT = "latest_snapshot";

    public InstanceInstaller installer;
    public String renderer;
    public String jvmArgs;
    public int argsMode;
    public String selectedRuntime;
    public String controlLayout;
    public boolean sharedData;

    protected Instance() {
    }

    @Override
    protected void sanitize() {
        super.sanitize();
        sanitizeArgs();
    }

    private void sanitizeArgs() {
        if(argsMode > ARGS_MODE_LAST) {
            argsMode = 0;
            jvmArgs = null;
        }
    }

    public void write() throws IOException {
        JSONUtils.writeToFile(Instances.metadataLocation(mInstanceRoot), this);
    }

    public void maybeWrite() {
        try {
            write();
        }catch (IOException e) {
            Log.e("Instance", "Failed to write",e);
        }
    }

    public void encodeNewIcon(Bitmap bitmap) throws IOException {
        try(FileOutputStream fileOutputStream = new FileOutputStream(getInstanceIconLocation())) {
            bitmap.compress(
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.R ?
                            Bitmap.CompressFormat.WEBP:
                            Bitmap.CompressFormat.WEBP_LOSSY,
                    60,
                    fileOutputStream
            );
        }
    }

    public String getLaunchRenderer() {
        if(Tools.isValidString(renderer)) return renderer;
        return LauncherPreferences.PREF_RENDERER;
    }

    public String getLaunchArgs() {
        if(!Tools.isValidString(jvmArgs)) return LauncherPreferences.PREF_CUSTOM_JAVA_ARGS;
        switch (argsMode) {
            case ARGS_MODE_REPLACE:
                return jvmArgs;
            case ARGS_MODE_MERGE_DEFAULT_FIRST:
                return LauncherPreferences.PREF_CUSTOM_JAVA_ARGS + " " + jvmArgs;
            case ARGS_MODE_MERGE_INSTANCE_FIRST:
                return jvmArgs + " " + LauncherPreferences.PREF_CUSTOM_JAVA_ARGS;
            default:
                throw new RuntimeException("Unknown value for argsMode: "+argsMode);
        }
    }

    public String getLaunchControls() {
        if(!Tools.isValidString(controlLayout)) return LauncherPreferences.PREF_DEFAULTCTRL_PATH;
        return Tools.CTRLMAP_PATH + "/" + controlLayout;
    }

    public File getGameDirectory() {
        if(sharedData) return Instances.SHARED_DATA_DIRECTORY;
        return mInstanceRoot;
    }

    private static final Pattern EXACT_MC_PATTERN = Pattern.compile("^(1\\.[0-9]+(?:\\.[0-9]+)?|2[0-9]\\.[0-9]+(?:\\.[0-9]+)?|[0-9]{2}w[0-9]{2}[a-z])$");
    private static final Pattern FABRIC_QUILT_PATTERN = Pattern.compile("^(?:fabric|quilt|legacy-fabric)-loader-[^-]+-(.+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern MC_VERSION_PATTERN = Pattern.compile("(?:^|[^0-9.])(1\\.[0-9]+(?:\\.[0-9]+)?|2[0-9]\\.[0-9]+(?:\\.[0-9]+)?|[0-9]{2}w[0-9]{2}[a-z])(?:$|[^0-9.])");

    public String getMinecraftVersion() {
        if (!Tools.isValidString(versionId)) return null;
        String normalized = MoJsonExtras.normalizeVersionId(versionId);
        if (!Tools.isValidString(normalized)) normalized = versionId;

        // 1. Check version JSON inheritsFrom first (most reliable for modded profiles)
        try {
            net.kdt.pojavlaunch.JVersionList.Version verInfo = Tools.getVersionInfo(normalized, true);
            if (verInfo != null) {
                if (Tools.isValidString(verInfo.inheritsFrom)) {
                    String extracted = extractMcVersion(verInfo.inheritsFrom);
                    if (extracted != null) return extracted;
                }
                if (Tools.isValidString(verInfo.id)) {
                    String extracted = extractMcVersion(verInfo.id);
                    if (extracted != null) return extracted;
                }
            }
        } catch (Throwable ignored) {}

        // 2. Extract directly from normalized versionId or raw versionId
        String extracted = extractMcVersion(normalized);
        if (extracted != null) return extracted;

        return extractMcVersion(versionId);
    }

    private static String extractMcVersion(String str) {
        if (str == null) return null;
        str = str.trim();
        if (str.isEmpty()) return null;

        if (EXACT_MC_PATTERN.matcher(str).matches()) {
            return str;
        }

        Matcher fqMatcher = FABRIC_QUILT_PATTERN.matcher(str);
        if (fqMatcher.matches()) {
            String tail = fqMatcher.group(1);
            if (tail != null && !tail.isEmpty()) {
                Matcher tailMatch = MC_VERSION_PATTERN.matcher(tail);
                if (tailMatch.find()) return tailMatch.group(1);
                return tail;
            }
        }

        Matcher matcher = MC_VERSION_PATTERN.matcher(str);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return null;
    }

    public String getModLoaderType() {
        String full = (versionId != null ? versionId : "").toLowerCase();
        try {
            if (Tools.isValidString(versionId)) {
                String normalized = MoJsonExtras.normalizeVersionId(versionId);
                net.kdt.pojavlaunch.JVersionList.Version verInfo = Tools.getVersionInfo(normalized, true);
                if (verInfo != null) {
                    if (Tools.isValidString(verInfo.inheritsFrom)) {
                        full += " " + verInfo.inheritsFrom.toLowerCase();
                    }
                    if (Tools.isValidString(verInfo.id)) {
                        full += " " + verInfo.id.toLowerCase();
                    }
                }
            }
        } catch (Throwable ignored) {}

        if (full.contains("neoforge")) return "neoforge";
        if (full.contains("fabric")) return "fabric";
        if (full.contains("quilt")) return "quilt";
        if (full.contains("forge")) return "forge";
        if (full.contains("optifine")) return "optifine";
        return null;
    }
}
