package net.kdt.pojavlaunch.modloaders.modpacks;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewStub;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.RecyclerView;

import com.kdt.SimpleArrayAdapter;
import com.kdt.mcgui.ProgressLayout;

import net.kdt.pojavlaunch.PojavApplication;
import git.artdeell.mojo.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.fragments.ModInstallFragment;
import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.instances.Instances;
import net.kdt.pojavlaunch.modloaders.modpacks.api.CommonApi;
import net.kdt.pojavlaunch.modloaders.modpacks.api.ModpackApi;
import net.kdt.pojavlaunch.utils.CrazeAnimationUtils;
import net.kdt.pojavlaunch.modloaders.modpacks.imagecache.ImageReceiver;
import net.kdt.pojavlaunch.modloaders.modpacks.imagecache.ModIconCache;
import net.kdt.pojavlaunch.modloaders.modpacks.models.Constants;
import net.kdt.pojavlaunch.modloaders.modpacks.models.ModDetail;
import net.kdt.pojavlaunch.modloaders.modpacks.models.ModItem;
import net.kdt.pojavlaunch.modloaders.modpacks.models.SearchFilters;
import net.kdt.pojavlaunch.modloaders.modpacks.models.SearchResult;
import net.kdt.pojavlaunch.progresskeeper.TaskCountListener;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;

public class ModItemAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> implements TaskCountListener {
    private static final ModItem[] MOD_ITEMS_EMPTY = new ModItem[0];
    private static final int VIEW_TYPE_MOD_ITEM = 0;
    private static final int VIEW_TYPE_LOADING = 1;

    /* Used when versions haven't loaded yet, default text to reduce layout shifting */
    private final SimpleArrayAdapter<String> mLoadingAdapter = new SimpleArrayAdapter<>(Collections.singletonList("Loading"));
    /* This my seem horribly inefficient but it is in fact the most efficient way without effectively writing a weak collection from scratch */
    private final Set<ViewHolder> mViewHolderSet = Collections.newSetFromMap(new WeakHashMap<>());
    private final Set<String> mInstalledFiles = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Map<String, String> mDepTitleCache = new ConcurrentHashMap<>();
    private final ModIconCache mIconCache = new ModIconCache();
    private final SearchResultCallback mSearchResultCallback;
    private ModItem[] mModItems;
    private final ModpackApi mModpackApi;

    /* Cache for ever so slightly rounding the image for the corner not to stick out of the layout */
    private final float mCornerDimensionCache;

    private Future<?> mTaskInProgress;
    private SearchFilters mSearchFilters;
    private SearchResult mCurrentResult;
    private boolean mLastPage;
    private boolean mTasksRunning;


    public ModItemAdapter(Resources resources, ModpackApi api, SearchResultCallback callback) {
        mCornerDimensionCache = resources.getDimension(R.dimen._1sdp) / 250;
        mModpackApi = api;
        mModItems = new ModItem[]{};
        mSearchResultCallback = callback;
        refreshInstalledFiles();
    }

    public void refreshInstalledFiles() {
        PojavApplication.sExecutorService.execute(() -> {
            Instance instance = Instances.loadSelectedInstance();
            Set<String> found = new HashSet<>();
            if (instance != null) {
                File gameDir = instance.getGameDirectory();
                if (gameDir != null) {
                    String[] subDirs = new String[]{"mods", "resourcepacks", "shaderpacks"};
                    for (String sub : subDirs) {
                        File dir = new File(gameDir, sub);
                        File[] files = dir.listFiles();
                        if (files != null) {
                            for (File f : files) {
                                if (f.isFile()) {
                                    found.add(f.getName().toLowerCase());
                                }
                            }
                        }
                    }
                }
            }
            mInstalledFiles.clear();
            mInstalledFiles.addAll(found);
            Tools.runOnUiThread(() -> {
                for (ViewHolder viewHolder : mViewHolderSet) {
                    viewHolder.refreshInstalledState();
                }
            });
        });
    }

    public boolean isModInstalled(ModItem item) {
        if (item == null || mInstalledFiles.isEmpty()) return false;
        return isNameInstalled(item.title) || (item.id != null && !item.id.isEmpty() && isNameInstalled(item.id));
    }

