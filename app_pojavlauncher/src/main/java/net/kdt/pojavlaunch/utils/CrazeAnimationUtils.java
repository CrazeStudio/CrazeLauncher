package net.kdt.pojavlaunch.utils;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import androidx.annotation.Nullable;

import git.artdeell.mojo.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Universal, crash-safe fluid animation & tactile touch feedback engine for CrazeLauncher.
 */
public final class CrazeAnimationUtils {

    private static final AccelerateDecelerateInterpolator PRESS_INTERPOLATOR = new AccelerateDecelerateInterpolator();
    private static final OvershootInterpolator RELEASE_INTERPOLATOR = new OvershootInterpolator(1.5f);
    private static final DecelerateInterpolator ENTRANCE_INTERPOLATOR = new DecelerateInterpolator(1.5f);

    private CrazeAnimationUtils() {}

    /**
     * Holds endless ambient animations (floating blocks, drifting clouds) so the owner can
     * pause them with the screen and cancel them when the view is destroyed.
     */
    public static final class Loops {
        private final List<ObjectAnimator> mAnimators = new ArrayList<>();

        void add(ObjectAnimator animator) {
            mAnimators.add(animator);
        }

        public void pause() {
            for (ObjectAnimator a : mAnimators) {
                try {
                    if (a.isRunning() && !a.isPaused()) a.pause();
                } catch (Throwable ignored) {}
            }
        }

        public void resume() {
            for (ObjectAnimator a : mAnimators) {
                try {
                    if (a.isPaused()) a.resume();
                } catch (Throwable ignored) {}
            }
        }

        public void cancel() {
            for (ObjectAnimator a : mAnimators) {
                try {
                    a.cancel();
                } catch (Throwable ignored) {}
            }
            mAnimators.clear();
        }
    }

    /** False when the user turned system animations off (accessibility / battery saver). */
    public static boolean animationsEnabled(@Nullable View view) {
        if (view == null) return false;
        try {
            return Settings.Global.getFloat(view.getContext().getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f;
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * Attaches an ultra-smooth physical spring touch feedback animation to a view.
     * Scale down on press (0.93x), spring overshoot on release (1.0x), plus tactile haptic tap.
     * Does not intercept click events (returns false).
     */
    @SuppressLint("ClickableViewAccessibility")
    public static void attachTouchFeedback(@Nullable View view) {
        if (view == null) return;
        view.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    try {
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    } catch (Throwable ignored) {}
                    v.animate()
                            .scaleX(0.93f)
                            .scaleY(0.93f)
                            .setDuration(60)
                            .setInterpolator(PRESS_INTERPOLATOR)
                            .start();
                    break;
                case MotionEvent.ACTION_UP:
                    v.animate()
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .setDuration(160)
                            .setInterpolator(RELEASE_INTERPOLATOR)
                            .start();
                    break;
                case MotionEvent.ACTION_CANCEL:
                    v.animate()
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .setDuration(100)
                            .setInterpolator(PRESS_INTERPOLATOR)
                            .start();
                    break;
            }
            return false;
        });
    }

