package net.kdt.pojavlaunch.utils;

import android.animation.Animator;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.StateListAnimator;
import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewPropertyAnimator;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.AdapterView;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.SeekBar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import net.kdt.pojavlaunch.theme.CrazeThemeManager;

import java.util.ArrayList;
import java.util.List;

import git.artdeell.mojo.R;

/**
 * Launcher motion toolkit. Every entry point is a no-op when the user has disabled animations
 * system-wide (Developer options / battery saver) or turned off "smooth UI animations" in the
 * Themes settings, so the UI stays fully usable (and fast) without motion.
 */
public final class CrazeAnimationUtils {
    private CrazeAnimationUtils() {}

    /** Handle for ambient/idle animations so screens can pause, resume and cancel them. */
    public static final class Loops {
        private final List<Animator> mAnimators = new ArrayList<>();

        void add(@Nullable Animator animator) {
            if (animator == null) return;
            mAnimators.add(animator);
            animator.start();
        }

        public void pause() {
            for (Animator a : mAnimators) if (a.isStarted() && !a.isPaused()) a.pause();
        }

        public void resume() {
            for (Animator a : mAnimators) if (a.isPaused()) a.resume();
        }

        public void cancel() {
            for (Animator a : mAnimators) {
                a.cancel();
                // Loops render their view into a hardware layer; release it when they stop.
                if (a instanceof ObjectAnimator && ((ObjectAnimator) a).getTarget() instanceof View) {
                    ((View) ((ObjectAnimator) a).getTarget()).setLayerType(View.LAYER_TYPE_NONE, null);
                }
            }
            mAnimators.clear();
        }
    }

    public static boolean animationsEnabled(@Nullable View view) {
        if (view == null) return false;
        if (!CrazeThemeManager.areAnimationsEnabled(view.getContext())) return false;
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled();
    }

    private static float dp(@NonNull View v, float value) {
        return value * v.getResources().getDisplayMetrics().density;
    }

    // ------------------------------------------------------------------ touch feedback

    /** Springy press feedback driven by the view's pressed state (does not touch click/touch listeners). */
    public static void attachTouchFeedback(@Nullable View view) {
        if (view == null || view.getTag(R.id.craze_touch_feedback) != null) return;
        if (view.getStateListAnimator() != null) return;
        view.setTag(R.id.craze_touch_feedback, Boolean.TRUE);

        StateListAnimator list = new StateListAnimator();
        list.addState(new int[]{android.R.attr.state_pressed},
                scaleTo(view, 0.95f, 90, new DecelerateInterpolator()));
        list.addState(new int[]{}, scaleTo(view, 1f, 240, new OvershootInterpolator(2.4f)));
        view.setStateListAnimator(list);
    }

