package net.kdt.pojavlaunch.utils;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.fragments.LocalLoginFragment;
import net.kdt.pojavlaunch.fragments.MainMenuFragment;
import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.instances.Instances;
import net.kdt.pojavlaunch.tasks.AsyncAssetManager;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

import git.artdeell.mojo.R;

/**
 * Privacy-safe, on-device skin manager for offline/local accounts. Stores the chosen skin on the
 * phone and generates a CrazeLocalSkin resource pack that replaces the default player skins.
 * The screen itself lives in {@link LocalSkinDialog}.
 */
public final class LocalSkinManager {
    private static final String TAG = "LocalSkinManager";
    private static final String PICKER_TAG = "craze_local_skin_picker";
    private static final String SKIN_DIR = "local_skins";
    private static final String SKIN_FILE = "current_skin.png";
    private static final String PACK_NAME = "CrazeLocalSkin";
    private static final String[] DEFAULT_SKIN_NAMES = {
            "steve", "alex", "ari", "efe", "kai", "makena", "noor", "sunny", "zuri"
    };
    // Legacy 64x32 -> 64x64 limb copies: {x, y, xOffset, yOffset, width, height}, each mirrored on X.
    private static final int[][] LEGACY_COPIES = {
            {4, 16, 16, 32, 4, 4}, {8, 16, 16, 32, 4, 4}, {0, 20, 24, 32, 4, 12},
            {4, 20, 16, 32, 4, 12}, {8, 20, 8, 32, 4, 12}, {12, 20, 16, 32, 4, 12},
            {44, 16, -8, 32, 4, 4}, {48, 16, -8, 32, 4, 4}, {40, 20, 0, 32, 4, 12},
            {44, 20, -8, 32, 4, 12}, {48, 20, -16, 32, 4, 12}, {52, 20, -8, 32, 4, 12}
    };

    private static final WeakHashMap<FragmentActivity, Boolean> sAttached = new WeakHashMap<>();

    private LocalSkinManager() {}

