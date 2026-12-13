package net.kdt.pojavlaunch.utils;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import net.kdt.pojavlaunch.authenticator.accounts.Account;

import java.io.File;

import git.artdeell.mojo.R;

/**
 * Landscape-friendly Skins & Capes 3D dialog: interactive 3D skin + cape preview on the left,
 * online account override toggle, Microsoft profile sync, and Marketplace launcher on the right.
 */
final class LocalSkinDialog {
    private static final int ACCENT = 0xFF00E5A0;

    private LocalSkinDialog() {}

    private static int dp(FragmentActivity a, int v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }

    private static TextView text(FragmentActivity a, String s, float size, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    private static TextView button(FragmentActivity a, int height, ViewGroup parent, LinearLayout.LayoutParams lp) {
        TextView b = new TextView(a);
        b.setGravity(Gravity.CENTER);
        b.setTextSize(12.5f);
        b.setTypeface(null, Typeface.BOLD);
        b.setClickable(true);
        b.setFocusable(true);
        lp.height = dp(a, height);
        parent.addView(b, lp);
        return b;
    }

    @Nullable
    private static Account getActiveAccount(@NonNull FragmentActivity a) {
        View v = a.findViewById(R.id.account_spinner);
        if (!(v instanceof Spinner)) return null;
        Object item = ((Spinner) v).getSelectedItem();
        if (item instanceof Account) {
            Account acc = (Account) item;
            if (acc.authType != null && acc.username != null && !acc.username.isEmpty()) {
                return acc;
            }
        }
        return null;
    }

    static void show(@NonNull FragmentActivity a) {
        if (a.isFinishing() || a.isDestroyed()) return;
        int primary = ContextCompat.getColor(a, R.color.craze_text_primary);
        int secondary = ContextCompat.getColor(a, R.color.craze_text_secondary);
        int muted = ContextCompat.getColor(a, R.color.craze_text_muted);

        Account activeAccount = getActiveAccount(a);
        String accountLabel = "Local / Offline";
        if (activeAccount != null && !activeAccount.isLocal()) {
            String typeName = activeAccount.isMicrosoftAccount() ? "Microsoft"
                    : activeAccount.isElyByAccount() ? "Ely.by" : "Online";
            accountLabel = typeName + " \u2022 " + activeAccount.username;
        }

        ScrollView scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.bg_craze_home_panel);
        root.setPadding(dp(a, 16), dp(a, 12), dp(a, 16), dp(a, 14));
        scroll.addView(root);

        // Header
        LinearLayout header = new LinearLayout(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(header);

        LinearLayout titles = new LinearLayout(a);
        titles.setOrientation(LinearLayout.VERTICAL);
        header.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        titles.addView(text(a, "Skins & Capes 3D", 16.5f, primary, true));
        TextView status = text(a, accountLabel, 11.5f, ACCENT, true);
        titles.addView(status);

        TextView close = text(a, "Close", 12f, secondary, true);
        close.setBackgroundResource(R.drawable.bg_craze_chip_unselected);
        close.setPadding(dp(a, 12), dp(a, 6), dp(a, 12), dp(a, 6));
        header.addView(close);

        // 2-pane landscape body
        LinearLayout body = new LinearLayout(a);
        body.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(-1, -2);
        bodyLp.topMargin = dp(a, 10);
        root.addView(body, bodyLp);

        // Left: 3D preview stage
        LinearLayout previewCard = new LinearLayout(a);
        previewCard.setOrientation(LinearLayout.VERTICAL);
        previewCard.setGravity(Gravity.CENTER);
        GradientDrawable stage = new GradientDrawable();
        stage.setColor(0xFF14161B);
        stage.setCornerRadius(dp(a, 14));
        stage.setStroke(dp(a, 1), ContextCompat.getColor(a, R.color.craze_border));
        previewCard.setBackground(stage);
        previewCard.setPadding(dp(a, 8), dp(a, 8), dp(a, 8), dp(a, 8));
        body.addView(previewCard, new LinearLayout.LayoutParams(dp(a, 174), -2));

        Skin3DView preview = new Skin3DView(a);
        previewCard.addView(preview, new LinearLayout.LayoutParams(dp(a, 148), dp(a, 186)));

        final boolean[] backView = {false};
        LinearLayout previewTools = new LinearLayout(a);
        previewTools.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(-1, -2);
        ptLp.topMargin = dp(a, 6);
        previewCard.addView(previewTools, ptLp);

        TextView flipBtn = text(a, "Flip 3D", 11f, ACCENT, true);
        flipBtn.setBackgroundResource(R.drawable.bg_craze_chip_unselected);
        flipBtn.setPadding(dp(a, 10), dp(a, 4), dp(a, 10), dp(a, 4));
        flipBtn.setClickable(true);
        flipBtn.setFocusable(true);
        flipBtn.setOnClickListener(v -> {
            backView[0] = !backView[0];
            preview.setCameraAngle(backView[0] ? 195f : 24f, -10f);
        });
        previewTools.addView(flipBtn);

        ImageView capeThumb = new ImageView(a);
        capeThumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
        capeThumb.setVisibility(View.GONE);
        LinearLayout.LayoutParams ctLp = new LinearLayout.LayoutParams(dp(a, 24), dp(a, 38));
        ctLp.setMarginStart(dp(a, 8));
        previewTools.addView(capeThumb, ctLp);

        TextView dims = text(a, "", 10.5f, muted, false);
        dims.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dimsLp = new LinearLayout.LayoutParams(-2, -2);
        dimsLp.topMargin = dp(a, 4);
        previewCard.addView(dims, dimsLp);

        // Right: controls
        LinearLayout right = new LinearLayout(a);
        right.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, -2, 1);
        rightLp.setMarginStart(dp(a, 14));
        body.addView(right, rightLp);

        right.addView(text(a, "Pick PNG files or browse the open-source Marketplace. Drag 3D to inspect cape & skin.", 11.5f, muted, false));

        CheckBox overrideBox = new CheckBox(a);
        overrideBox.setText("Override Microsoft / Ely.by skin & cape");
        overrideBox.setTextSize(12f);
        overrideBox.setTextColor(primary);
        overrideBox.setChecked(LocalSkinManager.isOverrideOnlineSkin(a));
        LinearLayout.LayoutParams chkLp = new LinearLayout.LayoutParams(-1, -2);
        chkLp.topMargin = dp(a, 6);
        right.addView(overrideBox, chkLp);
        overrideBox.setOnCheckedChangeListener((btn, checked) -> LocalSkinManager.setOverrideOnlineSkin(a, checked));

        // Row 1: Choose Skin | Choose Cape
        LinearLayout row1 = new LinearLayout(a);
        LinearLayout.LayoutParams r1Lp = new LinearLayout.LayoutParams(-1, -2);
        r1Lp.topMargin = dp(a, 8);
        right.addView(row1, r1Lp);

        LinearLayout.LayoutParams halfLeft = new LinearLayout.LayoutParams(0, 0, 1);
        halfLeft.setMarginEnd(dp(a, 6));
        TextView chooseSkin = button(a, 40, row1, halfLeft);
        chooseSkin.setTextColor(ContextCompat.getColor(a, R.color.craze_on_accent));
        chooseSkin.setBackgroundResource(R.drawable.bg_craze_play_btn);

        LinearLayout.LayoutParams halfRight = new LinearLayout.LayoutParams(0, 0, 1);
        TextView chooseCape = button(a, 40, row1, halfRight);
        chooseCape.setTextColor(primary);
        chooseCape.setBackgroundResource(R.drawable.bg_craze_chip_unselected);

        // Row 2: Marketplace
        LinearLayout.LayoutParams mktLp = new LinearLayout.LayoutParams(-1, 0);
        mktLp.topMargin = dp(a, 8);
        TextView marketplaceBtn = button(a, 40, right, mktLp);
        marketplaceBtn.setText("Skin & Cape Marketplace");
        marketplaceBtn.setTextColor(ACCENT);
        marketplaceBtn.setBackgroundResource(R.drawable.bg_craze_chip_selected);

        // Row 3: Remove Skin | Remove Cape
        LinearLayout row3 = new LinearLayout(a);
        LinearLayout.LayoutParams r3Lp = new LinearLayout.LayoutParams(-1, -2);
        r3Lp.topMargin = dp(a, 8);
        right.addView(row3, r3Lp);

        LinearLayout.LayoutParams rmLeft = new LinearLayout.LayoutParams(0, 0, 1);
        rmLeft.setMarginEnd(dp(a, 6));
        TextView clearSkin = button(a, 36, row3, rmLeft);
        clearSkin.setText("Remove Skin");
        clearSkin.setBackgroundResource(R.drawable.bg_craze_edit_btn);

        LinearLayout.LayoutParams rmRight = new LinearLayout.LayoutParams(0, 0, 1);
        TextView clearCape = button(a, 36, row3, rmRight);
        clearCape.setText("Remove Cape");
        clearCape.setBackgroundResource(R.drawable.bg_craze_edit_btn);

        // Optional Row 4: Sync to Microsoft Account
        TextView syncMsBtn = null;
        if (activeAccount != null && activeAccount.isMicrosoftAccount()) {
            LinearLayout.LayoutParams syncLp = new LinearLayout.LayoutParams(-1, 0);
            syncLp.topMargin = dp(a, 8);
            syncMsBtn = button(a, 36, right, syncLp);
            syncMsBtn.setText("Sync Skin to Microsoft Profile");
            syncMsBtn.setTextColor(primary);
            syncMsBtn.setBackgroundResource(R.drawable.bg_craze_chip_unselected);
        }

        final TextView finalSyncMsBtn = syncMsBtn;
        final String finalAccountLabel = accountLabel;
        Runnable refresh = () -> {
            File skin = LocalSkinManager.getSavedSkinFile(a);
            File cape = LocalSkinManager.getSavedCapeFile(a);
            boolean hasSkin = skin.isFile();
            boolean hasCape = cape.isFile();

            Bitmap rawSkin = hasSkin ? BitmapFactory.decodeFile(skin.getAbsolutePath()) : null;
            Bitmap rawCape = hasCape ? BitmapFactory.decodeFile(cape.getAbsolutePath()) : null;
            boolean slim = rawSkin != null && LocalSkinManager.isSlimSkin(rawSkin);
            preview.setSkinAndCape(rawSkin, slim, rawCape);
            if (hasCape && rawCape != null) {
                capeThumb.setImageBitmap(LocalSkinManager.renderCapeFront(rawCape, dp(a, 24), dp(a, 38)));
                capeThumb.setVisibility(View.VISIBLE);
            } else {
                capeThumb.setImageBitmap(null);
                capeThumb.setVisibility(View.GONE);
            }
            if (rawSkin != null) rawSkin.recycle();
            if (rawCape != null) rawCape.recycle();

            overrideBox.setChecked(LocalSkinManager.isOverrideOnlineSkin(a));

            if (hasSkin) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(skin.getAbsolutePath(), o);
                dims.setText(o.outWidth + "x" + o.outHeight + " \u2022 " + (slim ? "Slim" : "Classic")
                        + (hasCape ? " \u2022 Cape" : "") + " \u2022 Drag 3D");
            } else {
                dims.setText((hasCape ? "Default skin \u2022 Cape active" : "Default skin") + " \u2022 Drag 3D");
            }

            String stateDesc = (hasSkin && hasCape) ? "Custom skin & cape active"
                    : hasSkin ? "Custom skin active"
                    : hasCape ? "Custom cape active"
                    : "No custom override";
            status.setText(finalAccountLabel + "  \u2022  " + stateDesc);

            chooseSkin.setText(hasSkin ? "Change Skin" : "Choose Skin");
            chooseCape.setText(hasCape ? "Change Cape" : "Choose Cape");

            clearSkin.setEnabled(hasSkin);
            clearSkin.setAlpha(hasSkin ? 1f : 0.4f);
            clearSkin.setTextColor(ContextCompat.getColor(a, hasSkin ? R.color.craze_danger : R.color.craze_text_muted));

            clearCape.setEnabled(hasCape);
            clearCape.setAlpha(hasCape ? 1f : 0.4f);
            clearCape.setTextColor(ContextCompat.getColor(a, hasCape ? R.color.craze_danger : R.color.craze_text_muted));

            if (finalSyncMsBtn != null) {
                finalSyncMsBtn.setEnabled(hasSkin);
                finalSyncMsBtn.setAlpha(hasSkin ? 1f : 0.45f);
            }

            View home = a.findViewById(R.id.local_skin_button);
            if (home instanceof ImageButton) LocalSkinManager.updateHomeButtonIcon(a, (ImageButton) home);
        };
        refresh.run();

