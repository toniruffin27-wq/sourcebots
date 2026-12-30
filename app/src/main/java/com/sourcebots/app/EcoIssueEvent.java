package com.sourcebots.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * v0.9.0 IssueEvent builder, redactor, validator, and GitHub Issues queue payload.
 * Pure Java (org.json only). Secrets are redacted before hashing or storage.
 */
public final class EcoIssueEvent {
    private EcoIssueEvent() {}

    public static final String APP = "source_bots";
    public static final String[] APPS = {"source_hub", "great_source_ai", "source_bots", "source_ai_reader", "source_music"};
    public static final String[] SEVERITIES = {"error", "warning", "info"};
    public static final String[] CATEGORIES = {"runtime", "build", "sync", "network", "logic"};
    public static final String ISSUE_LABEL = "issue-event";
    private static final Set<String> APP_SET = new HashSet<>(Arrays.asList(APPS));
    private static final Set<String> SEV_SET = new HashSet<>(Arrays.asList(SEVERITIES));
    private static final Set<String> CAT_SET = new HashSet<>(Arrays.asList(CATEGORIES));

    /** Redacts tokens, bearer values, and common secret assignments. Never returns null. */
    public static String redact(String s) {
        if (s == null) return "";
        String out = s;
        out = out.replaceAll("(?i)github_pat_[A-Za-z0-9_]{12,}", "[redacted-token]");
        out = out.replaceAll("(?i)\\bgh[pousr]_[A-Za-z0-9]{12,}\\b", "[redacted-token]");
        out = out.replaceAll("(?i)\\bsk-[A-Za-z0-9_-]{12,}", "[redacted-key]");
        out = out.replaceAll("(?i)(Bearer\\s+)[A-Za-z0-9._~+/=-]{8,}", "$1[redacted]");
        out = out.replaceAll("(?i)((?:api[_-]?key|access[_-]?token|token|secret|password|passwd|authorization)[\"']?\\s*[:=]\\s*[\"']?)[^\\s,;\"'}]{4,}", "$1[redacted]");
        return out;
    }

    public static String normalizeMessage(String message) {
        String s = message == null ? "" : message.toLowerCase(Locale.US);
        return s.replaceAll("\\s+", " ").trim();
    }

