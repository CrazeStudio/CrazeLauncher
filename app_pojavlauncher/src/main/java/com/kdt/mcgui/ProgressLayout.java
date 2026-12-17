package com.kdt.mcgui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import git.artdeell.mojo.R;

import net.kdt.pojavlaunch.downloader.DownloadFileTask;
import net.kdt.pojavlaunch.fragments.MainMenuFragment;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;
import net.kdt.pojavlaunch.progresskeeper.ProgressListener;
import net.kdt.pojavlaunch.progresskeeper.TaskCountListener;

import java.util.ArrayList;

/** Downloads panel, opened by an icon that lives inside the home screen header. */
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
    public static final String DRIVER_INSTALL = "driver_install";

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

    private int primary() {
        return ContextCompat.getColor(getContext(), R.color.craze_text_primary);
    }

    private TextView text(String value, int size, int color) {
        TextView t = new TextView(getContext());
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private void init() {
        mScrim = new View(getContext());
        mScrim.setBackgroundColor(0x66000000);
        mScrim.setOnClickListener(v -> setOpen(false));
        addView(mScrim, new LayoutParams(-1, -1));

        LinearLayout content = new LinearLayout(getContext());
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(12), dp(20), dp(16));

        LinearLayout header = new LinearLayout(getContext());
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("Downloads", 17, primary());
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView clear = text("Clear", 13, ACCENT);
        clear.setPadding(dp(12), dp(8), 0, dp(8));
        clear.setOnClickListener(v -> clearFinished());
        header.addView(clear);
        content.addView(header);

        mList = new LinearLayout(getContext());
        mList.setOrientation(LinearLayout.VERTICAL);
        content.addView(mList);

        mEmpty = text("No downloads", 13, primary());
        mEmpty.setAlpha(0.5f);
        mEmpty.setGravity(Gravity.CENTER);
        mEmpty.setPadding(0, dp(24), 0, dp(20));
        content.addView(mEmpty);

        mPanel = new ScrollView(getContext());
        GradientDrawable card = new GradientDrawable();
        card.setColor(ContextCompat.getColor(getContext(), R.color.background_app));
        card.setCornerRadius(dp(18));
        card.setStroke(dp(1), ContextCompat.getColor(getContext(), R.color.craze_border));
        mPanel.setBackground(card);
        mPanel.setClickable(true);
        mPanel.setElevation(dp(10));
        mPanel.addView(content);
        int width = Math.min(dp(340), getResources().getDisplayMetrics().widthPixels - dp(24));
        LayoutParams panelParams = new LayoutParams(width, -2, Gravity.TOP | Gravity.END);
        panelParams.setMargins(dp(12), dp(52), dp(12), dp(12));
        addView(mPanel, panelParams);

        mButton = text("", 11, primary());
        mButton.setTypeface(Typeface.DEFAULT_BOLD);
        mButton.setGravity(Gravity.CENTER);
        mButton.setPadding(dp(8), 0, dp(8), 0);
        mButton.setMinWidth(dp(40));
        Drawable baseIcon = ContextCompat.getDrawable(getContext(), R.drawable.ic_craze_download);
        if (baseIcon != null) {
            Drawable icon = baseIcon.mutate();
            icon.setTint(primary());
            icon.setBounds(0, 0, dp(22), dp(22));
            mButton.setCompoundDrawables(icon, null, null, null);
        }
        mButton.setContentDescription("Downloads");
        mButton.setOnClickListener(v -> setOpen(mPanel.getVisibility() != VISIBLE));

        if (getContext() instanceof FragmentActivity) {
            ((FragmentActivity) getContext()).getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                    new FragmentManager.FragmentLifecycleCallbacks() {
                        @Override
                        public void onFragmentViewCreated(@NonNull FragmentManager fm, @NonNull Fragment f,
                                                          @NonNull View v, @Nullable Bundle state) {
                            if (f instanceof MainMenuFragment && v instanceof ViewGroup) {
                                attachToHome((ViewGroup) v);
                            }
                            setOpen(false);
                        }
                    }, false);
        }

        setOpen(false);
    }

    /** Adds the icon as a real child of the header row, so it cannot overlap anything. */
    private void attachToHome(ViewGroup home) {
        View spinner = home.findViewById(R.id.account_spinner);
        if (spinner == null || !(spinner.getParent() instanceof ViewGroup)) return;
        if (mButton.getParent() instanceof ViewGroup) {
            ((ViewGroup) mButton.getParent()).removeView(mButton);
        }
        ViewGroup accountCard = (ViewGroup) spinner.getParent();
        if (!(accountCard.getParent() instanceof ViewGroup)) return;
        ViewGroup row = (ViewGroup) accountCard.getParent();
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(40));
        if (row instanceof LinearLayout && row.getChildAt(0) instanceof TextView) {
            params.setMarginEnd(dp(8));
            row.addView(mButton, row.indexOfChild(accountCard), params);
        } else {
            ViewGroup header = null;
            for (int i = 0; i < home.getChildCount(); i++) {
                if (home.getChildAt(i) instanceof ViewGroup) { header = (ViewGroup) home.getChildAt(i); break; }
            }
            if (header == null) return;
            header.addView(new View(getContext()), new LinearLayout.LayoutParams(0, 1, 1));
            header.addView(mButton, params);
        }
    }

    private void setOpen(boolean open) {
        mScrim.setVisibility(open ? VISIBLE : GONE);
        mPanel.setVisibility(open ? VISIBLE : GONE);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        ViewGroup.LayoutParams params = getLayoutParams();
        if (params instanceof ConstraintLayout.LayoutParams) {
            params.height = 0;
            ((ConstraintLayout.LayoutParams) params).topToTop = ConstraintLayout.LayoutParams.PARENT_ID;
            setLayoutParams(params);
            ViewParent parent = getParent();
            if (parent instanceof View) {
                View container = ((View) parent).findViewById(R.id.container_fragment);
                if (container != null && container.getLayoutParams() instanceof ConstraintLayout.LayoutParams) {
                    ConstraintLayout.LayoutParams c = (ConstraintLayout.LayoutParams) container.getLayoutParams();
                    c.bottomToTop = ConstraintLayout.LayoutParams.UNSET;
                    c.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID;
                    container.setLayoutParams(c);
                }
            }
        }
        setVisibility(VISIBLE);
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

    public static boolean ensureNoOngoingTasks(Context context) {
        if(ProgressKeeper.hasOngoingTasks()) {
            android.widget.Toast.makeText(context, R.string.tasks_ongoing, android.widget.Toast.LENGTH_LONG).show();
            return false;
        }
        return true;
    }

    public static boolean ensureNoOngoingTasks(Context context, String key) {
        if(ProgressKeeper.hasProgressKey(key)) {
            android.widget.Toast.makeText(context, R.string.tasks_ongoing, android.widget.Toast.LENGTH_LONG).show();
            return false;
        }
        return true;
    }

    @Override
    public boolean onUpdateTaskCount(int count) {
        post(() -> {
            if (count == 0) {
                mButton.setText("");
                DownloadFileTask.sPaused = false;
            }
        });
        return false;
    }

    private String nameOf(String key) {
        switch (key) {
            case DOWNLOAD_GAME: return "Minecraft";
            case UNPACK_RUNTIME: return "Java runtime";
            case INSTALL_MODPACK: return "Modpack";
            case INSTANCE_INSTALL: return "Instance install";
            case DATA_MIGRATION: return "Data migration";
            case DRIVER_INSTALL: return "Driver install";
            case AUTHENTICATE: return "Signing in";
            case DOWNLOAD_VERSION_LIST: return "Version list";
            default: return "Task";
        }
    }

    private class Row implements ProgressListener {
        final String key;
        final LinearLayout view;
        final TextView title, detail, pause;
        final ProgressBar bar;
        boolean active;

        Row(String key) {
            this.key = key;
            view = new LinearLayout(getContext());
            view.setOrientation(LinearLayout.VERTICAL);
            view.setPadding(0, dp(10), 0, dp(6));

            LinearLayout top = new LinearLayout(getContext());
            top.setGravity(Gravity.CENTER_VERTICAL);
            title = text(nameOf(key), 14, primary());
            title.setTypeface(Typeface.DEFAULT_BOLD);
            top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            pause = text("Pause", 13, ACCENT);
            pause.setPadding(dp(16), dp(8), 0, dp(8));
            pause.setVisibility(GONE);
            pause.setOnClickListener(v -> {
                DownloadFileTask.sPaused = !DownloadFileTask.sPaused;
                pause.setText(DownloadFileTask.sPaused ? "Resume" : "Pause");
            });
            top.addView(pause);

            bar = new ProgressBar(getContext(), null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setProgressTintList(ColorStateList.valueOf(ACCENT));
            bar.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
            detail = text("", 11, primary());
            detail.setAlpha(0.6f);

            view.addView(top);
            view.addView(bar, new LinearLayout.LayoutParams(-1, dp(8)));
            view.addView(detail);
        }

        @Override
        public void onProgressStarted() {
            post(() -> {
                active = true;
                title.setText(nameOf(key));
                bar.setVisibility(VISIBLE);
                if (view.getParent() == null) mList.addView(view);
                mEmpty.setVisibility(GONE);
            });
        }

        @Override
        public void onProgressUpdated(int progress, int resid, Object... va) {
            post(() -> {
                String message = "";
                if (resid != -1) message = getContext().getString(resid, va);
                else if (va != null && va.length > 0 && va[0] != null) message = String.valueOf(va[0]);
                boolean pausable = resid == R.string.newerdl_downloading_files_size
                        || resid == R.string.newerdl_downloading_files_count;
                boolean paused = pausable && DownloadFileTask.sPaused;
                pause.setVisibility(pausable ? VISIBLE : GONE);
                pause.setText(paused ? "Resume" : "Pause");
                bar.setIndeterminate(progress < 0);
                if (progress >= 0) {
                    int clamped = Math.min(100, progress);
                    bar.setProgress(clamped);
                    title.setText(nameOf(key) + "  " + clamped + "%");
                    mButton.setText(clamped + "%");
                }
                detail.setText(paused ? "Paused" : message);
            });
        }

        @Override
        public void onProgressEnded() {
            post(() -> {
                active = false;
                mButton.setText("");
                pause.setVisibility(GONE);
                if ("Resume".contentEquals(pause.getText())) DownloadFileTask.sPaused = false;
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
