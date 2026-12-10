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
import android.view.PixelCopy;
import android.view.Surface;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;

import androidx.annotation.NonNull;

import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.customcontrols.ControlLayout;
import net.kdt.pojavlaunch.customcontrols.buttons.ControlInterface;
import net.kdt.pojavlaunch.game.GameView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Records the game without hiding anything on screen. The game video is read straight from the
 * game's render surface, so the on-screen buttons are not in it. Optionally (see
 * {@link #RECORD_CONTROLS_LAYER}) the buttons are recorded as a second video on a chroma-key
 * background. No screen-capture permission is needed.
 */
final class CrazeLayerRecorder {
    private static final String TAG = "CrazeLayerRecorder";
    /** Also write a separate controls video (buttons on green). Off: only the game is recorded. */
    static final boolean RECORD_CONTROLS_LAYER = false;
    static final int KEY_COLOR = 0xFF00B140;
    private static final long FRAME_TIMEOUT_MS = 300;
    private static final int MIN_VALID_FRAMES = 2;

    interface Listener {
        void onFailure(String message);
    }

    private final Activity mActivity;
    private final GameView mGameView;
    private final ControlLayout mControls;
    private final int mWidth, mHeight, mFps, mBitrate;
    private final boolean mMic;
    private final Listener mListener;
    private final Rect mDst;
    private final Paint mPaint = new Paint(Paint.FILTER_BITMAP_FLAG);

    private MediaRecorder mGameRecorder, mControlsRecorder;
    private Surface mGameSurface, mControlsSurface;
    private File mGameFile, mControlsFile;
    private HandlerThread mWorkerThread, mCopyThread;
    private Handler mWorker, mCopy;
    private Bitmap mGameBitmap, mControlsBitmap;
    private volatile boolean mRunning, mPaused;
    private volatile int mGameFrames;
    private final CountDownLatch mFirstFrame = new CountDownLatch(1);

    CrazeLayerRecorder(@NonNull Activity activity, @NonNull GameView gameView, @NonNull ControlLayout controls,
                       int width, int height, int fps, int bitrate, boolean mic, @NonNull Listener listener) {
        mActivity = activity;
        mGameView = gameView;
        mControls = controls;
        mWidth = (width / 2) * 2;
        mHeight = (height / 2) * 2;
        mFps = Math.max(1, fps);
        mBitrate = bitrate;
        mMic = mic;
        mListener = listener;
        mDst = new Rect(0, 0, mWidth, mHeight);
    }

    File getOutputFile() {
        return mGameFile;
    }

    void start() throws Exception {
        File dir = new File(Tools.DIR_GAME_HOME, "Recordings");
        if (!dir.exists()) dir.mkdirs();
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        mGameFile = new File(dir, "CrazeRecorder_" + stamp + "_game.mp4");
        mGameRecorder = createRecorder(mGameFile, mMic);
        mGameSurface = mGameRecorder.getSurface();
        mGameBitmap = Bitmap.createBitmap(mWidth, mHeight, Bitmap.Config.ARGB_8888);
        if (RECORD_CONTROLS_LAYER) {
            mControlsFile = new File(dir, "CrazeRecorder_" + stamp + "_controls.mp4");
            mControlsRecorder = createRecorder(mControlsFile, false);
            mControlsSurface = mControlsRecorder.getSurface();
            mControlsBitmap = Bitmap.createBitmap(mWidth, mHeight, Bitmap.Config.ARGB_8888);
        }

        mGameRecorder.start();
        if (mControlsRecorder != null) mControlsRecorder.start();

        mWorkerThread = new HandlerThread("CrazeLayerRecorder");
        mCopyThread = new HandlerThread("CrazeLayerRecorder-copy");
        mWorkerThread.start();
        mCopyThread.start();
        mWorker = new Handler(mWorkerThread.getLooper());
        mCopy = new Handler(mCopyThread.getLooper());
        mRunning = true;
        mWorker.post(mTick);

        // A recording that never got a frame ends up as a corrupted file, so fail loudly instead.
        if (!mFirstFrame.await(3, TimeUnit.SECONDS)) {
            stop();
            throw new IllegalStateException("The game surface did not produce any frames");
        }
    }

    private MediaRecorder createRecorder(File file, boolean withAudio) throws Exception {
        MediaRecorder recorder = new MediaRecorder();
        if (withAudio) {
            try {
                recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            } catch (Throwable t) {
                Log.e(TAG, "Could not set MIC audio source", t);
                withAudio = false;
            }
        }
        recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
        if (withAudio) {
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioEncodingBitRate(128000);
            recorder.setAudioSamplingRate(44100);
        }
        recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
        recorder.setVideoSize(mWidth, mHeight);
        recorder.setVideoFrameRate(mFps);
        recorder.setVideoEncodingBitRate(mBitrate);
        recorder.setOutputFile(file.getAbsolutePath());
        recorder.prepare();
        return recorder;
    }

    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            if (!mRunning) return;
            long begin = SystemClock.uptimeMillis();
            if (!mPaused) {
                try {
                    captureGameLayer();
                    if (RECORD_CONTROLS_LAYER) captureControlsLayer();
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

    /** Read the game surface itself, which never contains the on-screen buttons. */
    private void captureGameLayer() throws Exception {
        View surface = mGameView.getGameSurface();
        if (surface == null || surface.getWidth() <= 0 || surface.getHeight() <= 0) return;
        boolean copied = false;
        if (surface instanceof TextureView) {
            copied = ((TextureView) surface).getBitmap(mGameBitmap) != null;
        } else if (surface instanceof SurfaceView && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            CountDownLatch latch = new CountDownLatch(1);
            int[] result = {PixelCopy.ERROR_UNKNOWN};
            PixelCopy.request((SurfaceView) surface, mGameBitmap, r -> {
                result[0] = r;
                latch.countDown();
            }, mCopy);
            copied = latch.await(FRAME_TIMEOUT_MS, TimeUnit.MILLISECONDS) && result[0] == PixelCopy.SUCCESS;
        }
        if (!copied) return;
        drawToSurface(mGameSurface, mGameBitmap);
        if (++mGameFrames >= MIN_VALID_FRAMES) mFirstFrame.countDown();
    }

    private void captureControlsLayer() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        mActivity.runOnUiThread(() -> {
            try {
                renderControls();
            } catch (Throwable t) {
                Log.w(TAG, "Failed to draw the controls layer", t);
            } finally {
                latch.countDown();
            }
        });
        if (latch.await(FRAME_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
            drawToSurface(mControlsSurface, mControlsBitmap);
        }
    }

    private void renderControls() {
        Canvas canvas = new Canvas(mControlsBitmap);
        canvas.drawColor(KEY_COLOR);
        if (mControls.getWidth() <= 0 || mControls.getHeight() <= 0) return;
        canvas.scale((float) mWidth / mControls.getWidth(), (float) mHeight / mControls.getHeight());
        for (ControlInterface button : mControls.getButtonChildren()) {
            View view = button.getControlView();
            if (view.getVisibility() != View.VISIBLE || view.getWidth() <= 0) continue;
            int save = canvas.save();
            canvas.translate(view.getX(), view.getY());
            canvas.scale(view.getScaleX(), view.getScaleY(), view.getWidth() / 2f, view.getHeight() / 2f);
            canvas.saveLayerAlpha(0, 0, view.getWidth(), view.getHeight(), Math.round(view.getAlpha() * 255));
            view.draw(canvas);
            canvas.restoreToCount(save);
        }
    }

    /**
     * Software canvas on purpose: a recorder surface does not reliably accept hardware canvases,
     * and when frames silently go missing the video ends up corrupted.
     */
    private void drawToSurface(Surface surface, Bitmap bitmap) {
        Canvas canvas = surface.lockCanvas(null);
        if (canvas == null) return;  // Surface not ready; skip this frame instead of crashing
        try {
            canvas.drawBitmap(bitmap, null, mDst, mPaint);
        } finally {
            surface.unlockCanvasAndPost(canvas);
        }
    }

    void pause() {
        if (!mRunning || mPaused || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return;
        mPaused = true;
        try {
            mGameRecorder.pause();
            if (mControlsRecorder != null) mControlsRecorder.pause();
        } catch (Throwable t) {
            Log.w(TAG, "Failed to pause", t);
        }
    }

    void resume() {
        if (!mRunning || !mPaused || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return;
        try {
            mGameRecorder.resume();
            if (mControlsRecorder != null) mControlsRecorder.resume();
        } catch (Throwable t) {
            Log.w(TAG, "Failed to resume", t);
        }
        mPaused = false;
    }

    /** Stops recording and returns true if a valid game video was saved. */
    boolean stop() {
        mRunning = false;
        if (mWorkerThread != null) {
            mWorkerThread.quitSafely();
            try { mWorkerThread.join(1500); } catch (InterruptedException ignored) {}
        }
        if (mCopyThread != null) mCopyThread.quitSafely();

        boolean gameOk = mGameFrames >= MIN_VALID_FRAMES && stopRecorder(mGameRecorder);
        if (!gameOk) discardRecorder(mGameRecorder);
        mGameRecorder = null;
        if (mControlsRecorder != null) {
            if (!stopRecorder(mControlsRecorder)) discardRecorder(mControlsRecorder);
            mControlsRecorder = null;
        }
        if (mGameSurface != null) mGameSurface.release();
        if (mControlsSurface != null) mControlsSurface.release();
        if (mGameBitmap != null) mGameBitmap.recycle();
        if (mControlsBitmap != null) mControlsBitmap.recycle();

        if (!gameOk) {
            // Never leave a half-written (corrupted) video behind.
            if (mGameFile != null) mGameFile.delete();
            return false;
        }
        MediaScannerConnection.scanFile(mActivity.getApplicationContext(),
                new String[]{mGameFile.getAbsolutePath()}, new String[]{"video/mp4"}, null);
        return true;
    }

    /** @return true if the file was finalized properly */
    private static boolean stopRecorder(MediaRecorder recorder) {
        if (recorder == null) return false;
        boolean ok = true;
        try {
            recorder.stop();
        } catch (Throwable t) {
            Log.w(TAG, "MediaRecorder stop failed, the file is not valid", t);
            ok = false;
        }
        try {
            recorder.reset();
            recorder.release();
        } catch (Throwable ignored) {}
        return ok;
    }

    private static void discardRecorder(MediaRecorder recorder) {
        if (recorder == null) return;
        try { recorder.release(); } catch (Throwable ignored) {}
    }
}
