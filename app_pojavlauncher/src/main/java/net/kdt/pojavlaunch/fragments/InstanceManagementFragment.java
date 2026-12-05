package net.kdt.pojavlaunch.fragments;

import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import git.artdeell.mojo.R;
import net.kdt.pojavlaunch.PojavApplication;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.instances.InstanceIconProvider;
import net.kdt.pojavlaunch.instances.Instances;
import net.kdt.pojavlaunch.utils.CrazeAnimationUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class InstanceManagementFragment extends Fragment {
    public static final String TAG = "InstanceManagementFragment";

    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private LinearLayout mInstancesContainer;
    private View mEmptyState;
    private ProgressBar mLoadingProgress;
    private TextView mStatusView;
    private int mLoadGeneration;
    private boolean mLoadInProgress;
    private boolean mPendingReload;
    private boolean mNeedsRefresh;
    private boolean mItemsAnimated;
    private CrazeAnimationUtils.Loops mEmptyLoops;

    public InstanceManagementFragment() {
        super(R.layout.fragment_instance_management);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mInstancesContainer = view.findViewById(R.id.instances_container);
        mEmptyState = view.findViewById(R.id.instances_empty);
        mLoadingProgress = view.findViewById(R.id.instance_list_progress);
        mStatusView = view.findViewById(R.id.instance_list_status);
        mItemsAnimated = false;
        mNeedsRefresh = false;

        View createCard = view.findViewById(R.id.card_create_instance_action);
        if (createCard != null) {
            CrazeAnimationUtils.attachTouchFeedback(createCard);
            createCard.setOnClickListener(v -> Tools.swapFragment(requireActivity(), ProfileTypeSelectFragment.class, ProfileTypeSelectFragment.TAG, null));
        }

        requestInstanceLoad();
        CrazeAnimationUtils.animateEntrance(view, 0);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (mNeedsRefresh) {
            mNeedsRefresh = false;
            requestInstanceLoad();
        }
        if (mEmptyLoops != null) mEmptyLoops.resume();
    }

    @Override
    public void onPause() {
        mNeedsRefresh = true;
        if (mEmptyLoops != null) mEmptyLoops.pause();
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        mLoadGeneration++;
        mLoadInProgress = false;
        mPendingReload = false;
        if (mEmptyLoops != null) {
            mEmptyLoops.cancel();
            mEmptyLoops = null;
        }
        mInstancesContainer = null;
        mEmptyState = null;
        mLoadingProgress = null;
        mStatusView = null;
        super.onDestroyView();
    }

    private void requestInstanceLoad() {
        if (mInstancesContainer == null || !isAdded()) return;
        if (mLoadInProgress) {
            mPendingReload = true;
            return;
        }

        mLoadInProgress = true;
        final int generation = ++mLoadGeneration;
        final Resources resources = requireContext().getResources();
        if (mLoadingProgress != null) mLoadingProgress.setVisibility(View.VISIBLE);
        if (mStatusView != null) {
            mStatusView.setText("Loading instances…");
            mStatusView.setVisibility(View.VISIBLE);
        }
        if (mEmptyState != null) mEmptyState.setVisibility(View.GONE);

        PojavApplication.sExecutorService.execute(() -> {
            List<InstanceRow> rows = new ArrayList<>();
            IOException failure = null;
            try {
                List<Instance> instances = Instances.loadAllInstances();
                Instance selected = Instances.loadSelectedInstance();
                if (instances.isEmpty() && selected != null) instances = Instances.loadAllInstances();

                for (Instance instance : instances) {
                    Drawable icon = InstanceIconProvider.fetchIcon(resources, instance);
                    String name = Tools.validOrNullString(instance.name);
                    if (name == null) name = instance.getInstanceRoot() != null ? instance.getInstanceRoot().getName() : "Instance";

                    String mcVersion = instance.getMinecraftVersion();
                    String loader = instance.getModLoaderType();
                    String versionText = "Minecraft " + (mcVersion != null ? mcVersion : (instance.versionId != null ? instance.versionId : "Unknown"));
                    if (loader != null && !loader.isEmpty()) versionText += " • " + loader.toUpperCase(Locale.getDefault());

                    boolean active = selected != null && selected.getInstanceRoot() != null
                            && instance.getInstanceRoot() != null
                            && selected.getInstanceRoot().equals(instance.getInstanceRoot());
                    rows.add(new InstanceRow(instance, icon, name, versionText, active));
                }
            } catch (IOException e) {
                failure = e;
            }

            final List<InstanceRow> result = rows;
            final IOException error = failure;
            mMainHandler.post(() -> {
                if (generation != mLoadGeneration || !isAdded() || mInstancesContainer == null) return;
                mLoadInProgress = false;
                if (mLoadingProgress != null) mLoadingProgress.setVisibility(View.GONE);

                if (error != null) {
                    if (mEmptyState != null) mEmptyState.setVisibility(View.GONE);
                    if (mStatusView != null) {
                        mStatusView.setText("Couldn't load instances. Try again when storage is available.");
                        mStatusView.setVisibility(View.VISIBLE);
                    }
                    Tools.showError(requireContext(), error);
                } else {
                    renderInstances(result);
                }

                if (mPendingReload) {
                    mPendingReload = false;
                    requestInstanceLoad();
                }
            });
        });
    }

    private void renderInstances(List<InstanceRow> rows) {
        if (mInstancesContainer == null) return;
        mInstancesContainer.removeAllViews();
        boolean isEmpty = rows.isEmpty();
        if (mStatusView != null) mStatusView.setVisibility(View.GONE);
        if (mEmptyState != null) {
            mEmptyState.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
            if (isEmpty && mEmptyLoops == null) {
                mEmptyLoops = CrazeAnimationUtils.startFloating(mEmptyState.findViewById(R.id.instances_empty_block));
                if (!isResumed()) mEmptyLoops.pause();
            }
        }

        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (InstanceRow row : rows) {
            View itemView = inflater.inflate(R.layout.item_instance_manage, mInstancesContainer, false);
            CrazeAnimationUtils.attachTouchFeedback(itemView);

            ImageView iconView = itemView.findViewById(R.id.instance_item_icon);
            TextView nameView = itemView.findViewById(R.id.instance_item_name);
            TextView versionView = itemView.findViewById(R.id.instance_item_version);
            TextView activeBadge = itemView.findViewById(R.id.instance_item_active_badge);
            ImageButton selectBtn = itemView.findViewById(R.id.instance_item_select_btn);
            ImageButton editBtn = itemView.findViewById(R.id.instance_item_edit_btn);
            ImageButton deleteBtn = itemView.findViewById(R.id.instance_item_delete_btn);

            if (iconView != null) iconView.setImageDrawable(row.icon);
            if (nameView != null) nameView.setText(row.name);
            if (versionView != null) versionView.setText(row.versionText);
            if (activeBadge != null) activeBadge.setVisibility(row.active ? View.VISIBLE : View.GONE);

            if (selectBtn != null) {
                selectBtn.setOnClickListener(v -> {
                    Instances.setSelectedInstance(row.instance);
                    Toast.makeText(requireContext(), "Selected active instance: " + row.name, Toast.LENGTH_SHORT).show();
                    requestInstanceLoad();
                });
            }
            if (editBtn != null) {
                editBtn.setOnClickListener(v -> {
                    Instances.setSelectedInstance(row.instance);
                    Tools.swapFragment(requireActivity(), InstanceEditorFragment.class, InstanceEditorFragment.TAG, null);
                });
            }
            if (deleteBtn != null) {
                deleteBtn.setOnClickListener(v -> new AlertDialog.Builder(requireContext())
                        .setTitle("Delete Instance")
                        .setMessage("Are you sure you want to delete '" + row.name + "'? All saved data and files inside this instance will be removed.")
                        .setPositiveButton("Delete", (dialog, which) -> deleteInstance(row.instance, row.name, deleteBtn))
                        .setNegativeButton("Cancel", null)
                        .show());
            }
            mInstancesContainer.addView(itemView);
        }

        // Preserve the remote redesign's entrance animation, staggering rows only on first display.
        if (!isEmpty && !mItemsAnimated) {
            mItemsAnimated = true;
            CrazeAnimationUtils.animateStaggeredChildren(mInstancesContainer);
        }
    }

    private void deleteInstance(Instance instance, String instanceName, ImageButton deleteButton) {
        if (deleteButton != null) deleteButton.setEnabled(false);
        PojavApplication.sExecutorService.execute(() -> {
            IOException failure = null;
            try {
                InstanceIconProvider.dropIcon(instance);
                Instances.removeInstance(instance);
            } catch (IOException e) {
                failure = e;
            }

            final IOException error = failure;
            mMainHandler.post(() -> {
                if (!isAdded() || mInstancesContainer == null) return;
                if (error != null) {
                    if (deleteButton != null) deleteButton.setEnabled(true);
                    Tools.showError(requireContext(), error);
                } else {
                    Toast.makeText(requireContext(), "Instance deleted: " + instanceName, Toast.LENGTH_SHORT).show();
                    requestInstanceLoad();
                }
            });
        });
    }

    private static class InstanceRow {
        final Instance instance;
        final Drawable icon;
        final String name;
        final String versionText;
        final boolean active;

        InstanceRow(Instance instance, Drawable icon, String name, String versionText, boolean active) {
            this.instance = instance;
            this.icon = icon;
            this.name = name;
            this.versionText = versionText;
            this.active = active;
        }
    }
}
