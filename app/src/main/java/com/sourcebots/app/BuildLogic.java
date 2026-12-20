package com.sourcebots.app;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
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
            String path = cleanPath(heads.get(k)[1]);
            if ("NEWFILE".equals(heads.get(k)[0])) {
                // v0.8.5: a new file must be closed by its own "=== END" line; a missing one means the reply was cut off or malformed.
                Matcher em = END_LINE.matcher(body);
                int endAt = -1;
                while (em.find()) endAt = em.start();
                if (endAt < 0) throw new IllegalArgumentException("The AI's new file " + path + " was cut off: it has no '=== END' marker, so it may be half-written. Every '=== NEWFILE:' block must finish with a line '=== END'.");
                String c = body.substring(0, endAt);
                if (c.startsWith("\n")) c = c.substring(1);
                Edit e = new Edit(); e.path = path; e.newFile = true; e.content = c;
                p.edits.add(e);
            } else {
                Matcher r = Pattern.compile("(?s)<<<<<<< SEARCH\\n(.*?)\\n?=======\\n(.*?)\\n?>>>>>>> REPLACE").matcher(body);
                int n = 0;
                while (r.find()) { Edit e = new Edit(); e.path = path; e.search = r.group(1); e.replace = r.group(2); p.edits.add(e); n++; }
                int opens = count(body, "<<<<<<< SEARCH");
                if (opens > n) throw new IllegalArgumentException("The AI's change for " + path + " was cut off inside a SEARCH/REPLACE block (a '>>>>>>> REPLACE' line is missing).");
                if (n == 0) throw new IllegalArgumentException("The AI's change for " + path + " has no SEARCH/REPLACE block. An existing file must be changed with '<<<<<<< SEARCH', '=======' and '>>>>>>> REPLACE' blocks; a whole new file goes under '=== NEWFILE: path' and ends with '=== END'. Never put a whole file under '=== FILE:'.");
            }
        }
        return p;
    }

    private static final Pattern END_LINE = Pattern.compile("(?m)^===[ \\t]*END[ \\t]*(?:===)?[ \\t]*$");
    private static final Pattern HEAD = Pattern.compile("(?m)^===\\s*(FILE|NEWFILE):\\s*(\\S+)\\s*$");
    private static int count(String s, String what) { int n = 0, i = 0; while ((i = s.indexOf(what, i)) >= 0) { n++; i += what.length(); } return n; }
    private static String norm(String ai) { return ai.replace("\r\n", "\n").replaceAll("(?m)^```[a-zA-Z]*\\s*$", ""); }

    /** v0.8.5: null when the AI's reply is complete; otherwise the path of the last file block that was cut off (new file without '=== END', or a SEARCH/REPLACE block left open). */
    static String truncation(String ai) {
        if (ai == null) return null;
        String t = norm(ai);
        Matcher m = HEAD.matcher(t);
        String kind = null, path = null; int bodyAt = 0;
        while (m.find()) { kind = m.group(1); path = m.group(2); bodyAt = m.end(); }
        if (kind == null) return null;
        String body = t.substring(bodyAt);
        if ("NEWFILE".equals(kind)) return END_LINE.matcher(body).find() ? null : cleanPath(path);
        return count(body, "<<<<<<< SEARCH") != count(body, ">>>>>>> REPLACE") ? cleanPath(path) : null;
    }

    /** The reply without its last (cut-off) file block, so the follow-up can resend that file from its header. */
    static String dropUnfinished(String ai) {
        if (ai == null) return "";
        String t = norm(ai);
        Matcher m = HEAD.matcher(t);
        int at = -1;
        while (m.find()) at = m.start();
        return at < 0 ? t : t.substring(0, at);
    }

    /** What to ask when a reply was cut off. unfinished = path from truncation(), or null when the cut fell between files. */
    static String continuePrompt(String unfinished) {
        return unfinished == null
                ? "Your last reply stopped before it was finished. Continue with only the remaining files, in the same format (new files end with '=== END'). Do not repeat files you already finished and do not write SUMMARY again. If nothing remains, reply exactly: DONE"
                : "Your last reply was cut off while writing " + unfinished + ", which was dropped. Resend " + unfinished + " completely from its '=== FILE:' or '=== NEWFILE:' line (a new file must end with '=== END'), then write any files still missing. "
                + "Do not repeat files you already finished and do not write SUMMARY again. Keep the code compact so every file is complete.";
    }

    /** The message sent back to the AI when the checker rejected its reply: the exact error plus the format reminder. */
    static String retryPrompt(String error) {
        String tail = error != null && error.contains("cut off") ? " Your reply was too long: make the first version smaller (fewer, shorter files) so that every file is complete." : "";
        return "SourceBots rejected your reply with exactly this error:\n" + error + "\n\nFix it and send the COMPLETE reply again in the exact format: SUMMARY, then '=== FILE: path' with SEARCH/REPLACE blocks for existing files, "
                + "and '=== NEWFILE: path' ... '=== END' for new files. Java, Kotlin, Jetpack Compose, AndroidX, Swift and any other files are fine; if you add Kotlin or AndroidX, enable them in the Gradle files in the same reply, and every class named in AndroidManifest.xml must exist." + tail;
    }

    // ---------- v0.8.5 check of the AI's edits; v0.8.7: Kotlin, Compose, AndroidX, Swift and multi-platform projects are allowed ----------
    private static final Pattern KOTLIN_ON = Pattern.compile("(?i)org\\.jetbrains\\.kotlin|kotlin-android|kotlin-multiplatform|\\bkotlin\\s*\\(\\s*\"(?:android|multiplatform)\"|libs\\.plugins\\.kotlin|id\\s*\\(?\\s*['\"]kotlin|apply\\s+plugin:\\s*['\"]kotlin");
    private static final Pattern ANDROIDX = Pattern.compile("\\bandroidx\\.|com\\.google\\.android\\.material|Theme\\.MaterialComponents|Theme\\.Material3");
    static boolean androidXEnabled(String gradleProps) { return gradleProps != null && Pattern.compile("(?m)^\\s*android\\.useAndroidX\\s*=\\s*true\\s*$").matcher(gradleProps).find(); }

    /** Gradle build files of the Android project in this map (root and app module, Groovy or Kotlin DSL, version catalog). */
    private static boolean androidBuildFile(String path) {
        String p = path.toLowerCase(Locale.US);
        return p.equals("build.gradle") || p.equals("build.gradle.kts") || p.equals("app/build.gradle") || p.equals("app/build.gradle.kts")
                || p.equals("settings.gradle") || p.equals("settings.gradle.kts") || p.equals("gradle/libs.versions.toml");
    }
    /** Android .kt sources only (an iOS or web folder never needs the Android Kotlin plugin). */
    private static boolean androidKotlin(String path) { String p = path.toLowerCase(Locale.US); return p.endsWith(".kt") && (p.startsWith("app/") || p.startsWith("src/main/")); }

    /** Lines the edit adds (replace text minus lines already in the search text), or the whole content of a new file. */
    private static String introduced(Edit e) {
        if (e.newFile) return e.content == null ? "" : e.content;
        Set<String> had = new HashSet<>();
        for (String l : e.search.split("\n", -1)) had.add(l.trim());
        StringBuilder b = new StringBuilder();
        for (String l : e.replace.split("\n", -1)) if (!had.contains(l.trim())) b.append(l).append('\n');
        return b.toString();
    }

    /**
     * Checks the AI's plan BEFORE it goes to review or a commit and returns the changed files (same as apply):
     * every edit must match its file; Android Kotlin sources need the Kotlin plugin in the Gradle files (already there or added in the
     * same reply) and AndroidX/Material need android.useAndroidX=true (already on or turned on in the same reply), checked only when
     * those files were read; and every component named in AndroidManifest.xml must have a class (allPaths = every file in the repo;
     * null skips that check). Throws IllegalArgumentException with a message that is fed straight back to the AI.
     */
    static Map<String, String> check(Plan plan, Map<String, String> orig, Collection<String> allPaths) {
        Map<String, String> changed = apply(plan, orig);
        Map<String, String> result = new LinkedHashMap<>(orig);
        result.putAll(changed);
        boolean needKotlin = false; String ktFile = null, axFile = null, axWhat = null;
        for (Edit e : plan.edits) {
            if (androidKotlin(e.path)) { needKotlin = true; if (ktFile == null) ktFile = e.path; }
            String pl = e.path.toLowerCase(Locale.US);
            if (pl.endsWith(".swift") || pl.startsWith("ios/") || pl.contains("-ios/")) continue;   // iOS sources: no Android rules
            Matcher x = ANDROIDX.matcher(introduced(e));
            if (axFile == null && x.find()) { axFile = e.path; axWhat = x.group(); }
        }
        boolean gradleKnown = false, kotlinOn = false;
        for (Map.Entry<String, String> f : result.entrySet()) if (f.getValue() != null && androidBuildFile(f.getKey())) { gradleKnown = true; if (KOTLIN_ON.matcher(f.getValue()).find()) kotlinOn = true; }
        if (needKotlin && gradleKnown && !kotlinOn)
            throw new IllegalArgumentException("The AI's change adds Kotlin (" + ktFile + ") but the Gradle files don't apply the Kotlin Android plugin. In the same reply add it to app/build.gradle (for example id 'org.jetbrains.kotlin.android' with its version in the root build.gradle), or write the file as .java.");
        if (axFile != null && result.containsKey("gradle.properties") && !androidXEnabled(result.get("gradle.properties")))
            throw new IllegalArgumentException("The AI's change for " + axFile + " uses AndroidX/Material ('" + axWhat + "') but gradle.properties has android.useAndroidX=false. In the same reply set android.useAndroidX=true in gradle.properties and add the androidx dependencies to app/build.gradle.");
        if (allPaths != null) {
            Map<String, String> merged = new LinkedHashMap<>(orig);
            merged.putAll(changed);
            String mp = null;
            for (String k : changed.keySet()) if (k.endsWith("AndroidManifest.xml")) { mp = k; break; }
            if (mp != null) {
                Set<String> after = new HashSet<>(allPaths); after.addAll(changed.keySet());
                Set<String> before = new HashSet<>(allPaths);
                String pkg = manifestPackage(merged, mp);
                Set<String> now = missingComponents(merged.get(mp), pkg, after);
                Set<String> was = orig.get(mp) == null ? new HashSet<String>() : missingComponents(orig.get(mp), pkg, before);
                now.removeAll(was);
                if (!now.isEmpty()) throw new IllegalArgumentException("AndroidManifest.xml declares " + now.iterator().next() + (now.size() > 1 ? " (and " + (now.size() - 1) + " more)" : "") + " but no such class exists. Add it with '=== NEWFILE: path/Class.java' ... '=== END', or remove it from the manifest.");
            }
        }
        // v0.8.8: build guard (Swift/Kotlin/Java escapes, brackets, Robolectric/Gradle/CI set-ups, workflow YAML, XML, placeholders, duplicates)
        BuildGuard.Result guard = BuildGuard.inspect(changed, orig, result);
        if (!guard.errors.isEmpty()) throw new IllegalArgumentException(BuildGuard.errorText(guard.errors));
        changed.putAll(guard.fixed);
        if (!guard.fixes.isEmpty() || !guard.warnings.isEmpty()) {
            StringBuilder note = new StringBuilder();
            if (!guard.fixes.isEmpty()) { note.append("\n\nSourceBots repaired ").append(guard.fixes.size()).append(guard.fixes.size() == 1 ? " thing" : " things").append(" that would have broken the build:"); for (String f : guard.fixes) note.append("\n- ").append(f); }
            if (!guard.warnings.isEmpty()) { note.append("\n\nCheck before you build:"); for (String w : guard.warnings) note.append("\n- ").append(w); }
            plan.summary += note;
        }
        return changed;
    }

    private static String manifestPackage(Map<String, String> files, String manifestPath) {
        Matcher m = Pattern.compile("<manifest[^>]*\\spackage\\s*=\\s*\"([^\"]+)\"").matcher(files.get(manifestPath));
        if (m.find()) return m.group(1);
        String g = files.get("app/build.gradle");
        if (g != null) { Matcher n = Pattern.compile("(?:namespace|applicationId)\\s*=?\\s*['\"]([^'\"]+)['\"]").matcher(g); if (n.find()) return n.group(1); }
        return null;
    }

    /** Component class names in the manifest (activity, service, receiver, provider, application) that have no .java file. Library classes are ignored. */
    static Set<String> missingComponents(String manifest, String pkg, Collection<String> paths) {
        Set<String> out = new java.util.LinkedHashSet<>();
        Matcher m = Pattern.compile("<(application|activity|activity-alias|service|receiver|provider)\\b[^>]*?android:name\\s*=\\s*\"([^\"]+)\"").matcher(manifest == null ? "" : manifest);
        while (m.find()) {
            String name = m.group(2);
            boolean rel = name.startsWith(".") || !name.contains(".");
            String fq = rel ? name.replaceFirst("^\\.", "") : name;
            if (!rel && (pkg == null || !name.startsWith(pkg + "."))) continue;   // a library's class, not ours to check
            String need = "/" + fq.replace('.', '/') + ".java";
            boolean found = false;
            for (String q : paths) if (("/" + q).endsWith(need) || ("/" + q).endsWith(need.replace(".java", ".kt"))) { found = true; break; }
            if (!found) out.add(name);
        }
        return out;
    }

    static String cleanPath(String s) { s = s.trim().replace('\\', '/'); while (s.startsWith("./") || s.startsWith("/")) s = s.substring(s.startsWith("./") ? 2 : 1); return s; }

    /** Why a path must not be changed by the AI, or null when it may. */
    static String refusePath(String path) {
        String p = path.toLowerCase(Locale.US);
        if (p.isEmpty() || p.contains("..")) return "Unsafe file path: " + path;
        if (p.endsWith(".jks") || p.endsWith(".keystore") || p.contains("keystore") || p.endsWith(".p12") || p.endsWith(".pem")
                || p.endsWith("local.properties") || p.endsWith("signing.properties") || p.endsWith("gradle-wrapper.jar") || p.equals("gradlew") || p.equals("gradlew.bat"))
            return "SourceBots doesn't let the AI change signing, keys or the Gradle wrapper scripts (" + path + ").";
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
            if (cur == null) throw new IllegalArgumentException("The AI tried to edit " + e.path + ", which doesn't exist (or wasn't read). To make a new file use '=== NEWFILE: path' ... '=== END'.");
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
        if (SourceCloudBridge.isBridgeModel(m) && SourceCloudBridge.isGrokFamily(m)) return null;   // v0.8.16: Kate's frontier Grok option, served by the Source Cloud bridge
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
    /** Order of preference for a free model (lower = better). */
    static int rank(String id, boolean forCode) {
        String l = id == null ? "" : id.toLowerCase(Locale.US);
        String[] want = forCode ? PREFER_CODE : PREFER_CHAT;
        for (int i = 0; i < want.length; i++) if (l.contains(want[i])) return i;
        return want.length;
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
        if (refusePath(path) != null) return false;
        if (p.contains("/cpp/llama.cpp/") || p.contains("/fonts/") || p.startsWith("tests/") && p.endsWith(".pdf")) return false;
        return p.endsWith(".java") || p.endsWith(".kt") || p.endsWith(".xml") || p.endsWith(".gradle") || p.endsWith(".properties") || p.endsWith(".md")
                || p.endsWith(".txt") || p.endsWith(".json") || p.endsWith(".py") || p.endsWith(".sh") || p.endsWith("cmakelists.txt") || p.endsWith(".cpp") || p.endsWith(".pro")
                || p.endsWith(".kts") || p.endsWith(".toml") || p.endsWith(".swift") || p.endsWith(".plist") || p.endsWith(".entitlements") || p.endsWith(".xcconfig")
                || p.endsWith(".pbxproj") || p.endsWith(".yml") || p.endsWith(".yaml") || p.endsWith(".html") || p.endsWith(".css") || p.endsWith(".js") || p.endsWith(".ts");
    }
}
