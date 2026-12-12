package net.kdt.pojavlaunch.utils;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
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

import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.PojavApplication;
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
 * The pack is (re)written into the instance that is about to start, see {@link #applyToGameDir}.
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
    // Arm UV block origins in 64x64 skin space: right arm, right sleeve, left arm, left sleeve.
    private static final int[][] ARM_BLOCKS = {
            {40, 16}, {40, 32}, {32, 48}, {48, 48}
    };

    private static final WeakHashMap<FragmentActivity, Boolean> sAttached = new WeakHashMap<>();
    private static final WeakHashMap<FragmentActivity, ActivityResultLauncher<String>> sPickLaunchers = new WeakHashMap<>();
    private static final WeakHashMap<FragmentActivity, Runnable> sPickCallbacks = new WeakHashMap<>();
    private LocalSkinManager() {}

    public static void attachToLauncher(@NonNull FragmentActivity activity) {
        if (Boolean.TRUE.equals(sAttached.get(activity))) return;
        sAttached.put(activity, Boolean.TRUE);

        FragmentManager fm = activity.getSupportFragmentManager();
        fm.registerFragmentLifecycleCallbacks(
                new FragmentManager.FragmentLifecycleCallbacks() {
                    @Override
                    public void onFragmentViewCreated(@NonNull FragmentManager fm, @NonNull Fragment f,
                                                      @NonNull View v, @Nullable Bundle savedInstanceState) {
                        bindFragmentSkinUi(activity, f, v);
                    }
                }, true);

        // Attach to any fragments whose views were already created before attachToLauncher ran.
        for (Fragment f : fm.getFragments()) {
            View v = f.getView();
            if (v != null) bindFragmentSkinUi(activity, f, v);
        }
    }

    private static void bindFragmentSkinUi(@NonNull FragmentActivity activity, @NonNull Fragment f, @NonNull View v) {
        if (f instanceof LocalLoginFragment) {
            View btn = v.findViewById(R.id.local_skin_button);
            if (btn != null) btn.setOnClickListener(c -> showSkinDialog(activity));
        } else if (f instanceof MainMenuFragment) {
            attachHomeSkinButton(activity, v);
        }
    }

    /**
     * Applies (or cleans up) the saved skin for the instance that is about to start. Runs
     * synchronously before the game reads options.txt, so it works for every instance and cannot
     * race with startup.
     */
    public static void applyToGameDir(@NonNull Context context, @Nullable File gameDir) {
        if (gameDir == null) return;
        File skin = getSavedSkinFile(context);
        File packDir = new File(gameDir, "resourcepacks/" + PACK_NAME);
        File optionsFile = new File(gameDir, "options.txt");
        if (!skin.isFile()) {
            deleteDir(packDir);
            disablePackInOptions(optionsFile);
            return;
        }
        try {
            writePackAt(packDir, skin);
            enablePackInOptions(optionsFile);
        } catch (Exception e) {
            Log.w(TAG, "Failed to apply local skin to " + gameDir, e);
        }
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
        try {
            sPickCallbacks.put(activity, onUpdated);
            ActivityResultLauncher<String> launcher = sPickLaunchers.get(activity);
            if (launcher == null) {
                launcher = activity.getActivityResultRegistry().register(
                        PICKER_TAG,
                        new ActivityResultContracts.GetContent(),
                        uri -> {
                            Runnable cb = sPickCallbacks.remove(activity);
                            if (uri == null) return;
                            if (installSkinFromUri(activity, uri)) {
                                if (cb != null) cb.run();
                                Toast.makeText(activity, "Skin saved. It applies when you launch the game.", Toast.LENGTH_SHORT).show();
                            }
                        });
                sPickLaunchers.put(activity, launcher);
            }
            launcher.launch("image/*");
        } catch (Throwable t) {
            Log.w(TAG, "Failed to launch skin picker", t);
            Toast.makeText(activity, "Could not open file picker: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private static boolean installSkinFromUri(@NonNull Context context, @NonNull Uri uri) {
        Bitmap bitmap = null;
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is != null) { BitmapFactory.Options opts = new BitmapFactory.Options(); opts.inScaled = false; bitmap = BitmapFactory.decodeStream(is, null, opts); }
        } catch (Exception e) {
            Log.w(TAG, "Failed to read skin URI", e);
        }
        if (bitmap == null) {
            Toast.makeText(context, "Could not read image file", Toast.LENGTH_SHORT).show();
            return false;
        }

        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        if (w < 64 || w > 1024 || w % 64 != 0 || (h != w && h * 2 != w)) {
            bitmap.recycle();
            Toast.makeText(context, "Invalid skin size (" + w + "x" + h + "). Use a 64x64, 64x32, or HD PNG skin.", Toast.LENGTH_LONG).show();
            return false;
        }

        try {
            // Modern versions expect square 1:1 default skins, so upgrade legacy 2:1 ones first.
            if (h * 2 == w) {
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
            // Apply it now to the selected instance too (this also creates its default options.txt
            // first, because a bare options.txt would block the real defaults).
            final Context appCtx = context.getApplicationContext();
            final File instDir = selectedInstanceDir();
            if (instDir != null) {
                PojavApplication.sExecutorService.execute(() -> AsyncAssetManager.extractDefaultSettings(appCtx, instDir));
            }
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
        int w = src.getWidth();
        int scale = w / 64;
        Bitmap out = Bitmap.createBitmap(w, w, Bitmap.Config.ARGB_8888);
        new Canvas(out).drawBitmap(src, 0, 0, null);
        for (int[] c : LEGACY_COPIES) {
            int cx = c[0] * scale;
            int cy = c[1] * scale;
            int ox = c[2] * scale;
            int oy = c[3] * scale;
            int cw = c[4] * scale;
            int ch = c[5] * scale;
            for (int i = 0; i < cw; i++) {
                for (int j = 0; j < ch; j++) {
                    out.setPixel(cx + ox + (cw - 1 - i), cy + oy + j, src.getPixel(cx + i, cy + j));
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

    @Nullable
    private static String selectedMcVersion() {
        try {
            Instance selected = Instances.loadSelectedInstance();
            if (selected != null) return selected.getMinecraftVersion();
        } catch (Throwable t) {
            Log.w(TAG, "Failed to resolve selected instance MC version", t);
        }
        return null;
    }

    @NonNull
    private static String buildPackMcmeta(int packFormat) {
        return "{\n \"pack\": {\n   \"pack_format\": " + packFormat + ",\n"
                + "   \"supported_formats\": [1, 999],\n   \"min_format\": 1,\n   \"max_format\": 999,\n"
                + "   \"description\": \"CrazeLauncher Local Offline Skin\"\n }\n}\n";
    }

    private static int resolvePackFormat(@Nullable String mcVersion) {
        if (mcVersion == null || mcVersion.isEmpty()) return 15;
        int[] v = parseMcVersion(mcVersion);
        if (v == null) return 15;
        int major = v[0], minor = v[1], patch = v[2];
        if (major >= 26) return 75;
        if (major > 1) return 64;
        if (minor <= 8) return 1;
        if (minor <= 10) return 2;
        if (minor <= 12) return 3;
        if (minor <= 14) return 4;
        if (minor == 15 || (minor == 16 && patch <= 1)) return 5;
        if (minor == 16) return 6;
        if (minor == 17) return 7;
        if (minor == 18) return 8;
        if (minor == 19) {
            if (patch <= 2) return 9;
            if (patch == 3) return 12;
            return 13;
        }
        if (minor == 20) {
            if (patch <= 1) return 15;
            if (patch == 2) return 18;
            if (patch <= 4) return 22;
            return 32;
        }
        if (minor == 21) {
            if (patch <= 1) return 34;
            if (patch <= 3) return 42;
            if (patch == 4) return 46;
            if (patch == 5) return 55;
            return 63;
        }
        return 64;
    }

    private static boolean isLegacy2x1SkinVersion(@Nullable String mcVersion) {
        int[] v = parseMcVersion(mcVersion);
        return v != null && (v[0] < 1 || (v[0] == 1 && v[1] <= 7));
    }

    @Nullable
    private static int[] parseMcVersion(@Nullable String mcVersion) {
        if (mcVersion == null || mcVersion.isEmpty()) return null;
        String[] parts = mcVersion.split("\\.");
        if (parts.length < 2) return null;
        try {
            int major = Integer.parseInt(parts[0]);
            int minor = Integer.parseInt(parts[1]);
            int patch = parts.length >= 3 ? Integer.parseInt(parts[2]) : 0;
            return new int[]{major, minor, patch};
        } catch (NumberFormatException e) {
            return null;
        }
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

    private static void writePackAt(@NonNull File packDir, @NonNull File skinFile) throws Exception {
        if (!packDir.exists()) packDir.mkdirs();
        String mcVersion = selectedMcVersion();
        int packFormat = resolvePackFormat(mcVersion);
        try (FileOutputStream fos = new FileOutputStream(new File(packDir, "pack.mcmeta"))) {
            fos.write(buildPackMcmeta(packFormat).getBytes(StandardCharsets.UTF_8));
        }
        File wideFile = skinFile;
        File slimFile = skinFile;
        File tempVariant = null;
        boolean wroteLegacySteve = false;
        Bitmap src = BitmapFactory.decodeFile(skinFile.getAbsolutePath());
        try {
            if (src != null && src.getWidth() >= 64 && src.getWidth() == src.getHeight() && src.getWidth() % 64 == 0) {
                boolean slim = isSlimSkin(src);
                Bitmap converted = slim ? convertSlimToWide(src) : convertWideToSlim(src);
                tempVariant = new File(packDir, slim ? "_wide_tmp.png" : "_slim_tmp.png");
                try (FileOutputStream fos = new FileOutputStream(tempVariant)) {
                    converted.compress(Bitmap.CompressFormat.PNG, 100, fos);
                } finally {
                    converted.recycle();
                }
                if (slim) wideFile = tempVariant; else slimFile = tempVariant;
            }
            if (isLegacy2x1SkinVersion(mcVersion) && src != null && src.getWidth() >= 64 && src.getHeight() >= src.getWidth() / 2) {
                int w = src.getWidth();
                Bitmap legacyBmp = Bitmap.createBitmap(src, 0, 0, w, w / 2);
                try {
                    File steveOut = new File(packDir, "assets/minecraft/textures/entity/steve.png");
                    File parent = steveOut.getParentFile();
                    if (parent != null && !parent.exists()) parent.mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(steveOut)) {
                        legacyBmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
                    }
                    wroteLegacySteve = true;
                } finally {
                    legacyBmp.recycle();
                }
            }
        } finally {
            if (src != null) src.recycle();
        }

        try {
            // Legacy 1.8 - 1.19.2 paths
            if (!wroteLegacySteve) {
                writeSkinTarget(packDir, "assets/minecraft/textures/entity/steve.png", wideFile);
            }
            writeSkinTarget(packDir, "assets/minecraft/textures/entity/alex.png", slimFile);
            // Modern 1.19.3 - 26.x wide & slim default skin paths
            for (String name : DEFAULT_SKIN_NAMES) {
                writeSkinTarget(packDir, "assets/minecraft/textures/entity/player/wide/" + name + ".png", wideFile);
                writeSkinTarget(packDir, "assets/minecraft/textures/entity/player/slim/" + name + ".png", slimFile);
            }
        } finally {
            if (tempVariant != null && tempVariant.exists()) tempVariant.delete();
        }
    }

    static boolean isSlimSkin(@NonNull Bitmap bmp) {
        int s = bmp.getWidth() / 64;
        for (int x = 54 * s; x < 56 * s; x++) {
            for (int y = 20 * s; y < 32 * s; y++) {
                if (Color.alpha(bmp.getPixel(x, y)) != 0) return false;
            }
        }
        return true;
    }

    @NonNull
    private static Bitmap convertWideToSlim(@NonNull Bitmap src) {
        int s = src.getWidth() / 64;
        Bitmap out = src.copy(Bitmap.Config.ARGB_8888, true);
        Canvas c = new Canvas(out);
        Paint clear = new Paint();
        clear.setXfermode(new android.graphics.PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        Paint copy = new Paint();
        copy.setFilterBitmap(false);
        for (int[] b : ARM_BLOCKS) {
            int bx = b[0] * s;
            int by = b[1] * s;
            c.drawRect(bx, by, bx + 16 * s, by + 16 * s, clear);
            // Top (3x4), Bottom (3x4), Outer (4x12), Front (3x12), Inner (4x12), Back (3x12)
            c.drawBitmap(src, new Rect(bx + 4 * s, by, bx + 7 * s, by + 4 * s),
                    new Rect(bx + 4 * s, by, bx + 7 * s, by + 4 * s), copy);
            c.drawBitmap(src, new Rect(bx + 8 * s, by, bx + 11 * s, by + 4 * s),
                    new Rect(bx + 7 * s, by, bx + 10 * s, by + 4 * s), copy);
            c.drawBitmap(src, new Rect(bx, by + 4 * s, bx + 4 * s, by + 16 * s),
                    new Rect(bx, by + 4 * s, bx + 4 * s, by + 16 * s), copy);
            c.drawBitmap(src, new Rect(bx + 4 * s, by + 4 * s, bx + 7 * s, by + 16 * s),
                    new Rect(bx + 4 * s, by + 4 * s, bx + 7 * s, by + 16 * s), copy);
            c.drawBitmap(src, new Rect(bx + 8 * s, by + 4 * s, bx + 12 * s, by + 16 * s),
                    new Rect(bx + 7 * s, by + 4 * s, bx + 11 * s, by + 16 * s), copy);
            c.drawBitmap(src, new Rect(bx + 12 * s, by + 4 * s, bx + 15 * s, by + 16 * s),
                    new Rect(bx + 11 * s, by + 4 * s, bx + 14 * s, by + 16 * s), copy);
        }
        return out;
    }

    @NonNull
    private static Bitmap convertSlimToWide(@NonNull Bitmap src) {
        int s = src.getWidth() / 64;
        Bitmap out = src.copy(Bitmap.Config.ARGB_8888, true);
        Canvas c = new Canvas(out);
        Paint clear = new Paint();
        clear.setXfermode(new android.graphics.PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        Paint copy = new Paint();
        copy.setFilterBitmap(false);
        for (int[] b : ARM_BLOCKS) {
            int bx = b[0] * s;
            int by = b[1] * s;
            c.drawRect(bx, by, bx + 16 * s, by + 16 * s, clear);
            // Top (4x4), Bottom (4x4), Outer (4x12), Front (4x12), Inner (4x12), Back (4x12)
            c.drawBitmap(src, new Rect(bx + 4 * s, by, bx + 7 * s, by + 4 * s),
                    new Rect(bx + 4 * s, by, bx + 7 * s, by + 4 * s), copy);
            c.drawBitmap(src, new Rect(bx + 6 * s, by, bx + 7 * s, by + 4 * s),
                    new Rect(bx + 7 * s, by, bx + 8 * s, by + 4 * s), copy);
            c.drawBitmap(src, new Rect(bx + 7 * s, by, bx + 10 * s, by + 4 * s),
                    new Rect(bx + 8 * s, by, bx + 11 * s, by + 4 * s), copy);
            c.drawBitmap(src, new Rect(bx + 9 * s, by, bx + 10 * s, by + 4 * s),
                    new Rect(bx + 11 * s, by, bx + 12 * s, by + 4 * s), copy);
            c.drawBitmap(src, new Rect(bx, by + 4 * s, bx + 4 * s, by + 16 * s),
                    new Rect(bx, by + 4 * s, bx + 4 * s, by + 16 * s), copy);
            c.drawBitmap(src, new Rect(bx + 4 * s, by + 4 * s, bx + 7 * s, by + 16 * s),
                    new Rect(bx + 4 * s, by + 4 * s, bx + 7 * s, by + 16 * s), copy);
            c.drawBitmap(src, new Rect(bx + 6 * s, by + 4 * s, bx + 7 * s, by + 16 * s),
                    new Rect(bx + 7 * s, by + 4 * s, bx + 8 * s, by + 16 * s), copy);
            c.drawBitmap(src, new Rect(bx + 7 * s, by + 4 * s, bx + 11 * s, by + 16 * s),
                    new Rect(bx + 8 * s, by + 4 * s, bx + 12 * s, by + 16 * s), copy);
            c.drawBitmap(src, new Rect(bx + 11 * s, by + 4 * s, bx + 14 * s, by + 16 * s),
                    new Rect(bx + 12 * s, by + 4 * s, bx + 15 * s, by + 16 * s), copy);
            c.drawBitmap(src, new Rect(bx + 13 * s, by + 4 * s, bx + 14 * s, by + 16 * s),
                    new Rect(bx + 15 * s, by + 4 * s, bx + 16 * s, by + 16 * s), copy);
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
     * Adds the pack to options.txt under both names: 1.13+ lists folder packs as "file/Name" and
     * 1.8 - 1.12 as plain "Name". Listing both means no version detection is needed (a version id
     * can't be parsed reliably, and a wrong guess silently disables the skin). The version that
     * doesn't know an entry just drops it. Never creates the file.
     */
    private static void enablePackInOptions(@NonNull File optionsFile) {
        try {
            if (!optionsFile.isFile()) return;
            String modern = "\"file/" + PACK_NAME + "\"";
            String legacy = "\"" + PACK_NAME + "\"";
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
                        if (close > 0 && !(line.contains(modern) && line.contains(legacy))) {
                            // Re-add at the end so the skin pack has the highest priority.
                            String base = removeEntries(line.substring(0, close), modern, legacy).trim();
                            String sep = base.endsWith("[") ? "" : ",";
                            line = base + sep + modern + "," + legacy + "]";
                            updated = true;
                        }
                    } else if (line.startsWith("incompatibleResourcePacks:")
                            && (line.contains(modern) || line.contains(legacy))) {
                        line = removeEntries(line, modern, legacy);
                        updated = true;
                    }
                    sb.append(line).append('\n');
                }
            }
            if (!hasLine) {
                sb.append("resourcePacks:[\"vanilla\",").append(modern).append(',').append(legacy).append("]\n");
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
            int s = Math.max(1, raw.getWidth() / 64);
            Bitmap out = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            Paint paint = new Paint();
            paint.setFilterBitmap(false);
            paint.setAntiAlias(false);
            Rect dst = new Rect(0, 0, targetPx, targetPx);
            canvas.drawBitmap(raw, new Rect(8 * s, 8 * s, 16 * s, 16 * s), dst, paint);
            if (raw.getWidth() >= 48 * s && raw.getHeight() >= 16 * s) {
                canvas.drawBitmap(raw, new Rect(40 * s, 8 * s, 48 * s, 16 * s), dst, paint);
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
            int s = Math.max(1, raw.getWidth() / 64);
            Bitmap small = Bitmap.createBitmap(16 * s, 32 * s, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(small);
            Paint p = new Paint();
            p.setFilterBitmap(false);
            p.setAntiAlias(false);
            // Base layers: head, torso, right arm, right leg
            c.drawBitmap(raw, new Rect(8 * s, 8 * s, 16 * s, 16 * s), new Rect(4 * s, 0, 12 * s, 8 * s), p);
            c.drawBitmap(raw, new Rect(20 * s, 20 * s, 28 * s, 32 * s), new Rect(4 * s, 8 * s, 12 * s, 20 * s), p);
            c.drawBitmap(raw, new Rect(44 * s, 20 * s, 48 * s, 32 * s), new Rect(0, 8 * s, 4 * s, 20 * s), p);
            c.drawBitmap(raw, new Rect(4 * s, 20 * s, 8 * s, 32 * s), new Rect(4 * s, 20 * s, 8 * s, 32 * s), p);
            if (raw.getHeight() >= 64 * s) {
                // Left limbs + overlay layers
                c.drawBitmap(raw, new Rect(36 * s, 52 * s, 40 * s, 64 * s), new Rect(12 * s, 8 * s, 16 * s, 20 * s), p);
                c.drawBitmap(raw, new Rect(20 * s, 52 * s, 24 * s, 64 * s), new Rect(8 * s, 20 * s, 12 * s, 32 * s), p);
                c.drawBitmap(raw, new Rect(40 * s, 8 * s, 48 * s, 16 * s), new Rect(4 * s, 0, 12 * s, 8 * s), p);
                c.drawBitmap(raw, new Rect(20 * s, 36 * s, 28 * s, 48 * s), new Rect(4 * s, 8 * s, 12 * s, 20 * s), p);
                c.drawBitmap(raw, new Rect(44 * s, 36 * s, 48 * s, 48 * s), new Rect(0, 8 * s, 4 * s, 20 * s), p);
                c.drawBitmap(raw, new Rect(52 * s, 52 * s, 56 * s, 64 * s), new Rect(12 * s, 8 * s, 16 * s, 20 * s), p);
                c.drawBitmap(raw, new Rect(4 * s, 36 * s, 8 * s, 48 * s), new Rect(4 * s, 20 * s, 8 * s, 32 * s), p);
                c.drawBitmap(raw, new Rect(4 * s, 52 * s, 8 * s, 64 * s), new Rect(8 * s, 20 * s, 12 * s, 32 * s), p);
            } else {
                c.drawBitmap(raw, new Rect(44 * s, 20 * s, 48 * s, 32 * s), new Rect(12 * s, 8 * s, 16 * s, 20 * s), p);
                c.drawBitmap(raw, new Rect(4 * s, 20 * s, 8 * s, 32 * s), new Rect(8 * s, 20 * s, 12 * s, 32 * s), p);
                c.drawBitmap(raw, new Rect(40 * s, 8 * s, 48 * s, 16 * s), new Rect(4 * s, 0, 12 * s, 8 * s), p);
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
}
