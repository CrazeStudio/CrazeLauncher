package net.kdt.pojavlaunch.utils;

import android.view.View;

import androidx.annotation.Nullable;

/** Compatibility shim for legacy animation call sites; launcher UI motion is intentionally disabled. */
public final class CrazeAnimationUtils {
    private CrazeAnimationUtils() {}

    /** Empty handle retained for screens that pause/cancel legacy ambient animations. */
    public static final class Loops {
        public void pause() {}
        public void resume() {}
        public void cancel() {}
    }

    public static boolean animationsEnabled(@Nullable View view) {
        return false;
    }

    public static void attachTouchFeedback(@Nullable View view) {}

    public static void attachTouchFeedbackRecursively(@Nullable View view) {}

    public static void animateEntrance(@Nullable View view, long delayMs) {}

    public static void animateStaggeredChildren(@Nullable android.view.ViewGroup container) {}

    public static void playLauncherIntro(@Nullable View root) {}

    public static Loops startHeroLoops(@Nullable View root) {
        return new Loops();
    }

    public static Loops startFloating(@Nullable View view) {
        return new Loops();
    }

    public static void animateClickBounce(@Nullable View view) {}
}