    /**
     * Recursively attaches spring touch feedback to all clickable or focusable views in a view hierarchy.
     */
    public static void attachTouchFeedbackRecursively(@Nullable View view) {
        if (view == null) return;

        if (view.isClickable() || view.isFocusable() || view instanceof android.widget.Button || view instanceof android.widget.ImageButton || view.hasOnClickListeners()) {
            attachTouchFeedback(view);
        }

        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                attachTouchFeedbackRecursively(group.getChildAt(i));
            }
        }
    }

    /**
     * Smooth cascaded slide & fade entrance for cards and views.
     */
    public static void animateEntrance(@Nullable View view, long delayMs) {
        if (view == null) return;
        view.setAlpha(0f);
        view.setTranslationY(20f);
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delayMs)
                .setDuration(220)
                .setInterpolator(ENTRANCE_INTERPOLATOR)
                .start();
    }

    /**
     * Smoothly staggers child views in a container with fluid entrance animation.
     */
    public static void animateStaggeredChildren(@Nullable ViewGroup container) {
        if (container == null) return;
        int count = container.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = container.getChildAt(i);
            if (child != null) {
                animateEntrance(child, i * 30L);
            }
        }
    }

    /**
     * Home screen intro: the screen fades in, then the hero banner, launch card and quick-action
     * cards rise in one after another.
     */
    public static void playLauncherIntro(@Nullable View root) {
        if (root == null) return;
        root.setAlpha(0f);
        root.animate().alpha(1f).setDuration(180).setInterpolator(ENTRANCE_INTERPOLATOR).start();

        int[] ids = {
                R.id.hero_card,
                R.id.current_instance_card,
                R.id.card_new_instance,
                R.id.card_mods,
                R.id.card_modpacks,
                R.id.custom_control_button
        };
        long delay = 0L;
        for (int id : ids) {
            animateEntrance(root.findViewById(id), delay);
            delay += 60L;
        }
    }

    /**
     * Starts the endless hero animations: the grass block and diamond float, the creeper bobs
     * and the clouds drift. Returns a handle to pause or cancel them.
     */
    public static Loops startHeroLoops(@Nullable View root) {
        Loops loops = new Loops();
        if (root == null || !animationsEnabled(root)) return loops;
        float density = root.getResources().getDisplayMetrics().density;

        bob(loops, root.findViewById(R.id.hero_block), 7f * density, 2600L, 0L, 3f);
        bob(loops, root.findViewById(R.id.hero_diamond), 5f * density, 1900L, 400L, 10f);
        bob(loops, root.findViewById(R.id.hero_creeper), 2f * density, 1200L, 200L, 0f);

        View clouds = root.findViewById(R.id.hero_clouds);
        if (clouds != null) {
            ObjectAnimator drift = ObjectAnimator.ofFloat(clouds, View.TRANSLATION_X,
                    -14f * density, 14f * density);
            configureLoop(drift, 9000L, 0L);
            loops.add(drift);
        }
        return loops;
    }

    /**
     * Gently floats a single view up and down (used for empty-state illustrations).
     */
    public static Loops startFloating(@Nullable View view) {
        Loops loops = new Loops();
        if (view == null || !animationsEnabled(view)) return loops;
        float density = view.getResources().getDisplayMetrics().density;
        bob(loops, view, 6f * density, 2200L, 0L, 3f);
        return loops;
    }

    private static void bob(Loops loops, @Nullable View view, float amplitudePx,
                            long durationMs, long startDelayMs, float rotationDeg) {
        if (view == null) return;
        ObjectAnimator y = ObjectAnimator.ofFloat(view, View.TRANSLATION_Y, -amplitudePx, amplitudePx);
        configureLoop(y, durationMs, startDelayMs);
        loops.add(y);
        if (rotationDeg != 0f) {
            ObjectAnimator r = ObjectAnimator.ofFloat(view, View.ROTATION, -rotationDeg, rotationDeg);
            configureLoop(r, durationMs * 3 / 2, startDelayMs);
            loops.add(r);
        }
    }

    private static void configureLoop(ObjectAnimator animator, long durationMs, long startDelayMs) {
        animator.setDuration(durationMs);
        animator.setStartDelay(startDelayMs);
        animator.setRepeatMode(ValueAnimator.REVERSE);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new AccelerateDecelerateInterpolator());
        animator.start();
    }

    /**
     * Performs a punchy programmatic button click animation.
     */
    public static void animateClickBounce(@Nullable View view) {
        if (view == null) return;
        try {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        } catch (Throwable ignored) {}
        view.animate()
                .scaleX(0.91f)
                .scaleY(0.91f)
                .setDuration(60)
                .setInterpolator(PRESS_INTERPOLATOR)
                .withEndAction(() -> {
                    if (view.isAttachedToWindow()) {
                        view.animate()
                                .scaleX(1.0f)
                                .scaleY(1.0f)
                                .setDuration(160)
                                .setInterpolator(RELEASE_INTERPOLATOR)
                                .start();
                    }
                })
                .start();
    }
}
