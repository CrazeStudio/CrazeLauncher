package net.kdt.pojavlaunch.prefs.screens;

import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import git.artdeell.mojo.R;
import net.kdt.pojavlaunch.theme.CrazeTheme;
import net.kdt.pojavlaunch.theme.CrazeThemeManager;
import net.kdt.pojavlaunch.theme.CrazeThemeViews;
import net.kdt.pojavlaunch.utils.CrazeAnimationUtils;
import net.kdt.pojavlaunch.utils.CrazeMotionHelper;

/**
 * Root Settings Fragment for CrazeLauncher.
 * Master-detail dual pane layout in landscape and clean merged layout in portrait,
 * including the dedicated Themes & Smart Adjuster tab.
 */
public class LauncherPreferenceFragment extends Fragment {

    private int mSelectedCategory = 0;

    private View[] mCategoryContainers;
    private ImageView[] mCategoryIcons;
    private TextView[] mCategoryTexts;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        if (savedInstanceState != null) {
            mSelectedCategory = savedInstanceState.getInt("selected_category", 0);
        }

        boolean isLandscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (isLandscape) {
            setupLandscapeDeck(view);
        } else {
            setupPortraitContainer();
        }

        CrazeAnimationUtils.animateEntrance(view, 0);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("selected_category", mSelectedCategory);
    }

    private void setupPortraitContainer() {
        if (getChildFragmentManager().findFragmentById(R.id.settings_content_frame) == null) {
            getChildFragmentManager().beginTransaction()
                    .replace(R.id.settings_content_frame, new LauncherPreferenceMainFragment())
                    .commit();
        }
    }

    private void setupLandscapeDeck(@NonNull View root) {
        mCategoryContainers = new View[]{
                root.findViewById(R.id.category_video),
                root.findViewById(R.id.category_controls),
                root.findViewById(R.id.category_java),
                root.findViewById(R.id.category_misc),
                root.findViewById(R.id.category_experimental),
                root.findViewById(R.id.category_themes)
        };

        mCategoryIcons = new ImageView[]{
                root.findViewById(R.id.icon_video),
                root.findViewById(R.id.icon_controls),
                root.findViewById(R.id.icon_java),
                root.findViewById(R.id.icon_misc),
                root.findViewById(R.id.icon_experimental),
                root.findViewById(R.id.icon_themes)
        };

        mCategoryTexts = new TextView[]{
                root.findViewById(R.id.text_video),
                root.findViewById(R.id.text_controls),
                root.findViewById(R.id.text_java),
                root.findViewById(R.id.text_misc),
                root.findViewById(R.id.text_experimental),
                root.findViewById(R.id.text_themes)
        };

        for (int i = 0; i < mCategoryContainers.length; i++) {
            final int index = i;
            if (mCategoryContainers[i] != null) {
                CrazeMotionHelper.attachSpringPress(mCategoryContainers[i]);
                mCategoryContainers[i].setOnClickListener(v -> selectCategory(index));
            }
        }

        ViewGroup categoriesContainer = root.findViewById(R.id.categories_container);
        if (categoriesContainer != null) {
            CrazeAnimationUtils.animateStaggeredChildren(categoriesContainer);
        }

        selectCategory(mSelectedCategory);
    }

    public void selectCategory(int index) {
        if (index < 0 || index >= 6) return;
        mSelectedCategory = index;

        updateCategoryStyles();

        Fragment targetFragment;
        switch (index) {
            case 0:
                targetFragment = new LauncherPreferenceVideoFragment();
                break;
            case 1:
                targetFragment = new LauncherPreferenceControlFragment();
                break;
            case 2:
                targetFragment = new LauncherPreferenceJavaFragment();
                break;
            case 3:
                targetFragment = new LauncherPreferenceMiscellaneousFragment();
                break;
            case 4:
                targetFragment = new LauncherPreferenceExperimentalFragment();
                break;
            case 5:
                targetFragment = new LauncherPreferenceThemesFragment();
                break;
            default:
                targetFragment = new LauncherPreferenceVideoFragment();
                break;
        }

        getChildFragmentManager().beginTransaction()
                .replace(R.id.settings_content_frame, targetFragment)
                .commit();
    }

    public void refreshAccentTheme() {
        updateCategoryStyles();
    }

    private void updateCategoryStyles() {
        if (mCategoryContainers == null || !isAdded()) return;

        CrazeTheme activeTheme = CrazeThemeManager.getActiveTheme(requireContext());
        int activeColor = activeTheme.accentColor;
        // Muted text = secondary text colour at ~70% so it follows the theme.
        int inactiveTextColor = (activeTheme.textSecondaryColor & 0xFFFFFF) | 0xB3000000;

        for (int i = 0; i < mCategoryContainers.length; i++) {
            boolean isSelected = (i == mSelectedCategory);

            if (mCategoryContainers[i] != null) {
                mCategoryContainers[i].setBackgroundResource(
                        isSelected ? R.drawable.bg_settings_category_active : R.drawable.bg_settings_category_inactive
                );
                // A stock drawable was just swapped in, so it needs the theme applied again.
                CrazeThemeViews.reapply(mCategoryContainers[i]);
            }

            if (mCategoryIcons != null && mCategoryIcons[i] != null) {
                mCategoryIcons[i].setImageTintList(ColorStateList.valueOf(isSelected ? activeColor : inactiveTextColor));
            }

            if (mCategoryTexts != null && mCategoryTexts[i] != null) {
                mCategoryTexts[i].setTextColor(isSelected ? activeColor : inactiveTextColor);
            }
        }
    }
}
