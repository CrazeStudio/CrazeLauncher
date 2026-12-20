package net.kdt.pojavlaunch;

import static android.content.res.Configuration.ORIENTATION_PORTRAIT;
import android.Manifest;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.system.Os;
import android.view.View;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentContainerView;
import androidx.fragment.app.FragmentManager;

import com.kdt.mcgui.ProgressLayout;

import net.kdt.pojavlaunch.authenticator.accounts.Accounts;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.extra.ExtraListener;
import net.kdt.pojavlaunch.fragments.MainMenuFragment;
import net.kdt.pojavlaunch.fragments.MicrosoftLoginFragment;
import net.kdt.pojavlaunch.fragments.SelectAuthFragment;
import net.kdt.pojavlaunch.fragments.ProfileTypeSelectFragment;
import net.kdt.pojavlaunch.fragments.InstanceManagementFragment;
import net.kdt.pojavlaunch.fragments.SearchModFragment;
import net.kdt.pojavlaunch.fragments.InstanceEditorFragment;
import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.instances.InstanceInstaller;
import net.kdt.pojavlaunch.instances.Instances;
import net.kdt.pojavlaunch.lifecycle.ContextAwareDoneListener;
import net.kdt.pojavlaunch.lifecycle.ContextExecutor;
import net.kdt.pojavlaunch.modloaders.modpacks.imagecache.IconCacheJanitor;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.theme.CrazeTheme;
import net.kdt.pojavlaunch.theme.CrazeThemeApplier;
import net.kdt.pojavlaunch.theme.CrazeThemeManager;
import net.kdt.pojavlaunch.utils.CrashHelper;
import net.kdt.pojavlaunch.utils.CrazeAnimationUtils;
import net.kdt.pojavlaunch.utils.CrazeWindowUtils;
import net.kdt.pojavlaunch.utils.FirstLaunchGuide;
import net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceFragment;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;
import net.kdt.pojavlaunch.progresskeeper.TaskCountListener;
import net.kdt.pojavlaunch.services.ProgressServiceKeeper;
import net.kdt.pojavlaunch.tasks.MoJsonExtras;
import net.kdt.pojavlaunch.tasks.AsyncVersionList;
import net.kdt.pojavlaunch.tasks.MoJsonDownloader;
import net.kdt.pojavlaunch.utils.NotificationUtils;
import net.kdt.pojavlaunch.utils.UpdateChecker;

import git.artdeell.mojo.R;

public class LauncherActivity extends BaseActivity implements androidx.preference.PreferenceFragmentCompat.OnPreferenceStartFragmentCallback {
    public static final String SETTING_FRAGMENT_TAG = "SETTINGS_FRAGMENT";

    private FragmentContainerView mFragmentView;
    private ImageButton mSettingsButton;
    private ProgressLayout mProgressLayout;
    private ProgressServiceKeeper mProgressServiceKeeper;
    private NotificationManager mNotificationManager;
    private ActivityResultLauncher<String> mRequestPermissionLauncher;

    /** Repaints the whole launcher whenever the user changes the theme. */
    private final CrazeThemeManager.Listener mThemeListener = theme -> {
        if (isFinishing() || isDestroyed()) return;
        applyThemeToWindow(theme);
        CrazeThemeApplier.apply(findViewById(android.R.id.content), theme);
    };

    private void applyThemeToWindow(@NonNull CrazeTheme theme) {
        getWindow().setBackgroundDrawable(new ColorDrawable(theme.backgroundColor));
        CrazeWindowUtils.fillCutout(this, theme.backgroundColor);
    }

