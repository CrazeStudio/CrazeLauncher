package net.kdt.pojavlaunch.utils;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.WindowManager;

import androidx.annotation.NonNull;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Hardware-aware Smart Adjuster for Minecraft Java Edition options.txt.
 * Uses verified Minecraft Java options.txt keys and preserves unrelated user settings.
 */
public final class CrazeSmartAdjuster {
    private static final String TAG = "CrazeSmartAdjuster";

    public enum Profile {
        AUTO,
        PERFORMANCE,
        BALANCED,
        QUALITY
    }

    public enum DeviceTier {
        ULTRA_LOW,
        LOW,
        MID,
        HIGH,
        FLAGSHIP
    }

    public static class DeviceSpecs {
        public final long totalRamMb;
        public final int cpuCores;
        public final int refreshRateHz;
        public final int widthPx;
        public final int heightPx;
        public final DeviceTier tier;

        public DeviceSpecs(long totalRamMb, int cpuCores, int refreshRateHz,
                           int widthPx, int heightPx, DeviceTier tier) {
            this.totalRamMb = totalRamMb;
            this.cpuCores = cpuCores;
            this.refreshRateHz = refreshRateHz;
            this.widthPx = widthPx;
            this.heightPx = heightPx;
            this.tier = tier;
        }

        public String summary() {
            return String.format("%d MB RAM • %d Cores • %d Hz • %s",
                    totalRamMb, cpuCores, refreshRateHz, tier.name().replace('_', ' '));
        }
    }

    private CrazeSmartAdjuster() {}

    @NonNull
    public static DeviceSpecs detectDevice(@NonNull Context context) {
        long totalRamMb = 4096L;
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(info);
            totalRamMb = info.totalMem / (1024L * 1024L);
        }

        int cores = Math.max(1, Runtime.getRuntime().availableProcessors());
        int refreshHz = 60;
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        if (wm != null) {
            Display display = wm.getDefaultDisplay();
            if (display != null) {
                refreshHz = Math.max(60, Math.round(display.getRefreshRate()));
            }
        }

        DeviceTier tier;
        if (totalRamMb < 3072 || cores <= 4) {
            tier = DeviceTier.ULTRA_LOW;
        } else if (totalRamMb < 4608) {
            tier = DeviceTier.LOW;
        } else if (totalRamMb < 7168) {
            tier = DeviceTier.MID;
        } else if (totalRamMb < 10240) {
            tier = DeviceTier.HIGH;
        } else {
            tier = DeviceTier.FLAGSHIP;
        }

