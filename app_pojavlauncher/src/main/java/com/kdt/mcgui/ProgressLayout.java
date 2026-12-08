package com.kdt.mcgui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import git.artdeell.mojo.R;

import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.fragments.ProfileTypeSelectFragment;
import net.kdt.pojavlaunch.fragments.SearchModFragment;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;
import net.kdt.pojavlaunch.progresskeeper.ProgressListener;
import net.kdt.pojavlaunch.progresskeeper.TaskCountListener;

import java.util.ArrayList;

/** Floating download button with a panel that lists every task. */
public class ProgressLayout extends FrameLayout implements TaskCountListener {
    public static final String UNPACK_RUNTIME = "unpack_runtime";
    public static final String DOWNLOAD_GAME = "download_minecraft";
    public static final String DOWNLOAD_VERSION_LIST = "download_verlist";
    public static final String AUTHENTICATE = "authenticate";
    public static final String INSTALL_MODPACK = "install_modpack";
    public static final String EXTRACT_COMPONENTS = "extract_components";
    public static final String EXTRACT_SINGLE_FILES = "extract_single_files";
    public static final String INSTANCE_INSTALL = "instance_install";
    public static final String DATA_MIGRATION = "data_migration";

    private static final int ACCENT = 0xFF22C55E;

    private final ArrayList<Row> mRows = new ArrayList<>();
    private View mScrim;
    private ScrollView mPanel;
    private LinearLayout mList;
    private TextView mButton, mEmpty;

    public ProgressLayout(@NonNull Context context) { super(context); init(); }
    public ProgressLayout(@NonNull Context context, @Nullable AttributeSet attrs) { super(context, attrs); init(); }
    public ProgressLayout(@NonNull Context context, @Nullable AttributeSet attrs, int style) { super(context, attrs, style); init(); }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private TextView text(String value, int size, int color) {
        TextView t = new TextView(getContext());
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private void init() {
        int surface = ContextCompat.getColor(getContext(), R.color.background_app);
        int primary = ContextCompat.getColor(getContext(), R.color.primary_text);

        mScrim = new View(getContext());
        mScrim.setBackgroundColor(0x66000000);
        mScrim.setOnClickListener(v -> setOpen(false));
        addView(mScrim, new LayoutParams(-1, -1));

        LinearLayout content = new LinearLayout(getContext());
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(16));

        LinearLayout header = new LinearLayout(getContext());
        TextView title = text("Downloads", 18, primary);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView clear = text("Clear finished", 12, ACCENT);
        clear.setPadding(dp(8), dp(6), 0, dp(6));
        clear.setOnClickListener(v -> clearFinished());
        header.addView(clear);
        content.addView(header);

        mList = new LinearLayout(getContext());
        mList.setOrientation(LinearLayout.VERTICAL);
        content.addView(mList);

        mEmpty = text("Nothing downloading right now", 13, primary);
        mEmpty.setAlpha(0.6f);
        mEmpty.setGravity(Gravity.CENTER);
        mEmpty.setPadding(0, dp(20), 0, dp(20));
        content.addView(mEmpty);

        LinearLayout chips = new LinearLayout(getContext());
        addChip(chips, "+ Version", null);
        addChip(chips, "Mods", "mod");
        addChip(chips, "Modpacks", "modpack");
        addChip(chips, "Resource packs", "resourcepack");
        addChip(chips, "Shaders", "shader");
        HorizontalScrollView chipScroll = new HorizontalScrollView(getContext());
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setPadding(0, dp(12), 0, 0);
        chipScroll.addView(chips);
        content.addView(chipScroll);

        mPanel = new ScrollView(getContext());
        GradientDrawable card = shape(surface, 20);
        card.setStroke(dp(1), 0x5522C55E);
        mPanel.setBackground(card);
        mPanel.setClickable(true);
        mPanel.setElevation(dp(12));
        mPanel.addView(content);
        int width = Math.min(dp(340), getResources().getDisplayMetrics().widthPixels - dp(24));
        LayoutParams panelParams = new LayoutParams(width, -2, Gravity.BOTTOM | Gravity.END);
        panelParams.setMargins(dp(12), dp(12), dp(12), dp(72));
        addView(mPanel, panelParams);

        mButton = text("↓", 20, 0xFFFFFFFF);
        mButton.setTypeface(Typeface.DEFAULT_BOLD);
        mButton.setGravity(Gravity.CENTER);
        mButton.setBackground(shape(ACCENT, 26));
        mButton.setElevation(dp(14));
        mButton.setContentDescription("Downloads");
        mButton.setOnClickListener(v -> setOpen(mPanel.getVisibility() != VISIBLE));
        LayoutParams buttonParams = new LayoutParams(dp(52), dp(52), Gravity.BOTTOM | Gravity.END);
        buttonParams.setMargins(0, 0, dp(12), dp(12));
        addView(mButton, buttonParams);

        setOpen(false);
    }