    /* Allows to switch from one button "type" to another */
    private final FragmentManager.FragmentLifecycleCallbacks mFragmentCallbackListener = new FragmentManager.FragmentLifecycleCallbacks() {
        @Override
        public void onFragmentViewCreated(@NonNull FragmentManager fm, @NonNull Fragment f, @NonNull View v, @Nullable Bundle savedInstanceState) {
            // Every new screen picks up the active theme before it is first drawn.
            if (f.getId() == R.id.container_fragment || f.getParentFragment() != null) {
                CrazeThemeApplier.applyActive(v);
            }
            // Sub-screens slide/fade in; the home screen plays its own richer intro.
            if (!(f instanceof MainMenuFragment) && f.getId() == R.id.container_fragment) {
                CrazeAnimationUtils.animateScreenEnter(v);
            }
        }

        @Override
        public void onFragmentResumed(@NonNull FragmentManager fm, @NonNull Fragment f) {
            // Headless helpers (like the skin file picker) and dialogs are not screens, so they
            // must not switch the top bar to its sub-screen state.
            if (f.getView() == null || f.getId() != R.id.container_fragment) return;
            boolean isMainMenu = f instanceof MainMenuFragment;
            View topBar = findViewById(R.id.top_bar_layout);
            View topDivider = findViewById(R.id.top_accent_divider);
            boolean topBarWasHidden = topBar != null && topBar.getVisibility() != View.VISIBLE;
            if (topBar != null) topBar.setVisibility(isMainMenu ? View.GONE : View.VISIBLE);
            if (topDivider != null) topDivider.setVisibility(isMainMenu ? View.GONE : View.VISIBLE);
            if (topBar != null && !isMainMenu && topBarWasHidden) {
                CrazeAnimationUtils.animateTopBar(topBar);
            }
            if (mSettingsButton != null) {
                mSettingsButton.setImageDrawable(ContextCompat.getDrawable(getBaseContext(), isMainMenu
                        ? R.drawable.ic_px_sliders : R.drawable.ic_px_home));
            }

            View backButton = findViewById(R.id.top_bar_back_button);
            View logoIcon = findViewById(R.id.logo_icon);
            View logoContainer = findViewById(R.id.logo_container);
            android.widget.TextView screenTitle = findViewById(R.id.top_bar_screen_title);

            if (backButton != null) {
                if (isMainMenu) {
                    backButton.setVisibility(View.GONE);
                    if (logoIcon != null) logoIcon.setVisibility(View.VISIBLE);
                    if (logoContainer != null) logoContainer.setVisibility(View.VISIBLE);
                } else {
                    backButton.setVisibility(View.VISIBLE);
                    if (logoIcon != null) logoIcon.setVisibility(View.GONE);
                    if (logoContainer != null) logoContainer.setVisibility(View.GONE);
                    if (screenTitle != null) {
                        String title = "Back";
                        if (f instanceof net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceVideoFragment) {
                            title = getString(R.string.preference_category_video);
                        } else if (f instanceof net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceControlFragment) {
                            title = getString(R.string.preference_control_title);
                        } else if (f instanceof net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceJavaFragment) {
                            title = getString(R.string.preference_category_java_tweaks);
                        } else if (f instanceof net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceMiscellaneousFragment) {
                            title = getString(R.string.preference_category_miscellaneous);
                        } else if (f instanceof net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceExperimentalFragment) {
                            title = getString(R.string.preference_experimental_title);
                        } else if (f instanceof net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceThemesFragment) {
                            title = "Themes";
                        } else if (f instanceof net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceFragment
                                || f instanceof net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceMainFragment) {
                            title = getString(R.string.settings);
                        } else if (f instanceof net.kdt.pojavlaunch.fragments.ProfileTypeSelectFragment) {
                            title = getString(R.string.create_instance);
                        } else if (f instanceof net.kdt.pojavlaunch.fragments.InstanceManagementFragment) {
                            title = "Manage Instances";
                        } else if (f instanceof net.kdt.pojavlaunch.fragments.SearchModFragment) {
                            title = "Browse Content";
                        } else if (f instanceof net.kdt.pojavlaunch.fragments.MoreFragment) {
                            title = "More";
                        } else if (f instanceof net.kdt.pojavlaunch.fragments.GamepadMapperFragment) {
                            title = getString(R.string.preference_remap_controller_title);
                        } else if (f instanceof net.kdt.pojavlaunch.fragments.SelectAuthFragment
                                || f instanceof net.kdt.pojavlaunch.fragments.LocalLoginFragment
                                || f instanceof net.kdt.pojavlaunch.fragments.MicrosoftLoginFragment
                                || f instanceof net.kdt.pojavlaunch.fragments.ElyByLoginFragment) {
                            title = getString(R.string.main_add_account);
                        } else if (f instanceof net.kdt.pojavlaunch.fragments.InstanceEditorFragment) {
                            title = getString(R.string.mcl_instance_editor);
                        } else if (f instanceof net.kdt.pojavlaunch.fragments.FileSelectorFragment) {
                            title = getString(R.string.folder_fragment_select);
                        }
                        screenTitle.setText(title);
                    }
                    backButton.setOnClickListener(v -> onBackPressed());
                }
            }
        }
    };

