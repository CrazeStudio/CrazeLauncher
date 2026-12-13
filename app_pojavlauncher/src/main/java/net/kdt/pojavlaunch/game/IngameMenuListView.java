package net.kdt.pojavlaunch.game;

import android.content.Context;
import android.graphics.Color;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;

import git.artdeell.mojo.R;

/**
 * Black drawer list. Narrow for the icon-only game menu,
 * wide for the text list used by the controls editor.
 */
public class IngameMenuListView extends ListView {
    private static final int ICON_WIDTH_DP = 64;
    private static final int TEXT_WIDTH_DP = 224;

    public IngameMenuListView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public void setBackgroundColor(int ignored) {
        super.setBackgroundColor(Color.BLACK);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        View first = getChildAt(0);
        if (first == null) return;
        boolean iconsOnly = first.findViewById(R.id.ingame_menu_icon) != null;
        int dp = iconsOnly ? ICON_WIDTH_DP : TEXT_WIDTH_DP;
        int width = Math.round(dp * getResources().getDisplayMetrics().density);
        ViewGroup.LayoutParams params = getLayoutParams();
        if (params.width != width) {
            params.width = width;
            post(this::requestLayout);
        }
    }
}
