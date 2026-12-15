package net.kdt.pojavlaunch.fragments;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kdt.mcgui.ProgressLayout;

import git.artdeell.mojo.R;

import net.kdt.pojavlaunch.PojavApplication;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.instances.Instances;
import net.kdt.pojavlaunch.modloaders.modpacks.ModCompat;
import net.kdt.pojavlaunch.modloaders.modpacks.api.CommonApi;
import net.kdt.pojavlaunch.modloaders.modpacks.imagecache.ImageReceiver;
import net.kdt.pojavlaunch.modloaders.modpacks.imagecache.ModIconCache;
import net.kdt.pojavlaunch.modloaders.modpacks.models.Constants;
import net.kdt.pojavlaunch.modloaders.modpacks.models.ModDetail;
import net.kdt.pojavlaunch.modloaders.modpacks.models.ModItem;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;
import net.kdt.pojavlaunch.progresskeeper.TaskCountListener;
import net.kdt.pojavlaunch.utils.CrazeAnimationUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;

/**
 * Dedicated page for installing a mod, resource pack, shader, world or modpack.
 *
 * It detects the Minecraft version and mod loader of the selected instance, ranks every published
 * version against them (Modrinth and CurseForge), pre-selects the best one and lets the user pick
 * any other version from a list with icons, loader / game version chips and compatibility badges.
 * Portrait stacks everything; landscape uses a two-pane layout (see layout-land).
 */
public class ModInstallFragment extends Fragment {
    public static final String TAG = "ModInstallFragment";

    private static final String ARG_API_SOURCE = "mi_api_source";
    private static final String ARG_PROJECT_TYPE = "mi_project_type";
    private static final String ARG_ID = "mi_id";
    private static final String ARG_TITLE = "mi_title";
    private static final String ARG_DESCRIPTION = "mi_description";
    private static final String ARG_ICON_URL = "mi_icon_url";
    private static final String STATE_SELECTED = "mi_selected";
    private static final String STATE_FILTER = "mi_filter";

    public static Bundle createArgs(@NonNull ModItem item) {
        Bundle b = new Bundle();
        b.putInt(ARG_API_SOURCE, item.apiSource);
        b.putString(ARG_PROJECT_TYPE, item.projectType);
        b.putString(ARG_ID, item.id);
        b.putString(ARG_TITLE, item.title);
        b.putString(ARG_DESCRIPTION, item.description);
        b.putString(ARG_ICON_URL, item.imageUrl);
        return b;
    }

    private ModItem mItem;
    private CommonApi mApi;
    private ModIconCache mIconCache;
    private ImageReceiver mIconReceiver;
    private Bitmap mIconBitmap;

    private volatile ModDetail mDetail;
    private ModCompat.Target mTarget;
    private final List<Row> mAllRows = new ArrayList<>();
    private final List<Row> mVisibleRows = new ArrayList<>();
    private final Set<String> mInstalledFiles = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Map<String, String> mDepTitles = new ConcurrentHashMap<>();
    private int mSelected = -1;
    private boolean mCompatOnly = true;
    private Boolean mRestoredFilter;
    private int mMissingDepCount;
    private boolean mTasksRunning;
    private boolean mCanRetry;
    private Future<?> mLoadFuture;
    private TaskCountListener mTaskListener;

    private ImageView mHeaderIcon;
    private TextView mTitleView;
    private TextView mDescriptionView;
    private ImageView mSourceIcon;
    private TextView mSourceName;
    private TextView mTypeChip;
    private TextView mTargetTitle;
    private TextView mTargetSub;
    private TextView mFilterToggle;
    private TextView mCountView;
    private RecyclerView mList;
    private ProgressBar mProgress;
    private TextView mStatusView;
    private TextView mDepsView;
    private TextView mSummaryView;
    private TextView mInstallButton;
    private VersionAdapter mAdapter;