    @Override
    public boolean onPreferenceStartFragment(@NonNull androidx.preference.PreferenceFragmentCompat caller, @NonNull androidx.preference.Preference pref) {
        final Bundle args = pref.getExtras();
        final Fragment fragment = getSupportFragmentManager().getFragmentFactory().instantiate(
                getClassLoader(),
                pref.getFragment());
        fragment.setArguments(args);
        getSupportFragmentManager().beginTransaction()
                .setReorderingAllowed(true)
                .addToBackStack(pref.getFragment())
                .replace(R.id.container_fragment, fragment)
                .commit();
        return true;
    }

    /* Listener for the back button in settings */
    private final ExtraListener<String> mBackPreferenceListener = (key, value) -> {
        if(value.equals("true")) onBackPressed();
        return false;
    };

    /* Listener for the auth method selection screen */
    private final ExtraListener<Boolean> mSelectAuthMethod = (key, value) -> {
        // The "false" value is used to stop auth method selection
        FragmentManager manager = getSupportFragmentManager();
        if(!value || manager.isStateSaved()) return false;
        Fragment fragment = manager.findFragmentById(mFragmentView.getId());
        // Allow starting the add account only from the main menu, should it be moved to fragment itself ?
        if(!(fragment instanceof MainMenuFragment)) return false;

        Tools.swapFragment(this, SelectAuthFragment.class, SelectAuthFragment.TAG, null);
        return false;
    };

    /* Listener for the settings fragment */
    private final View.OnClickListener mSettingButtonListener = v -> {
        FragmentManager manager = getSupportFragmentManager();
        if(manager.isStateSaved()) return;
        Fragment fragment = manager.findFragmentById(mFragmentView.getId());
        if(fragment instanceof MainMenuFragment){
            Tools.swapFragment(this, LauncherPreferenceFragment.class, SETTING_FRAGMENT_TAG, null);
        } else{
            // The setting button doubles as a home button now
            Tools.backToMainMenu(this);
        }
    };

    private final ExtraListener<Boolean> mLaunchGameListener = (key, value) -> {
        if(mProgressLayout.hasProcesses()){
            Toast.makeText(this, R.string.tasks_ongoing, Toast.LENGTH_LONG).show();
            return false;
        }

        Instance selectedInstance = Instances.loadSelectedInstance();

        if(selectedInstance == null) {
            Toast.makeText(this, R.string.no_instance, Toast.LENGTH_LONG).show();
            return false;
        }

        if(selectedInstance.installer != null) {
            selectedInstance.installer.start();
            return false;
        }

        if (!Tools.isValidString(selectedInstance.versionId)){
            Toast.makeText(this, R.string.error_no_version, Toast.LENGTH_LONG).show();
            return false;
        }

        if(Accounts.getCurrent() == null){
            Toast.makeText(this, R.string.no_saved_accounts, Toast.LENGTH_LONG).show();
            ExtraCore.setValue(ExtraConstants.SELECT_AUTH_METHOD, true);
            return false;
        }
        String normalizedVersionId = MoJsonExtras.normalizeVersionId(selectedInstance.versionId);
        JVersionList.Version mcVersion = MoJsonExtras.getListedVersion(normalizedVersionId);
        new MoJsonDownloader().start(
                this.getAssets(),
                mcVersion,
                normalizedVersionId,
                new ContextAwareDoneListener(this, normalizedVersionId)
        );
        return false;
    };

    private final TaskCountListener mDoubleLaunchPreventionListener = taskCount -> {
        // Hide the notification that starts the game if there are tasks executing.
        // Prevents the user from trying to launch the game with tasks ongoing.
        if(taskCount > 0) {
            Tools.runOnUiThread(() ->
                    mNotificationManager.cancel(NotificationUtils.NOTIFICATION_ID_GAME_START)
            );
        }
        return false;
    };
    @Override
    protected boolean shouldIgnoreNotch() {
        return getResources().getConfiguration().orientation == ORIENTATION_PORTRAIT;
    }

    /** Paint the notch/cutout area with the theme background instead of leaving a black strip. */
    @Override
    protected void onInsetsApplied() {
        CrazeWindowUtils.fillCutout(this, CrazeThemeManager.getActiveTheme(this).backgroundColor);
    }

