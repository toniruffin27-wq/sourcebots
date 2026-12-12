package com.sourcebots.app;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v0.8.8 pure-Java build guard (no Android classes; unit-tested on a plain JVM). BuildLogic.check runs it on every file the AI
 * writes, before Kate sees a diff or anything is committed, so the CI failures seen on Source Music never reach GitHub:
 *  - Swift / Kotlin / Java string escapes: an invalid escape such as the backslash-slash in "<backslash/script>" (Swift: "invalid escape sequence in literal")
 *    is repaired automatically when it is a plain punctuation character, and rejected with the exact line when it is not;
 *  - unbalanced braces, brackets or an unterminated string in Swift, Kotlin, Java and Gradle files;
 *  - Android Robolectric set-ups that cannot run: an sdk newer than the pinned Robolectric supports, Compose UI tests without
 *    resources or the manifest artifact, and offline mode with one Gradle configuration holding two versions of the same android-all
 *    jar (Gradle keeps only the newest, so the older sdk dies with an IllegalArgumentException in LocalDependencyResolver);
 *  - GitHub Actions workflows: tabs, a plain value containing a colon and a space, duplicate keys, jobs without runs-on, actions without a version;
 *  - malformed XML, placeholder imports, "rest of the code" elisions and duplicate type declarations;
 *  - a warning when ExoPlayer or MediaPlayer is used without the main looper.
 */
final class BuildGuard {
    private BuildGuard() {}

    static final class Result {
        /** path -> text after automatic repairs (only files that were repaired). */
        final Map<String, String> fixed = new LinkedHashMap<>();
        final List<String> fixes = new ArrayList<>();
        final List<String> errors = new ArrayList<>();
        final List<String> warnings = new ArrayList<>();
    }

    /** The rules every code AI call is told (kept short; the checks below enforce them). */
    static final String RULES =
            "BUILD-SAFETY RULES (SourceBots checks every file and sends the reply back if one is broken). "
            + "1) String escapes: Swift allows only \\0 \\\\ \\t \\n \\r \\\" \\' \\u{..} and \\( ); never write \\/ , write a plain / (for example \"</script>\"); "
            + "write a regex backslash as \\\\. Kotlin allows \\t \\b \\n \\r \\' \\\" \\\\ \\$ \\uXXXX; Java also \\f \\s and octal. "
            + "2) Robolectric unit tests: pin one Robolectric version and keep sdk= in robolectric.properties at or below the newest SDK that version supports "
            + "(4.14 supports 35, 4.11-4.13 support 34); set testOptions.unitTests.isIncludeAndroidResources = true; Compose UI tests need androidx.compose.ui:ui-test-junit4 "
            + "(testImplementation) and androidx.compose.ui:ui-test-manifest (debugImplementation). If robolectric.offline=true, every configured sdk needs its own android-all-instrumented jar, "
            + "each in its own Gradle configuration (one configuration holding two versions of one artifact keeps only the newest and the older sdk fails in LocalDependencyResolver); "
            + "the simplest set-up is one sdk and online mode. "
            + "3) ExoPlayer, MediaPlayer and MediaSession are created and called only on the main looper (Dispatchers.Main, runOnUiThread, Handler(Looper.getMainLooper()), or ExoPlayer.Builder(...).setLooper(Looper.getMainLooper())), never from Dispatchers.IO or a background thread. "
            + "4) iOS UI tests: give custom containers (album card, lock screen) .accessibilityElement(children: .contain) and an accessibilityIdentifier; never let demo audio end during a test (use a clip of 45 seconds or more or a stub player); "
            + "pick tracks explicitly instead of racing a background search after a source switch. "
            + "5) GitHub Actions: spaces only (no tabs), name/on/jobs at the top, every job has runs-on and steps, pin actions with @v4, quote any value that contains a colon followed by a space, put scripts in run: | blocks, no duplicate keys; "
            + "use an iOS simulator that exists on the runner image. "
            + "6) Hygiene: every import names a real library or a file in the project; never leave placeholder imports (TODO, YOUR_, <...>), '// ... rest of the code' elisions, duplicate type declarations across files, "
            + "unbalanced braces or half-written Gradle; write every file completely.";

