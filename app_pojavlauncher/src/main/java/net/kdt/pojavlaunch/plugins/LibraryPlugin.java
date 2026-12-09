package net.kdt.pojavlaunch.plugins;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.os.Bundle;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class LibraryPlugin {
    private static final String TAG = "LibraryPlugin";
    private static final int PACKAGE_QUERY_FLAGS = PackageManager.GET_SHARED_LIBRARY_FILES | PackageManager.GET_META_DATA;

    // Built-in plugin IDs used by the launcher itself.
    public static final String ID_ANGLE_PLUGIN = "git.mojo.angle";
    public static final String ID_FFMPEG_PLUGIN = "git.mojo.ffmpeg";
    public static final String ID_ZINK_PLUGIN = "git.mojo.zink";
    public static final String ID_NATIVES_PLUGIN = "git.mojo.natives";
    public static final String ID_FCL_RENDER_PLUGIN = "com.fcl.render";

    private final String appId;
    private final String libraryPath;
    private final String appName;
    private final String rendererName;
    private final String rendererId;
    private final String rendererLibrary;
    private final String eglLibrary;
    private final List<String> dlopenLibraries;
    private final Map<String, String> environment;

    public LibraryPlugin(String app, String libraryPath, String appName) {
        this(app, libraryPath, appName, appName, null, null, null,
                Collections.emptyList(), Collections.emptyMap());
    }

    private LibraryPlugin(String app, String libraryPath, String appName, String rendererName,
                          String rendererId, String rendererLibrary, String eglLibrary,
                          List<String> dlopenLibraries, Map<String, String> environment) {
        this.appId = app;
        this.libraryPath = libraryPath;
        this.appName = appName;
        this.rendererName = rendererName;
        this.rendererId = rendererId;
        this.rendererLibrary = rendererLibrary;
        this.eglLibrary = eglLibrary;
        this.dlopenLibraries = Collections.unmodifiableList(new ArrayList<>(dlopenLibraries));
        this.environment = Collections.unmodifiableMap(new HashMap<>(environment));
    }

    public static LibraryPlugin discoverPlugin(Context ctx, String appId) {
        if (ctx == null || appId == null) return null;
        try {
            PackageManager pm = ctx.getPackageManager();
            PackageInfo pluginPackage = pm.getPackageInfo(appId, PACKAGE_QUERY_FLAGS);
            return fromPackageInfo(ctx, pluginPackage);
        } catch (Exception e) {
            Log.d(TAG, "Plugin discover failed for " + appId + ": " + e.getMessage());
        }
        return null;
    }

    /** Discover installed APKs that advertise the standard FCL renderer plugin metadata. */
    public static List<LibraryPlugin> discoverAllFclPlugins(Context ctx) {
        List<LibraryPlugin> list = new ArrayList<>();
        if (ctx == null) return list;

        try {
            PackageManager pm = ctx.getPackageManager();
            List<PackageInfo> packages = pm.getInstalledPackages(PACKAGE_QUERY_FLAGS);
            for (PackageInfo pkg : packages) {
                if (pkg.packageName == null || pkg.applicationInfo == null) continue;
                boolean hasFclMetadata = hasFclPluginMetadata(pkg.applicationInfo.metaData);
                String packageName = pkg.packageName.toLowerCase(Locale.ROOT);
                // Retain compatibility with older plugins that predate the FCL manifest marker.
                boolean legacyNameMatch = packageName.contains("mobileglues")
                        || (packageName.contains("render") && packageName.contains("plugin"));
                if (!hasFclMetadata && !legacyNameMatch) continue;

                LibraryPlugin plugin = fromPackageInfo(ctx, pkg);
                if (plugin != null && plugin.libraryPath != null && new File(plugin.libraryPath).isDirectory()) {
                    addIfMissing(list, plugin);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error discovering FCL plugins", e);
        }

        // Local directory overrides (e.g., user placed .so files in a plugins folder).
        File externalFiles = ctx.getExternalFilesDir(null);
        File[] overrideDirs = {
                new File(net.kdt.pojavlaunch.Tools.DIR_GAME_HOME, "fcl_render"),
                new File(net.kdt.pojavlaunch.Tools.DIR_CACHE, "fcl_render"),
                externalFiles == null ? null : new File(externalFiles, "plugins"),
                new File(ctx.getFilesDir(), "plugins"),
                new File("/sdcard/PojavLauncher/plugins"),
                new File("/sdcard/fcl/renders")
        };

        for (File dir : overrideDirs) {
            if (dir == null || !dir.isDirectory()) continue;
            File[] files = dir.listFiles();
            if (files == null) continue;
            for (File file : files) {
                if (!file.isFile() || !file.getName().endsWith(".so")) continue;
                String overrideId = "fcl_dir:" + dir.getAbsolutePath();
                addIfMissing(list, new LibraryPlugin(overrideId, dir.getAbsolutePath(),
                        "Local FCL plugin: " + dir.getName()));
                break;
            }
        }

        return list;
    }

    private static void addIfMissing(List<LibraryPlugin> list, LibraryPlugin candidate) {
        for (LibraryPlugin existing : list) {
            if (existing.appId.equals(candidate.appId)) return;
        }
        list.add(candidate);
    }

    private static LibraryPlugin fromPackageInfo(Context ctx, PackageInfo pkg) {
        if (pkg == null || pkg.applicationInfo == null) return null;
        ApplicationInfo appInfo = pkg.applicationInfo;
        String nativeDir = appInfo.nativeLibraryDir;
        if (nativeDir == null || !new File(nativeDir).isDirectory()) return null;

        PackageManager pm = ctx.getPackageManager();
        CharSequence label;
        try {
            label = appInfo.loadLabel(pm);
        } catch (Exception e) {
            label = null;
        }
        String appName = label != null ? label.toString() : pkg.packageName;
        Map<String, String> environment = parseLegacyEnvironment(
                readMetadataString(ctx, appInfo, "pojavEnv"));

        String rendererName = null;
        String rendererId = environment.get("POJAV_RENDERER");
        String rendererLibrary = null;
        String eglLibrary = null;
        List<String> dlopenLibraries = new ArrayList<>();
        JSONObject v2 = readV2Config(ctx, appInfo);

        if (v2 != null) {
            rendererName = nonEmpty(v2.optString("displayName", null));
            String v2RendererId = nonEmpty(v2.optString("rendererId", null));
            if (v2RendererId != null) rendererId = v2RendererId;
            rendererLibrary = normalizeLibraryReference(v2.optString("rendererGLPath", null));
            eglLibrary = normalizeLibraryReference(v2.optString("rendererEGLPath", null));
            dlopenLibraries = parseDlopenLibraries(v2.optJSONArray("dlopenLibPaths"));
            applyV2Environment(v2.optJSONArray("env"), environment, nativeDir);
        }

        String legacyRenderer = readMetadataString(ctx, appInfo, "renderer");
        if (legacyRenderer != null) {
            String[] parts = legacyRenderer.split(":", 3);
            if (rendererName == null && parts.length > 0) rendererName = nonEmpty(parts[0]);
            if (rendererLibrary == null && parts.length > 1) rendererLibrary = normalizeLibraryReference(parts[1]);
            if (eglLibrary == null && parts.length > 2) eglLibrary = normalizeLibraryReference(parts[2]);
            if (rendererLibrary == null && parts.length == 1) rendererLibrary = normalizeLibraryReference(parts[0]);
        }

        if (rendererName == null) rendererName = appName;
        return new LibraryPlugin(pkg.packageName, nativeDir, appName, rendererName, rendererId,
                rendererLibrary, eglLibrary, dlopenLibraries, environment);
    }

    private static boolean hasFclPluginMetadata(Bundle metadata) {
        if (metadata == null) return false;
        Object marker = metadata.get("fclPlugin");
        boolean legacyMarker = Boolean.TRUE.equals(marker)
                || (marker != null && ("true".equalsIgnoreCase(marker.toString()) || "1".equals(marker.toString())));
        return legacyMarker || metadata.containsKey("fclPlugin_V2");
    }

    private static JSONObject readV2Config(Context ctx, ApplicationInfo appInfo) {
        String value = readMetadataString(ctx, appInfo, "fclPlugin_V2");
        if (value == null) return null;
        try {
            return new JSONObject(value);
        } catch (JSONException e) {
            Log.w(TAG, "Ignoring invalid fclPlugin_V2 config in " + appInfo.packageName, e);
            return null;
        }
    }

    private static String readMetadataString(Context ctx, ApplicationInfo appInfo, String key) {
        Bundle metadata = appInfo.metaData;
        if (metadata == null || !metadata.containsKey(key)) return null;
        Object value = metadata.get(key);
        if (value instanceof CharSequence) return nonEmpty(value.toString());
        if (value instanceof Integer) {
            try {
                Resources resources = ctx.getPackageManager().getResourcesForApplication(appInfo);
                return nonEmpty(resources.getString((Integer) value));
            } catch (Exception e) {
                Log.d(TAG, "Unable to read resource metadata " + key + " from " + appInfo.packageName, e);
            }
        }
        return null;
    }

    private static Map<String, String> parseLegacyEnvironment(String value) {
        Map<String, String> environment = new HashMap<>();
        if (value == null) return environment;
        for (String entry : value.split(":")) {
            int separator = entry.indexOf('=');
            if (separator <= 0 || separator == entry.length() - 1) continue;
            String key = entry.substring(0, separator).trim();
            String envValue = entry.substring(separator + 1).trim();
            if (isValidEnvironmentKey(key) && !envValue.isEmpty()) environment.put(key, envValue);
        }
        return environment;
    }

    private static void applyV2Environment(JSONArray entries, Map<String, String> environment, String nativeLibraryDir) {
        if (entries == null) return;
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.optJSONObject(i);
            if (entry == null) continue;
            String type = entry.optString("type", "");
            String key = entry.optString("key", "").trim();
            if (!isValidEnvironmentKey(key)) continue;

            String value = null;
            if ("NormalEnv".equals(type)) {
                value = entry.optString("value", null);
            } else if ("SelectableEnv".equals(type)) {
                if (entry.has("check") && !entry.isNull("check") && !entry.optBoolean("check", true)) continue;
                JSONObject items = entry.optJSONObject("items");
                value = items == null ? null : items.optString("defaultValue", null);
            } else if ("CustomizableEnv".equals(type)) {
                value = entry.optString("defaultValue", null);
            } else if ("ToggleableEnv".equals(type)) {
                if (!entry.optBoolean("toggle", true)) continue;
                value = entry.optString("value", null);
            }

            if (value != null && !value.isEmpty() && !"null".equals(value)) {
                String resolvedValue = value.replace("**|", nativeLibraryDir + File.separator);
                environment.put(key, resolvedValue);
            }
        }
    }

    private static boolean isValidEnvironmentKey(String key) {
        if (key == null || key.isEmpty()) return false;
        if (!Character.isLetter(key.charAt(0)) && key.charAt(0) != '_') return false;
        for (int i = 1; i < key.length(); i++) {
            char c = key.charAt(i);
            if (!Character.isLetterOrDigit(c) && c != '_') return false;
        }
        return true;
    }

    private static String normalizeLibraryReference(String path) {
        String value = nonEmpty(path);
        if (value == null) return null;
        if (value.startsWith("**|")) value = value.substring(3);
        return value.endsWith(".so") ? value : null;
    }

    private static List<String> parseDlopenLibraries(JSONArray paths) {
        List<String> libraries = new ArrayList<>();
        if (paths == null) return libraries;
        for (int i = 0; i < paths.length(); i++) {
            String path = normalizeLibraryReference(paths.optString(i, null));
            if (path != null && !libraries.contains(path)) libraries.add(path);
        }
        return libraries;
    }

    private static String nonEmpty(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static LibraryPlugin discoverFclPlugin(Context ctx) {
        List<LibraryPlugin> plugins = discoverAllFclPlugins(ctx);
        return plugins.isEmpty() ? null : plugins.get(0);
    }

    public String getId() {
        return appId;
    }

    public String getLibraryPath() {
        return libraryPath;
    }

    public String getAppName() {
        return appName != null ? appName : appId;
    }

    public String getRendererName() {
        return rendererName != null ? rendererName : getAppName();
    }

    public String getRendererId() {
        return rendererId;
    }

    public String getRendererLibrary() {
        return rendererLibrary;
    }

    public String getEglLibrary() {
        return eglLibrary;
    }

    public List<String> getDlopenLibraries() {
        return dlopenLibraries;
    }

    public Map<String, String> getEnvironment() {
        return environment;
    }

    public String resolveAbsolutePath(String library) {
        if (library == null) return null;
        String path = library != null && library.startsWith("**|") ? library.substring(3) : library;
        File file = new File(path);
        return (file.isAbsolute() ? file : new File(libraryPath, path)).getAbsolutePath();
    }

    public String resolveLibraryPath(String library) {
        if (library == null) return null;
        String path = library != null && library.startsWith("**|") ? library.substring(3) : library;
        File reference = new File(path);
        if (reference.isAbsolute()) return reference.getAbsolutePath();
        File pluginLibrary = new File(libraryPath, path);
        if (pluginLibrary.exists() || path.contains(File.separator)) return pluginLibrary.getAbsolutePath();
        return path;
    }

    public boolean checkLibraries(String... libs) {
        for (String lib : libs) {
            if (!(new File(libraryPath, lib).exists())) return false;
        }
        return true;
    }
}
