package net.kdt.pojavlaunch.theme;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableContainer;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.ScaleDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.widget.CompoundButtonCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import git.artdeell.mojo.R;

/**
 * Applies a {@link CrazeTheme} to the whole running UI.
 *
 * The launcher's layouts and drawables reference the stock palette from colors.xml. Instead of
 * rewriting every layout, this walks a live view tree and swaps every stock-palette colour (text,
 * tints, backgrounds, gradient fills, corner radii) for the matching colour of the active theme.
 * Each view remembers which palette it currently shows, so switching themes repeatedly always maps
 * from what is really on screen.
 *
 * Views tagged with {@code R.id.craze_theme_skip} (and their children) are left alone, for places
 * that colour themselves from the theme directly (e.g. the theme preview).
 */
public final class CrazeThemeApplier {
    private CrazeThemeApplier() {}

    // Palette roles
    private static final int BG = 0, BG_BAR = 1, SURFACE = 2, SURFACE_TOP = 3, SURFACE_BOTTOM = 4,
            SURFACE_HOVER = 5, ACCENT = 6, ACCENT_LIGHT = 7, ACCENT_DARK = 8, ON_ACCENT = 9,
            TEXT1 = 10, TEXT2 = 11, TEXT3 = 12, ROLE_COUNT = 13;

    // The same RGB can mean different things as text vs. as a fill (text on an accent button is the
    // same charcoal as the app background), so each kind of lookup has its own priority order.
    private static final int[] FILL_ORDER = {BG, BG_BAR, SURFACE, SURFACE_TOP, SURFACE_BOTTOM,
            SURFACE_HOVER, ACCENT, ACCENT_LIGHT, ACCENT_DARK, ON_ACCENT, TEXT1, TEXT2, TEXT3};
    private static final int[] TEXT_ORDER = {ON_ACCENT, TEXT1, TEXT2, TEXT3, ACCENT, ACCENT_LIGHT,
            ACCENT_DARK, BG, BG_BAR, SURFACE, SURFACE_TOP, SURFACE_BOTTOM, SURFACE_HOVER};

    private static final int BASE_RADIUS_DP = 14;

    private static final int[][] STATE_SAMPLES = {
            {android.R.attr.state_pressed},
            {android.R.attr.state_selected},
            {android.R.attr.state_checked},
            {android.R.attr.state_focused},
            {-android.R.attr.state_enabled},
            {}
    };

    private static final class Palette {
        final int[] c;
        final int radiusDp;

        Palette(int[] c, int radiusDp) {
            this.c = c;
            this.radiusDp = radiusDp;
        }

        boolean sameAs(Palette o) {
            if (o == this) return true;
            if (o == null || o.radiusDp != radiusDp) return false;
            for (int i = 0; i < ROLE_COUNT; i++) if ((c[i] & 0xFFFFFF) != (o.c[i] & 0xFFFFFF)) return false;
            return true;
        }
    }

    /** The stock palette from colors.xml, which every freshly inflated view starts with. */
    private static final Palette DEFAULT = new Palette(new int[]{
            0xFF1B1D26, // BG
            0xFF1F212C, // BG_BAR
            0xFF252836, // SURFACE
            0xFF2B2F3F, // SURFACE_TOP
            0xFF20222E, // SURFACE_BOTTOM
            0xFF2F3345, // SURFACE_HOVER
            0xFF9AA5FF, // ACCENT
            0xFFC1C8FF, // ACCENT_LIGHT
            0xFF8791F7, // ACCENT_DARK
            0xFF1B1D26, // ON_ACCENT
            0xFFF1F3FA, // TEXT1
            0xFFC3C9DA, // TEXT2
            0xFF8B93A8  // TEXT3
    }, BASE_RADIUS_DP);

    private static Palette sCachedPalette = DEFAULT;
    private static CrazeTheme sCachedFor = null;
    /** Becomes true once any non-stock palette was applied; until then the default theme is free. */
    private static boolean sEverThemed = false;