    public ModInstallFragment() {
        super(R.layout.fragment_mod_install);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Bundle args = getArguments();
        if (args == null || args.getString(ARG_ID) == null) {
            getParentFragmentManager().popBackStack();
            return;
        }
        String type = args.getString(ARG_PROJECT_TYPE, "mod");
        mItem = new ModItem(
                args.getInt(ARG_API_SOURCE, Constants.SOURCE_MODRINTH),
                "modpack".equals(type),
                type,
                args.getString(ARG_ID),
                args.getString(ARG_TITLE, ""),
                args.getString(ARG_DESCRIPTION, ""),
                args.getString(ARG_ICON_URL));
        if (savedInstanceState != null) {
            mSelected = savedInstanceState.getInt(STATE_SELECTED, -1);
            if (savedInstanceState.containsKey(STATE_FILTER)) {
                mRestoredFilter = savedInstanceState.getBoolean(STATE_FILTER);
            }
        }

        mApi = new CommonApi(requireContext().getString(R.string.curseforge_api_key));

        mHeaderIcon = view.findViewById(R.id.install_icon);
        mTitleView = view.findViewById(R.id.install_title);
        mDescriptionView = view.findViewById(R.id.install_description);
        mSourceIcon = view.findViewById(R.id.install_source_icon);
        mSourceName = view.findViewById(R.id.install_source_name);
        mTypeChip = view.findViewById(R.id.install_type_chip);
        mTargetTitle = view.findViewById(R.id.install_target_title);
        mTargetSub = view.findViewById(R.id.install_target_sub);
        mFilterToggle = view.findViewById(R.id.install_filter_toggle);
        mCountView = view.findViewById(R.id.install_version_count);
        mList = view.findViewById(R.id.install_version_list);
        mProgress = view.findViewById(R.id.install_progress);
        mStatusView = view.findViewById(R.id.install_status);
        mDepsView = view.findViewById(R.id.install_deps);
        mSummaryView = view.findViewById(R.id.install_summary);
        mInstallButton = view.findViewById(R.id.install_button);

        bindHeader();

        mAdapter = new VersionAdapter();
        mList.setLayoutManager(new LinearLayoutManager(requireContext()));
        mList.setAdapter(mAdapter);

        if (mFilterToggle != null) {
            CrazeAnimationUtils.attachTouchFeedback(mFilterToggle);
            mFilterToggle.setOnClickListener(v -> {
                mCompatOnly = !mCompatOnly;
                updateToggle();
                applyFilter(false);
            });
        }
        if (mInstallButton != null) {
            CrazeAnimationUtils.attachTouchFeedback(mInstallButton);
            mInstallButton.setOnClickListener(v -> onInstallClicked());
        }
        if (mStatusView != null) {
            mStatusView.setOnClickListener(v -> {
                if (mCanRetry) startLoad();
            });
        }

        mIconCache = new ModIconCache();
        mIconReceiver = bm -> Tools.runOnUiThread(() -> {
            if (!isAdded() || getView() == null) return;
            mIconBitmap = bm;
            bindIcon(mHeaderIcon, 14);
            if (mAdapter != null) mAdapter.notifyDataSetChanged();
        });
        mIconCache.getImage(mIconReceiver, mItem.getIconCacheTag(), mItem.imageUrl);

        mTaskListener = taskCount -> {
            Tools.runOnUiThread(() -> {
                mTasksRunning = taskCount != 0;
                if (isAdded() && getView() != null) updateInstallButton();
            });
            return false;
        };
        ProgressKeeper.addTaskCountListener(mTaskListener);

        updateInstallButton();
        startLoad();
    }

    @Override
    public void onResume() {
        super.onResume();
        // The activity names the top bar after the fragment type when the fragment resumes; this runs
        // right after that, so the page gets its own title.
        View v = getView();
        if (v != null) {
            v.post(() -> {
                Activity a = getActivity();
                if (a == null || !isResumed()) return;
                TextView title = a.findViewById(R.id.top_bar_screen_title);
                if (title != null) title.setText("Install");
            });
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_SELECTED, mSelected);
        outState.putBoolean(STATE_FILTER, mCompatOnly);
    }

    @Override
    public void onDestroyView() {
        if (mTaskListener != null) ProgressKeeper.removeTaskCountListener(mTaskListener);
        mTaskListener = null;
        if (mLoadFuture != null) mLoadFuture.cancel(true);
        if (mIconCache != null && mIconReceiver != null) mIconCache.cancelImage(mIconReceiver);
        super.onDestroyView();
    }

