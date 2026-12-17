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
import net.kdt.pojavlaunch.utils.CrazeMotionHelper;
import net.kdt.pojavlaunch.utils.CrazeSmartAdjuster;

import java.io.File;

/** Interactive Themes editor (presets, colors, live preview, JSON import/export) + Smart Adjuster. */
public class LauncherPreferenceThemesFragment extends Fragment {
    private static final int[] QUICK_SWATCHES = new int[]{
            0xFF00E5A0, 0xFF22C55E, 0xFF38BDF8, 0xFF6366F1,
            0xFFA855F7, 0xFFF43F5E, 0xFFF59E0B, 0xFF2DD4BF,
            0xFF0B0E14, 0xFF000000, 0xFF0F172A, 0xFF121722,
            0xFF1E293B, 0xFF243044, 0xFFF1F5F9, 0xFF94A3B8
    };

    private CrazeTheme mTheme;
    private TextView mActiveName, mTitleText, mRadiusValue;
    private View mPreviewBg, mPreviewCard;
    private TextView mPreviewTitle, mPreviewSubtitle, mPreviewButton;
    private LinearLayout mPresetsRow, mColorRows;
    private SeekBar mRadiusSeekBar;
    private Switch mAnimationsSwitch;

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
        mPreviewCard = view.findViewById(R.id.themes_preview_card);
        mPreviewTitle = view.findViewById(R.id.themes_preview_title);
        mPreviewSubtitle = view.findViewById(R.id.themes_preview_subtitle);
        mPreviewButton = view.findViewById(R.id.themes_preview_button);
        mPresetsRow = view.findViewById(R.id.themes_presets_row);
        mColorRows = view.findViewById(R.id.themes_color_rows_container);
        mRadiusValue = view.findViewById(R.id.themes_radius_value);
        mRadiusSeekBar = view.findViewById(R.id.themes_radius_seekbar);
        mAnimationsSwitch = view.findViewById(R.id.themes_switch_animations);

        Button btnReset = view.findViewById(R.id.themes_btn_reset);
        Button btnImport = view.findViewById(R.id.themes_btn_import);
        Button btnExport = view.findViewById(R.id.themes_btn_export);

        CrazeMotionHelper.attachSpringPress(btnReset);
        CrazeMotionHelper.attachSpringPress(btnImport);
        CrazeMotionHelper.attachSpringPress(btnExport);

        btnReset.setOnClickListener(v -> {
            mTheme = CrazeThemeManager.resetToDefault(requireContext());
            refreshAll();
            Toast.makeText(requireContext(), "Reset to Craze Emerald", Toast.LENGTH_SHORT).show();
        });
        btnImport.setOnClickListener(v -> showImportDialog());
        btnExport.setOnClickListener(v -> showExportDialog());

        mRadiusSeekBar.setProgress(mTheme.cornerRadiusDp);
        mRadiusSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                mTheme = mTheme.copyWith(null, "Custom Theme",
                        null, null, null, null, null, null, null, progress, null);
                CrazeThemeManager.saveActiveTheme(requireContext(), mTheme);
                updatePreview();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        mAnimationsSwitch.setChecked(mTheme.animationsEnabled);
        mAnimationsSwitch.setOnCheckedChangeListener((btn, checked) -> {
            mTheme = mTheme.copyWith(null, mTheme.name,
                    null, null, null, null, null, null, null, null, checked);
            CrazeThemeManager.saveActiveTheme(requireContext(), mTheme);
        });

        setupSmartAdjuster(view);
        refreshAll();

