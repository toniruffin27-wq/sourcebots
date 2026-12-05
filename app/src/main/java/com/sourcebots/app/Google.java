package com.sourcebots.app;

import android.content.SharedPreferences;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

/**
 * Google Drive: OAuth installed-app flow with PKCE and a loopback redirect (http://127.0.0.1:PORT), using the
 * client ID she types in Settings (Desktop-app client). Nothing is built in. Tokens live in KeyBox (Android Keystore).
 * All calls are blocking; the activity runs them on its background thread.
 */
final class Google {
    private Google() {}
    static final String SCOPE = "https://www.googleapis.com/auth/drive";
    static final String AUTH = "https://accounts.google.com/o/oauth2/v2/auth";
    static final String TOKEN = "https://oauth2.googleapis.com/token";
    static final String API = "https://www.googleapis.com/drive/v3/files";
    static final String UPLOAD = "https://www.googleapis.com/upload/drive/v3/files";
    static final String S_REFRESH = "GDRIVE_REFRESH_TOKEN", S_CSECRET = "GDRIVE_CLIENT_SECRET";

    static String clientId(SharedPreferences p) { return p.getString("gClientId", "").trim(); }
    static boolean connected(SharedPreferences p) { return KeyBox.hasSecret(p, S_REFRESH); }
    static void disconnect(SharedPreferences p) { KeyBox.removeSecret(p, S_REFRESH); access = null; }

    private static volatile String access; private static volatile long accessUntil;

    /** One sign-in attempt. Prepare() opens the loopback port and returns the URL for the browser; finish() waits for the code. */
    static final class Flow {
        final ServerSocket server; final String verifier, state, redirect, url;
        Flow(String clientId) throws Exception {
            if (clientId.isEmpty()) throw new Exception("Add your Google client ID in Settings first.");
            server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
            server.setSoTimeout(300_000);
            byte[] r = new byte[32]; new SecureRandom().nextBytes(r);
            verifier = b64(r);
            byte[] s = new byte[16]; new SecureRandom().nextBytes(s); state = b64(s);
            redirect = "http://127.0.0.1:" + server.getLocalPort();
            String challenge = b64(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
            url = AUTH + "?client_id=" + enc(clientId) + "&redirect_uri=" + enc(redirect) + "&response_type=code&scope=" + enc(SCOPE)
                    + "&code_challenge=" + challenge + "&code_challenge_method=S256&state=" + state + "&access_type=offline&prompt=consent";
        }
        /** Waits (up to 5 min) for Google to redirect back, then trades the code for tokens. */
        void finish(SharedPreferences p) throws Exception {
            String code = null, err = null;
            try (ServerSocket ss = server) {
                while (code == null && err == null) {
                    try (Socket c = ss.accept()) {
                        c.setSoTimeout(10000);
                        InputStream in = c.getInputStream();
                        StringBuilder line = new StringBuilder(); int ch;
                        while ((ch = in.read()) != -1 && ch != '\n' && line.length() < 4096) line.append((char) ch);
                        String l = line.toString();
                        String q = l.contains("?") && l.contains(" HTTP") ? l.substring(l.indexOf('?') + 1, l.lastIndexOf(" HTTP")) : "";
                        String st = param(q, "state");
                        boolean ours = state.equals(st);
                        if (ours) { code = param(q, "code"); err = param(q, "error"); if (code == null && err == null) err = "no code"; }
                        String body = ours ? (code != null ? "SourceBots is connected to Google Drive. You can go back to SourceBots now." : "Google sign-in didn't finish (" + err + "). Go back to SourceBots and try again.") : "Waiting for Google sign-in.";
                        OutputStream o = c.getOutputStream();
                        byte[] b = ("<html><body style='font:20px sans-serif;padding:24px'>" + body + "</body></html>").getBytes(StandardCharsets.UTF_8);
                        o.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                        o.write(b); o.flush();
                    }
                }
            }
            if (err != null) throw new Exception("Google said: " + err);
            String form = "code=" + enc(code) + "&client_id=" + enc(clientId(p)) + "&redirect_uri=" + enc(redirect)
                    + "&grant_type=authorization_code&code_verifier=" + verifier;
            String cs = KeyBox.getSecret(p, S_CSECRET);
            if (cs != null && !cs.isEmpty()) form += "&client_secret=" + enc(cs);
            JSONObject t = new JSONObject(http("POST", TOKEN, null, "application/x-www-form-urlencoded", form.getBytes(StandardCharsets.UTF_8), null));
            String rt = t.optString("refresh_token");
            if (rt.isEmpty()) throw new Exception("Google didn't return a refresh token. Remove SourceBots at myaccount.google.com/permissions and try again.");
            KeyBox.putSecret(p, S_REFRESH, rt);
            access = t.optString("access_token"); accessUntil = System.currentTimeMillis() + t.optLong("expires_in", 3000) * 1000 - 60000;
        }
        void cancel() { try { server.close(); } catch (Exception ignored) {} }
    }

