package net.kdt.pojavlaunch.utils;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.util.Log;

import net.kdt.pojavlaunch.authenticator.accounts.Account;
import net.kdt.pojavlaunch.authenticator.accounts.Accounts;

import org.apache.commons.io.FileUtils;

import java.io.File;

/**
 * Vanilla Minecraft only draws capes that come from the player's online profile, so a resource
 * pack cannot add one. This hands the chosen cape to the CustomSkinLoader mod instead.
 */
public final class CslCapeExporter {
    private static final String TAG = "CslCapeExporter";

    private CslCapeExporter() {}

    public static void apply(Context context, File gameDir) {
        try {
            File cape = LocalSkinManager.getSavedCapeFile(context);
            boolean enabled = cape.isFile() && LocalSkinManager.isOverrideOnlineSkin(context);
            if (enabled) keepElytraVisible(cape, new File(gameDir, "resourcepacks/CrazeLocalSkin"));

            Account account = Accounts.getCurrent();
            if (account == null || !account.username.matches("[A-Za-z0-9_]{1,16}")) return;
            File dir = new File(gameDir, "CustomSkinLoader/LocalSkin/capes");
            File target = new File(dir, account.username + ".png");
            File marker = new File(dir, account.username + ".craze");
            // Never touch a cape the user put there by hand.
            if (target.exists() && !marker.exists()) return;
            if (enabled) {
                FileUtils.copyFile(cape, target);
                marker.createNewFile();
            } else if (marker.exists()) {
                target.delete();
                marker.delete();
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not export the cape", e);
        }
    }

    /** A cape sheet with an empty elytra area would make the elytra invisible. */
    private static void keepElytraVisible(File cape, File pack) {
        Bitmap bitmap = BitmapFactory.decodeFile(cape.getAbsolutePath());
        if (bitmap == null) return;
        int s = Math.max(1, bitmap.getWidth() / 64);
        boolean hasElytra = false;
        for (int x = 22 * s; x < Math.min(46 * s, bitmap.getWidth()) && !hasElytra; x++) {
            for (int y = 0; y < Math.min(22 * s, bitmap.getHeight()); y++) {
                if (Color.alpha(bitmap.getPixel(x, y)) != 0) {
                    hasElytra = true;
                    break;
                }
            }
        }
        bitmap.recycle();
        if (hasElytra) return;
        new File(pack, "assets/minecraft/textures/entity/elytra.png").delete();
        new File(pack, "assets/minecraft/textures/entity/equipment/wings/elytra.png").delete();
    }
}
