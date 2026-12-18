package net.kdt.pojavlaunch.fragments;

import static net.kdt.pojavlaunch.Tools.openPath;
import static net.kdt.pojavlaunch.Tools.shareLog;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.PopupMenu;
import android.widget.Toast;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.kdt.mcgui.mcVersionSpinner;

import net.kdt.pojavlaunch.CustomControlsActivity;
import git.artdeell.mojo.R;

import net.kdt.pojavlaunch.LauncherActivity;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.contracts.OpenDocumentWithExtension;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.instances.Instances;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceFragment;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;
import net.kdt.pojavlaunch.utils.CrazeAnimationUtils;
import net.kdt.pojavlaunch.utils.FileUtils;

import java.io.File;
import java.util.Locale;

public class MainMenuFragment extends Fragment {
    public static final String TAG = "MainMenuFragment";

    /** Idle hero animations start after the entrance animation, so the first frames stay smooth. */
    private static final long HERO_LOOPS_DELAY_MS = 700L;

    private mcVersionSpinner mVersionSpinner;
    private CrazeAnimationUtils.Loops mHeroLoops;
    private boolean mMoreNavigationPending;

    private final ActivityResultLauncher<Object> mModInstallerLauncher =
            registerForActivityResult(new OpenDocumentWithExtension("jar"), (data)->{
                if(data != null) Tools.launchModInstaller(requireContext(), data);
            });

    public MainMenuFragment(){
        super(R.layout.fragment_launcher);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        View mCustomControlButton = view.findViewById(R.id.custom_control_button);
        View addAccountButton = view.findViewById(R.id.add_account_button);
        View moreButton = view.findViewById(R.id.nav_more);
        View mEditProfileButton = view.findViewById(R.id.edit_profile_button);
        View mPlayButton = view.findViewById(R.id.play_button);
        mVersionSpinner = view.findViewById(R.id.mc_version_spinner);

        // Sidebar Navigation
        View navHome = view.findViewById(R.id.nav_home);
        View navInstances = view.findViewById(R.id.nav_instances);
        View navMods = view.findViewById(R.id.nav_mods);
        View navPacks = view.findViewById(R.id.nav_packs);
        View navSettings = view.findViewById(R.id.nav_settings);

        if (navHome != null) {
            CrazeAnimationUtils.attachTouchFeedback(navHome);
            navHome.setOnClickListener(v -> {
                if (mVersionSpinner != null) mVersionSpinner.reloadProfiles();
            });
        }
        if (navInstances != null) {
            CrazeAnimationUtils.attachTouchFeedback(navInstances);
            navInstances.setOnClickListener(v -> safeSwapFragment(InstanceManagementFragment.class, InstanceManagementFragment.TAG, null));
        }
        if (navMods != null) {
            CrazeAnimationUtils.attachTouchFeedback(navMods);
            navMods.setOnClickListener(v -> openProjectBrowser("mod"));
        }
        if (navPacks != null) {
            CrazeAnimationUtils.attachTouchFeedback(navPacks);
            navPacks.setOnClickListener(v -> openProjectBrowser("modpack"));
        }
        if (navSettings != null) {
            CrazeAnimationUtils.attachTouchFeedback(navSettings);
            navSettings.setOnClickListener(v -> safeSwapFragment(LauncherPreferenceFragment.class, LauncherActivity.SETTING_FRAGMENT_TAG, null));
        }

        if (moreButton != null) {
            CrazeAnimationUtils.attachTouchFeedback(moreButton);
            moreButton.setOnClickListener(v -> {
                androidx.fragment.app.FragmentManager manager = getParentFragmentManager();
                if (mMoreNavigationPending || manager.isStateSaved()
                        || manager.findFragmentById(R.id.container_fragment) != this) return;
                mMoreNavigationPending = true;
                v.setEnabled(false);
                Tools.swapFragment(requireActivity(), MoreFragment.class, MoreFragment.TAG, null);
            });
        }
        if (addAccountButton != null) {
            CrazeAnimationUtils.attachTouchFeedback(addAccountButton);
            addAccountButton.setOnClickListener(v -> ExtraCore.setValue(ExtraConstants.SELECT_AUTH_METHOD, true));
        }

        // Keep the system panel truthful: show configured launcher values, not mock values.
        TextView ramValue = view.findViewById(R.id.system_ram_value);
        android.widget.ProgressBar ramBar = view.findViewById(R.id.system_ram_bar);
        int totalMemoryMb = Tools.getTotalDeviceMemory(requireContext());
        int allocatedMb = LauncherPreferences.PREF_RAM_ALLOCATION;
        if (ramValue != null) {
            ramValue.setText(String.format(Locale.getDefault(), "%.1f GB / %.1f GB",
                    allocatedMb / 1024f, totalMemoryMb / 1024f));
        }
        if (ramBar != null) {
            ramBar.setMax(Math.max(totalMemoryMb, 1));
            ramBar.setProgress(Math.min(allocatedMb, totalMemoryMb));
        }
        TextView javaValue = view.findViewById(R.id.system_java_value);
        if (javaValue != null) {
            String runtime = LauncherPreferences.PREF_DEFAULT_RUNTIME;
            javaValue.setText(runtime == null || runtime.trim().isEmpty() ? "Built-in" : runtime);
        }
        TextView rendererValue = view.findViewById(R.id.system_renderer_value);
        if (rendererValue != null) {
            rendererValue.setText(LauncherPreferences.PREF_RENDERER == null
                    ? "Default" : LauncherPreferences.PREF_RENDERER);
        }
        View systemCard = view.findViewById(R.id.system_settings_card);
        if (systemCard != null) {
            CrazeAnimationUtils.attachTouchFeedback(systemCard);
            systemCard.setOnClickListener(v -> safeSwapFragment(
                    LauncherPreferenceFragment.class, LauncherActivity.SETTING_FRAGMENT_TAG, null));
        }

        if (mPlayButton != null) {
            CrazeAnimationUtils.attachTouchFeedback(mPlayButton);
            mPlayButton.setOnClickListener(v -> ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true));
        }