        return new DeviceSpecs(totalRamMb, cores, refreshHz, dm.widthPixels, dm.heightPixels, tier);
    }

    public static int getRecommendedRamMb(@NonNull Context context) {
        DeviceSpecs specs = detectDevice(context);
        long maxSafe = Math.max(768L, (long) (specs.totalRamMb * 0.45));
        switch (specs.tier) {
            case ULTRA_LOW: return (int) Math.min(1024, maxSafe);
            case LOW:       return (int) Math.min(1536, maxSafe);
            case MID:       return (int) Math.min(2560, maxSafe);
            case HIGH:      return (int) Math.min(3584, maxSafe);
            case FLAGSHIP:
            default:        return (int) Math.min(4096, maxSafe);
        }
    }

    @NonNull
    public static Map<String, String> buildRecommendedOptions(
            @NonNull DeviceSpecs specs,
            @NonNull Profile profile
    ) {
        DeviceTier effectiveTier = specs.tier;
        if (profile == Profile.PERFORMANCE) effectiveTier = DeviceTier.ULTRA_LOW;
        else if (profile == Profile.BALANCED) effectiveTier = DeviceTier.MID;
        else if (profile == Profile.QUALITY) effectiveTier = DeviceTier.HIGH;

        int maxFps = Math.min(120, Math.max(60, specs.refreshRateHz));
        Map<String, String> opts = new LinkedHashMap<>();

        // Always beneficial on mobile
        opts.put("enableVsync", "false");
        opts.put("guiScale", "0");
        opts.put("darkMojangStudiosBackground", "true");
        opts.put("maxFps", String.valueOf(maxFps));

        switch (effectiveTier) {
            case ULTRA_LOW:
                opts.put("renderDistance", "4");
                opts.put("simulationDistance", "5");
                opts.put("graphicsMode", "0");
                opts.put("ao", "0");
                opts.put("entityShadows", "false");
                opts.put("entityDistanceScaling", "0.5");
                opts.put("particles", "2");
                opts.put("biomeBlendRadius", "0");
                opts.put("renderClouds", "false");
                opts.put("mipmapLevels", "0");
                opts.put("prioritizeChunkUpdates", "0");
                break;
            case LOW:
                opts.put("renderDistance", "6");
                opts.put("simulationDistance", "5");
                opts.put("graphicsMode", "0");
                opts.put("ao", "1");
                opts.put("entityShadows", "false");
                opts.put("entityDistanceScaling", "0.75");
                opts.put("particles", "1");
                opts.put("biomeBlendRadius", "1");
                opts.put("renderClouds", "fast");
                opts.put("mipmapLevels", "1");
                opts.put("prioritizeChunkUpdates", "0");
                break;
            case MID:
                opts.put("renderDistance", "8");
                opts.put("simulationDistance", "6");
                opts.put("graphicsMode", "1");
                opts.put("ao", "2");
                opts.put("entityShadows", "false");
                opts.put("entityDistanceScaling", "1.0");
                opts.put("particles", "1");
                opts.put("biomeBlendRadius", "2");
                opts.put("renderClouds", "fast");
                opts.put("mipmapLevels", "2");
                opts.put("prioritizeChunkUpdates", "0");
                break;
            case HIGH:
                opts.put("renderDistance", "10");
                opts.put("simulationDistance", "8");
                opts.put("graphicsMode", "1");
                opts.put("ao", "2");
                opts.put("entityShadows", "true");
                opts.put("entityDistanceScaling", "1.0");
                opts.put("particles", "0");
                opts.put("biomeBlendRadius", "3");
                opts.put("renderClouds", "true");
                opts.put("mipmapLevels", "4");
                opts.put("prioritizeChunkUpdates", "1");
                break;
            case FLAGSHIP:
            default:
                opts.put("renderDistance", "12");
                opts.put("simulationDistance", "10");
                opts.put("graphicsMode", "1");
                opts.put("ao", "2");
                opts.put("entityShadows", "true");
                opts.put("entityDistanceScaling", "1.25");
                opts.put("particles", "0");
                opts.put("biomeBlendRadius", "5");
                opts.put("renderClouds", "true");
                opts.put("mipmapLevels", "4");
                opts.put("prioritizeChunkUpdates", "1");
                break;
        }
        return opts;
    }

    /**
     * Merges Smart Adjuster recommendations into <gameDir>/options.txt without wiping unrelated settings.
     * @return true if options.txt was successfully written.
     */
    public static boolean applyOptimalOptions(
            @NonNull Context context,
            @NonNull File gameDir,
            @NonNull Profile profile
    ) {
        if (!gameDir.exists() && !gameDir.mkdirs()) {
            Log.w(TAG, "Could not create gameDir: " + gameDir);
            return false;
        }

        File optionsFile = new File(gameDir, "options.txt");
        Map<String, String> merged = new LinkedHashMap<>();

        if (optionsFile.exists()) {
            try (BufferedReader reader = new BufferedReader(new FileReader(optionsFile))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    int colon = line.indexOf(':');
                    if (colon > 0) {
                        merged.put(line.substring(0, colon), line.substring(colon + 1));
                    }
                }
            } catch (IOException e) {
                Log.w(TAG, "Failed reading existing options.txt, creating fresh", e);
            }
        }

        DeviceSpecs specs = detectDevice(context);
        merged.putAll(buildRecommendedOptions(specs, profile));

        File tmpFile = new File(gameDir, "options.txt.tmp");
        try (FileWriter writer = new FileWriter(tmpFile, false)) {
            for (Map.Entry<String, String> entry : merged.entrySet()) {
                writer.write(entry.getKey());
                writer.write(':');
                writer.write(entry.getValue());
                writer.write('\n');
            }
        } catch (IOException e) {
            Log.e(TAG, "Failed writing temporary options.txt.tmp", e);
            tmpFile.delete();
            return false;
        }

        if (optionsFile.exists() && !optionsFile.delete()) {
            // Fallback overwrite on devices where renameTo cannot replace
            try (FileWriter writer = new FileWriter(optionsFile, false)) {
                for (Map.Entry<String, String> entry : merged.entrySet()) {
                    writer.write(entry.getKey());
                    writer.write(':');
                    writer.write(entry.getValue());
                    writer.write('\n');
                }
                tmpFile.delete();
                return true;
            } catch (IOException e) {
                Log.e(TAG, "Failed overwriting options.txt", e);
                return false;
            }
        }

        boolean ok = tmpFile.renameTo(optionsFile);
        if (!ok) {
            Log.w(TAG, "Rename failed for options.txt.tmp on API " + Build.VERSION.SDK_INT);
        }
        return ok;
    }
}
