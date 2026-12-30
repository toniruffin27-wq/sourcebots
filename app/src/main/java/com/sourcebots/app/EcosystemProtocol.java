package com.sourcebots.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * v0.9.0 shared Source ecosystem protocol. Pure Java (org.json only) so it is unit-tested on a plain JVM.
 * Implements IdeaBrief -> BotPlan -> BuildPacket -> GitHubRun -> BuildReport and the IssueEvent envelope.
 */
public final class EcosystemProtocol {
    private EcosystemProtocol() {}

    public static final String APP_SOURCE_BOTS = "source_bots";
    public static final String EXTRA_IDEA_BRIEF = "idea_brief";
    public static final String EXTRA_BUILD_PACKET = "build_packet";
    public static final String CREATED_BY = "source_bots";
    public static final String[] SOURCE_APPS = {"great_source_ai", "source_bots", "source_hub"};
    public static final String[] TARGET_REPOS = {"Source-Hub", "great-source-ai", "source-reader-ai", "sourcebots", "source-music"};
    public static final String[] OWNERS = {"bots", "great_source_ai", "source_hub"};
    public static final String[] PRIORITIES = {"low", "normal", "high"};
    public static final String[] RISKS = {"low", "medium", "high"};
    public static final String[] PLAN_STATUSES = {"draft", "open", "approved", "rejected"};
    public static final String[] CHANGES = {"create", "update", "delete"};
    public static final String[] RUN_STATUSES = {"queued", "in_progress", "completed"};
    public static final String[] CONCLUSIONS = {"success", "failure", "cancelled", "skipped"};
    public static final String[] PHASES = {"checkout", "setup-java", "gradle", "test", "package", "upload"};
    public static final String[] ATTACHMENT_KINDS = {"text", "link", "image"};

    private static final Set<String> SOURCE_SET = new HashSet<>(Arrays.asList(SOURCE_APPS));
    private static final Set<String> REPO_SET = new HashSet<>(Arrays.asList(TARGET_REPOS));
    private static final Set<String> OWNER_SET = new HashSet<>(Arrays.asList(OWNERS));
    private static final Set<String> PRIORITY_SET = new HashSet<>(Arrays.asList(PRIORITIES));
    private static final Set<String> RISK_SET = new HashSet<>(Arrays.asList(RISKS));
    private static final Set<String> STATUS_SET = new HashSet<>(Arrays.asList(PLAN_STATUSES));
    private static final Set<String> CHANGE_SET = new HashSet<>(Arrays.asList(CHANGES));
    private static final Set<String> RUN_SET = new HashSet<>(Arrays.asList(RUN_STATUSES));
    private static final Set<String> CONCLUSION_SET = new HashSet<>(Arrays.asList(CONCLUSIONS));
    private static final Set<String> PHASE_SET = new HashSet<>(Arrays.asList(PHASES));
    private static final Set<String> ATTACH_SET = new HashSet<>(Arrays.asList(ATTACHMENT_KINDS));

    public static String newId() { return UUID.randomUUID().toString(); }

    public static String isoNow() { return Instant.now().truncatedTo(ChronoUnit.SECONDS).toString(); }

    public static String iso(long millis) { return Instant.ofEpochMilli(millis).truncatedTo(ChronoUnit.SECONDS).toString(); }

    public static boolean isUuid(String s) {
        if (s == null) return false;
        try { UUID.fromString(s); return true; } catch (Exception e) { return false; }
    }

    public static boolean isIso(String s) {
        if (s == null || s.isEmpty()) return false;
        try { Instant.parse(s); return true; } catch (DateTimeParseException e) { return false; }
    }

    public static String shortId() {
        String id = UUID.randomUUID().toString().replace("-", "");
        return id.substring(0, 8);
    }

    private static String text(JSONObject o, String key) {
        if (o == null || !o.has(key) || o.isNull(key)) return "";
        Object v = o.opt(key);
        return v instanceof String ? (String) v : "";
    }

    private static void needText(JSONObject o, String key, List<String> errors) {
        if (text(o, key).trim().isEmpty()) errors.add(key + " is required");
    }

    private static void needEnum(JSONObject o, String key, Set<String> allowed, List<String> errors) {
        String v = text(o, key);
        if (!allowed.contains(v)) errors.add(key + " must be one of " + allowed);
    }