    private void addChip(LinearLayout parent, String label, String type) {
        TextView chip = text(label, 12, ContextCompat.getColor(getContext(), R.color.primary_text));
        chip.setBackground(shape(0x2222C55E, 14));
        chip.setPadding(dp(12), dp(8), dp(12), dp(8));
        chip.setOnClickListener(v -> open(type));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.setMarginEnd(dp(8));
        parent.addView(chip, p);
    }

    private void open(String type) {
        if (!(getContext() instanceof FragmentActivity)) return;
        FragmentActivity activity = (FragmentActivity) getContext();
        if (activity.getSupportFragmentManager().isStateSaved()) return;
        setOpen(false);
        if (type == null) {
            Tools.swapFragment(activity, ProfileTypeSelectFragment.class, ProfileTypeSelectFragment.TAG, null);
            return;
        }
        Bundle args = new Bundle();
        args.putString(SearchModFragment.ARG_PROJECT_TYPE, type);
        args.putBoolean(SearchModFragment.ARG_IS_MODPACK, "modpack".equals(type));
        Tools.swapFragment(activity, SearchModFragment.class, SearchModFragment.TAG, args);
    }

    private void setOpen(boolean open) {
        mScrim.setVisibility(open ? VISIBLE : GONE);
        mPanel.setVisibility(open ? VISIBLE : GONE);
        if (open) {
            mPanel.setAlpha(0f);
            mPanel.setTranslationY(dp(24));
            mPanel.animate().alpha(1f).translationY(0).setDuration(180).start();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        // Cover the whole screen as an overlay instead of reserving a bottom strip.
        ViewGroup.LayoutParams params = getLayoutParams();
        if (params instanceof ConstraintLayout.LayoutParams) {
            params.height = 0;
            ((ConstraintLayout.LayoutParams) params).topToTop = ConstraintLayout.LayoutParams.PARENT_ID;
            setLayoutParams(params);
            View container = ((View) getParent()).findViewById(R.id.container_fragment);
            if (container != null) {
                ConstraintLayout.LayoutParams c = (ConstraintLayout.LayoutParams) container.getLayoutParams();
                c.bottomToTop = ConstraintLayout.LayoutParams.UNSET;
                c.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID;
                container.setLayoutParams(c);
            }
        }
        setVisibility(VISIBLE);

        // The button can be dragged up or down so it never hides content.
        final float[] start = new float[2];
        final boolean[] dragged = new boolean[1];
        final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        mButton.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                start[0] = e.getRawY();
                start[1] = v.getTranslationY();
                dragged[0] = false;
            } else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                float dy = e.getRawY() - start[0];
                if (Math.abs(dy) > slop) dragged[0] = true;
                if (dragged[0]) v.setTranslationY(Math.max(-v.getTop(), Math.min(0, start[1] + dy)));
            } else if (e.getAction() == MotionEvent.ACTION_UP && !dragged[0]) {
                v.performClick();
            }
            return true;
        });
    }

    private void clearFinished() {
        for (Row row : mRows) if (!row.active) mList.removeView(row.view);
        mEmpty.setVisibility(mList.getChildCount() == 0 ? VISIBLE : GONE);
    }

    public void observe(String progressKey) {
        Row row = new Row(progressKey);
        mRows.add(row);
        ProgressKeeper.addListener(progressKey, row);
    }

    public void cleanUpObservers() {
        for (Row row : mRows) ProgressKeeper.removeListener(row.key, row);
    }

    public boolean hasProcesses() { return ProgressKeeper.getTaskCount() > 0; }

    public static void setProgress(String key, int progress) {
        ProgressKeeper.submitProgress(key, progress, -1, (Object) null);
    }

    public static void setProgress(String key, int progress, @StringRes int resource, Object... message) {
        ProgressKeeper.submitProgress(key, progress, resource, message);
    }

    public static void setProgress(String key, int progress, String message) {
        setProgress(key, progress, -1, message);
    }

    public static void clearProgress(String key) { setProgress(key, -1, -1); }

    @Override
    public boolean onUpdateTaskCount(int count) {
        post(() -> { if (count == 0) mButton.setText("↓"); });
        return false;
    }

    private String nameOf(String key) {
        switch (key) {
            case DOWNLOAD_GAME: return "Minecraft";
            case UNPACK_RUNTIME: return "Java runtime";
            case INSTALL_MODPACK: return "Modpack";
            case INSTANCE_INSTALL: return "Instance install";
            case DATA_MIGRATION: return "Data migration";
            case AUTHENTICATE: return "Signing in";
            case DOWNLOAD_VERSION_LIST: return "Version list";
            default: return "Task";
        }
    }

    private class Row implements ProgressListener {
        final String key;
        final LinearLayout view;
        final TextView title, detail;
        final ProgressBar bar;
        boolean active;

        Row(String key) {
            this.key = key;
            int primary = ContextCompat.getColor(getContext(), R.color.primary_text);
            view = new LinearLayout(getContext());
            view.setOrientation(LinearLayout.VERTICAL);
            view.setBackground(shape(0x1822C55E, 12));
            view.setPadding(dp(12), dp(10), dp(12), dp(10));
            title = text(nameOf(key), 14, primary);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            detail = text("", 12, primary);
            detail.setAlpha(0.7f);
            bar = new ProgressBar(getContext(), null, android.R.attr.progressBarStyleHorizontal);
            bar.setProgressTintList(ColorStateList.valueOf(ACCENT));
            bar.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
            view.addView(title);
            view.addView(detail);
            view.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        }

        @Override
        public void onProgressStarted() {
            post(() -> {
                active = true;
                title.setText(nameOf(key));
                bar.setVisibility(VISIBLE);
                if (view.getParent() == null) {
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
                    p.topMargin = dp(10);
                    mList.addView(view, p);
                }
                mEmpty.setVisibility(GONE);
            });
        }

        @Override
        public void onProgressUpdated(int progress, int resid, Object... va) {
            post(() -> {
                String message = "";
                if (resid != -1) message = getContext().getString(resid, va);
                else if (va.length > 0 && va[0] != null) message = (String) va[0];
                bar.setIndeterminate(progress < 0);
                if (progress >= 0) {
                    bar.setProgress(progress);
                    title.setText(nameOf(key) + "  •  " + progress + "%");
                    mButton.setText(progress + "%");
                    mButton.setTextSize(13);
                }
                detail.setText(message);
            });
        }

        @Override
        public void onProgressEnded() {
            post(() -> {
                active = false;
                mButton.setText("↓");
                mButton.setTextSize(20);
                if (key.equals(AUTHENTICATE) || key.equals(DOWNLOAD_VERSION_LIST)) {
                    mList.removeView(view);
                } else {
                    title.setText(nameOf(key));
                    detail.setText("Finished");
                    bar.setVisibility(GONE);
                }
                mEmpty.setVisibility(mList.getChildCount() == 0 ? VISIBLE : GONE);
            });
        }
    }
}