        ViewGroup container = view.findViewById(R.id.themes_content_container);
        CrazeMotionHelper.animateStaggeredChildren(container);
    }

    private void setupSmartAdjuster(@NonNull View view) {
        TextView info = view.findViewById(R.id.smart_adjuster_device_info);
        Button btnAuto = view.findViewById(R.id.smart_adjuster_btn_auto);
        Button btnFps = view.findViewById(R.id.smart_adjuster_btn_fps);

        CrazeSmartAdjuster.DeviceSpecs specs = CrazeSmartAdjuster.detectDevice(requireContext());
        int recRam = CrazeSmartAdjuster.getRecommendedRamMb(requireContext());
        info.setText("Detected: " + specs.summary() + " • Rec. Heap: " + recRam + " MB");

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
        mActiveName.setText(mTheme.name);
        mRadiusSeekBar.setProgress(mTheme.cornerRadiusDp);
        mAnimationsSwitch.setChecked(mTheme.animationsEnabled);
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
        mTitleText.setTextColor(mTheme.accentColor);
        mActiveName.setTextColor(mTheme.textPrimaryColor);

        mPreviewBg.setBackground(CrazeThemeManager.createRoundedDrawable(
                mTheme.backgroundColor, mTheme.borderColor, dp(1), r));
        mPreviewCard.setBackground(CrazeThemeManager.createRoundedDrawable(
                mTheme.surfaceColor, mTheme.borderColor, dp(1), Math.max(0f, r - dp(2))));
        mPreviewTitle.setTextColor(mTheme.textPrimaryColor);
        mPreviewSubtitle.setTextColor(mTheme.textSecondaryColor);
        mPreviewButton.setBackground(CrazeThemeManager.createRoundedDrawable(
                mTheme.accentColor, mTheme.accentColor, 0, Math.max(0f, r - dp(4))));
        mPreviewButton.setTextColor(mTheme.accentTextColor);

        Fragment parent = getParentFragment();
        if (parent instanceof LauncherPreferenceFragment) {
            ((LauncherPreferenceFragment) parent).refreshAccentTheme();
        }
    }

    private void populatePresets() {
        mPresetsRow.removeAllViews();
        for (CrazeTheme preset : CrazeThemeManager.getBuiltInThemes()) {
            boolean selected = preset.id.equals(mTheme.id);
            LinearLayout card = new LinearLayout(requireContext());
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(12), dp(10), dp(12), dp(10));
            card.setBackground(CrazeThemeManager.createRoundedDrawable(
                    preset.surfaceColor,
                    selected ? preset.accentColor : preset.borderColor,
                    selected ? dp(2) : dp(1),
                    dp(12)
            ));

            LinearLayout dots = new LinearLayout(requireContext());
            dots.setOrientation(LinearLayout.HORIZONTAL);
            int[] dotColors = new int[]{preset.backgroundColor, preset.surfaceColor, preset.accentColor};
            for (int c : dotColors) {
                View dot = new View(requireContext());
                dot.setBackground(CrazeThemeManager.createRoundedDrawable(c, preset.borderColor, dp(1), dp(8)));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(16), dp(16));
                lp.setMarginEnd(dp(6));
                dots.addView(dot, lp);
            }

            TextView name = new TextView(requireContext());
            name.setText(preset.name);
            name.setTextColor(preset.textPrimaryColor);
            name.setTextSize(12.5f);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            name.setPadding(0, dp(8), 0, 0);

            card.addView(dots);
            card.addView(name);

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMarginEnd(dp(10));
            mPresetsRow.addView(card, params);

            CrazeMotionHelper.attachSpringPress(card);
            card.setOnClickListener(v -> {
                mTheme = preset;
                CrazeThemeManager.saveActiveTheme(requireContext(), mTheme);
                refreshAll();
                CrazeMotionHelper.animatePopIn(mPreviewCard, 0);
            });
        }
    }

    private void populateColorRows() {
        mColorRows.removeAllViews();
        addColorRow("Background Color", mTheme.backgroundColor, c ->
                mTheme.copyWith("custom", "Custom Theme", c, null, null, null, null, null, null, null, null));
        addColorRow("Card Surface Color", mTheme.surfaceColor, c ->
                mTheme.copyWith("custom", "Custom Theme", null, c, null, null, null, null, null, null, null));
        addColorRow("Buttons & Accent Color", mTheme.accentColor, c ->
                mTheme.copyWith("custom", "Custom Theme", null, null, c, CrazeTheme.contrastTextFor(c), null, null, null, null, null));
        addColorRow("Primary Text Color", mTheme.textPrimaryColor, c ->
                mTheme.copyWith("custom", "Custom Theme", null, null, null, null, c, null, null, null, null));
        addColorRow("Secondary Text Color", mTheme.textSecondaryColor, c ->
                mTheme.copyWith("custom", "Custom Theme", null, null, null, null, null, c, null, null, null));
        addColorRow("Border Color", mTheme.borderColor, c ->
                mTheme.copyWith("custom", "Custom Theme", null, null, null, null, null, null, c, null, null));
    }

    private interface ColorUpdater {
        CrazeTheme update(@ColorInt int color);
    }

    private void addColorRow(String label, @ColorInt int currentColor, ColorUpdater updater) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackground(CrazeThemeManager.createRoundedDrawable(
                mTheme.surfaceColor, mTheme.borderColor, dp(1), dp(10)));

        View swatch = new View(requireContext());
        swatch.setBackground(CrazeThemeManager.createRoundedDrawable(
                currentColor, Color.parseColor("#64748B"), dp(1), dp(8)));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(28), dp(28));
        sp.setMarginEnd(dp(12));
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

        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.bottomMargin = dp(8);
        mColorRows.addView(row, rp);

        CrazeMotionHelper.attachSpringPress(row);
        row.setOnClickListener(v -> showColorPickerDialog(label, currentColor, newColor -> {
            mTheme = updater.update(newColor);
            CrazeThemeManager.saveActiveTheme(requireContext(), mTheme);
            refreshAll();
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
        hexInput.setHint("#00E5A0");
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
                        color, Color.parseColor("#64748B"), dp(1), dp(8)));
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
                    listener.onSelected(parsed);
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
