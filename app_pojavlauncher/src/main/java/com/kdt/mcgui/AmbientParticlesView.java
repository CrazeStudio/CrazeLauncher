package com.kdt.mcgui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Build;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.Random;

import git.artdeell.mojo.R;

/**
 * Soft, pixel-style particles (like Minecraft XP/ember specks) drifting upward behind the launcher
 * UI. Draws only in the gaps between cards, stops when hidden and stays static when the user has
 * turned system animations off.
 */
public class AmbientParticlesView extends View {
    private static final int COUNT = 30;

    private final float[] mX = new float[COUNT];
    private final float[] mY = new float[COUNT];
    private final float[] mSize = new float[COUNT];
    private final float[] mSpeed = new float[COUNT];
    private final float[] mPhase = new float[COUNT];
    private final float[] mSway = new float[COUNT];
    private final float[] mAlpha = new float[COUNT];
    private final int[] mColor = new int[COUNT];
    private final int[] mPalette = new int[5];
    private final Paint mPaint = new Paint();
    private final Random mRandom = new Random();
    private float mDensity = 1f;
    private float mTime;
    private long mLast;
    private boolean mAttached;
    private boolean mRunning;

    public AmbientParticlesView(Context context) {
        super(context);
        init(context);
    }

    public AmbientParticlesView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public AmbientParticlesView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        mDensity = context.getResources().getDisplayMetrics().density;
        mPalette[0] = ContextCompat.getColor(context, R.color.craze_accent);
        mPalette[1] = ContextCompat.getColor(context, R.color.craze_teal);
        mPalette[2] = ContextCompat.getColor(context, R.color.craze_pink);
        mPalette[3] = ContextCompat.getColor(context, R.color.craze_amber);
        mPalette[4] = ContextCompat.getColor(context, R.color.accent_green);
    }

    private boolean motionEnabled() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled();
    }

    private void spawn(int i, boolean anywhere) {
        int w = Math.max(getWidth(), 1);
        int h = Math.max(getHeight(), 1);
        mSize[i] = Math.round(mDensity * (2f + mRandom.nextFloat() * 2.5f));
        mX[i] = mRandom.nextFloat() * w;
        mY[i] = anywhere ? mRandom.nextFloat() * h : h + mSize[i];
        mSpeed[i] = mDensity * (5f + mRandom.nextFloat() * 14f);
        mPhase[i] = mRandom.nextFloat() * 6.2831f;
        mSway[i] = mDensity * (4f + mRandom.nextFloat() * 10f);
        mAlpha[i] = 0.18f + mRandom.nextFloat() * 0.22f;
        mColor[i] = mPalette[mRandom.nextInt(mPalette.length)];
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) for (int i = 0; i < COUNT; i++) spawn(i, true);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        float dt = mLast == 0 ? 0f : Math.min((now - mLast) / 1000f, 0.05f);
        mLast = now;
        if (mRunning) mTime += dt;

        for (int i = 0; i < COUNT; i++) {
            if (mRunning) {
                mY[i] -= mSpeed[i] * dt;
                if (mY[i] < -mSize[i]) spawn(i, false);
            }
            float x = mX[i] + (float) Math.sin(mTime * 0.8f + mPhase[i]) * mSway[i];
            float twinkle = 0.55f + 0.45f * (float) Math.sin(mTime * 1.6f + mPhase[i] * 2f);
            mPaint.setColor(mColor[i]);
            mPaint.setAlpha((int) (255f * mAlpha[i] * twinkle));
            canvas.drawRect(x, mY[i], x + mSize[i], mY[i] + mSize[i], mPaint);
        }
        if (mRunning) postInvalidateOnAnimation();
    }

    private void updateRunning() {
        boolean should = mAttached && getVisibility() == VISIBLE
                && getWindowVisibility() == VISIBLE && motionEnabled();
        if (should && !mRunning) {
            mRunning = true;
            mLast = 0;
            postInvalidateOnAnimation();
        } else if (!should) {
            mRunning = false;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mAttached = true;
        updateRunning();
    }

    @Override
    protected void onDetachedFromWindow() {
        mAttached = false;
        updateRunning();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        updateRunning();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        updateRunning();
    }
}