    private static void needStringArray(JSONObject o, String key, List<String> errors) {
        JSONArray a = o == null ? null : o.optJSONArray(key);
        if (a == null) { errors.add(key + " must be an array"); return; }
        for (int i = 0; i < a.length(); i++) if (!(a.opt(i) instanceof String)) errors.add(key + "[" + i + "] must be a string");
    }

    public static String errorsText(List<String> errors) {
        StringBuilder b = new StringBuilder();
        for (String e : errors) { if (b.length() > 0) b.append("; "); b.append(e); }
        return b.toString();
    }

    public static String requireValid(List<String> errors) {
        if (!errors.isEmpty()) throw new IllegalArgumentException("Invalid ecosystem packet: " + errorsText(errors));
        return null;
    }

    // ------------------------------------------------------------------ builders

    public static JSONObject newIdeaBrief(String sourceApp, String sessionId, String title, String goal,
                                           List<String> constraints, List<String> acceptance, String priority,
                                           JSONArray attachments) {
        try {
            JSONObject o = new JSONObject();
            o.put("id", newId());
            o.put("created_at", isoNow());
            o.put("source_app", sourceApp == null ? APP_SOURCE_BOTS : sourceApp);
            o.put("session_id", isUuid(sessionId) ? sessionId : newId());
            o.put("title", title == null ? "" : title.trim());
            o.put("goal", goal == null ? "" : goal.trim());
            JSONArray c = new JSONArray();
            if (constraints != null) for (String s : constraints) if (s != null && !s.trim().isEmpty()) c.put(s.trim());
            JSONArray a = new JSONArray();
            if (acceptance != null) for (String s : acceptance) if (s != null && !s.trim().isEmpty()) a.put(s.trim());
            o.put("constraints", c);
            o.put("acceptance", a);
            o.put("priority", priority == null ? "normal" : priority);
            o.put("attachments", attachments == null ? new JSONArray() : attachments);
            List<String> errors = validateIdeaBrief(o);
            if (!errors.isEmpty()) throw new IllegalArgumentException("Invalid IdeaBrief: " + errorsText(errors));
            return o;
        } catch (IllegalArgumentException e) { throw e; }
        catch (Exception e) { throw new IllegalArgumentException(e.getMessage(), e); }
    }

    public static JSONObject planFromBrief(JSONObject brief) {
        List<String> errors = validateIdeaBrief(brief);
        if (!errors.isEmpty()) throw new IllegalArgumentException("Invalid IdeaBrief: " + errorsText(errors));
        try {
            JSONObject plan = new JSONObject();
            plan.put("id", newId());
            plan.put("brief_id", brief.getString("id"));
            plan.put("created_at", isoNow());
            plan.put("created_by", CREATED_BY);
            plan.put("summary", "Plan for: " + brief.getString("title"));
            JSONArray steps = new JSONArray();
            steps.put(step(1, "Confirm the goal, target repository, and acceptance checks with the operator.", "bots",
                    "The operator approves the plan, target repository, and acceptance checks.", "low"));
            steps.put(step(2, "Refine the idea into concrete requirements, edge cases, and constraints.", "great_source_ai",
                    "Requirements cover the goal, constraints, and acceptance checks.", "low"));
            steps.put(step(3, "Assemble a BuildPacket with the exact file list, work branch, and CI workflow.", "bots",
                    "BuildPacket validates and lists every file to create, update, or delete.", "low"));
            steps.put(step(4, "Create a work branch, open a pull request, and run the repository workflow.", "source_hub",
                    "GitHubRun finishes on the work branch and records each phase duration.", "medium"));
            steps.put(step(5, "Review the BuildReport and send any failure to the Issue & Health queue.", "source_hub",
                    "The operator sees the result and every failure has an IssueEvent.", "low"));
            plan.put("steps", steps);
            plan.put("requires_confirmation", true);
            JSONArray questions = new JSONArray();
            if (brief.optJSONArray("acceptance") == null || brief.optJSONArray("acceptance").length() == 0)
                questions.put("What must be true for this task to count as done?");
            questions.put("Which target repository should receive this change?");
            plan.put("questions", questions);
            plan.put("status", "draft");
            List<String> pe = validateBotPlan(plan);
            if (!pe.isEmpty()) throw new IllegalArgumentException("Invalid BotPlan: " + errorsText(pe));
            return plan;
        } catch (IllegalArgumentException e) { throw e; }
        catch (Exception e) { throw new IllegalArgumentException(e.getMessage(), e); }
    }

    private static JSONObject step(int n, String action, String owner, String doneWhen, String risk) throws Exception {
        return new JSONObject().put("n", n).put("action", action).put("owner", owner)
                .put("done_when", doneWhen).put("risk", risk);
    }