    @Override
    public boolean setFullscreen() {
        return true;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Load the saved theme first so the very first frame already uses its colours.
        final CrazeTheme theme = CrazeThemeManager.getActiveTheme(this);
        // A solid window background avoids black flashes during screen transitions.
        getWindow().setBackgroundDrawable(new ColorDrawable(theme.backgroundColor));
        setContentView(R.layout.activity_pojav_launcher);

        try {
            Os.setenv("TMPDIR", Tools.DIR_CACHE.getAbsolutePath(), true);
         }
        catch (Exception e) {
            throw new RuntimeException(e);
        }

        bindViews();
        CrazeThemeApplier.apply(findViewById(android.R.id.content), theme);
        CrazeThemeManager.addListener(mThemeListener);
        mRequestPermissionLauncher = this.registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                isAllowed -> {
                    if(!isAllowed) Tools.runOnUiThread(() -> Toast.makeText(this, R.string.notification_permission_toast, Toast.LENGTH_LONG).show());
                }
        );

        mNotificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        ProgressKeeper.addTaskCountListener(mDoubleLaunchPreventionListener);
        ProgressKeeper.addTaskCountListener((mProgressServiceKeeper = new ProgressServiceKeeper(this)));

        if (mSettingsButton != null) {
            attachTouchAnimation(mSettingsButton);
            mSettingsButton.setOnClickListener(mSettingButtonListener);
        }
        View discordBtn = findViewById(R.id.discord_button);
        if (discordBtn != null) {
            attachTouchAnimation(discordBtn);
            discordBtn.setOnClickListener(v -> Tools.openURL(this, getString(R.string.social_media_invite)));
        }
        View githubBtn = findViewById(R.id.github_button);
        if (githubBtn != null) {
            attachTouchAnimation(githubBtn);
            githubBtn.setOnClickListener(v -> Tools.openURL(this, "https://github.com/CrazeStudio/CrazeLauncher"));
        }
        ProgressKeeper.addTaskCountListener(mProgressLayout);
        ExtraCore.addExtraListener(ExtraConstants.BACK_PREFERENCE, mBackPreferenceListener);
        ExtraCore.addExtraListener(ExtraConstants.SELECT_AUTH_METHOD, mSelectAuthMethod);

        ExtraCore.addExtraListener(ExtraConstants.LAUNCH_GAME, mLaunchGameListener);

        new AsyncVersionList().getVersionList(versions -> ExtraCore.setValue(ExtraConstants.RELEASE_TABLE, versions));
        getSupportFragmentManager().registerFragmentLifecycleCallbacks(mFragmentCallbackListener, true);

        mProgressLayout.observe(ProgressLayout.DOWNLOAD_GAME);
        mProgressLayout.observe(ProgressLayout.UNPACK_RUNTIME);
        mProgressLayout.observe(ProgressLayout.INSTALL_MODPACK);
        mProgressLayout.observe(ProgressLayout.AUTHENTICATE);
        mProgressLayout.observe(ProgressLayout.DOWNLOAD_VERSION_LIST);
        mProgressLayout.observe(ProgressLayout.INSTANCE_INSTALL);
        mProgressLayout.observe(ProgressLayout.DATA_MIGRATION);

