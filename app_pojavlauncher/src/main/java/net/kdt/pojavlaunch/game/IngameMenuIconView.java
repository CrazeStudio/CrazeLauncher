package net.kdt.pojavlaunch.game;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.Nullable;

/** In-game menu icon that is always visible and drawn white. */
public class IngameMenuIconView extends ImageView {
    public IngameMenuIconView(Context context, AttributeSet attrs) {
        super(context, attrs);
        applyWhiteTint();
    }

    private void applyWhiteTint() {
        setAlpha(1f);
        setVisibility(View.VISIBLE);
        setImageTintList(ColorStateList.valueOf(Color.WHITE));
        super.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
    }

    @Override
    public void setImageDrawable(@Nullable Drawable drawable) {
        super.setImageDrawable(drawable);
        applyWhiteTint();
    }

    @Override
    public void setImageResource(int resId) {
        super.setImageResource(resId);
        applyWhiteTint();
    }

    @Override
    public void setColorFilter(ColorFilter ignored) {
        super.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
    }
}