        if (mEditProfileButton != null) {
            CrazeAnimationUtils.attachTouchFeedback(mEditProfileButton);
            mEditProfileButton.setOnClickListener(v -> {
                if (mVersionSpinner != null) {
                    mVersionSpinner.openProfileEditor(requireActivity());
                }
            });
        }

        if (mCustomControlButton != null) {
            CrazeAnimationUtils.attachTouchFeedback(mCustomControlButton);
            mCustomControlButton.setOnClickListener(v -> startActivity(new Intent(requireContext(), CustomControlsActivity.class)));
        }

        View mCardNewInstance = view.findViewById(R.id.card_new_instance);
        View mCardModsDirect = view.findViewById(R.id.card_mods);
        View mCardModpacksDirect = view.findViewById(R.id.card_modpacks);

        if (mCardNewInstance != null) {
            CrazeAnimationUtils.attachTouchFeedback(mCardNewInstance);
            mCardNewInstance.setOnClickListener(v -> safeSwapFragment(ProfileTypeSelectFragment.class, ProfileTypeSelectFragment.TAG, null));
        }

        if (mCardModsDirect != null) {
            CrazeAnimationUtils.attachTouchFeedback(mCardModsDirect);
            mCardModsDirect.setOnClickListener(v -> openProjectBrowser("mod"));
        }

        if (mCardModpacksDirect != null) {
            CrazeAnimationUtils.attachTouchFeedback(mCardModpacksDirect);
            mCardModpacksDirect.setOnClickListener(v -> openProjectBrowser("modpack"));
        }

