package com.sourcebots.app;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v0.6 pure-Java rules for "Change an app" / "Create a new app" (no Android classes; unit-tested on a plain JVM):
 * parsing the AI's edit blocks, applying them, safety checks, version bump, diffs, model rules and app naming.
 */
final class BuildLogic {
    private BuildLogic() {}

    static final String OWNER = "toniruffin27-wq";
    static final String TEMPLATE = OWNER + "/sourcebots-app-template";

    /** One app SourceBots can change on GitHub. cert = expected signer (null = pin on first build). */
    static final class Repo {
        final String label, repo, pkg, cert;
        Repo(String label, String repo, String pkg, String cert) { this.label = label; this.repo = repo; this.pkg = pkg; this.cert = cert; }
    }
    static final Repo[] BUILT_IN = {
            new Repo("Great Source AI", OWNER + "/great-source-ai", "com.unfiltered.chat", UpdateLogic.CERT_GSAI_SEVZ),
            new Repo("Sevz", OWNER + "/sevz", "com.sourceai.sevz", UpdateLogic.CERT_GSAI_SEVZ),
            new Repo("SourceBots (this app)", OWNER + "/sourcebots", "com.sourcebots.app", UpdateLogic.CERT_SOURCEBOTS),
    };

    // ---------- AI edit format ----------
    static final class Edit {
        String path; boolean newFile; String search, replace, content;
        public String toString() { return (newFile ? "NEW " : "EDIT ") + path; }
    }
    static final class Plan { String summary = ""; final List<Edit> edits = new ArrayList<>(); final List<String> files = new ArrayList<>(); }

    /** Reads "FILES:" (step 1) or "SUMMARY:" + "=== FILE:/=== NEWFILE:" blocks (step 2). Throws on malformed blocks. */
    static Plan parse(String ai) {
        Plan p = new Plan();
        if (ai == null) throw new IllegalArgumentException("The AI sent nothing back.");
        String t = ai.replace("\r\n", "\n");
        t = t.replaceAll("(?m)^```[a-zA-Z]*\\s*$", "");   // tolerate code fences around blocks
        Matcher fm = Pattern.compile("(?m)^FILES:\\s*(.*)$").matcher(t);
        if (fm.find()) {
            int i = fm.start(1);
            for (String line : t.substring(i).split("\n")) {
                String s = line.trim();
                if (s.isEmpty()) continue;
                if (s.startsWith("SUMMARY:") || s.startsWith("===")) break;
                for (String part : s.split(",")) { String q = part.trim().replaceAll("^[-*\\d.)\\s`]+", "").replaceAll("`", ""); if (!q.isEmpty() && (q.contains("/") || q.contains(".")) && !p.files.contains(q)) p.files.add(q); }
            }
        }
        Matcher sm = Pattern.compile("(?s)SUMMARY:\\s*(.*?)(?=\\n===\\s*(FILE|NEWFILE):|\\z)").matcher(t);
        if (sm.find()) p.summary = sm.group(1).trim();
        Matcher bm = Pattern.compile("(?m)^===\\s*(FILE|NEWFILE):\\s*(\\S+)\\s*$").matcher(t);
        List<int[]> starts = new ArrayList<>(); List<String[]> heads = new ArrayList<>();
        while (bm.find()) { starts.add(new int[]{bm.start(), bm.end()}); heads.add(new String[]{bm.group(1), bm.group(2)}); }
        for (int k = 0; k < starts.size(); k++) {
            int end = k + 1 < starts.size() ? starts.get(k + 1)[0] : t.length();
            String body = t.substring(starts.get(k)[1], end);
            body = body.replaceAll("(?s)\\n===\\s*END\\s*===?\\s*\\z", "\n").replaceAll("(?s)\\n===\\s*END\\s*\\z", "\n");
            String path = cleanPath(heads.get(k)[1]);
            if ("NEWFILE".equals(heads.get(k)[0])) {
                Edit e = new Edit(); e.path = path; e.newFile = true;
                String c = body.startsWith("\n") ? body.substring(1) : body;
                e.content = c;
                p.edits.add(e);
            } else {
                Matcher r = Pattern.compile("(?s)<<<<<<< SEARCH\\n(.*?)\\n?=======\\n(.*?)\\n?>>>>>>> REPLACE").matcher(body);
                int n = 0;
                while (r.find()) { Edit e = new Edit(); e.path = path; e.search = r.group(1); e.replace = r.group(2); p.edits.add(e); n++; }
                if (n == 0) throw new IllegalArgumentException("The AI's change for " + path + " has no SEARCH/REPLACE block.");
            }
        }
        return p;
    }

