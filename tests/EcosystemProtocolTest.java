package com.sourcebots.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** v0.9.0 shared ecosystem protocol: all six schemas, validation, decomposition, handoff and thread resume. */
public class EcosystemProtocolTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    static void throwsIllegal(Runnable r, String m) { n++; try { r.run(); } catch (IllegalArgumentException e) { return; } throw new AssertionError(m); }

    public static void main(String[] args) throws Exception {
        JSONObject schema = new JSONObject(new String(Files.readAllBytes(Paths.get("docs/ecosystem/schemas.json")), StandardCharsets.UTF_8));
        JSONObject defs = schema.getJSONObject("$defs");
        for (String key : new String[]{"IdeaBrief", "BotPlan", "BuildPacket", "GitHubRun", "BuildReport", "IssueEvent"})
            ok(defs.has(key) && defs.getJSONObject(key).has("properties"), "schemas.json has " + key);

        JSONArray attachments = new JSONArray().put(new JSONObject().put("kind", "link").put("value", "https://example.com/spec"));
        JSONObject brief = EcosystemProtocol.newIdeaBrief("source_bots", "", "Add issue queue", "Build an issue queue with triage states",
                Arrays.asList("Zero spend", "Keep bridge working"), Arrays.asList("Events show in Source Hub", "Duplicates are ignored"), "high", attachments);
        eq(EcosystemProtocol.validateIdeaBrief(brief).size(), 0, "valid IdeaBrief");
        eq(brief.getString("source_app"), "source_bots", "source app");
        eq(brief.getString("priority"), "high", "priority");
        eq(brief.getJSONArray("attachments").length(), 1, "attachment kept");
        ok(EcosystemProtocol.isIso(brief.getString("created_at")), "created_at ISO");
        JSONObject badBrief = new JSONObject(brief.toString()).put("priority", "urgent");
        ok(EcosystemProtocol.validateIdeaBrief(badBrief).size() > 0, "bad priority rejected");
        throwsIllegal(() -> EcosystemProtocol.planFromBrief(badBrief), "planFromBrief rejects bad brief");

        JSONObject plan = EcosystemProtocol.planFromBrief(brief);
        eq(EcosystemProtocol.validateBotPlan(plan).size(), 0, "valid BotPlan");
        eq(plan.getString("brief_id"), brief.getString("id"), "plan links brief");
        eq(plan.getString("created_by"), "source_bots", "plan creator");
        eq(plan.getString("status"), "draft", "plan draft");
        eq(plan.getBoolean("requires_confirmation"), true, "plan asks confirmation");
        JSONArray steps = plan.getJSONArray("steps");
        ok(steps.length() >= 3, "multiple ordered steps");
        for (int i = 0; i < steps.length(); i++) {
            JSONObject s = steps.getJSONObject(i);
            eq(s.getInt("n"), i + 1, "step number ordered");
            ok(Arrays.asList(EcosystemProtocol.OWNERS).contains(s.getString("owner")), "valid owner");
            ok(Arrays.asList(EcosystemProtocol.RISKS).contains(s.getString("risk")), "valid risk");
            ok(!s.getString("done_when").isEmpty(), "acceptance check present");
        }
        ok(plan.getJSONArray("questions").length() >= 1, "plan asks clarifying questions");
        JSONObject approved = EcosystemProtocol.approvePlan(plan);
        eq(approved.getString("status"), "approved", "plan approved");
        eq(approved.getBoolean("requires_confirmation"), false, "approved plan confirmed");
        eq(plan.getString("status"), "draft", "approve does not mutate input");

        throwsIllegal(() -> EcosystemProtocol.approvedBuildPacket(plan, "Source-Hub"), "draft plan cannot produce a BuildPacket");
        JSONObject handoffPacket = EcosystemProtocol.approvedBuildPacket(approved, "Source-Hub");
        eq(EcosystemProtocol.validateBuildPacket(handoffPacket).size(), 0, "approved BuildPacket is valid");
        eq(handoffPacket.getBoolean("approved_by_operator"), true, "operator approval recorded");
        eq(handoffPacket.getString("target_repo"), "Source-Hub", "target repo kept");
        eq(handoffPacket.getString("workflow"), "blank.yml", "existing workflow mapped");
        ok(handoffPacket.getString("work_branch").startsWith("bots/"), "handoff uses a bots work branch");
        ok(handoffPacket.getString("work_branch").length() > "bots/".length(), "work branch has an id");
        for (String repo : EcosystemProtocol.TARGET_REPOS) ok(!EcosystemProtocol.workflowForTarget(repo).isEmpty(), "workflow exists for " + repo);

        JSONArray files = new JSONArray()
                .put(new JSONObject().put("path", "app/src/main/Example.java").put("change", "update").put("summary", "Wire the queue"))
                .put(new JSONObject().put("path", "docs/example.md").put("change", "create").put("summary", "Document it"));
        JSONObject packet = EcosystemProtocol.newBuildPacket(approved, "sourcebots", "main", "", "Issue queue", files, "android-ci.yml", new JSONObject(), true);
        eq(EcosystemProtocol.validateBuildPacket(packet).size(), 0, "valid BuildPacket");
        ok(packet.getString("work_branch").startsWith("bots/"), "BuildPacket defaults to bots work branch");
        eq(packet.getBoolean("approved_by_operator"), false, "packet not auto-approved");
        JSONObject badRepo = new JSONObject(packet.toString()).put("target_repo", "unknown-repo");
        ok(EcosystemProtocol.validateBuildPacket(badRepo).size() > 0, "unknown target repo rejected");
        JSONObject mainPacket = new JSONObject(packet.toString()).put("work_branch", "main");
        ok(EcosystemProtocol.validateBuildPacket(mainPacket).size() > 0, "main as work branch rejected");
        JSONObject badFile = new JSONObject(packet.toString());
        badFile.put("files", new JSONArray().put(new JSONObject().put("path", "../escape").put("change", "update").put("summary", "bad")));
        ok(EcosystemProtocol.validateBuildPacket(badFile).size() > 0, "path traversal rejected");

        JSONArray phases = new JSONArray()
                .put(new JSONObject().put("name", "checkout").put("started_at", "2026-12-30T12:00:00Z").put("completed_at", "2026-12-30T12:00:05Z").put("duration_ms", 5000))
                .put(new JSONObject().put("name", "gradle").put("started_at", "2026-12-30T12:00:05Z").put("completed_at", "2026-12-30T12:01:05Z").put("duration_ms", 60000));
        JSONObject run = EcosystemProtocol.newGitHubRun(packet.getString("id"), "sourcebots", 123, "https://github.com/example/run/123",
                packet.getString("work_branch"), "abc123", "2026-12-30T12:00:00Z", "2026-12-30T12:01:10Z", "completed", "success", phases);
        eq(EcosystemProtocol.validateGitHubRun(run).size(), 0, "valid GitHubRun");
        eq(run.getLong("total_duration_ms"), 65000L, "phase durations sum");
        eq(EcosystemProtocol.totalDurationMs(run, 0), 70000L, "wall duration from API timestamps");
        JSONObject running = new JSONObject(run.toString()).put("completed_at", JSONObject.NULL).put("status", "in_progress").put("conclusion", JSONObject.NULL);
        eq(EcosystemProtocol.validateGitHubRun(running).size(), 0, "running GitHubRun accepts null end");
        eq(EcosystemProtocol.totalDurationMs(running, java.time.Instant.parse("2026-12-30T12:00:00Z").toEpochMilli() + 25_000L), 25_000L, "running duration uses now");
        JSONObject badRun = new JSONObject(run.toString()).put("status", "exploded");
        ok(EcosystemProtocol.validateGitHubRun(badRun).size() > 0, "bad run status rejected");

        JSONObject report = EcosystemProtocol.newBuildReport(run.getString("id"), "sourcebots", "0.9.0", 39, 1_500_000,
                100, 99, 1, "https://example.com/app.apk", "Tests green except one issue", new JSONArray().put(EcosystemProtocol.newId()));
        eq(EcosystemProtocol.validateBuildReport(report).size(), 0, "valid BuildReport");
        JSONObject badReport = new JSONObject(report.toString()).put("tests_passed", 101);
        ok(EcosystemProtocol.validateBuildReport(badReport).size() > 0, "passed+failed over total rejected");

        JSONObject handoff = EcosystemProtocol.handoff("build_packet", packet);
        eq(handoff.getString("type"), "build_packet", "handoff type");
        ok(handoff.getJSONObject("payload").has("work_branch"), "handoff keeps payload");
        throwsIllegal(() -> EcosystemProtocol.handoff("unknown", packet), "bad handoff type rejected");
        ok(EcosystemProtocol.intelligenceNote().toLowerCase().contains("no native ml"), "honest intelligence note");

        // Thread resume and rolling summary
        java.nio.file.Path dir = Files.createTempDirectory("sb-threads");
        ConversationThreads threads = new ConversationThreads(dir.toFile());
        String sid = EcosystemProtocol.newId();
        threads.open(sid);
        JSONObject turn = threads.addTurn(sid, "user", "Make the issue queue safe", 1_800_000_000_000L, "Ask about target repo", "Which repo?");
        ok(EcosystemProtocol.isUuid(turn.getString("turn_id")), "turn id UUID");
        threads.addTurn(sid, "assistant", "I will use a work branch.", 1_800_000_001_000L, "Build a plan", null);
        ConversationThreads reopened = new ConversationThreads(dir.toFile());
        eq(reopened.turns(sid).size(), 2, "turns survive reopen");
        eq(reopened.pendingQuestion(sid), "Which repo?", "pending question survives reopen");
        ok(reopened.summary(sid).contains("Make the issue queue safe") && reopened.summary(sid).contains("work branch"), "rolling summary");
        reopened.setHandoff(sid, "idea_brief", brief);
        eq(new ConversationThreads(dir.toFile()).handoff(sid).getString("type"), "idea_brief", "handoff survives reopen");

        System.out.println("EcosystemProtocolTest PASS (" + n + " checks)");
    }
}