    public static String sha256(String s) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest((s == null ? "" : s).getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (byte x : h) b.append(String.format(Locale.US, "%02x", x));
            return b.toString();
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    public static String fingerprint(String app, String code, String message) {
        return sha256((app == null ? "" : app) + "|" + (code == null ? "" : code) + "|" + normalizeMessage(message));
    }

    public static JSONObject create(String app, String appVersion, String severity, String category, String code,
                                    String message, String screen, String operation, String stack,
                                    long durationMs, long nowMs) {
        try {
            String safeCode = redact(code == null ? "" : code.trim());
            String safeMessage = redact(message == null ? "" : message.trim());
            String fp = fingerprint(app, safeCode, safeMessage);
            JSONObject context = new JSONObject().put("screen", redact(screen == null ? "" : screen))
                    .put("operation", redact(operation == null ? "" : operation));
            JSONObject o = new JSONObject();
            o.put("id", UUID.randomUUID().toString());
            o.put("created_at", EcosystemProtocol.iso(nowMs <= 0 ? System.currentTimeMillis() : nowMs));
            o.put("app", app == null ? APP : app);
            o.put("app_version", appVersion == null ? "" : appVersion);
            o.put("severity", severity == null ? "error" : severity);
            o.put("category", category == null ? "runtime" : category);
            o.put("code", safeCode);
            o.put("message", safeMessage);
            o.put("context", context);
            o.put("stack", redact(stack == null ? "" : stack));
            o.put("fingerprint", fp);
            o.put("dedupe_key", (app == null ? APP : app) + ":" + safeCode + ":" + fp.substring(0, 16));
            o.put("duration_ms", Math.max(0, durationMs));
            o.put("reported_to_hub", false);
            List<String> errors = validate(o);
            if (!errors.isEmpty()) throw new IllegalArgumentException("Invalid IssueEvent: " + EcosystemProtocol.errorsText(errors));
            return o;
        } catch (IllegalArgumentException e) { throw e; }
        catch (Exception e) { throw new IllegalArgumentException(e.getMessage(), e); }
    }

    public static JSONObject createNow(String appVersion, String severity, String category, String code,
                                       String message, String screen, String operation, String stack, long durationMs) {
        return create(APP, appVersion, severity, category, code, message, screen, operation, stack, durationMs, System.currentTimeMillis());
    }

    public static JSONObject markReported(JSONObject event) {
        try {
            JSONObject copy = new JSONObject(event.toString());
            copy.put("reported_to_hub", true);
            return copy;
        } catch (Exception e) { return event; }
    }

    public static List<String> validate(JSONObject o) {
        List<String> e = new ArrayList<>();
        if (o == null) { e.add("event is null"); return e; }
        if (!EcosystemProtocol.isUuid(o.optString("id", ""))) e.add("id must be a UUID");
        if (!EcosystemProtocol.isIso(o.optString("created_at", ""))) e.add("created_at must be ISO-8601 UTC");
        if (!APP_SET.contains(o.optString("app", ""))) e.add("app is invalid");
        if (!(o.opt("app_version") instanceof String)) e.add("app_version must be a string");
        if (!SEV_SET.contains(o.optString("severity", ""))) e.add("severity is invalid");
        if (!CAT_SET.contains(o.optString("category", ""))) e.add("category is invalid");
        if (o.optString("code", "").trim().isEmpty()) e.add("code is required");
        if (o.optString("message", "").trim().isEmpty()) e.add("message is required");
        JSONObject c = o.optJSONObject("context");
        if (c == null) e.add("context must be an object");
        else {
            if (!(c.opt("screen") instanceof String)) e.add("context.screen must be a string");
            if (!(c.opt("operation") instanceof String)) e.add("context.operation must be a string");
        }
        if (!(o.opt("stack") instanceof String)) e.add("stack must be a string");
        String fp = o.optString("fingerprint", "");
        if (!fp.matches("[0-9a-f]{64}")) e.add("fingerprint must be 64 lowercase hex characters");
        if (o.optString("dedupe_key", "").trim().isEmpty()) e.add("dedupe_key is required");
        if (o.optLong("duration_ms", -1) < 0) e.add("duration_ms must be non-negative");
        if (!(o.opt("reported_to_hub") instanceof Boolean)) e.add("reported_to_hub must be a boolean");
        return e;
    }

    public static JSONArray labels(JSONObject event) {
        JSONArray a = new JSONArray();
        a.put(ISSUE_LABEL);
        a.put("app:" + event.optString("app", APP));
        a.put("severity:" + event.optString("severity", "error"));
        return a;
    }

    public static String shortMessage(String message, int max) {
        String m = normalizeMessage(message);
        if (m.isEmpty()) return "(no message)";
        int limit = Math.max(8, max);
        return m.length() <= limit ? m : m.substring(0, limit - 3).trim() + "...";
    }

    public static String title(JSONObject event) {
        return "[IssueEvent] " + event.optString("app", APP) + " " + event.optString("code", "issue")
                + ": " + shortMessage(event.optString("message", ""), 80);
    }

    public static String body(JSONObject event) {
        JSONObject ctx = event.optJSONObject("context");
        StringBuilder b = new StringBuilder();
        b.append("Source ecosystem issue event\n\n");
        b.append("- App: ").append(event.optString("app")).append(" ").append(event.optString("app_version")).append('\n');
        b.append("- Severity: ").append(event.optString("severity")).append('\n');
        b.append("- Category: ").append(event.optString("category")).append('\n');
        b.append("- Code: ").append(event.optString("code")).append('\n');
        b.append("- Message: ").append(event.optString("message")).append('\n');
        if (ctx != null) b.append("- Where: ").append(ctx.optString("screen")).append(" / ").append(ctx.optString("operation")).append('\n');
        b.append("- Dedupe: ").append(event.optString("dedupe_key")).append("\n\n");
        b.append("```json\n").append(event.toString()).append("\n```\n");
        return b.toString();
    }

    public static JSONObject githubIssueRequest(JSONObject event) {
        try {
            return new JSONObject().put("title", title(event)).put("body", body(event)).put("labels", labels(event));
        } catch (Exception e) { throw new RuntimeException(e); }
    }
}
