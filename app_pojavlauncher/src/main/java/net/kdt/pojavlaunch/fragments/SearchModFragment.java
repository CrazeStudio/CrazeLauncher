package net.kdt.pojavlaunch.fragments;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kdt.mcgui.ProgressLayout;

import git.artdeell.mojo.R;

import net.kdt.pojavlaunch.PojavApplication;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.instances.Instances;
import net.kdt.pojavlaunch.modloaders.modpacks.ModItemAdapter;
import net.kdt.pojavlaunch.modloaders.modpacks.api.CommonApi;
import net.kdt.pojavlaunch.modloaders.modpacks.api.ModpackApi;
import net.kdt.pojavlaunch.modloaders.modpacks.models.SearchFilters;
import net.kdt.pojavlaunch.profiles.VersionSelectorDialog;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;
import net.kdt.pojavlaunch.progresskeeper.TaskCountListener;
import net.kdt.pojavlaunch.utils.CrazeAnimationUtils;

import org.apache.commons.io.IOUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public class SearchModFragment extends Fragment implements ModItemAdapter.SearchResultCallback {

    public static final String TAG = "SearchModFragment";
    public static final String ARG_PROJECT_TYPE = "ARG_PROJECT_TYPE";
    public static final String ARG_IS_MODPACK = "ARG_IS_MODPACK";
    private EditText mSearchEditText;
    private ImageButton mFilterButton;
    private RecyclerView mRecyclerview;
    private ModItemAdapter mModItemAdapter;
    private ProgressBar mSearchProgressBar;
    private TextView mStatusTextView;
    private ColorStateList mDefaultTextColor;
    private ModpackApi modpackApi;

    private TextView mChipModpack;
    private TextView mChipMod;
    private TextView mChipResourcepack;
    private TextView mChipShader;
    private TextView mChipWorld;

    private final SearchFilters mSearchFilters;

    private Button mImportButton;
    private TextView mFilterBadge;
    private TextView mLoaderBadge;
    private View mVersionCard;
    private View mLoaderCard;
    private View mRefreshBtn;
    private View mFilterClear;
    private TextView mBrowseHeaderTitle;
    private TextView mBrowseHeaderSubtitle;
    private boolean mIsLandscape;
    private TaskCountListener mTaskCountListener;

    ActivityResultLauncher<String> mImportLauncher = registerForActivityResult(new ActivityResultContracts.GetContent(),
            uri -> {
                if (uri == null) return;
                Context context = getContext();
                if (context == null) return;
                ContentResolver contentResolver = context.getContentResolver();
                PojavApplication.sExecutorService.execute(() -> performLocalInstall(uri, context, contentResolver));
            });

    public void performLocalInstall(Uri uri, Context context, ContentResolver contentResolver) {
        String fileName = Tools.getFileName(context, uri);
        if (fileName == null) return;
        File outFile = new File(Tools.DIR_CACHE, (fileName.toLowerCase().endsWith(".mrpack") || fileName.toLowerCase().endsWith(".zip") ? fileName : fileName + ".cf"));
        ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, R.string.multirt_progress_caching);
        try (InputStream inputStream = contentResolver.openInputStream(uri);
             OutputStream outputStream = new FileOutputStream(outFile)) {
            if (inputStream == null) return;
            IOUtils.copy(inputStream, outputStream);
            outputStream.flush();
        } catch (IOException e) {
            Tools.showErrorRemote("Error", e);
            ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
            return;
        }
        try {
            modpackApi.installLocalModpack(fileName, outFile, null);
        } catch (IOException e) {
            Tools.showErrorRemote("Error", e);
        } finally {
            outFile.delete();
            ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
        }
    }

    public SearchModFragment(){
        super(R.layout.fragment_mod_search);
        mSearchFilters = new SearchFilters();
        mSearchFilters.isModpack = true;
        mSearchFilters.projectType = "modpack";
    }

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        modpackApi = new CommonApi(context.getString(R.string.curseforge_api_key));
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        Bundle args = getArguments();
        if(args != null) {
            if(args.containsKey(ARG_PROJECT_TYPE)) {
                mSearchFilters.projectType = args.getString(ARG_PROJECT_TYPE);
            }
            if(args.containsKey(ARG_IS_MODPACK)) {
                mSearchFilters.isModpack = args.getBoolean(ARG_IS_MODPACK, true);
            }
        }

        autoDetectInstanceFilters(mSearchFilters.projectType);

        mModItemAdapter = new ModItemAdapter(getResources(), modpackApi, this);
        ProgressKeeper.addTaskCountListener(mModItemAdapter);
        mSearchEditText = view.findViewById(R.id.search_mod_edittext);
        mSearchProgressBar = view.findViewById(R.id.search_mod_progressbar);
        mRecyclerview = view.findViewById(R.id.search_mod_list);
        mStatusTextView = view.findViewById(R.id.search_mod_status_text);
        mFilterButton = view.findViewById(R.id.search_mod_filter);

        mChipModpack = view.findViewById(R.id.chip_type_modpack);
        mChipMod = view.findViewById(R.id.chip_type_mod);
        mChipResourcepack = view.findViewById(R.id.chip_type_resourcepack);
        mChipShader = view.findViewById(R.id.chip_type_shader);
        mChipWorld = view.findViewById(R.id.chip_type_world);

        setupChips();

        mDefaultTextColor = mStatusTextView.getTextColors();

        mFilterBadge = view.findViewById(R.id.search_mod_filter_badge);
        mLoaderBadge = view.findViewById(R.id.search_mod_loader_badge);
        mVersionCard = view.findViewById(R.id.search_mod_version_card);
        mLoaderCard = view.findViewById(R.id.search_mod_loader_card);
        mRefreshBtn = view.findViewById(R.id.search_mod_refresh_btn);
        mFilterClear = view.findViewById(R.id.search_mod_filter_clear);
        mBrowseHeaderTitle = view.findViewById(R.id.browse_header_title);
        mBrowseHeaderSubtitle = view.findViewById(R.id.browse_header_subtitle);

        if (mVersionCard != null) {
            CrazeAnimationUtils.attachTouchFeedback(mVersionCard);
            mVersionCard.setOnClickListener(v -> displayFilterDialog());
        }
        if (mLoaderCard != null) {
            CrazeAnimationUtils.attachTouchFeedback(mLoaderCard);
            mLoaderCard.setOnClickListener(v -> displayFilterDialog());
        }
        if (mRefreshBtn != null) {
            CrazeAnimationUtils.attachTouchFeedback(mRefreshBtn);
            mRefreshBtn.setOnClickListener(v -> searchMods(mSearchEditText != null ? mSearchEditText.getText().toString() : ""));
        }

        if (mFilterClear != null) {
            CrazeAnimationUtils.attachTouchFeedback(mFilterClear);
            mFilterClear.setOnClickListener(v -> {
                mSearchFilters.mcVersion = "";
                mSearchFilters.modLoader = null;
                updateFilterBadge();
                searchMods(mSearchEditText != null ? mSearchEditText.getText().toString() : "");
            });
        }

        mIsLandscape = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        Context ctx = getContext();
        if (ctx != null) {
            float density = ctx.getResources().getDisplayMetrics().density;
            int widthDp = Math.round(ctx.getResources().getDisplayMetrics().widthPixels / density);
            int spanCount = mIsLandscape && widthDp >= 720 ? 2 : 1;
            if (spanCount > 1) {
                mRecyclerview.setLayoutManager(new androidx.recyclerview.widget.GridLayoutManager(ctx, spanCount));
            } else {
                mRecyclerview.setLayoutManager(new LinearLayoutManager(ctx));
            }
        }
        mRecyclerview.setAdapter(mModItemAdapter);

        if (mSearchEditText != null) {
            mSearchEditText.setOnEditorActionListener((v, actionId, event) -> {
                searchMods(mSearchEditText.getText().toString());
                mSearchEditText.clearFocus();
                return false;
            });
        }

        if (mFilterButton != null) {
            CrazeAnimationUtils.attachTouchFeedback(mFilterButton);
            mFilterButton.setOnClickListener(v -> displayFilterDialog());
        }
        mImportButton = view.findViewById(R.id.mineButton_import_local_modpack);
        if (mImportButton != null) {
            CrazeAnimationUtils.attachTouchFeedback(mImportButton);
            mImportButton.setOnClickListener(v -> mImportLauncher.launch("*/*"));
        }
        mTaskCountListener = taskCount -> {
            Activity act = getActivity();
            if (act != null) {
                act.runOnUiThread(() -> {
                    if (mImportButton != null) {
                        mImportButton.setEnabled(taskCount == 0);
                    }
                });
            }
            return false;
        };
        ProgressKeeper.addTaskCountListener(mTaskCountListener);

        updateFilterBadge();
        updateHeaderLabels(mSearchFilters.projectType);
        searchMods(null);
    }

    private void autoDetectInstanceFilters(String type) {
        if (!"mod".equals(type) && !"resourcepack".equals(type) && !"shader".equals(type)) return;
        Instance inst = Instances.loadSelectedInstance();
        if (inst == null) return;
        if (mSearchFilters.mcVersion == null || mSearchFilters.mcVersion.isEmpty()) {
            String mcVer = inst.getMinecraftVersion();
            if (mcVer != null && !mcVer.isEmpty()) {
                mSearchFilters.mcVersion = mcVer;
            }
        }
        if ("mod".equals(type) && (mSearchFilters.modLoader == null || mSearchFilters.modLoader.isEmpty())) {
            String loader = inst.getModLoaderType();
            if (loader != null && !loader.isEmpty()
                    && !"vanilla".equalsIgnoreCase(loader)
                    && !"optifine".equalsIgnoreCase(loader)) {
                mSearchFilters.modLoader = loader.toLowerCase();
            }
        }
    }

    private void setupChips() {
        if (mChipModpack == null) return;

        CrazeAnimationUtils.attachTouchFeedback(mChipModpack);
        CrazeAnimationUtils.attachTouchFeedback(mChipMod);
        CrazeAnimationUtils.attachTouchFeedback(mChipResourcepack);
        CrazeAnimationUtils.attachTouchFeedback(mChipShader);
        if (mChipWorld != null) CrazeAnimationUtils.attachTouchFeedback(mChipWorld);

        mChipModpack.setOnClickListener(v -> selectType("modpack"));
        mChipMod.setOnClickListener(v -> selectType("mod"));
        mChipResourcepack.setOnClickListener(v -> selectType("resourcepack"));
        mChipShader.setOnClickListener(v -> selectType("shader"));
        if (mChipWorld != null) mChipWorld.setOnClickListener(v -> selectType("world"));

        updateChipVisuals();
    }

    private void selectType(String type) {
        mSearchFilters.projectType = type;
        mSearchFilters.isModpack = "modpack".equals(type);
        if (!"mod".equals(type)) {
            mSearchFilters.modLoader = null;
        }
        autoDetectInstanceFilters(type);
        updateChipVisuals();
        updateFilterBadge();
        updateHeaderLabels(type);
        searchMods(mSearchEditText != null ? mSearchEditText.getText().toString() : "");
    }

    private void updateFilterBadge() {
        String ver = mSearchFilters.mcVersion;
        String loader = mSearchFilters.modLoader;
        boolean hasVer = ver != null && !ver.isEmpty();
        boolean hasLoader = loader != null && !loader.isEmpty();
        String formattedLoader = hasLoader
                ? ("neoforge".equalsIgnoreCase(loader) ? "NeoForge" : Character.toUpperCase(loader.charAt(0)) + loader.substring(1))
                : "All Loaders";

        if (mLoaderBadge != null) {
            if (mFilterBadge != null) {
                mFilterBadge.setText(hasVer ? ver : "All Versions");
                mFilterBadge.setTextColor(Color.parseColor(hasVer ? "#00E5A0" : "#9AA4B2"));
            }
            mLoaderBadge.setText(formattedLoader);
            mLoaderBadge.setTextColor(Color.parseColor(hasLoader ? "#00E5A0" : "#CBD5E1"));
        } else if (mFilterBadge != null) {
            Context context = mFilterBadge.getContext();
            if (hasVer || hasLoader) {
                StringBuilder sb = new StringBuilder();
                if (hasVer) sb.append(ver);
                if (hasVer && hasLoader) sb.append(" \u2022 ");
                if (hasLoader) sb.append(formattedLoader);
                mFilterBadge.setText(sb.toString());
                mFilterBadge.setTextColor(ContextCompat.getColor(context, R.color.craze_accent_dark));
            } else {
                mFilterBadge.setText("All Versions");
                mFilterBadge.setTextColor(ContextCompat.getColor(context, R.color.craze_text_muted));
            }
        }

        if (mFilterClear != null) {
            mFilterClear.setVisibility((hasVer || hasLoader) ? View.VISIBLE : View.GONE);
        }
    }

    private void updateHeaderLabels(String type) {
        if (mBrowseHeaderTitle != null) {
            String title;
            switch (type != null ? type : "modpack") {
                case "mod":
                    title = "EXPLORE MODS";
                    break;
                case "resourcepack":
                    title = "RESOURCE PACKS";
                    break;
                case "shader":
                    title = "SHADERS";
                    break;
                case "world":
                    title = "WORLDS & MAPS";
                    break;
                default:
                    title = "EXPLORE MODPACKS";
                    break;
            }
            mBrowseHeaderTitle.setText(title);
        }
        if (mBrowseHeaderSubtitle != null) {
            mBrowseHeaderSubtitle.setText("Tap any item to view & install");
        }
    }

    private void updateChipVisuals() {
        String current = mSearchFilters.projectType != null ? mSearchFilters.projectType : "modpack";
        setChipStyle(mChipModpack, "modpack".equals(current));
        setChipStyle(mChipMod, "mod".equals(current));
        setChipStyle(mChipResourcepack, "resourcepack".equals(current));
        setChipStyle(mChipShader, "shader".equals(current));
        setChipStyle(mChipWorld, "world".equals(current));

        if (mImportButton != null) {
            mImportButton.setVisibility("modpack".equals(current) ? View.VISIBLE : View.GONE);
        }
    }

    private void setChipStyle(TextView chip, boolean isSelected) {
        if (chip == null) return;
        if (isSelected) {
            float density = chip.getResources().getDisplayMetrics().density;
            GradientDrawable pill = new GradientDrawable();
            pill.setColor(Color.parseColor("#1F00E5A0"));
            pill.setStroke(Math.max(1, Math.round(density)), Color.parseColor("#00E5A0"));
            pill.setCornerRadius(16f * density);
            chip.setBackground(pill);
            chip.setTextColor(Color.parseColor("#FFFFFF"));
            chip.setTypeface(null, android.graphics.Typeface.BOLD);
        } else {
            chip.setBackground(null);
            chip.setTextColor(Color.parseColor("#8B95A5"));
            chip.setTypeface(null, android.graphics.Typeface.NORMAL);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        ProgressKeeper.removeTaskCountListener(mModItemAdapter);
        if (mTaskCountListener != null) {
            ProgressKeeper.removeTaskCountListener(mTaskCountListener);
        }
    }

    @Override
    public void onSearchFinished() {
        if (mSearchProgressBar != null) mSearchProgressBar.setVisibility(View.GONE);
        if (mStatusTextView != null) mStatusTextView.setVisibility(View.GONE);
    }

    @Override
    public void onSearchError(int error) {
        if (mSearchProgressBar != null) mSearchProgressBar.setVisibility(View.GONE);
        if (mStatusTextView != null) {
            mStatusTextView.setVisibility(View.VISIBLE);
            switch (error) {
                case ERROR_INTERNAL:
                    mStatusTextView.setTextColor(ContextCompat.getColor(mStatusTextView.getContext(), R.color.craze_danger));
                    mStatusTextView.setText(R.string.search_modpack_error);
                    break;
                case ERROR_NO_RESULTS:
                    if (mDefaultTextColor != null) mStatusTextView.setTextColor(mDefaultTextColor);
                    mStatusTextView.setText(R.string.search_modpack_no_result);
                    break;
            }
        }
    }

    private void searchMods(String name) {
        if (mSearchProgressBar != null) mSearchProgressBar.setVisibility(View.VISIBLE);
        mSearchFilters.name = name == null ? "" : name;
        if (mModItemAdapter != null) mModItemAdapter.performSearchQuery(mSearchFilters);
    }

    private void displayFilterDialog() {
        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setView(R.layout.dialog_mod_filters)
                .create();

        dialog.setOnShowListener(dialogInterface -> {
            TextView mSelectedVersion = dialog.findViewById(R.id.search_mod_selected_mc_version_textview);
            Button mSelectVersionButton = dialog.findViewById(R.id.search_mod_mc_version_button);
            Button mApplyButton = dialog.findViewById(R.id.search_mod_apply_filters);
            View mClearButton = dialog.findViewById(R.id.search_mod_clear_filters);
            Spinner loaderSpinner = dialog.findViewById(R.id.search_mod_loader_spinner);
            String[] loaders = new String[]{"All Loaders", "Fabric", "Forge", "NeoForge", "Quilt"};
            if (loaderSpinner != null) {
                ArrayAdapter<String> loaderAdapter = new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_item, loaders);
                loaderAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                loaderSpinner.setAdapter(loaderAdapter);
                if (mSearchFilters.modLoader != null) {
                    for (int i = 1; i < loaders.length; i++) {
                        if (loaders[i].equalsIgnoreCase(mSearchFilters.modLoader)) {
                            loaderSpinner.setSelection(i);
                            break;
                        }
                    }
                }
            }

            if (mSelectVersionButton == null || mSelectedVersion == null || mApplyButton == null) return;

            if (mClearButton != null) {
                mClearButton.setOnClickListener(v -> {
                    mSelectedVersion.setText("");
                    if (loaderSpinner != null) loaderSpinner.setSelection(0);
                });
            }

            mSelectVersionButton.setOnClickListener(v -> VersionSelectorDialog.open(v.getContext(), true, (id, snapshot) -> mSelectedVersion.setText(id)));
            mSelectedVersion.setText(mSearchFilters.mcVersion != null ? mSearchFilters.mcVersion : "");

            mApplyButton.setOnClickListener(v -> {
                mSearchFilters.mcVersion = mSelectedVersion.getText().toString();
                if (loaderSpinner != null) {
                    int pos = loaderSpinner.getSelectedItemPosition();
                    mSearchFilters.modLoader = pos > 0 ? loaders[pos].toLowerCase() : null;
                }
                updateFilterBadge();
                searchMods(mSearchEditText != null ? mSearchEditText.getText().toString() : "");
                dialogInterface.dismiss();
            });
        });

        dialog.show();
    }
}