    public static JSONObject approvePlan(JSONObject plan) {
        List<String> errors = validateBotPlan(plan);
        if (!errors.isEmpty()) throw new IllegalArgumentException("Invalid BotPlan: " + errorsText(errors));
        try {
            JSONObject copy = new JSONObject(plan.toString());
            copy.put("status", "approved");
            copy.put("requires_confirmation", false);
            return copy;
        } catch (Exception e) { throw new IllegalArgumentException(e.getMessage(), e); }
    }

    public static JSONObject newBuildPacket(JSONObject plan, String targetRepo, String baseBranch, String workBranch,
                                            String title, JSONArray files, String workflow, JSONObject inputs, boolean needsPat) {
        List<String> errors = validateBotPlan(plan);
        if (!errors.isEmpty()) throw new IllegalArgumentException("Invalid BotPlan: " + errorsText(errors));
        try {
            JSONObject p = new JSONObject();
            p.put("id", newId());
            p.put("plan_id", plan.getString("id"));
            p.put("created_at", isoNow());
            p.put("target_repo", targetRepo == null ? "" : targetRepo.trim());
            p.put("base_branch", baseBranch == null || baseBranch.trim().isEmpty() ? "main" : baseBranch.trim());
            String wb = workBranch == null ? "" : workBranch.trim();
            if (wb.isEmpty()) wb = GitHubBranchPolicy.workBranch(shortId());
            p.put("work_branch", wb);
            p.put("title", title == null || title.trim().isEmpty() ? plan.optString("summary") : title.trim());
            p.put("files", files == null ? new JSONArray() : files);
            p.put("workflow", workflow == null || workflow.trim().isEmpty() ? "android-ci.yml" : workflow.trim());
            p.put("inputs", inputs == null ? new JSONObject() : inputs);
            p.put("needs_pat", needsPat);
            p.put("approved_by_operator", false);
            List<String> pe = validateBuildPacket(p);
            if (!pe.isEmpty()) throw new IllegalArgumentException("Invalid BuildPacket: " + errorsText(pe));
            return p;
        } catch (IllegalArgumentException e) { throw e; }
        catch (Exception e) { throw new IllegalArgumentException(e.getMessage(), e); }
    }

    /** Maps a target repository to its existing workflow file. No workflow is invented. */
    public static String workflowForTarget(String repo) {
        switch (repo == null ? "" : repo) {
            case "Source-Hub": return "blank.yml";
            case "great-source-ai": return "build.yml";
            case "source-reader-ai": return "android.yml";
            case "sourcebots": return "build.yml";
            case "source-music": return "android.yml";
            default: return "";
        }
    }

    /**
     * Turns an operator-approved BotPlan into a BuildPacket. Only metadata is assembled here: one handoff
     * document on a bots/&lt;id&gt; work branch, never main. The operator approval is recorded on the packet.
     */
    public static JSONObject approvedBuildPacket(JSONObject approvedPlan, String targetRepo) {
        List<String> errors = validateBotPlan(approvedPlan);
        if (!errors.isEmpty()) throw new IllegalArgumentException("Invalid BotPlan: " + errorsText(errors));
        if (!"approved".equals(text(approvedPlan, "status")))
            throw new IllegalArgumentException("Approve the BotPlan before creating a BuildPacket.");
        try {
            String shortId = shortId();
            JSONArray files = new JSONArray();
            files.put(new JSONObject()
                    .put("path", "docs/ecosystem/handoffs/" + shortId + ".md")
                    .put("change", "create")
                    .put("summary", "Record the operator-approved idea brief and BotPlan for this build."));
            JSONObject packet = newBuildPacket(approvedPlan, targetRepo, GitHubBranchPolicy.MAIN,
                    GitHubBranchPolicy.workBranch(shortId), approvedPlan.optString("summary", "Approved idea"),
                    files, workflowForTarget(targetRepo), new JSONObject(), true);
            packet.put("approved_by_operator", true);
            List<String> pe = validateBuildPacket(packet);
            if (!pe.isEmpty()) throw new IllegalArgumentException("Invalid BuildPacket: " + errorsText(pe));
            return packet;
        } catch (IllegalArgumentException e) { throw e; }
        catch (Exception e) { throw new IllegalArgumentException(e.getMessage(), e); }
    }