    private static ObjectAnimator scaleTo(View v, float scale, long duration, TimeInterpolator interpolator) {
        ObjectAnimator a = ObjectAnimator.ofPropertyValuesHolder(v,
                PropertyValuesHolder.ofFloat(View.SCALE_X, scale),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, scale));
        a.setDuration(duration);
        a.setInterpolator(interpolator);
        return a;
    }

    public static void attachTouchFeedbackRecursively(@Nullable View root) {
        if (root == null || shouldSkip(root)) return;
        if (root.isClickable() && root.getId() != android.R.id.content) attachTouchFeedback(root);
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                attachTouchFeedbackRecursively(group.getChildAt(i));
            }
        }
    }

    private static boolean shouldSkip(View v) {
        return v instanceof AdapterView || v instanceof EditText || v instanceof SeekBar
                || v instanceof CompoundButton
                || v.getClass().getName().contains("RecyclerView");
    }

    // ------------------------------------------------------------------ entrances

    private static void enter(@Nullable View v, float dx, float dy, float fromScale, long delay, long duration) {
        if (v == null) return;
        final ViewPropertyAnimator pa = v.animate();
        pa.cancel();
        v.setAlpha(0f);
        v.setTranslationX(dx);
        v.setTranslationY(dy);
        pa.alpha(1f).translationX(0f).translationY(0f);
        if (fromScale != 1f) {
            v.setScaleX(fromScale);
            v.setScaleY(fromScale);
            pa.scaleX(1f).scaleY(1f);
        }
        pa.setStartDelay(delay)
                .setDuration(duration)
                .setInterpolator(new DecelerateInterpolator(1.7f))
                .withEndAction(() -> v.animate().setStartDelay(0))
                .start();
    }

    public static void animateEntrance(@Nullable View view, long delayMs) {
        if (!animationsEnabled(view)) return;
        enter(view, 0f, dp(view, 14), 1f, delayMs, 380);
    }

    public static void animateStaggeredChildren(@Nullable ViewGroup container) {
        if (container == null || !animationsEnabled(container)) return;
        for (int i = 0; i < container.getChildCount(); i++) {
            animateEntrance(container.getChildAt(i), i * 55L);
        }
    }

    /** Slide+fade for a screen that was just pushed (settings, instances, mod browser, ...). */
    public static void animateScreenEnter(@Nullable View screen) {
        if (!animationsEnabled(screen)) return;
        enter(screen, dp(screen, 28), 0f, 1f, 0L, 280);
    }

    public static void animateTopBar(@Nullable View bar) {
        if (!animationsEnabled(bar)) return;
        enter(bar, 0f, -dp(bar, 16), 1f, 0L, 260);
    }

    public static void playLauncherIntro(@Nullable View root) {
        if (!animationsEnabled(root)) return;

        // Sidebar slides in from the left, item by item.
        int[] nav = {R.id.nav_home, R.id.nav_instances, R.id.nav_mods, R.id.nav_packs,
                R.id.nav_settings, R.id.nav_more};
        long delay = 0;
        for (int id : nav) {
            View v = root.findViewById(id);
            if (v != null) {
                enter(v, -dp(root, 18), 0f, 1f, delay, 340);
                delay += 45;
            }
        }

        // Main column rises in, top to bottom.
        View account = root.findViewById(R.id.account_spinner);
        View addAccount = root.findViewById(R.id.add_account_button);
        enter(account, 0f, dp(root, 12), 1f, 100, 360);
        enter(addAccount, 0f, dp(root, 12), 1f, 140, 360);
        enter(root.findViewById(R.id.hero_card), 0f, dp(root, 10), 0.96f, 180, 460);
        enter(root.findViewById(R.id.current_instance_card), 0f, dp(root, 16), 1f, 260, 400);

        int[] cards = {R.id.card_new_instance, R.id.card_mods, R.id.card_modpacks,
                R.id.custom_control_button, R.id.system_settings_card};
        long cardDelay = 340;
        for (int id : cards) {
            View v = root.findViewById(id);
            if (v != null) {
                enter(v, 0f, dp(root, 18), 1f, cardDelay, 380);
                cardDelay += 60;
            }
        }

        // RAM bar fills up instead of snapping to its value.
        View barView = root.findViewById(R.id.system_ram_bar);
        if (barView instanceof ProgressBar) {
            ProgressBar bar = (ProgressBar) barView;
            int target = bar.getProgress();
            if (target > 0) {
                bar.setProgress(0);
                ObjectAnimator fill = ObjectAnimator.ofInt(bar, "progress", 0, target);
                fill.setDuration(900);
                fill.setStartDelay(650);
                fill.setInterpolator(new DecelerateInterpolator());
                fill.start();
            }
        }
    }

    // ------------------------------------------------------------------ idle loops

    private static ObjectAnimator loop(View v, long duration, TimeInterpolator interpolator,
                                       long startDelay, PropertyValuesHolder... holders) {
        // Animating a view that lives in its own hardware layer only moves a texture on the GPU
        // instead of re-drawing the view every frame, which keeps the home screen smooth.
        v.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        ObjectAnimator a = ObjectAnimator.ofPropertyValuesHolder(v, holders);
        a.setDuration(duration);
        a.setInterpolator(interpolator);
        a.setStartDelay(startDelay);
        a.setRepeatCount(ValueAnimator.INFINITE);
        a.setRepeatMode(ValueAnimator.REVERSE);
        return a;
    }

    public static Loops startHeroLoops(@Nullable View root) {
        Loops loops = new Loops();
        if (!animationsEnabled(root)) return loops;
        TimeInterpolator ease = new AccelerateDecelerateInterpolator();

        View clouds = root.findViewById(R.id.hero_clouds);
        if (clouds != null) {
            loops.add(loop(clouds, 9000, new LinearInterpolator(), 0,
                    PropertyValuesHolder.ofFloat(View.TRANSLATION_X, -dp(root, 24), dp(root, 24))));
        }
        View block = root.findViewById(R.id.hero_block);
        if (block != null) {
            loops.add(loop(block, 2600, ease, 0,
                    PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, 0f, -dp(root, 6)),
                    PropertyValuesHolder.ofFloat(View.ROTATION, -2f, 2f)));
        }
        View creeper = root.findViewById(R.id.hero_creeper);
        if (creeper != null) {
            loops.add(loop(creeper, 1800, ease, 300,
                    PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, 0f, -dp(root, 2)),
                    PropertyValuesHolder.ofFloat(View.ROTATION, -3f, 3f)));
        }
        View diamond = root.findViewById(R.id.hero_diamond);
        if (diamond != null) {
            loops.add(loop(diamond, 1700, ease, 150,
                    PropertyValuesHolder.ofFloat(View.SCALE_X, 0.92f, 1.12f),
                    PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.92f, 1.12f),
                    PropertyValuesHolder.ofFloat(View.ROTATION, -8f, 8f),
                    PropertyValuesHolder.ofFloat(View.ALPHA, 0.85f, 1f)));
        }
        View sword = root.findViewById(R.id.hero_sword);
        if (sword != null) {
            loops.add(loop(sword, 2200, ease, 500,
                    PropertyValuesHolder.ofFloat(View.ROTATION, -10f, 10f),
                    PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, -dp(root, 3), dp(root, 3))));
        }
        View torch = root.findViewById(R.id.side_torch);
        if (torch != null) {
            loops.add(loop(torch, 380, ease, 0,
                    PropertyValuesHolder.ofFloat(View.ALPHA, 0.78f, 1f),
                    PropertyValuesHolder.ofFloat(View.SCALE_X, 0.96f, 1.05f),
                    PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.96f, 1.05f)));
        }
        // Nudge the play arrow (not the button itself: the button already has press-scale feedback).
        View play = root.findViewById(R.id.play_button);
        if (play instanceof ViewGroup && ((ViewGroup) play).getChildCount() > 0) {
            View arrow = ((ViewGroup) play).getChildAt(0);
            loops.add(loop(arrow, 900, ease, 600,
                    PropertyValuesHolder.ofFloat(View.TRANSLATION_X, 0f, dp(root, 3)),
                    PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.12f),
                    PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.12f)));
        }
        return loops;
    }

    public static Loops startFloating(@Nullable View view) {
        Loops loops = new Loops();
        if (!animationsEnabled(view)) return loops;
        loops.add(loop(view, 2400, new AccelerateDecelerateInterpolator(), 0,
                PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, 0f, -dp(view, 5))));
        return loops;
    }

    public static void animateClickBounce(@Nullable View view) {
        if (!animationsEnabled(view)) return;
        view.animate().cancel();
        view.setScaleX(0.9f);
        view.setScaleY(0.9f);
        view.animate().scaleX(1f).scaleY(1f).setDuration(260)
                .setInterpolator(new OvershootInterpolator(2.6f)).start();
    }
}
