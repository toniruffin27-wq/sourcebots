package com.sourcebots.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Stream;

/** v0.9.0 static contract checks: version, safety gates, GitHub branch policy, loopback-only cleartext, honest health notes. */
public class SourceBotsV090Test {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    static String f(String p) throws Exception { return new String(Files.readAllBytes(Paths.get(p)), "UTF-8"); }

    public static void main(String[] x) throws Exception {
        eq(AppVersion.NAME, "0.9.0", "version name");
        eq(AppVersion.CODE, 39, "version code");
        eq(FeatureList.VERSION, "0.9.0", "feature list version");
        String gradle = f("app/build.gradle");
        ok(gradle.contains("versionCode 39") && gradle.contains("versionName '0.9.0'"), "Gradle version aligned");

        String manifest = f("app/src/main/AndroidManifest.xml");
        ok(manifest.contains("android:networkSecurityConfig=\"@xml/network_security_config\""), "network security config wired");
        ok(!manifest.contains("usesCleartextTraffic=\"true\""), "no global cleartext");
        String net = f("app/src/main/res/xml/network_security_config.xml");
        ok(net.contains("cleartextTrafficPermitted=\"false\""), "cleartext denied by default");
        ok(net.contains(">127.0.0.1<") && net.contains(">localhost<"), "loopback cleartext only");
        ok(!net.contains("example.com") && !net.contains("sourcehub-kate"), "no remote host permits cleartext");

        String pay = f("app/src/main/java/com/sourcebots/app/PayLogic.java");
        ok(pay.contains("freshConfirmationText") && pay.contains("fresh confirmation"), "payment fresh confirmation gate exists");
        ok(pay.contains("!byTap") && pay.contains("Tap Pay now"), "scheduled payments cannot run without a fresh tap");
        String payUi = f("app/src/main/java/com/sourcebots/app/PayUi.java");
        ok(!payUi.contains("PIN prompt skipped") && !payUi.contains("Confirm skipped"), "payment UI no longer skips the PIN");
        ok(payUi.contains("PayLogic.freshConfirmationText"), "payment UI shows amount, merchant, source");

        String main = f("app/src/main/java/com/sourcebots/app/MainActivity.java");
        String auto = main.substring(main.indexOf("private boolean isAutoConn"), main.indexOf("private String sendToApp"));
        ok(!auto.contains("\"BUY\"") && !auto.contains("\"DELETE\""), "BUY and DELETE are not auto-confirmed");
        ok(main.contains("reauthAndRun(") && main.contains("confirmDeleteWithReauth(") && main.contains("AppLock.verifyForSensitive"), "delete confirmations re-authenticate");
        ok(main.contains("HandsLogic.requiresFreshConfirmation(task)"), "Hands money/delete tasks get a fresh confirmation");
        ok(!main.contains("Confirm skipped") && !main.contains("confirm skipped"), "no skipped-confirm logs remain");
        ok(main.contains("EcoIssueReporter") && main.contains("reportIssue("), "issue reporter wired into errors");
        ok(main.contains("EcosystemProtocol.intelligenceNote()"), "About page carries honest intelligence note");
        String vault = f("app/src/main/java/com/sourcebots/app/VaultActivity.java");
        ok(vault.contains("askReauth(") && vault.contains("AppLock.verifyForSensitive"), "key reads and removals re-authenticate");
        ok(!vault.contains("confirm skipped"), "vault no longer skips delete confirmation");

        String lock = f("app/src/main/java/com/sourcebots/app/AppLock.java");
        ok(lock.contains("KeyBox.putSecret(p, \"lockVerifier\"") && lock.contains("LockPolicy.hashPin"), "new lock uses Keystore-backed PBKDF2 verifier");
        ok(lock.contains("LockPolicy.onWrong") && lock.contains("LockPolicy.lockedFor"), "lockout state persisted through LockPolicy");
        String hands = f("app/src/main/java/com/sourcebots/app/HandsLogic.java");
        ok(hands.contains("requiresFreshConfirmation") && hands.contains("reply ASK before the first step"), "Hands prompt requires ASK for money or deletes");

        String gh = f("app/src/main/java/com/sourcebots/app/GitHub.java");
        ok(gh.contains("commitWork(") && gh.contains("GitHubBranchPolicy.workBranch") && gh.contains("GitHubBranchPolicy.prRequest"), "GitHub commits to work branch and opens PR");
        ok(gh.contains("commitMainExplicit(") && gh.contains("requireMainConfirmation"), "main commit requires explicit target + confirmation");
        ok(!gh.contains("/git/refs/heads/main\""), "GitHub client has no hardcoded main update");
        String buildUi = f("app/src/main/java/com/sourcebots/app/BuildUi.java");
        ok(buildUi.contains("GitHub.commitWork(") && buildUi.contains("GitHub.dispatch(prefs, r.repo, GitHub.WORKFLOW, null, change.branch)"), "build UI dispatches the work branch");
        ok(!buildUi.contains("commits to main and GitHub builds"), "review copy no longer promises direct main commits");
        ok(buildUi.contains("Issues \\u2192 Read and write") && buildUi.contains("Pull requests \\u2192 Read and write"), "PAT scopes documented in setup");
        ok(buildUi.contains("Source-Hub, great-source-ai, source-reader-ai, sourcebots and source-music"), "five target repos documented");

        String notify = f("app/src/main/java/com/sourcebots/app/EcoNotify.java");
        ok(notify.contains("source_status") && notify.contains("ecosystem_issues") && notify.contains("playback"), "shared notification channels");
        String reporter = f("app/src/main/java/com/sourcebots/app/EcoIssueReporter.java");
        ok(reporter.contains("toniruffin27-wq/Source-Hub/issues") && reporter.contains("KeyBox.getSecret(prefs, GitHub.S_TOKEN)"), "GitHub Issues outbox flusher");
        ok(!reporter.contains("android.util.Log"), "reporter never logs the token");

        String checklist = f("HARDWARE-TEST-CHECKLIST.md");
        ok(checklist.contains("Galaxy Tab A9+ 5G") && checklist.contains("Galaxy Tab 11"), "hardware checklist names both tablets");
        ok(checklist.contains("not signed off"), "checklist is honest about verification");
        ok(f("docs/ecosystem/schemas.json").contains("IssueEvent") && f("docs/ecosystem/schemas.json").contains("BuildPacket"), "shared schemas present");

        // No broken source file mentions the old no-confirm payment rule as current behavior.
        try (Stream<Path> w = Files.walk(Paths.get("app/src/main/java"))) {
            for (Path p : (Iterable<Path>) w.filter(Files::isRegularFile)::iterator) {
                String t = f(p.toString());
                ok(!t.contains("v0.8.2: the request is the confirm"), "stale no-confirm comment: " + p);
                ok(!t.contains("PIN prompt skipped (v0.8.2)"), "stale payment skip: " + p);
            }
        }
        System.out.println("SourceBotsV090Test PASS (" + n + " checks)");
    }
}