    public static void attachToLauncher(@NonNull FragmentActivity activity) {
        if (Boolean.TRUE.equals(sAttached.get(activity))) return;
        sAttached.put(activity, Boolean.TRUE);

        activity.getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                new FragmentManager.FragmentLifecycleCallbacks() {
                    @Override
                    public void onFragmentViewCreated(@NonNull FragmentManager fm, @NonNull Fragment f,
                                                      @NonNull View v, @Nullable Bundle savedInstanceState) {
                        if (f instanceof LocalLoginFragment) {
                            View btn = v.findViewById(R.id.local_skin_button);
                            if (btn != null) btn.setOnClickListener(c -> showSkinDialog(activity));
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
        btn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        btn.setContentDescription("Local Skin");
        updateHomeButtonIcon(activity, btn);
        btn.setOnClickListener(v -> showSkinDialog(activity));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.setMarginStart(dp(activity, 6));
        row.addView(btn, lp);
    }

    static void updateHomeButtonIcon(@NonNull Context context, @NonNull ImageButton btn) {
        File skin = getSavedSkinFile(context);
        if (skin.isFile()) {
            Bitmap head = renderHeadPreview(skin, dp(context, 22));
            if (head != null) {
                btn.clearColorFilter();
                int pad = dp(context, 7);
                btn.setPadding(pad, pad, pad, pad);
                btn.setImageBitmap(head);
                return;
            }
        }
        int pad = dp(context, 8);
        btn.setPadding(pad, pad, pad, pad);
        btn.setImageResource(R.drawable.ic_craze_palette);
        btn.setColorFilter(ContextCompat.getColor(context, R.color.craze_accent));
    }

    public static void showSkinDialog(@NonNull FragmentActivity activity) {
        LocalSkinDialog.show(activity);
    }

    static void launchSkinPicker(@NonNull FragmentActivity activity, @NonNull Runnable onUpdated) {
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
                Toast.makeText(activity, "Skin saved. It applies when you launch the game.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private static boolean installSkinFromUri(@NonNull Context context, @NonNull Uri uri) {
        Bitmap bitmap = null;
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is != null) bitmap = BitmapFactory.decodeStream(is);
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
            // Modern versions expect 64x64 default skins, so upgrade legacy 64x32 ones first.
            if (h == 32) {
                Bitmap upgraded = upgradeLegacySkin(bitmap);
                bitmap.recycle();
                bitmap = upgraded;
            }
            File saved = getSavedSkinFile(context);
            File parent = saved.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try (FileOutputStream fos = new FileOutputStream(saved)) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos);
            }
            writeResourcePack(context, saved);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Failed to save local skin", e);
            Toast.makeText(context, "Failed to save skin: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            return false;
        } finally {
            bitmap.recycle();
        }
    }

    @NonNull
    private static Bitmap upgradeLegacySkin(@NonNull Bitmap src) {
        Bitmap out = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        new Canvas(out).drawBitmap(src, 0, 0, null);
        for (int[] c : LEGACY_COPIES) {
            for (int i = 0; i < c[4]; i++) {
                for (int j = 0; j < c[5]; j++) {
                    out.setPixel(c[0] + c[2] + (c[4] - 1 - i), c[1] + c[3] + j, src.getPixel(c[0] + i, c[1] + j));
                }
            }
        }
        return out;
    }

    @Nullable
    private static File selectedInstanceDir() {
        try {
            Instance selected = Instances.loadSelectedInstance();
            if (selected != null) return selected.getGameDirectory();
        } catch (Throwable t) {
            Log.w(TAG, "Failed to resolve selected instance game directory", t);
        }
        return null;
    }

    @NonNull
    private static List<File> collectGameDirectories() {
        List<File> dirs = new ArrayList<>();
        File instDir = selectedInstanceDir();
        if (instDir != null) dirs.add(instDir);
        String gameHome = Tools.DIR_GAME_HOME;
        if (gameHome != null && !gameHome.isEmpty()) {
            File rootDir = new File(gameHome);
            if (!dirs.contains(rootDir)) dirs.add(rootDir);
            File dotMc = new File(rootDir, ".minecraft");
            if (dotMc.isDirectory() && !dirs.contains(dotMc)) dirs.add(dotMc);
        }
        return dirs;
    }

    private static void writeResourcePack(@NonNull Context context, @NonNull File skinFile) throws Exception {
        Instance selected = Instances.loadSelectedInstance();
        File instDir = selected != null ? selected.getGameDirectory() : null;
        String mcVersion = selected != null ? selected.getMinecraftVersion() : null;
        if (instDir != null && !new File(instDir, "options.txt").isFile()) {
            // Create the real default options first; a bare options.txt would block them.
            AsyncAssetManager.extractDefaultSettings(context, instDir);
        }
        for (File gameDir : collectGameDirectories()) {
            writePackAt(new File(gameDir, "resourcepacks/" + PACK_NAME), skinFile, mcVersion);
            enablePackInOptions(new File(gameDir, "options.txt"), mcVersion);
        }
    }

    private static void writePackAt(@NonNull File packDir, @NonNull File skinFile, @Nullable String mcVersion) throws Exception {
        if (!packDir.exists()) packDir.mkdirs();
        String mcmeta = buildPackMcMeta(mcVersion);
        try (FileOutputStream fos = new FileOutputStream(new File(packDir, "pack.mcmeta"))) {
            fos.write(mcmeta.getBytes(StandardCharsets.UTF_8));
        }
        // Legacy 1.8 - 1.19.2 paths
        writeSkinTarget(packDir, "assets/minecraft/textures/entity/steve.png", skinFile);
        writeSkinTarget(packDir, "assets/minecraft/textures/entity/alex.png", skinFile);
        // Modern 1.19.3 - 26.x wide & slim default skin paths
        for (String name : DEFAULT_SKIN_NAMES) {
            writeSkinTarget(packDir, "assets/minecraft/textures/entity/player/wide/" + name + ".png", skinFile);
            writeSkinTarget(packDir, "assets/minecraft/textures/entity/player/slim/" + name + ".png", skinFile);
        }
    }

    /** Build a pack.mcmeta appropriate for the target Minecraft version. */
    private static String buildPackMcMeta(@Nullable String mcVersion) {
        int[] v = parseVersion(mcVersion);
        boolean modern = v[0] > 1 || (v[0] == 1 && v[1] >= 20 && v[2] >= 2);   // 1.20.2+
        boolean veryModern = v[0] > 1 || (v[0] == 1 && v[1] >= 21 && v[2] >= 9); // 1.21.9+

        StringBuilder sb = new StringBuilder("{\n  \"pack\": {");
        if (veryModern) {
            // 1.21.9+: supported_formats removed; min_format/max_format required
            sb.append("\"min_format\": 1,\n    \"max_format\": 999");
        } else if (modern) {
            // 1.20.2 - 1.21.8: pack_format + supported_formats
            sb.append("\"pack_format\": 15,\n    \"supported_formats\": [1, 999]");
        } else {
            // Pre-1.20.2: pack_format only; use 1 for widest compatibility
            sb.append("\"pack_format\": 1");
        }
        sb.append(",\n    \"description\": \"CrazeLauncher Local Offline Skin\"\n  }\n}\n");
        return sb.toString();
    }

    /** Parse "1.20.1" into [major, minor, patch]; missing parts default to 0. */
    private static int[] parseVersion(@Nullable String v) {
        int[] out = {1, 0, 0};
        if (v == null) return out;
        String[] parts = v.split("\\.");
        for (int i = 0; i < Math.min(parts.length, 3); i++) {
            try { out[i] = Integer.parseInt(parts[i]); } catch (NumberFormatException ignored) {}
        }
        return out;
    }

    private static void writeSkinTarget(@NonNull File packDir, @NonNull String rel, @NonNull File skinFile) throws Exception {
        File out = new File(packDir, rel);
        File parent = out.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        copyFile(skinFile, out);
    }

    /**
     * Adds the pack to options.txt using the correct name form for the target version:
     * 1.13+ lists folder packs as "file/Name", 1.8-1.12 list them as plain "Name".
     * Never creates the file. Writes only one form, never both at once.
     */
    private static void enablePackInOptions(@NonNull File optionsFile, @Nullable String mcVersion) {
        try {
            if (!optionsFile.isFile()) return;
            int[] v = parseVersion(mcVersion);
            boolean modern = v[0] > 1 || (v[0] == 1 && v[1] >= 13);
            String entry = modern ? ("\"file/" + PACK_NAME + "\"") : ("\"" + PACK_NAME + "\"");
            String other = modern ? ("\"" + PACK_NAME + "\"") : ("\"file/" + PACK_NAME + "\"");
            StringBuilder sb = new StringBuilder();
            boolean hasLine = false;
            boolean updated = false;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(
                    new FileInputStream(optionsFile), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (line.startsWith("resourcePacks:")) {
                        hasLine = true;
                        int close = line.lastIndexOf(']');
                        if (close > 0) {
                            // Remove both forms first, then add only the correct one.
                            String base = removeEntries(line.substring(0, close), entry, other).trim();
                            String sep = base.endsWith("[") ? "" : ",";
                            line = base + sep + entry + "]";
                            updated = true;
                        }
                    } else {
                        // Strip the wrong-form entry if it lingers elsewhere.
                        if (line.contains(other)) {
                            line = removeEntries(line, other);
                            updated = true;
                        }
                    }
                    sb.append(line).append('\n');
                }
            }
            if (!hasLine) {
                sb.append("resourcePacks:[\"vanilla\",").append(entry).append("]\n");
                updated = true;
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

    private static String removeEntries(String line, String... entries) {
        for (String entry : entries) {
            line = line.replace("," + entry, "").replace(entry + ",", "").replace(entry, "");
        }
        return line;
    }

    private static void disablePackInOptions(@NonNull File optionsFile) {
        try {
            if (!optionsFile.isFile()) return;
            String modern = "\"file/" + PACK_NAME + "\"";
            String legacy = "\"" + PACK_NAME + "\"";
            StringBuilder sb = new StringBuilder();
            boolean changed = false;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(
                    new FileInputStream(optionsFile), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (line.contains(modern) || line.contains(legacy)) {
                        line = removeEntries(line, modern, legacy);
                        changed = true;
                    }
                    sb.append(line).append('\n');
                }
            }
            if (changed) {
                try (FileOutputStream fos = new FileOutputStream(optionsFile)) {
                    fos.write(sb.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Unable to remove resource pack from options.txt", e);
        }
    }

    static void clearLocalSkin(@NonNull Context context) {
        File saved = getSavedSkinFile(context);
        if (saved.exists()) saved.delete();
        for (File gameDir : collectGameDirectories()) {
            deleteDir(new File(gameDir, "resourcepacks/" + PACK_NAME));
            disablePackInOptions(new File(gameDir, "options.txt"));
        }
    }

    @Nullable
    static Bitmap renderHeadPreview(@NonNull File skinFile, int targetPx) {
        Bitmap raw = BitmapFactory.decodeFile(skinFile.getAbsolutePath());
        if (raw == null) return null;
        try {
            Bitmap out = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            Paint paint = new Paint();
            paint.setFilterBitmap(false);
            paint.setAntiAlias(false);
            Rect dst = new Rect(0, 0, targetPx, targetPx);
            canvas.drawBitmap(raw, new Rect(8, 8, 16, 16), dst, paint);
            if (raw.getWidth() >= 48 && raw.getHeight() >= 16) {
                canvas.drawBitmap(raw, new Rect(40, 8, 48, 16), dst, paint);
            }
            return out;
        } finally {
            raw.recycle();
        }
    }

    @Nullable
    static Bitmap renderBodyPreview(@NonNull File skinFile, int targetW, int targetH) {
        Bitmap raw = BitmapFactory.decodeFile(skinFile.getAbsolutePath());
        if (raw == null) return null;
        try {
            Bitmap small = Bitmap.createBitmap(16, 32, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(small);
            Paint p = new Paint();
            p.setFilterBitmap(false);
            p.setAntiAlias(false);
            // Base layers: head, torso, right arm, right leg
            c.drawBitmap(raw, new Rect(8, 8, 16, 16), new Rect(4, 0, 12, 8), p);
            c.drawBitmap(raw, new Rect(20, 20, 28, 32), new Rect(4, 8, 12, 20), p);
            c.drawBitmap(raw, new Rect(44, 20, 48, 32), new Rect(0, 8, 4, 20), p);
            c.drawBitmap(raw, new Rect(4, 20, 8, 32), new Rect(4, 20, 8, 32), p);
            if (raw.getHeight() >= 64) {
                // Left limbs + overlay layers
                c.drawBitmap(raw, new Rect(36, 52, 40, 64), new Rect(12, 8, 16, 20), p);
                c.drawBitmap(raw, new Rect(20, 52, 24, 64), new Rect(8, 20, 12, 32), p);
                c.drawBitmap(raw, new Rect(40, 8, 48, 16), new Rect(4, 0, 12, 8), p);
                c.drawBitmap(raw, new Rect(20, 36, 28, 48), new Rect(4, 8, 12, 20), p);
                c.drawBitmap(raw, new Rect(44, 36, 48, 48), new Rect(0, 8, 4, 20), p);
                c.drawBitmap(raw, new Rect(52, 52, 56, 64), new Rect(12, 8, 16, 20), p);
                c.drawBitmap(raw, new Rect(4, 36, 8, 48), new Rect(4, 20, 8, 32), p);
                c.drawBitmap(raw, new Rect(4, 52, 8, 64), new Rect(8, 20, 12, 32), p);
            } else {
                c.drawBitmap(raw, new Rect(44, 20, 48, 32), new Rect(12, 8, 16, 20), p);
                c.drawBitmap(raw, new Rect(4, 20, 8, 32), new Rect(8, 20, 12, 32), p);
                c.drawBitmap(raw, new Rect(40, 8, 48, 16), new Rect(4, 0, 12, 8), p);
            }
            Bitmap scaled = Bitmap.createScaledBitmap(small, targetW, targetH, false);
            small.recycle();
            return scaled;
        } finally {
            raw.recycle();
        }
    }

    @NonNull
    static File getSavedSkinFile(@NonNull Context context) {
        return new File(new File(context.getFilesDir(), SKIN_DIR), SKIN_FILE);
    }

    private static void copyFile(@NonNull File src, @NonNull File dst) throws Exception {
        byte[] buf = new byte[8192];
        try (FileInputStream fis = new FileInputStream(src);
             FileOutputStream fos = new FileOutputStream(dst)) {
            int n;
            while ((n = fis.read(buf)) > 0) fos.write(buf, 0, n);
        }
    }

    private static void deleteDir(@NonNull File dir) {
        if (!dir.exists()) return;
        File[] children = dir.listFiles();
        if (children != null) for (File c : children) deleteDir(c);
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
