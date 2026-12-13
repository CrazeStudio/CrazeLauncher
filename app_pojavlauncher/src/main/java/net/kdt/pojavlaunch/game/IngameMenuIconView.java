package net.kdt.pojavlaunch.game;

import android.content.Context;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.util.AttributeSet;
import android.widget.ImageView;

/** In-game menu icon that is always drawn white, whatever filter is requested. */
public class IngameMenuIconView extends ImageView {
    public IngameMenuIconView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setColorFilter((ColorFilter) null);
    }

    @Override
    public void setColorFilter(ColorFilter ignored) {
        super.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
    }
}
