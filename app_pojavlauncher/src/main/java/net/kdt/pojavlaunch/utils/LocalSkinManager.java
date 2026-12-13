package net.kdt.pojavlaunch.utils;

import android.content.Context;
import android.content.SharedPreferences;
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

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import net.kdt.pojavlaunch.PojavApplication;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.fragments.LocalLoginFragment;
import net.kdt.pojavlaunch.fragments.MainMenuFragment;
import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.instances.Instances;
import net.kdt.pojavlaunch.tasks.AsyncAssetManager;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

import git.artdeell.mojo.R;

/**
 * On-device skin and cape manager supporting Local/Offline accounts as well as
 * skin/cape overrides (and Microsoft profile skin sync) for Microsoft and Ely.by accounts.
 * Generates the CrazeLocalSkin resource pack and enables it in options.txt before launch.
 */
public final class LocalSkinManager {
    private static final String TAG = "LocalSkinManager";
    private static final String PICKER_SKIN_TAG = "craze_local_skin_picker";
    private static final String PICKER_CAPE_TAG = "craze_local_cape_picker";
    private static final String SKIN_DIR = "local_skins";
    private static final String SKIN_FILE = "current_skin.png";
    private static final String CAPE_FILE = "current_cape.png";
    private static final String PACK_NAME = "CrazeLocalSkin";
    private static final String PREFS_NAME = "craze_skin_prefs";
    private static final String PREF_OVERRIDE_ONLINE = "override_online_skin";
    private static final String[] DEFAULT_SKIN_NAMES = {
            "steve", "alex", "ari", "efe", "kai", "makena", "noor", "sunny", "zuri"
    };
    private static final int[][] LEGACY_COPIES = {
            {4, 16, 16, 32, 4, 4}, {8, 16, 16, 32, 4, 4}, {0, 20, 24, 32, 4, 12},
            {4, 20, 16, 32, 4, 12}, {8, 20, 8, 32, 4, 12}, {12, 20, 16, 32, 4, 12},
            {44, 16, -8, 32, 4, 4}, {48, 16, -8, 32, 4, 4}, {40, 20, 0, 32, 4, 12},
            {44, 20, -8, 32, 4, 12}, {48, 20, -16, 32, 4, 12}, {52, 20, -8, 32, 4, 12}
    };
    private static final int[][] ARM_BLOCKS = {
            {40, 16}, {40, 32}, {32, 48}, {48, 48}
    };

    public interface SyncCallback {
        void onResult(boolean success, @NonNull String message);
    }

    private static final WeakHashMap<FragmentActivity, Boolean> sAttached = new WeakHashMap<>();
    private static final WeakHashMap<FragmentActivity, ActivityResultLauncher<String>> sSkinLaunchers = new WeakHashMap<>();
    private static final WeakHashMap<FragmentActivity, Runnable> sSkinCallbacks = new WeakHashMap<>();
    private static final WeakHashMap<FragmentActivity, ActivityResultLauncher<String>> sCapeLaunchers = new WeakHashMap<>();
    private static final WeakHashMap<FragmentActivity, Runnable> sCapeCallbacks = new WeakHashMap<>();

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

    public static boolean isOverrideOnlineSkin(@NonNull Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(PREF_OVERRIDE_ONLINE, true);
    }