    static String cleanPath(String s) { s = s.trim().replace('\\', '/'); while (s.startsWith("./") || s.startsWith("/")) s = s.substring(s.startsWith("./") ? 2 : 1); return s; }

    /** Why a path must not be changed by the AI, or null when it may. */
    static String refusePath(String path) {
        String p = path.toLowerCase(Locale.US);
        if (p.isEmpty() || p.contains("..")) return "Unsafe file path: " + path;
        if (p.startsWith(".github/")) return "SourceBots doesn't let the AI change the build workflow (" + path + ").";
        if (p.endsWith(".jks") || p.endsWith(".keystore") || p.contains("keystore") || p.endsWith(".p12") || p.endsWith(".pem")
                || p.endsWith("local.properties") || p.endsWith("signing.properties") || p.startsWith("gradle/wrapper/") || p.equals("gradlew") || p.equals("gradlew.bat"))
            return "SourceBots doesn't let the AI change signing, keys or the build tool (" + path + ").";
        return null;
    }

    private static final Pattern SECRET = Pattern.compile("(sk-or-v1-[a-f0-9]{16,}|sk-[A-Za-z0-9]{32,}|ghp_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{30,}|-----BEGIN [A-Z ]*PRIVATE KEY-----|AIza[0-9A-Za-z_-]{30,})");
    static boolean hasSecret(String s) { return s != null && SECRET.matcher(s).find(); }
    static boolean mentionsGrok(String s) { return s != null && s.toLowerCase(Locale.US).matches("(?s).*\\b(grok|x-ai/|xai)\\b.*"); }

