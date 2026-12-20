package net.kdt.pojavlaunch.utils;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import net.kdt.pojavlaunch.PojavApplication;
import net.kdt.pojavlaunch.Tools;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

/**
 * Crash helper: after a game session, reads the end of latestlog.txt and, if it shows a clear crash,
 * explains the likely cause in plain language with a suggested fix. Each log is only reported once.
 * Only strong crash markers are used so ordinary warnings in a healthy log never trigger it.
 */
public final class CrashHelper {
    private static final String PREFS = "craze_crash_helper";
    private static final String KEY_LAST_LOG_STAMP = "last_reported_log_stamp";
    private static final int MAX_READ_BYTES = 256 * 1024;
    private static final int COPY_TAIL_LINES = 200;

    private CrashHelper() {}

    /** Result of analysing a log. */
    static final class Diagnosis {
        final String title;
        final String explanation;
        final String fix;

        Diagnosis(String title, String explanation, String fix) {
            this.title = title;
            this.explanation = explanation;
            this.fix = fix;
        }
    }

    /** Checks the last session's log in the background and shows a dialog if it crashed. */
    public static void checkLastSession(@NonNull Activity activity) {
        final Context appContext = activity.getApplicationContext();
        PojavApplication.sExecutorService.execute(() -> {
            try {
                File log = new File(Tools.DIR_GAME_HOME, "latestlog.txt");
                if (!log.isFile() || log.length() == 0) return;

                long stamp = log.lastModified();
                SharedPreferences prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                if (prefs.getLong(KEY_LAST_LOG_STAMP, 0L) == stamp) return; // already reported

                String text = readTail(log);
                Diagnosis d = analyse(text);
                if (d == null) return;

                prefs.edit().putLong(KEY_LAST_LOG_STAMP, stamp).apply();
                final String tail = lastLines(text, COPY_TAIL_LINES);
                Tools.runOnUiThread(() -> show(activity, d, tail));
            } catch (Throwable ignored) {
                // A broken log must never break launcher start-up.
            }
        });
    }

    private static String readTail(File file) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            long length = raf.length();
            int toRead = (int) Math.min(length, MAX_READ_BYTES);
            byte[] buffer = new byte[toRead];
            raf.seek(length - toRead);
            raf.readFully(buffer);
            return new String(buffer, StandardCharsets.UTF_8);
        }
    }

    private static String lastLines(String text, int count) {
        String[] lines = text.split("\n");
        int start = Math.max(0, lines.length - count);
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < lines.length; i++) sb.append(lines[i]).append('\n');
        return sb.toString();
    }

    private static String firstLineContaining(String text, String needle) {
        int idx = text.indexOf(needle);
        if (idx < 0) return null;
        int start = text.lastIndexOf('\n', idx) + 1;
        int end = text.indexOf('\n', idx);
        if (end < 0) end = text.length();
        String line = text.substring(start, end).trim();
        return line.length() > 180 ? line.substring(0, 180) + "..." : line;
    }

    private static boolean has(String text, String needle) {
        return text.contains(needle);
    }

    /** @return a diagnosis, or null if the log does not show a clear crash. */
    @Nullable
    static Diagnosis analyse(@NonNull String log) {
        boolean crashed = has(log, "---- Minecraft Crash Report ----")
                || has(log, "A fatal error has been detected by the Java Runtime Environment")
                || has(log, "java.lang.OutOfMemoryError")
                || has(log, "Exception in thread \"main\"")
                || has(log, "Mixin apply failed")
                || has(log, "UnsupportedClassVersionError")
                || has(log, "Missing or unsupported mandatory dependencies");
        if (!crashed) return null;

        if (has(log, "java.lang.OutOfMemoryError")) {
            return new Diagnosis("Out of memory",
                    "The game ran out of memory.",
                    "Raise the RAM allocation in Settings > Java, close other apps, or lower the render distance in-game.");
        }
        if (has(log, "UnsupportedClassVersionError") || has(log, "Unsupported class file major version")) {
            return new Diagnosis("Wrong Java version",
                    "This version or one of its mods needs a newer Java than the one selected.",
                    "Open the instance settings and choose a newer Java runtime (recent Minecraft versions need Java 17 or 21).");
        }
        if (has(log, "Missing or unsupported mandatory dependencies")) {
            String line = firstLineContaining(log, "requires");
            return new Diagnosis("Missing mod dependency",
                    "A mod needs another mod (or a different version) that is not installed."
                            + (line != null ? "\n\n" + line : ""),
                    "Install the missing mod, usually Fabric API, Forge or a library mod, in the version the message names.");
        }
        if (has(log, "Mixin apply failed") || has(log, "MixinApplyError") || has(log, "InvalidInjectionException")) {
            return new Diagnosis("Mod conflict",
                    "A mod failed to patch the game, usually because it is for a different Minecraft version or clashes with another mod.",
                    "Check every mod matches this Minecraft version and loader. Remove recently added mods one at a time.");
        }
        if (has(log, "NoClassDefFoundError") || has(log, "ClassNotFoundException")) {
            return new Diagnosis("Missing mod or library",
                    "The game could not find code it needs, which usually means a mod is missing a library or is the wrong version.",
                    "Update your mods and install any library mods they list as required.");
        }
        if (has(log, "A fatal error has been detected by the Java Runtime Environment")
                || has(log, "SIGSEGV")) {
            return new Diagnosis("Native crash",
                    "The Java runtime crashed at a low level. This is most often a graphics driver or renderer problem.",
                    "Try a different renderer in Settings > Video, lower the resolution scale, and remove mods that change rendering.");
        }
        if (has(log, "GLFW error") || has(log, "EGL") || has(log, "OpenGL")) {
            return new Diagnosis("Graphics problem",
                    "The game had trouble starting the graphics system.",
                    "Switch the renderer in Settings > Video, or try the compatible renderer for older devices.");
        }
        return new Diagnosis("The game crashed",
                "Minecraft stopped unexpectedly and the cause could not be identified automatically.",
                "Open Logs from the in-game menu or copy the log below and share it when asking for help.");
    }

    private static void show(@NonNull Activity activity, Diagnosis d, String logTail) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        new AlertDialog.Builder(activity)
                .setTitle(d.title)
                .setMessage(d.explanation + "\n\nTry this: " + d.fix)
                .setPositiveButton(android.R.string.ok, null)
                .setNeutralButton("Copy log", (dialog, which) -> {
                    ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("Minecraft log", logTail));
                        Toast.makeText(activity, "Log copied", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }
}
