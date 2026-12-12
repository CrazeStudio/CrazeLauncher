package net.kdt.pojavlaunch.utils;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import java.io.File;

import git.artdeell.mojo.R;

/** The local skin screen: interactive 3D preview on the left, steps and actions on the right. */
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

    private static TextView button(FragmentActivity a, int height, int topMargin, ViewGroup parent) {
        TextView b = new TextView(a);
        b.setGravity(Gravity.CENTER);
        b.setTextSize(13f);
        b.setTypeface(null, Typeface.BOLD);
        b.setClickable(true);
        b.setFocusable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(a, height));
        lp.topMargin = dp(a, topMargin);
        parent.addView(b, lp);
        return b;
    }

    static void show(@NonNull FragmentActivity a) {
        if (a.isFinishing() || a.isDestroyed()) return;
        int primary = ContextCompat.getColor(a, R.color.craze_text_primary);
        int muted = ContextCompat.getColor(a, R.color.craze_text_muted);

        ScrollView scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.bg_craze_home_panel);
        root.setPadding(dp(a, 18), dp(a, 14), dp(a, 18), dp(a, 18));
        scroll.addView(root);

        // Header: title + status pill + close
        LinearLayout header = new LinearLayout(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(header);
        LinearLayout titles = new LinearLayout(a);
        titles.setOrientation(LinearLayout.VERTICAL);
        header.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        titles.addView(text(a, "Local Skin 3D", 17f, primary, true));
        TextView status = text(a, "", 12f, muted, true);
        titles.addView(status);
        TextView close = text(a, "Close", 12f, ContextCompat.getColor(a, R.color.craze_text_secondary), true);
        close.setBackgroundResource(R.drawable.bg_craze_chip_unselected);
        close.setPadding(dp(a, 12), dp(a, 7), dp(a, 12), dp(a, 7));
        header.addView(close);

        LinearLayout body = new LinearLayout(a);
        body.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(-1, -2);
        bodyLp.topMargin = dp(a, 14);
        root.addView(body, bodyLp);

        // Left: interactive 3D skin stage
        LinearLayout previewCard = new LinearLayout(a);
        previewCard.setOrientation(LinearLayout.VERTICAL);
        previewCard.setGravity(Gravity.CENTER);
        GradientDrawable stage = new GradientDrawable();
        stage.setColor(0xFF14161B);
        stage.setCornerRadius(dp(a, 16));
        stage.setStroke(dp(a, 1), ContextCompat.getColor(a, R.color.craze_border));
        previewCard.setBackground(stage);
        previewCard.setPadding(dp(a, 10), dp(a, 10), dp(a, 10), dp(a, 10));
        body.addView(previewCard, new LinearLayout.LayoutParams(dp(a, 184), -2));

        Skin3DView preview = new Skin3DView(a);
        previewCard.addView(preview, new LinearLayout.LayoutParams(dp(a, 152), dp(a, 196)));

        TextView dims = text(a, "", 10.5f, muted, false);
        dims.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dimsLp = new LinearLayout.LayoutParams(-2, -2);
        dimsLp.topMargin = dp(a, 6);
        previewCard.addView(dims, dimsLp);

        // Right: how it works + actions
        LinearLayout right = new LinearLayout(a);
        right.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, -2, 1);
        rightLp.setMarginStart(dp(a, 16));
        body.addView(right, rightLp);

        right.addView(text(a, "1  Pick a 64x64 or 64x32 PNG", 12.5f, primary, false));
        TextView s2 = text(a, "2  Drag the 3D model to inspect all sides", 12.5f, primary, false);
        s2.setPadding(0, dp(a, 6), 0, dp(a, 6));
        right.addView(s2);
        right.addView(text(a, "Shown for offline accounts. Stays on this phone.", 11.5f, muted, false));

        TextView choose = button(a, 44, 14, right);
        choose.setTextColor(ContextCompat.getColor(a, R.color.craze_on_accent));
        choose.setBackgroundResource(R.drawable.bg_craze_play_btn);
        TextView clear = button(a, 40, 8, right);
        clear.setText("Remove skin");
        clear.setBackgroundResource(R.drawable.bg_craze_edit_btn);

        Runnable refresh = () -> {
            File skin = LocalSkinManager.getSavedSkinFile(a);
            boolean has = skin.isFile();
            Bitmap raw = has ? BitmapFactory.decodeFile(skin.getAbsolutePath()) : null;
            boolean slim = raw != null && LocalSkinManager.isSlimSkin(raw);
            preview.setSkinBitmap(raw, slim);
            if (raw != null) raw.recycle();
            if (has) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(skin.getAbsolutePath(), o);
                dims.setText(o.outWidth + "x" + o.outHeight + " \u2022 " + (slim ? "Slim" : "Classic") + " \u2022 Drag 3D");
            } else {
                dims.setText("Default skin \u2022 Drag 3D");
            }
            status.setText(has ? "Custom skin active" : "Using the default skin");
            status.setTextColor(has ? ACCENT : muted);
            choose.setText(has ? "Change skin" : "Choose skin");
            clear.setEnabled(has);
            clear.setAlpha(has ? 1f : 0.4f);
            clear.setTextColor(ContextCompat.getColor(a, has ? R.color.craze_danger : R.color.craze_text_muted));
            View home = a.findViewById(R.id.local_skin_button);
            if (home instanceof ImageButton) LocalSkinManager.updateHomeButtonIcon(a, (ImageButton) home);
        };
        refresh.run();

        AlertDialog dialog = new AlertDialog.Builder(a).setView(scroll).create();
        dialog.setOnShowListener(d -> preview.onResume());
        dialog.setOnDismissListener(d -> preview.onPause());
        close.setOnClickListener(v -> dialog.dismiss());
        choose.setOnClickListener(v -> LocalSkinManager.launchSkinPicker(a, refresh));
        clear.setOnClickListener(v -> {
            LocalSkinManager.clearLocalSkin(a);
            refresh.run();
            Toast.makeText(a, "Skin removed", Toast.LENGTH_SHORT).show();
        });
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            int screen = a.getResources().getDisplayMetrics().widthPixels;
            dialog.getWindow().setLayout(Math.min(dp(a, 560), screen - dp(a, 24)), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }
}
