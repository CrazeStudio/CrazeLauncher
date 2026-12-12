package com.kdt.mcgui;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

import git.artdeell.mojo.R;

/** Minecraft scene that pops in again whenever the selected instance changes. */
public class InstanceSceneView extends FrameLayout {
    private TextView mPicker;
    private String mLast = "";

    private final TextWatcher mWatcher = new TextWatcher() {
        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
        @Override
        public void afterTextChanged(Editable s) {
            String now = s.toString();
            if (now.equals(mLast)) return;
            boolean switched = !mLast.isEmpty();
            mLast = now;
            if (switched) play();
        }
    };

    public InstanceSceneView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setClipToOutline(true);
    }

    private void play() {
        float dx = 40 * getResources().getDisplayMetrics().density;
        animate().cancel();
        setAlpha(0f);
        setTranslationX(dx);
        setScaleX(0.94f);
        setScaleY(0.94f);
        animate().alpha(1f).translationX(0f).scaleX(1f).scaleY(1f)
                .setStartDelay(0).setDuration(420)
                .setInterpolator(new OvershootInterpolator(1.4f)).start();
        mPicker.animate().cancel();
        mPicker.setAlpha(0.2f);
        mPicker.animate().alpha(1f).setDuration(300).start();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        View picker = getRootView().findViewById(R.id.mc_version_spinner);
        if (picker instanceof TextView) {
            mPicker = (TextView) picker;
            mLast = mPicker.getText().toString();
            mPicker.addTextChangedListener(mWatcher);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mPicker != null) mPicker.removeTextChangedListener(mWatcher);
        mPicker = null;
        super.onDetachedFromWindow();
    }
}
