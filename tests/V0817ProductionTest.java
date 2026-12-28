package com.sourcebots.app;
import java.nio.file.*;
/** v0.8.17 production pass: spec, https-only browser, microphone for voice, CI runs the real tests, SDK 35. */
public class V0817ProductionTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    static String f(String p) throws Exception { return new String(Files.readAllBytes(Paths.get(p)), "UTF-8"); }
    public static void main(String[] x) throws Exception {
        eq(AppVersion.NAME, "0.8.17", "AppVersion.NAME");
        eq(AppVersion.CODE, 37, "AppVersion.CODE");
        eq(FeatureList.VERSION, AppVersion.NAME, "FeatureList tracks AppVersion");
        String gradle = f("app/build.gradle");
        ok(gradle.contains("compileSdk 35") && gradle.contains("targetSdk 35"), "Play-ready SDK 35");
        ok(gradle.contains("JavaVersion.VERSION_17"), "Java 17");
        ok(f("build.gradle").contains("8.7.3"), "AGP 8.7.3");
        ok(f("gradle/wrapper/gradle-wrapper.properties").contains("gradle-8.9"), "Gradle 8.9");
        String mf = f("app/src/main/AndroidManifest.xml");
        ok(mf.contains("data_extraction_rules"), "no backup / device transfer");
        ok(mf.contains("android.hardware.microphone"), "microphone feature optional");
        ok(f("app/src/main/res/values-v35/styles.xml").contains("windowOptOutEdgeToEdgeEnforcement"), "edge-to-edge opt-out is API 35 only");
        ok(!f("app/src/main/res/values/styles.xml").contains("windowOptOutEdgeToEdgeEnforcement"), "base theme has no API 35 attribute");
        String main = f("app/src/main/java/com/sourcebots/app/MainActivity.java");
        ok(main.contains("This browser is https only."), "address bar rejects http");
        ok(main.contains("if (u.startsWith(\"https://\")) return false;"), "webview https only");
        ok(!main.contains("u.startsWith(\"http://\")) return false"), "webview does not load http");
        ok(main.contains("REQ_VOICE_PERM"), "voice input asks for the microphone");
        ok(main.contains("Type a message, or use the microphone."), "empty send explained");
        ok(main.contains("Create a bot first."), "send with no bot explained");
        String vault = f("app/src/main/java/com/sourcebots/app/VaultActivity.java");
        ok(vault.contains("Screenshots stay unrestricted"), "vault copy matches standing rule");
        ok(!vault.contains("are blocked on this screen"), "vault no longer claims screenshot block");
        String http = f("app/src/main/java/com/sourcebots/app/BotHttpServer.java");
        ok(http.contains("MessageDigest.isEqual"), "runtime token compared in constant time");
        ok(http.contains("token == null || token.isEmpty()) return false"), "empty token refuses authenticated routes");
        boolean webBuilt = false, browserBuilt = false, runtimeBuilt = false, lockOk = false;
        for (FeatureList.Item it : FeatureList.ALL) {
            String blob = (it.name + " " + it.note + " " + it.api).toLowerCase();
            if (FeatureList.BUILT.equals(it.status) && blob.contains("web search") && blob.contains("duckduckgo")) webBuilt = true;
            if (FeatureList.BUILT.equals(it.status) && it.name.toLowerCase().contains("browser panel")) browserBuilt = true;
            if (FeatureList.BUILT.equals(it.status) && blob.contains("127.0.0.1:8097")) runtimeBuilt = true;
            if ("app lock".equals(it.name.toLowerCase())) {
                ok(!it.note.toLowerCase().contains("30 second"), "lock note matches LockSession");
                ok(it.note.toLowerCase().contains("unrestricted"), "lock screenshots unrestricted");
                lockOk = true;
            }
        }
        ok(webBuilt && browserBuilt && runtimeBuilt && lockOk, "FeatureList matches shipped features");
        String ci = f(".github/workflows/ci.yml");
        ok(ci.contains("tests/run.sh"), "PR CI runs the real javac tests");
        String run = f("tests/run.sh");
        ok(run.contains("V0817ProductionTest") && run.contains("LockHashTest") && run.contains("ConnSpecTest") && run.contains("PdfTextTest"), "runner covers the production suite");
        System.out.println("V0817ProductionTest PASS (" + n + " checks)");
    }
}
