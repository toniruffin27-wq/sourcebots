package com.sourcebots.app;

import java.util.*;

/** Run: javac -d /tmp/ut app/src/main/java/com/sourcebots/app/{UpdateLogic,BuildLogic,BuildGuard}.java tests/BuildGuardTest.java && java -cp /tmp/ut com.sourcebots.app.BuildGuardTest */
public class BuildGuardTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got " + a + " want " + b); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    static boolean any(List<String> l, String part) { for (String s : l) if (s.contains(part)) return true; return false; }
    static Map<String, String> map(String... kv) { Map<String, String> m = new LinkedHashMap<>(); for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]); return m; }
    static BuildGuard.Result run(Map<String, String> changed) { return BuildGuard.inspect(changed, new HashMap<String, String>(), changed); }
    static BuildGuard.Result run(Map<String, String> changed, Map<String, String> merged) { return BuildGuard.inspect(changed, new HashMap<String, String>(), merged); }

    public static void main(String[] x) throws Exception {
        // ---- Swift escapes: the exact Source Music failure (Policy.swift: invalid escape sequence in literal)
        String bad = "import Foundation\nenum Policy {\n    static let page = \"<html><script>x</script>\"\n    static let tail = \"<\\/script>\"\n    static let other = \"a<\\/b>\"\n}\n";
        BuildGuard.Scan sc = BuildGuard.scan(bad, "swift");
        eq(sc.bad.size(), 2, "two bad escapes found");
        eq(BuildGuard.lineOf(bad, sc.bad.get(0)[0]), 4, "first on line 4");
        BuildGuard.Result r = run(map("SourceMusic/Compliance/Policy.swift", bad));
        eq(r.errors.size(), 0, "no errors, repaired");
        eq(r.fixes.size(), 2, "two repairs");
        ok(r.fixed.get("SourceMusic/Compliance/Policy.swift").contains("\"</script>\""), "slash escape removed");
        ok(!r.fixed.get("SourceMusic/Compliance/Policy.swift").contains("\\/"), "no \\/ left");
        eq(BuildGuard.scan(r.fixed.get("SourceMusic/Compliance/Policy.swift"), "swift").bad.size(), 0, "repaired file is clean");
        // valid Swift is left alone
        String good = "let a = \"\\(name) \\u{1F600} \\\\ \\\" \\t \\n \\0\"\nlet r = #\"\\/ and \\d+ stay\"#\nlet m = \"\"\"\n  line \\\n  next {\n  \"\"\"\nlet s = \"\\(f(\"x\")) {\"\n// comment with \\/ and { unbalanced\n/* block /* nested */ \\/ */\n";
        BuildGuard.Scan g = BuildGuard.scan(good, "swift");
        eq(g.bad.size(), 0, "valid Swift has no bad escapes");
        ok(g.balanced(), "valid Swift balanced");
        eq(BuildGuard.scan("let s = \"\\(f(\"a\\/b\"))\"\n", "swift").bad.size(), 1, "bad escape inside an interpolation found");
        eq(BuildGuard.scan("let m = \"\"\"\n<\\/script>\n\"\"\"\n", "swift").bad.size(), 1, "bad escape in multi-line string found");
        // a regex-style escape cannot be repaired automatically: exact error
        BuildGuard.Result re = run(map("A/B/Rx.swift", "let p = \"\\d+\\.x\"\n"));
        eq(re.errors.size(), 2, "two unfixable escapes");
        ok(re.errors.get(0).contains("Rx.swift line 1") && re.errors.get(0).contains("invalid escape sequence '\\d'"), "error names file, line and escape");
        eq(re.fixed.size(), 0, "nothing repaired when unfixable");

        // ---- brackets / unterminated strings
        BuildGuard.Result ub = run(map("A/B/V.swift", "struct V {\n  func f() {\n  }\n"));
        ok(any(ub.errors, "unclosed {"), "unclosed brace reported");
        ok(any(run(map("A/B/V.kt", "fun f() { val s = \"abc\n}\n")).errors, "never closed"), "unterminated string reported");
        ok(run(map("A/B/V.kt", "fun f() { val s = \"{\u0024{a}}\"; val c = '{'; val raw = \"\"\"\\d {\"\"\" }\n")).errors.isEmpty(), "braces inside strings and chars ignored");
        Map<String, String> was = map("A/B/Old.java", "class Old { void f() {\n");
        ok(BuildGuard.inspect(map("A/B/Old.java", "class Old { void f() {\n int x;\n"), was, was).errors.isEmpty(), "an already broken file is not blamed again");

        // ---- Kotlin and Java escapes
        BuildGuard.Result kt = run(map("app/src/main/java/a/K.kt", "package a\nval u = \"<\\/b>\"\nval ok = \"\\$x \\u00e9 \\\\\"\nval re = \"\\.x\"\nval raw = \"\"\"\\d\"\"\"\nval ch = '\\/'\n"));
        eq(kt.fixes.size(), 2, "Kotlin: \\/ in a string and a char repaired");
        ok(any(kt.errors, "invalid escape sequence '\\.'"), "Kotlin regex escape reported");
        BuildGuard.Result jv = run(map("app/src/main/java/a/J.java", "package a;\nclass J { String a = \"<\\/b>\"; String b = \"\\d\"; String c = \"\\n\\t\\u00e9\\0\"; }\n"));
        eq(jv.fixes.size(), 1, "Java: \\/ repaired");
        ok(any(jv.errors, "Java string"), "Java \\d reported");

        // ---- Robolectric: the Source Music Android CI failure
        String offline1 = "dependencies {\n    testImplementation(\"org.robolectric:robolectric:4.14.1\")\n    testImplementation(\"androidx.compose.ui:ui-test-junit4\")\n    debugImplementation(\"androidx.compose.ui:ui-test-manifest\")\n}\n"
                + "android { testOptions { unitTests.isIncludeAndroidResources = true } }\n"
                + "val robolectricRuntime: Configuration by configurations.creating { isTransitive = false }\n"
                + "dependencies {\n    robolectricRuntime(\"org.robolectric:android-all-instrumented:14-robolectric-10818077-i7\")\n    robolectricRuntime(\"org.robolectric:android-all-instrumented:15-robolectric-12650502-i7\")\n}\n"
                + "tasks.withType<Test>().configureEach { systemProperty(\"robolectric.offline\", \"true\"); systemProperty(\"robolectric.dependency.dir\", \"x\") }\n";
        Map<String, String> files = map("app/build.gradle.kts", offline1, "app/src/test/resources/robolectric.properties", "sdk=34\n");
        BuildGuard.Result rb = run(files);
        ok(any(rb.errors, "two versions of the same Robolectric android-all jar"), "two versions in one configuration rejected");
        ok(any(rb.errors, "LocalDependencyResolver"), "error names the failure seen on CI");
        String offline2 = offline1.replace("robolectricRuntime(\"org.robolectric:android-all-instrumented:15", "robolectricSdk35(\"org.robolectric:android-all-instrumented:15")
                .replace("val robolectricRuntime: Configuration", "val robolectricSdk35: Configuration by configurations.creating { isTransitive = false }\nval robolectricRuntime: Configuration");
        eq(run(map("app/build.gradle.kts", offline2, "app/src/test/resources/robolectric.properties", "sdk=34\n")).errors.size(), 0, "one jar per configuration passes");
        ok(any(run(map("app/build.gradle.kts", offline2, "app/src/test/resources/robolectric.properties", "sdk=33\n")).errors, "no android-all jar is declared for sdk 33"), "offline sdk without jar rejected");
        ok(any(run(map("app/build.gradle.kts", offline2, "app/src/test/resources/robolectric.properties", "sdk=36\n")).errors, "runs up to SDK 35"), "sdk newer than Robolectric rejected");
        eq(BuildGuard.maxSdk(4, 14), 35, "4.14 max sdk");
        eq(BuildGuard.maxSdk(4, 13), 34, "4.13 max sdk");
        String online = "dependencies { testImplementation(\"org.robolectric:robolectric:4.14.1\") }\n";
        eq(run(map("app/build.gradle.kts", online, "app/src/test/resources/robolectric.properties", "sdk=35\n")).errors.size(), 0, "online mode with a supported sdk passes");
        String composeTest = "import androidx.compose.ui.test.junit4.createComposeRule\nclass UiTest { @get:Rule val rule = createComposeRule() }\n";
        BuildGuard.Result cr = run(map("app/build.gradle.kts", online, "app/src/test/java/a/UiTest.kt", "package a\n" + composeTest));
        ok(any(cr.errors, "isIncludeAndroidResources") && any(cr.errors, "ui-test-manifest") && any(cr.errors, "ui-test-junit4"), "Compose test set-up requirements reported");
        eq(run(map("app/build.gradle.kts", online + "android { testOptions { unitTests { isIncludeAndroidResources = true } } }\ndependencies { debugImplementation(\"androidx.compose.ui:ui-test-manifest\"); testImplementation(\"androidx.compose.ui:ui-test-junit4\") }\n", "app/src/test/java/a/UiTest.kt", "package a\n" + composeTest)).errors.size(), 0, "complete Compose test set-up passes");

        // ---- Gradle syntax
        ok(any(run(map("app/build.gradle", "plugins { id 'com.android.application' }\nandroid {\n")).errors, "unclosed {"), "unclosed Gradle block");
        ok(any(run(map("build.gradle.kts", "plugins { id(\"a\") }\nplugins { id(\"b\") }\n")).errors, "plugins { } blocks"), "two plugins blocks");
        ok(any(run(map("build.gradle.kts", "plugins {\n id(\"a\")\n id(\"a\")\n}\n")).errors, "twice"), "duplicate plugin id");
        eq(run(map("app/build.gradle", "android { compileSdkVersion 35 }\ndependencies { implementation \"x:y:\u0024{v}\"; implementation 'a:b:1' }\n")).errors.size(), 0, "valid Groovy passes");

        // ---- GitHub Actions YAML
        String yml = "name: CI\non:\n  push:\n    branches: [main]\njobs:\n  build:\n    runs-on: ubuntu-latest\n    steps:\n      - uses: actions/checkout@v4\n      - name: Test\n        run: |\n          echo \"a: b\"\n          ./gradlew test\n  ios:\n    runs-on: macos-latest\n    steps:\n      - run: xcodebuild -version\n";
        eq(BuildGuard.yamlIssues(yml).size(), 0, "valid workflow passes: " + BuildGuard.yamlIssues(yml));
        ok(BuildGuard.yamlIssues(yml.replace("    runs-on: macos-latest\n", "")).toString().contains("job 'ios'"), "job without runs-on");
        ok(BuildGuard.yamlIssues(yml.replace("actions/checkout@v4", "actions/checkout")).toString().contains("needs a version"), "uses without version");
        ok(BuildGuard.yamlIssues(yml.replace("      - run: xcodebuild -version", "      - run: echo \"a: b\"")).toString().contains("wrapped in quotes"), "plain value with colon-space");
        ok(BuildGuard.yamlIssues(yml.replace("    steps:\n      - uses", "\tsteps:\n      - uses")).toString().contains("tab"), "tab indentation");
        ok(BuildGuard.yamlIssues(yml.replace("name: CI\n", "name: CI\nname: Again\n")).toString().contains("appears twice"), "duplicate key");
        ok(BuildGuard.yamlIssues("name: x\njobs:\n  a:\n    runs-on: x\n").toString().contains("no 'on:'"), "missing on");
        ok(BuildGuard.yamlIssues(yml.replace("on:\n  push:", "\"on\":\n  push:")).isEmpty(), "quoted on accepted");
        BuildGuard.Result wf = run(map(".github/workflows/ci.yml", yml.replace("actions/checkout@v4", "actions/checkout")));
        ok(any(wf.errors, ".github/workflows/ci.yml"), "workflow errors name the file");

        // ---- hygiene
        ok(any(run(map("a/b/V.swift", "import YOUR_PACKAGE\nstruct V {}\n")).errors, "placeholder"), "placeholder import (Swift)");
        ok(any(run(map("app/src/main/java/a/K.kt", "package a\nimport com.example.placeholder.Thing\nclass K\n")).errors, "placeholder"), "placeholder import (Kotlin)");
        eq(run(map("app/src/main/java/a/K.kt", "package a\nimport androidx.compose.runtime.Composable\nclass K\n")).errors.size(), 0, "real import passes");
        ok(any(run(map("app/src/main/java/a/K.kt", "package a\nclass K {\n    // ... rest of the code\n}\n")).errors, "leaves out code"), "elision marker");
        ok(any(run(map("res/layout/a.xml", "<a><b></a>")).errors, "not well-formed XML"), "malformed XML");
        eq(run(map("res/layout/a.xml", "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<a xmlns:android=\"http://schemas.android.com/apk/res/android\" android:id=\"@+id/x\"><b/></a>")).errors.size(), 0, "valid XML");
        Map<String, String> dups = map("ios/App/A.swift", "struct Track {}\n", "ios/App/B.swift", "struct Track {\n  var x = 1\n}\n");
        ok(any(run(dups).errors, "'Track' is declared more than once"), "duplicate Swift type across files");
        eq(run(map("ios/App/A.swift", "struct Box { struct Track {} }\n", "ios/App/B.swift", "struct Other { struct Track {} }\n")).errors.size(), 0, "nested types of the same name are fine");
        eq(run(map("ios/App/A.swift", "struct Track {}\n", "ios/AppTests/B.swift", "struct Track {}\n")).errors.size(), 0, "different Swift targets are fine");
        ok(any(run(map("app/src/main/java/a/A.kt", "package a\nclass Q\n", "app/src/main/java/a/B.kt", "package a\nclass Q\n")).errors, "'Q' is declared more than once"), "duplicate Kotlin class in one package");
        eq(run(map("app/src/main/java/a/A.kt", "package a\nclass Q\n", "app/src/main/java/b/B.kt", "package b\nclass Q\n")).errors.size(), 0, "same name in another package is fine");
        eq(run(map("app/src/main/java/a/A.kt", "package a\nclass Q\n", "app/src/test/java/a/B.kt", "package a\nclass Q\n")).errors.size(), 0, "main and test source sets are separate");

        // ---- ExoPlayer main looper (warning only)
        BuildGuard.Result ex = run(map("app/src/main/java/a/P.kt", "package a\nclass P { val p = ExoPlayer.Builder(c).build(); fun go() = GlobalScope.launch(Dispatchers.IO) { p.play() } }\n"));
        eq(ex.errors.size(), 0, "no error for a media player on a background thread");
        ok(any(ex.warnings, "main looper"), "warning for a media player on a background thread");
        eq(run(map("app/src/main/java/a/P.kt", "package a\nclass P { val p = ExoPlayer.Builder(c).setLooper(Looper.getMainLooper()).build(); fun go() = GlobalScope.launch(Dispatchers.IO) { } }\n")).warnings.size(), 0, "main looper present: no warning");

        // ---- through BuildLogic.check: repaired, summarised, or rejected before anything is committed
        String ai = "SUMMARY:\nAdds the policy page.\n=== NEWFILE: ios/App/Policy.swift\nenum Policy { static let t = \"<\\/script>\" }\n=== END\n";
        BuildLogic.Plan plan = BuildLogic.parse(ai);
        Map<String, String> out = BuildLogic.check(plan, new HashMap<String, String>(), null);
        eq(out.get("ios/App/Policy.swift"), "enum Policy { static let t = \"</script>\" }\n", "check() repaired the file");
        ok(plan.summary.contains("SourceBots repaired 1 thing") && plan.summary.contains("Policy.swift line 1"), "summary tells Kate what was repaired");
        BuildLogic.Plan bad2 = BuildLogic.parse("SUMMARY:\nx\n=== NEWFILE: ios/App/Q.swift\nstruct Q {\n=== END\n");
        try { BuildLogic.check(bad2, new HashMap<String, String>(), null); throw new AssertionError("no exception"); }
        catch (IllegalArgumentException e) { ok(e.getMessage().contains("build problem") && e.getMessage().contains("unclosed {"), "check() rejects with a fix-it message: " + e.getMessage()); n++; }
        BuildLogic.Plan fine = BuildLogic.parse("SUMMARY:\nx\n=== NEWFILE: ios/App/Ok.swift\nstruct Ok { let s = \"\\(1)\" }\n=== END\n");
        eq(BuildLogic.check(fine, new HashMap<String, String>(), null).get("ios/App/Ok.swift"), "struct Ok { let s = \"\\(1)\" }\n", "a clean file is untouched");
        eq(fine.summary, "x", "no note when nothing was repaired");

        // ---- the rules the AI is told
        ok(BuildGuard.RULES.contains("Robolectric") && BuildGuard.RULES.contains("LocalDependencyResolver") && BuildGuard.RULES.contains("main looper") && BuildGuard.RULES.contains("\\/"), "rules cover Swift escapes, Robolectric and the main looper");
        ok(CodeAi_rulesIncludeGuard(), "code AI is given the build-safety rules");
        System.out.println("BuildGuardTest OK (" + n + " checks)");
    }

    /** CodeAi needs Android classes, so read its source instead of loading it. */
    static boolean CodeAi_rulesIncludeGuard() throws Exception {
        String s = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/main/java/com/sourcebots/app/CodeAi.java")), "UTF-8");
        return s.contains("BuildGuard.RULES");
    }
}