    private boolean isNameInstalled(String name) {
        if (name == null || name.isEmpty() || mInstalledFiles.isEmpty()) return false;
        String lower = name.toLowerCase();
        String normalized = lower.replaceAll("[^a-z0-9]", "");
        if (normalized.length() < 2) return false;
        for (String fileName : mInstalledFiles) {
            if (fileName.contains(lower)) return true;
            String normFile = fileName.replaceAll("[^a-z0-9]", "");
            if (normFile.contains(normalized)) return true;
        }
        return false;
    }

    /**
     * Opens the dedicated install page (version picker with auto-detection) for the tapped item.
     * @return true if the page was opened (or the screen is busy saving state), false if the
     * caller should fall back to the old inline expansion.
     */
    private boolean openInstallPage(View anchor, ModItem item) {
        try {
            Context ctx = anchor.getContext();
            while (ctx instanceof ContextWrapper && !(ctx instanceof FragmentActivity)) {
                ctx = ((ContextWrapper) ctx).getBaseContext();
            }
            if (!(ctx instanceof FragmentActivity)) return false;
            FragmentActivity activity = (FragmentActivity) ctx;
            if (activity.getSupportFragmentManager().isStateSaved()) return true;
            Tools.swapFragment(activity, ModInstallFragment.class, ModInstallFragment.TAG,
                    ModInstallFragment.createArgs(item));
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public void performSearchQuery(SearchFilters searchFilters) {
        if(mTaskInProgress != null) {
            mTaskInProgress.cancel(true);
            mTaskInProgress = null;
        }
        this.mSearchFilters = searchFilters;
        this.mLastPage = false;
        this.mCurrentResult = null;
        this.mModItems = MOD_ITEMS_EMPTY;
        notifyDataSetChanged();
        mTaskInProgress = new SelfReferencingFuture(new SearchApiTask(mSearchFilters, null))
                .startOnExecutor(PojavApplication.sExecutorService);
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup viewGroup, int viewType) {
        LayoutInflater layoutInflater = LayoutInflater.from(viewGroup.getContext());
        View view;
        switch (viewType) {
            case VIEW_TYPE_MOD_ITEM:
                // Create a new view, which defines the UI of the list item
                view = layoutInflater.inflate(R.layout.view_mod, viewGroup, false);
                return new ViewHolder(view);
            case VIEW_TYPE_LOADING:
                // Create a new view, which is actually just the progress bar
                view = layoutInflater.inflate(R.layout.view_loading, viewGroup, false);
                return new LoadingViewHolder(view);
            default:
                throw new RuntimeException("Unimplemented view type!");
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        switch (getItemViewType(position)) {
            case VIEW_TYPE_MOD_ITEM:
                ((ModItemAdapter.ViewHolder)holder).setStateLimited(mModItems[position]);
                break;
            case VIEW_TYPE_LOADING:
                loadMoreResults();
                break;
            default:
                throw new RuntimeException("Unimplemented view type!");
        }
    }

    @Override
    public int getItemCount() {
        if(mLastPage || mModItems.length == 0) return mModItems.length;
        return mModItems.length+1;
    }

    private void loadMoreResults() {
        if(mTaskInProgress != null) return;
        new Handler(Looper.getMainLooper()).post(() -> notifyItemInserted(mModItems.length));
        mTaskInProgress = new SelfReferencingFuture(new SearchApiTask(mSearchFilters, mCurrentResult))
                .startOnExecutor(PojavApplication.sExecutorService);
    }

    @Override
    public int getItemViewType(int position) {
        if(position < mModItems.length) return VIEW_TYPE_MOD_ITEM;
        return VIEW_TYPE_LOADING;
    }

    @Override
    public boolean onUpdateTaskCount(int taskCount) {
        Tools.runOnUiThread(()->{
            mTasksRunning = taskCount != 0;
            for(ViewHolder viewHolder : mViewHolderSet) {
                viewHolder.updateInstallButtonState();
            }
        });
        return false;
    }


    /**
     * Basic viewholder with expension capabilities
     */
    public class ViewHolder extends RecyclerView.ViewHolder {

        private ModDetail mModDetail = null;
        private ModItem mModItem = null;
        private final TextView mTitle, mDescription;
        private final ImageView mIconView, mSourceView;
        private final View mInstalledBadge;
        private View mExtendedLayout;
        private Spinner mExtendedSpinner;
        private Button mExtendedButton;
        private TextView mExtendedErrorTextView;
        private TextView mExtendedCompatTextView;
        private TextView mExtendedDepsTextView;
        private Future<?> mExtensionFuture;
        private Bitmap mThumbnailBitmap;
        private ImageReceiver mImageReceiver;
        private boolean mInstallEnabled;

        /* Used to display available versions of the mod(pack) */
        private final SimpleArrayAdapter<String> mVersionAdapter = new SimpleArrayAdapter<>(null);

        public ViewHolder(View view) {
            super(view);
            mViewHolderSet.add(this);
            CrazeAnimationUtils.attachTouchFeedback(view);
            view.setOnClickListener(v -> {
                // Tapping an item opens the dedicated install page instead of expanding inline.
                // The inline expansion below stays as a fallback if the page cannot be opened.
                if (mModItem != null && openInstallPage(v, mModItem)) return;
                if(!hasExtended()){
                    // Inflate the ViewStub
                    mExtendedLayout = ((ViewStub)v.findViewById(R.id.mod_limited_state_stub)).inflate();
                    mExtendedButton = mExtendedLayout.findViewById(R.id.mod_extended_select_version_button);
                    mExtendedSpinner = mExtendedLayout.findViewById(R.id.mod_extended_version_spinner);
                    mExtendedErrorTextView = mExtendedLayout.findViewById(R.id.mod_extended_error_textview);
                    mExtendedCompatTextView = mExtendedLayout.findViewById(R.id.mod_extended_compat_textview);
                    mExtendedDepsTextView = mExtendedLayout.findViewById(R.id.mod_extended_deps_textview);

                    mExtendedSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                        @Override
                        public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                            updateVersionDetails(position);
                        }

                        @Override
                        public void onNothingSelected(AdapterView<?> parent) {
                        }
                    });

                    mExtendedButton.setOnClickListener(v1 -> onInstallClicked());
                    mExtendedSpinner.setAdapter(mLoadingAdapter);
                } else {
                    if(isExtended()) closeDetailedView();
                    else openDetailedView();
                }

                if(isExtended() && mModDetail == null && mExtensionFuture == null) { // only reload if no reloads are in progress
                    setDetailedStateDefault();
                    /*
                     * Why do we do this?
                     * The reason is simple: multithreading is difficult as hell to manage
                     * Let me explain:
                     */
                    mExtensionFuture = new SelfReferencingFuture(myFuture -> {
                        /*
                         * While we are sitting in the function below doing networking, the view might have already gotten recycled.
                         * If we didn't use a Future, we would have extended a ViewHolder with completely unrelated content
                         * or with an error that has never actually happened
                         */
                        mModDetail = mModpackApi.getModDetails(mModItem);
                        System.out.println(mModDetail);
                        Tools.runOnUiThread(() -> {
                            /*
                             * Once we enter here, the state we're in is already defined - no view shuffling can happen on the UI
                             * thread while we are on the UI thread ourselves. If we were cancelled, this means that the future
                             * we were supposed to have no longer makes sense, so we return and do not alter the state (since we might
                             * alter the state of an unrelated item otherwise)
                             */
                            if(myFuture.isCancelled()) return;
                            /*
                             * We do not null the future before returning since this field might already belong to a different item with its
                             * own Future, which we don't want to interfere with.
                             * But if the future is not cancelled, it is the right one for this ViewHolder, and we don't need it anymore, so
                             * let's help GC clean it up once we exit!
                             */
                            mExtensionFuture = null;
                            setStateDetailed(mModDetail);
                        });
                    }).startOnExecutor(PojavApplication.sExecutorService);
                }
            });

            // Define click listener for the ViewHolder's View
            mTitle = view.findViewById(R.id.mod_title_textview);
            mDescription = view.findViewById(R.id.mod_body_textview);
            mIconView = view.findViewById(R.id.mod_thumbnail_imageview);
            mSourceView = view.findViewById(R.id.mod_source_imageview);
            mInstalledBadge = view.findViewById(R.id.mod_installed_badge);
        }

        /** Display basic info about the moditem */
        public void setStateLimited(ModItem item) {
            mModDetail = null;
            if(mThumbnailBitmap != null) {
                mIconView.setImageBitmap(null);
                mThumbnailBitmap.recycle();
            }
            if(mImageReceiver != null) {
                mIconCache.cancelImage(mImageReceiver);
            }
            if(mExtensionFuture != null) {
                /*
                 * Since this method reinitializes the ViewHolder for a new mod, this Future stops being ours, so we cancel it
                 * and null it. The rest is handled above
                 */
                mExtensionFuture.cancel(true);
                mExtensionFuture = null;
            }

            mModItem = item;
            // here the previous reference to the image receiver will disappear
            mImageReceiver = bm->{
                mImageReceiver = null;
                mThumbnailBitmap = bm;
                RoundedBitmapDrawable drawable = RoundedBitmapDrawableFactory.create(mIconView.getResources(), bm);
                drawable.setCornerRadius(mCornerDimensionCache * bm.getHeight());
                mIconView.setImageDrawable(drawable);
            };
            mIconCache.getImage(mImageReceiver, mModItem.getIconCacheTag(), mModItem.imageUrl);
            mSourceView.setImageResource(getSourceDrawable(item.apiSource));
            mTitle.setText(item.title);
            mDescription.setText(item.description);
            if (mInstalledBadge != null) {
                mInstalledBadge.setVisibility(isModInstalled(item) ? View.VISIBLE : View.GONE);
            }

            if(hasExtended()){
                closeDetailedView();
            }
        }

        /** Display extended info/interaction about a modpack */
        private void setStateDetailed(ModDetail detailedItem) {
            if (mInstalledBadge != null) {
                mInstalledBadge.setVisibility(isModInstalled(detailedItem != null ? detailedItem : mModItem) ? View.VISIBLE : View.GONE);
            }
            if(detailedItem != null) {
                setInstallEnabled(true);
                mExtendedErrorTextView.setVisibility(View.GONE);
                mVersionAdapter.setObjects(Arrays.asList(detailedItem.versionNames));
                mExtendedSpinner.setAdapter(mVersionAdapter);
                int selectedIndex = findBestVersionIndex(detailedItem);
                if (selectedIndex >= 0 && detailedItem.versionNames != null && selectedIndex < detailedItem.versionNames.length) {
                    mExtendedSpinner.setSelection(selectedIndex);
                }
                updateVersionDetails(selectedIndex);
            } else {
                closeDetailedView();
                setInstallEnabled(false);
                mExtendedErrorTextView.setVisibility(View.VISIBLE);
                mExtendedSpinner.setAdapter(null);
                mVersionAdapter.setObjects(null);
            }
        }

        private void refreshInstalledState() {
            if (mInstalledBadge != null && mModItem != null) {
                mInstalledBadge.setVisibility(isModInstalled(mModDetail != null ? mModDetail : mModItem) ? View.VISIBLE : View.GONE);
            }
            if (isExtended() && mModDetail != null && mExtendedSpinner != null) {
                int pos = mExtendedSpinner.getSelectedItemPosition();
                if (pos >= 0) {
                    renderDepsAndButton(mModDetail, pos);
                }
            }
        }

        private void updateVersionDetails(int pos) {
            if (mModDetail == null || pos < 0) return;

            if (mExtendedCompatTextView != null) {
                String mcStr = (mModDetail.mcVersionsPerVersion != null && pos < mModDetail.mcVersionsPerVersion.length)
                        ? joinStrings(mModDetail.mcVersionsPerVersion[pos]) : "";
                String loaderStr = (mModDetail.loadersPerVersion != null && pos < mModDetail.loadersPerVersion.length)
                        ? joinStrings(mModDetail.loadersPerVersion[pos]) : "";
                StringBuilder compat = new StringBuilder();
                if (!mcStr.isEmpty()) {
                    compat.append("MC: ").append(mcStr);
                }
                if (!loaderStr.isEmpty()) {
                    if (compat.length() > 0) compat.append(" | ");
                    compat.append("Loaders: ").append(loaderStr);
                }
                if (compat.length() == 0 && mModDetail.mcVersionNames != null && pos < mModDetail.mcVersionNames.length
                        && mModDetail.mcVersionNames[pos] != null && !mModDetail.mcVersionNames[pos].isEmpty()) {
                    compat.append("MC: ").append(mModDetail.mcVersionNames[pos]);
                }
                if (compat.length() > 0) {
                    mExtendedCompatTextView.setText(compat.toString());
                    mExtendedCompatTextView.setVisibility(View.VISIBLE);
                } else {
                    mExtendedCompatTextView.setVisibility(View.GONE);
                }
            }

            List<ModDetail.ModDependency> requiredDeps = getRequiredDeps(mModDetail, pos);
            if (!requiredDeps.isEmpty()) {
                List<String> unresolvedIds = new ArrayList<>();
                for (ModDetail.ModDependency dep : requiredDeps) {
                    if (!mDepTitleCache.containsKey(dep.projectId)) {
                        unresolvedIds.add(dep.projectId);
                    }
                }
                if (!unresolvedIds.isEmpty()) {
                    final ModDetail targetDetail = mModDetail;
                    final int targetPos = pos;
                    PojavApplication.sExecutorService.execute(() -> {
                        for (String projectId : unresolvedIds) {
                            if (!mDepTitleCache.containsKey(projectId)) {
                                String title = (mModpackApi instanceof CommonApi) ? ((CommonApi) mModpackApi).getModTitle(targetDetail.apiSource, projectId) : mModpackApi.getModTitle(projectId);
                                if (title != null && !title.isEmpty() && !title.equals(projectId)) mDepTitleCache.put(projectId, title);
                            }
                        }
                        Tools.runOnUiThread(() -> {
                            if (mModDetail == targetDetail && mExtendedSpinner != null && mExtendedSpinner.getSelectedItemPosition() == targetPos) {
                                renderDepsAndButton(targetDetail, targetPos);
                            }
                        });
                    });
                }
            }
            renderDepsAndButton(mModDetail, pos);
        }

        private void renderDepsAndButton(ModDetail detail, int pos) {
            List<ModDetail.ModDependency> requiredDeps = getRequiredDeps(detail, pos);
            if (requiredDeps.isEmpty()) {
                if (mExtendedDepsTextView != null) {
                    mExtendedDepsTextView.setVisibility(View.GONE);
                }
                if (mExtendedButton != null) {
                    mExtendedButton.setText("Install");
                }
                return;
            }

            StringBuilder depsBuilder = new StringBuilder("Required: ");
            boolean hasMissing = false;
            for (int i = 0; i < requiredDeps.size(); i++) {
                ModDetail.ModDependency dep = requiredDeps.get(i);
                String title = mDepTitleCache.get(dep.projectId);
                if (title == null) title = dep.projectId;
                boolean installed = isNameInstalled(title) || isNameInstalled(dep.projectId);
                if (!installed) hasMissing = true;
                if (i > 0) depsBuilder.append(", ");
                depsBuilder.append(title).append(installed ? " (installed)" : " (missing)");
            }
            if (mExtendedDepsTextView != null) {
                mExtendedDepsTextView.setText(depsBuilder.toString());
                mExtendedDepsTextView.setVisibility(View.VISIBLE);
            }
            if (mExtendedButton != null) {
                boolean canInstallDeps = hasMissing && !detail.isModpack && !"modpack".equals(detail.projectType);
                mExtendedButton.setText(canInstallDeps ? "Install + Deps" : "Install");
            }
        }

        private List<ModDetail.ModDependency> getRequiredDeps(ModDetail detail, int pos) {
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

        private List<ModDetail.ModDependency> getMissingRequiredDeps(ModDetail detail, int pos) {
            List<ModDetail.ModDependency> missing = new ArrayList<>();
            for (ModDetail.ModDependency dep : getRequiredDeps(detail, pos)) {
                String title = mDepTitleCache.get(dep.projectId);
                if (!isNameInstalled(title) && !isNameInstalled(dep.projectId)) {
                    missing.add(dep);
                }
            }
            return missing;
        }

        private void onInstallClicked() {
            if (mModDetail == null || mExtendedSpinner == null) return;
            final ModDetail targetDetail = mModDetail;
            final int pos = mExtendedSpinner.getSelectedItemPosition();
            final Context appContext = mExtendedButton.getContext().getApplicationContext();
            final List<ModDetail.ModDependency> missingDeps = getMissingRequiredDeps(targetDetail, pos);
            final boolean shouldInstallDeps = !missingDeps.isEmpty()
                    && !targetDetail.isModpack
                    && !"modpack".equals(targetDetail.projectType);

            if (shouldInstallDeps) {
                ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, 0, R.string.global_waiting);
                PojavApplication.sExecutorService.execute(() -> {
                    try {
                        for (ModDetail.ModDependency dep : missingDeps) {
                            String depTitle = mDepTitleCache.get(dep.projectId);
                            if (depTitle == null) {
                                depTitle = (mModpackApi instanceof CommonApi) ? ((CommonApi) mModpackApi).getModTitle(targetDetail.apiSource, dep.projectId) : mModpackApi.getModTitle(dep.projectId);
                                if (depTitle == null || depTitle.isEmpty()) depTitle = dep.projectId;
                                if (!depTitle.equals(dep.projectId)) mDepTitleCache.put(dep.projectId, depTitle);
                            }
                            if (isNameInstalled(depTitle) || isNameInstalled(dep.projectId)) continue;
                            ModItem depItem = new ModItem(targetDetail.apiSource, false, "mod", dep.projectId, depTitle, "", "");
                            ModDetail depDetail = mModpackApi.getModDetails(depItem);
                            if (depDetail != null && depDetail.versionNames != null && depDetail.versionNames.length > 0) {
                                int depVersionIndex = findBestVersionIndex(depDetail);
                                mModpackApi.installModpack(depDetail, depVersionIndex);
                            }
                        }
                        mModpackApi.installModpack(targetDetail, pos);
                        refreshInstalledFiles();
                    } catch (IOException e) {
                        Tools.showErrorRemote(appContext, R.string.modpack_install_download_failed, e);
                    }
                });
            } else {
                ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, 0, R.string.global_waiting);
                PojavApplication.sExecutorService.execute(() -> {
                    try {
                        mModpackApi.installModpack(targetDetail, pos);
                        refreshInstalledFiles();
                    } catch (IOException e) {
                        Tools.showErrorRemote(appContext, R.string.modpack_install_download_failed, e);
                    }
                });
            }
        }

