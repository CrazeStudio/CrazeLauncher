package net.kdt.pojavlaunch.game;


import static net.kdt.pojavlaunch.Tools.dialogForceClose;
import static net.kdt.pojavlaunch.game.platform.Platform.PLATFORM;
import static net.kdt.pojavlaunch.prefs.LauncherPreferences.PREF_ENABLE_GYRO;
import static net.kdt.pojavlaunch.prefs.LauncherPreferences.PREF_SUSTAINED_PERFORMANCE;
import static net.kdt.pojavlaunch.prefs.LauncherPreferences.PREF_USE_ALTERNATE_SURFACE;
import static net.kdt.pojavlaunch.prefs.LauncherPreferences.PREF_VIRTUAL_MOUSE_START;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.util.Locale;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.drawerlayout.widget.DrawerLayout;

import net.kdt.pojavlaunch.utils.CrazeAnimationUtils;

import com.kdt.LoggerView;

import net.kdt.pojavlaunch.BaseActivity;
import net.kdt.pojavlaunch.CallbackBridge;
import net.kdt.pojavlaunch.utils.KeycodeUtils;
import net.kdt.pojavlaunch.Logger;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.authenticator.accounts.Accounts;
import net.kdt.pojavlaunch.customcontrols.ControlButtonMenuListener;
import net.kdt.pojavlaunch.customcontrols.ControlData;
import net.kdt.pojavlaunch.customcontrols.ControlDrawerData;
import net.kdt.pojavlaunch.customcontrols.ControlJoystickData;
import net.kdt.pojavlaunch.customcontrols.ControlLayout;
import net.kdt.pojavlaunch.customcontrols.CustomControls;
import net.kdt.pojavlaunch.customcontrols.EditorExitable;
import net.kdt.pojavlaunch.customcontrols.keyboard.TouchCharInput;
import net.kdt.pojavlaunch.customcontrols.mouse.GyroControl;
import net.kdt.pojavlaunch.customcontrols.mouse.HotbarView;
import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.instances.Instances;
import net.kdt.pojavlaunch.lifecycle.ContextExecutor;
import net.kdt.pojavlaunch.game.platform.Platform;
import net.kdt.pojavlaunch.game.platform.backend.DummyBackend;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.prefs.QuickSettingSideDialog;
import net.kdt.pojavlaunch.services.GameService;
import net.kdt.pojavlaunch.tasks.AsyncAssetManager;
import net.kdt.pojavlaunch.theme.CrazeTheme;
import net.kdt.pojavlaunch.theme.CrazeThemeApplier;
import net.kdt.pojavlaunch.theme.CrazeThemeManager;
import net.kdt.pojavlaunch.utils.JREUtils;
import net.kdt.pojavlaunch.utils.MCOptionUtils;
import net.kdt.pojavlaunch.authenticator.accounts.Account;
import net.kdt.pojavlaunch.utils.RendererCompatUtil;
import net.kdt.pojavlaunch.utils.jre.GameRunner;
import net.kdt.pojavlaunch.recorder.CrazeRecorderFloatingHUD;
import net.kdt.pojavlaunch.recorder.CrazeRecorderManager;
import net.kdt.pojavlaunch.recorder.CrazeRecorderSideDialog;

import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.Objects;

import git.artdeell.mojo.R;

public class GameActivity extends BaseActivity implements ControlButtonMenuListener, EditorExitable, ServiceConnection, CrazeRecorderFloatingHUD.CrazeRecorderDialogHost {
    public static final String INTENT_LAUNCH_VERSION = "intent_version";
    public static final String INTENT_LAUNCH_CLASSPATH = "intent_classpath";

    public static TouchCharInput touchCharInput;
    private GameView launcherGLView;
    private static WeakReference<GameCursorView> weakCursor;
    private LoggerView loggerView;
    private DrawerLayout drawerLayout;
    private ListView navDrawer;
    private View mDrawerPullButton;
    private GyroControl mGyroControl = null;
    private ControlLayout mControlLayout;
    private HotbarView mHotbarView;
    private View mLoadingScreen;
    private ProgressBar mLoadingProgressBar;
    private TextView mLoadingStageText;
    private TextView mLoadingPercentText;
    private TextView mLoadingTimerText;
    private TextView mLoadingTipText;
    private long mLoadingStartMs;
    private Runnable mLoadingTimerRunnable;
    private Runnable mLoadingTipRunnable;
    private static WeakReference<GameActivity> sLoadingActivityRef;

