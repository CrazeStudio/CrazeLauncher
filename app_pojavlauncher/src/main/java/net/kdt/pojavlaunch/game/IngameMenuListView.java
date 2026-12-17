package net.kdt.pojavlaunch.game;

import android.content.Context;
import android.graphics.Color;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;

import git.artdeell.mojo.R;

/**
 * Dark drawer list. Scales responsively for the icon-only game menu,
 * wider for the text list used by the controls editor.
 */
public class IngameMenuListView extends ListView {
    private static final int TEXT_WIDTH_DP = 224;

    public IngameMenuListView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public void setBackgroundColor(int ignored) {
        super.setBackgroundColor(Color.parseColor("#E60B0E14"));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        View first = getChildAt(0);
        if (first == null) return;
        ViewGroup.LayoutParams params = getLayoutParams();
        if (params == null) return;
        boolean iconsOnly = first.findViewById(R.id.ingame_menu_icon) != null;
        int width = iconsOnly
                ? getResources().getDimensionPixelSize(R.dimen.craze_ingame_menu_width)
                : Math.round(TEXT_WIDTH_DP * getResources().getDisplayMetrics().density);
        if (params.width != width) {
            params.width = width;
            post(this::requestLayout);
        }
    }
}