        private String joinStrings(String[] arr) {
            if (arr == null || arr.length == 0) return "";
            StringBuilder sb = new StringBuilder();
            for (String s : arr) {
                if (s != null && !s.isEmpty()) {
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(s);
                }
            }
            return sb.toString();
        }

        private int findBestVersionIndex(ModDetail detail) {
            if (detail == null || detail.versionNames == null || detail.versionNames.length == 0) {
                return 0;
            }
            Instance inst = Instances.loadSelectedInstance();
            if (inst == null) {
                return 0;
            }
            String targetMcVersion = inst.getMinecraftVersion();
            String targetLoader = inst.getModLoaderType();

            if (targetMcVersion == null || targetMcVersion.isEmpty()) {
                return 0;
            }

            int bestIndex = 0;
            int highestScore = -1;
            String lowerTargetMc = targetMcVersion.toLowerCase();

            for (int i = 0; i < detail.versionNames.length; i++) {
                int score = 0;
                String vName = detail.versionNames[i] != null ? detail.versionNames[i].toLowerCase() : "";
                String mcName = detail.mcVersionNames != null && i < detail.mcVersionNames.length && detail.mcVersionNames[i] != null
                        ? detail.mcVersionNames[i].toLowerCase() : "";
                String fName = detail.fileNames != null && i < detail.fileNames.length && detail.fileNames[i] != null
                        ? detail.fileNames[i].toLowerCase() : "";

                // Check MC Version (prefer structured mcVersionsPerVersion[i] when available)
                String[] mcVersions = detail.mcVersionsPerVersion != null && i < detail.mcVersionsPerVersion.length
                        ? detail.mcVersionsPerVersion[i] : null;
                if (mcVersions != null && mcVersions.length > 0) {
                    boolean exactMc = false;
                    boolean partialMc = false;
                    for (String mc : mcVersions) {
                        if (mc == null) continue;
                        String lowerMc = mc.toLowerCase();
                        if (lowerMc.equals(lowerTargetMc)) {
                            exactMc = true;
                            break;
                        } else if (lowerMc.startsWith(lowerTargetMc) || (lowerTargetMc.contains(".") && lowerMc.contains(lowerTargetMc))) {
                            partialMc = true;
                        }
                    }
                    if (exactMc) {
                        score += 25;
                    } else if (partialMc) {
                        score += 10;
                    } else {
                        score -= 10;
                    }
                } else {
                    if (mcName.equals(lowerTargetMc)) {
                        score += 20;
                    } else if (vName.contains(lowerTargetMc) || fName.contains(lowerTargetMc)) {
                        score += 15;
                    } else if (mcName.startsWith(lowerTargetMc) || (lowerTargetMc.contains(".") && mcName.contains(lowerTargetMc))) {
                        score += 8;
                    }
                }

                // Check Loader compatibility (prefer structured loadersPerVersion[i] when available)
                if (targetLoader != null && !targetLoader.isEmpty()) {
                    String lowerLoader = targetLoader.toLowerCase();
                    String[] loaders = detail.loadersPerVersion != null && i < detail.loadersPerVersion.length
                            ? detail.loadersPerVersion[i] : null;
                    if (loaders != null && loaders.length > 0) {
                        boolean exactLoader = false;
                        for (String loader : loaders) {
                            if (loader != null && loader.toLowerCase().equals(lowerLoader)) {
                                exactLoader = true;
                                break;
                            }
                        }
                        if (exactLoader) {
                            score += 15;
                        } else {
                            score -= 15;
                        }
                    } else {
                        boolean hasLoaderMatch = containsLoader(vName, lowerLoader) || containsLoader(fName, lowerLoader);
                        if (hasLoaderMatch) {
                            score += 10;
                        }

                        // Check for mismatched loaders
                        String[] otherLoaders = new String[]{"fabric", "forge", "neoforge", "quilt"};
                        for (String other : otherLoaders) {
                            if (!other.equals(lowerLoader)) {
                                // If it mentions another loader and does NOT mention target loader
                                if ((containsLoader(vName, other) || containsLoader(fName, other)) && !hasLoaderMatch) {
                                    score -= 12;
                                }
                            }
                        }
                    }
                }

                if (score > highestScore) {
                    highestScore = score;
                    bestIndex = i;
                }
            }

            return highestScore > 0 ? bestIndex : 0;
        }

