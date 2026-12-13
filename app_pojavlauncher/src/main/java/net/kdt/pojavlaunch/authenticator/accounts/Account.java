package net.kdt.pojavlaunch.authenticator.accounts;


import android.graphics.BitmapFactory;
import android.util.Log;

import net.kdt.pojavlaunch.*;
import net.kdt.pojavlaunch.authenticator.AuthType;
import net.kdt.pojavlaunch.utils.FileUtils;
import net.kdt.pojavlaunch.utils.JSONUtils;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

import android.graphics.Bitmap;

import androidx.annotation.Keep;

import com.google.gson.JsonParseException;

import org.apache.commons.io.IOUtils;

@Keep
public class Account {
    protected transient File mSaveLocation;
    public String accessToken = "0"; // access token
    public String profileId = "00000000-0000-0000-0000-000000000000"; // profile UUID, for obtaining skin
    public String username = "Steve";
    public AuthType authType = AuthType.LOCAL;
    public boolean isMicrosoft = false;
    public String refreshToken = "0";
    public String xuid;
    public long expiresAt;
    private transient volatile Bitmap mFaceCache;

    protected Account() {}

    public void updateSkinFace() {
        String skinFaceUrlTemplate = authType != null ? authType.skinUrl : null;
        if (skinFaceUrlTemplate == null || username == null || username.trim().isEmpty()) return;

        String encodedUsername;
        try {
            encodedUsername = URLEncoder.encode(username.trim(), "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            encodedUsername = username.trim();
        }

        List<String> candidates = new ArrayList<>();
        candidates.add(String.format(skinFaceUrlTemplate, encodedUsername));
        if (authType == AuthType.ELY_BY) {
            candidates.add("https://mineskin.eu/skin/" + encodedUsername);
        } else if (authType == AuthType.MICROSOFT) {
            candidates.add("https://mineskin.eu/skin/" + encodedUsername);
            candidates.add("https://mc-heads.net/skin/" + encodedUsername);
        }

        Log.i("SkinLoader", "Updating skin face for " + username);
        File skinFile = getSkinFaceFile();
        for (String urlStr : candidates) {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(urlStr).openConnection();
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(10000);
                connection.setRequestProperty("User-Agent", "CrazeLauncher");
                int code = connection.getResponseCode();
                if (code < 200 || code >= 300) continue;

                byte[] skinBytes;
                try (InputStream input = connection.getInputStream()) {
                    skinBytes = IOUtils.toByteArray(input);
                }
                Bitmap skinBitmap = BitmapFactory.decodeByteArray(skinBytes, 0, skinBytes.length);
                if (skinBitmap == null) continue;
                Bitmap skinFace = new SkinHeadRenderer().render(100, skinBitmap);
                skinBitmap.recycle();
                if (skinFace == null) continue;

                FileUtils.ensureParentDirectory(skinFile);
                // PNG keeps the pixel art sharp; lossy compression blurred it
                try (FileOutputStream fileOutputStream = new FileOutputStream(skinFile)) {
                    skinFace.compress(Bitmap.CompressFormat.PNG, 100, fileOutputStream);
                }
                mFaceCache = skinFace;
                Log.i("SkinLoader", "Update skin face success from " + urlStr);
                return;
            } catch (IOException e) {
                Log.w("SkinLoader", "Skin fetch failed for " + urlStr, e);
            } finally {
                if (connection != null) connection.disconnect();
            }
        }
    }

    public boolean isLocal(){
        return accessToken == null || accessToken.equals("0");
    }

    public boolean isMicrosoftAccount() {
        return authType == AuthType.MICROSOFT && !isLocal();
    }

    public boolean isElyByAccount() {
        return authType == AuthType.ELY_BY && !isLocal();
    }

    public Account toLocal() {
        Account localAccount = new Account();
        localAccount.username = this.username;
        localAccount.authType = AuthType.LOCAL;
        return localAccount;
    }

    public void save() throws IOException {
        if(mSaveLocation == null) throw new RuntimeException("Not supposed to save ephemeral account");
        FileUtils.ensureParentDirectory(mSaveLocation);
        JSONUtils.writeToFile(mSaveLocation, this);
    }

    public Account reload() {
        try {
            Account account = JSONUtils.readFromFile(mSaveLocation, Account.class);
            if(account == null) return null;
            account.mSaveLocation = mSaveLocation;
            return account;
        }catch (IOException | JsonParseException e) {
            return null;
        }
    }

    public Bitmap getSkinFace(){
        if(isLocal()) return null;
        File skinFaceFile = getSkinFaceFile();
        if(!skinFaceFile.exists()) return null;
        if(mFaceCache == null) {
            mFaceCache = BitmapFactory.decodeFile(skinFaceFile.getAbsolutePath());
        }
        return mFaceCache;
    }

    private File getSkinFaceFile() {
        String authName = authType != null ? authType.name() : "LOCAL";
        return new File(Tools.DIR_CACHE, "skin-face-" + profileId + "-" + authName + ".webp");
    }
}
