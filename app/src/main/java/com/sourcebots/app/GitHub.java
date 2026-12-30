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
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * v0.6 GitHub REST client. Uses the fine-grained token Kate pastes in Settings (kept in KeyBox / Android Keystore,
 * never logged, never sent to the AI). All calls block; the activity runs them on its background thread.
 */
final class GitHub {
    private GitHub() {}
    static final String API = "https://api.github.com";
    static final String S_TOKEN = "GITHUB_TOKEN";
    static final String WORKFLOW = "build.yml", PLAY_WORKFLOW = "play.yml";

    static boolean hasToken(SharedPreferences p) { return KeyBox.hasSecret(p, S_TOKEN); }

    static final class Resp { int code; String body; String location; }

    private static Resp call(SharedPreferences p, String method, String path, JSONObject body) throws Exception {
        String tok = KeyBox.getSecret(p, S_TOKEN);
        if (tok == null || tok.isEmpty()) throw new Exception("No GitHub token saved yet. Open Settings \u2192 GitHub and paste your token.");
        HttpURLConnection c = (HttpURLConnection) new URL(path.startsWith("http") ? path : API + path).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(20000); c.setReadTimeout(60000);
        c.setRequestMethod(method);
        c.setRequestProperty("Authorization", "Bearer " + tok);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        c.setRequestProperty("User-Agent", "SourceBots");
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        }
        Resp r = new Resp();
        r.code = c.getResponseCode();
        r.location = c.getHeaderField("Location");
        InputStream in = r.code >= 400 ? c.getErrorStream() : (r.code == 204 || r.code / 100 == 3 ? null : c.getInputStream());
        r.body = read(in);
        c.disconnect();
        return r;
    }

    private static JSONObject ok(Resp r, String what) throws Exception {
        if (r.code == 401) throw new Exception("GitHub refused the token (401). Check or replace it in Settings \u2192 GitHub.");
        if (r.code == 403) throw new Exception("GitHub says the token isn't allowed to " + what + " (403). Check its permissions (Settings \u2192 GitHub shows the list). " + msg(r.body));
        if (r.code == 404) throw new Exception("GitHub couldn't find that (" + what + ", 404). The token may not have access to this repo.");
        if (r.code == 422) throw new Exception("GitHub rejected the request (" + what + "): " + msg(r.body));
        if (r.code >= 400) throw new Exception("GitHub error " + r.code + " (" + what + "): " + msg(r.body));
        return r.body == null || r.body.isEmpty() || r.body.startsWith("[") ? new JSONObject() : new JSONObject(r.body);
    }
    private static String msg(String b) { try { return new JSONObject(b).optString("message", ""); } catch (Exception e) { return b == null ? "" : b.length() > 200 ? b.substring(0, 200) : b; } }

    static String login(SharedPreferences p) throws Exception { return ok(call(p, "GET", "/user", null), "read your account").getString("login"); }

    static boolean repoExists(SharedPreferences p, String repo) throws Exception {
        Resp r = call(p, "GET", "/repos/" + repo, null);
        if (r.code == 404) return false;
        ok(r, "read " + repo); return true;
    }

    static String headSha(SharedPreferences p, String repo) throws Exception { return headSha(p, repo, "main"); }

    static String headSha(SharedPreferences p, String repo, String branch) throws Exception {
        if (!GitHubBranchPolicy.validBranchName(branch)) throw new Exception("That branch name isn't valid.");
        return ok(call(p, "GET", "/repos/" + repo + "/git/ref/heads/" + enc(branch), null), "read " + branch)
                .getJSONObject("object").getString("sha");
    }

    static final class Entry { String path; long size; }
    static List<Entry> tree(SharedPreferences p, String repo, String sha) throws Exception {
        JSONObject t = ok(call(p, "GET", "/repos/" + repo + "/git/trees/" + sha + "?recursive=1", null), "list files");
        JSONArray a = t.getJSONArray("tree");
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject e = a.getJSONObject(i);
            if (!"blob".equals(e.optString("type"))) continue;
            Entry x = new Entry(); x.path = e.getString("path"); x.size = e.optLong("size"); out.add(x);
        }
        return out;
    }

    /** File text at a commit, or null when it doesn't exist. */
    static String file(SharedPreferences p, String repo, String path, String ref) throws Exception {
        Resp r = call(p, "GET", "/repos/" + repo + "/contents/" + enc(path) + "?ref=" + ref, null);
        if (r.code == 404) return null;
        JSONObject o = ok(r, "read " + path);
        if (!"file".equals(o.optString("type"))) return null;
        String b64 = o.optString("content", "");
        if (b64.isEmpty() && o.optLong("size") > 0) {   // >1 MB: fetch the blob instead
            JSONObject blob = ok(call(p, "GET", "/repos/" + repo + "/git/blobs/" + o.getString("sha"), null), "read " + path);
            b64 = blob.optString("content", "");
        }
        return new String(Base64.decode(b64, Base64.DEFAULT), StandardCharsets.UTF_8);
    }

    static final class Change { String branch, sha, prUrl; int prNumber; String warning; }

    private static String createCommit(SharedPreferences p, String repo, String parentSha, Map<String, String> files, String message) throws Exception {
        JSONObject parent = ok(call(p, "GET", "/repos/" + repo + "/git/commits/" + parentSha, null), "read the last commit");
        String baseTree = parent.getJSONObject("tree").getString("sha");
        JSONArray entries = new JSONArray();
        for (Map.Entry<String, String> f : files.entrySet()) {
            JSONObject e = new JSONObject().put("path", f.getKey()).put("mode", "100644").put("type", "blob");
            if (f.getValue() == null) e.put("sha", JSONObject.NULL);
            else {
                JSONObject blob = ok(call(p, "POST", "/repos/" + repo + "/git/blobs", new JSONObject()
                        .put("content", Base64.encodeToString(f.getValue().getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP)).put("encoding", "base64")), "save " + f.getKey());
                e.put("sha", blob.getString("sha"));
            }
            entries.put(e);
        }
        String tree = ok(call(p, "POST", "/repos/" + repo + "/git/trees", new JSONObject().put("base_tree", baseTree).put("tree", entries)), "build the change").getString("sha");
        return ok(call(p, "POST", "/repos/" + repo + "/git/commits", new JSONObject().put("message", message).put("tree", tree)
                .put("parents", new JSONArray().put(parentSha))), "commit").getString("sha");
    }

    /**
     * v0.9.0: commit changes on a bots/<task-id> work branch and open a pull request. Never touches main.
     * Returns the new branch, commit sha, PR info and any non-fatal PR warning.
     */
    static Change commitWork(SharedPreferences p, String repo, String baseBranch, String parentSha,
                             Map<String, String> files, String message, String taskId,
                             String prTitle, String prBody) throws Exception {
        String base = baseBranch == null || baseBranch.trim().isEmpty() ? "main" : baseBranch.trim();
        if (!GitHubBranchPolicy.validBranchName(base)) throw new Exception("The base branch name isn't valid.");
        String branch = GitHubBranchPolicy.workBranch(taskId);
        String sha = createCommit(p, repo, parentSha, files, message);
        Resp ref = call(p, "POST", "/repos/" + repo + "/git/refs", new JSONObject().put("ref", "refs/heads/" + branch).put("sha", sha));
        if (ref.code != 201) throw new Exception("GitHub couldn't create work branch " + branch + ": " + msg(ref.body));
        Change out = new Change(); out.branch = branch; out.sha = sha;
        try {
            String title = prTitle == null || prTitle.trim().isEmpty() ? message.split("\\n")[0] : prTitle.trim();
            JSONObject pr = ok(call(p, "POST", "/repos/" + repo + "/pulls", GitHubBranchPolicy.prRequest(branch, base, title, prBody == null ? message : prBody)), "open the pull request");
            out.prUrl = pr.optString("html_url", ""); out.prNumber = pr.optInt("number", 0);
        } catch (Exception e) {
            out.warning = "Work branch " + branch + " was created, but the pull request failed: " + e.getMessage();
        }
        return out;
    }

    /** Safe default: every ordinary change goes to a work branch and a pull request, never directly to main. */
    static String commit(SharedPreferences p, String repo, String parentSha, Map<String, String> files, String message) throws Exception {
        return commitWork(p, repo, "main", parentSha, files, message, null, null, null).sha;
    }

    /** Direct main update. Only call after an explicit target and a fresh operator confirmation. */
    static String commitMainExplicit(SharedPreferences p, String repo, String parentSha, Map<String, String> files, String message,
                                     String targetBranch, boolean explicitTarget, boolean confirmed) throws Exception {
        if (!GitHubBranchPolicy.isMain(targetBranch)) throw new Exception("Direct commit helper is only for main. Use commitWork for work branches.");
        String why = GitHubBranchPolicy.requireMainConfirmation(targetBranch, explicitTarget, confirmed);
        if (why != null) throw new Exception(why);
        String sha = createCommit(p, repo, parentSha, files, message);
        ok(call(p, "PATCH", "/repos/" + repo + "/git/refs/heads/" + targetBranch, new JSONObject().put("sha", sha).put("force", false)), "update " + targetBranch);
        return sha;
    }

    static final class CommitInfo { String sha, message, parent; final List<String[]> files = new ArrayList<>(); }  // {filename, status}
    static CommitInfo commitInfo(SharedPreferences p, String repo, String sha) throws Exception {
        JSONObject o = ok(call(p, "GET", "/repos/" + repo + "/commits/" + sha, null), "read a commit");
        CommitInfo c = new CommitInfo(); c.sha = o.getString("sha"); c.message = o.getJSONObject("commit").getString("message");
        JSONArray ps = o.getJSONArray("parents"); c.parent = ps.length() > 0 ? ps.getJSONObject(0).getString("sha") : null;
        JSONArray fs = o.optJSONArray("files");
        if (fs != null) for (int i = 0; i < fs.length(); i++) c.files.add(new String[]{fs.getJSONObject(i).getString("filename"), fs.getJSONObject(i).getString("status")});
        return c;
    }
    static List<CommitInfo> recentCommits(SharedPreferences p, String repo, int n) throws Exception {
        Resp r = call(p, "GET", "/repos/" + repo + "/commits?sha=main&per_page=" + n, null); ok(r, "list commits");
        JSONArray a = new JSONArray(r.body); List<CommitInfo> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) { CommitInfo c = new CommitInfo(); c.sha = a.getJSONObject(i).getString("sha"); c.message = a.getJSONObject(i).getJSONObject("commit").getString("message"); out.add(c); }
        return out;
    }

    // ----- Actions -----
    static final class Run { long id, number; String status, conclusion, url, sha, branch; }
    private static Run run(JSONObject o) throws Exception { Run r = new Run(); r.id = o.getLong("id"); r.number = o.optLong("run_number"); r.status = o.optString("status"); r.conclusion = o.optString("conclusion", ""); r.url = o.optString("html_url"); r.sha = o.optString("head_sha"); r.branch = o.optString("head_branch", ""); return r; }

    static Run runFor(SharedPreferences p, String repo, String sha, String workflow) throws Exception {
        JSONObject o = ok(call(p, "GET", "/repos/" + repo + "/actions/workflows/" + workflow + "/runs?head_sha=" + sha + "&per_page=5", null), "read builds");
        JSONArray a = o.optJSONArray("workflow_runs");
        return a == null || a.length() == 0 ? null : run(a.getJSONObject(0));
    }
    static Run latestRun(SharedPreferences p, String repo, String workflow) throws Exception {
        JSONObject o = ok(call(p, "GET", "/repos/" + repo + "/actions/workflows/" + workflow + "/runs?per_page=1", null), "read builds");
        JSONArray a = o.optJSONArray("workflow_runs");
        return a == null || a.length() == 0 ? null : run(a.getJSONObject(0));
    }
    static Run getRun(SharedPreferences p, String repo, long id) throws Exception { return run(ok(call(p, "GET", "/repos/" + repo + "/actions/runs/" + id, null), "read the build")); }

    static void dispatch(SharedPreferences p, String repo, String workflow, JSONObject inputs) throws Exception {
        dispatch(p, repo, workflow, inputs, "main");
    }

    static void dispatch(SharedPreferences p, String repo, String workflow, JSONObject inputs, String branch) throws Exception {
        String ref = branch == null || branch.trim().isEmpty() ? "main" : branch.trim();
        if (!GitHubBranchPolicy.validBranchName(ref)) throw new Exception("The branch to build isn't valid.");
        JSONObject b = new JSONObject().put("ref", ref); if (inputs != null) b.put("inputs", inputs);
        Resp r = call(p, "POST", "/repos/" + repo + "/actions/workflows/" + workflow + "/dispatches", b);
        if (r.code != 204) ok(r, "start a build");
    }

    /** Step names with their state, plus the log of the first job (tail). */
    static String progress(SharedPreferences p, String repo, long runId, boolean withLog) throws Exception {
        JSONObject o = ok(call(p, "GET", "/repos/" + repo + "/actions/runs/" + runId + "/jobs", null), "read build steps");
        JSONArray jobs = o.optJSONArray("jobs");
        if (jobs == null || jobs.length() == 0) return "Waiting for a build machine\u2026";
        StringBuilder b = new StringBuilder();
        JSONObject job = jobs.getJSONObject(0);
        JSONArray steps = job.optJSONArray("steps");
        if (steps != null) for (int i = 0; i < steps.length(); i++) {
            JSONObject s = steps.getJSONObject(i);
            String st = s.optString("status"), cn = s.optString("conclusion", "");
            String mark = "completed".equals(st) ? ("success".equals(cn) ? "\u2713" : "skipped".equals(cn) ? "\u2013" : "\u2717") : "in_progress".equals(st) ? "\u25B6" : "\u00B7";
            b.append(mark).append(' ').append(s.optString("name")).append('\n');
        }
        if (withLog && "completed".equals(job.optString("status"))) {
            Resp r = call(p, "GET", "/repos/" + repo + "/actions/jobs/" + job.getLong("id") + "/logs", null);
            if (r.code / 100 == 3 && r.location != null) b.append("\n\u2014 last lines of the log \u2014\n").append(BuildLogic.logTail(plainGet(r.location), 40));
        }
        return b.toString();
    }

    // ----- Releases -----
    static final class Asset { long id; String name; long size; }
    static Asset releaseAsset(SharedPreferences p, String repo, String tag) throws Exception { return releaseAssetEnding(p, repo, tag, ".apk"); }
    static Asset releaseAssetEnding(SharedPreferences p, String repo, String tag, String ending) throws Exception {
        Resp r = call(p, "GET", "/repos/" + repo + "/releases/tags/" + enc(tag), null);
        if (r.code == 404) return null;
        JSONArray a = ok(r, "read the release").optJSONArray("assets");
        if (a == null) return null;
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.getJSONObject(i);
            if (x.getString("name").endsWith(ending)) { Asset s = new Asset(); s.id = x.getLong("id"); s.name = x.getString("name"); s.size = x.optLong("size"); return s; }
        }
        return null;
    }
    static void downloadAsset(SharedPreferences p, String repo, long assetId, File dest) throws Exception {
        String tok = KeyBox.getSecret(p, S_TOKEN);
        HttpURLConnection c = (HttpURLConnection) new URL(API + "/repos/" + repo + "/releases/assets/" + assetId).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Authorization", "Bearer " + tok);
        c.setRequestProperty("Accept", "application/octet-stream");
        c.setRequestProperty("User-Agent", "SourceBots");
        int code = c.getResponseCode();
        String loc = c.getHeaderField("Location");
        c.disconnect();
        if (code / 100 != 3 || loc == null) throw new Exception("GitHub didn't give a download for the APK (" + code + ").");
        HttpURLConnection d = (HttpURLConnection) new URL(loc).openConnection();   // signed URL: no token sent
        d.setConnectTimeout(20000); d.setReadTimeout(120000);
        if (d.getResponseCode() != 200) throw new Exception("APK download failed (" + d.getResponseCode() + ").");
        File tmp = new File(dest.getPath() + ".part");
        try (InputStream in = d.getInputStream(); OutputStream o = new FileOutputStream(tmp)) { Installer.copy(in, o); }
        if (dest.exists()) dest.delete();
        if (!tmp.renameTo(dest)) throw new Exception("Couldn't save the APK.");
    }

    // ----- new apps + secrets -----
    static void createFromTemplate(SharedPreferences p, String template, String owner, String name, String description) throws Exception {
        ok(call(p, "POST", "/repos/" + template + "/generate", new JSONObject().put("owner", owner).put("name", name)
                .put("description", description).put("private", true).put("include_all_branches", false)), "create the repo");
    }
    static void setSecret(SharedPreferences p, String repo, String name, byte[] value) throws Exception {
        JSONObject k = ok(call(p, "GET", "/repos/" + repo + "/actions/secrets/public-key", null), "read the repo's secret key");
        byte[] sealed = SealedBox.seal(value, Base64.decode(k.getString("key"), Base64.DEFAULT));
        Resp r = call(p, "PUT", "/repos/" + repo + "/actions/secrets/" + name, new JSONObject()
                .put("encrypted_value", Base64.encodeToString(sealed, Base64.NO_WRAP)).put("key_id", k.getString("key_id")));
        if (r.code != 201 && r.code != 204) ok(r, "save a secret");
    }
    static boolean hasRepoSecret(SharedPreferences p, String repo, String name) throws Exception {
        Resp r = call(p, "GET", "/repos/" + repo + "/actions/secrets/" + name, null);
        if (r.code == 404) return false;
        ok(r, "read secrets"); return true;
    }

    private static String plainGet(String url) {
        try { HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection(); c.setConnectTimeout(15000); c.setReadTimeout(30000); return read(c.getInputStream()); }
        catch (Exception e) { return "(log not available: " + e.getMessage() + ")"; }
    }
    private static String enc(String s) throws Exception { return URLEncoder.encode(s, "UTF-8").replace("+", "%20").replace("%2F", "/"); }
    static String read(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        in.close();
        return new String(b.toByteArray(), StandardCharsets.UTF_8);
    }
}
