package net.kdt.pojavlaunch.theme;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Manages built-in presets, active theme persistence, live change notifications and JSON import/export. */
public final class CrazeThemeManager {
    private static final String PREFS_NAME = "craze_theme_prefs";
    private static final String KEY_ACTIVE_THEME_JSON = "active_theme_json";

    /** Notified (on the main thread) whenever the active theme's colours change. */
    public interface Listener {
        void onThemeChanged(@NonNull CrazeTheme theme);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final List<Listener> sListeners = new CopyOnWriteArrayList<>();

    private static CrazeTheme sCachedTheme;

    private static final List<CrazeTheme> BUILT_IN_THEMES = Arrays.asList(
            // Matches the launcher's original palette in colors.xml, so the default look is unchanged.
            new CrazeTheme("soft", "Craze Soft", true,
                    Color.parseColor("#1B1D26"), Color.parseColor("#252836"),
                    Color.parseColor("#9AA5FF"), Color.parseColor("#1B1D26"),
                    Color.parseColor("#F1F3FA"), Color.parseColor("#C3C9DA"),
                    Color.parseColor("#2F3243"), 14, true),
            new CrazeTheme("emerald", "Craze Emerald", true,
                    Color.parseColor("#0B0E14"), Color.parseColor("#121722"),
                    Color.parseColor("#00E5A0"), Color.parseColor("#0B0E14"),
                    Color.parseColor("#F1F5F9"), Color.parseColor("#94A3B8"),
                    Color.parseColor("#243044"), 14, true),
            new CrazeTheme("ocean", "Midnight Ocean", true,
                    Color.parseColor("#070D1A"), Color.parseColor("#0F1A2E"),
                    Color.parseColor("#38BDF8"), Color.parseColor("#070D1A"),
                    Color.parseColor("#F0F9FF"), Color.parseColor("#93C5FD"),
                    Color.parseColor("#1E3A5F"), 16, true),
            new CrazeTheme("crimson", "Crimson Forge", true,
                    Color.parseColor("#12080A"), Color.parseColor("#1E1013"),
                    Color.parseColor("#F43F5E"), Color.parseColor("#FFFFFF"),
                    Color.parseColor("#FFF1F2"), Color.parseColor("#FDA4AF"),
                    Color.parseColor("#3F1D26"), 12, true),
            new CrazeTheme("amethyst", "Amethyst Void", true,
                    Color.parseColor("#0D0816"), Color.parseColor("#181028"),
                    Color.parseColor("#A855F7"), Color.parseColor("#FFFFFF"),
                    Color.parseColor("#FAF5FF"), Color.parseColor("#C4B5FD"),
                    Color.parseColor("#3B245A"), 16, true),
            new CrazeTheme("amber", "Amber Sunset", true,
                    Color.parseColor("#120C07"), Color.parseColor("#1E160E"),
                    Color.parseColor("#F59E0B"), Color.parseColor("#120C07"),
                    Color.parseColor("#FFFBEB"), Color.parseColor("#FCD34D"),
                    Color.parseColor("#422E17"), 12, true),
            new CrazeTheme("amoled", "AMOLED Pure", true,
                    Color.parseColor("#000000"), Color.parseColor("#0D0D0D"),
                    Color.parseColor("#22C55E"), Color.parseColor("#000000"),
                    Color.parseColor("#FFFFFF"), Color.parseColor("#A3A3A3"),
                    Color.parseColor("#262626"), 14, true),
            new CrazeTheme("slate", "Arctic Slate", true,
                    Color.parseColor("#0F172A"), Color.parseColor("#1E293B"),
                    Color.parseColor("#2DD4BF"), Color.parseColor("#0F172A"),
                    Color.parseColor("#F8FAFC"), Color.parseColor("#94A3B8"),
                    Color.parseColor("#334155"), 18, true)
    );

    private CrazeThemeManager() {}

    @NonNull
    public static List<CrazeTheme> getBuiltInThemes() {
        return BUILT_IN_THEMES;
    }

    @NonNull
    public static CrazeTheme getDefaultTheme() {
        return BUILT_IN_THEMES.get(0);
    }

    public static void addListener(@NonNull Listener listener) {
        if (!sListeners.contains(listener)) sListeners.add(listener);
    }

    public static void removeListener(@NonNull Listener listener) {
        sListeners.remove(listener);
    }

    @NonNull
    public static synchronized CrazeTheme getActiveTheme(@Nullable Context context) {
        if (sCachedTheme != null) return sCachedTheme;
        if (context == null) return getDefaultTheme();
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String json = prefs.getString(KEY_ACTIVE_THEME_JSON, null);
        if (json != null && !json.trim().isEmpty()) {
            try {
                sCachedTheme = CrazeTheme.fromJson(json);
                return sCachedTheme;
            } catch (JSONException ignored) {
                // Fall through to default theme
            }
        }
        sCachedTheme = getDefaultTheme();
        return sCachedTheme;
    }

    public static void saveActiveTheme(@NonNull Context context, @NonNull CrazeTheme theme) {
        final CrazeTheme previous;
        synchronized (CrazeThemeManager.class) {
            previous = sCachedTheme;
            sCachedTheme = theme;
        }
        try {
            SharedPreferences prefs = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit().putString(KEY_ACTIVE_THEME_JSON, theme.toJson().toString()).apply();
        } catch (JSONException ignored) {
            // Safe no-op
        }
        // Only repaint the app when something visible changed (a radius drag still repaints corners).
        if (previous == null || !sameLook(previous, theme)) dispatch(theme);
    }

    private static boolean sameLook(CrazeTheme a, CrazeTheme b) {
        return a.backgroundColor == b.backgroundColor
                && a.surfaceColor == b.surfaceColor
                && a.accentColor == b.accentColor
                && a.accentTextColor == b.accentTextColor
                && a.textPrimaryColor == b.textPrimaryColor
                && a.textSecondaryColor == b.textSecondaryColor
                && a.borderColor == b.borderColor
                && a.cornerRadiusDp == b.cornerRadiusDp;
    }

    private static void dispatch(@NonNull CrazeTheme theme) {
        Runnable r = () -> {
            for (Listener l : sListeners) l.onThemeChanged(theme);
        };
        if (Looper.myLooper() == Looper.getMainLooper()) r.run();
        else MAIN.post(r);
    }

    @NonNull
    public static CrazeTheme resetToDefault(@NonNull Context context) {
        CrazeTheme def = getDefaultTheme();
        saveActiveTheme(context, def);
        return def;
    }

    public static boolean areAnimationsEnabled(@Nullable Context context) {
        return getActiveTheme(context).animationsEnabled;
    }

    @NonNull
    public static String exportThemeJson(@NonNull CrazeTheme theme) {
        try {
            return theme.toJson().toString(2);
        } catch (JSONException e) {
            return "{}";
        }
    }

    /** @return The imported theme, or null if the JSON is invalid. */
    @Nullable
    public static CrazeTheme importThemeJson(@NonNull Context context, @NonNull String rawJson) {
        try {
            CrazeTheme imported = CrazeTheme.fromJson(rawJson);
            saveActiveTheme(context, imported);
            return imported;
        } catch (JSONException e) {
            return null;
        }
    }

    public static GradientDrawable createRoundedDrawable(
            @ColorInt int fillColor,
            @ColorInt int strokeColor,
            int strokeWidthPx,
            float radiusPx
    ) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fillColor);
        d.setCornerRadius(Math.max(0f, radiusPx));
        if (strokeWidthPx > 0) {
            d.setStroke(strokeWidthPx, strokeColor);
        }
        return d;
    }
}