    public static JSONObject newGitHubRun(String packetId, String repo, long runId, String runUrl, String branch,
                                          String commitSha, String startedAt, String completedAt, String status,
                                          String conclusion, JSONArray phases) {
        try {
            JSONObject r = new JSONObject();
            r.put("id", newId());
            r.put("packet_id", packetId);
            r.put("repo", repo);
            r.put("run_id", runId);
            r.put("run_url", runUrl == null ? "" : runUrl);
            r.put("branch", branch);
            r.put("commit_sha", commitSha);
            r.put("started_at", startedAt);
            r.put("completed_at", completedAt == null ? JSONObject.NULL : completedAt);
            r.put("status", status);
            r.put("conclusion", conclusion == null ? JSONObject.NULL : conclusion);
            JSONArray ph = phases == null ? new JSONArray() : phases;
            r.put("phases", ph);
            r.put("total_duration_ms", phasesDurationMs(ph));
            List<String> errors = validateGitHubRun(r);
            if (!errors.isEmpty()) throw new IllegalArgumentException("Invalid GitHubRun: " + errorsText(errors));
            return r;
        } catch (IllegalArgumentException e) { throw e; }
        catch (Exception e) { throw new IllegalArgumentException(e.getMessage(), e); }
    }

    public static JSONObject newBuildReport(String runId, String repo, String versionName, long versionCode,
                                            long apkBytes, long testsTotal, long testsPassed, long testsFailed,
                                            String artifactUrl, String summary, JSONArray issueIds) {
        try {
            JSONObject r = new JSONObject();
            r.put("id", newId());
            r.put("run_id", runId);
            r.put("created_at", isoNow());
            r.put("repo", repo);
            r.put("version_name", versionName == null ? "" : versionName);
            r.put("version_code", versionCode);
            r.put("apk_bytes", apkBytes);
            r.put("tests_total", testsTotal);
            r.put("tests_passed", testsPassed);
            r.put("tests_failed", testsFailed);
            r.put("artifact_url", artifactUrl == null ? JSONObject.NULL : artifactUrl);
            r.put("summary", summary == null ? "" : summary);
            r.put("issues", issueIds == null ? new JSONArray() : issueIds);
            List<String> errors = validateBuildReport(r);
            if (!errors.isEmpty()) throw new IllegalArgumentException("Invalid BuildReport: " + errorsText(errors));
            return r;
        } catch (IllegalArgumentException e) { throw e; }
        catch (Exception e) { throw new IllegalArgumentException(e.getMessage(), e); }
    }

    // ------------------------------------------------------------------ validation

