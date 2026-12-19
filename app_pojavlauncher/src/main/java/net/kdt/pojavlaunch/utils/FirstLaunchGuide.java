package net.kdt.pojavlaunch.utils;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import net.kdt.pojavlaunch.theme.CrazeTheme;
import net.kdt.pojavlaunch.theme.CrazeThemeManager;

/**
 * One-time "how to get started" walkthrough shown the first time the launcher is opened.
 * Coloured from the active theme, built in code (no layout file) and safe to dismiss at any step.
 */
public final class FirstLaunchGuide {
    private static final String PREFS = "craze_onboarding";
    private static final String KEY_DONE = "first_launch_guide_done";

    private FirstLaunchGuide() {}

    private static final String[][] STEPS = {
            {"Welcome to CrazeLauncher",
                    "Play Minecraft: Java Edition on your phone. This quick guide shows how to get from "
                            + "zero to playing in a few steps. You can skip it any time."},
            {"1. Add your account",
                    "On the home screen tap the add-account button. Sign in with Microsoft to play online, "
                            + "or use a Local account for offline play and a LittleSkin/Ely.by account if you use those."},
            {"2. Create an instance",
                    "An instance is one Minecraft setup with its own version, mods and worlds. Tap \"New instance\", "
                            + "pick a version (Vanilla, Fabric, Forge, NeoForge or Quilt) and let it install."},
            {"3. Get mods and modpacks",
                    "Use the Mods and Packs entries in the side bar to search Modrinth and CurseForge and install "
                            + "straight into your instance."},
            {"4. Press Play",
                    "Choose your instance and tap Play. The first launch downloads the game files, so keep "
                            + "the screen on and stay on Wi-Fi. A loading screen shows progress."},
            {"5. The in-game menu",
                    "Open the menu from the small handle at the top centre of the screen (or the menu button on the "
                            + "loading screen). It has Force Close, Logs, Keycode, Quick Settings, Controls editor, "
                            + "Recorder and Screenshot."},
            {"6. Make it yours",
                    "Open Settings for video, controls, Java memory and more. Under Themes you can change the "
                            + "look of the whole launcher, and Smart Adjuster tunes game options for your device."},
    };

    /**
     * Shows the guide if it was never completed or skipped.
     * @param onFinished called after the guide is closed (not called if it was not shown)
     * @return true if the guide was shown
     */
    public static boolean showIfNeeded(@NonNull Activity activity, @Nullable Runnable onFinished) {
        if (activity.isFinishing() || activity.isDestroyed()) return false;
        SharedPreferences prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (prefs.getBoolean(KEY_DONE, false)) return false;
        show(activity, onFinished);
        return true;
    }

    /** Shows the guide regardless of whether it was seen before (e.g. from a "Show guide" button). */
    public static void show(@NonNull Activity activity, @Nullable Runnable onFinished) {
        new Presenter(activity, onFinished).show();
    }

    private static final class Presenter {
        private final Activity activity;
        private final Runnable onFinished;
        private final CrazeTheme theme;
        private final float density;
        private Dialog dialog;
        private TextView title, body, back, next, skip;
        private LinearLayout dots;
        private int step = 0;

        Presenter(Activity activity, @Nullable Runnable onFinished) {
            this.activity = activity;
            this.onFinished = onFinished;
            this.theme = CrazeThemeManager.getActiveTheme(activity);
            this.density = activity.getResources().getDisplayMetrics().density;
        }

        private int dp(int v) {
            return Math.round(v * density);
        }

        void show() {
            dialog = new Dialog(activity);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            dialog.setCancelable(true);
            dialog.setOnDismissListener(d -> finish());

            LinearLayout card = new LinearLayout(activity);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(22), dp(22), dp(22), dp(14));
            card.setBackground(CrazeThemeManager.createRoundedDrawable(
                    theme.surfaceColor, theme.borderColor, dp(1), dp(Math.max(8, theme.cornerRadiusDp + 4))));

            title = new TextView(activity);
            title.setTextColor(theme.accentColor);
            title.setTextSize(19f);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            card.addView(title);

            body = new TextView(activity);
            body.setTextColor(theme.textPrimaryColor);
            body.setTextSize(14.5f);
            body.setLineSpacing(dp(3), 1f);
            body.setPadding(0, dp(12), 0, dp(12));
            ScrollView scroll = new ScrollView(activity);
            scroll.addView(body);
            card.addView(scroll, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            dots = new LinearLayout(activity);
            dots.setGravity(Gravity.CENTER);
            dots.setPadding(0, dp(4), 0, dp(10));
            card.addView(dots, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout buttons = new LinearLayout(activity);
            buttons.setGravity(Gravity.CENTER_VERTICAL);
            skip = button("Skip", theme.textSecondaryColor);
            back = button("Back", theme.textSecondaryColor);
            next = button("Next", theme.accentColor);
            next.setTypeface(Typeface.DEFAULT_BOLD);
            buttons.addView(skip);
            View spacer = new View(activity);
            buttons.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
            buttons.addView(back);
            buttons.addView(next);
            card.addView(buttons);

            skip.setOnClickListener(v -> dialog.dismiss());
            back.setOnClickListener(v -> { if (step > 0) { step--; render(); } });
            next.setOnClickListener(v -> {
                if (step < STEPS.length - 1) { step++; render(); }
                else dialog.dismiss();
            });

            dialog.setContentView(card);
            render();
            dialog.show();

            Window w = dialog.getWindow();
            if (w != null) {
                w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                int screenW = activity.getResources().getDisplayMetrics().widthPixels;
                int screenH = activity.getResources().getDisplayMetrics().heightPixels;
                w.setLayout(Math.min(dp(440), Math.round(screenW * 0.92f)),
                        Math.min(dp(420), Math.round(screenH * 0.88f)));
            }
        }

        private TextView button(String text, int color) {
            TextView t = new TextView(activity);
            t.setText(text);
            t.setTextColor(color);
            t.setTextSize(14f);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(14), dp(10), dp(14), dp(10));
            t.setClickable(true);
            t.setFocusable(true);
            return t;
        }

        private void render() {
            title.setText(STEPS[step][0]);
            body.setText(STEPS[step][1]);
            back.setVisibility(step == 0 ? View.INVISIBLE : View.VISIBLE);
            skip.setVisibility(step == STEPS.length - 1 ? View.INVISIBLE : View.VISIBLE);
            next.setText(step == STEPS.length - 1 ? "Let's play" : "Next");

            dots.removeAllViews();
            for (int i = 0; i < STEPS.length; i++) {
                View dot = new View(activity);
                dot.setBackground(CrazeThemeManager.createRoundedDrawable(
                        i == step ? theme.accentColor : theme.borderColor, 0, 0, dp(4)));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        dp(i == step ? 18 : 8), dp(8));
                lp.setMargins(dp(3), 0, dp(3), 0);
                dots.addView(dot, lp);
            }
        }

        private void finish() {
            // Finished or skipped: do not show again.
            activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putBoolean(KEY_DONE, true).apply();
            if (onFinished != null) onFinished.run();
        }
    }
}
