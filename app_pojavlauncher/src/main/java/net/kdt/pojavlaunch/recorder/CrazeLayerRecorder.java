package net.kdt.pojavlaunch.recorder;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.MediaRecorder;
import android.media.MediaScannerConnection;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Log;
import android.view.Surface;
import android.view.View;

import androidx.annotation.NonNull;

import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.customcontrols.ControlLayout;
import net.kdt.pojavlaunch.customcontrols.buttons.ControlInterface;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Records only the on-screen control buttons (nothing is hidden on screen while recording).
 * The buttons are drawn on a flat chroma-key green background, so the video can be laid over a
 * separate game recording and keyed out in a video editor. It is built from the app's own views,
 * so no screen-capture permission is needed.
 */
final class CrazeLayerRecorder {
    private static final String TAG = "CrazeLayerRecorder";
    /** Chroma-key green behind the buttons. */
    static final int KEY_COLOR = 0xFF00B140;
    private static final long FRAME_TIMEOUT_MS = 300;

    interface Listener {
        void onFailure(String message);
    }

    private final Activity mActivity;
    private final ControlLayout mControls;
    private final int mWidth, mHeight, mFps, mBitrate;
    private final Listener mListener;
    private final Rect mDst;
    private final Paint mPaint = new Paint(Paint.FILTER_BITMAP_FLAG);

    private MediaRecorder mRecorder;
    private Surface mSurface;
    private File mFile;
    private HandlerThread mWorkerThread;
    private Handler mWorker;
    private Bitmap mBitmap;
    private volatile boolean mRunning, mPaused;

    CrazeLayerRecorder(@NonNull Activity activity, @NonNull ControlLayout controls,
                       int width, int height, int fps, int bitrate, @NonNull Listener listener) {
        mActivity = activity;
        mControls = controls;
        mWidth = (width / 2) * 2;
        mHeight = (height / 2) * 2;
        mFps = Math.max(1, fps);
        mBitrate = bitrate;
        mListener = listener;
        mDst = new Rect(0, 0, mWidth, mHeight);
    }

    File getOutputFile() {
        return mFile;
    }

    void start() throws Exception {
        File dir = new File(Tools.DIR_GAME_HOME, "Recordings");
        if (!dir.exists()) dir.mkdirs();
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        mFile = new File(dir, "CrazeRecorder_" + stamp + "_controls.mp4");

        mRecorder = new MediaRecorder();
        mRecorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
        mRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
        mRecorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
        mRecorder.setVideoSize(mWidth, mHeight);
        mRecorder.setVideoFrameRate(mFps);
        mRecorder.setVideoEncodingBitRate(mBitrate);
        mRecorder.setOutputFile(mFile.getAbsolutePath());
        mRecorder.prepare();
        mSurface = mRecorder.getSurface();
        mBitmap = Bitmap.createBitmap(mWidth, mHeight, Bitmap.Config.ARGB_8888);
        mRecorder.start();

        mWorkerThread = new HandlerThread("CrazeLayerRecorder");
        mWorkerThread.start();
        mWorker = new Handler(mWorkerThread.getLooper());
        mRunning = true;
        mWorker.post(mTick);
    }

    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            if (!mRunning) return;
            long begin = SystemClock.uptimeMillis();
            if (!mPaused) {
                try {
                    captureFrame();
                } catch (Throwable t) {
                    Log.e(TAG, "Recording frame failed", t);
                    mRunning = false;
                    mListener.onFailure(t.getMessage());
                    return;
                }
            }
            long interval = 1000L / mFps;
            mWorker.postDelayed(this, Math.max(0, interval - (SystemClock.uptimeMillis() - begin)));
        }
    };

    private void captureFrame() throws Exception {
        // Views have to be drawn on the UI thread.
        CountDownLatch latch = new CountDownLatch(1);
        mActivity.runOnUiThread(() -> {
            try {
                renderControls();
            } catch (Throwable t) {
                Log.w(TAG, "Failed to draw the controls", t);
            } finally {
                latch.countDown();
            }
        });
        if (!latch.await(FRAME_TIMEOUT_MS, TimeUnit.MILLISECONDS)) return;

        Canvas canvas = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? mSurface.lockHardwareCanvas() : mSurface.lockCanvas(null);
        try {
            canvas.drawBitmap(mBitmap, null, mDst, mPaint);
        } finally {
            mSurface.unlockCanvasAndPost(canvas);
        }
    }

    private void renderControls() {
        Canvas canvas = new Canvas(mBitmap);
        canvas.drawColor(KEY_COLOR);
        if (mControls.getWidth() <= 0 || mControls.getHeight() <= 0) return;
        canvas.scale((float) mWidth / mControls.getWidth(), (float) mHeight / mControls.getHeight());
        for (ControlInterface button : mControls.getButtonChildren()) {
            View view = button.getControlView();
            if (view.getVisibility() != View.VISIBLE || view.getWidth() <= 0) continue;
            int save = canvas.save();
            canvas.translate(view.getX(), view.getY());
            // Keep the press animation and the button opacity the player sees.
            canvas.scale(view.getScaleX(), view.getScaleY(), view.getWidth() / 2f, view.getHeight() / 2f);
            canvas.saveLayerAlpha(0, 0, view.getWidth(), view.getHeight(), Math.round(view.getAlpha() * 255));
            view.draw(canvas);
            canvas.restoreToCount(save);
        }
    }

    void pause() {
        if (!mRunning || mPaused || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return;
        mPaused = true;
        try {
            mRecorder.pause();
        } catch (Throwable t) {
            Log.w(TAG, "Failed to pause", t);
        }
    }

    void resume() {
        if (!mRunning || !mPaused || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return;
        try {
            mRecorder.resume();
        } catch (Throwable t) {
            Log.w(TAG, "Failed to resume", t);
        }
        mPaused = false;
    }

    /** Stops recording and returns true if the video was saved. */
    boolean stop() {
        mRunning = false;
        if (mWorkerThread != null) {
            mWorkerThread.quitSafely();
            try { mWorkerThread.join(1000); } catch (InterruptedException ignored) {}
        }
        if (mRecorder != null) {
            try {
                mRecorder.stop();
            } catch (Throwable t) {
                Log.w(TAG, "MediaRecorder stop failed, the file may be empty", t);
            }
            try {
                mRecorder.reset();
                mRecorder.release();
            } catch (Throwable ignored) {}
            mRecorder = null;
        }
        if (mSurface != null) mSurface.release();
        if (mBitmap != null) mBitmap.recycle();

        boolean saved = mFile != null && mFile.exists() && mFile.length() > 0;
        if (saved) {
            MediaScannerConnection.scanFile(mActivity.getApplicationContext(),
                    new String[]{mFile.getAbsolutePath()}, new String[]{"video/mp4"}, null);
        }
        return saved;
    }
}
