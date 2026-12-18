package net.kdt.pojavlaunch.theme;

import android.view.View;

import androidx.annotation.Nullable;

import git.artdeell.mojo.R;

/** Small helpers for screens that swap a view's drawables/colours at runtime. */
public final class CrazeThemeViews {
    private CrazeThemeViews() {}

    /**
     * Call after a view (and its children) were given stock drawables/colours again, e.g. via
     * setBackgroundResource(). Forgets what palette the view showed and re-themes it.
     */
    public static void reapply(@Nullable View view) {
        if (view == null) return;
        view.setTag(R.id.craze_theme_palette, null);
        CrazeThemeApplier.applyActive(view);
    }

    /** Marks a view subtree as manually coloured so the global applier leaves it alone. */
    public static void skip(@Nullable View view) {
        if (view != null) view.setTag(R.id.craze_theme_skip, Boolean.TRUE);
    }
}
