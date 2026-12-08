package net.kdt.pojavlaunch.utils;

import android.app.Activity;
import android.graphics.Insets;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.DisplayCutout;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentActivity;

/** Window helpers for the launcher screens. */
public final class CrazeWindowUtils {
    private CrazeWindowUtils() {}

    /**
     * Lets the window draw into the display cutout (notch) and paints that area with the given
     * colour, while keeping the real content padded away from the cutout. Without this the notch
     * strip is rendered as a black bar next to the UI.
     */
    public static void fillCutout(@NonNull Activity activity, @ColorInt int color) {
        if ("LauncherActivity".equals(activity.getClass().getSimpleName())) {
            UpdateChecker.checkForUpdates(activity);
            if (activity instanceof FragmentActivity) {
                LocalSkinManager.attachToLauncher((FragmentActivity) activity);
            }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return;
        if (activity.isInMultiWindowMode()) return; // keep the default window-mode handling

        Window window = activity.getWindow();
        WindowManager.LayoutParams lp = window.getAttributes();
        lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        window.setAttributes(lp);
        window.setBackgroundDrawable(new ColorDrawable(color));

        View content = activity.findViewById(android.R.id.content);
        if (content == null) return;
        content.setBackgroundColor(color);
        content.setOnApplyWindowInsetsListener((v, insets) -> {
            int left = 0, top = 0, right = 0, bottom = 0;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Insets cutout = insets.getInsets(WindowInsets.Type.displayCutout());
                left = cutout.left;
                top = cutout.top;
                right = cutout.right;
                bottom = cutout.bottom;
            } else {
                DisplayCutout cutout = insets.getDisplayCutout();
                if (cutout != null) {
                    left = cutout.getSafeInsetLeft();
                    top = cutout.getSafeInsetTop();
                    right = cutout.getSafeInsetRight();
                    bottom = cutout.getSafeInsetBottom();
                }
            }
            v.setPadding(left, top, right, bottom);
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ? WindowInsets.CONSUMED : insets;
        });
        content.requestApplyInsets();
    }
}
