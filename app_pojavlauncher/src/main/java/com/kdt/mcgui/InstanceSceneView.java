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

/** Minecraft scene that reacts to taps and to the selected instance changing. */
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
        setOnClickListener(v -> burst());
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private void play() {
        animate().cancel();
        setAlpha(0f);
        setTranslationX(dp(40));
        setScaleX(0.94f);
        setScaleY(0.94f);
        animate().alpha(1f).translationX(0f).scaleX(1f).scaleY(1f)
                .setStartDelay(0).setDuration(420)
                .setInterpolator(new OvershootInterpolator(1.4f)).start();
        mPicker.animate().cancel();
        mPicker.setAlpha(0.2f);
        mPicker.animate().alpha(1f).setDuration(300).start();
        burst();
    }

    /** Block and diamond flip, creeper hops. Uses properties the idle loops leave alone. */
    private void burst() {
        flip(findViewById(R.id.hero_block), 0);
        flip(findViewById(R.id.hero_diamond), 120);
        View creeper = findViewById(R.id.hero_creeper);
        if (creeper == null) return;
        creeper.animate().cancel();
        creeper.setScaleX(1.2f);
        creeper.setScaleY(0.75f);
        creeper.animate().scaleX(1f).scaleY(1f).setDuration(480)
                .setInterpolator(new OvershootInterpolator(3f)).start();
    }

    private void flip(View view, long delay) {
        if (view == null) return;
        view.animate().cancel();
        view.setRotationY(0f);
        view.animate().rotationY(360f).setStartDelay(delay).setDuration(600).start();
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