        private boolean containsLoader(String text, String loader) {
            if (text == null || loader == null || loader.isEmpty()) return false;
            if ("forge".equals(loader)) {
                return text.replace("neoforge", "").contains("forge");
            }
            return text.contains(loader);
        }

        private void openDetailedView() {
            mExtendedLayout.setVisibility(View.VISIBLE);
            mDescription.setMaxLines(99);

            // We need to align to the longer section
            int futureBottom = mDescription.getBottom() + Tools.mesureTextviewHeight(mDescription) - mDescription.getHeight();
            ConstraintLayout.LayoutParams params = (ConstraintLayout.LayoutParams) mExtendedLayout.getLayoutParams();
            params.topToBottom = futureBottom > mIconView.getBottom() ? R.id.mod_body_textview : R.id.mod_thumbnail_imageview;
            mExtendedLayout.setLayoutParams(params);
        }

        private void closeDetailedView(){
            mExtendedLayout.setVisibility(View.GONE);
            mDescription.setMaxLines(3);
        }

        private void setDetailedStateDefault() {
            setInstallEnabled(false);
            mExtendedSpinner.setAdapter(mLoadingAdapter);
            mExtendedErrorTextView.setVisibility(View.GONE);
            if (mExtendedCompatTextView != null) {
                mExtendedCompatTextView.setVisibility(View.GONE);
                mExtendedCompatTextView.setText("");
            }
            if (mExtendedDepsTextView != null) {
                mExtendedDepsTextView.setVisibility(View.GONE);
                mExtendedDepsTextView.setText("");
            }
            if (mExtendedButton != null) {
                mExtendedButton.setText("Install");
            }
            openDetailedView();
        }

