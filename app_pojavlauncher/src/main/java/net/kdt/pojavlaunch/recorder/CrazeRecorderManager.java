package net.kdt.pojavlaunch.recorder;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.customcontrols.ControlLayout;
import net.kdt.pojavlaunch.game.GameView;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Controls recording. It records the game from its own render surface, see
 * {@link CrazeLayerRecorder}. Nothing is hidden on screen while recording.
 */
public class CrazeRecorderManager {
    /** No longer used: recording does not need the screen capture permission. */
    public static final int REQUEST_CODE_MEDIA_PROJECTION = 9912;
    public static final int REQUEST_CODE_AUDIO_PERMISSION = 9913;

    public static final int STATE_IDLE = 0;
    public static final int STATE_RECORDING = 1;
    public static final int STATE_PAUSED = 2;

    private static CrazeRecorderManager sInstance;

    private int mCurrentState = STATE_IDLE;
    private long mCurrentDurationMillis = 0;
    private String mLastSavedFilePath = null;

    private WeakReference<ControlLayout> mControlLayoutRef;
    private final List<RecordStateListener> mListeners = new ArrayList<>();

    private CrazeLayerRecorder mRecorder;
    private long mStartTime, mPausedTotal, mPauseStart;
    private final Handler mTimerHandler = new Handler(Looper.getMainLooper());
    private final Runnable mTimerRunnable = new Runnable() {
        @Override
        public void run() {
            if (mCurrentState != STATE_RECORDING) return;
            updateDuration(System.currentTimeMillis() - mStartTime - mPausedTotal);
            mTimerHandler.postDelayed(this, 1000);
        }
    };

    public interface RecordStateListener {
        void onStateChanged(int state);
        void onDurationUpdated(long durationMillis, String formattedDuration);
        void onError(String message);
    }

    public static synchronized CrazeRecorderManager getInstance() {
        if (sInstance == null) {
            sInstance = new CrazeRecorderManager();
        }
        return sInstance;
    }

    private CrazeRecorderManager() {}

    public void setControlLayout(ControlLayout controlLayout) {
        this.mControlLayoutRef = new WeakReference<>(controlLayout);
    }

    public void addListener(RecordStateListener listener) {
        if (listener != null && !mListeners.contains(listener)) {
            mListeners.add(listener);
            listener.onStateChanged(mCurrentState);
            listener.onDurationUpdated(mCurrentDurationMillis, formatDuration(mCurrentDurationMillis));
        }
    }

    public void removeListener(RecordStateListener listener) {
        mListeners.remove(listener);
    }

    public int getState() {
        return mCurrentState;
    }

    public boolean isRecording() {
        return mCurrentState == STATE_RECORDING;
    }

    public boolean isPaused() {
        return mCurrentState == STATE_PAUSED;
    }

    public boolean isIdle() {
        return mCurrentState == STATE_IDLE;
    }

    public long getCurrentDurationMillis() {
        return mCurrentDurationMillis;
    }

    public String getLastSavedFilePath() {
        return mLastSavedFilePath;
    }

    public void toggleRecording(Context context) {
        if (isIdle()) {
            if (context instanceof Activity) {
                requestStartRecording((Activity) context);
            }
        } else {
            stop(context);
        }
    }

    public void requestStartRecording(Activity activity) {
        if (mCurrentState != STATE_IDLE) {
            return;
        }

        // Check microphone permission if mic audio is enabled
        if (LauncherPreferences.PREF_RECORDER_MIC_ENABLED) {
            if (ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(activity, new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_CODE_AUDIO_PERMISSION);
                return;
            }
        }

        ControlLayout controls = getControlLayout();
        GameView gameView = controls != null ? controls.getGameSurface() : null;
        if (controls == null || gameView == null || gameView.getWidth() <= 0 || gameView.getHeight() <= 0) {
            Toast.makeText(activity, "The game is not ready to record yet", Toast.LENGTH_SHORT).show();
            return;
        }

        // Output size: the chosen resolution, with the game view's aspect ratio.
        int srcW = Math.max(gameView.getWidth(), gameView.getHeight());
        int srcH = Math.min(gameView.getWidth(), gameView.getHeight());
        int targetResolution = LauncherPreferences.PREF_RECORDER_RESOLUTION;
        int targetWidth, targetHeight;
        if (targetResolution == 720 || targetResolution == 1080) {
            targetHeight = targetResolution;
            targetWidth = (int) (targetResolution * ((float) srcW / srcH));
        } else {
            targetWidth = srcW;
            targetHeight = srcH;
        }
        targetWidth = (targetWidth / 2) * 2;
        targetHeight = (targetHeight / 2) * 2;

        // Blocky, fast-moving video needs about 0.15 bits per pixel to stay sharp.
        // The chosen bitrate is raised to that if it is lower, up to 40 Mbps.
        long sharpBitrate = (long) targetWidth * targetHeight * LauncherPreferences.PREF_RECORDER_FPS * 15 / 100;
        int bitrate = (int) Math.min(40_000_000L,
                Math.max(LauncherPreferences.PREF_RECORDER_BITRATE, sharpBitrate));

        try {
            mRecorder = new CrazeLayerRecorder(activity, gameView, controls, targetWidth, targetHeight,
                    LauncherPreferences.PREF_RECORDER_FPS, bitrate,
                    LauncherPreferences.PREF_RECORDER_MIC_ENABLED, this::onRecorderFailure);
            mRecorder.start();
        } catch (Throwable t) {
            mRecorder = null;
            onRecordingError(t.getMessage());
            return;
        }
        mPausedTotal = 0;
        mStartTime = System.currentTimeMillis();
        onRecordingStarted(mRecorder.getOutputFile().getAbsolutePath());
        mTimerHandler.post(mTimerRunnable);
        Toast.makeText(activity, "Recording the game", Toast.LENGTH_SHORT).show();
    }