        CrazeAnimationUtils.attachTouchFeedbackRecursively(view);
        CrazeAnimationUtils.playLauncherIntro(view);
        // Start the endless hero animations only once the entrance has finished.
        view.postDelayed(() -> {
            if (!isAdded() || getView() != view || mHeroLoops != null) return;
            mHeroLoops = CrazeAnimationUtils.startHeroLoops(view);
        }, HERO_LOOPS_DELAY_MS);
    }

    private void safeSwapFragment(Class<? extends androidx.fragment.app.Fragment> fragmentClass, String tag, Bundle args) {
        if (!isAdded()) return;
        androidx.fragment.app.FragmentManager manager = getParentFragmentManager();
        if (manager.isStateSaved() || manager.findFragmentById(R.id.container_fragment) != this) return;
        Tools.swapFragment(requireActivity(), fragmentClass, tag, args);
    }

    private void showMoreMenu(View anchor) {
        PopupMenu popup = new PopupMenu(requireContext(), anchor);
        popup.getMenu().add(0, 1, 0, R.string.ch_more_downloads);
        popup.getMenu().add(0, 2, 1, R.string.ch_more_resource_packs);
        popup.getMenu().add(0, 3, 2, R.string.ch_more_shader_packs);
        popup.getMenu().add(1, 4, 3, R.string.ch_more_logs);
        popup.getMenu().add(1, 5, 4, R.string.ch_more_files);
        popup.getMenu().add(1, 6, 5, R.string.ch_more_install_jar);
        popup.getMenu().add(2, 7, 6, R.string.ch_more_news);
        popup.getMenu().add(2, 8, 7, R.string.ch_discord);
        popup.getMenu().add(2, 9, 8, R.string.ch_github);
        popup.getMenu().add(2, 10, 9, R.string.ch_about_title);
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1:
                    showDownloadsMenu();
                    return true;
                case 2:
                    openProjectBrowser("resourcepack");
                    return true;
                case 3:
                    openProjectBrowser("shader");
                    return true;
                case 4:
                    shareLog(requireContext());
                    return true;
                case 5:
                    openGameDirectory(requireContext());
                    return true;
                case 6:
                    runInstallerWithConfirmation();
                    return true;
                case 7:
                    Tools.openURL(requireActivity(), Tools.URL_HOME);
                    return true;
                case 8:
                    Tools.openURL(requireActivity(), getString(R.string.social_media_invite));
                    return true;
                case 9:
                    Tools.openURL(requireActivity(), "https://github.com/CrazeStudio/CrazeLauncher");
                    return true;
                case 10:
                    new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                            .setTitle(R.string.ch_about_title)
                            .setMessage(R.string.ch_about_message)
                            .setPositiveButton(R.string.ch_github, (dialog, which) -> Tools.openURL(requireActivity(), "https://github.com/CrazeStudio/CrazeLauncher"))
                            .setNegativeButton(android.R.string.ok, null)
                            .show();
                    return true;
                default:
                    return false;
            }
        });
        popup.show();
    }

    private void openProjectBrowser(String projectType) {
        Bundle args = new Bundle();
        args.putString(SearchModFragment.ARG_PROJECT_TYPE, projectType);
        args.putBoolean(SearchModFragment.ARG_IS_MODPACK, "modpack".equals(projectType));
        safeSwapFragment(SearchModFragment.class, SearchModFragment.TAG, args);
    }

    private void showDownloadsMenu() {
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_download_manager, null);
        androidx.appcompat.app.AlertDialog dialog = new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setView(dialogView)
                .create();
        dialog.setOnShowListener(ignored -> {
            View versions = dialogView.findViewById(R.id.option_download_versions);
            View mods = dialogView.findViewById(R.id.option_browse_mods);
            View editor = dialogView.findViewById(R.id.option_instance_editor);
            if (versions != null) versions.setOnClickListener(v -> {
                dialog.dismiss();
                Tools.swapFragment(requireActivity(), ProfileTypeSelectFragment.class, ProfileTypeSelectFragment.TAG, null);
            });
            if (mods != null) mods.setOnClickListener(v -> {
                dialog.dismiss();
                openProjectBrowser("mod");
            });
            if (editor != null) editor.setOnClickListener(v -> {
                dialog.dismiss();
                Tools.swapFragment(requireActivity(), InstanceEditorFragment.class, InstanceEditorFragment.TAG, null);
            });
        });
        dialog.show();
    }

    private void openGameDirectory(Context context) {
        Instance instance = Instances.loadSelectedInstance();
        if(instance == null) {
            Toast.makeText(context, R.string.no_instance, Toast.LENGTH_LONG).show();
            return;
        }
        File gameDirectory = instance.getGameDirectory();
        if(FileUtils.ensureDirectorySilently(gameDirectory)) {
            openPath(context, gameDirectory, false);
        }else {
            Toast.makeText(context, R.string.gamedir_open_failed, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        mMoreNavigationPending = false;
        View moreButton = getView() == null ? null : getView().findViewById(R.id.nav_more);
        if (moreButton != null) moreButton.setEnabled(true);
        ExtraCore.setValue(ExtraConstants.REFRESH_ACCOUNT_SPINNER, true);
        if (mHeroLoops != null) mHeroLoops.resume();
    }

    @Override
    public void onPause() {
        super.onPause();
        if (mHeroLoops != null) mHeroLoops.pause();
    }

    @Override
    public void onDestroyView() {
        if (mHeroLoops != null) {
            mHeroLoops.cancel();
            mHeroLoops = null;
        }
        mVersionSpinner = null;
        super.onDestroyView();
    }

    private void runInstallerWithConfirmation() {
        if (ProgressKeeper.getTaskCount() == 0) {
            mModInstallerLauncher.launch(null);
        } else Toast.makeText(requireContext(), R.string.tasks_ongoing, Toast.LENGTH_LONG).show();
    }
}