    public static void setOverrideOnlineSkin(@NonNull Context context, boolean enabled) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(PREF_OVERRIDE_ONLINE, enabled)
                .apply();
    }

    /**
     * Applies (or cleans up) the saved skin and cape resource pack for the instance that is about
     * to start. Works for Local, Microsoft, and Ely.by accounts when override is enabled.
     */
    public static void applyToGameDir(@NonNull Context context, @Nullable File gameDir) {
        if (gameDir == null) return;
        File skin = getSavedSkinFile(context);
        File cape = getSavedCapeFile(context);
        boolean hasSkin = skin.isFile();
        boolean hasCape = cape.isFile();
        File packDir = new File(gameDir, "resourcepacks/" + PACK_NAME);
        File optionsFile = new File(gameDir, "options.txt");

        if ((!hasSkin && !hasCape) || !isOverrideOnlineSkin(context)) {
            deleteDir(packDir);
            disablePackInOptions(optionsFile);
            return;
        }
        try {
            writePackAt(packDir, hasSkin ? skin : null, hasCape ? cape : null);
            enablePackInOptions(optionsFile);
        } catch (Exception e) {
            Log.w(TAG, "Failed to apply skin/cape pack to " + gameDir, e);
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
        btn.setContentDescription("Skins & Capes");
        updateHomeButtonIcon(activity, btn);
        btn.setOnClickListener(v -> showSkinDialog(activity));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.setMarginStart(dp(activity, 6));
        row.addView(btn, lp);
    }

    public static void updateHomeButtonIcon(@NonNull Context context, @NonNull ImageButton btn) {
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
            sSkinCallbacks.put(activity, onUpdated);
            ActivityResultLauncher<String> launcher = sSkinLaunchers.get(activity);
            if (launcher == null) {
                launcher = activity.getActivityResultRegistry().register(
                        PICKER_SKIN_TAG,
                        new ActivityResultContracts.GetContent(),
                        uri -> {
                            Runnable cb = sSkinCallbacks.remove(activity);
                            if (uri == null) return;
                            if (installSkinFromUri(activity, uri)) {
                                if (cb != null) cb.run();
                                Toast.makeText(activity, "Skin saved! Applies on launch.", Toast.LENGTH_SHORT).show();
                            }
                        });
                sSkinLaunchers.put(activity, launcher);
            }
            launcher.launch("image/*");
        } catch (Throwable t) {
            Log.w(TAG, "Failed to launch skin picker", t);
            Toast.makeText(activity, "Could not open file picker: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    static void launchCapePicker(@NonNull FragmentActivity activity, @NonNull Runnable onUpdated) {
        try {
            sCapeCallbacks.put(activity, onUpdated);
            ActivityResultLauncher<String> launcher = sCapeLaunchers.get(activity);
            if (launcher == null) {
                launcher = activity.getActivityResultRegistry().register(
                        PICKER_CAPE_TAG,
                        new ActivityResultContracts.GetContent(),
                        uri -> {
                            Runnable cb = sCapeCallbacks.remove(activity);
                            if (uri == null) return;
                            if (installCapeFromUri(activity, uri)) {
                                if (cb != null) cb.run();
                                Toast.makeText(activity, "Cape saved! Applies on launch.", Toast.LENGTH_SHORT).show();
                            }
                        });
                sCapeLaunchers.put(activity, launcher);
            }
            launcher.launch("image/*");
        } catch (Throwable t) {
            Log.w(TAG, "Failed to launch cape picker", t);
            Toast.makeText(activity, "Could not open file picker: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private static boolean installSkinFromUri(@NonNull Context context, @NonNull Uri uri) {
        Bitmap bitmap = decodeUriUnscaled(context, uri);
        if (bitmap == null) {
            Toast.makeText(context, "Could not read image file", Toast.LENGTH_SHORT).show();
            return false;
        }
        try {
            return saveSkinBitmap(context, bitmap);
        } finally {
            bitmap.recycle();
        }
    }

    private static boolean installCapeFromUri(@NonNull Context context, @NonNull Uri uri) {
        Bitmap bitmap = decodeUriUnscaled(context, uri);
        if (bitmap == null) {
            Toast.makeText(context, "Could not read cape image", Toast.LENGTH_SHORT).show();
            return false;
        }
        try {
            return saveCapeBitmap(context, bitmap);
        } finally {
            bitmap.recycle();
        }
    }

    @Nullable
    private static Bitmap decodeUriUnscaled(@NonNull Context context, @NonNull Uri uri) {
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is != null) {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inScaled = false;
                return BitmapFactory.decodeStream(is, null, opts);
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to read image URI", e);
        }
        return null;
    }

    public static boolean saveSkinBitmap(@NonNull Context context, @NonNull Bitmap srcBitmap) {
        int w = srcBitmap.getWidth();
        int h = srcBitmap.getHeight();
        if (w < 64 || w > 1024 || w % 64 != 0 || (h != w && h * 2 != w)) {
            Toast.makeText(context, "Invalid skin size (" + w + "x" + h + "). Use a 64x64, 64x32, or HD PNG skin.", Toast.LENGTH_LONG).show();
            return false;
        }
        Bitmap toSave = null;
        try {
            if (h * 2 == w) {
                toSave = upgradeLegacySkin(srcBitmap);
            } else {
                toSave = srcBitmap;
            }
            File saved = getSavedSkinFile(context);
            File parent = saved.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try (FileOutputStream fos = new FileOutputStream(saved)) {
                toSave.compress(Bitmap.CompressFormat.PNG, 100, fos);
            }
            setOverrideOnlineSkin(context, true);
            final Context appCtx = context.getApplicationContext();
            final File instDir = selectedInstanceDir();
            if (instDir != null) {
                PojavApplication.sExecutorService.execute(() -> AsyncAssetManager.extractDefaultSettings(appCtx, instDir));
            }
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Failed to save skin", e);
            Toast.makeText(context, "Failed to save skin: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            return false;
        } finally {
            if (toSave != null && toSave != srcBitmap) toSave.recycle();
        }
    }

    public static boolean saveCapeBitmap(@NonNull Context context, @NonNull Bitmap srcBitmap) {
        int w = srcBitmap.getWidth();
        int h = srcBitmap.getHeight();
        if (w < 22 || h < 17) {
            Toast.makeText(context, "Cape image too small (" + w + "x" + h + ").", Toast.LENGTH_SHORT).show();
            return false;
        }
        Bitmap normalized = null;
        try {
            normalized = normalizeCapeBitmap(srcBitmap);
           File saved = getSavedCapeFile(context);
            File parent = saved.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try (FileOutputStream fos = new FileOutputStream(saved)) {
                normalized.compress(Bitmap.CompressFormat.PNG, 100, fos);
            }
            setOverrideOnlineSkin(context, true);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Failed to save cape", e);
            Toast.makeText(context, "Failed to save cape: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            return false;
        } finally {
            if (normalized != null && normalized != srcBitmap) normalized.recycle();
        }
    }

    @NonNull
    public static Bitmap normalizeCapeBitmap(@NonNull Bitmap srcBitmap) {
        int w = srcBitmap.getWidth();
int h = srcBitmap.getHeight();
if (w % 64 == 0 && w == h * 2) {
return srcBitmap;
}
Paint p = new Paint();
p.setFilterBitmap(false);
p.setAntiAlias(false);
if (w % 22 == 0 && w * 17 == h * 22) {
int s = Math.max(1, w / 22);
Bitmap normalized = Bitmap.createBitmap(64 * s, 32 * s, Bitmap.Config.ARGB_8888);
Canvas canvas = new Canvas(normalized);
canvas.drawBitmap(srcBitmap, new Rect(0, 0, w, h), new Rect(0, 0, 22 * s, 17 * s), p);
return normalized;
}
if (w % 46 == 0 && w * 22 == h * 46) {
int s = Math.max(1, w / 46);
Bitmap normalized = Bitmap.createBitmap(64 * s, 32 * s, Bitmap.Config.ARGB_8888);
Canvas canvas = new Canvas(normalized);
canvas.drawBitmap(srcBitmap, new Rect(0, 0, 22 * s, 17 * s), new Rect(0, 0, 22 * s, 17 * s), p);
return normalized;
}
Bitmap normalized = Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888);
Canvas canvas = new Canvas(normalized);
if (w > h && (float) w / h >= 1.7f) {
canvas.drawBitmap(srcBitmap, new Rect(0, 0, w, h), new Rect(0, 0, 64, 32), p);
} else {
canvas.drawBitmap(srcBitmap, new Rect(0, 0, w, h), new Rect(1, 1, 11, 17), p);
canvas.drawBitmap(srcBitmap, new Rect(0, 0, w, h), new Rect(12, 1, 22, 17), p);
}
return normalized;
    }
    
    @NonNull
    public static Bitmap renderCapeFront(@NonNull Bitmap capeBmp, int targetW, int targetH) {
        Bitmap normalized = normalizeCapeBitmap(capeBmp);
        try {
            int s = Math.max(1, normalized.getWidth() / 64);
            Bitmap out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            Paint paint = new Paint();
            paint.setFilterBitmap(false);
            paint.setAntiAlias(false);
            canvas.drawBitmap(normalized, new Rect(s, s, 11 * s, 17 * s), new Rect(0, 0, targetW, targetH), paint);
            return out;
        } finally {
            if (normalized != capeBmp) normalized.recycle();
        }
    }
    
    public static void uploadSkinToMicrosoftAsync(
            @NonNull String accessToken,
            @NonNull File skinFile,
            @NonNull SyncCallback callback) {
        PojavApplication.sExecutorService.execute(() -> {
            HttpURLConnection conn = null;
            try {
                if (accessToken.isEmpty() || "0".equals(accessToken)) {
                    Tools.runOnUiThread(() -> callback.onResult(false, "Sign in with Microsoft first."));
                    return;
                }
                Bitmap bmp = BitmapFactory.decodeFile(skinFile.getAbsolutePath());
                if (bmp == null) {
                    Tools.runOnUiThread(() -> callback.onResult(false, "Skin file could not be decoded."));
                    return;
                }
                boolean slim = isSlimSkin(bmp);
                ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
                bmp.compress(Bitmap.CompressFormat.PNG, 100, pngOut);
                bmp.recycle();
                byte[] pngBytes = pngOut.toByteArray();

                String boundary = "----CrazeLauncherBoundary" + System.currentTimeMillis();
                URL url = new URL("https://api.minecraftservices.com/minecraft/profile/skins");
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(15000);
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Authorization", "Bearer " + accessToken);
                conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);

                try (OutputStream os = conn.getOutputStream()) {
                    String part1 = "--" + boundary + "\r\n"
                            + "Content-Disposition: form-data; name=\"variant\"\r\n\r\n"
                            + (slim ? "slim" : "classic") + "\r\n"
                            + "--" + boundary + "\r\n"
                            + "Content-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\n"
                            + "Content-Type: image/png\r\n\r\n";
                    os.write(part1.getBytes(StandardCharsets.UTF_8));
                    os.write(pngBytes);
                    os.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
                }

                int code = conn.getResponseCode();
                if (code >= 200 && code < 300) {
                    Tools.runOnUiThread(() -> callback.onResult(true, "Microsoft profile skin updated!"));
                } else {
                    String err = "";
                    try (InputStream es = conn.getErrorStream()) {
                        if (es != null) err = Tools.read(es);
                    } catch (Exception ignored) {}
                    String msg = "Microsoft rejected upload (" + code + ")" + (err.isEmpty() ? "" : ": " + err);
                    Tools.runOnUiThread(() -> callback.onResult(false, msg));
                }
            } catch (Exception e) {
                Tools.runOnUiThread(() -> callback.onResult(false, "Sync failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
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
                + "   \"description\": \"CrazeLauncher Skin & Cape Pack\"\n }\n}\n";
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

    private static void writePackAt(@NonNull File packDir, @Nullable File skinFile, @Nullable File capeFile) throws Exception {
        if (!packDir.exists()) packDir.mkdirs();
        String mcVersion = selectedMcVersion();
        int packFormat = resolvePackFormat(mcVersion);
        try (FileOutputStream fos = new FileOutputStream(new File(packDir, "pack.mcmeta"))) {
            fos.write(buildPackMcmeta(packFormat).getBytes(StandardCharsets.UTF_8));
        }

        if (skinFile != null && skinFile.isFile()) {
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
                if (!wroteLegacySteve) {
                    writeTargetFile(packDir, "assets/minecraft/textures/entity/steve.png", wideFile);
                }
                writeTargetFile(packDir, "assets/minecraft/textures/entity/alex.png", slimFile);
                for (String name : DEFAULT_SKIN_NAMES) {
                    writeTargetFile(packDir, "assets/minecraft/textures/entity/player/wide/" + name + ".png", wideFile);
                    writeTargetFile(packDir, "assets/minecraft/textures/entity/player/slim/" + name + ".png", slimFile);
                }
            } finally {
                if (tempVariant != null && tempVariant.exists()) tempVariant.delete();
            }
        }

        if (capeFile != null && capeFile.isFile()) {
            writeTargetFile(packDir, "assets/minecraft/textures/entity/cape.png", capeFile);
            writeTargetFile(packDir, "assets/minecraft/textures/entity/elytra.png", capeFile);
            writeTargetFile(packDir, "assets/minecraft/textures/entity/equipment/wings/elytra.png", capeFile);
            writeTargetFile(packDir, "assets/minecraft/textures/entity/player/cape.png", capeFile);
        }
    }

    static boolean isSlimSkin(@NonNull Bitmap bmp) {
        int s = Math.max(1, bmp.getWidth() / 64);
        if (bmp.getWidth() < 56 * s || bmp.getHeight() < 32 * s) return false;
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

    private static void writeTargetFile(@NonNull File packDir, @NonNull String rel, @NonNull File srcFile) throws Exception {
        File out = new File(packDir, rel);
        File parent = out.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        copyFile(srcFile, out);
    }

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
        if (!getSavedCapeFile(context).isFile()) {
            cleanupPackAcrossDirs();
        }
    }

    static void clearLocalCape(@NonNull Context context) {
        File saved = getSavedCapeFile(context);
        if (saved.exists()) saved.delete();
        if (!getSavedSkinFile(context).isFile()) {
            cleanupPackAcrossDirs();
        }
    }

    private static void cleanupPackAcrossDirs() {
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

    @NonNull
    public static File getSavedSkinFile(@NonNull Context context) {
        return new File(new File(context.getFilesDir(), SKIN_DIR), SKIN_FILE);
    }

    @NonNull
    public static File getSavedCapeFile(@NonNull Context context) {
        return new File(new File(context.getFilesDir(), SKIN_DIR), CAPE_FILE);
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