    private void onRecorderFailure(String message) {
        Tools.runOnUiThread(() -> {
            CrazeLayerRecorder recorder = mRecorder;
            mRecorder = null;
            if (recorder != null) recorder.stop();
            mTimerHandler.removeCallbacks(mTimerRunnable);
            onRecordingError(message);
        });
    }

    /** Kept for compatibility: recording no longer asks for screen capture. */
    public void onMediaProjectionResult(Activity activity, int resultCode, Intent data) {}

    public void pause(Context context) {
        if (mRecorder == null || mCurrentState != STATE_RECORDING) return;
        mRecorder.pause();
        mPauseStart = System.currentTimeMillis();
        mTimerHandler.removeCallbacks(mTimerRunnable);
        onRecordingPaused();
    }

    public void resume(Context context) {
        if (mRecorder == null || mCurrentState != STATE_PAUSED) return;
        mRecorder.resume();
        mPausedTotal += System.currentTimeMillis() - mPauseStart;
        onRecordingResumed();
        mTimerHandler.post(mTimerRunnable);
    }

    public void stop(Context context) {
        CrazeLayerRecorder recorder = mRecorder;
        mRecorder = null;
        mTimerHandler.removeCallbacks(mTimerRunnable);
        if (recorder == null) {
            onRecordingStopped(mLastSavedFilePath);
            return;
        }
        boolean saved = recorder.stop();
        File file = recorder.getOutputFile();
        onRecordingStopped(file != null ? file.getAbsolutePath() : null);
        Tools.runOnUiThread(() -> Toast.makeText(context.getApplicationContext(),
                saved ? "Saved the game video in Recordings"
                        : "Recording was too short to save", Toast.LENGTH_LONG).show());
    }

    public void toggleGhostControls() {
        ControlLayout layout = getControlLayout();
        if (layout != null) {
            boolean currentHidden = layout.isRecordingHideControls();
            setControlsHidden(!currentHidden);
        }
    }

    public boolean areControlsHidden() {
        ControlLayout layout = getControlLayout();
        return layout != null && layout.isRecordingHideControls();
    }

    public void setControlsHidden(boolean hide) {
        Tools.runOnUiThread(() -> {
            ControlLayout layout = getControlLayout();
            if (layout != null) {
                layout.setRecordingHideControls(hide);
            }
        });
    }

    public void updateControlsVisibility() {
        Tools.runOnUiThread(() -> {
            ControlLayout layout = getControlLayout();
            if (layout != null) {
                layout.updateButtonOpacity();
            }
        });
    }

    private ControlLayout getControlLayout() {
        return mControlLayoutRef != null ? mControlLayoutRef.get() : null;
    }

    // State callbacks. Controls are no longer hidden while recording.
    void onRecordingStarted(String outputFile) {
        mCurrentState = STATE_RECORDING;
        mCurrentDurationMillis = 0;
        mLastSavedFilePath = outputFile;
        notifyStateChanged();
    }

    void onRecordingPaused() {
        mCurrentState = STATE_PAUSED;
        notifyStateChanged();
    }

    void onRecordingResumed() {
        mCurrentState = STATE_RECORDING;
        notifyStateChanged();
    }

    void onRecordingStopped(String outputFile) {
        mCurrentState = STATE_IDLE;
        mCurrentDurationMillis = 0;
        mLastSavedFilePath = outputFile;
        setControlsHidden(false);
        notifyStateChanged();
    }

    void onRecordingError(String error) {
        mCurrentState = STATE_IDLE;
        mCurrentDurationMillis = 0;
        setControlsHidden(false);
        notifyStateChanged();
        Tools.runOnUiThread(() -> {
            for (RecordStateListener listener : new ArrayList<>(mListeners)) {
                listener.onError(error);
            }
        });
    }

    void updateDuration(long durationMillis) {
        mCurrentDurationMillis = durationMillis;
        String formatted = formatDuration(durationMillis);
        Tools.runOnUiThread(() -> {
            for (RecordStateListener listener : new ArrayList<>(mListeners)) {
                listener.onDurationUpdated(durationMillis, formatted);
            }
        });
    }

    private void notifyStateChanged() {
        Tools.runOnUiThread(() -> {
            for (RecordStateListener listener : new ArrayList<>(mListeners)) {
                listener.onStateChanged(mCurrentState);
            }
        });
    }

    public static String formatDuration(long millis) {
        if (millis < 0) millis = 0;
        long hours = TimeUnit.MILLISECONDS.toHours(millis);
        long minutes = TimeUnit.MILLISECONDS.toMinutes(millis) % 60;
        long seconds = TimeUnit.MILLISECONDS.toSeconds(millis) % 60;

        if (hours > 0) {
            return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds);
        } else {
            return String.format(Locale.US, "%02d:%02d", minutes, seconds);
        }
    }
}