    // ---------------------------------------------------------------------------------------------
    // Header
    // ---------------------------------------------------------------------------------------------

    private void bindHeader() {
        if (mTitleView != null) mTitleView.setText(mItem.title);
        if (mDescriptionView != null) {
            boolean has = mItem.description != null && !mItem.description.trim().isEmpty();
            mDescriptionView.setVisibility(has ? View.VISIBLE : View.GONE);
            if (has) mDescriptionView.setText(mItem.description);
        }
        boolean modrinth = mItem.apiSource == Constants.SOURCE_MODRINTH;
        if (mSourceIcon != null) {
            mSourceIcon.setImageResource(modrinth ? R.drawable.ic_modrinth : R.drawable.ic_curseforge);
        }
        if (mSourceName != null) mSourceName.setText(modrinth ? "Modrinth" : "CurseForge");
        if (mTypeChip != null) {
            styleChip(mTypeChip, typeLabel(mItem.projectType), color(R.color.craze_accent));
        }
    }

    private static String typeLabel(@Nullable String type) {
        if (type == null) return "MOD";
        switch (type) {
            case "modpack": return "MODPACK";
            case "resourcepack": return "RESOURCE PACK";
            case "shader": return "SHADER";
            case "world":
            case "map": return "WORLD";
            default: return "MOD";
        }
    }

    private void bindIcon(@Nullable ImageView iv, int placeholderPaddingDp) {
        if (iv == null) return;
        if (mIconBitmap == null) {
            int pad = Math.round(dp(placeholderPaddingDp));
            iv.setPadding(pad, pad, pad, pad);
            iv.setImageResource(R.drawable.ic_craze_cube);
            return;
        }
        RoundedBitmapDrawable d = RoundedBitmapDrawableFactory.create(iv.getResources(), mIconBitmap);
        d.setCornerRadius(dp(12));
        iv.setPadding(0, 0, 0, 0);
        iv.setImageDrawable(d);
    }

    // ---------------------------------------------------------------------------------------------
    // Loading + detection
    // ---------------------------------------------------------------------------------------------

    private void startLoad() {
        mCanRetry = false;
        setLoading(true);
        final ModItem item = mItem;
        mLoadFuture = PojavApplication.sExecutorService.submit(() -> {
            ModCompat.Target target = ModCompat.detectTarget();
            Set<String> installed = scanInstalledFiles();
            ModDetail detail = null;
            try {
                detail = mApi.getModDetails(item);
            } catch (Throwable t) {
                Log.e(TAG, "getModDetails failed", t);
            }
            final ModDetail result = detail;
            Tools.runOnUiThread(() -> onLoaded(target, installed, result));
        });
    }

    private void onLoaded(ModCompat.Target target, Set<String> installed, @Nullable ModDetail detail) {
        if (!isAdded() || getView() == null) return;
        setLoading(false);
        mTarget = target;
        mInstalledFiles.clear();
        mInstalledFiles.addAll(installed);
        mDetail = detail;
        mAllRows.clear();
        mVisibleRows.clear();
        bindBanner();

        if (detail == null) {
            showStatus("Couldn't load versions.\nCheck your connection and tap to retry.", true);
            if (mAdapter != null) mAdapter.notifyDataSetChanged();
            updateCount();
            updateSelectionUi();
            return;
        }

        mAllRows.addAll(buildRows(detail, target));
        if (mAllRows.isEmpty()) {
            showStatus("No downloadable versions were found for this project.", false);
            if (mAdapter != null) mAdapter.notifyDataSetChanged();
            updateCount();
            updateSelectionUi();
            return;
        }

        boolean evaluated = false;
        boolean anyFit = false;
        for (Row r : mAllRows) {
            if (r.verdict.level != ModCompat.LEVEL_UNKNOWN) evaluated = true;
            if (r.verdict.level >= ModCompat.LEVEL_PARTIAL) anyFit = true;
        }
        // Filter on by default only when it actually has something to show.
        mCompatOnly = mRestoredFilter != null ? mRestoredFilter : (evaluated && anyFit);
        mRestoredFilter = null;
        if (!evaluated) mCompatOnly = false;

        bindBanner();
        applyFilter(true);
    }