    private static int mix(int a, int b, float t) {
        return Color.rgb(
                Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    private static synchronized Palette paletteOf(@NonNull CrazeTheme t) {
        if (t == sCachedFor) return sCachedPalette;
        int[] d = DEFAULT.c;
        boolean stock = (t.backgroundColor & 0xFFFFFF) == (d[BG] & 0xFFFFFF)
                && (t.surfaceColor & 0xFFFFFF) == (d[SURFACE] & 0xFFFFFF)
                && (t.accentColor & 0xFFFFFF) == (d[ACCENT] & 0xFFFFFF)
                && (t.accentTextColor & 0xFFFFFF) == (d[ON_ACCENT] & 0xFFFFFF)
                && (t.textPrimaryColor & 0xFFFFFF) == (d[TEXT1] & 0xFFFFFF)
                && (t.textSecondaryColor & 0xFFFFFF) == (d[TEXT2] & 0xFFFFFF);
        int[] c;
        if (stock) {
            c = d;
        } else {
            c = new int[ROLE_COUNT];
            c[BG] = t.backgroundColor | 0xFF000000;
            c[SURFACE] = t.surfaceColor | 0xFF000000;
            c[BG_BAR] = mix(c[BG], c[SURFACE], 0.35f);
            c[SURFACE_TOP] = mix(c[SURFACE], Color.WHITE, 0.05f);
            c[SURFACE_BOTTOM] = mix(c[BG], c[SURFACE], 0.6f);
            c[SURFACE_HOVER] = mix(c[SURFACE], Color.WHITE, 0.09f);
            c[ACCENT] = t.accentColor | 0xFF000000;
            c[ACCENT_LIGHT] = mix(c[ACCENT], Color.WHITE, 0.25f);
            c[ACCENT_DARK] = mix(c[ACCENT], Color.BLACK, 0.12f);
            c[ON_ACCENT] = t.accentTextColor | 0xFF000000;
            c[TEXT1] = t.textPrimaryColor | 0xFF000000;
            c[TEXT2] = t.textSecondaryColor | 0xFF000000;
            c[TEXT3] = mix(c[TEXT2], c[BG], 0.4f);
        }
        sCachedFor = t;
        sCachedPalette = new Palette(c, t.cornerRadiusDp);
        return sCachedPalette;
    }

    /** Everything needed while converting one view. */
    private static final class Job {
        final Palette srcA;      // palette the view currently shows
        final Palette srcB;      // stock palette (fallback for drawables swapped in later)
        final Palette dst;
        final float radiusScale;
        final float density;

        Job(Palette srcA, Palette dst, float density) {
            this.srcA = srcA;
            this.srcB = srcA == DEFAULT ? null : DEFAULT;
            this.dst = dst;
            this.radiusScale = srcA.radiusDp == 0 ? 1f : (float) dst.radiusDp / (float) srcA.radiusDp;
            this.density = density;
        }

        int map(int color, boolean text) {
            int m = lookup(srcA, color, text);
            if (m != color || srcB == null) return m;
            return lookup(srcB, color, text);
        }

        private int lookup(Palette src, int color, boolean text) {
            int rgb = color & 0xFFFFFF;
            int[] order = text ? TEXT_ORDER : FILL_ORDER;
            for (int role : order) {
                if ((src.c[role] & 0xFFFFFF) == rgb) {
                    return (color & 0xFF000000) | (dst.c[role] & 0xFFFFFF);
                }
            }
            return color;
        }
    }

    // ------------------------------------------------------------------------------ public API

    /** Recolors {@code root} and everything below it with {@code theme}. Free for the stock theme. */
    public static void apply(@Nullable View root, @NonNull CrazeTheme theme) {
        if (root == null) return;
        Palette dst = paletteOf(theme);
        if (!sEverThemed && dst.sameAs(DEFAULT)) return;
        if (!dst.sameAs(DEFAULT)) sEverThemed = true;
        walk(root, dst);
    }

    /** Convenience for freshly created views that should follow the active theme. */
    public static void applyActive(@Nullable View root) {
        if (root == null) return;
        apply(root, CrazeThemeManager.getActiveTheme(root.getContext()));
    }

    // -------------------------------------------------------------------------------- traversal

    private static void walk(@NonNull View v, @NonNull Palette dst) {
        if (v.getTag(R.id.craze_theme_skip) != null) return;
        try {
            applyToView(v, dst);
        } catch (Throwable ignored) {
            // A single odd view must never take the whole screen down.
        }
        if (v instanceof RecyclerView) watchRecycler((RecyclerView) v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), dst);
        }
    }

