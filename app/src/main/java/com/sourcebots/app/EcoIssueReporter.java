package com.sourcebots.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * v0.9.0 local IssueEvent reporter and GitHub Issues outbox flusher.
 * A missing PAT or a network failure keeps the event in the durable outbox and retries with backoff.
 * The token is read from KeyBox, sent only to api.github.com, and never logged.
 */
public final class EcoIssueReporter {
    public static final String ISSUES_URL = "https://api.github.com/repos/toniruffin27-wq/Source-Hub/issues";
    private final Context ctx;
    private final SharedPreferences prefs;
    private final EcoIssueOutbox outbox;
    private final String appVersion;
    private final File dir;

    public EcoIssueReporter(Context ctx, SharedPreferences prefs, String appVersion) {
        this.ctx = ctx.getApplicationContext();
        this.prefs = prefs;
        this.appVersion = appVersion == null ? AppVersion.NAME : appVersion;
        this.dir = new File(this.ctx.getFilesDir(), "ecosystem");
        this.outbox = new EcoIssueOutbox(dir);
    }

    /** Builds, redacts, queues, and tries to send one issue event. Returns the stored event. */
    public JSONObject report(String severity, String category, String code, String message,
                             String screen, String operation, String stack, long durationMs) {
        JSONObject event = EcoIssueEvent.createNow(appVersion, severity, category, code, message,
                screen, operation, stack, durationMs);
        outbox.enqueue(event);
        flush();
        return event;
    }

    /** One warning per fingerprint, never a stream of repeat alerts. */
    private void warnOnce(JSONObject event, String why) {
        String fp = event.optString("fingerprint");
        String key = "issueWarned:" + fp;
        if (prefs.getBoolean(key, false)) return;
        prefs.edit().putBoolean(key, true).apply();
        EcoNotify.issue(ctx, ("issue-" + fp).hashCode(), "Source Bots issue saved",
                why + " It stays in the local outbox and will retry.");
    }

    /** Attempts to flush every due event. Returns the number sent successfully. */
    public int flush() {
        String token = KeyBox.getSecret(prefs, GitHub.S_TOKEN);
        List<JSONObject> due = outbox.pending(System.currentTimeMillis());
        if (due.isEmpty()) return 0;
        if (token == null || token.trim().isEmpty()) {
            for (JSONObject e : due) warnOnce(e, "No GitHub token is saved, so the issue was not sent.");
            return 0;
        }
        int sent = 0;
        long now = System.currentTimeMillis();
        for (JSONObject e : due) {
            String fp = e.optString("fingerprint");
            try {
                int code = post(token, EcoIssueEvent.githubIssueRequest(e));
                if (code == 201 || code == 200) {
                    outbox.markReported(fp);
                    prefs.edit().remove("issueWarned:" + fp).apply();
                    sent++;
                } else {
                    outbox.recordFailure(fp, now);
                    warnOnce(e, "GitHub refused the issue event (HTTP " + code + ").");
                }
            } catch (Exception ex) {
                outbox.recordFailure(fp, now);
                warnOnce(e, "Could not reach GitHub. Check the network.");
            }
        }
        return sent;
    }

    private int post(String token, JSONObject body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(ISSUES_URL).openConnection();
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            c.setRequestProperty("User-Agent", "SourceBots");
            c.setRequestProperty("Content-Type", "application/json");
            byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream out = c.getOutputStream()) { out.write(bytes); }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            if (in != null) { try (InputStream close = in) { while (close.read() != -1) { /* drain */ } } }
            return code;
        } finally { c.disconnect(); }
    }

    public int pendingCount() { return outbox.size(); }
    public void clearForTest() { outbox.clear(); }
}