    private List<Row> buildRows(ModDetail detail, ModCompat.Target target) {
        List<Row> rows = new ArrayList<>();
        int n = detail.versionNames == null ? 0 : detail.versionNames.length;
        for (int i = 0; i < n; i++) {
            if (detail.versionUrls == null || i >= detail.versionUrls.length || detail.versionUrls[i] == null) continue;
            Row r = new Row();
            r.index = i;
            r.title = ModCompat.cleanTitle(detail, i);
            r.mcSummary = ModCompat.summarizeMc(ModCompat.mcVersions(detail, i), target.mcVersion);
            String[] loaders = ModCompat.loaders(detail, i);
            StringBuilder sb = new StringBuilder();
            for (int j = 0; j < loaders.length && j < 3; j++) {
                if (loaders[j] == null || loaders[j].isEmpty()) continue;
                if (sb.length() > 0) sb.append(" \u00B7 ");
                sb.append(ModCompat.loaderLabel(loaders[j]));
            }
            if (loaders.length > 3) sb.append(" +").append(loaders.length - 3);
            r.loaderSummary = sb.toString();
            if (target.loader != null) {
                for (String l : loaders) {
                    if (ModCompat.loaderAccepts(target.loader, l)) {
                        r.loaderMatch = true;
                        break;
                    }
                }
            }
            r.releaseType = ModCompat.releaseType(detail, i);
            r.verdict = ModCompat.evaluate(detail, i, target);
            r.installed = isFileInstalled(detail, i);
            rows.add(r);
        }
        // Best fit first, then stable releases before betas/alphas, then the source's own order.
        Collections.sort(rows, (a, b) -> {
            if (a.verdict.level != b.verdict.level) return b.verdict.level - a.verdict.level;
            if (a.releaseType != b.releaseType) return b.releaseType - a.releaseType;
            return a.index - b.index;
        });
        if (!rows.isEmpty()) {
            Row first = rows.get(0);
            if (first.verdict.level == ModCompat.LEVEL_UNKNOWN || first.verdict.level >= ModCompat.LEVEL_GOOD) {
                first.recommended = true;
            }
        }
        return rows;
    }

    private boolean isFileInstalled(ModDetail detail, int i) {
        if (detail.fileNames == null || i >= detail.fileNames.length || detail.fileNames[i] == null) return false;
        return mInstalledFiles.contains(detail.fileNames[i].toLowerCase(Locale.ROOT));
    }

