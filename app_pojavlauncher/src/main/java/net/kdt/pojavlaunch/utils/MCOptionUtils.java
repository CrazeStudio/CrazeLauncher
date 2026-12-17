package net.kdt.pojavlaunch.utils;

import static net.kdt.pojavlaunch.CallbackBridge.windowHeight;
import static net.kdt.pojavlaunch.CallbackBridge.windowWidth;

import android.os.Build;
import android.os.FileObserver;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import net.kdt.pojavlaunch.Tools;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

public class MCOptionUtils {
    private static final Map<String, String> sParameterMap = new LinkedHashMap<>();
    private static final List<WeakReference<MCOptionListener>> sOptionListeners = new CopyOnWriteArrayList<>();
    private static FileObserver sFileObserver;
    private static String sOptionFolderPath = null;

    public interface MCOptionListener {
        /** Called when an option is changed. Don't know which one though */
        void onOptionChanged();
    }

    public static void load() {
        load(sOptionFolderPath == null
                ? Tools.DIR_GAME_NEW
                : sOptionFolderPath);
    }

    public static synchronized void load(@NonNull String folderPath) {
        File folder = new File(folderPath);
        if (!folder.exists() && !folder.mkdirs()) {
            Log.w(Tools.APP_NAME, "Could not create folder for options.txt: " + folderPath);
        }
        File optionFile = new File(folder, "options.txt");
        if (!optionFile.exists()) {
            try {
                optionFile.createNewFile();
            } catch (IOException e) {
                Log.w(Tools.APP_NAME, "Could not create options.txt", e);
            }
        }

        if (sFileObserver == null || !Objects.equals(sOptionFolderPath, folderPath)) {
            if (sFileObserver != null) sFileObserver.stopWatching();
            sOptionFolderPath = folderPath;
            setupFileObserver();
        }
        sOptionFolderPath = folderPath;

        sParameterMap.clear();

        try (BufferedReader reader = new BufferedReader(new FileReader(optionFile))) {
            String line;
            while ((line = reader.readLine()) != null) {
                int firstColonIndex = line.indexOf(':');
                if (firstColonIndex < 0) {
                    continue;
                }
                sParameterMap.put(line.substring(0, firstColonIndex), line.substring(firstColonIndex + 1));
            }
        } catch (IOException e) {
            Log.w(Tools.APP_NAME, "Could not load options.txt", e);
        }
    }

    public static synchronized void set(String key, String value) {
        if (key == null) return;
        sParameterMap.put(key, value == null ? "" : value);
    }

    /** Set an array of String, instead of a simple value. Not supported on all options */
    public static synchronized void set(String key, List<String> values) {
        if (key == null) return;
        sParameterMap.put(key, values == null ? "[]" : values.toString());
    }

    public static synchronized String get(String key) {
        return sParameterMap.get(key);
    }

    /** @return A list of values from an array stored as a string */
    public static List<String> getAsList(String key) {
        String value = get(key);
        if (value == null) return new ArrayList<>();
        value = value.replace("[", "").replace("]", "").trim();
        if (value.isEmpty()) return new ArrayList<>();
        return Arrays.asList(value.split(","));
    }

    public static synchronized void save() {
        if (sOptionFolderPath == null) return;
        StringBuilder result = new StringBuilder();
        for (Map.Entry<String, String> entry : sParameterMap.entrySet()) {
            result.append(entry.getKey())
                    .append(':')
                    .append(entry.getValue())
                    .append('\n');
        }

        try {
            if (sFileObserver != null) sFileObserver.stopWatching();
            Tools.write(sOptionFolderPath + "/options.txt", result.toString());
        } catch (IOException e) {
            Log.w(Tools.APP_NAME, "Could not save options.txt", e);
        } finally {
            if (sFileObserver != null) {
                try {
                    sFileObserver.startWatching();
                } catch (Exception ignored) {
                }
            }
        }
    }

    /** @return The stored Minecraft GUI scale, safely falling back to auto-computed scale on bad values */
    public static int getMcScale() {
        String str = MCOptionUtils.get("guiScale");
        int guiScale = 0;
        if (str != null && !str.trim().isEmpty()) {
            try {
                guiScale = Integer.parseInt(str.trim());
            } catch (NumberFormatException ignored) {
                guiScale = 0;
            }
        }

        int scale = Math.max(Math.min(windowWidth / 320, windowHeight / 240), 1);
        if (scale < guiScale || guiScale <= 0) {
            guiScale = scale;
        }
        return guiScale;
    }

    private static void setupFileObserver() {
        try {
            File target = new File(sOptionFolderPath + "/options.txt");
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                sFileObserver = new FileObserver(target, FileObserver.MODIFY) {
                    @Override
                    public void onEvent(int i, @Nullable String s) {
                        MCOptionUtils.load();
                        notifyListeners();
                    }
                };
            } else {
                sFileObserver = new FileObserver(target.getAbsolutePath(), FileObserver.MODIFY) {
                    @Override
                    public void onEvent(int i, @Nullable String s) {
                        MCOptionUtils.load();
                        notifyListeners();
                    }
                };
            }
            sFileObserver.startWatching();
        } catch (Exception e) {
            Log.w(Tools.APP_NAME, "Could not start FileObserver for options.txt", e);
        }
    }

    public static void notifyListeners() {
        for (WeakReference<MCOptionListener> weakReference : sOptionListeners) {
            MCOptionListener optionListener = weakReference.get();
            if (optionListener == null) {
                sOptionListeners.remove(weakReference);
                continue;
            }
            optionListener.onOptionChanged();
        }
    }

    public static void addMCOptionListener(MCOptionListener listener) {
        if (listener == null) return;
        sOptionListeners.add(new WeakReference<>(listener));
    }

    public static void removeMCOptionListener(MCOptionListener listener) {
        for (WeakReference<MCOptionListener> weakReference : sOptionListeners) {
            MCOptionListener optionListener = weakReference.get();
            if (optionListener == null || optionListener == listener) {
                sOptionListeners.remove(weakReference);
                if (optionListener == listener) return;
            }
        }
    }
}