    /** Applies the plan to the original files (path -> text, null when missing). Returns the new contents of changed files. */
    static Map<String, String> apply(Plan plan, Map<String, String> orig) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Edit e : plan.edits) {
            String why = refusePath(e.path);
            if (why != null) throw new IllegalArgumentException(why);
            String cur = out.containsKey(e.path) ? out.get(e.path) : orig.get(e.path);
            if (e.newFile) {
                if (hasSecret(e.content)) throw new IllegalArgumentException("The AI's change looks like it contains a key or password. Refused.");
                out.put(e.path, e.content);
                continue;
            }
            if (cur == null) throw new IllegalArgumentException("The AI tried to edit " + e.path + ", which doesn't exist (or wasn't read).");
            if (hasSecret(e.replace)) throw new IllegalArgumentException("The AI's change looks like it contains a key or password. Refused.");
            int at = cur.indexOf(e.search);
            if (e.search.isEmpty() || at < 0) throw new IllegalArgumentException("The AI's change for " + e.path + " doesn't match the current file. Nothing was changed; try again.");
            if (cur.indexOf(e.search, at + 1) >= 0) throw new IllegalArgumentException("The AI's change for " + e.path + " matches more than one place. Nothing was changed; try again.");
            out.put(e.path, cur.substring(0, at) + e.replace + cur.substring(at + e.search.length()));
        }
        for (String k : new ArrayList<>(out.keySet())) if (out.get(k).equals(orig.get(k))) out.remove(k);
        return out;
    }

    // ---------- versions ----------
    private static final Pattern VC = Pattern.compile("versionCode\\s+(\\d+)");
    private static final Pattern VN = Pattern.compile("versionName\\s+(['\"])([^'\"]+)\\1");
    static long versionCode(String gradle) { Matcher m = VC.matcher(gradle); return m.find() ? Long.parseLong(m.group(1)) : -1; }
    static String versionName(String gradle) { Matcher m = VN.matcher(gradle); return m.find() ? m.group(2) : null; }
    static String bumpName(String vn) {
        Matcher m = Pattern.compile("^(.*?)(\\d+)([^\\d]*)$").matcher(vn == null ? "" : vn);
        if (!m.matches()) return (vn == null ? "1" : vn) + ".1";
        return m.group(1) + (Long.parseLong(m.group(2)) + 1) + m.group(3);
    }
    /** versionCode +1 and last number of versionName +1, never lower than minCode+1 (a revert must not downgrade). */
    static String bump(String gradle, long minCode) {
        long vc = versionCode(gradle); String vn = versionName(gradle);
        if (vc < 0 || vn == null) throw new IllegalArgumentException("Couldn't find versionCode/versionName in app/build.gradle.");
        long next = Math.max(vc, minCode) + 1;
        String g = VC.matcher(gradle).replaceFirst("versionCode " + next);
        Matcher m = VN.matcher(g); m.find();
        return g.substring(0, m.start()) + "versionName " + m.group(1) + bumpName(vn) + m.group(1) + g.substring(m.end());
    }

    static String tag(String versionName, long runNumber) { return "v" + versionName + "-" + runNumber; }

    // ---------- diff (unified-style, trims common prefix/suffix, LCS on the middle) ----------
    static String diff(String path, String a, String b) {
        String[] x = a == null ? new String[0] : a.split("\n", -1), y = b == null ? new String[0] : b.split("\n", -1);
        int pre = 0; while (pre < x.length && pre < y.length && x[pre].equals(y[pre])) pre++;
        int suf = 0; while (suf < x.length - pre && suf < y.length - pre && x[x.length - 1 - suf].equals(y[y.length - 1 - suf])) suf++;
        int n = x.length - pre - suf, m = y.length - pre - suf;
        StringBuilder out = new StringBuilder();
        out.append(a == null ? "+++ new file " : "--- ").append(path).append('\n');
        if (n == 0 && m == 0) return out.append("(no change)\n").toString();
        List<String> body = new ArrayList<>();
        if ((long) n * m > 4_000_000L) { for (int i = 0; i < n; i++) body.add("- " + x[pre + i]); for (int j = 0; j < m; j++) body.add("+ " + y[pre + j]); }
        else {
            int[][] L = new int[n + 1][m + 1];
            for (int i = n - 1; i >= 0; i--) for (int j = m - 1; j >= 0; j--) L[i][j] = x[pre + i].equals(y[pre + j]) ? L[i + 1][j + 1] + 1 : Math.max(L[i + 1][j], L[i][j + 1]);
            int i = 0, j = 0;
            while (i < n || j < m) {
                if (i < n && j < m && x[pre + i].equals(y[pre + j])) { body.add("  " + x[pre + i]); i++; j++; }
                else if (j < m && (i == n || L[i][j + 1] >= L[i + 1][j])) { body.add("+ " + y[pre + j]); j++; }
                else { body.add("- " + x[pre + i]); i++; }
            }
        }
        int ctx = Math.min(3, pre);
        out.append("@@ line ").append(pre - ctx + 1).append(" @@\n");
        for (int i = pre - ctx; i < pre; i++) out.append("  ").append(x[i]).append('\n');
        for (String s : body) out.append(s).append('\n');
        for (int i = 0; i < Math.min(3, suf); i++) out.append("  ").append(x[x.length - suf + i]).append('\n');
        return out.toString();
    }
    static int[] counts(String diff) { int add = 0, del = 0; for (String l : diff.split("\n")) { if (l.startsWith("+ ")) add++; else if (l.startsWith("- ")) del++; } return new int[]{add, del}; }

    // ---------- AI model rules (v0.6: free models only unless Kate allows paid ones herself) ----------
    static final String DEFAULT_CODE_MODEL = "";   // empty = pick the best free model from the live list
    static boolean isFreeId(String id) { return id != null && id.trim().toLowerCase(Locale.US).endsWith(":free"); }
    /** Why a model id must not be used, or null. Auto-routers are refused too, since they could pick a paid or blocked model. */
    static String refuseModel(String model, boolean allowPaid) {
        String m = model == null ? "" : model.trim().toLowerCase(Locale.US);
        if (m.isEmpty()) return null;   // empty = automatic free pick
        if (m.contains("grok") || m.startsWith("x-ai/") || m.contains("xai")) return "That model isn't allowed in SourceBots.";
        if (m.startsWith("openrouter/") || m.contains("/auto") || m.endsWith("/router")) return "Pick a specific model, not an automatic router.";
        if (!m.matches("~?[a-z0-9._-]+/[a-z0-9._:-]+")) return "Model names look like vendor/model:free.";
        if (!allowPaid && !isFreeId(m)) return "Only free models (names ending in :free) are allowed. Paid models can only be switched on by you in Settings.";
        return null;
    }
    static String refuseModel(String model) { return refuseModel(model, false); }
    private static final String[] PREFER_CODE = {"coder", "nemotron-3-ultra", "gemma-4-31b", "nemotron-3.5-super", "deepseek", "qwen", "gemma", "nemotron", "llama"};
    private static final String[] PREFER_CHAT = {"gemma-4-31b", "nemotron-3-ultra", "nemotron-3.5-super", "deepseek", "qwen", "gemma", "llama", "nemotron"};
    /** Best free model from a list by preference, never a blocked one; null when none. */
    static String pickFree(List<String> ids, boolean forCode) {
        if (ids == null) return null;
        for (String want : forCode ? PREFER_CODE : PREFER_CHAT)
            for (String id : ids) if (isFreeId(id) && refuseModel(id, false) == null && id.toLowerCase(Locale.US).contains(want)) return id;
        for (String id : ids) if (isFreeId(id) && refuseModel(id, false) == null) return id;
        return null;
    }
    /** Cloud answers that should fall back to the on-device brain: rate limit, no credit, server trouble. */
    static boolean shouldFallBack(int httpCode) { return httpCode == 429 || httpCode == 402 || httpCode == 408 || httpCode >= 500; }

    // ---------- GitHub responses ----------
    /** "queued"/"in_progress"/"completed" + conclusion -> plain words. */
    static String runWords(String status, String conclusion) {
        if (!"completed".equals(status)) return "queued".equals(status) || "waiting".equals(status) || "pending".equals(status) ? "Waiting for a GitHub build machine\u2026" : "Building\u2026";
        if ("success".equals(conclusion)) return "Build finished.";
        if ("cancelled".equals(conclusion)) return "Build was cancelled.";
        return "Build failed (" + conclusion + ").";
    }
    /** owner/repo from "owner/repo", a github.com URL or a .git URL. */
    static String repoName(String s) {
        if (s == null) return null;
        Matcher m = Pattern.compile("(?:github\\.com[/:])?([A-Za-z0-9-]+)/([A-Za-z0-9._-]+?)(?:\\.git)?/?$").matcher(s.trim());
        return m.find() ? m.group(1) + "/" + m.group(2) : null;
    }
    /** Tail of a build log, with any token-looking text masked. */
    static String logTail(String log, int lines) {
        if (log == null) return "";
        String[] l = log.split("\n"); StringBuilder b = new StringBuilder();
        for (int i = Math.max(0, l.length - lines); i < l.length; i++) b.append(l[i].replaceAll("^\\d{4}-\\d\\d-\\d\\dT[0-9:.]+Z ", "")).append('\n');
        return SECRET.matcher(b.toString()).replaceAll("***");
    }

    // ---------- new apps ----------
    static String slug(String name) {
        String s = name == null ? "" : name.trim().toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (s.length() > 40) s = s.substring(0, 40).replaceAll("-+$", "");
        return s;
    }
    static String packageFor(String name) {
        String s = slug(name).replace("-", "");
        if (s.isEmpty()) return null;
        if (!Character.isLetter(s.charAt(0))) s = "app" + s;
        return "com.sourcebots.gen." + s;
    }
    static String refuseAppName(String name, List<String> existingRepos) {
        String s = slug(name);
        if (s.length() < 2) return "Give the app a name with at least two letters.";
        for (String r : new String[]{"great-source-ai", "sevz", "sourcebots", "sourcebots-app-template"}) if (s.equals(r)) return "That name is already one of your apps.";
        if (existingRepos != null && existingRepos.contains(OWNER + "/" + s)) return "You already have a repo called " + s + ".";
        return null;
    }
    /** Template gradle.properties lines that name the app. */
    static String appProps(String current, String name, String pkg) {
        String n = name.replace("\\", "").replace("\n", " ").trim();
        String out = current.replaceAll("(?m)^APP_ID=.*$", "APP_ID=" + pkg).replaceAll("(?m)^APP_NAME=.*$", "APP_NAME=" + n);
        if (!out.contains("APP_ID=")) out += "\nAPP_ID=" + pkg;
        if (!out.contains("APP_NAME=")) out += "\nAPP_NAME=" + n;
        return out;
    }

    // ---------- file picking for the AI ----------
    /** Paths worth showing the AI (source, layouts, gradle, notes) — never native engine sources, images or keys. */
    static boolean listable(String path) {
        String p = path.toLowerCase(Locale.US);
        if (refusePath(path) != null && !p.startsWith(".github/")) return false;
        if (p.contains("/cpp/llama.cpp/") || p.contains("/fonts/") || p.startsWith("tests/") && p.endsWith(".pdf")) return false;
        return p.endsWith(".java") || p.endsWith(".kt") || p.endsWith(".xml") || p.endsWith(".gradle") || p.endsWith(".properties") || p.endsWith(".md")
                || p.endsWith(".txt") || p.endsWith(".json") || p.endsWith(".py") || p.endsWith(".sh") || p.endsWith("cmakelists.txt") || p.endsWith(".cpp") || p.endsWith(".pro");
    }
}