    public static List<String> validateIdeaBrief(JSONObject o) {
        List<String> e = new ArrayList<>();
        if (o == null) { e.add("packet is null"); return e; }
        if (!isUuid(text(o, "id"))) e.add("id must be a UUID");
        if (!isIso(text(o, "created_at"))) e.add("created_at must be ISO-8601 UTC");
        needEnum(o, "source_app", SOURCE_SET, e);
        if (!isUuid(text(o, "session_id"))) e.add("session_id must be a UUID");
        needText(o, "title", e);
        needText(o, "goal", e);
        needStringArray(o, "constraints", e);
        needStringArray(o, "acceptance", e);
        needEnum(o, "priority", PRIORITY_SET, e);
        JSONArray a = o.optJSONArray("attachments");
        if (a == null) e.add("attachments must be an array");
        else for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x == null) { e.add("attachments[" + i + "] must be an object"); continue; }
            if (!ATTACH_SET.contains(text(x, "kind"))) e.add("attachments[" + i + "].kind is invalid");
            if (text(x, "value").isEmpty()) e.add("attachments[" + i + "].value is required");
        }
        return e;
    }

    public static List<String> validateBotPlan(JSONObject o) {
        List<String> e = new ArrayList<>();
        if (o == null) { e.add("packet is null"); return e; }
        if (!isUuid(text(o, "id"))) e.add("id must be a UUID");
        if (!isUuid(text(o, "brief_id"))) e.add("brief_id must be a UUID");
        if (!isIso(text(o, "created_at"))) e.add("created_at must be ISO-8601 UTC");
        if (!CREATED_BY.equals(text(o, "created_by"))) e.add("created_by must be source_bots");
        needText(o, "summary", e);
        JSONArray steps = o.optJSONArray("steps");
        if (steps == null || steps.length() == 0) e.add("steps must contain at least one step");
        else for (int i = 0; i < steps.length(); i++) {
            JSONObject s = steps.optJSONObject(i);
            if (s == null) { e.add("steps[" + i + "] must be an object"); continue; }
            if (s.optInt("n", 0) != i + 1) e.add("steps[" + i + "].n must be " + (i + 1));
            needText(s, "action", e);
            if (!OWNER_SET.contains(text(s, "owner"))) e.add("steps[" + i + "].owner is invalid");
            needText(s, "done_when", e);
            if (!RISK_SET.contains(text(s, "risk"))) e.add("steps[" + i + "].risk is invalid");
        }
        if (!(o.opt("requires_confirmation") instanceof Boolean)) e.add("requires_confirmation must be a boolean");
        needStringArray(o, "questions", e);
        if (!STATUS_SET.contains(text(o, "status"))) e.add("status is invalid");
        return e;
    }

    public static List<String> validateBuildPacket(JSONObject o) {
        List<String> e = new ArrayList<>();
        if (o == null) { e.add("packet is null"); return e; }
        if (!isUuid(text(o, "id"))) e.add("id must be a UUID");
        if (!isUuid(text(o, "plan_id"))) e.add("plan_id must be a UUID");
        if (!isIso(text(o, "created_at"))) e.add("created_at must be ISO-8601 UTC");
        if (!REPO_SET.contains(text(o, "target_repo"))) e.add("target_repo is not one of the five repositories");
        String base = text(o, "base_branch"), work = text(o, "work_branch");
        if (base.isEmpty()) e.add("base_branch is required");
        if (work.isEmpty()) e.add("work_branch is required");
        else if (!GitHubBranchPolicy.validWorkBranch(work)) e.add("work_branch must be a work branch (bots/<id>), not main");
        needText(o, "title", e);
        JSONArray files = o.optJSONArray("files");
        if (files == null || files.length() == 0) e.add("files must contain at least one file");
        else for (int i = 0; i < files.length(); i++) {
            JSONObject f = files.optJSONObject(i);
            if (f == null) { e.add("files[" + i + "] must be an object"); continue; }
            String path = text(f, "path");
            if (path.isEmpty() || path.startsWith("/") || path.contains("..")) e.add("files[" + i + "].path is invalid");
            if (!CHANGE_SET.contains(text(f, "change"))) e.add("files[" + i + "].change is invalid");
            needText(f, "summary", e);
        }
        needText(o, "workflow", e);
        if (!(o.opt("inputs") instanceof JSONObject)) e.add("inputs must be an object");
        if (!(o.opt("needs_pat") instanceof Boolean)) e.add("needs_pat must be a boolean");
        if (!(o.opt("approved_by_operator") instanceof Boolean)) e.add("approved_by_operator must be a boolean");
        return e;
    }

    public static List<String> validateGitHubRun(JSONObject o) {
        List<String> e = new ArrayList<>();
        if (o == null) { e.add("packet is null"); return e; }
        if (!isUuid(text(o, "id"))) e.add("id must be a UUID");
        if (!isUuid(text(o, "packet_id"))) e.add("packet_id must be a UUID");
        needText(o, "repo", e);
        if (o.optLong("run_id", 0) <= 0) e.add("run_id must be positive");
        if (!(o.opt("run_url") instanceof String)) e.add("run_url must be a string");
        needText(o, "branch", e);
        needText(o, "commit_sha", e);
        if (!isIso(text(o, "started_at"))) e.add("started_at must be ISO-8601 UTC");
        if (!o.isNull("completed_at") && !isIso(text(o, "completed_at"))) e.add("completed_at must be ISO-8601 UTC or null");
        if (!RUN_SET.contains(text(o, "status"))) e.add("status is invalid");
        if (!o.isNull("conclusion") && !CONCLUSION_SET.contains(text(o, "conclusion"))) e.add("conclusion is invalid");
        JSONArray phases = o.optJSONArray("phases");
        if (phases == null) e.add("phases must be an array");
        else for (int i = 0; i < phases.length(); i++) {
            JSONObject p = phases.optJSONObject(i);
            if (p == null) { e.add("phases[" + i + "] must be an object"); continue; }
            if (!PHASE_SET.contains(text(p, "name"))) e.add("phases[" + i + "].name is invalid");
            if (!isIso(text(p, "started_at"))) e.add("phases[" + i + "].started_at must be ISO-8601 UTC");
            if (!isIso(text(p, "completed_at"))) e.add("phases[" + i + "].completed_at must be ISO-8601 UTC");
            if (p.optLong("duration_ms", -1) < 0) e.add("phases[" + i + "].duration_ms must be non-negative");
        }
        if (o.optLong("total_duration_ms", -1) < 0) e.add("total_duration_ms must be non-negative");
        return e;
    }

    public static List<String> validateBuildReport(JSONObject o) {
        List<String> e = new ArrayList<>();
        if (o == null) { e.add("packet is null"); return e; }
        if (!isUuid(text(o, "id"))) e.add("id must be a UUID");
        if (!isUuid(text(o, "run_id"))) e.add("run_id must be a UUID");
        if (!isIso(text(o, "created_at"))) e.add("created_at must be ISO-8601 UTC");
        needText(o, "repo", e);
        if (!(o.opt("version_name") instanceof String)) e.add("version_name must be a string");
        if (o.optLong("version_code", -1) < 0) e.add("version_code must be non-negative");
        if (o.optLong("apk_bytes", -1) < 0) e.add("apk_bytes must be non-negative");
        if (o.optLong("tests_total", -1) < 0) e.add("tests_total must be non-negative");
        if (o.optLong("tests_passed", -1) < 0) e.add("tests_passed must be non-negative");
        if (o.optLong("tests_failed", -1) < 0) e.add("tests_failed must be non-negative");
        long total = o.optLong("tests_total", 0), passed = o.optLong("tests_passed", 0), failed = o.optLong("tests_failed", 0);
        if (passed + failed > total) e.add("tests_passed + tests_failed must not exceed tests_total");
        if (!o.isNull("artifact_url") && !(o.opt("artifact_url") instanceof String)) e.add("artifact_url must be a string or null");
        needText(o, "summary", e);
        JSONArray issues = o.optJSONArray("issues");
        if (issues == null) e.add("issues must be an array");
        else for (int i = 0; i < issues.length(); i++) if (!isUuid(String.valueOf(issues.opt(i)))) e.add("issues[" + i + "] must be a UUID");
        return e;
    }

    // ------------------------------------------------------------------ durations

    /** Sum of every phase duration_ms. GitHub API timestamps are converted to ms before they reach this helper. */
    public static long phasesDurationMs(JSONArray phases) {
        long sum = 0;
        if (phases == null) return 0;
        for (int i = 0; i < phases.length(); i++) {
            JSONObject p = phases.optJSONObject(i);
            if (p == null) continue;
            long d = p.optLong("duration_ms", -1);
            if (d < 0) {
                try {
                    d = Math.max(0, Instant.parse(p.getString("completed_at")).toEpochMilli()
                            - Instant.parse(p.getString("started_at")).toEpochMilli());
                } catch (Exception ignored) { d = 0; }
            }
            sum += Math.max(0, d);
        }
        return sum;
    }

    /** Wall time from run started_at to completed_at (or now while running). */
    public static long totalDurationMs(JSONObject run, long nowMs) {
        if (run == null) return 0;
        try {
            long start = Instant.parse(run.getString("started_at")).toEpochMilli();
            long end = run.isNull("completed_at") || text(run, "completed_at").isEmpty()
                    ? nowMs : Instant.parse(run.getString("completed_at")).toEpochMilli();
            return Math.max(0, end - start);
        } catch (Exception e) { return 0; }
    }

    /** Human-readable short label, for honest UI. */
    public static String appLabel(String app) {
        switch (app == null ? "" : app) {
            case "source_hub": return "Source Hub";
            case "great_source_ai": return "Great Source AI";
            case "source_bots": return "Source Bots";
            case "source_ai_reader": return "Source AI Reader";
            case "source_music": return "Source Music";
            default: return app == null ? "" : app;
        }
    }

    /** Honest local-model description used by the About/Health page. */
    public static String intelligenceNote() {
        return "Source Bots bundles no native ML libraries. Intelligence comes from the Source Cloud bridge, free online models, or Termux on the tablet. The app lock is local.";
    }

    /** Tags an IdeaBrief or BuildPacket as a handoff payload object. */
    public static JSONObject handoff(String type, JSONObject payload) {
        try {
            if (!"idea_brief".equals(type) && !"build_packet".equals(type) && !"issue".equals(type))
                throw new IllegalArgumentException("handoff type must be idea_brief, build_packet, or issue");
            if (payload == null) throw new IllegalArgumentException("handoff payload is required");
            return new JSONObject().put("type", type).put("payload", payload);
        } catch (IllegalArgumentException e) { throw e; }
        catch (Exception e) { throw new IllegalArgumentException(e.getMessage(), e); }
    }

    public static String lower(String s) { return s == null ? "" : s.trim().toLowerCase(Locale.US); }
}
