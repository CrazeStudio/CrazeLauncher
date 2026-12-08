package net.kdt.pojavlaunch.utils;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.fragments.LocalLoginFragment;
import net.kdt.pojavlaunch.fragments.MainMenuFragment;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.WeakHashMap;

import git.artdeell.mojo.R;

/**
 * Privacy-safe, on-device skin manager for offline/local accounts.
 * Stores the user's chosen 64x64 or 64x32 PNG skin privately on the phone,
 * renders a crisp head preview, and generates a local CrazeLocalSkin resource
 * pack so the skin appears in-game without sending any data off the device.
 */
public final class LocalSkinManager {
    private static final String TAG = "LocalSkinManager";
    private static final String PICKER_TAG = "craze_local_skin_picker";
    private static final String SKIN_DIR = "local_skins";
    private static final String SKIN_FILE = "current_skin.png";
    private static final String PACK_NAME = "CrazeLocalSkin";

    private static final WeakHashMap<FragmentActivity, Boolean> sAttached = new WeakHashMap<>();

    private LocalSkinManager() {}

    public static void attachToLauncher(@NonNull FragmentActivity activity) {
        if (Boolean.TRUE.equals(sAttached.get(activity))) return;
        sAttached.put(activity, Boolean.TRUE);

        activity.getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                new FragmentManager.FragmentLifecycleCallbacks() {
                    @Override
                    public void onFragmentViewCreated(
                            @NonNull FragmentManager fm,
                            @NonNull Fragment f,
                            @NonNull View v,
                            @Nullable Bundle savedInstanceState) {
                        if (f instanceof LocalLoginFragment) {
                            View btn = v.findViewById(R.id.local_skin_button);
                            if (btn != null) {
                                btn.setOnClickListener(clicked -> showSkinDialog(activity));
                            }
                        } else if (f instanceof MainMenuFragment) {
                            attachHomeSkinButton(activity, v);
                        }
                    }
                }, false);
    }

    private static void attachHomeSkinButton(@NonNull FragmentActivity activity, @NonNull View homeRoot) {
        View spinner = homeRoot.findViewById(R.id.account_spinner);
        if (spinner == null || !(spinner.getParent() instanceof ViewGroup)) return;
        ViewGroup row = (ViewGroup) spinner.getParent();
        if (row.findViewById(R.id.local_skin_button) != null) return;

        int size = dp(activity, 36);
        ImageButton btn = new ImageButton(activity);
        btn.setId(R.id.local_skin_button);
        btn.setBackgroundResource(R.drawable.bg_craze_edit_btn);
        btn.setImageResource(R.drawable.ic_craze_palette);
        btn.setColorFilter(ContextCompat.getColor(activity, R.color.craze_accent));
        btn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int pad = dp(activity, 8);
        btn.setPadding(pad, pad, pad, pad);
        btn.setContentDescription("Local Skin");
        btn.setOnClickListener(v -> showSkinDialog(activity));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.setMarginStart(dp(activity, 6));
        row.addView(btn, lp);
    }

    public static void showSkinDialog(@NonNull FragmentActivity activity) {
        if (activity.isFinishing() || activity.isDestroyed()) return;

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = dp(activity, 18);
        root.setPadding(pad, dp(activity, 12), pad, dp(activity, 8));

        ImageView preview = new ImageView(activity);
        int previewSize = dp(activity, 72);
        LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(previewSize, previewSize);
        preview.setLayoutParams(previewLp);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(preview);

        TextView status = new TextView(activity);
        status.setGravity(Gravity.CENTER);
        status.setTextSize(13f);
        status.setTextColor(ContextCompat.getColor(activity, R.color.craze_text_secondary));
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusLp.topMargin = dp(activity, 12);
        root.addView(status, statusLp);

        TextView note = new TextView(activity);
        note.setGravity(Gravity.CENTER);
        note.setTextSize(11.5f);
        note.setTextColor(ContextCompat.getColor(activity, R.color.craze_text_muted));
        note.setText("Stored privately on your phone. Applied locally in-game via the CrazeLocalSkin resource pack.");
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        noteLp.topMargin = dp(activity, 6);
        root.addView(note, noteLp);

        Runnable refreshUi = () -> {
            File skin = getSavedSkinFile(activity);
            if (skin.isFile()) {
                Bitmap head = renderHeadPreview(skin, previewSize);
                if (head != null) {
                    preview.setImageBitmap(head);
                } else {
                    preview.setImageResource(R.drawable.ic_auth_local);
                }
                status.setText("Custom local skin active");
            } else {
                preview.setImageResource(R.drawable.ic_auth_local);
                status.setText("No custom skin set (using default Steve/Alex)");
            }
        };
        refreshUi.run();

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Offline / Local Skin")
                .setView(root)
                .setPositiveButton("Choose PNG", (d, w) -> launchSkinPicker(activity, refreshUi))
                .setNegativeButton("Clear Skin", (d, w) -> {
                    clearLocalSkin(activity);
                    Toast.makeText(activity, "Local skin cleared", Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton("Close", null)
                .create();
        dialog.show();
    }

    private static void launchSkinPicker(@NonNull FragmentActivity activity, @NonNull Runnable onUpdated) {
        FragmentManager fm = activity.getSupportFragmentManager();
        PickerFragment existing = (PickerFragment) fm.findFragmentByTag(PICKER_TAG);
        if (existing == null) {
            existing = new PickerFragment();
            fm.beginTransaction().add(existing, PICKER_TAG).commitNowAllowingStateLoss();
        }
        existing.pick(uri -> {
            if (uri == null) return;
            if (installSkinFromUri(activity, uri)) {
                onUpdated.run();
                Toast.makeText(activity, "Local skin saved & applied!", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private static boolean installSkinFromUri(@NonNull Context context, @NonNull Uri uri) {
        Bitmap bitmap = null;
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is != null) {
                bitmap = BitmapFactory.decodeStream(is);
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to read skin URI", e);
        }

        if (bitmap == null) {
            Toast.makeText(context, "Could not read image file", Toast.LENGTH_SHORT).show();
            return false;
        }

        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        if (w != 64 || (h != 64 && h != 32)) {
            bitmap.recycle();
            Toast.makeText(context, "Invalid skin size (" + w + "x" + h + "). Use a 64x64 or 64x32 PNG.", Toast.LENGTH_LONG).show();
            return false;
        }

        try {
            File saved = getSavedSkinFile(context);
            File parent = saved.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();

            try (FileOutputStream fos = new FileOutputStream(saved)) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos);
            }
            writeResourcePack(saved);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Failed to save local skin", e);
            Toast.makeText(context, "Failed to save skin: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            return false;
        } finally {
            bitmap.recycle();
        }
    }

    private static void writeResourcePack(@NonNull File skinFile) throws Exception {
        String gameHome = Tools.DIR_GAME_HOME;
        if (gameHome == null || gameHome.isEmpty()) return;

        File rootDir = new File(gameHome);
        writePackAt(new File(rootDir, "resourcepacks/" + PACK_NAME), skinFile);
        enablePackInOptions(new File(rootDir, "options.txt"));

        File dotMc = new File(rootDir, ".minecraft");
        if (dotMc.isDirectory()) {
            writePackAt(new File(dotMc, "resourcepacks/" + PACK_NAME), skinFile);
            enablePackInOptions(new File(dotMc, "options.txt"));
        }
    }

    private static void writePackAt(@NonNull File packDir, @NonNull File skinFile) throws Exception {
        if (!packDir.exists()) packDir.mkdirs();

        String mcmeta = "{\n"
                + "  \"pack\": {\n"
                + "    \"pack_format\": 15,\n"
                + "    \"supported_formats\": [1, 64],\n"
                + "    \"description\": \"CrazeLauncher Local Offline Skin\"\n"
                + "  }\n"
                + "}\n";
        try (FileOutputStream fos = new FileOutputStream(new File(packDir, "pack.mcmeta"))) {
            fos.write(mcmeta.getBytes(StandardCharsets.UTF_8));
        }

        String[] targets = {
                "assets/minecraft/textures/entity/steve.png",
                "assets/minecraft/textures/entity/alex.png",
                "assets/minecraft/textures/entity/player/wide/steve.png",
                "assets/minecraft/textures/entity/player/slim/alex.png"
        };
        for (String rel : targets) {
            File out = new File(packDir, rel);
            File parent = out.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            copyFile(skinFile, out);
        }
    }

    private static void enablePackInOptions(@NonNull File optionsFile) {
        if (!optionsFile.isFile()) return;
        try {
            StringBuilder sb = new StringBuilder();
            boolean updated = false;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(
                    new FileInputStream(optionsFile), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (line.startsWith("resourcePacks:") && !line.contains("file/" + PACK_NAME)) {
                        int closeIdx = line.lastIndexOf(']');
                        if (closeIdx > 0) {
                            String before = line.substring(0, closeIdx).trim();
                            String sep = before.endsWith("[") ? "" : ",";
                            line = before + sep + "\"file/" + PACK_NAME + "\"]";
                            updated = true;
                        }
                    }
                    sb.append(line).append('\n');
                }
            }
            if (updated) {
                try (FileOutputStream fos = new FileOutputStream(optionsFile)) {
                    fos.write(sb.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Unable to auto-enable resource pack in options.txt", e);
        }
    }

    private static void clearLocalSkin(@NonNull Context context) {
        File saved = getSavedSkinFile(context);
        if (saved.exists()) saved.delete();

        String gameHome = Tools.DIR_GAME_HOME;
        if (gameHome != null && !gameHome.isEmpty()) {
            deleteDir(new File(gameHome, "resourcepacks/" + PACK_NAME));
            deleteDir(new File(gameHome, ".minecraft/resourcepacks/" + PACK_NAME));
        }
    }

    @Nullable
    private static Bitmap renderHeadPreview(@NonNull File skinFile, int targetPx) {
        Bitmap raw = BitmapFactory.decodeFile(skinFile.getAbsolutePath());
        if (raw == null) return null;
        try {
            Bitmap out = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            Rect dst = new Rect(0, 0, targetPx, targetPx);
            canvas.drawBitmap(raw, new Rect(8, 8, 16, 16), dst, null);
            if (raw.getWidth() >= 48 && raw.getHeight() >= 16) {
                canvas.drawBitmap(raw, new Rect(40, 8, 48, 16), dst, null);
            }
            return out;
        } finally {
            raw.recycle();
        }
    }

    @NonNull
    private static File getSavedSkinFile(@NonNull Context context) {
        return new File(new File(context.getFilesDir(), SKIN_DIR), SKIN_FILE);
    }

    private static void copyFile(@NonNull File src, @NonNull File dst) throws Exception {
        byte[] buf = new byte[8192];
        try (FileInputStream fis = new FileInputStream(src);
             FileOutputStream fos = new FileOutputStream(dst)) {
            int n;
            while ((n = fis.read(buf)) > 0) {
                fos.write(buf, 0, n);
            }
        }
    }

    private static void deleteDir(@NonNull File dir) {
        if (!dir.exists()) return;
        File[] children = dir.listFiles();
        if (children != null) {
            for (File c : children) deleteDir(c);
        }
        dir.delete();
    }

    private static int dp(@NonNull Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    public interface UriCallback {
        void onUri(@Nullable Uri uri);
    }

    public static final class PickerFragment extends Fragment {
        private UriCallback mCallback;
        private final ActivityResultLauncher<String[]> mLauncher =
                registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                    if (mCallback != null) {
                        UriCallback cb = mCallback;
                        mCallback = null;
                        cb.onUri(uri);
                    }
                });

        public void pick(@NonNull UriCallback callback) {
            mCallback = callback;
            mLauncher.launch(new String[]{"image/png", "image/*"});
        }
    }
}
