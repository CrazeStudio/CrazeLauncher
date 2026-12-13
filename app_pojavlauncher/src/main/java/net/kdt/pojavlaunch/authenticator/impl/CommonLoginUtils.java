package net.kdt.pojavlaunch.authenticator.impl;

import android.util.Log;

import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.authenticator.model.OAuthTokenResponse;

import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import git.artdeell.mojo.R;

public class CommonLoginUtils {

    public static OAuthTokenResponse exchangeAuthCode(URL url, String formData) throws IOException {
        HttpURLConnection conn = (HttpURLConnection)url.openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(15000);
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("charset", "utf-8");
        conn.setRequestProperty("Content-Length", Integer.toString(formData.getBytes(StandardCharsets.UTF_8).length));
        conn.setRequestMethod("POST");
        conn.setUseCaches(false);
        conn.setDoInput(true);
        conn.setDoOutput(true);
        conn.connect();
        try(OutputStream wr = conn.getOutputStream()) {
            wr.write(formData.getBytes(StandardCharsets.UTF_8));
        }
        if(conn.getResponseCode() >= 200 && conn.getResponseCode() < 300) {
            try (InputStreamReader reader = new InputStreamReader(conn.getInputStream())) {
                return Tools.GLOBAL_GSON.fromJson(reader, OAuthTokenResponse.class);
            } finally {
                conn.disconnect();
            }
        }else{
            throw getResponseThrowable(conn);
        }
    }

    /**
     * @param data A series of strings: key1, value1, key2, value2...
     * @return the data converted as a form string for a POST request
     */
    public static String convertToFormData(String... data) throws UnsupportedEncodingException {
        StringBuilder builder = new StringBuilder();
        for(int i=0; i<data.length; i+=2){
            String key = data[i];
            String val = data[i+1];
            if (key == null || val == null) {
                throw new IllegalArgumentException("Missing OAuth form field: " + key);
            }
            if (builder.length() > 0) builder.append("&");
            builder.append(URLEncoder.encode(key, "UTF-8"))
                    .append("=")
                    .append(URLEncoder.encode(val, "UTF-8"));
        }
        return builder.toString();
    }

    public static RuntimeException getResponseThrowable(HttpURLConnection conn) throws IOException {
        int code = conn.getResponseCode();
        String message = conn.getResponseMessage();
        String body = null;
        try {
            InputStream err = conn.getErrorStream();
            if (err != null) {
                body = Tools.read(err);
            }
        } catch (Exception ignored) {}
        Log.i("MicrosoftLogin", "Error code: " + code + ": " + message + (body != null ? " | " + body : ""));
        if(code == 429) {
            return new PresentedException(R.string.microsoft_login_retry_later);
        }
        String detail = extractErrorDetail(body);
        if (detail != null && !detail.isEmpty()) {
            return new RuntimeException(message + " (" + code + "): " + detail);
        }
        return new RuntimeException(message + " (" + code + ")");
    }

    private static String extractErrorDetail(String body) {
        if (body == null || body.trim().isEmpty()) return null;
        try {
            JSONObject obj = new JSONObject(body);
            for (String key : new String[]{"error_description", "errorMessage", "message", "Message", "error"}) {
                String v = obj.optString(key, "");
                if (!v.isEmpty()) return v;
            }
        } catch (Exception ignored) {
            return body.length() > 200 ? body.substring(0, 200) : body;
        }
        return null;
    }
}