    private static void watchRecycler(@NonNull RecyclerView rv) {
        if (rv.getTag(R.id.craze_theme_recycler) != null) return;
        rv.setTag(R.id.craze_theme_recycler, Boolean.TRUE);
        rv.addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
            @Override
            public void onChildViewAttachedToWindow(@NonNull View view) {
                applyActive(view);
            }

            @Override
            public void onChildViewDetachedFromWindow(@NonNull View view) {}
        });
    }

    private static void applyToView(@NonNull View v, @NonNull Palette dst) {
        Object tag = v.getTag(R.id.craze_theme_palette);
        Palette current = tag instanceof Palette ? (Palette) tag : DEFAULT;
        if (current == dst) return;
        if (current.sameAs(dst)) {
            v.setTag(R.id.craze_theme_palette, dst);
            return;
        }
        Job job = new Job(current, dst, v.getResources().getDisplayMetrics().density);

        if (v instanceof TextView) {
            TextView tv = (TextView) v;
            ColorStateList text = tv.getTextColors();
            ColorStateList newText = remapList(text, job, true);
            if (newText != text) tv.setTextColor(newText);
            ColorStateList hint = tv.getHintTextColors();
            ColorStateList newHint = remapList(hint, job, true);
            if (newHint != hint) tv.setHintTextColor(newHint);
        }
        if (v instanceof ImageView) {
            ImageView iv = (ImageView) v;
            ColorStateList tint = ImageViewCompat.getImageTintList(iv);
            ColorStateList newTint = remapList(tint, job, false);
            if (newTint != tint) ImageViewCompat.setImageTintList(iv, newTint);
        }
        if (v instanceof CompoundButton) {
            CompoundButton cb = (CompoundButton) v;
            ColorStateList tint = CompoundButtonCompat.getButtonTintList(cb);
            ColorStateList newTint = remapList(tint, job, false);
            if (newTint != tint) CompoundButtonCompat.setButtonTintList(cb, newTint);
        }
        if (v instanceof ProgressBar) {
            ProgressBar pb = (ProgressBar) v;
            ColorStateList p = pb.getProgressTintList();
            ColorStateList np = remapList(p, job, false);
            if (np != p) pb.setProgressTintList(np);
            ColorStateList pbg = pb.getProgressBackgroundTintList();
            ColorStateList npbg = remapList(pbg, job, false);
            if (npbg != pbg) pb.setProgressBackgroundTintList(npbg);
            ColorStateList ind = pb.getIndeterminateTintList();
            ColorStateList nind = remapList(ind, job, false);
            if (nind != ind) pb.setIndeterminateTintList(nind);
            remapDrawable(pb.getProgressDrawable(), job, 0);
        }
        if (v instanceof SeekBar) {
            SeekBar sb = (SeekBar) v;
            ColorStateList thumb = sb.getThumbTintList();
            ColorStateList nthumb = remapList(thumb, job, false);
            if (nthumb != thumb) sb.setThumbTintList(nthumb);
        }

        ColorStateList bgTint = ViewCompat.getBackgroundTintList(v);
        ColorStateList newBgTint = remapList(bgTint, job, false);
        if (newBgTint != bgTint) ViewCompat.setBackgroundTintList(v, newBgTint);

        Drawable bg = v.getBackground();
        if (bg != null) remapDrawable(bg, job, 0);

        v.setTag(R.id.craze_theme_palette, dst);
    }

    // ------------------------------------------------------------------------------- remapping

    /** @return the same instance if nothing changed, otherwise a new list. */
    @Nullable
    private static ColorStateList remapList(@Nullable ColorStateList cs, Job job, boolean text) {
        if (cs == null) return null;
        if (!cs.isStateful()) {
            int c = cs.getDefaultColor();
            int m = job.map(c, text);
            return m == c ? cs : ColorStateList.valueOf(m);
        }
        int[] colors = new int[STATE_SAMPLES.length];
        boolean changed = false;
        for (int i = 0; i < STATE_SAMPLES.length; i++) {
            int c = cs.getColorForState(STATE_SAMPLES[i], cs.getDefaultColor());
            int m = job.map(c, text);
            if (m != c) changed = true;
            colors[i] = m;
        }
        return changed ? new ColorStateList(STATE_SAMPLES, colors) : cs;
    }

    private static void remapDrawable(@Nullable Drawable drawable, Job job, int depth) {
        if (drawable == null || depth > 6) return;
        Drawable d = drawable.mutate();

        if (d instanceof ColorDrawable) {
            ColorDrawable cd = (ColorDrawable) d;
            int c = cd.getColor();
            int m = job.map(c, false);
            if (m != c) cd.setColor(m);
            return;
        }

        if (d instanceof GradientDrawable) {
            remapGradient((GradientDrawable) d, job);
            return;
        }

        if (d instanceof LayerDrawable) {
            LayerDrawable ld = (LayerDrawable) d;
            for (int i = 0; i < ld.getNumberOfLayers(); i++) {
                remapDrawable(ld.getDrawable(i), job, depth + 1);
            }
            return;
        }

        if (d instanceof InsetDrawable && Build.VERSION.SDK_INT >= 21) {
            remapDrawable(((InsetDrawable) d).getDrawable(), job, depth + 1);
            return;
        }

        if (d instanceof ScaleDrawable) {
            remapDrawable(((ScaleDrawable) d).getDrawable(), job, depth + 1);
            return;
        }

        if (Build.VERSION.SDK_INT >= 23 && d instanceof android.graphics.drawable.ClipDrawable) {
            remapDrawable(((android.graphics.drawable.ClipDrawable) d).getDrawable(), job, depth + 1);
            return;
        }

        if (d instanceof DrawableContainer) {
            Drawable.ConstantState state = d.getConstantState();
            if (state instanceof DrawableContainer.DrawableContainerState) {
                Drawable[] children = ((DrawableContainer.DrawableContainerState) state).getChildren();
                if (children != null) {
                    for (Drawable child : children) remapDrawable(child, job, depth + 1);
                }
            }
        }
    }

    private static void remapGradient(@NonNull GradientDrawable gd, Job job) {
        if (Build.VERSION.SDK_INT < 24) return; // getters only exist on 24+
        int[] colors = gd.getColors();
        if (colors != null) {
            int[] mapped = new int[colors.length];
            boolean changed = false;
            for (int i = 0; i < colors.length; i++) {
                mapped[i] = job.map(colors[i], false);
                if (mapped[i] != colors[i]) changed = true;
            }
            if (changed) gd.setColors(mapped);
        } else {
            ColorStateList fill = gd.getColor();
            if (fill != null) {
                int c = fill.getDefaultColor();
                int m = job.map(c, false);
                if (m != c) gd.setColor(m);
            }
        }
        // Card-like corners follow the theme's corner radius; tiny dots and full pills stay as is.
        if (job.radiusScale != 1f) {
            float r = gd.getCornerRadius();
            if (r >= 6f * job.density && r <= 30f * job.density) {
                gd.setCornerRadius(Math.min(r * job.radiusScale, 28f * job.density));
            }
        }
    }
}
