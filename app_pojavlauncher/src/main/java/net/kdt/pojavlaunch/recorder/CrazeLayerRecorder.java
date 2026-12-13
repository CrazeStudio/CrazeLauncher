package net.kdt.pojavlaunch.recorder;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaCodecInfo;
import android.media.MediaRecorder;
import android.media.MediaScannerConnection;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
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
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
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

    private MediaRecorder mGameRecorder, mControlsRecorder;
    private Surface mGameSurface, mControlsSurface;
    private GlSurfaceWriter mGameGlWriter, mControlsGlWriter;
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                recorder.setVideoEncodingProfileLevel(MediaCodecInfo.CodecProfileLevel.AVCProfileHigh, MediaCodecInfo.CodecProfileLevel.AVCLevel41);
            } catch (Throwable ignored) {}
        }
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
            mWorker.postDelayed(this, Math.max(1, interval - (SystemClock.uptimeMillis() - begin)));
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
        if (mGameGlWriter == null) {
            mGameGlWriter = new GlSurfaceWriter(mGameSurface, mWidth, mHeight);
        }
        mGameGlWriter.draw(mGameBitmap);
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
            if (mControlsGlWriter == null) {
                mControlsGlWriter = new GlSurfaceWriter(mControlsSurface, mWidth, mHeight);
            }
            mControlsGlWriter.draw(mControlsBitmap);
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
        if (mWorker != null) {
            CountDownLatch glLatch = new CountDownLatch(1);
            if (mWorker.post(() -> {
                if (mGameGlWriter != null) {
                    mGameGlWriter.release();
                    mGameGlWriter = null;
                }
                if (mControlsGlWriter != null) {
                    mControlsGlWriter.release();
                    mControlsGlWriter = null;
                }
                glLatch.countDown();
            })) {
                try { glLatch.await(1500, TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) {}
            }
        }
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

    /**
     * Renders Bitmaps onto a MediaRecorder input Surface via EGL14 + GLES20 so the GPU driver
     * handles gralloc buffer format, tiling, and YUV color conversion cleanly.
     */
    private static final class GlSurfaceWriter {
        private static final int EGL_RECORDABLE_ANDROID = 0x3142;
        private static final String VERTEX_SHADER =
                "attribute vec4 aPos;\n" +
                "attribute vec2 aTex;\n" +
                "varying vec2 vTex;\n" +
                "void main() {\n" +
                "    gl_Position = aPos;\n" +
                "    vTex = aTex;\n" +
                "}\n";
        private static final String FRAGMENT_SHADER =
                "precision mediump float;\n" +
                "uniform sampler2D uTex;\n" +
                "varying vec2 vTex;\n" +
                "void main() {\n" +
                "    gl_FragColor = texture2D(uTex, vTex);\n" +
                "}\n";

        private final int mWidth, mHeight;
        private EGLDisplay mDisplay = EGL14.EGL_NO_DISPLAY;
        private EGLContext mContext = EGL14.EGL_NO_CONTEXT;
        private EGLSurface mEglSurface = EGL14.EGL_NO_SURFACE;
        private int mProgram, mPosLoc, mTexLoc, mTexUniformLoc, mTextureId;
        private boolean mTexInitialized;
        private final FloatBuffer mVertexBuffer;

        GlSurfaceWriter(Surface surface, int width, int height) {
            mWidth = width;
            mHeight = height;
            float[] quad = {
                    -1f, -1f, 0f, 1f,
                     1f, -1f, 1f, 1f,
                    -1f,  1f, 0f, 0f,
                     1f,  1f, 1f, 0f
            };
            mVertexBuffer = ByteBuffer.allocateDirect(quad.length * 4)
                    .order(ByteOrder.nativeOrder())
                    .asFloatBuffer();
            mVertexBuffer.put(quad).position(0);

            mDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            if (mDisplay == EGL14.EGL_NO_DISPLAY) {
                throw new IllegalStateException("Unable to get EGL14 display");
            }
            int[] version = new int[2];
            if (!EGL14.eglInitialize(mDisplay, version, 0, version, 1)) {
                throw new IllegalStateException("Unable to initialize EGL14");
            }

            EGLConfig config = chooseConfig(mDisplay);
            int[] ctxAttrs = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE};
            mContext = EGL14.eglCreateContext(mDisplay, config, EGL14.EGL_NO_CONTEXT, ctxAttrs, 0);
            if (mContext == EGL14.EGL_NO_CONTEXT) {
                throw new IllegalStateException("Failed to create EGLContext");
            }

            int[] surfAttrs = {EGL14.EGL_NONE};
            mEglSurface = EGL14.eglCreateWindowSurface(mDisplay, config, surface, surfAttrs, 0);
            if (mEglSurface == EGL14.EGL_NO_SURFACE) {
                throw new IllegalStateException("Failed to create EGLSurface");
            }

            if (!EGL14.eglMakeCurrent(mDisplay, mEglSurface, mEglSurface, mContext)) {
                throw new IllegalStateException("Failed to make EGLContext current");
            }

            mProgram = createProgram(VERTEX_SHADER, FRAGMENT_SHADER);
            mPosLoc = GLES20.glGetAttribLocation(mProgram, "aPos");
            mTexLoc = GLES20.glGetAttribLocation(mProgram, "aTex");
            mTexUniformLoc = GLES20.glGetUniformLocation(mProgram, "uTex");

            int[] tex = new int[1];
            GLES20.glGenTextures(1, tex, 0);
            mTextureId = tex[0];
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, mTextureId);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        }

        void draw(Bitmap bitmap) {
            if (mDisplay == EGL14.EGL_NO_DISPLAY || mEglSurface == EGL14.EGL_NO_SURFACE) return;
            EGL14.eglMakeCurrent(mDisplay, mEglSurface, mEglSurface, mContext);

            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, mTextureId);
            if (!mTexInitialized) {
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0);
                mTexInitialized = true;
            } else {
                GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bitmap);
            }

            GLES20.glViewport(0, 0, mWidth, mHeight);
            GLES20.glClearColor(0f, 0f, 0f, 1f);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);

            GLES20.glUseProgram(mProgram);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, mTextureId);
            GLES20.glUniform1i(mTexUniformLoc, 0);

            mVertexBuffer.position(0);
            GLES20.glEnableVertexAttribArray(mPosLoc);
            GLES20.glVertexAttribPointer(mPosLoc, 2, GLES20.GL_FLOAT, false, 16, mVertexBuffer);

            mVertexBuffer.position(2);
            GLES20.glEnableVertexAttribArray(mTexLoc);
            GLES20.glVertexAttribPointer(mTexLoc, 2, GLES20.GL_FLOAT, false, 16, mVertexBuffer);

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);

            GLES20.glDisableVertexAttribArray(mPosLoc);
            GLES20.glDisableVertexAttribArray(mTexLoc);
            EGLExt.eglPresentationTimeANDROID(mDisplay, mEglSurface, System.nanoTime());
            
            EGL14.eglSwapBuffers(mDisplay, mEglSurface);
        }

        void release() {
            if (mDisplay != EGL14.EGL_NO_DISPLAY) {
                if (mEglSurface != EGL14.EGL_NO_SURFACE && mContext != EGL14.EGL_NO_CONTEXT) {
                    EGL14.eglMakeCurrent(mDisplay, mEglSurface, mEglSurface, mContext);
                    if (mTextureId != 0) {
                        GLES20.glDeleteTextures(1, new int[]{mTextureId}, 0);
                        mTextureId = 0;
                    }
                    if (mProgram != 0) {
                        GLES20.glDeleteProgram(mProgram);
                        mProgram = 0;
                    }
                }
                EGL14.eglMakeCurrent(mDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                if (mEglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(mDisplay, mEglSurface);
                if (mContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(mDisplay, mContext);
                EGL14.eglTerminate(mDisplay);
            }
            mDisplay = EGL14.EGL_NO_DISPLAY;
            mContext = EGL14.EGL_NO_CONTEXT;
            mEglSurface = EGL14.EGL_NO_SURFACE;
        }

        private static EGLConfig chooseConfig(EGLDisplay display) {
            int[] attrsWithRecordable = {
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL_RECORDABLE_ANDROID, 1,
                    EGL14.EGL_NONE
            };
            EGLConfig[] configs = new EGLConfig[1];
            int[] numConfigs = new int[1];
            if (EGL14.eglChooseConfig(display, attrsWithRecordable, 0, configs, 0, 1, numConfigs, 0)
                    && numConfigs[0] > 0) {
                return configs[0];
            }
            int[] fallbackAttrs = {
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_NONE
            };
            if (EGL14.eglChooseConfig(display, fallbackAttrs, 0, configs, 0, 1, numConfigs, 0)
                    && numConfigs[0] > 0) {
                return configs[0];
            }
            throw new IllegalStateException("Unable to find a suitable EGLConfig");
        }

        private static int createProgram(String vs, String fs) {
            int vShader = loadShader(GLES20.GL_VERTEX_SHADER, vs);
            int fShader = loadShader(GLES20.GL_FRAGMENT_SHADER, fs);
            int program = GLES20.glCreateProgram();
            GLES20.glAttachShader(program, vShader);
            GLES20.glAttachShader(program, fShader);
            GLES20.glLinkProgram(program);
            GLES20.glDeleteShader(vShader);
            GLES20.glDeleteShader(fShader);
            int[] linked = new int[1];
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linked, 0);
            if (linked[0] == 0) {
                String info = GLES20.glGetProgramInfoLog(program);
                GLES20.glDeleteProgram(program);
                throw new IllegalStateException("Could not link GL program: " + info);
            }
            return program;
        }

        private static int loadShader(int type, String src) {
            int shader = GLES20.glCreateShader(type);
            GLES20.glShaderSource(shader, src);
            GLES20.glCompileShader(shader);
            int[] compiled = new int[1];
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0);
            if (compiled[0] == 0) {
                String info = GLES20.glGetShaderInfoLog(shader);
                GLES20.glDeleteShader(shader);
                throw new IllegalStateException("Could not compile GL shader: " + info);
            }
            return shader;
        }
    }
}
