package net.kdt.pojavlaunch.utils;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import net.kdt.pojavlaunch.PojavApplication;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.authenticator.accounts.Account;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import git.artdeell.mojo.R;

/**
 * Open-source Skin & Cape Marketplace dialog using Ashcon, MineSkin.eu, Ely.by,
 * MC-Heads, and Capes.dev APIs with live 3D preview and 1-tap apply.
 */
final class SkinMarketplaceDialog {
    private static final int ACCENT = 0xFF00E5A0;

    private static final String[] POPULAR_SKINS = {
            "Steve", "Alex", "Notch", "jeb_", "Dinnerbone",
            "Grian", "MumboJumbo", "Technoblade", "Dream", "Herobrine"
    };

    private static final class MarketItem {
        final String title;
        final String subtitle;
        final String imageUrl;
        final boolean isCape;
        final boolean slim;
        final int fallbackColorA;
        final int fallbackColorB;

        MarketItem(String title, String subtitle, String imageUrl, boolean isCape, boolean slim, int colorA, int colorB) {
            this.title = title;
            this.subtitle = subtitle;
            this.imageUrl = imageUrl;
            this.isCape = isCape;
            this.slim = slim;
            this.fallbackColorA = colorA;
            this.fallbackColorB = colorB;
        }
    }

    private SkinMarketplaceDialog() {}

    static void show(@NonNull FragmentActivity a, @Nullable Account activeAccount, @NonNull Runnable onApplied) {
        if (a.isFinishing() || a.isDestroyed()) return;

        int primary = ContextCompat.getColor(a, R.color.craze_text_primary);
        int secondary = ContextCompat.getColor(a, R.color.craze_text_secondary);
        int muted = ContextCompat.getColor(a, R.color.craze_text_muted);

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.bg_craze_home_panel);
        root.setPadding(dp(a, 16), dp(a, 12), dp(a, 16), dp(a, 14));