    // ---------- which language a path is ----------
    static String lang(String path) {
        String p = path.toLowerCase(Locale.US);
        if (p.endsWith(".swift")) return "swift";
        if (p.endsWith(".kt")) return "kotlin";
        if (p.endsWith(".java")) return "java";
        if (p.endsWith(".gradle") || p.endsWith(".gradle.kts")) return "gradle";
        if (p.endsWith(".kts")) return "kotlin";
        return null;
    }
    private static boolean isWorkflow(String path) { return path.toLowerCase(Locale.US).matches("(?:.*/)?\\.github/workflows/[^/]+\\.ya?ml"); }

    // ---------- string / bracket scanner ----------
    /** One scan: invalid escapes {offset of the backslash, the character after it, hash count of a Swift raw string}, bracket balance and unterminated strings. */
    static final class Scan {
        final List<int[]> bad = new ArrayList<>();
        int brace, paren, bracket; boolean negative, unterminated;
        boolean balanced() { return !negative && !unterminated && brace == 0 && paren == 0 && bracket == 0; }
        String why() {
            if (unterminated) return "a string literal is never closed";
            if (negative) return "a closing bracket has no opening bracket";
            return (brace != 0 ? Math.abs(brace) + " " + (brace > 0 ? "unclosed {" : "extra }") + " " : "")
                    + (paren != 0 ? Math.abs(paren) + " " + (paren > 0 ? "unclosed (" : "extra )") + " " : "")
                    + (bracket != 0 ? Math.abs(bracket) + " " + (bracket > 0 ? "unclosed [" : "extra ]") : "");
        }
    }

    private static final class Lex {
        final String s; final String lang; final boolean esc; int i; final Scan out = new Scan();
        Lex(String s, String lang) { this.s = s; this.lang = lang; this.esc = !"gradle".equals(lang); }
        char at(int k) { return k < s.length() ? s.charAt(k) : '\0'; }
        Scan run() { code('\0'); return out; }

        private void open(char c) {
            if (c == '{') out.brace++; else if (c == '(') out.paren++; else out.bracket++;
        }
        private void close(char c) {
            if (c == '}') { if (--out.brace < 0) { out.negative = true; out.brace = 0; } }
            else if (c == ')') { if (--out.paren < 0) { out.negative = true; out.paren = 0; } }
            else if (--out.bracket < 0) { out.negative = true; out.bracket = 0; }
        }