    Instance instance;
    Account account;

    private ArrayAdapter<String> gameActionArrayAdapter;
    private AdapterView.OnItemClickListener gameActionClickListener;
    public ArrayAdapter<String> ingameControlsEditorArrayAdapter;
    public AdapterView.OnItemClickListener ingameControlsEditorListener;
    private GameService.LocalBinder mServiceBinder;

    private QuickSettingSideDialog mQuickSettingSideDialog;
    private CrazeRecorderSideDialog mCrazeRecorderSideDialog;
    private CrazeRecorderFloatingHUD mRecorderFloatingHUD;

    public static int mForcedPanningHeight = 0;
    public static int mImeHeight = 0;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        instance = Instances.loadSelectedInstance();
        account = Accounts.getCurrent();
        if(instance == null) {
            Toast.makeText(this, R.string.instance_dir_missing, Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        Intent gameServiceIntent = new Intent(this, GameService.class);
        // Start the service a bit early
        ContextCompat.startForegroundService(this, gameServiceIntent);
        initLayout(R.layout.activity_basemain);

        Platform.initialize(this, launcherGLView);

        mGyroControl = new GyroControl(this);

        // Enabling this on TextureView results in a broken white result
        if(PREF_USE_ALTERNATE_SURFACE) getWindow().setBackgroundDrawable(null);
        else getWindow().setBackgroundDrawable(new ColorDrawable(Color.BLACK));

        // Set the sustained performance mode for available APIs
        if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N)
            getWindow().setSustainedPerformanceMode(PREF_SUSTAINED_PERFORMANCE);

        // This is required on Android 10 for the insets listener
        // https://issuetracker.google.com/issues/266331465
        boolean androidCompat = Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q;
        if(androidCompat)
            getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        // Make keyboard pan the activity so the user sees what they're typing
        ViewCompat.setOnApplyWindowInsetsListener(getWindow().getDecorView(), (view, insets) -> {
            if(launcherGLView.mSurface == null)
                return ViewCompat.onApplyWindowInsets(view, insets);
            if(!insets.isVisible(WindowInsetsCompat.Type.ime())){
                launcherGLView.mSurface.setTranslationY(0f);
                launcherGLView.mCursorView.setTranslationY(0f);
                mImeHeight = 0;
                if(androidCompat) {
                    // AndroidX keeps SystemUI visible for some reason after IME session
                    view.postDelayed(() -> {
                        view.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN);
                    }, 150);
                }
                return ViewCompat.onApplyWindowInsets(view, insets);
            }
            if(mForcedPanningHeight == 0 && !LauncherPreferences.PREF_KEYBOARD_AUTOPANNING)
                return ViewCompat.onApplyWindowInsets(view, insets);
            mImeHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            int translationY;
            // Autopanning (if keyboardPan wasn't clicked)
            if(mForcedPanningHeight == 0) {
                translationY = Tools.getTranslationFromCursorY(
                        (int)(Platform.cursorY * launcherGLView.getCursorRatioY() + 100),
                        launcherGLView.getHeight(),
                        mImeHeight,
                        0
                );
            } else
                translationY = mForcedPanningHeight == -1 ? mImeHeight : Math.max(0, Math.min(mImeHeight, mImeHeight - mForcedPanningHeight));
            launcherGLView.mSurface.setTranslationY(-translationY);
            launcherGLView.mCursorView.setTranslationY(-translationY);
            return ViewCompat.onApplyWindowInsets(view, insets);
        });

        ingameControlsEditorArrayAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_list_item_1, getResources().getStringArray(R.array.menu_customcontrol));
        ingameControlsEditorListener = (parent, view, position, id) -> {
            switch(position) {
                case 0: mControlLayout.addControlButton(new ControlData("New")); break;
                case 1: mControlLayout.addDrawer(new ControlDrawerData()); break;
                case 2: mControlLayout.addJoystickButton(new ControlJoystickData()); break;
                case 3: mControlLayout.openLoadDialog(); break;
                case 4: mControlLayout.openSaveDialog(this); break;
                case 5: mControlLayout.openSetDefaultDialog(); break;
                case 6: mControlLayout.openExitDialog(this);
            }
        };

        // Recompute the gui scale when options are changed
        MCOptionUtils.MCOptionListener optionListener = MCOptionUtils::getMcScale;
        MCOptionUtils.addMCOptionListener(optionListener);
        mControlLayout.setModifiable(false);

        // Set the activity for the executor. Must do this here, or else Tools.showErrorRemote() may not
        // execute the correct method
        ContextExecutor.setActivity(this);
        //Now, attach to the service. The game will only start when this happens, to make sure that we know the right state.
        bindService(gameServiceIntent, this, 0);
    }

    protected void initLayout(int resId) {
        setContentView(resId);
        bindValues();
        mControlLayout.setMenuListener(this);

        // Loading screen and menu follow the launcher theme.
        final CrazeTheme theme = CrazeThemeManager.getActiveTheme(this);
        CrazeThemeApplier.apply(mLoadingScreen, theme);

        CrazeAnimationUtils.attachTouchFeedback(mDrawerPullButton);
        mDrawerPullButton.setOnClickListener(v -> onClickedMenu());
        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED);
        launcherGLView.mCursorView.setCursorScale(LauncherPreferences.PREF_MOUSESCALE);
        weakCursor = new WeakReference<>(launcherGLView.mCursorView);

        try {
            File latestLogFile = new File(Tools.DIR_GAME_HOME, "latestlog.txt");
            if(!latestLogFile.exists() && !latestLogFile.createNewFile())
                throw new IOException("Failed to create a new log file");
            Logger.begin(latestLogFile.getAbsolutePath());

            Bundle extras = Objects.requireNonNull(getIntent().getExtras());
            String version = extras.getString(INTENT_LAUNCH_VERSION);
            File[] classpath = (File[]) extras.getSerializable(INTENT_LAUNCH_CLASSPATH);

            setTitle("MojoLauncher (" + version + ")");

            // Menu
            navDrawer.setDivider(null);
            navDrawer.setDividerHeight(0);
            int pad = Math.round(Tools.dpToPx(8));
            navDrawer.setPadding(pad, pad, pad, pad);
            navDrawer.setBackgroundColor((theme.backgroundColor & 0xFFFFFF) | 0xF2000000);
            final int menuAccent = theme.accentColor;
            final int menuText = theme.textPrimaryColor;
            String[] menuItems = getResources().getStringArray(R.array.menu_ingame);
        gameActionArrayAdapter = new ArrayAdapter<String>(this,
                R.layout.item_ingame_menu, R.id.ingame_menu_title, menuItems) {
            @NonNull
            @Override
            public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                View row = super.getView(position, convertView, parent);
                ImageView icon = row.findViewById(R.id.ingame_menu_icon);
                TextView title = row.findViewById(R.id.ingame_menu_title);
              int[] menuIcons = { R.drawable.ic_craze_close, R.drawable.ic_craze_log_doc, R.drawable.ic_px_console, R.drawable.ic_sharp_settings_24, R.drawable.ic_craze_gamepad, R.drawable.ic_craze_video_library, R.drawable.ic_craze_screenshot };
                int[] menuColors = { menuAccent, menuText, menuAccent, menuText, menuAccent, menuText, menuAccent };
                String[] menuLabels = { "Force Close", "Logs", "Keycode", "Settings", "Controls", "Recorder", "Screenshot" };
                int idx = Math.min(position, menuIcons.length - 1);
                icon.setImageResource(menuIcons[idx]);
                icon.setColorFilter(menuColors[idx]);
                title.setText(menuLabels[idx]);
                title.setTextColor(menuText);
                return row;
            }
        };
            gameActionClickListener = (parent, view, position, id) -> {
                switch(position) {
                     case 0: dialogForceClose(GameActivity.this); break;
                     case 1: openLogOutput(); break;
                     case 2: dialogSendCustomKey(); break;
                     case 3: openQuickSettings(); break;
                     case 4: openCustomControls(); break;
                     case 5: openCrazeRecorder(); break;
                     case 6: takeCleanScreenshot(); break;
                }
                drawerLayout.closeDrawers();
            };
            navDrawer.setAdapter(gameActionArrayAdapter);
            navDrawer.setOnItemClickListener(gameActionClickListener);
            drawerLayout.closeDrawers();

            launcherGLView.setSurfaceReadyListener(() -> {
                try {
                    Tools.runOnUiThread(() -> { if(PREF_VIRTUAL_MOUSE_START) launcherGLView.mCursorView.setVisibility(View.VISIBLE); });
                    runCraft(version, classpath);
                }catch (Throwable e){
                    Tools.showErrorRemote(e);
                }
            });
        } catch (Throwable e) {
            Tools.showError(this, e, true);
        }
    }

    private void loadControls() {
        try {
            // Load keys
            mControlLayout.loadLayout(instance.getLaunchControls());
        } catch(IOException e) {
            try {
                Log.w("MainActivity", "Unable to load the control file, loading the default now", e);
                mControlLayout.loadLayout(Tools.CTRLDEF_FILE);
            } catch (IOException ioException) {
                Tools.showError(this, ioException);
            }
        } catch (Throwable th) {
            Tools.showError(this, th);
        }
        mDrawerPullButton.setVisibility(mControlLayout.hasMenuButton() ? View.GONE : View.VISIBLE);
        mControlLayout.toggleControlVisible();
    }

    @Override
    public void onAttachedToWindow() {
        // Post to get the correct display dimensions after layout.
        mControlLayout.post(()->{
            Tools.getDisplayMetrics(this);
            loadControls();
        });
    }

    /** Boilerplate binding */
    private void bindValues(){
        mControlLayout = findViewById(R.id.main_control_layout);
        launcherGLView = findViewById(R.id.main_game_render_view);
        drawerLayout = findViewById(R.id.main_drawer_options);
        navDrawer = findViewById(R.id.main_navigation_view);
        loggerView = findViewById(R.id.mainLoggerView);
        touchCharInput = findViewById(R.id.mainTouchCharInput);
        mDrawerPullButton = findViewById(R.id.drawer_button);
        mHotbarView = findViewById(R.id.hotbar_view);
        mLoadingScreen = findViewById(R.id.main_loading_screen);
        sLoadingActivityRef = new WeakReference<>(this);
        mLoadingProgressBar = findViewById(R.id.main_loading_screen_progress);
        mLoadingStageText = findViewById(R.id.main_loading_screen_text);
        mLoadingPercentText = findViewById(R.id.main_loading_screen_percent);
        mLoadingTimerText = findViewById(R.id.main_loading_screen_timer);
        mLoadingTipText = findViewById(R.id.main_loading_screen_tip);
        mLoadingStartMs = System.currentTimeMillis();

        // The pull button lives under the loading screen, so give the loading screen its own entry
        // point to the in-game menu (Force Close, Logs, Settings...) while the game is starting.
        View loadingMenuButton = findViewById(R.id.loading_menu_button);
        if (loadingMenuButton != null) {
            CrazeAnimationUtils.attachTouchFeedback(loadingMenuButton);
            loadingMenuButton.setOnClickListener(v -> onClickedMenu());
        }

        mLoadingTimerRunnable = new Runnable() {
            @Override
            public void run() {
                if (mLoadingScreen == null) return;
                long elapsedSec = Math.max(0L, (System.currentTimeMillis() - mLoadingStartMs) / 1000L);
                if (mLoadingTimerText != null) {
                    mLoadingTimerText.setText(String.format(Locale.ROOT, "Elapsed: %02d:%02d", elapsedSec / 60L, elapsedSec % 60L));
                }
                Tools.MAIN_HANDLER.postDelayed(this, 1000L);
            }
        };
        Tools.MAIN_HANDLER.postDelayed(mLoadingTimerRunnable, 1000L);
        final String[] loadingTips = new String[] {
                "Tip: You can customize controls anytime from the top-right drawer.",
                "Tip: Use the Quick Settings drawer to adjust resolution scale and FPS.",
                "Tip: Lowering render distance improves frame rate on mobile devices.",
                "Tip: You can toggle mouse capture or virtual keyboard from the overlay.",
                "Tip: Allocate only the RAM your modpack needs to avoid GC stutter.",
                "Tip: CrazeRecorder lets you capture gameplay clips directly in-game."
        };
        final int[] tipIndex = new int[] { 0 };
        mLoadingTipRunnable = new Runnable() {
            @Override
            public void run() {
                if (mLoadingScreen == null) return;
                tipIndex[0] = (tipIndex[0] + 1) % loadingTips.length;
                if (mLoadingTipText != null) {
                    mLoadingTipText.setText(loadingTips[tipIndex[0]]);
                }
                Tools.MAIN_HANDLER.postDelayed(this, 4000L);
            }
        };
        Tools.MAIN_HANDLER.postDelayed(mLoadingTipRunnable, 4000L);

        CrazeRecorderManager.getInstance().setControlLayout(mControlLayout);
        mRecorderFloatingHUD = new CrazeRecorderFloatingHUD(this, findViewById(R.id.content_frame));
        mRecorderFloatingHUD.attach();
    }

    @Override
    public void onResume() {
        super.onResume();
        ContextExecutor.setActivity(this);
        if(PREF_ENABLE_GYRO && mGyroControl != null) mGyroControl.enable();
        PLATFORM.setHovered(true);
    }

    @Override
    protected void onPause() {
        ContextExecutor.clearActivity();
        if(mGyroControl != null) mGyroControl.disable();
        // Avoid going through the JNI each time.
        if (Platform.isGrabbing()){
            CallbackBridge.sendKeyPress(KeyEvent.KEYCODE_ESCAPE);
        }
        if(mQuickSettingSideDialog != null) {
            mQuickSettingSideDialog.cancel();
        }
        if(mCrazeRecorderSideDialog != null) {
            mCrazeRecorderSideDialog.cancel();
        }
        PLATFORM.setHovered(false);
        super.onPause();
    }

    @Override
    protected void onStart() {
        super.onStart();
        PLATFORM.setVisible(true);
    }

    @Override
    protected void onStop() {
        PLATFORM.setVisible(false);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mLoadingTimerRunnable != null) {
            Tools.MAIN_HANDLER.removeCallbacks(mLoadingTimerRunnable);
            mLoadingTimerRunnable = null;
        }
        if (mLoadingTipRunnable != null) {
            Tools.MAIN_HANDLER.removeCallbacks(mLoadingTipRunnable);
            mLoadingTipRunnable = null;
        }
        if (sLoadingActivityRef != null && sLoadingActivityRef.get() == this) {
            sLoadingActivityRef.clear();
            sLoadingActivityRef = null;
        }
        if(mRecorderFloatingHUD != null) {
            mRecorderFloatingHUD.detach();
        }
        if (mServiceBinder != null) {
            try { unbindService(this); } catch (Throwable ignored) {}
            mServiceBinder = null;
        }
        ContextExecutor.clearActivity();
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        if(mGyroControl != null) mGyroControl.updateOrientation();
        // Layout resize is practically guaranteed on a configuration change, and `onConfigurationChanged`
        // does not implicitly start a layout. So, request a layout and expect the screen dimensions to be valid after the]
        // post.
        if(mControlLayout == null) return;
        mControlLayout.requestLayout();
        mControlLayout.post(()->{
            // Child of mControlLayout, so refreshing size here is correct
            launcherGLView.refreshSize();
            mControlLayout.refreshControlButtonPositions();
        });
    }

    @Override
    protected void onPostResume() {
        super.onPostResume();
        if(mLoadingScreen != null && !(PLATFORM instanceof DummyBackend)) hideLoadingScreen();
        if(launcherGLView != null)  // Useful when backing out of the app
            Tools.MAIN_HANDLER.postDelayed(() -> launcherGLView.refreshSize(), 500);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            Tools.setInsetsMode(this, setFullscreen(), shouldIgnoreNotch());
            onInsetsApplied();
            if (launcherGLView != null) {
                launcherGLView.post(() -> launcherGLView.refreshSize());
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == CrazeRecorderManager.REQUEST_CODE_MEDIA_PROJECTION) {
            CrazeRecorderManager.getInstance().onMediaProjectionResult(this, resultCode, data);
            return;
        }

        if (requestCode == 1 && resultCode == Activity.RESULT_OK) {
            // Reload PREF_DEFAULTCTRL_PATH
            // If the storage root got unmounted/unreadable we won't be able to load the file anyway,
            // and MissingStorageActivity will be started.
            if(!Tools.checkStorageRoot(this)) return;
            LauncherPreferences.loadPreferences(getApplicationContext());
            try {
                mControlLayout.loadLayout(LauncherPreferences.PREF_DEFAULTCTRL_PATH);
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == CrazeRecorderManager.REQUEST_CODE_AUDIO_PERMISSION) {
            CrazeRecorderManager.getInstance().requestStartRecording(this);
        }
    }

    public void openCrazeRecorder() {
        if (mCrazeRecorderSideDialog == null) {
            mCrazeRecorderSideDialog = new CrazeRecorderSideDialog(this, mControlLayout);
        }
        mCrazeRecorderSideDialog.appear(true);
    }

    public void takeCleanScreenshot() {
        if (launcherGLView != null) {
            net.kdt.pojavlaunch.recorder.CrazeScreenshotHelper.takeCleanGameScreenshot(this, launcherGLView);
        }
    }

    @Override
    public void openCrazeRecorderDialog() {
        openCrazeRecorder();
    }

    private void runCraft(String versionId, File[] classpath) throws Throwable {
        String renderer = instance.getLaunchRenderer();
        if(!RendererCompatUtil.checkRendererCompatible(this, renderer)) {
            RendererCompatUtil.RenderersList renderersList = RendererCompatUtil.getCompatibleRenderers(this);
            String firstCompatibleRenderer = renderersList.rendererIds.get(0);
            Log.w("runCraft","Incompatible renderer "+renderer+ " will be replaced with "+firstCompatibleRenderer);
            renderer = firstCompatibleRenderer;
        }
        Logger.appendToLog("--------- Starting game with Launcher Debug!");
        Tools.printLauncherInfo(versionId, instance.getLaunchArgs(), renderer, this);
        JREUtils.redirectAndPrintJRELog();
        GameRunner.launchGame(this, account, instance, versionId, classpath, renderer);
        //Note that we actually stall in the above function, even if the game crashes. But let's be safe.
        Tools.runOnUiThread(()-> mServiceBinder.isActive = false);
    }

    private void dialogSendCustomKey() {
        KeyboardDialog.show(this);
    }

    boolean isInEditor;
    private void openCustomControls() {
        if(ingameControlsEditorListener == null || ingameControlsEditorArrayAdapter == null) return;

        mControlLayout.setModifiable(true);
        navDrawer.setAdapter(ingameControlsEditorArrayAdapter);
        navDrawer.setOnItemClickListener(ingameControlsEditorListener);
        mDrawerPullButton.setVisibility(View.VISIBLE);
        isInEditor = true;
    }

    private void openLogOutput() {
        loggerView.setVisibility(View.VISIBLE);
    }

    private void openQuickSettings() {
        if(mQuickSettingSideDialog == null) {
            mQuickSettingSideDialog = new QuickSettingSideDialog(this, mControlLayout) {
                @Override
                public void onResolutionChanged() {
                    launcherGLView.refreshSize();
                    mHotbarView.onResolutionChanged();
                }

                @Override
                public void onGyroStateChanged() {
                    mGyroControl.updateOrientation();
                    if (PREF_ENABLE_GYRO) {
                        mGyroControl.enable();
                    } else {
                        mGyroControl.disable();
                    }
                }

                @Override
                public void onButtonTransparencyChanged() {
                    mControlLayout.updateButtonOpacity();
                }
            };
        }
        mQuickSettingSideDialog.appear(true);
    }

    public static void toggleMouse(Context ctx) {
        // Avoid going through the JNI each time.
        if (Platform.isGrabbing()) return;
        GameCursorView cursorView = Tools.getWeakReference(weakCursor);
        if(cursorView == null) return;
        int toastString = 0;
        switch (cursorView.getVisibility()) {
            case View.GONE:
            case View.INVISIBLE:
                toastString = R.string.control_mouseon;
                cursorView.setVisibility(View.VISIBLE);
                break;
            case View.VISIBLE:
                toastString = R.string.control_mouseoff;
                cursorView.setVisibility(View.GONE);
                break;
        }

        if(toastString != 0) Toast.makeText(ctx, toastString, Toast.LENGTH_SHORT).show();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if(isInEditor) {
            if(event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                if(event.getAction() == KeyEvent.ACTION_DOWN) mControlLayout.askToExit(this);
                return true;
            }
            return super.dispatchKeyEvent(event);
        }
        boolean handleEvent;
        if(!(handleEvent = launcherGLView.processKeyEvent(event))) {
            if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && !touchCharInput.isEnabled()) {
                if(event.getAction() != KeyEvent.ACTION_UP) return true; // We eat it anyway
                CallbackBridge.sendKeyPress(KeyEvent.KEYCODE_ESCAPE);
                return true;
            }
        }
        return handleEvent;
    }

    public static void switchKeyboardState(boolean panning) {
        if(touchCharInput != null) {
            touchCharInput.switchKeyboardState();
            GameActivity.mForcedPanningHeight = panning ? -1 : 0;
        }
    }
    public static void toggleKeyboardState(boolean state, int panningHeight) {
        if(touchCharInput != null) {
            touchCharInput.setKeyboardState(state);
            GameActivity.mForcedPanningHeight = panningHeight;
        }
    }

    public static void updateLoadingProgress(int progress, String stageText) {
        Tools.MAIN_HANDLER.post(() -> {
            GameActivity activity = sLoadingActivityRef != null ? sLoadingActivityRef.get() : null;
            if (activity == null || activity.mLoadingScreen == null) return;
            int clamped = Math.max(0, Math.min(100, progress));
            if (activity.mLoadingProgressBar != null) activity.mLoadingProgressBar.setProgress(clamped);
            if (activity.mLoadingPercentText != null) activity.mLoadingPercentText.setText(clamped + "%");
            if (activity.mLoadingStageText != null && stageText != null) activity.mLoadingStageText.setText(stageText);
        });
    }

    public void hideLoadingScreen(){
        if (mLoadingTimerRunnable != null) {
            Tools.MAIN_HANDLER.removeCallbacks(mLoadingTimerRunnable);
            mLoadingTimerRunnable = null;
        }
        if (mLoadingTipRunnable != null) {
            Tools.MAIN_HANDLER.removeCallbacks(mLoadingTipRunnable);
            mLoadingTipRunnable = null;
        }
        if (sLoadingActivityRef != null && sLoadingActivityRef.get() == this) {
            sLoadingActivityRef.clear();
            sLoadingActivityRef = null;
        }
        if(mLoadingScreen == null) return;
        ((TextView) mLoadingScreen.findViewById(R.id.main_loading_screen_text)).setText(getString(R.string.loading_screen_booted, PLATFORM.backendName()));
        View loadingScreen = mLoadingScreen;
        if (loadingScreen.getParent() instanceof ViewGroup) {
            ((ViewGroup) loadingScreen.getParent()).removeView(loadingScreen);
        }
        mLoadingScreen = null;
    }

    @Override
    public void onClickedMenu() {
        drawerLayout.openDrawer(navDrawer);
        navDrawer.requestLayout();
    }

    @Override
    public void exitEditor() {
        try {
            mControlLayout.loadLayout((CustomControls)null);
            mControlLayout.setModifiable(false);
            mControlLayout.loadLayout(instance.getLaunchControls());
            mDrawerPullButton.setVisibility(mControlLayout.hasMenuButton() ? View.GONE : View.VISIBLE);
        } catch (Exception e) {
            Tools.showError(this,e);
        }

        navDrawer.setAdapter(gameActionArrayAdapter);
        navDrawer.setOnItemClickListener(gameActionClickListener);
        isInEditor = false;
    }

    @Override
    public void onServiceConnected(ComponentName name, IBinder service) {
        GameService.LocalBinder localBinder = (GameService.LocalBinder) service;
        mServiceBinder = localBinder;
        // Defensive: only (re)start the game surface if the view is ready. If start() is invoked
        // multiple times (service reconnect), GameView.start() now removes the old surface first.
        if (launcherGLView != null) {
            launcherGLView.start(localBinder.isActive);
        }
        localBinder.isActive = true;
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        // The service died or was unbound. Clear the binder so a reconnect doesn't operate on
        // stale state, and mark the game as not active so the surface can be restarted cleanly.
        if (mServiceBinder != null) {
            mServiceBinder.isActive = false;
            mServiceBinder = null;
        }
    }

    /*
     * Android 14 (or some devices, at least) seems to dispatch the the captured mouse events as trackball events
     * due to a bug(?) somewhere(????)
     */
    @RequiresApi(api = Build.VERSION_CODES.O)
    private boolean checkCaptureDispatchConditions(MotionEvent event) {
        int eventSource = event.getSource();
        // On my device, the mouse sends events as a relative mouse device.
        // Not comparing with == here because apparently `eventSource` is a mask that can
        // sometimes indicate multiple sources, like in the case of InputDevice.SOURCE_TOUCHPAD
        // (which is *also* an InputDevice.SOURCE_MOUSE when controlling a cursor)
        return (eventSource & InputDevice.SOURCE_MOUSE_RELATIVE) != 0 ||
                (eventSource & InputDevice.SOURCE_MOUSE) != 0;
    }

    @Override
    public boolean dispatchTrackballEvent(MotionEvent ev) {
        if(Tools.isAndroid8OrHigher() && checkCaptureDispatchConditions(ev))
            return launcherGLView.dispatchCapturedPointerEvent(ev);
        else return super.dispatchTrackballEvent(ev);
    }
}