        // Top bar: Title + Skins/Capes tabs + Close
        LinearLayout header = new LinearLayout(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(header);

        TextView titleView = text(a, "Skin & Cape Marketplace", 16f, primary, true);
        header.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1));

        TextView tabSkins = chip(a, "Skins", true);
        header.addView(tabSkins, marginEndLp(a, 6));

        TextView tabCapes = chip(a, "Capes", false);
        header.addView(tabCapes, marginEndLp(a, 8));

        TextView closeBtn = chip(a, "Close", false);
        closeBtn.setTextColor(secondary);
        header.addView(closeBtn);

        // Main 2-pane landscape body
        LinearLayout body = new LinearLayout(a);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(-1, dp(a, 290));
        bodyLp.topMargin = dp(a, 10);
        root.addView(body, bodyLp);

        // Left: 3D preview + Apply
        LinearLayout leftPane = new LinearLayout(a);
        leftPane.setOrientation(LinearLayout.VERTICAL);
        leftPane.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable stageBg = new GradientDrawable();
        stageBg.setColor(0xFF14161B);
        stageBg.setCornerRadius(dp(a, 14));
        stageBg.setStroke(dp(a, 1), ContextCompat.getColor(a, R.color.craze_border));
        leftPane.setBackground(stageBg);
        leftPane.setPadding(dp(a, 10), dp(a, 10), dp(a, 10), dp(a, 10));
        body.addView(leftPane, new LinearLayout.LayoutParams(dp(a, 178), -1));

        Skin3DView preview = new Skin3DView(a);
        leftPane.addView(preview, new LinearLayout.LayoutParams(dp(a, 148), 0, 1f));

        TextView selectedLabel = text(a, "Select an item", 11.5f, muted, true);
        selectedLabel.setGravity(Gravity.CENTER);
        selectedLabel.setMaxLines(1);
        LinearLayout.LayoutParams selLp = new LinearLayout.LayoutParams(-1, -2);
        selLp.topMargin = dp(a, 4);
        leftPane.addView(selectedLabel, selLp);

        TextView applyBtn = new TextView(a);
        applyBtn.setText("Apply Skin");
        applyBtn.setGravity(Gravity.CENTER);
        applyBtn.setTextSize(12.5f);
        applyBtn.setTypeface(null, Typeface.BOLD);
        applyBtn.setTextColor(ContextCompat.getColor(a, R.color.craze_on_accent));
        applyBtn.setBackgroundResource(R.drawable.bg_craze_play_btn);
        applyBtn.setEnabled(false);
        applyBtn.setAlpha(0.45f);
        LinearLayout.LayoutParams appLp = new LinearLayout.LayoutParams(-1, dp(a, 38));
        appLp.topMargin = dp(a, 6);
        leftPane.addView(applyBtn, appLp);

        // Right: Search bar + scrollable results
        LinearLayout rightPane = new LinearLayout(a);
        rightPane.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, -1, 1);
        rightLp.setMarginStart(dp(a, 12));
        body.addView(rightPane, rightLp);

        LinearLayout searchRow = new LinearLayout(a);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        rightPane.addView(searchRow);

        EditText searchInput = new EditText(a);
        searchInput.setHint("Search username (Mojang / Ely.by)...");
        searchInput.setHintTextColor(muted);
        searchInput.setTextColor(primary);
        searchInput.setTextSize(12.5f);
        searchInput.setSingleLine(true);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchInput.setBackgroundResource(R.drawable.bg_craze_input);
        searchInput.setPadding(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8));
        searchRow.addView(searchInput, new LinearLayout.LayoutParams(0, dp(a, 38), 1));

        TextView searchBtn = new TextView(a);
        searchBtn.setText("Search");
        searchBtn.setGravity(Gravity.CENTER);
        searchBtn.setTextSize(12f);
        searchBtn.setTypeface(null, Typeface.BOLD);
        searchBtn.setTextColor(ContextCompat.getColor(a, R.color.craze_on_accent));
        searchBtn.setBackgroundResource(R.drawable.bg_craze_play_btn);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(dp(a, 74), dp(a, 38));
        sbLp.setMarginStart(dp(a, 6));
        searchRow.addView(searchBtn, sbLp);

        TextView statusLine = text(a, "Featured community & official presets", 11f, muted, false);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(-1, -2);
        stLp.topMargin = dp(a, 6);
        rightPane.addView(statusLine, stLp);

        ScrollView listScroll = new ScrollView(a);
        LinearLayout listContainer = new LinearLayout(a);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listScroll.addView(listContainer);
        LinearLayout.LayoutParams lsLp = new LinearLayout.LayoutParams(-1, 0, 1);
        lsLp.topMargin = dp(a, 6);
        rightPane.addView(listScroll, lsLp);

        final boolean[] capeTab = {false};
        final Bitmap[] currentSkinBmp = {loadSavedBitmap(LocalSkinManager.getSavedSkinFile(a))};
        final Bitmap[] currentCapeBmp = {loadSavedBitmap(LocalSkinManager.getSavedCapeFile(a))};
        final MarketItem[] selectedItem = {null};
        final Bitmap[] downloadedPreviewBmp = {null};

        preview.setSkinAndCape(
                currentSkinBmp[0],
                currentSkinBmp[0] != null && LocalSkinManager.isSlimSkin(currentSkinBmp[0]),
                currentCapeBmp[0]);

        Runnable updateTabStyles = () -> {
            tabSkins.setBackgroundResource(capeTab[0] ? R.drawable.bg_craze_chip_unselected : R.drawable.bg_craze_chip_selected);
            tabSkins.setTextColor(capeTab[0] ? secondary : ACCENT);
            tabCapes.setBackgroundResource(capeTab[0] ? R.drawable.bg_craze_chip_selected : R.drawable.bg_craze_chip_unselected);
            tabCapes.setTextColor(capeTab[0] ? ACCENT : secondary);
            applyBtn.setText(capeTab[0] ? "Apply Cape" : "Apply Skin");
        };

        final Runnable[] renderListRef = new Runnable[1];
        final List<MarketItem> currentItems = new ArrayList<>();

        renderListRef[0] = () -> {
            listContainer.removeAllViews();
            for (MarketItem item : currentItems) {
                LinearLayout row = new LinearLayout(a);
               row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
                boolean isSel = selectedItem[0] == item;
                row.setBackgroundResource(isSel ? R.drawable.bg_craze_chip_selected : R.drawable.bg_craze_chip_unselected);
                row.setPadding(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8));
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
                rLp.bottomMargin = dp(a, 6);
               addRowThumbnailAndText(a, row, item, isSel, primary, muted);
                row.setOnClickListener(v -> {
                    selectedItem[0] = item;
                    selectedLabel.setText("Loading " + item.title + "...");
                    applyBtn.setEnabled(false);
                    applyBtn.setAlpha(0.45f);
                    renderListRef[0].run();

                    PojavApplication.sExecutorService.execute(() -> {
                        Bitmap bmp = downloadBitmap(item.imageUrl);
                        if (bmp == null && item.isCape && item.fallbackColorA != 0) {
                            bmp = createProceduralCape(item.fallbackColorA, item.fallbackColorB);
                        }
                        final Bitmap resultBmp = bmp;
                        Tools.runOnUiThread(() -> {
                            if (a.isFinishing() || a.isDestroyed()) {
                                if (resultBmp != null) resultBmp.recycle();
                                return;
                            }
                            if (downloadedPreviewBmp[0] != null && !downloadedPreviewBmp[0].isRecycled()) {
                                downloadedPreviewBmp[0].recycle();
                            }
                            downloadedPreviewBmp[0] = resultBmp;
                            if (resultBmp == null) {
                                selectedLabel.setText("Not found / offline");
                                return;
                            }
                            if (item.isCape) {
                                preview.setSkinAndCape(
                                        currentSkinBmp[0],
                                        currentSkinBmp[0] != null && LocalSkinManager.isSlimSkin(currentSkinBmp[0]),
                                        resultBmp);
                            } else {
                                boolean slim = item.slim || LocalSkinManager.isSlimSkin(resultBmp);
                                preview.setSkinAndCape(resultBmp, slim, currentCapeBmp[0]);
                            }
                            selectedLabel.setText(item.title);
                            applyBtn.setEnabled(true);
                            applyBtn.setAlpha(1f);
                        });
                    });
                });
                listContainer.addView(row, rLp);
            }
        };

        Runnable loadDefaults = () -> {
            currentItems.clear();
            selectedItem[0] = null;
            applyBtn.setEnabled(false);
            applyBtn.setAlpha(0.45f);
            if (!capeTab[0]) {
                statusLine.setText("Popular skins (tap to preview in 3D)");
                for (String name : POPULAR_SKINS) {
                    currentItems.add(new MarketItem(
                            name,
                            "MineSkin.eu / Mojang skin",
                            "https://mineskin.eu/skin/" + encode(name),
                            false, false, 0, 0));
                }
            } else {
                statusLine.setText("Featured capes (Capes.dev & community presets)");
                currentItems.add(new MarketItem("Migrator Cape", "Official Mojang preset", "https://api.capes.dev/load/jeb_/minecraft", true, false, 0xFFB82525, 0xFFF4C542));
                currentItems.add(new MarketItem("15th Anniversary", "Creeper green preset", null, true, false, 0xFF2FA84F, 0xFF1A4D28));
                currentItems.add(new MarketItem("Cherry Blossom", "Pink petal preset", null, true, false, 0xFFF29CB8, 0xFF7A3B52));
                currentItems.add(new MarketItem("Enderman Void", "Ender purple preset", null, true, false, 0xFF1F1630, 0xFFA84BFF));
                currentItems.add(new MarketItem("Craze Studio Emerald", "CrazeLauncher signature cape", null, true, false, 0xFF00E5A0, 0xFF141821));
            }
            renderListRef[0].run();
        };

        Runnable runSearch = () -> {
            String query = searchInput.getText() != null ? searchInput.getText().toString().trim() : "";
            if (query.isEmpty()) {
                loadDefaults.run();
                return;
            }
            statusLine.setText("Searching open-source APIs for \"" + query + "\"...");
            currentItems.clear();
            renderListRef[0].run();
            final boolean searchCapes = capeTab[0];
            final String enc = encode(query);

            PojavApplication.sExecutorService.execute(() -> {
                List<MarketItem> found = new ArrayList<>();
                if (!searchCapes) {
                    // 1. Ashcon API (returns exact skin URL, slim flag, and optional cape)
                    try {
                        JSONObject ashcon = fetchJson("https://api.ashcon.app/mojang/v2/user/" + enc);
                        if (ashcon != null && ashcon.has("textures")) {
                            JSONObject tex = ashcon.getJSONObject("textures");
                            boolean slim = tex.optBoolean("slim", false);
                            if (tex.has("skin")) {
                                String skinUrl = tex.getJSONObject("skin").optString("url", "");
                                if (!skinUrl.isEmpty()) {
                                    found.add(new MarketItem(
                                            ashcon.optString("username", query),
                                            "Ashcon Mojang API \u2022 " + (slim ? "Slim" : "Classic"),
                                            skinUrl, false, slim, 0, 0));
                                }
                            }
                        }
                    } catch (Exception ignored) {}
                    // 2. Ely.by skin system
                    found.add(new MarketItem(query + " (Ely.by)", "skinsystem.ely.by", "https://skinsystem.ely.by/skins/" + enc + ".png", false, false, 0, 0));
                    // 3. MineSkin.eu
                    found.add(new MarketItem(query + " (MineSkin.eu)", "mineskin.eu", "https://mineskin.eu/skin/" + enc, false, false, 0, 0));
                    // 4. MC-Heads
                    found.add(new MarketItem(query + " (MC-Heads)", "mc-heads.net", "https://mc-heads.net/skin/" + enc, false, false, 0, 0));
                } else {
                    // 1. Capes.dev API (Mojang, OptiFine, LabyMod, MinecraftCapes, 5zig)
                    try {
                        JSONObject capes = fetchJson("https://api.capes.dev/load/" + enc);
                        if (capes != null) {
                            Iterator<String> keys = capes.keys();
                            while (keys.hasNext()) {
                                String k = keys.next();
                                JSONObject entry = capes.optJSONObject(k);
                                if (entry != null && entry.optBoolean("exists", false)) {
                                    String img = entry.optString("imageUrl", "");
                                    if (!img.isEmpty()) {
                                        found.add(new MarketItem(
                                                query + " (" + k + ")",
                                                "Capes.dev \u2022 " + k,
                                                img, true, false, 0, 0));
                                    }
                                }
                            }
                        }
                    } catch (Exception ignored) {}
                    // 2. Ashcon Mojang cape fallback
                    try {
                        JSONObject ashcon = fetchJson("https://api.ashcon.app/mojang/v2/user/" + enc);
                        if (ashcon != null && ashcon.has("textures")) {
                            JSONObject tex = ashcon.getJSONObject("textures");
                            if (tex.has("cape")) {
                                String capeUrl = tex.getJSONObject("cape").optString("url", "");
                                if (!capeUrl.isEmpty()) {
                                    found.add(new MarketItem(
                                            ashcon.optString("username", query) + " (Mojang Cape)",
                                            "Ashcon Mojang API",
                                            capeUrl, true, false, 0, 0));
                                }
                            }
                        }
                    } catch (Exception ignored) {}
                }

                Tools.runOnUiThread(() -> {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    currentItems.clear();
                    currentItems.addAll(found);
                    statusLine.setText(found.isEmpty()
                            ? "No " + (searchCapes ? "capes" : "skins") + " found for \"" + query + "\""
                            : "Found " + found.size() + " result(s) for \"" + query + "\"");
                    renderListRef[0].run();
                });
            });
        };

        tabSkins.setOnClickListener(v -> {
            if (!capeTab[0]) return;
            capeTab[0] = false;
            updateTabStyles.run();
            loadDefaults.run(); preview.setCameraAngle(24f, -10f);
        });
        tabCapes.setOnClickListener(v -> {
            if (capeTab[0]) return;
            capeTab[0] = true;
            updateTabStyles.run();
            loadDefaults.run(); preview.setCameraAngle(195f, -10f); if (listContainer.getChildCount() > 0) listContainer.getChildAt(0).performClick();
        });
        searchBtn.setOnClickListener(v -> runSearch.run());
        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                runSearch.run();
                return true;
            }
            return false;
        });

        updateTabStyles.run();
        loadDefaults.run();

        AlertDialog dialog = new AlertDialog.Builder(a).setView(root).create();
        closeBtn.setOnClickListener(v -> dialog.dismiss());
        applyBtn.setOnClickListener(v -> {
            Bitmap bmp = downloadedPreviewBmp[0];
            MarketItem item = selectedItem[0];
            if (bmp == null || item == null) return;
            boolean ok = item.isCape
                    ? LocalSkinManager.saveCapeBitmap(a, bmp)
                    : LocalSkinManager.saveSkinBitmap(a, bmp);
            if (ok) {
                if (item.isCape) {
                    if (currentCapeBmp[0] != null) currentCapeBmp[0].recycle();
                    currentCapeBmp[0] = loadSavedBitmap(LocalSkinManager.getSavedCapeFile(a));
                } else {
                    if (currentSkinBmp[0] != null) currentSkinBmp[0].recycle();
                    currentSkinBmp[0] = loadSavedBitmap(LocalSkinManager.getSavedSkinFile(a));
                }
                onApplied.run();
                Toast.makeText(a, (item.isCape ? "Cape" : "Skin") + " applied!", Toast.LENGTH_SHORT).show();
            }
        });
        dialog.setOnDismissListener(d -> {
            if (currentSkinBmp[0] != null && !currentSkinBmp[0].isRecycled()) currentSkinBmp[0].recycle();
            if (currentCapeBmp[0] != null && !currentCapeBmp[0].isRecycled()) currentCapeBmp[0].recycle();
            if (downloadedPreviewBmp[0] != null && !downloadedPreviewBmp[0].isRecycled()) downloadedPreviewBmp[0].recycle();
        });

        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            int screen = a.getResources().getDisplayMetrics().widthPixels;
            dialog.getWindow().setLayout(Math.min(dp(a, 620), screen - dp(a, 16)), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    @Nullable
    private static Bitmap loadSavedBitmap(@NonNull File f) {
        if (!f.isFile()) return null;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inScaled = false;
        return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
    }

    @Nullable
    private static JSONObject fetchJson(@NonNull String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("User-Agent", "CrazeLauncher");
            if (conn.getResponseCode() < 200 || conn.getResponseCode() >= 300) return null;
            return new JSONObject(Tools.read(conn.getInputStream()));
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
    private static void addRowThumbnailAndText(FragmentActivity a, LinearLayout row, MarketItem item, boolean isSel, int primary, int muted) { ImageView thumb = new ImageView(a); thumb.setScaleType(ImageView.ScaleType.FIT_CENTER); LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(dp(a, 28), dp(a, 40)); tLp.setMarginEnd(dp(a, 10));
                                                                                                                                              if (item.isCape && item.fallbackColorA != 0) { Bitmap proc = createProceduralCape(item.fallbackColorA, item.fallbackColorB); thumb.setImageBitmap(LocalSkinManager.renderCapeFront(proc, dp(a, 28), dp(a, 40))); proc.recycle(); } else { thumb.setImageResource(R.drawable.ic_craze_palette); } if (item.imageUrl != null && !item.imageUrl.isEmpty()) { thumb.setTag(item.imageUrl); PojavApplication.sExecutorService.execute(() -> { Bitmap raw = downloadBitmap(item.imageUrl); if (raw == null) return; Bitmap bmp = item.isCape ? LocalSkinManager.renderCapeFront(raw, dp(a, 28), dp(a, 40)) : raw; if (item.isCape) raw.recycle(); Tools.runOnUiThread(() -> { if (!a.isFinishing() && !a.isDestroyed() && item.imageUrl.equals(thumb.getTag())) thumb.setImageBitmap(bmp); else bmp.recycle(); }); }); }
                                                                                                                                              row.addView(thumb, tLp); LinearLayout textCol = new LinearLayout(a); textCol.setOrientation(LinearLayout.VERTICAL); textCol.addView(text(a, item.title, 12.5f, isSel ? ACCENT : primary, true)); textCol.addView(text(a, item.subtitle, 10.5f, muted, false)); row.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1)); }
    
    @Nullable
    private static Bitmap downloadBitmap(@Nullable String urlStr) {
        if (urlStr == null || urlStr.isEmpty()) return null;
        if (urlStr.startsWith("https://api.capes.dev/load/")) { JSONObject j = fetchJson(urlStr); urlStr = j != null ? j.optString("imageUrl", "") : ""; if (urlStr.isEmpty()) return null; }
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("User-Agent", "CrazeLauncher");
            if (conn.getResponseCode() < 200 || conn.getResponseCode() >= 300) return null;
            try (InputStream is = conn.getInputStream()) {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = is.read(buf)) > 0) baos.write(buf, 0, n);
                byte[] bytes = baos.toByteArray();
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inScaled = false;
                return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    @NonNull
    private static Bitmap createProceduralCape(int primaryColor, int accentColor) {
        Bitmap bmp = Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint();
        p.setStyle(Paint.Style.FILL);
        p.setColor(primaryColor);
        c.drawRect(0, 0, 22, 17, p);
        p.setColor(accentColor);
        c.drawRect(1, 1, 11, 2, p);
        c.drawRect(1, 16, 11, 17, p);
        c.drawRect(4, 5, 8, 13, p);
        c.drawRect(3, 7, 9, 11, p);
        c.drawRect(12, 1, 22, 2, p);
        c.drawRect(12, 16, 22, 17, p);
        return bmp;
    }

    @NonNull
    private static String encode(@NonNull String s) {
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return s;
        }
    }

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

    private static TextView chip(FragmentActivity a, String label, boolean selected) {
        TextView t = new TextView(a);
        t.setText(label);
        t.setTextSize(12f);
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(selected ? ACCENT : ContextCompat.getColor(a, R.color.craze_text_secondary));
        t.setBackgroundResource(selected ? R.drawable.bg_craze_chip_selected : R.drawable.bg_craze_chip_unselected);
        t.setPadding(dp(a, 12), dp(a, 6), dp(a, 12), dp(a, 6));
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }

    private static LinearLayout.LayoutParams marginEndLp(FragmentActivity a, int endDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd(dp(a, endDp));
        return lp;
    }
}