        /** Scans code. end = the closing character of a string interpolation that stops this scan ('\0' for the whole file). */
        void code(char end) {
            char endOpen = end == ')' ? '(' : '{';
            int d = 0;
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == '/' && at(i + 1) == '/') { while (i < s.length() && s.charAt(i) != '\n') i++; }
                else if (c == '/' && at(i + 1) == '*') {
                    int depth = 1; i += 2;
                    while (i < s.length() && depth > 0) {
                        if (s.charAt(i) == '/' && at(i + 1) == '*' && "swift".equals(lang)) { depth++; i += 2; }
                        else if (s.charAt(i) == '*' && at(i + 1) == '/') { depth--; i += 2; }
                        else i++;
                    }
                }
                else if (c == '"') string(0);
                else if (c == '#' && "swift".equals(lang)) {
                    int n = 0; while (at(i + n) == '#') n++;
                    if (at(i + n) == '"') { i += n; string(n); } else i += n;
                }
                else if (c == '\'' && !"swift".equals(lang)) chr();
                else if (c == '{' || c == '(' || c == '[') { if (end != '\0' && c == endOpen) d++; open(c); i++; }
                else if (c == '}' || c == ')' || c == ']') {
                    if (end != '\0' && c == end) { if (d == 0) { i++; return; } d--; }
                    close(c); i++;
                }
                else i++;
            }
        }

        private boolean valid(char e, int k) {
            switch (lang) {
                case "swift": return e == '0' || e == '\\' || e == 't' || e == 'n' || e == 'r' || e == '"' || e == '\'' || (e == 'u' && at(k + 1) == '{');
                case "kotlin": return e == 't' || e == 'b' || e == 'n' || e == 'r' || e == '\'' || e == '"' || e == '\\' || e == '$' || (e == 'u' && isHex(at(k + 1)) && isHex(at(k + 2)) && isHex(at(k + 3)) && isHex(at(k + 4)));
                case "java": return e == 'b' || e == 't' || e == 'n' || e == 'f' || e == 'r' || e == 's' || e == '"' || e == '\'' || e == '\\' || (e >= '0' && e <= '7') || e == 'u';
                default: return true;
            }
        }
        private static boolean isHex(char c) { return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F'); }

        /** True when the backslash before k is followed by optional blanks and a newline (a line continuation in a multi-line string). */
        private boolean continuation(int k) { int j = k; while (at(j) == ' ' || at(j) == '\t' || at(j) == '\r') j++; return at(j) == '\n'; }

        /** At an opening double quote; hashes = Swift raw-string hash count. */
        private void string(int hashes) {
            boolean triple = s.startsWith("\"\"\"", i);
            i += triple ? 3 : 1;
            StringBuilder cl = new StringBuilder(triple ? "\"\"\"" : "\""); for (int h = 0; h < hashes; h++) cl.append('#');
            String close = cl.toString();
            StringBuilder eb = new StringBuilder("\\"); for (int h = 0; h < hashes; h++) eb.append('#');
            String escIntro = eb.toString();
            boolean noEsc = "kotlin".equals(lang) && triple;
            while (true) {
                if (i >= s.length()) { out.unterminated = true; return; }
                if (s.startsWith(close, i)) { i += close.length(); return; }
                char c = s.charAt(i);
                if (c == '\n' && !triple) { out.unterminated = true; return; }
                if (("kotlin".equals(lang) || "gradle".equals(lang)) && c == '$' && at(i + 1) == '{') { i += 2; code('}'); continue; }
                if (noEsc || !s.startsWith(escIntro, i)) { i++; continue; }
                int k = i + escIntro.length();
                char e = at(k);
                if ("swift".equals(lang) && e == '(') { i = k + 1; code(')'); continue; }
                if (!esc || valid(e, k) || (triple && continuation(k))) { i = k + 1; continue; }
                out.bad.add(new int[]{i, e, hashes});
                i = e == '\n' ? k : k + 1;
            }
        }

        /** Kotlin/Java character literal (and Groovy single-quoted string): stops at its closing quote or the end of the line. */
        private void chr() {
            i++;
            while (i < s.length() && s.charAt(i) != '\'' && s.charAt(i) != '\n') {
                if (s.charAt(i) == '\\') {
                    char e = at(i + 1);
                    if (esc && e != '\n' && !valid(e, i + 1)) out.bad.add(new int[]{i, e, 0});
                    i += 2;
                } else i++;
            }
            if (i < s.length() && s.charAt(i) == '\'') i++;
        }
    }

    static Scan scan(String text, String lang) { return new Lex(text == null ? "" : text, lang).run(); }

    /** Punctuation that is only ever a mistaken escape (JSON or HTML habits): dropping the backslash is what was meant. */
    private static boolean autoFixable(String lang, int ch, int hashes) {
        if (hashes > 0) return false;
        if (ch == '/' || ch == '#' || ch == '@' || ch == '%' || ch == '&' || ch == '!' || ch == ',' || ch == ';' || ch == ':' || ch == '~' || ch == '<' || ch == '>' || ch == '=') return true;
        return ch == '$' && ("swift".equals(lang) || "java".equals(lang));
    }

    static int lineOf(String text, int offset) { int n = 1; for (int k = 0; k < offset && k < text.length(); k++) if (text.charAt(k) == '\n') n++; return n; }

    private static String allowedEscapes(String lang) {
        switch (lang) {
            case "swift": return "\\0 \\\\ \\t \\n \\r \\\" \\' \\u{...} and \\( )";
            case "kotlin": return "\\t \\b \\n \\r \\' \\\" \\\\ \\$ and \\uXXXX";
            default: return "\\b \\t \\n \\f \\r \\s \\\" \\' \\\\ octal and \\uXXXX";
        }
    }
    private static String name(String lang) { return "swift".equals(lang) ? "Swift" : "kotlin".equals(lang) ? "Kotlin" : "Java"; }

    // ---------- main entry ----------
    /**
     * changed = files the AI wrote (path -> full new text); orig = the files as they were (null/missing for new files);
     * merged = every file known after the change (orig overlaid with changed). Never throws: errors are collected.
     */
    static Result inspect(Map<String, String> changed, Map<String, String> orig, Map<String, String> merged) {
        Result r = new Result();
        for (Map.Entry<String, String> f : changed.entrySet()) {
            String path = f.getKey(), text = f.getValue();
            if (text == null) continue;
            String before = orig == null ? null : orig.get(path);
            String lang = lang(path);
            if (lang != null) {
                Scan sc = scan(text, lang);
                if (!"gradle".equals(lang) && !sc.bad.isEmpty()) {
                    List<int[]> fix = new ArrayList<>();
                    for (int[] b : sc.bad) {
                        if (autoFixable(lang, b[1], b[2])) fix.add(b);
                        else r.errors.add(path + " line " + lineOf(text, b[0]) + ": invalid escape sequence '\\" + (b[1] == '\n' ? "<newline>" : String.valueOf((char) b[1])) + "' in a " + name(lang)
                                + " string. " + name(lang) + " allows only " + allowedEscapes(lang) + ". Write a literal backslash as \\\\ and any other character without the backslash.");
                    }
                    if (!fix.isEmpty()) {
                        StringBuilder b = new StringBuilder(text);
                        for (int k = fix.size() - 1; k >= 0; k--) b.deleteCharAt(fix.get(k)[0]);
                        for (int[] x : fix) r.fixes.add(path + " line " + lineOf(text, x[0]) + ": replaced the invalid escape \\" + (char) x[1] + " with " + (char) x[1]);
                        text = b.toString();
                        r.fixed.put(path, text);
                    }
                }
                if (!sc.balanced()) {
                    boolean wasBad = before != null && !scan(before, lang).balanced();
                    if (!wasBad) r.errors.add(path + " is not well formed: " + sc.why() + ". Send the whole file again, complete and with every bracket closed.");
                }
                if ("gradle".equals(lang)) gradleSyntax(path, text, r);
                if (!"gradle".equals(lang)) { placeholderImports(path, text, before, r); exoLooper(path, text, r); }
                elision(path, text, before, r);
            } else if (isWorkflow(path)) {
                for (String e : yamlIssues(text)) r.errors.add(path + ": " + e);
                elision(path, text, before, r);
            } else if (path.toLowerCase(Locale.US).endsWith(".xml") && !path.contains("/build/")) {
                if (before == null || !before.equals(text)) { String e = xmlIssue(text); if (e != null) r.errors.add(path + " is not well-formed XML: " + e); }
            }
        }
        Map<String, String> all = new LinkedHashMap<>(merged == null ? changed : merged);
        all.putAll(r.fixed);
        duplicateTypes(changed.keySet(), all, r);
        robolectric(changed.keySet(), all, r);
        return r;
    }

    /** One message for the AI (and Kate) listing every error. */
    static String errorText(List<String> errors) {
        StringBuilder b = new StringBuilder("SourceBots found ").append(errors.size() == 1 ? "a build problem" : errors.size() + " build problems").append(" that would fail the build:");
        for (int k = 0; k < errors.size() && k < 8; k++) b.append("\n- ").append(errors.get(k));
        if (errors.size() > 8) b.append("\n- (and ").append(errors.size() - 8).append(" more)");
        return b.toString();
    }

    // ---------- hygiene ----------
    private static List<String> introducedLines(String before, String now) {
        Set<String> had = new HashSet<>();
        if (before != null) for (String l : before.split("\n", -1)) had.add(l.trim());
        List<String> out = new ArrayList<>();
        for (String l : now.split("\n", -1)) if (!had.contains(l.trim())) out.add(l);
        return out;
    }

    private static final Pattern PLACEHOLDER_IMPORT = Pattern.compile(
            "^\\s*(?:@testable\\s+)?import\\s+(?:static\\s+)?[^\\n]*?(\\.\\.\\.|\\bTODO\\b|\\bPLACEHOLDER\\w*|\\bYOUR_\\w+|<[^>\\n]+>|\\byour\\.package\\b|\\bcom\\.example\\.(?:placeholder|yourapp|your)\\b|\\bpath\\.to\\b)");
    private static void placeholderImports(String path, String text, String before, Result r) {
        for (String l : introducedLines(before, text)) {
            Matcher m = PLACEHOLDER_IMPORT.matcher(l);
            if (m.find()) { r.errors.add(path + ": the import '" + l.trim() + "' is a placeholder, not a real library or file. Import only things that exist in the project or its dependencies."); return; }
        }
    }

    private static final Pattern ELISION = Pattern.compile("^\\s*(?://|#|/\\*|<!--)\\s*(?:\\.\\.\\.|\u2026|\\(?\\s*(?:rest of|remaining|existing code|unchanged|same as before|other (?:code|methods|cases)))");
    private static void elision(String path, String text, String before, Result r) {
        for (String l : introducedLines(before, text)) if (ELISION.matcher(l).find()) {
            r.errors.add(path + ": the line '" + l.trim() + "' leaves out code. Write the file completely; never use '... rest of the code' markers.");
            return;
        }
    }

    private static final Pattern EXO = Pattern.compile("\\b(?:ExoPlayer\\.Builder|ExoPlayer|MediaPlayer|MediaSession|AVPlayer)\\b");
    private static final Pattern BG = Pattern.compile("Dispatchers\\.(?:IO|Default)|\\bnew\\s+Thread\\s*\\(|\\bThread\\s*\\{|Executors\\.|\\bthread\\s*\\{");
    private static final Pattern MAIN = Pattern.compile("getMainLooper|Dispatchers\\.Main|runOnUiThread|setLooper|\\.post\\s*\\(|viewModelScope|lifecycleScope|@MainActor|DispatchQueue\\.main");
    private static void exoLooper(String path, String text, Result r) {
        String l = lang(path);
        if (l == null || "swift".equals(l)) return;
        if (EXO.matcher(text).find() && BG.matcher(text).find() && !MAIN.matcher(text).find())
            r.warnings.add(path + " uses a media player together with background threads or Dispatchers.IO but never the main looper. ExoPlayer and MediaPlayer must be created and called on the main looper (Dispatchers.Main, runOnUiThread, or ExoPlayer.Builder(...).setLooper(Looper.getMainLooper())).");
    }

    // ---------- Gradle ----------
    private static void gradleSyntax(String path, String text, Result r) {
        Matcher pl = Pattern.compile("(?m)^\\s*plugins\\s*\\{").matcher(text);
        int n = 0; while (pl.find()) n++;
        if (n > 1) r.errors.add(path + " has " + n + " plugins { } blocks; Gradle allows exactly one. Merge them.");
        Matcher id = Pattern.compile("(?m)^\\s*id\\s*\\(?\\s*[\"']([^\"']+)[\"']").matcher(text);
        Set<String> seen = new HashSet<>();
        while (id.find()) if (!seen.add(id.group(1))) { r.errors.add(path + " applies the plugin '" + id.group(1) + "' twice; Gradle fails with 'plugin already requested'. Keep one."); break; }
    }

    // ---------- Robolectric ----------
    private static final String[][] SDK_JAR = {{"26", "8.0.0"}, {"27", "8.1.0"}, {"28", "9"}, {"29", "10"}, {"30", "11"}, {"31", "12"}, {"32", "12.1"}, {"33", "13"}, {"34", "14"}, {"35", "15"}, {"36", "16"}};
    private static String jarPrefix(int sdk) { for (String[] p : SDK_JAR) if (Integer.parseInt(p[0]) == sdk) return p[1]; return null; }

    /** Newest SDK a Robolectric version runs, or -1 when the version is not known (then no sdk check). */
    static int maxSdk(int major, int minor) {
        if (major != 4) return -1;
        if (minor >= 16) return 36;
        if (minor >= 14) return 35;
        if (minor >= 11) return 34;
        if (minor >= 9) return 33;
        return -1;
    }

    private static void robolectric(Set<String> changedPaths, Map<String, String> all, Result r) {
        StringBuilder gradle = new StringBuilder(), tests = new StringBuilder();
        List<String> propPaths = new ArrayList<>();
        for (Map.Entry<String, String> f : all.entrySet()) {
            String p = f.getKey().toLowerCase(Locale.US), t = f.getValue();
            if (t == null) continue;
            if (p.endsWith(".gradle") || p.endsWith(".gradle.kts") || p.endsWith("libs.versions.toml")) gradle.append(t).append('\n');
            else if (p.endsWith("robolectric.properties")) propPaths.add(f.getKey());
            else if (p.contains("/src/test/") || p.startsWith("src/test/")) tests.append(t).append('\n');
        }
        String g = gradle.toString();
        Matcher vm = Pattern.compile("org\\.robolectric:robolectric:(\\d+)\\.(\\d+)").matcher(g);
        if (!vm.find()) return;   // no Robolectric in this project
        boolean touched = false;
        for (String c : changedPaths) {
            String p = c.toLowerCase(Locale.US);
            if (p.endsWith(".gradle") || p.endsWith(".gradle.kts") || p.endsWith("robolectric.properties") || p.contains("src/test/")) { touched = true; break; }
        }
        if (!touched) return;
        int major = Integer.parseInt(vm.group(1)), minor = Integer.parseInt(vm.group(2));
        int max = maxSdk(major, minor);

        // every sdk the tests ask for
        Set<Integer> sdks = new java.util.TreeSet<>();
        String where = "robolectric.properties";
        for (String pp : propPaths) {
            Matcher m = Pattern.compile("(?m)^\\s*sdk\\s*=\\s*([0-9,\\s]+)$").matcher(all.get(pp));
            while (m.find()) for (String x : m.group(1).split("[,\\s]+")) if (!x.isEmpty()) { sdks.add(Integer.parseInt(x)); where = pp; }
        }
        Matcher cm = Pattern.compile("@Config\\s*\\([^)]*?sdk\\s*=\\s*[\\[{]?\\s*([0-9,\\s]+)").matcher(tests);
        while (cm.find()) for (String x : cm.group(1).split("[,\\s]+")) if (!x.isEmpty()) sdks.add(Integer.parseInt(x));
        if (max > 0) for (int s : sdks) if (s > max) {
            r.errors.add("Robolectric " + major + "." + minor + " runs up to SDK " + max + " but " + where + " (or @Config) asks for sdk " + s + ". Use sdk=" + max + " or upgrade Robolectric.");
            break;
        }

        // Compose UI tests under Robolectric
        String t = tests.toString();
        if (t.contains("createComposeRule") || t.contains("createAndroidComposeRule")) {
            if (!Pattern.compile("(?i)includeAndroidResources\\s*=\\s*true").matcher(g).find())
                r.errors.add("Compose UI tests run under Robolectric but the Gradle files do not set testOptions { unitTests { isIncludeAndroidResources = true } }. Without it resources and the manifest are missing and every test fails.");
            if (!g.contains("ui-test-manifest"))
                r.errors.add("Compose UI tests run under Robolectric but androidx.compose.ui:ui-test-manifest is missing. Add debugImplementation(\"androidx.compose.ui:ui-test-manifest\") or the test activity cannot be resolved.");
            if (!g.contains("ui-test-junit4"))
                r.errors.add("Compose UI tests need testImplementation(\"androidx.compose.ui:ui-test-junit4\").");
        }

        // offline mode: one jar per sdk, each in its own configuration
        if (g.contains("robolectric.offline")) {
            Matcher jm = Pattern.compile("(\\w+)\\s*\\(\\s*[\"']org\\.robolectric:android-all(?:-instrumented)?:([^\"']+)[\"']").matcher(g);
            Map<String, Set<String>> perConfig = new LinkedHashMap<>();
            Set<String> versions = new HashSet<>();
            while (jm.find()) { perConfig.computeIfAbsent(jm.group(1), k -> new java.util.LinkedHashSet<String>()).add(jm.group(2)); versions.add(jm.group(2)); }
            for (Map.Entry<String, Set<String>> e : perConfig.entrySet()) if (e.getValue().size() > 1) {
                r.errors.add("Gradle configuration '" + e.getKey() + "' holds two versions of the same Robolectric android-all jar (" + String.join(" and ", e.getValue())
                        + "). Gradle conflict resolution keeps only the newest, so the older sdk fails with IllegalArgumentException in LocalDependencyResolver. Put each jar in its own configuration (for example robolectricSdk34 and robolectricSdk35) and copy both into the dependency dir.");
                break;
            }
            for (int s : sdks) {
                String pre = jarPrefix(s);
                if (pre == null) continue;
                boolean have = false;
                for (String v : versions) if (v.startsWith(pre + "-robolectric")) { have = true; break; }
                if (!have) { r.errors.add("robolectric.offline is on but no android-all jar is declared for sdk " + s + " (needs a version starting '" + pre + "-robolectric'). Offline mode never downloads it, so the test fails with IllegalArgumentException in LocalDependencyResolver. Declare the jar or turn offline mode off."); break; }
            }
            if (!g.contains("robolectric.dependency.dir"))
                r.errors.add("robolectric.offline is on but robolectric.dependency.dir is not set; Robolectric cannot find the jars. Set systemProperty(\"robolectric.dependency.dir\", <folder with the jars>) for the Test tasks.");
        }
    }

    // ---------- duplicate type declarations ----------
    private static final Pattern SWIFT_TYPE = Pattern.compile("(?m)^(?:@\\w+(?:\\([^)\\n]*\\))?\\s+)*(?:(?:public|internal|private|fileprivate|open|final|indirect)\\s+)*(?:class|struct|enum|protocol|actor)\\s+([A-Za-z_]\\w*)");
    private static final Pattern KT_TYPE = Pattern.compile("(?m)^(?:(?:public|internal|private|data|sealed|open|abstract|enum|annotation|value|inline|fun)\\s+)*(?:class|interface|object|typealias)\\s+([A-Za-z_]\\w*)");
    private static final Pattern JAVA_TYPE = Pattern.compile("(?m)^(?:(?:public|final|abstract|sealed|strictfp)\\s+)*(?:class|interface|enum|record)\\s+([A-Za-z_]\\w*)");
    private static final Pattern PKG = Pattern.compile("(?m)^package\\s+([\\w.]+)");

    private static String sourceSet(String path) {
        Matcher m = Pattern.compile("(?:^|/)src/([A-Za-z0-9_]+)/").matcher(path);
        if (!m.find()) return "";
        String s = m.group(1);
        return s.equals("debug") || s.equals("release") ? "main" : s;
    }

    private static void duplicateTypes(Set<String> changedPaths, Map<String, String> all, Result r) {
        Map<String, List<String>> where = new LinkedHashMap<>();
        for (Map.Entry<String, String> f : all.entrySet()) {
            String path = f.getKey(), text = f.getValue(), l = lang(path);
            if (text == null || l == null || "gradle".equals(l)) continue;
            Pattern tp = "swift".equals(l) ? SWIFT_TYPE : "kotlin".equals(l) ? KT_TYPE : JAVA_TYPE;
            if (!"swift".equals(l) && !PKG.matcher(text).find() && !path.contains("src/")) continue;   // a stray file outside any source set is never compiled
            String scope;
            if ("swift".equals(l)) { String[] seg = path.split("/"); scope = seg.length > 2 ? seg[0] + "/" + seg[1] : seg.length > 1 ? seg[0] : ""; }
            else { Matcher pm = PKG.matcher(text); scope = sourceSet(path) + ":" + (pm.find() ? pm.group(1) : ""); }
            Matcher m = tp.matcher(text);
            while (m.find()) where.computeIfAbsent(("swift".equals(l) ? "swift:" : "jvm:") + scope + ":" + m.group(1), k -> new ArrayList<String>()).add(path);
        }
        for (Map.Entry<String, List<String>> e : where.entrySet()) {
            if (e.getValue().size() < 2) continue;
            boolean mine = false;
            for (String p : e.getValue()) if (changedPaths.contains(p)) mine = true;
            if (!mine) continue;
            String nm = e.getKey().substring(e.getKey().lastIndexOf(':') + 1);
            List<String> uniq = new ArrayList<>(new java.util.LinkedHashSet<>(e.getValue()));
            r.errors.add("'" + nm + "' is declared more than once (" + (uniq.size() == 1 ? uniq.get(0) + " twice" : String.join(" and ", uniq)) + "). Keep one declaration or rename one.");
            return;
        }
    }

    // ---------- XML ----------
    static String xmlIssue(String text) {
        try {
            javax.xml.parsers.DocumentBuilderFactory f = javax.xml.parsers.DocumentBuilderFactory.newInstance();
            try { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true); } catch (Exception ignored) {}
            f.setNamespaceAware(false);
            javax.xml.parsers.DocumentBuilder b = f.newDocumentBuilder();
            b.setErrorHandler(null);
            b.parse(new org.xml.sax.InputSource(new java.io.StringReader(text)));
            return null;
        } catch (org.xml.sax.SAXParseException e) {
            return "line " + e.getLineNumber() + ": " + String.valueOf(e.getMessage()).replaceAll("\\s+", " ");
        } catch (Exception e) {
            return e.getMessage() == null ? "cannot be parsed" : e.getMessage().replaceAll("\\s+", " ");
        }
    }

    // ---------- GitHub Actions YAML ----------
    private static final String EXPR_OPEN = "$" + "{{";
    private static final Pattern BLOCK_SCALAR = Pattern.compile(":\\s*[|>][+-]?\\d?\\s*(?:#.*)?$|^\\s*-\\s*[|>][+-]?\\d?\\s*(?:#.*)?$");
    private static final Pattern KEY_LINE = Pattern.compile("^(\\s*)(-\\s+)?([A-Za-z_][\\w .-]*?)\\s*:(?:\\s+(.*))?$");

    static List<String> yamlIssues(String t) {
        List<String> out = new ArrayList<>();
        String[] lines = t.replace("\r\n", "\n").split("\n", -1);
        boolean hasOn = Pattern.compile("(?m)^(?:on|\"on\"|'on')\\s*:").matcher(t).find(), hasJobs = false;
        int blockIndent = -1;
        List<Object[]> stack = new ArrayList<>();   // {indent, Set<String> keys}
        int jobsIndent = -1, jobChildIndent = -1; String job = null; boolean jobRuns = false; int jobLine = 0;
        for (int n = 0; n < lines.length; n++) {
            String line = lines[n];
            String trimmed = line.trim();
            int ind = 0; while (ind < line.length() && line.charAt(ind) == ' ') ind++;
            if (blockIndent >= 0) {
                if (trimmed.isEmpty() || ind > blockIndent) continue;
                blockIndent = -1;
            }
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            int lead = line.length() - line.replaceAll("^[ \\t]+", "").length();
            if (line.substring(0, lead).indexOf('\t') >= 0) { out.add("line " + (n + 1) + " is indented with a tab; YAML allows spaces only."); continue; }
            Matcher km = KEY_LINE.matcher(line);
            boolean isKey = km.matches();
            boolean dash = trimmed.startsWith("- ");
            int keyCol = ind + (isKey && km.group(2) != null ? km.group(2).length() : 0);
            if (BLOCK_SCALAR.matcher(line).find()) blockIndent = trimmed.matches("-\\s*[|>].*") ? ind : keyCol;
            if (isKey) {
                String key = km.group(3).trim(), val = km.group(4) == null ? "" : km.group(4).trim();
                if (ind == 0 && !dash) {
                    if (key.equals("jobs")) { hasJobs = true; jobsIndent = 0; jobChildIndent = -1; }
                    else { jobsIndent = -1; if (job != null) { if (!jobRuns) out.add("job '" + job + "' (line " + jobLine + ") has no runs-on."); job = null; } }
                }
                // duplicate keys inside one mapping
                if (dash) { while (!stack.isEmpty() && (Integer) stack.get(stack.size() - 1)[0] >= keyCol) stack.remove(stack.size() - 1); stack.add(new Object[]{keyCol, new HashSet<String>()}); }
                else { while (!stack.isEmpty() && (Integer) stack.get(stack.size() - 1)[0] > keyCol) stack.remove(stack.size() - 1); if (stack.isEmpty() || (Integer) stack.get(stack.size() - 1)[0] < keyCol) stack.add(new Object[]{keyCol, new HashSet<String>()}); }
                @SuppressWarnings("unchecked") Set<String> keys = (Set<String>) stack.get(stack.size() - 1)[1];
                if (!keys.add(key)) out.add("line " + (n + 1) + ": the key '" + key + "' appears twice in the same block; YAML refuses duplicate keys.");
                // jobs: find each job and its runs-on
                if (jobsIndent == 0 && ind > 0 && !dash) {
                    if (jobChildIndent < 0) jobChildIndent = ind;
                    if (ind == jobChildIndent) { if (job != null && !jobRuns) out.add("job '" + job + "' (line " + jobLine + ") has no runs-on."); job = key; jobRuns = false; jobLine = n + 1; }
                    else if (ind == jobChildIndent + 2 && (key.equals("runs-on") || key.equals("uses"))) jobRuns = true;
                }
                // a plain value containing a colon and a space is a YAML error
                if (!val.isEmpty()) {
                    char c0 = val.charAt(0);
                    if (c0 != '"' && c0 != '\'' && c0 != '[' && c0 != '{' && c0 != '&' && c0 != '*' && c0 != '!' && c0 != '|' && c0 != '>' && c0 != '#') {
                        String v = val.replaceAll("\\s+#.*$", "");
                        if (v.contains(": ") || v.endsWith(":")) out.add("line " + (n + 1) + ": the value '" + abbreviate(v) + "' contains a colon and a space and must be wrapped in quotes (or written as a run: | block).");
                        if (v.contains(EXPR_OPEN) && !v.contains("}}")) out.add("line " + (n + 1) + ": an expression is opened but never closed with a double closing brace.");
                    }
                }
                if (key.equals("uses") && !val.isEmpty()) {
                    String u = val.replaceAll("^[\"']|[\"']$", "").replaceAll("\\s+#.*$", "");
                    if (!u.startsWith("./") && !u.startsWith("docker://") && !u.contains("@") && !u.contains(EXPR_OPEN)) out.add("line " + (n + 1) + ": 'uses: " + u + "' needs a version, for example " + u + "@v4.");
                }
            }
        }
        if (job != null && !jobRuns) out.add("job '" + job + "' (line " + jobLine + ") has no runs-on.");
        if (!hasOn) out.add("the workflow has no 'on:' trigger.");
        if (!hasJobs) out.add("the workflow has no 'jobs:' section.");
        return out;
    }
    private static String abbreviate(String s) { return s.length() > 60 ? s.substring(0, 57) + "..." : s; }
}