    private static Set<String> scanInstalledFiles() {
        Set<String> found = new HashSet<>();
        try {
            Instance instance = Instances.loadSelectedInstance();
            if (instance == null) return found;
            File gameDir = instance.getGameDirectory();
            if (gameDir == null) return found;
            for (String sub : new String[]{"mods", "resourcepacks", "shaderpacks"}) {
                File[] files = new File(gameDir, sub).listFiles();
                if (files == null) continue;
                for (File f : files) {
                    if (f.isFile()) found.add(f.getName().toLowerCase(Locale.ROOT));
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "Could not scan installed files", t);
        }
        return found;
    }

    private void refreshInstalledAsync() {
        PojavApplication.sExecutorService.execute(() -> {
            Set<String> installed = scanInstalledFiles();
            Tools.runOnUiThread(() -> {
                mInstalledFiles.clear();
                mInstalledFiles.addAll(installed);
                ModDetail detail = mDetail;
                if (!isAdded() || getView() == null || detail == null) return;
                for (Row r : mAllRows) r.installed = isFileInstalled(detail, r.index);
                if (mAdapter != null) mAdapter.notifyDataSetChanged();
                updateSelectionUi();
            });
        });
    }

    // ---------------------------------------------------------------------------------------------
    // Banner, filter, list state
    // ---------------------------------------------------------------------------------------------

    private boolean hasEvaluatedRows() {
        for (Row r : mAllRows) {
            if (r.verdict.level != ModCompat.LEVEL_UNKNOWN) return true;
        }
        return false;
    }

    private void bindBanner() {
        if (mTargetTitle == null || mTargetSub == null) return;
        String type = mItem.projectType == null ? "mod" : mItem.projectType;
        String title;
        String sub;
        boolean showToggle = false;
        String name = mTarget != null && mTarget.instanceName != null ? mTarget.instanceName : null;
        if (mTarget == null) {
            title = "Detecting your game version\u2026";
            sub = "Checking the selected instance";
        } else if (mItem.isModpack || "modpack".equals(type)) {
            title = "Installs as a new instance";
            sub = "Modpacks bring their own Minecraft version and loader.";
        } else if ("world".equals(type) || "map".equals(type)) {
            title = "Installs into your saves folder";
            sub = name != null ? "Instance: " + name : "No instance selected";
        } else if (!mTarget.hasInstance) {
            title = "No instance selected";
            sub = "Showing every version. Select an instance on the home screen to auto-detect.";
        } else if (!mTarget.hasMc()) {
            title = "Couldn't detect the Minecraft version";
            sub = "Showing every version for " + (name != null ? name : "this instance") + ".";
        } else {
            title = "Auto-detected: " + mTarget.describe();
            sub = name != null ? "Instance: " + name : "Selected instance";
            if ("mod".equals(type) && mTarget.loader == null) {
                sub = "No mod loader on this instance. Install Fabric, Forge, NeoForge or Quilt first.";
            }
            showToggle = hasEvaluatedRows();
        }
        mTargetTitle.setText(title);
        mTargetSub.setText(sub);
        if (mFilterToggle != null) {
            mFilterToggle.setVisibility(showToggle ? View.VISIBLE : View.GONE);
            updateToggle();
        }
    }

    private void updateToggle() {
        if (mFilterToggle == null) return;
        if (mCompatOnly) {
            styleChip(mFilterToggle, "\u2713 Compatible only", color(R.color.craze_accent));
        } else {
            styleChip(mFilterToggle, "All versions", color(R.color.craze_text_secondary));
        }
    }

    private void applyFilter(boolean pickDefault) {
        mVisibleRows.clear();
        for (Row r : mAllRows) {
            boolean fits = r.verdict.level == ModCompat.LEVEL_UNKNOWN || r.verdict.level >= ModCompat.LEVEL_PARTIAL;
            if (!mCompatOnly || fits) mVisibleRows.add(r);
        }
        if (mAdapter != null) mAdapter.notifyDataSetChanged();
        updateCount();

        if (mVisibleRows.isEmpty()) {
            String what = mTarget != null && mTarget.hasMc() ? mTarget.describe() : "your instance";
            showStatus("No versions match " + what + ".\nTurn off \"Compatible only\" to see everything.", false);
        } else {
            hideStatus();
        }

        if (findVisible(mSelected) == null) {
            mSelected = mVisibleRows.isEmpty() ? -1 : mVisibleRows.get(0).index;
        }
        if (pickDefault && mList != null && !mVisibleRows.isEmpty()) {
            int pos = mVisibleRows.indexOf(findVisible(mSelected));
            mList.scrollToPosition(Math.max(pos, 0));
        }
        updateSelectionUi();
    }

    private void updateCount() {
        if (mCountView == null) return;
        if (mAllRows.isEmpty()) {
            mCountView.setText("");
        } else if (mVisibleRows.size() == mAllRows.size()) {
            mCountView.setText(mAllRows.size() + " versions");
        } else {
            mCountView.setText(mVisibleRows.size() + " of " + mAllRows.size());
        }
    }

    @Nullable
    private Row findVisible(int detailIndex) {
        if (detailIndex < 0) return null;
        for (Row r : mVisibleRows) {
            if (r.index == detailIndex) return r;
        }
        return null;
    }

    @Nullable
    private Row selectedRow() {
        return findVisible(mSelected);
    }

    private void selectRow(@NonNull Row row) {
        if (row.index == mSelected) return;
        Row old = selectedRow();
        mSelected = row.index;
        if (mAdapter != null) {
            int oldPos = old == null ? -1 : mVisibleRows.indexOf(old);
            int newPos = mVisibleRows.indexOf(row);
            if (oldPos >= 0) mAdapter.notifyItemChanged(oldPos);
            if (newPos >= 0) mAdapter.notifyItemChanged(newPos);
        }
        updateSelectionUi();
    }

    private void setLoading(boolean loading) {
        if (mProgress != null) mProgress.setVisibility(loading ? View.VISIBLE : View.GONE);
        if (loading) hideStatus();
    }

    private void showStatus(String text, boolean retry) {
        mCanRetry = retry;
        if (mStatusView == null) return;
        mStatusView.setText(text);
        mStatusView.setVisibility(View.VISIBLE);
    }

    private void hideStatus() {
        mCanRetry = false;
        if (mStatusView != null) mStatusView.setVisibility(View.GONE);
    }

    // ---------------------------------------------------------------------------------------------
    // Selection summary, dependencies, install button
    // ---------------------------------------------------------------------------------------------

    private void updateSelectionUi() {
        Row r = selectedRow();
        if (mSummaryView != null) {
            if (r == null) {
                mSummaryView.setText(mDetail == null ? "" : "Select a version");
            } else {
                StringBuilder s = new StringBuilder(r.title);
                if (!r.mcSummary.isEmpty()) s.append(" \u2022 ").append(r.mcSummary);
                mSummaryView.setText(s.toString());
            }
        }
        renderDeps(r);
        updateInstallButton();
    }

    private boolean isPackType() {
        ModDetail d = mDetail;
        return d != null && (d.isModpack || "modpack".equals(d.projectType));
    }

    private void renderDeps(@Nullable Row r) {
        mMissingDepCount = 0;
        final ModDetail detail = mDetail;
        if (mDepsView == null) return;
        if (r == null || detail == null) {
            mDepsView.setVisibility(View.GONE);
            return;
        }
        final List<ModDetail.ModDependency> required = requiredDeps(detail, r.index);
        if (required.isEmpty()) {
            mDepsView.setVisibility(View.GONE);
            return;
        }

        int green = color(R.color.accent_green);
        int amber = color(R.color.craze_amber);
        SpannableStringBuilder sb = new SpannableStringBuilder("Requires");
        sb.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        boolean unresolved = false;
        for (ModDetail.ModDependency dep : required) {
            String title = mDepTitles.get(dep.projectId);
            sb.append("\n\u2022 ");
            if (title == null) {
                unresolved = true;
                sb.append("Loading\u2026");
                continue;
            }
            boolean installed = isNameInstalled(title) || isNameInstalled(dep.projectId);
            if (!installed) mMissingDepCount++;
            sb.append(title).append(" \u2014 ");
            int start = sb.length();
            sb.append(installed ? "installed" : (isPackType() ? "included" : "will be installed"));
            sb.setSpan(new ForegroundColorSpan(installed ? green : amber), start, sb.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        mDepsView.setText(sb);
        mDepsView.setVisibility(View.VISIBLE);

        if (unresolved) {
            final int idx = r.index;
            PojavApplication.sExecutorService.execute(() -> {
                for (ModDetail.ModDependency dep : required) resolveTitle(detail, dep);
                Tools.runOnUiThread(() -> {
                    if (!isAdded() || getView() == null || mDetail != detail || mSelected != idx) return;
                    renderDeps(selectedRow());
                    updateInstallButton();
                });
            });
        }
    }

    private String resolveTitle(ModDetail detail, ModDetail.ModDependency dep) {
        String cached = mDepTitles.get(dep.projectId);
        if (cached != null) return cached;
        String title = null;
        try {
            title = mApi.getModTitle(detail.apiSource, dep.projectId);
        } catch (Throwable t) {
            Log.w(TAG, "Could not resolve dependency title", t);
        }
        if (title == null || title.isEmpty()) title = dep.projectId;
        mDepTitles.put(dep.projectId, title);
        return title;
    }

    private static List<ModDetail.ModDependency> requiredDeps(@Nullable ModDetail detail, int pos) {
        List<ModDetail.ModDependency> required = new ArrayList<>();
        if (detail != null && detail.dependenciesPerVersion != null && pos >= 0 && pos < detail.dependenciesPerVersion.length) {
            List<ModDetail.ModDependency> deps = detail.dependenciesPerVersion[pos];
            if (deps != null) {
                for (ModDetail.ModDependency dep : deps) {
                    if (dep != null && dep.required && dep.projectId != null && !dep.projectId.isEmpty()) {
                        required.add(dep);
                    }
                }
            }
        }
        return required;
    }

    private boolean isNameInstalled(@Nullable String name) {
        if (name == null || name.isEmpty() || mInstalledFiles.isEmpty()) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        String normalized = lower.replaceAll("[^a-z0-9]", "");
        if (normalized.length() < 2) return false;
        for (String fileName : mInstalledFiles) {
            if (fileName.contains(lower)) return true;
            String normFile = fileName.replaceAll("[^a-z0-9]", "");
            if (normFile.contains(normalized)) return true;
        }
        return false;
    }

    private void updateInstallButton() {
        if (mInstallButton == null) return;
        Row r = selectedRow();
        boolean enabled = mDetail != null && r != null && !mTasksRunning;
        String label = "Install";
        if (mTasksRunning) {
            label = "Working\u2026";
        } else if (r != null) {
            if (r.installed) label = "Reinstall";
            else if (r.verdict.level == ModCompat.LEVEL_NONE) label = "Install anyway";
            if (mMissingDepCount > 0 && !isPackType()) label += " + deps";
        }
        mInstallButton.setText(label);
        mInstallButton.setEnabled(enabled);
        mInstallButton.setTextColor(color(enabled ? R.color.craze_on_accent : R.color.craze_text_muted));
    }

    /**
     * One clear popup (about 3.5 seconds) so the user knows the install really started.
     */
    private void showInstallingNotice(@NonNull Context appContext, @Nullable String name,
                                      @Nullable String version, int missingDeps) {
        StringBuilder msg = new StringBuilder("Installing ");
        msg.append(name == null || name.isEmpty() ? "your download" : name);
        if (version != null && !version.isEmpty()) msg.append(" (").append(version).append(")");
        msg.append("\u2026\n\nYour download has started and is working in the background. ");
        if (missingDeps > 0) msg.append("Required dependencies will be installed too. ");
        msg.append("Please keep the launcher open until you see \"Installed\".");
        Toast.makeText(appContext, msg.toString(), Toast.LENGTH_LONG).show();
    }

    private void onInstallClicked() {
        final ModDetail detail = mDetail;
        final Row row = selectedRow();
        if (detail == null || row == null || !isAdded()) return;
        if (ProgressKeeper.hasOngoingTasks()) {
            Toast.makeText(requireContext(), R.string.tasks_ongoing, Toast.LENGTH_LONG).show();
            return;
        }
        final Context appContext = requireContext().getApplicationContext();
        final int pos = row.index;
        final boolean isPack = isPackType();
        final ModCompat.Target target = mTarget;

        ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, 0, R.string.global_waiting);
        showInstallingNotice(appContext, mItem.title, row.title, isPack ? 0 : mMissingDepCount);
        PojavApplication.sExecutorService.execute(() -> {
            try {
                if (!isPack) {
                    for (ModDetail.ModDependency dep : requiredDeps(detail, pos)) {
                        String depTitle = resolveTitle(detail, dep);
                        if (isNameInstalled(depTitle) || isNameInstalled(dep.projectId)) continue;
                        ModItem depItem = new ModItem(detail.apiSource, false, "mod", dep.projectId, depTitle, "", "");
                        ModDetail depDetail = mApi.getModDetails(depItem);
                        if (depDetail != null && depDetail.versionNames != null && depDetail.versionNames.length > 0) {
                            mApi.installModpack(depDetail, ModCompat.bestIndex(depDetail, target));
                        }
                    }
                }
                mApi.installModpack(detail, pos);
            } catch (Exception e) {
                ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
                Tools.showErrorRemote(appContext, R.string.modpack_install_download_failed, e);
            }
            refreshInstalledAsync();
        });
    }

    // ---------------------------------------------------------------------------------------------
    // Styling helpers
    // ---------------------------------------------------------------------------------------------

    @ColorInt
    private int color(int res) {
        return ContextCompat.getColor(requireContext(), res);
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    /** Text in the given colour on a soft tinted pill of the same colour. */
    private static void styleChip(@NonNull TextView tv, @NonNull String text, @ColorInt int color) {
        tv.setText(text);
        tv.setTextColor(color);
        int soft = Color.argb(0x2E, Color.red(color), Color.green(color), Color.blue(color));
        tv.setBackgroundTintList(ColorStateList.valueOf(soft));
        tv.setVisibility(View.VISIBLE);
    }

    // ---------------------------------------------------------------------------------------------
    // List
    // ---------------------------------------------------------------------------------------------

    private static final class Row {
        int index;
        String title = "";
        String mcSummary = "";
        String loaderSummary = "";
        boolean loaderMatch;
        int releaseType = ModCompat.TYPE_RELEASE;
        ModCompat.Verdict verdict;
        boolean installed;
        boolean recommended;
    }

    private final class VersionAdapter extends RecyclerView.Adapter<VersionHolder> {
        @NonNull
        @Override
        public VersionHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_mod_version, parent, false);
            return new VersionHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VersionHolder holder, int position) {
            holder.bind(mVisibleRows.get(position));
        }

        @Override
        public int getItemCount() {
            return mVisibleRows.size();
        }
    }

    private final class VersionHolder extends RecyclerView.ViewHolder {
        private final View root;
        private final ImageView icon;
        private final TextView title;
        private final TextView mc;
        private final TextView loader;
        private final TextView type;
        private final TextView status;
        private final TextView recommended;
        private final TextView installed;
        private final View radio;
        private Row row;

        VersionHolder(@NonNull View v) {
            super(v);
            root = v.findViewById(R.id.ver_root);
            icon = v.findViewById(R.id.ver_icon);
            title = v.findViewById(R.id.ver_title);
            mc = v.findViewById(R.id.ver_mc);
            loader = v.findViewById(R.id.ver_loader);
            type = v.findViewById(R.id.ver_type);
            status = v.findViewById(R.id.ver_status);
            recommended = v.findViewById(R.id.ver_recommended);
            installed = v.findViewById(R.id.ver_installed);
            radio = v.findViewById(R.id.ver_radio);
            CrazeAnimationUtils.attachTouchFeedback(root);
            root.setOnClickListener(x -> {
                if (row != null) selectRow(row);
            });
        }

        void bind(@NonNull Row r) {
            row = r;
            bindIcon(icon, 10);
            title.setText(r.title);

            int green = color(R.color.accent_green);
            int amber = color(R.color.craze_amber);
            int pink = color(R.color.craze_pink);
            int cyan = color(R.color.accent_cyan);
            int sky = color(R.color.craze_sky);
            int accent = color(R.color.craze_accent);
            int muted = color(R.color.craze_text_secondary);

            int typeColor = r.releaseType == ModCompat.TYPE_RELEASE ? green
                    : r.releaseType == ModCompat.TYPE_BETA ? amber : pink;
            styleChip(type, ModCompat.releaseLabel(r.releaseType), typeColor);

            if (r.mcSummary.isEmpty()) mc.setVisibility(View.GONE);
            else styleChip(mc, r.mcSummary, sky);

            if (r.loaderSummary.isEmpty()) loader.setVisibility(View.GONE);
            else styleChip(loader, r.loaderSummary, r.loaderMatch ? accent : muted);

            int level = r.verdict.level;
            if (level == ModCompat.LEVEL_UNKNOWN) {
                status.setVisibility(View.GONE);
            } else {
                int c = level >= ModCompat.LEVEL_BEST ? green
                        : level == ModCompat.LEVEL_GOOD ? cyan
                        : level == ModCompat.LEVEL_PARTIAL ? amber : pink;
                styleChip(status, r.verdict.label, c);
            }
            if (r.recommended) styleChip(recommended, "\u2605 Recommended", color(R.color.craze_teal));
            else recommended.setVisibility(View.GONE);
            if (r.installed) styleChip(installed, "Installed", green);
            else installed.setVisibility(View.GONE);

            View statusRow = itemView.findViewById(R.id.ver_status_row);
            if (statusRow != null) {
                boolean any = status.getVisibility() == View.VISIBLE
                        || recommended.getVisibility() == View.VISIBLE
                        || installed.getVisibility() == View.VISIBLE;
                statusRow.setVisibility(any ? View.VISIBLE : View.GONE);
            }

            boolean selected = r.index == mSelected;
            root.setBackgroundResource(selected ? R.drawable.bg_mi_row_selected : R.drawable.bg_mi_row);
            radio.setBackgroundResource(selected ? R.drawable.bg_mi_radio_on : R.drawable.bg_mi_radio_off);
        }
    }
}
