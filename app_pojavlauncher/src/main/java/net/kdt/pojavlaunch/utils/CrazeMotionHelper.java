package net.kdt.pojavlaunch.utils;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import androidx.annotation.ColorInt;
import androidx.annotation.Nullable;

import net.kdt.pojavlaunch.theme.CrazeThemeManager;

/** Theme-aware motion helpers for smooth UI transitions and tactile press feedback. */
public final class CrazeMotionHelper {
    private CrazeMotionHelper() {}

    public static void animatePopIn(@Nullable View view, long delayMs) {
        if (view == null) return;
        if (!CrazeThemeManager.areAnimationsEnabled(view.getContext())) {
            view.setAlpha(1f);
            view.setScaleX(1f);
            view.setScaleY(1f);
            view.setTranslationY(0f);
            return;
        }
        view.animate().cancel();
        view.setAlpha(0f);
        view.setScaleX(0.95f);
        view.setScaleY(0.95f);
        view.setTranslationY(14f);
        view.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setStartDelay(Math.max(0L, delayMs))
                .setDuration(260L)
                .setInterpolator(new OvershootInterpolator(0.9f))
                // The animator is shared per view: clear the delay or every later press-scale
                // on this view would start late by the same amount.
                .withEndAction(() -> view.animate().setStartDelay(0L))
                .start();
    }

    public static void animateStaggeredChildren(@Nullable ViewGroup container) {
        if (container == null) return;
        int count = container.getChildCount();
        for (int i = 0; i < count; i++) {
            animatePopIn(container.getChildAt(i), i * 40L);
        }
    }

    public static void attachSpringPress(@Nullable View view) {
        if (view == null) return;
        view.setOnTouchListener((v, event) -> {
            if (!CrazeThemeManager.areAnimationsEnabled(v.getContext())) {
                return false;
            }
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                v.animate().setStartDelay(0L).scaleX(0.96f).scaleY(0.96f).setDuration(90L)
                        .setInterpolator(new DecelerateInterpolator()).start();
            } else if (event.getAction() == MotionEvent.ACTION_UP
                    || event.getAction() == MotionEvent.ACTION_CANCEL) {
                v.animate().setStartDelay(0L).scaleX(1f).scaleY(1f).setDuration(150L)
                        .setInterpolator(new OvershootInterpolator(1.2f)).start();
            }
            return false;
        });
    }

    public static void animateBackgroundColor(@Nullable View view, @ColorInt int from, @ColorInt int to) {
        if (view == null) return;
        if (!CrazeThemeManager.areAnimationsEnabled(view.getContext())) {
            view.setBackgroundColor(to);
            return;
        }
        ValueAnimator anim = ValueAnimator.ofObject(new ArgbEvaluator(), from, to);
        anim.setDuration(240L);
        anim.addUpdateListener(a -> view.setBackgroundColor((int) a.getAnimatedValue()));
        anim.start();
    }
}
