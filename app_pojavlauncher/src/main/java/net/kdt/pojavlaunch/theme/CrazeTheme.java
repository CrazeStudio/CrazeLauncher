package net.kdt.pojavlaunch.theme;

import android.graphics.Color;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

/** Immutable model representing a full customizable CrazeLauncher theme. */
public class CrazeTheme {
    public final String id;
    public final String name;
    public final boolean isBuiltIn;
    @ColorInt public final int backgroundColor;
    @ColorInt public final int surfaceColor;
    @ColorInt public final int accentColor;
    @ColorInt public final int accentTextColor;
    @ColorInt public final int textPrimaryColor;
    @ColorInt public final int textSecondaryColor;
    @ColorInt public final int borderColor;
    public final int cornerRadiusDp;
    public final boolean animationsEnabled;

    public CrazeTheme(
            @NonNull String id,
            @NonNull String name,
            boolean isBuiltIn,
            @ColorInt int backgroundColor,
            @ColorInt int surfaceColor,
            @ColorInt int accentColor,
            @ColorInt int accentTextColor,
            @ColorInt int textPrimaryColor,
            @ColorInt int textSecondaryColor,
            @ColorInt int borderColor,
            int cornerRadiusDp,
            boolean animationsEnabled
    ) {
        this.id = id;
        this.name = name;
        this.isBuiltIn = isBuiltIn;
        this.backgroundColor = backgroundColor;
        this.surfaceColor = surfaceColor;
        this.accentColor = accentColor;
        this.accentTextColor = accentTextColor;
        this.textPrimaryColor = textPrimaryColor;
        this.textSecondaryColor = textSecondaryColor;
        this.borderColor = borderColor;
        this.cornerRadiusDp = Math.max(0, Math.min(28, cornerRadiusDp));
        this.animationsEnabled = animationsEnabled;
    }

    public CrazeTheme copyWith(
            @Nullable String newId,
            @Nullable String newName,
            @Nullable Integer newBg,
            @Nullable Integer newSurface,
            @Nullable Integer newAccent,
            @Nullable Integer newAccentText,
            @Nullable Integer newTextPrimary,
            @Nullable Integer newTextSecondary,
            @Nullable Integer newBorder,
            @Nullable Integer newRadius,
            @Nullable Boolean newAnimations
    ) {
        return new CrazeTheme(
                newId != null ? newId : this.id,
                newName != null ? newName : this.name,
                false,
                newBg != null ? newBg : this.backgroundColor,
                newSurface != null ? newSurface : this.surfaceColor,
                newAccent != null ? newAccent : this.accentColor,
                newAccentText != null ? newAccentText : this.accentTextColor,
                newTextPrimary != null ? newTextPrimary : this.textPrimaryColor,
                newTextSecondary != null ? newTextSecondary : this.textSecondaryColor,
                newBorder != null ? newBorder : this.borderColor,
                newRadius != null ? newRadius : this.cornerRadiusDp,
                newAnimations != null ? newAnimations : this.animationsEnabled
        );
    }

    public static String toHex(@ColorInt int color) {
        return String.format("#%06X", (0xFFFFFF & color));
    }

    public static int parseHexOrDefault(@Nullable String hex, @ColorInt int fallback) {
        if (hex == null) return fallback;
        String trimmed = hex.trim();
        if (trimmed.isEmpty()) return fallback;
        if (!trimmed.startsWith("#")) trimmed = "#" + trimmed;
        try {
            return Color.parseColor(trimmed);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    public static int contrastTextFor(@ColorInt int bgColor) {
        double luminance = (0.299 * Color.red(bgColor)
                + 0.587 * Color.green(bgColor)
                + 0.114 * Color.blue(bgColor)) / 255.0;
        return luminance > 0.58 ? Color.parseColor("#0B0E14") : Color.WHITE;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("format", "crazelauncher_theme_v1");
        obj.put("id", id);
        obj.put("name", name);
        obj.put("backgroundColor", toHex(backgroundColor));
        obj.put("surfaceColor", toHex(surfaceColor));
        obj.put("accentColor", toHex(accentColor));
        obj.put("accentTextColor", toHex(accentTextColor));
        obj.put("textPrimaryColor", toHex(textPrimaryColor));
        obj.put("textSecondaryColor", toHex(textSecondaryColor));
        obj.put("borderColor", toHex(borderColor));
        obj.put("cornerRadiusDp", cornerRadiusDp);
        obj.put("animationsEnabled", animationsEnabled);
        return obj;
    }

    @NonNull
    public static CrazeTheme fromJson(@NonNull String rawJson) throws JSONException {
        JSONObject obj = new JSONObject(rawJson.trim());
        String name = obj.optString("name", "Imported Theme").trim();
        if (name.isEmpty()) name = "Imported Theme";
        String id = obj.optString("id", "custom_" + System.currentTimeMillis());

        int bg = parseHexOrDefault(obj.optString("backgroundColor"), Color.parseColor("#0B0E14"));
        int surface = parseHexOrDefault(obj.optString("surfaceColor"), Color.parseColor("#121722"));
        int accent = parseHexOrDefault(obj.optString("accentColor"), Color.parseColor("#00E5A0"));
        int accentText = parseHexOrDefault(obj.optString("accentTextColor"), contrastTextFor(accent));
        int textPrimary = parseHexOrDefault(obj.optString("textPrimaryColor"), Color.parseColor("#F1F5F9"));
        int textSecondary = parseHexOrDefault(obj.optString("textSecondaryColor"), Color.parseColor("#94A3B8"));
        int border = parseHexOrDefault(obj.optString("borderColor"), Color.parseColor("#243044"));
        int radius = obj.optInt("cornerRadiusDp", 14);
        boolean animations = obj.optBoolean("animationsEnabled", true);

        return new CrazeTheme(id, name, false, bg, surface, accent, accentText,
                textPrimary, textSecondary, border, radius, animations);
    }
}