        runDeferredStartupWork();
    }

    /**
     * Everything the first frame does not need (icon cache cleanup, update check, first-launch guide,
     * permission and migration dialogs) waits until the main thread is idle, so the launcher appears
     * sooner and the home-screen intro animation is not competing with start-up work.
     */
    private void runDeferredStartupWork() {
        Looper.myQueue().addIdleHandler(() -> {
            if (isFinishing() || isDestroyed()) return false;
            PojavApplication.sExecutorService.execute(IconCacheJanitor::runJanitor);
            UpdateChecker.checkForUpdates(this);
            // New players get the guide first; the other first-run dialogs wait until it is closed
            // so two dialogs never stack on top of each other.
            boolean guideShown = FirstLaunchGuide.showIfNeeded(this, this::runFirstRunDialogs);
            if (!guideShown) runFirstRunDialogs();
            return false; // one-shot
        });
    }

    private void runFirstRunDialogs() {
        if (isFinishing() || isDestroyed()) return;
        checkNotificationPermission();
        if(LauncherPreferences.PREF_MIGRATION_NOTICE)
            PojavApplication.sExecutorService.submit(this::checkPreviousInstalls);
        // Explain the previous game session if it crashed (only ever reported once per log).
        CrashHelper.checkLastSession(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        ContextExecutor.setActivity(this);
        InstanceInstaller.postInstallCheck(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ContextExecutor.clearActivity();
    }

    @Override
    protected void onStart() {
        super.onStart();
        
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        CrazeThemeManager.removeListener(mThemeListener);
        mProgressLayout.cleanUpObservers();
        ProgressKeeper.removeTaskCountListener(mProgressLayout);
        ProgressKeeper.removeTaskCountListener(mProgressServiceKeeper);
        ProgressKeeper.removeTaskCountListener(mDoubleLaunchPreventionListener);
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.BACK_PREFERENCE, mBackPreferenceListener);
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.SELECT_AUTH_METHOD, mSelectAuthMethod);
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.LAUNCH_GAME, mLaunchGameListener);

        getSupportFragmentManager().unregisterFragmentLifecycleCallbacks(mFragmentCallbackListener);
    }

    /** Custom implementation to feel more natural when a backstack isn't present */
    @Override
    public void onBackPressed() {
        MicrosoftLoginFragment fragment = (MicrosoftLoginFragment) getVisibleFragment(MicrosoftLoginFragment.TAG);
        if(fragment != null){
            if(fragment.canGoBack()){
                fragment.goBack();
                return;
            }
        }

        super.onBackPressed();
    }

    @SuppressWarnings("SameParameterValue")
    private Fragment getVisibleFragment(String tag){
        Fragment fragment = getSupportFragmentManager().findFragmentByTag(tag);
        if(fragment != null && fragment.isVisible()) {
            return fragment;
        }
        return null;
    }

    @SuppressWarnings("unused")
    private Fragment getVisibleFragment(int id){
        Fragment fragment = getSupportFragmentManager().findFragmentById(id);
        if(fragment != null && fragment.isVisible()) {
            return fragment;
        }
        return null;
    }

    public void askForPermission(int minApi, final String permission) {
        if(Build.VERSION.SDK_INT < minApi) return;
        mRequestPermissionLauncher.launch(permission);
    }
    public boolean checkForPermission(int minApi, final String permission) {
        return Build.VERSION.SDK_INT < minApi ||
                ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_DENIED;
    }
    public boolean checkForPermissionRationale(int minApi, final String permission) {
        return checkForPermission(minApi, permission) || ActivityCompat.shouldShowRequestPermissionRationale(this, permission);
    }

    private void checkNotificationPermission() {
        if(LauncherPreferences.PREF_SKIP_NOTIFICATION_PERMISSION_CHECK ||
            this.checkForPermission(33, Manifest.permission.POST_NOTIFICATIONS)) {
            return;
        }
        showNotificationPermissionReasoning();
    }

    // Call async
    private void checkPreviousInstalls(){
        final String[] packages = {"git.artdeell.mojo", "git.artdeell.mojo.debug", "git.artdeell.mojo.pub"};
        for(String s : packages){
            Intent i = getPackageManager().getLaunchIntentForPackage(s);
            if(i == null) continue;
            Tools.runOnUiThread(() -> {
              if (isFinishing() || isDestroyed()) return;
                new AlertDialog.Builder(this)
                        .setTitle(R.string.migration_progress_warning_title)
                        .setMessage(R.string.migration_notice)
                        .setPositiveButton(android.R.string.ok, (d, button) -> LauncherPreferences.DEFAULT_PREF.edit().putBoolean("migrationNotice", false).apply())
                        .setOnDismissListener(d -> LauncherPreferences.PREF_MIGRATION_NOTICE = false)
                        .show(); });
            break;
        }
    }

    private void showNotificationPermissionReasoning() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.notification_permission_dialog_title)
                .setMessage(R.string.notification_permission_dialog_text)
                .setPositiveButton(android.R.string.ok, (d, w) ->
                        askForPermission(33, Manifest.permission.POST_NOTIFICATIONS))
                .setNegativeButton(android.R.string.cancel, (d, w)-> handleNoNotificationPermission())
                .show();
    }

    private void handleNoNotificationPermission() {
        LauncherPreferences.PREF_SKIP_NOTIFICATION_PERMISSION_CHECK = true;
        LauncherPreferences.DEFAULT_PREF.edit()
                .putBoolean(LauncherPreferences.PREF_KEY_SKIP_NOTIFICATION_CHECK, true)
                .apply();
    }

    /** Stuff all the view boilerplate here */
    private void bindViews(){
        mFragmentView = findViewById(R.id.container_fragment);
        mSettingsButton = findViewById(R.id.setting_button);
        mProgressLayout = findViewById(R.id.progress_layout);
        CrazeAnimationUtils.attachTouchFeedbackRecursively(findViewById(android.R.id.content));
    }

    private static void attachTouchAnimation(View v) {
        CrazeAnimationUtils.attachTouchFeedback(v);
    }
}
