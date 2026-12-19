package com.sourcebots.app;

import java.util.LinkedHashMap;
import java.util.Map;

/** Unit tests for v0.8.13 SelfHealingCi loop. */
public class SelfHealingCiTest {
    static int n = 0;
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }

    public static void main(String[] args) throws Exception {
        // 1. Diagnose classic line 11 / exit code 1 + javac file not found
        String line11Log = "tests/r029/run.sh: line 11: error: file not found: app/src/main/java/com/sourceai/sevz/GenPolicy.java\nUsage: javac <options> <source files>\nError: Process completed with exit code 1.";
        SelfHealingCi.Diagnosis d1 = SelfHealingCi.diagnose(line11Log, 1);
        eq(d1.category, SelfHealingCi.Category.LINE11_EXIT_CODE_1, "line 11 category");
        eq(d1.exitCode, 1, "exit code 1");
        ok(d1.file.endsWith("GenPolicy.java"), "traced missing file");
        ok(d1.deterministicallyFixable, "deterministically fixable");

        // 2. Deterministic fix strips '|| true' after javac, adds defaults.run.shell: bash & set -euo pipefail, removes missing file
        Map<String, String> files = new LinkedHashMap<>();
        files.put(".github/workflows/build.yml", "name: Build\njobs:\n  build:\n    runs-on: ubuntu-latest\n    steps:\n      - run: |\n          javac app/src/main/java/com/sourceai/sevz/GenPolicy.java | grep -v warn || true\n");
        files.put("tests/run.sh", "#!/bin/sh\njavac Foo.java | grep -v note || true\n");
        Map<String, String> fixed = SelfHealingCi.applyDeterministicFixes(files, d1);
        ok(fixed.containsKey(".github/workflows/build.yml"), "workflow repaired");
        String fixedYml = fixed.get(".github/workflows/build.yml");
        ok(fixedYml.contains("shell: bash"), "added defaults.run.shell: bash");
        ok(fixedYml.contains("set -euo pipefail"), "added set -euo pipefail");
        ok(!fixedYml.contains("|| true"), "removed || true after javac");
        ok(!fixedYml.contains("GenPolicy.java"), "removed missing file ref");
        ok(fixed.get("tests/run.sh").contains("set -euo pipefail") && !fixed.get("tests/run.sh").contains("|| true"), "shell script hardened");

        // 3. Diagnose javac compile error, ClassNotFoundException, Gradle dependency, Gradle task, YAML, signing, test assertion
        SelfHealingCi.Diagnosis dComp = SelfHealingCi.diagnose("app/src/main/java/Foo.java:49: error: ';' expected", 1);
        eq(dComp.category, SelfHealingCi.Category.JAVAC_COMPILE_ERROR, "compile error category");
        eq(dComp.line, 49, "compile error line");

        SelfHealingCi.Diagnosis dCnf = SelfHealingCi.diagnose("Exception in thread main java.lang.ClassNotFoundException: com.example.Test", 1);
        eq(dCnf.category, SelfHealingCi.Category.CLASS_NOT_FOUND, "CNF category");

        SelfHealingCi.Diagnosis dDep = SelfHealingCi.diagnose("Could not resolve com.example:lib:9.9.9", 1);
        eq(dDep.category, SelfHealingCi.Category.GRADLE_DEPENDENCY, "dep category");

        SelfHealingCi.Diagnosis dTask = SelfHealingCi.diagnose("Execution failed for task ':app:compileReleaseJavaWithJavac'.", 1);
        eq(dTask.category, SelfHealingCi.Category.GRADLE_TASK_FAILED, "task category");

        SelfHealingCi.Diagnosis dSign = SelfHealingCi.diagnose("::error::SIGNING_KEYSTORE_B64 secret missing", 1);
        eq(dSign.category, SelfHealingCi.Category.SIGNING_ERROR, "signing category");

        SelfHealingCi.Diagnosis dAssert = SelfHealingCi.diagnose("java.lang.AssertionError: bad color", 1);
        eq(dAssert.category, SelfHealingCi.Category.TEST_ASSERTION, "assertion category");

        // 4. Loop self-heals on attempt 3 after two failures
        final boolean[] healedState = {false, false};
        SelfHealingCi.LoopResult resOk = SelfHealingCi.runLoop(attempt -> {
            if (attempt == 1) return new SelfHealingCi.RunOutcome(1, line11Log, "");
            if (attempt == 2) return new SelfHealingCi.RunOutcome(1, "app/src/main/java/Foo.java:12: error: cannot find symbol", "");
            return new SelfHealingCi.RunOutcome(0, "BUILD SUCCESSFUL", "SourceBots-v0.8.13.apk");
        }, (diag, attempt) -> {
            healedState[attempt - 1] = true;
            return "Applied fix for " + diag.category;
        }, 5);
        ok(resOk.passed, "loop healed to green");
        eq(resOk.attemptsUsed, 3, "used 3 attempts");
        eq(resOk.artifactRef, "SourceBots-v0.8.13.apk", "returned verified artifact");
        ok(healedState[0] && healedState[1], "fixer ran twice");

        // 5. Loop refuses to deliver a broken build when still failing after max attempts (Strict Rule #1)
        SelfHealingCi.LoopResult resFail = SelfHealingCi.runLoop(
            attempt -> new SelfHealingCi.RunOutcome(1, "Error: Process completed with exit code 1", ""),
            (diag, attempt) -> "Tried fix " + attempt,
            3
        );
        ok(!resFail.passed, "refuses broken build");
        eq(resFail.artifactRef, "", "no broken artifact returned");
        ok(resFail.finalMessage.contains("Refused delivery"), "explicit Strict Rule #1 refusal");

        System.out.println("SelfHealingCiTest OK " + n + " checks");
    }
}