        AlertDialog dialog = new AlertDialog.Builder(a).setView(scroll).create();
        close.setOnClickListener(v -> dialog.dismiss());
        chooseSkin.setOnClickListener(v -> LocalSkinManager.launchSkinPicker(a, refresh));
        chooseCape.setOnClickListener(v -> LocalSkinManager.launchCapePicker(a, () -> {
            refresh.run();
            backView[0] = true;
            preview.setCameraAngle(195f, -10f);
        }));
        marketplaceBtn.setOnClickListener(v -> SkinMarketplaceDialog.show(a, activeAccount, refresh));
        clearSkin.setOnClickListener(v -> {
            LocalSkinManager.clearLocalSkin(a);
            refresh.run();
            Toast.makeText(a, "Skin removed", Toast.LENGTH_SHORT).show();
        });
        clearCape.setOnClickListener(v -> {
            LocalSkinManager.clearLocalCape(a);
            refresh.run();
            Toast.makeText(a, "Cape removed", Toast.LENGTH_SHORT).show();
        });
        if (finalSyncMsBtn != null && activeAccount != null) {
            finalSyncMsBtn.setOnClickListener(v -> {
                File skin = LocalSkinManager.getSavedSkinFile(a);
                if (!skin.isFile()) return;
                finalSyncMsBtn.setEnabled(false);
                finalSyncMsBtn.setText("Syncing to Microsoft...");
                LocalSkinManager.uploadSkinToMicrosoftAsync(activeAccount.accessToken, skin, (ok, msg) -> {
                    finalSyncMsBtn.setEnabled(true);
                    finalSyncMsBtn.setText("Sync Skin to Microsoft Profile");
                    Toast.makeText(a, msg, ok ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show();
                });
            });
        }

        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            int screen = a.getResources().getDisplayMetrics().widthPixels;
            dialog.getWindow().setLayout(Math.min(dp(a, 600), screen - dp(a, 20)), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }
}