        private boolean hasExtended(){
            return mExtendedLayout != null;
        }

        private boolean isExtended(){
            return hasExtended() && mExtendedLayout.getVisibility() == View.VISIBLE;
        }

        private int getSourceDrawable(int apiSource) {
            switch (apiSource) {
                case Constants.SOURCE_CURSEFORGE:
                    return R.drawable.ic_curseforge;
                case Constants.SOURCE_MODRINTH:
                    return R.drawable.ic_modrinth;
                default:
                    throw new RuntimeException("Unknown API source");
            }
        }

        private void setInstallEnabled(boolean enabled) {
            mInstallEnabled = enabled;
            updateInstallButtonState();
        }

        private void updateInstallButtonState() {
            if(mExtendedButton != null)
                mExtendedButton.setEnabled(mInstallEnabled && !mTasksRunning);
        }
    }

    /**
     * The view holder used to hold the progress bar at the end of the list
     */
    private static class LoadingViewHolder extends RecyclerView.ViewHolder {
        public LoadingViewHolder(View view) {
            super(view);
        }
    }

    private class SearchApiTask implements SelfReferencingFuture.FutureInterface {
        private final SearchFilters mSearchFilters;
        private final SearchResult mPreviousResult;

        private SearchApiTask(SearchFilters searchFilters, SearchResult previousResult) {
            this.mSearchFilters = searchFilters;
            this.mPreviousResult = previousResult;
        }

        @SuppressLint("NotifyDataSetChanged")
        @Override
        public void run(Future<?> myFuture) {
            SearchResult result = mModpackApi.searchMod(mSearchFilters, mPreviousResult);
            ModItem[] resultModItems = result != null ? result.results : null;
            if(resultModItems != null && resultModItems.length != 0 && mPreviousResult != null) {
                ModItem[] newModItems = new ModItem[resultModItems.length + mModItems.length];
                System.arraycopy(mModItems, 0, newModItems, 0, mModItems.length);
                System.arraycopy(resultModItems, 0, newModItems, mModItems.length, resultModItems.length);
                resultModItems = newModItems;
            }
            ModItem[] finalModItems = resultModItems;
            Tools.runOnUiThread(() -> {
                if(myFuture.isCancelled()) return;
                mTaskInProgress = null;
                if(finalModItems == null) {
                    if(mPreviousResult != null) {
                        mLastPage = true;
                        notifyItemRemoved(mModItems.length);
                        mSearchResultCallback.onSearchFinished();
                        return;
                    }
                    mModItems = MOD_ITEMS_EMPTY;
                    notifyDataSetChanged();
                    mSearchResultCallback.onSearchError(SearchResultCallback.ERROR_INTERNAL);
                    return;
                }else if(finalModItems.length == 0) {
                    if(mPreviousResult != null) {
                        mLastPage = true;
                        notifyItemRemoved(mModItems.length);
                        mSearchResultCallback.onSearchFinished();
                        return;
                    }
                    mModItems = MOD_ITEMS_EMPTY;
                    notifyDataSetChanged();
                    mSearchResultCallback.onSearchError(SearchResultCallback.ERROR_NO_RESULTS);
                    return;
                }else{
                    mSearchResultCallback.onSearchFinished();
                }
                mCurrentResult = result;
                if(mPreviousResult != null) {
                    int prevLength = mModItems.length;
                    int newItemsCount = finalModItems.length - prevLength;
                    mModItems = finalModItems;
                    if(newItemsCount > 0) {
                        notifyItemChanged(prevLength);
                        notifyItemRangeInserted(prevLength + 1, newItemsCount);
                    }
                }else {
                    mModItems = finalModItems;
                    notifyDataSetChanged();
                }
            });
        }
    }

    public interface SearchResultCallback {
        int ERROR_INTERNAL = 0;
        int ERROR_NO_RESULTS = 1;
        void onSearchFinished();
        void onSearchError(int error);
    }
}
