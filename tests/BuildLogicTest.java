package com.sourcebots.app;
import java.util.*;
/** Run: javac -d /tmp/ut app/src/main/java/com/sourcebots/app/{UpdateLogic,BuildLogic,SealedBox}.java tests/BuildLogicTest.java && java -cp /tmp/ut com.sourcebots.app.BuildLogicTest */
public class BuildLogicTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got " + a + " want " + b); }
    static void throwsMsg(Runnable r, String part, String m) { n++; try { r.run(); throw new AssertionError(m + ": no exception"); } catch (IllegalArgumentException e) { if (!e.getMessage().contains(part)) throw new AssertionError(m + ": message " + e.getMessage()); } }
    public static void main(String[] x) throws Exception {
        // ---- parse step 1
        BuildLogic.Plan p1 = BuildLogic.parse("Sure!\nFILES: app/src/main/java/A.java, app/build.gradle\n");
        eq(p1.files, "[app/src/main/java/A.java, app/build.gradle]", "files line");
        BuildLogic.Plan p1b = BuildLogic.parse("FILES:\n- `app/src/main/java/A.java`\n- app/src/main/res/values/strings.xml\n");
        eq(p1b.files, "[app/src/main/java/A.java, app/src/main/res/values/strings.xml]", "files list form");
        // ---- parse step 2
        String ai = "SUMMARY:\nMakes the button green.\nYou'll see it on the main screen.\n"
                + "=== FILE: app/src/main/java/A.java\n<<<<<<< SEARCH\n    int color = RED;\n=======\n    int color = GREEN;\n>>>>>>> REPLACE\n"
                + "<<<<<<< SEARCH\nsize = 10;\n=======\nsize = 14;\n>>>>>>> REPLACE\n"
                + "=== NEWFILE: app/src/main/java/B.java\nclass B {}\n=== END\n";
        BuildLogic.Plan p = BuildLogic.parse(ai);
        eq(p.summary, "Makes the button green.\nYou'll see it on the main screen.", "summary");
        eq(p.edits.size(), 3, "3 edits");
        eq(p.edits.get(2).newFile, true, "new file");
        eq(p.edits.get(2).content, "class B {}\n", "new file content");
        BuildLogic.Plan fenced = BuildLogic.parse("```\nSUMMARY:\nx\n=== FILE: a/B.java\n<<<<<<< SEARCH\nq\n=======\nr\n>>>>>>> REPLACE\n```\n");
        eq(fenced.edits.size(), 1, "fenced ok");
        throwsMsg(() -> BuildLogic.parse("SUMMARY: x\n=== FILE: a/B.java\njust text\n"), "no SEARCH/REPLACE", "malformed block");
        // ---- apply
        Map<String, String> orig = new HashMap<>();
        orig.put("app/src/main/java/A.java", "class A {\n    int color = RED;\n    size = 10;\n}\n");
        Map<String, String> out = BuildLogic.apply(p, orig);
        eq(out.get("app/src/main/java/A.java"), "class A {\n    int color = GREEN;\n    size = 14;\n}\n", "applied");
        eq(out.containsKey("app/src/main/java/B.java"), true, "new file added");
        BuildLogic.Plan bad = BuildLogic.parse("SUMMARY: x\n=== FILE: app/src/main/java/A.java\n<<<<<<< SEARCH\nnot there\n=======\ny\n>>>>>>> REPLACE\n");
        throwsMsg(() -> BuildLogic.apply(bad, orig), "doesn't match", "no match");
        Map<String, String> dup = new HashMap<>(); dup.put("f/X.java", "a\na\n");
        throwsMsg(() -> BuildLogic.apply(BuildLogic.parse("=== FILE: f/X.java\n<<<<<<< SEARCH\na\n=======\nb\n>>>>>>> REPLACE\n"), dup), "more than one", "ambiguous");
        throwsMsg(() -> BuildLogic.apply(BuildLogic.parse("=== FILE: f/Y.java\n<<<<<<< SEARCH\na\n=======\nb\n>>>>>>> REPLACE\n"), dup), "doesn't exist", "missing file");
        eq(BuildLogic.apply(BuildLogic.parse("=== NEWFILE: .github/workflows/x.yml\nx\n=== END\n"), dup).containsKey(".github/workflows/x.yml"), true, "v0.8.7: workflow files allowed");
        throwsMsg(() -> BuildLogic.apply(BuildLogic.parse("=== NEWFILE: keystore/k.jks\nx\n=== END\n"), dup), "signing", "keystore refused");
        throwsMsg(() -> BuildLogic.apply(BuildLogic.parse("=== NEWFILE: ../etc/x\nx\n=== END\n"), dup), "Unsafe", "path traversal");
        throwsMsg(() -> BuildLogic.apply(BuildLogic.parse("=== NEWFILE: a/K.java\nString k = \"sk-or-v1-0123456789abcdef0123456789abcdef\";\n=== END\n"), dup), "key or password", "secret refused");
        eq(BuildLogic.refusePath("gradle/wrapper/gradle-wrapper.jar") != null, true, "wrapper jar refused");
        eq(BuildLogic.refusePath("gradlew") != null, true, "wrapper script refused");
        eq(BuildLogic.refusePath("app/src/main/java/A.java"), null, "normal ok");
        // ---- v0.8.5: truncated blocks are rejected, not silently accepted
        throwsMsg(() -> BuildLogic.parse("SUMMARY: x\n=== NEWFILE: app/src/main/java/a/Half.java\nclass Half {\n  void f() {\n"), "no '=== END' marker", "truncated NEWFILE (no END at all)");
        throwsMsg(() -> BuildLogic.parse("SUMMARY: x\n=== NEWFILE: a/A.java\nclass A {}\n=== NEWFILE: a/B.java\nclass B {}\n=== END\n"), "a/A.java was cut off", "NEWFILE A has no END before the next block");
        throwsMsg(() -> BuildLogic.parse("=== FILE: a/B.java\n<<<<<<< SEARCH\nq\n=======\nr\n"), "cut off inside a SEARCH/REPLACE", "open SEARCH/REPLACE block");
        eq(BuildLogic.parse("=== NEWFILE: a/A.java\nclass A {}\n=== END\ntrailing chat\n").edits.get(0).content, "class A {}\n", "content stops at END");
        eq(BuildLogic.truncation("=== NEWFILE: a/A.java\nclass A {}\n=== END\n"), null, "complete = no truncation");
        eq(BuildLogic.truncation("=== NEWFILE: a/A.java\nclass A {"), "a/A.java", "truncated path");
        // ---- v0.8.5 check of the AI's edits (format, manifest classes); v0.8.7: Kotlin/AndroidX allowed when the build enables them
        Map<String, String> repo = new HashMap<>();
        repo.put("gradle.properties", "android.useAndroidX=false\n");
        repo.put("app/src/main/java/com/x/MainActivity.java", "package com.x;\nclass MainActivity {\n    int a = 1;\n}\n");
        repo.put("app/src/main/AndroidManifest.xml", "<manifest package=\"com.x\">\n<application android:name=\".App\">\n<activity android:name=\".MainActivity\"/>\n</application>\n</manifest>\n");
        List<String> all = new ArrayList<>(Arrays.asList("gradle.properties", "app/src/main/java/com/x/MainActivity.java", "app/src/main/java/com/x/App.java", "app/src/main/AndroidManifest.xml"));
        String okEdit = "=== FILE: app/src/main/java/com/x/MainActivity.java\n<<<<<<< SEARCH\n    int a = 1;\n=======\n    int a = 2;\n>>>>>>> REPLACE\n";
        eq(BuildLogic.check(BuildLogic.parse(okEdit), repo, all).get("app/src/main/java/com/x/MainActivity.java").contains("int a = 2"), true, "valid edit passes");
        // missing SEARCH/REPLACE (whole file under FILE) -> rejected with the format hint
        throwsMsg(() -> BuildLogic.check(BuildLogic.parse("=== FILE: app/src/main/java/com/x/MainActivity.java\npackage com.x;\nclass MainActivity {}\n"), repo, all), "no SEARCH/REPLACE block", "whole file under FILE rejected");
        throwsMsg(() -> BuildLogic.check(BuildLogic.parse("=== FILE: app/src/main/java/com/x/MainActivity.java\npackage com.x;\n"), repo, all), "NEWFILE", "hint names NEWFILE");
        // SEARCH that does not match the file
        throwsMsg(() -> BuildLogic.check(BuildLogic.parse("=== FILE: app/src/main/java/com/x/MainActivity.java\n<<<<<<< SEARCH\nnot in file\n=======\nx\n>>>>>>> REPLACE\n"), repo, all), "doesn't match", "SEARCH must match");
        // Kotlin, kapt
        eq(BuildLogic.check(BuildLogic.parse("=== NEWFILE: app/src/main/java/com/x/Util.kt\nfun f() {}\n=== END\n"), repo, all).size(), 1, "v0.8.7: .kt file allowed (no Gradle file read)");
        repo.put("app/build.gradle", "plugins {\n    id 'com.android.application'\n}\ndependencies {\n}\n");
        eq(BuildLogic.check(BuildLogic.parse("=== FILE: app/build.gradle\n<<<<<<< SEARCH\n    id 'com.android.application'\n=======\n    id 'com.android.application'\n    id 'kotlin-android'\n>>>>>>> REPLACE\n"), repo, all).size(), 1, "v0.8.7: kotlin plugin allowed");
        eq(BuildLogic.check(BuildLogic.parse("=== FILE: app/build.gradle\n<<<<<<< SEARCH\ndependencies {\n=======\ndependencies {\n    kapt 'x:y:1'\n>>>>>>> REPLACE\n"), repo, all).size(), 1, "v0.8.7: kapt allowed");
        // AndroidX / Material while useAndroidX=false: a fix-it hint (turn it on in the same reply)
        throwsMsg(() -> BuildLogic.check(BuildLogic.parse("=== NEWFILE: app/src/main/java/com/x/B.java\nimport androidx.appcompat.app.AppCompatActivity;\nclass B {}\n=== END\n"), repo, all), "android.useAndroidX=false", "androidx import rejected");
        throwsMsg(() -> BuildLogic.check(BuildLogic.parse("=== NEWFILE: app/src/main/java/com/x/B.java\nimport com.google.android.material.button.MaterialButton;\nclass B {}\n=== END\n"), repo, all), "AndroidX/Material", "material rejected");
        throwsMsg(() -> BuildLogic.check(BuildLogic.parse("=== FILE: app/build.gradle\n<<<<<<< SEARCH\ndependencies {\n=======\ndependencies {\n    implementation 'androidx.core:core:1.12.0'\n>>>>>>> REPLACE\n"), repo, all), "AndroidX/Material", "androidx dependency rejected");
        eq(BuildLogic.check(BuildLogic.parse("=== FILE: gradle.properties\n<<<<<<< SEARCH\nandroid.useAndroidX=false\n=======\nandroid.useAndroidX=true\n>>>>>>> REPLACE\n"), repo, all).size(), 1, "v0.8.7: turning AndroidX on allowed");
        // an existing line that already mentions androidx is not "introduced"
        Map<String, String> old = new HashMap<>(repo); old.put("app/src/main/java/com/x/Old.java", "import androidx.foo.Bar;\nint z = 1;\n");
        eq(BuildLogic.check(BuildLogic.parse("=== FILE: app/src/main/java/com/x/Old.java\n<<<<<<< SEARCH\nimport androidx.foo.Bar;\nint z = 1;\n=======\nimport androidx.foo.Bar;\nint z = 2;\n>>>>>>> REPLACE\n"), old, all).size(), 1, "pre-existing androidx line allowed");
        // with AndroidX already on, it is allowed
        Map<String, String> axOn = new HashMap<>(repo); axOn.put("gradle.properties", "android.useAndroidX=true\n");
        eq(BuildLogic.check(BuildLogic.parse("=== NEWFILE: app/src/main/java/com/x/B.java\nimport androidx.core.app.X;\nclass B {}\n=== END\n"), axOn, all).size(), 1, "androidx ok when enabled");
        // manifest classes: missing class caught, supplying it (existing or new file) passes
        String addSvc = "=== FILE: app/src/main/AndroidManifest.xml\n<<<<<<< SEARCH\n</application>\n=======\n<service android:name=\".PlayService\"/>\n<receiver android:name=\"com.x.BootReceiver\"/>\n</application>\n>>>>>>> REPLACE\n";
        throwsMsg(() -> BuildLogic.check(BuildLogic.parse(addSvc), repo, all), "declares .PlayService", "manifest class missing");
        eq(BuildLogic.check(BuildLogic.parse(addSvc + "=== NEWFILE: app/src/main/java/com/x/PlayService.java\npackage com.x;\nclass PlayService {}\n=== END\n=== NEWFILE: app/src/main/java/com/x/BootReceiver.java\npackage com.x;\nclass BootReceiver {}\n=== END\n"), repo, all).size(), 3, "classes supplied as new files pass");
        all.add("app/src/main/java/com/x/PlayService.java"); all.add("app/src/main/java/com/x/BootReceiver.java");
        eq(BuildLogic.check(BuildLogic.parse(addSvc), repo, all).size(), 1, "classes already in the repo pass");
        eq(BuildLogic.check(BuildLogic.parse(addSvc), repo, null).size(), 1, "manifest check skipped when the repo list is unknown");
        eq(BuildLogic.missingComponents(repo.get("app/src/main/AndroidManifest.xml"), "com.x", Arrays.asList("app/src/main/java/com/x/MainActivity.java")).toString(), "[.App]", "missing Application class found");
        eq(BuildLogic.missingComponents("<manifest><application><activity android:name=\"androidx.foo.Lib\"/></application></manifest>", "com.x", new ArrayList<String>()).size(), 0, "library classes ignored");
        // retry prompt carries the exact error
        eq(BuildLogic.retryPrompt("The AI's change for a/B.java has no SEARCH/REPLACE block.").contains("exactly this error:\nThe AI's change for a/B.java has no SEARCH/REPLACE block."), true, "retry prompt quotes the error");
        eq(BuildLogic.retryPrompt("The AI's new file a/A.java was cut off: x").contains("smaller"), true, "truncation retry asks for a smaller first version");
        // ---- versions
        String g = "android {\n  defaultConfig {\n    versionCode 21\n    versionName '1.0.5'\n  }\n}\n";
        eq(BuildLogic.versionCode(g), 21, "vc");
        eq(BuildLogic.versionName(g), "1.0.5", "vn");
        String b = BuildLogic.bump(g, 0);
        eq(BuildLogic.versionCode(b), 22, "bumped vc"); eq(BuildLogic.versionName(b), "1.0.6", "bumped vn");
        eq(BuildLogic.versionCode(BuildLogic.bump(g, 30)), 31, "bump above installed");
        eq(BuildLogic.bumpName("0.1.9"), "0.1.10", "0.1.9"); eq(BuildLogic.bumpName("0.6"), "0.7", "0.6"); eq(BuildLogic.bumpName("1.0-beta"), "1.1-beta", "suffix");
        eq(BuildLogic.versionName("versionName \"2.3\""), "2.3", "double quotes");
        eq(BuildLogic.tag("1.0.6", 4), "v1.0.6-4", "tag");
        // ---- diff
        String d = BuildLogic.diff("A.java", "a\nb\nc\nd\ne\n", "a\nb\nC\nd\ne\nf\n");
        eq(d.contains("- c\n") && d.contains("+ C\n") && d.contains("+ f\n"), true, "diff lines");
        eq(Arrays.toString(BuildLogic.counts(d)), "[2, 1]", "counts");
        eq(BuildLogic.diff("N.java", null, "x\n").startsWith("+++ new file N.java"), true, "new file diff");
        eq(BuildLogic.diff("S.java", "same\n", "same\n").contains("(no change)"), true, "no change");
        StringBuilder big1 = new StringBuilder(), big2 = new StringBuilder();
        for (int i = 0; i < 3000; i++) { big1.append("line ").append(i).append('\n'); big2.append(i == 1500 ? "CHANGED\n" : "line " + i + "\n"); }
        eq(Arrays.toString(BuildLogic.counts(BuildLogic.diff("Big.java", big1.toString(), big2.toString()))), "[1, 1]", "big file diff trims");
        // ---- models
        eq(BuildLogic.refuseModel(BuildLogic.DEFAULT_CODE_MODEL), null, "default (auto free) ok");
        eq(BuildLogic.refuseModel("google/gemma-4-31b-it:free"), null, "free ok");
        eq(BuildLogic.refuseModel("~recursive/flint-latest:free"), null, "tilde free ok");
        eq(BuildLogic.refuseModel("anthropic/claude-sonnet-4.5") != null, true, "paid refused by default");
        eq(BuildLogic.refuseModel("anthropic/claude-sonnet-4.5", true), null, "paid ok when Kate allows");
        eq(BuildLogic.refuseModel("x-ai/some-model:free", true) != null, true, "blocked vendor even free/paid");
        eq(BuildLogic.pickFree(Arrays.asList("a/b", "x-ai/thing:free", "google/gemma-4-31b-it:free", "nvidia/nemotron-3-ultra-550b-a55b:free"), true), "nvidia/nemotron-3-ultra-550b-a55b:free", "pick for code");
        eq(BuildLogic.pickFree(Arrays.asList("a/b", "google/gemma-4-31b-it:free", "nvidia/nemotron-3-ultra-550b-a55b:free"), false), "google/gemma-4-31b-it:free", "pick for chat");
        eq(BuildLogic.pickFree(Arrays.asList("a/b", "x-ai/thing:free"), false), null, "nothing free allowed");
        eq(BuildLogic.shouldFallBack(429) && BuildLogic.shouldFallBack(503) && !BuildLogic.shouldFallBack(401), true, "fallback codes");
        eq(BuildLogic.refuseModel("x-ai/some-model") != null, true, "blocked vendor");
        eq(BuildLogic.refuseModel("openrouter/auto") != null, true, "auto refused");
        eq(BuildLogic.refuseModel("nonsense") != null, true, "malformed");
        eq(BuildLogic.mentionsGrok("label = \"Grok helper\""), true, "mention found");
        eq(BuildLogic.mentionsGrok("int maxai = 1;"), false, "substring ok");
        // ---- GitHub words / names
        eq(BuildLogic.runWords("queued", ""), "Waiting for a GitHub build machine\u2026", "queued");
        eq(BuildLogic.runWords("completed", "success"), "Build finished.", "success");
        eq(BuildLogic.runWords("completed", "failure"), "Build failed (failure).", "failure");
        eq(BuildLogic.repoName("https://github.com/toniruffin27-wq/sevz.git"), "toniruffin27-wq/sevz", "repo from url");
        eq(BuildLogic.repoName("toniruffin27-wq/great-source-ai"), "toniruffin27-wq/great-source-ai", "repo plain");
        eq(BuildLogic.logTail("2026-12-05T09:00:00.1234567Z hello\ntoken ghp_abcdefghijklmnopqrstuvwxyz0123456789\n", 5).contains("***"), true, "log masks tokens");
        eq(BuildLogic.slug("  My Cool App! "), "my-cool-app", "slug");
        eq(BuildLogic.packageFor("My Cool App"), "com.sourcebots.gen.mycoolapp", "package");
        eq(BuildLogic.packageFor("3D Viewer"), "com.sourcebots.gen.app3dviewer", "package digit");
        eq(BuildLogic.refuseAppName("Sevz", null) != null, true, "reserved name");
        eq(BuildLogic.refuseAppName("x", null) != null, true, "too short");
        eq(BuildLogic.refuseAppName("Shop", Arrays.asList("toniruffin27-wq/shop")) != null, true, "exists");
        eq(BuildLogic.refuseAppName("Shop", new ArrayList<>()), null, "ok name");
        eq(BuildLogic.appProps("APP_ID=com.sourcebots.template\nAPP_NAME=Template\n", "Shop", "com.sourcebots.gen.shop"), "APP_ID=com.sourcebots.gen.shop\nAPP_NAME=Shop\n", "props");
        eq(BuildLogic.listable("app/src/main/cpp/llama.cpp/src/llama.cpp"), false, "no engine sources");
        eq(BuildLogic.listable("app/src/main/java/com/x/Main.java"), true, "java listable");
        eq(BuildLogic.listable("keystore/debug.keystore.backup"), false, "keystore hidden");
        // ---- verification (shared with Updates)
        String C = UpdateLogic.CERT_GSAI_SEVZ;
        UpdateLogic.App newApp = new UpdateLogic.App("Shop", "com.sourcebots.gen.shop", "", "abcd", "");
        eq(UpdateLogic.refuse(newApp, "com.sourcebots.gen.shop", "abcd", 2, "abcd", 1), null, "pinned ok");
        eq(UpdateLogic.refuse(newApp, "com.sourcebots.gen.shop", C, 2, "abcd", 1) != null, true, "pinned mismatch");
        eq(UpdateLogic.refuse(UpdateLogic.app("com.unfiltered.chat"), "com.unfiltered.chat", C, 21, C, 22) != null, true, "downgrade refused");
        // ---- sealed box: fixed vector checked against libsodium (PyNaCl) and X25519/BLAKE2b known answers
        byte[] sk = new byte[32]; for (int i = 0; i < 32; i++) sk[i] = (byte) i;
        byte[] pk = new byte[32]; SealedBox.scalarmultBase(pk, sk);
        eq(java.util.Base64.getEncoder().encodeToString(pk), "j0DFrbaPJWJK5bIU6nZ6bslNgp09e14a0bpvPiE4KF8=", "x25519 public key");
        byte[] esk = new byte[32]; for (int i = 0; i < 32; i++) esk[i] = (byte) (i * 7 + 1);
        eq(java.util.Base64.getEncoder().encodeToString(SealedBox.seal("kate-secret-123".getBytes("UTF-8"), pk, esk)),
                "yP7Kgb4ZbN8sreq/E8SQPXYy3OSVWqaLbl2a3vVOJhbpBViCDKyu7uH4bu8p1GiAdAOOOuzov0fiVIw+oTEQ", "sealed box vector (opens with libsodium)");
        eq(UpdateLogic.hex(SealedBox.blake2b("abc".getBytes("UTF-8"), 64)),
                "ba80a53f981c4d0d6a2797b69f12f6e94c212f14685ac4b74b12bb6fdbffa2d17d87c5392aab792dc252d5de4533cc9518d38aa8dbf1925ab92386edd4009923", "blake2b-512 abc");
        byte[] rfcK = hexb("a546e36bf0527c9d3b16154b82465edd62144c0ac1fc5a18506a2244ba449ac4"), rfcU = hexb("e6db6867583030db3594c1a424b15f7c726624ec26b3353b10a903a6d0ab1c4c"), q = new byte[32];
        SealedBox.scalarmult(q, rfcK, rfcU);
        eq(UpdateLogic.hex(q), "c3da55379de9c6908e94ea4df28d084f32eccf03491c71f754b4075577a28552", "RFC 7748 X25519 vector");
        System.out.println("BuildLogicTest PASS " + n + " checks");
    }
    static byte[] hexb(String s) { byte[] b = new byte[s.length() / 2]; for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16); return b; }
}
