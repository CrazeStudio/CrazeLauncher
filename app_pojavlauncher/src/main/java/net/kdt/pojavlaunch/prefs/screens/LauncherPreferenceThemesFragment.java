package net.kdt.pojavlaunch.prefs.screens;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import git.artdeell.mojo.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.theme.CrazeTheme;
import net.kdt.pojavlaunch.theme.CrazeThemeManager;
import net.kdt.pojavlaunch.theme.CrazeThemeViews;
import net.kdt.pojavlaunch.utils.CrazeMotionHelper;
import net.kdt.pojavlaunch.utils.CrazeSmartAdjuster;

import java.io.File;

/**
 * Themes editor: presets, colours, live preview, JSON import/export, plus the Smart Adjuster.
 * Every change is saved immediately and repainted across the whole launcher by
 * {@link CrazeThemeManager}'s listeners. The layout is deliberately flat (no card-in-card).
 */
public class LauncherPreferenceThemesFragment extends Fragment {
    private static final int[] QUICK_SWATCHES = new int[]{
            0xFF9AA5FF, 0xFF00E5A0, 0xFF22C55E, 0xFF38BDF8,
            0xFF6366F1, 0xFFA855F7, 0xFFF43F5E, 0xFFF59E0B,
            0xFF1B1D26, 0xFF0B0E14, 0xFF000000, 0xFF0F172A,
            0xFF252836, 0xFF1E293B, 0xFFF1F5F9, 0xFF94A3B8
    };

    private CrazeTheme mTheme;
    private TextView mActiveName, mTitleText, mRadiusValue;
    private View mPreviewBg;
    private TextView mPreviewTitle, mPreviewSubtitle, mPreviewButton;
    private LinearLayout mPresetsRow, mColorRows;
    private SeekBar mRadiusSeekBar;
    private Switch mAnimationsSwitch;
    private boolean mBinding;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_themes, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Context context = requireContext();
        mTheme = CrazeThemeManager.getActiveTheme(context);

        mTitleText = view.findViewById(R.id.themes_title_text);
        mActiveName = view.findViewById(R.id.themes_active_name);
        mPreviewBg = view.findViewById(R.id.themes_preview_bg);
        mPreviewTitle = view.findViewById(R.id.themes_preview_title);
        mPreviewSubtitle = view.findViewById(R.id.themes_preview_subtitle);
        mPreviewButton = view.findViewById(R.id.themes_preview_button);
        mPresetsRow = view.findViewById(R.id.themes_presets_row);
        mColorRows = view.findViewById(R.id.themes_color_rows_container);
        mRadiusValue = view.findViewById(R.id.themes_radius_value);
        mRadiusSeekBar = view.findViewById(R.id.themes_radius_seekbar);
        mAnimationsSwitch = view.findViewById(R.id.themes_switch_animations);

        // These are coloured straight from the theme, so the global applier must not touch them.
        CrazeThemeViews.skip(mPreviewBg);
        CrazeThemeViews.skip(mPresetsRow);
        CrazeThemeViews.skip(mColorRows);

        Button btnReset = view.findViewById(R.id.themes_btn_reset);
        Button btnImport = view.findViewById(R.id.themes_btn_import);
        Button btnExport = view.findViewById(R.id.themes_btn_export);

        CrazeMotionHelper.attachSpringPress(btnReset);
        CrazeMotionHelper.attachSpringPress(btnImport);
        CrazeMotionHelper.attachSpringPress(btnExport);

        btnReset.setOnClickListener(v -> {
            mTheme = CrazeThemeManager.resetToDefault(requireContext());
            refreshAll();
            Toast.makeText(requireContext(), "Reset to " + mTheme.name, Toast.LENGTH_SHORT).show();
        });
        btnImport.setOnClickListener(v -> showImportDialog());
        btnExport.setOnClickListener(v -> showExportDialog());

        mRadiusSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser || mBinding) return;
                mTheme = mTheme.copyWith("custom", "Custom Theme",
                        null, null, null, null, null, null, null, progress, null);
                mRadiusValue.setText(progress + "dp");
                mActiveName.setText(mTheme.name);
                updatePreview();
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                // Save once on release, not on every tick: saving repaints the entire app.
                CrazeThemeManager.saveActiveTheme(requireContext(), mTheme);
                populatePresets();
            }
        });

        mAnimationsSwitch.setOnCheckedChangeListener((btn, checked) -> {
            if (mBinding) return;
            mTheme = mTheme.copyWith(null, mTheme.name,
                    null, null, null, null, null, null, null, null, checked);
            CrazeThemeManager.saveActiveTheme(requireContext(), mTheme);
        });

        setupSmartAdjuster(view);
        refreshAll();
    }

    private void setupSmartAdjuster(@NonNull View view) {
        TextView info = view.findViewById(R.id.smart_adjuster_device_info);
        Button btnAuto = view.findViewById(R.id.smart_adjuster_btn_auto);
        Button btnFps = view.findViewById(R.id.smart_adjuster_btn_fps);

        CrazeSmartAdjuster.DeviceSpecs specs = CrazeSmartAdjuster.detectDevice(requireContext());
        int recRam = CrazeSmartAdjuster.getRecommendedRamMb(requireContext());
        info.setText("Detected: " + specs.summary() + " \u2022 Rec. heap: " + recRam + " MB");

        CrazeMotionHelper.attachSpringPress(btnAuto);
        CrazeMotionHelper.attachSpringPress(btnFps);

        btnAuto.setOnClickListener(v -> applySmartProfile(CrazeSmartAdjuster.Profile.AUTO, "Auto-Tune"));
        btnFps.setOnClickListener(v -> applySmartProfile(CrazeSmartAdjuster.Profile.PERFORMANCE, "Max FPS"));
    }

    private void applySmartProfile(CrazeSmartAdjuster.Profile profile, String label) {
        File gameDir = new File(Tools.DIR_GAME_NEW);
        boolean ok = CrazeSmartAdjuster.applyOptimalOptions(requireContext(), gameDir, profile);
        String msg = ok
                ? "Applied " + label + " settings to options.txt!"
                : "Could not write options.txt";
        Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show();
    }

    private void refreshAll() {
        mBinding = true;
        mActiveName.setText(mTheme.name);
        mRadiusSeekBar.setProgress(mTheme.cornerRadiusDp);
        mAnimationsSwitch.setChecked(mTheme.animationsEnabled);
        mBinding = false;
        updatePreview();
        populatePresets();
        populateColorRows();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void updatePreview() {
        float r = mTheme.cornerRadiusDp * getResources().getDisplayMetrics().density;
        mRadiusValue.setText(mTheme.cornerRadiusDp + "dp");

        // One surface only: the preview is a single rounded panel in the theme's surface colour.
        mPreviewBg.setBackground(CrazeThemeManager.createRoundedDrawable(
                mTheme.surfaceColor, mTheme.borderColor, dp(1), r));
        mPreviewTitle.setTextColor(mTheme.textPrimaryColor);
        mPreviewSubtitle.setTextColor(mTheme.textSecondaryColor);
        mPreviewButton.setBackground(CrazeThemeManager.createRoundedDrawable(
                mTheme.accentColor, mTheme.accentColor, 0, Math.max(0f, r - dp(2))));
        mPreviewButton.setTextColor(mTheme.accentTextColor);

        Fragment parent = getParentFragment();
        if (parent instanceof LauncherPreferenceFragment) {
            ((LauncherPreferenceFragment) parent).refreshAccentTheme();
        }
    }

    private void saveAndRefresh() {
        CrazeThemeManager.saveActiveTheme(requireContext(), mTheme);
        refreshAll();
    }

    /** Presets are plain colour swatches with a name: no boxes around them. */
    private void populatePresets() {
        mPresetsRow.removeAllViews();
        for (CrazeTheme preset : CrazeThemeManager.getBuiltInThemes()) {
            boolean selected = preset.id.equals(mTheme.id);

            LinearLayout item = new LinearLayout(requireContext());
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setPadding(dp(4), dp(4), dp(4), dp(4));

            // Swatch: preset background with an accent dot in the middle.
            LinearLayout swatch = new LinearLayout(requireContext());
            swatch.setGravity(Gravity.CENTER);
            swatch.setBackground(CrazeThemeManager.createRoundedDrawable(
                    preset.backgroundColor,
                    selected ? mTheme.accentColor : preset.borderColor,
                    selected ? dp(3) : dp(1),
                    dp(26)));
            View dot = new View(requireContext());
            dot.setBackground(CrazeThemeManager.createRoundedDrawable(
                    preset.accentColor, preset.accentColor, 0, dp(10)));
            swatch.addView(dot, new LinearLayout.LayoutParams(dp(20), dp(20)));
            item.addView(swatch, new LinearLayout.LayoutParams(dp(52), dp(52)));

            TextView name = new TextView(requireContext());
            name.setText(preset.name);
            name.setTextColor(selected ? mTheme.accentColor : mTheme.textSecondaryColor);
            name.setTextSize(11.5f);
            name.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            name.setGravity(Gravity.CENTER);
            name.setMaxLines(2);
            name.setPadding(0, dp(6), 0, 0);
            item.addView(name, new LinearLayout.LayoutParams(dp(68), ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMarginEnd(dp(6));
            mPresetsRow.addView(item, params);

            CrazeMotionHelper.attachSpringPress(item);
            item.setOnClickListener(v -> {
                mTheme = preset;
                saveAndRefresh();
                CrazeMotionHelper.animatePopIn(mPreviewBg, 0);
            });
        }
    }

    /** Colour settings as one flat list separated by hairlines. */
    private void populateColorRows() {
        mColorRows.removeAllViews();
        addColorRow("Background", mTheme.backgroundColor, c ->
                mTheme.copyWith("custom", "Custom Theme", c, null, null, null, null, null, null, null, null));
        addColorRow("Surface", mTheme.surfaceColor, c ->
                mTheme.copyWith("custom", "Custom Theme", null, c, null, null, null, null, null, null, null));
        addColorRow("Accent", mTheme.accentColor, c ->
                mTheme.copyWith("custom", "Custom Theme", null, null, c, CrazeTheme.contrastTextFor(c), null, null, null, null, null));
        addColorRow("Primary text", mTheme.textPrimaryColor, c ->
                mTheme.copyWith("custom", "Custom Theme", null, null, null, null, c, null, null, null, null));
        addColorRow("Secondary text", mTheme.textSecondaryColor, c ->
                mTheme.copyWith("custom", "Custom Theme", null, null, null, null, null, c, null, null, null));
        addColorRow("Border", mTheme.borderColor, c ->
                mTheme.copyWith("custom", "Custom Theme", null, null, null, null, null, null, c, null, null));
    }

    private interface ColorUpdater {
        CrazeTheme update(@ColorInt int color);
    }

    private void addColorRow(String label, @ColorInt int currentColor, ColorUpdater updater) {
        if (mColorRows.getChildCount() > 0) {
            View divider = new View(requireContext());
            divider.setBackgroundColor(mTheme.borderColor);
            mColorRows.addView(divider, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1) / 2)));
        }

        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(12));
        row.setMinimumHeight(dp(48));

        View swatch = new View(requireContext());
        swatch.setBackground(CrazeThemeManager.createRoundedDrawable(
                currentColor, Color.parseColor("#64748B"), dp(1), dp(14)));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(28), dp(28));
        sp.setMarginEnd(dp(14));
        row.addView(swatch, sp);

        TextView title = new TextView(requireContext());
        title.setText(label);
        title.setTextColor(mTheme.textPrimaryColor);
        title.setTextSize(14.5f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView hex = new TextView(requireContext());
        hex.setText(CrazeTheme.toHex(currentColor));
        hex.setTextColor(mTheme.textSecondaryColor);
        hex.setTextSize(13f);
        hex.setTypeface(Typeface.MONOSPACE);
        row.addView(hex);

        mColorRows.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        CrazeMotionHelper.attachSpringPress(row);
        row.setOnClickListener(v -> showColorPickerDialog(label, currentColor, newColor -> {
            mTheme = updater.update(newColor);
            saveAndRefresh();
        }));
    }

    private interface OnColorSelected {
        void onSelected(@ColorInt int color);
    }

    private void showColorPickerDialog(String title, @ColorInt int initial, OnColorSelected listener) {
        LinearLayout layout = new LinearLayout(requireContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(18), dp(14), dp(18), dp(8));

        EditText hexInput = new EditText(requireContext());
        hexInput.setHint("#9AA5FF");
        hexInput.setText(CrazeTheme.toHex(initial));
        hexInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        layout.addView(hexInput);

        LinearLayout grid = new LinearLayout(requireContext());
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(0, dp(12), 0, 0);
        for (int r = 0; r < 2; r++) {
            LinearLayout strip = new LinearLayout(requireContext());
            strip.setOrientation(LinearLayout.HORIZONTAL);
            strip.setGravity(Gravity.CENTER);
            for (int c = 0; c < 8; c++) {
                int idx = r * 8 + c;
                if (idx >= QUICK_SWATCHES.length) break;
                int color = QUICK_SWATCHES[idx];
                View chip = new View(requireContext());
                chip.setBackground(CrazeThemeManager.createRoundedDrawable(
                        color, Color.parseColor("#64748B"), dp(1), dp(14)));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(28), dp(28));
                lp.setMargins(dp(4), dp(4), dp(4), dp(4));
                chip.setOnClickListener(v -> hexInput.setText(CrazeTheme.toHex(color)));
                strip.addView(chip, lp);
            }
            grid.addView(strip);
        }
        layout.addView(grid);

        new AlertDialog.Builder(requireContext())
                .setTitle(title)
                .setView(layout)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Apply", (d, w) -> {
                    int parsed = CrazeTheme.parseHexOrDefault(hexInput.getText().toString(), initial);
                    listener.onSelected(parsed | 0xFF000000);
                })
                .show();
    }

    private void showExportDialog() {
        String json = CrazeThemeManager.exportThemeJson(mTheme);
        new AlertDialog.Builder(requireContext())
                .setTitle("Export Theme JSON")
                .setMessage(json)
                .setNeutralButton("Share", (d, w) -> {
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("text/plain");
                    send.putExtra(Intent.EXTRA_SUBJECT, "CrazeLauncher Theme: " + mTheme.name);
                    send.putExtra(Intent.EXTRA_TEXT, json);
                    startActivity(Intent.createChooser(send, "Share Theme"));
                })
                .setPositiveButton("Copy", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) requireContext()
                            .getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("CrazeLauncher Theme", json));
                        Toast.makeText(requireContext(), "Theme JSON copied!", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void showImportDialog() {
        EditText input = new EditText(requireContext());
        input.setHint("Paste CrazeLauncher theme JSON here...");
        input.setMinLines(6);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setPadding(dp(16), dp(12), dp(16), dp(12));

        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle("Import Theme JSON")
                .setView(input)
                .setNeutralButton("Paste", null)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Import", (d, w) -> {
                    CrazeTheme imported = CrazeThemeManager.importThemeJson(
                            requireContext(), input.getText().toString());
                    if (imported != null) {
                        mTheme = imported;
                        refreshAll();
                        Toast.makeText(requireContext(), "Imported: " + imported.name, Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(requireContext(), "Invalid theme JSON", Toast.LENGTH_LONG).show();
                    }
                })
                .create();
        dialog.show();

        Button pasteBtn = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (pasteBtn != null) {
            pasteBtn.setOnClickListener(v -> {
                ClipboardManager cm = (ClipboardManager) requireContext()
                        .getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                        && cm.getPrimaryClip().getItemCount() > 0) {
                    CharSequence text = cm.getPrimaryClip().getItemAt(0).getText();
                    if (text != null) {
                        input.setText(text);
                    }
                }
            });
        }
    }
}