    static String token(SharedPreferences p) throws Exception {
        if (access != null && System.currentTimeMillis() < accessUntil) return access;
        String rt = KeyBox.getSecret(p, S_REFRESH);
        if (rt == null) throw new Exception("Google Drive isn't connected. Open Settings, Google Drive, Connect.");
        String form = "refresh_token=" + enc(rt) + "&client_id=" + enc(clientId(p)) + "&grant_type=refresh_token";
        String cs = KeyBox.getSecret(p, S_CSECRET);
        if (cs != null && !cs.isEmpty()) form += "&client_secret=" + enc(cs);
        JSONObject t = new JSONObject(http("POST", TOKEN, null, "application/x-www-form-urlencoded", form.getBytes(StandardCharsets.UTF_8), null));
        access = t.optString("access_token"); accessUntil = System.currentTimeMillis() + t.optLong("expires_in", 3000) * 1000 - 60000;
        return access;
    }

    static final class F {
        String id, name, mime, modified; long size; boolean folder;
        String label() { return (folder ? "\uD83D\uDCC1 " : "") + name + (folder ? "" : "  \u00b7 " + human(size)) + (modified == null || modified.length() < 10 ? "" : "  \u00b7 " + modified.substring(0, 10)); }
    }

    /** folderId "root" or an id; search null for a folder listing, otherwise a name search across all of Drive. */
    static List<F> list(SharedPreferences p, String folderId, String search) throws Exception {
        String q = search == null ? "'" + folderId.replace("'", "") + "' in parents and trashed=false"
                : "name contains '" + search.replace("\\", "\\\\").replace("'", "\\'") + "' and trashed=false";
        String u = API + "?pageSize=200&orderBy=folder,modifiedTime desc&fields=" + enc("files(id,name,mimeType,size,modifiedTime)") + "&q=" + enc(q);
        JSONArray a = new JSONObject(http("GET", u, token(p), null, null, null)).optJSONArray("files");
        List<F> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i); F f = new F();
            f.id = o.optString("id"); f.name = o.optString("name"); f.mime = o.optString("mimeType"); f.size = o.optLong("size");
            f.modified = o.optString("modifiedTime"); f.folder = "application/vnd.google-apps.folder".equals(f.mime);
            out.add(f);
        }
        return out;
    }

    /** Downloads a file (Google Docs/Sheets/Slides are exported as PDF) into dest. */
    static void download(SharedPreferences p, F f, File dest) throws Exception {
        String u = f.mime.startsWith("application/vnd.google-apps.") ? API + "/" + f.id + "/export?mimeType=application%2Fpdf" : API + "/" + f.id + "?alt=media";
        try (FileOutputStream o = new FileOutputStream(dest)) { http("GET", u, token(p), null, null, o); }
    }

    /** Returns an existing file with that exact name in the folder, or null (so the caller can confirm an overwrite). */
    static F find(SharedPreferences p, String folderId, String name) throws Exception {
        String q = "'" + folderId.replace("'", "") + "' in parents and trashed=false and name = '" + name.replace("\\", "\\\\").replace("'", "\\'") + "'";
        JSONArray a = new JSONObject(http("GET", API + "?fields=" + enc("files(id,name,mimeType,size,modifiedTime)") + "&q=" + enc(q), token(p), null, null, null)).optJSONArray("files");
        if (a == null || a.length() == 0) return null;
        F f = new F(); JSONObject o = a.getJSONObject(0); f.id = o.optString("id"); f.name = o.optString("name"); f.mime = o.optString("mimeType"); f.size = o.optLong("size");
        return f;
    }

    /** New file (overwriteId null) or replaces the content of overwriteId. Never link-shares anything. */
    static String upload(SharedPreferences p, String folderId, String name, String mime, byte[] data, String overwriteId) throws Exception {
        String boundary = "sb" + System.nanoTime();
        JSONObject meta = new JSONObject();
        if (overwriteId == null) { meta.put("name", name); meta.put("parents", new JSONArray().put(folderId)); }
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(("--" + boundary + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n" + meta + "\r\n--" + boundary + "\r\nContent-Type: " + mime + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        b.write(data);
        b.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        String u = (overwriteId == null ? UPLOAD : UPLOAD + "/" + overwriteId) + "?uploadType=multipart&fields=id";
        String r = http(overwriteId == null ? "POST" : "PATCH", u, token(p), "multipart/related; boundary=" + boundary, b.toByteArray(), null);
        return new JSONObject(r).optString("id");
    }

    /** "Delete" moves it to Drive's trash, so it can still be restored from drive.google.com for 30 days. */
    static void trash(SharedPreferences p, String id) throws Exception {
        http("PATCH", API + "/" + id + "?fields=id", token(p), "application/json", "{\"trashed\":true}".getBytes(StandardCharsets.UTF_8), null);
    }

    static String http(String method, String url, String bearer, String ctype, byte[] body, OutputStream sink) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000); c.setReadTimeout(120000);
        if ("PATCH".equals(method)) { c.setRequestMethod("POST"); c.setRequestProperty("X-HTTP-Method-Override", "PATCH"); } else c.setRequestMethod(method);
        if (bearer != null) c.setRequestProperty("Authorization", "Bearer " + bearer);
        if (body != null) { c.setDoOutput(true); c.setRequestProperty("Content-Type", ctype); c.setFixedLengthStreamingMode(body.length); try (OutputStream o = c.getOutputStream()) { o.write(body); } }
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        if (code < 400 && sink != null) { byte[] buf = new byte[65536]; int n; while ((n = in.read(buf)) > 0) sink.write(buf, 0, n); in.close(); return ""; }
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        if (in != null) { byte[] buf = new byte[16384]; int n; while ((n = in.read(buf)) > 0) o.write(buf, 0, n); in.close(); }
        String s = o.toString("UTF-8");
        if (code >= 400) {
            if (code == 401) access = null;
            String msg = s;
            try { JSONObject e = new JSONObject(s); Object er = e.opt("error"); msg = er instanceof JSONObject ? ((JSONObject) er).optString("message") : e.optString("error_description", String.valueOf(er)); } catch (Exception ignored) {}
            throw new Exception("Google error " + code + ": " + (msg.length() > 300 ? msg.substring(0, 300) : msg));
        }
        return s;
    }

    static String human(long n) { return n < 1024 ? n + " B" : n < 1048576 ? (n / 1024) + " KB" : String.format(java.util.Locale.US, "%.1f MB", n / 1048576.0); }
    private static String enc(String s) { try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; } }
    private static String b64(byte[] b) { return Base64.encodeToString(b, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING); }
    private static String param(String q, String k) {
        for (String kv : q.split("&")) { int i = kv.indexOf('='); if (i > 0 && kv.substring(0, i).equals(k)) try { return URLDecoder.decode(kv.substring(i + 1), "UTF-8"); } catch (Exception e) { return null; } }
        return null;
    }
}
