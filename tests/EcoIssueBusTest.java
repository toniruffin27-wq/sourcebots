package com.sourcebots.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.file.Files;

/** v0.9.0 IssueEvent schema, redaction, GitHub Issues labels/body, durable outbox, dedupe and backoff. */
public class EcoIssueBusTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    static void throwsIllegal(Runnable r, String m) { n++; try { r.run(); } catch (IllegalArgumentException e) { return; } throw new AssertionError(m); }

    public static void main(String[] args) throws Exception {
        long now = 1_800_000_000_000L;
        JSONObject e = EcoIssueEvent.createNow("0.9.0", "error", "network", "BRIDGE_TIMEOUT",
                "Bridge timed out with Bearer abcdefghijklmnop and github_pat_1234567890abcdefghij", "build", "request", "at x", 2500);
        eq(EcoIssueEvent.validate(e).size(), 0, "valid IssueEvent");
        eq(e.getString("app"), "source_bots", "app id");
        eq(e.getString("category"), "network", "category");
        ok(e.getString("message").contains("[redacted]"), "bearer redacted");
        ok(!e.getString("message").contains("github_pat_"), "GitHub token redacted");
        eq(e.getString("dedupe_key").startsWith("source_bots:BRIDGE_TIMEOUT:"), true, "dedupe key prefix");
        ok(e.getString("fingerprint").matches("[0-9a-f]{64}"), "sha256 fingerprint");
        eq(EcoIssueEvent.fingerprint("source_bots", "BRIDGE_TIMEOUT", "  " + e.getString("message").toUpperCase(java.util.Locale.US) + "  "), e.getString("fingerprint"), "fingerprint normalizes message");
        eq(e.getBoolean("reported_to_hub"), false, "starts unreported");
        eq(e.getJSONObject("context").getString("screen"), "build", "context screen");
        eq(e.getLong("duration_ms"), 2500L, "duration ms");

        JSONArray labels = EcoIssueEvent.labels(e);
        eq(labels.length(), 3, "three labels");
        eq(labels.getString(0), "issue-event", "issue-event label");
        eq(labels.getString(1), "app:source_bots", "app label");
        eq(labels.getString(2), "severity:error", "severity label");
        ok(EcoIssueEvent.title(e).startsWith("[IssueEvent] source_bots BRIDGE_TIMEOUT: "), "issue title");
        ok(EcoIssueEvent.title(e).length() <= 130, "title bounded");
        ok(EcoIssueEvent.body(e).contains("```json") && EcoIssueEvent.body(e).contains(e.getString("id")), "body has fenced JSON");
        JSONObject req = EcoIssueEvent.githubIssueRequest(e);
        eq(req.getJSONArray("labels").getString(0), "issue-event", "request carries labels");
        ok(req.getString("body").contains("source_bots"), "request body names app");
        eq(EcoIssueEvent.markReported(e).getBoolean("reported_to_hub"), true, "mark reported");
        eq(e.getBoolean("reported_to_hub"), false, "mark reported copies");

        JSONObject bad = new JSONObject(e.toString()).put("app", "unknown_app");
        ok(EcoIssueEvent.validate(bad).size() > 0, "unknown app rejected");
        bad = new JSONObject(e.toString()).put("severity", "fatal");
        ok(EcoIssueEvent.validate(bad).size() > 0, "bad severity rejected");
        bad = new JSONObject(e.toString()).put("fingerprint", "xyz");
        ok(EcoIssueEvent.validate(bad).size() > 0, "bad fingerprint rejected");
        ok(!EcoIssueEvent.redact("sk-abcdefghijklmnopqrstuvwxyz").contains("abcdefghijklmnop"), "sk key redacted");
        ok(!EcoIssueEvent.redact("{\"token\":\"abcdef123456\"}").contains("abcdef123456"), "token assignment redacted");

        java.nio.file.Path dir = Files.createTempDirectory("sb-outbox");
        EcoIssueOutbox outbox = new EcoIssueOutbox(dir.toFile());
        eq(outbox.size(), 0, "empty outbox");
        eq(outbox.enqueue(e), true, "first event queued");
        eq(outbox.enqueue(e), false, "same fingerprint deduped");
        JSONObject other = EcoIssueEvent.createNow("0.9.0", "warning", "build", "GRADLE_FAIL", "Gradle failed", "build", "assemble", "", 0);
        eq(outbox.enqueue(other), true, "second event queued");
        eq(outbox.size(), 2, "two events");
        eq(outbox.pending(now).size(), 2, "both pending now");
        final JSONObject invalidEvent = new JSONObject(e.toString()).put("app", "unknown_app");
        throwsIllegal(() -> outbox.enqueue(invalidEvent), "invalid event refused");

        String fp = e.getString("fingerprint");
        eq(outbox.recordFailure(fp, now), now + 60_000L, "first retry 1 minute");
        eq(outbox.attempts(fp), 1, "attempt recorded");
        eq(outbox.pending(now).size(), 1, "failed event withheld until retry");
        eq(outbox.pending(now + 60_000L).size(), 2, "due again after 1 minute");
        eq(outbox.recordFailure(fp, now), now + 5 * 60_000L, "second retry 5 minutes");
        eq(outbox.recordFailure(fp, now), now + 15 * 60_000L, "third retry 15 minutes");
        eq(outbox.recordFailure(fp, now), now + 60 * 60_000L, "fourth retry 1 hour");
        eq(outbox.recordFailure(fp, now), now + 60 * 60_000L, "later retries stay 1 hour");
        eq(outbox.attempts(fp), 5, "attempt count survives");

        EcoIssueOutbox reopened = new EcoIssueOutbox(dir.toFile());
        eq(reopened.size(), 2, "queue survives reopen");
        eq(reopened.attempts(fp), 5, "backoff state survives reopen");
        eq(reopened.nextAttemptAt(fp), now + 60 * 60_000L, "next attempt survives reopen");
        eq(reopened.markReported(fp), true, "sent event removed");
        eq(reopened.size(), 1, "one left");
        ok(Files.exists(dir.resolve("issue-outbox.json")), "outbox file written");

        System.out.println("EcoIssueBusTest PASS (" + n + " checks)");
    }
}
