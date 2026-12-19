package com.sourcebots.app;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v0.8.13: Autonomous Self-Healing CI loop baked into SourceBots.
 * Catches any non-zero build/CI exit (including GitHub Actions "line 11 / Process completed with exit code 1",
 * javac file-not-found / compile errors, swallowed "|| true" pipes, Gradle/dependency failures, YAML syntax errors,
 * and signing configuration errors), traces the exact failing command and file/line, applies deterministic fixes or
 * generates a targeted repair prompt, and retries in a loop until the build passes clean.
 * Never hands back a broken or incomplete build. Pure Java so it runs in JVM unit tests and on Android.
 */
public final class SelfHealingCi {
    private SelfHealingCi() {}

    public static final int DEFAULT_MAX_ATTEMPTS = 5;

    public enum Category {
        LINE11_EXIT_CODE_1,
        JAVAC_FILE_NOT_FOUND,
        JAVAC_COMPILE_ERROR,
        CLASS_NOT_FOUND,
        GRADLE_DEPENDENCY,
        GRADLE_TASK_FAILED,
        YAML_WORKFLOW,
        SIGNING_ERROR,
        TEST_ASSERTION,
        UNKNOWN_NON_ZERO
    }

    public static final class Diagnosis {
        public final Category category;
        public final int exitCode;
        public final String failingCommand;
        public final String file;
        public final int line;
        public final String rootCause;
        public final String fixPlan;
        public final boolean deterministicallyFixable;

        public Diagnosis(Category category, int exitCode, String failingCommand, String file, int line,
                         String rootCause, String fixPlan, boolean deterministicallyFixable) {
            this.category = category;
            this.exitCode = exitCode;
            this.failingCommand = failingCommand == null ? "" : failingCommand;
            this.file = file == null ? "" : file;
            this.line = line;
            this.rootCause = rootCause == null ? "" : rootCause;
            this.fixPlan = fixPlan == null ? "" : fixPlan;
            this.deterministicallyFixable = deterministicallyFixable;
        }

        public String summary() {
            String loc = file.isEmpty() ? (line > 0 ? "line " + line : "") : (file + (line > 0 ? ":" + line : ""));
            return "[" + category.name() + " exit=" + exitCode + (loc.isEmpty() ? "" : " at " + loc) + "] " + rootCause;
        }
    }

    public static final class AttemptRecord {
        public final int attempt;
        public final int exitCode;
        public final boolean passed;
        public final Diagnosis diagnosis;
        public final String fixApplied;

        public AttemptRecord(int attempt, int exitCode, boolean passed, Diagnosis diagnosis, String fixApplied) {
            this.attempt = attempt;
            this.exitCode = exitCode;
            this.passed = passed;
            this.diagnosis = diagnosis;
            this.fixApplied = fixApplied == null ? "" : fixApplied;
        }
    }

    public static final class RunOutcome {
        public final int exitCode;
        public final String log;
        public final String artifactRef;

        public RunOutcome(int exitCode, String log, String artifactRef) {
            this.exitCode = exitCode;
            this.log = log == null ? "" : log;
            this.artifactRef = artifactRef == null ? "" : artifactRef;
        }

        public boolean ok() { return exitCode == 0; }
    }

    public static final class LoopResult {
        public final boolean passed;
        public final int attemptsUsed;
        public final String artifactRef;
        public final List<AttemptRecord> history;
        public final String finalMessage;

        public LoopResult(boolean passed, int attemptsUsed, String artifactRef,
                          List<AttemptRecord> history, String finalMessage) {
            this.passed = passed;
            this.attemptsUsed = attemptsUsed;
            this.artifactRef = artifactRef == null ? "" : artifactRef;
            this.history = history;
            this.finalMessage = finalMessage == null ? "" : finalMessage;
        }
    }

    public interface BuildRunner {
        RunOutcome run(int attempt) throws Exception;
    }

    public interface Fixer {
        /** Applies a fix for diagnosis and returns a short description of what was fixed, or null if unable to fix. */
        String fix(Diagnosis diagnosis, int attempt) throws Exception;
    }

    private static final Pattern P_EXIT = Pattern.compile("(?i)process completed with exit code (\\d+)");
    private static final Pattern P_LINE_ERR = Pattern.compile("(?i)(?:line\\s+(\\d+)[:,]?.*exit code\\s+(\\d+)|(?:^|\\s)([\\w./-]+\\.sh):\\s*line\\s+(\\d+):)");
    private static final Pattern P_JAVAC_NOT_FOUND = Pattern.compile("error:\\s*file not found:\\s*(\\S+)");
    private static final Pattern P_JAVAC_ERR = Pattern.compile("([\\w./-]+\\.(?:java|kt|swift)):(\\d+):\\s*error:\\s*(.+)");
    private static final Pattern P_CNF = Pattern.compile("ClassNotFoundException:\\s*([\\w.$]+)");
    private static final Pattern P_GRADLE_TASK = Pattern.compile("Execution failed for task '([^']+)'");
    private static final Pattern P_GRADLE_DEP = Pattern.compile("(?i)(Could not resolve|Could not find|Failed to resolve)\\s+([^\\n]+)");
    private static final Pattern P_YAML = Pattern.compile("(?i)(Invalid workflow file|yaml|mapping values are not allowed|unexpected key).*?(?:line\\s+(\\d+))?");
    private static final Pattern P_SIGNING = Pattern.compile("(?i)(SIGNING_KEYSTORE_B64 secret missing|keystore was tampered with|Password verification failed|Keystore file .* not found|No key with alias)");
    private static final Pattern P_ASSERT = Pattern.compile("(AssertionError[^\\n]*)");

    /** Traces the exact failing command, file/line, and root cause from a CI/build log. */
    public static Diagnosis diagnose(String rawLog, int exitCode) {
        String log = rawLog == null ? "" : rawLog;
        int code = exitCode;
        if (code == 0) {
            Matcher em = P_EXIT.matcher(log);
            if (em.find()) {
                try { code = Integer.parseInt(em.group(1)); } catch (NumberFormatException ignored) { code = 1; }
            }
        }
        if (code == 0 && (log.contains("FAILURE:") || log.contains("error:") || log.contains("AssertionError"))) {
            code = 1;
        }

        Matcher mNotFound = P_JAVAC_NOT_FOUND.matcher(log);
        if (mNotFound.find()) {
            String missing = mNotFound.group(1);
            boolean hasLine11 = log.toLowerCase(Locale.ROOT).contains("line 11") || log.contains("Usage: javac");
            return new Diagnosis(
                    hasLine11 ? Category.LINE11_EXIT_CODE_1 : Category.JAVAC_FILE_NOT_FOUND,
                    code == 0 ? 1 : code,
                    "javac " + missing,
                    missing,
                    hasLine11 ? 11 : 0,
                    "Missing source file referenced by javac: " + missing + (hasLine11 ? " (shell line 11 / exit code 1)" : ""),
                    "Remove stale file reference or restore missing file " + missing + ", remove '|| true' after javac, and enforce 'set -euo pipefail'.",
                    true
            );
        }

        Matcher mSign = P_SIGNING.matcher(log);
        if (mSign.find()) {
            return new Diagnosis(
                    Category.SIGNING_ERROR,
                    code == 0 ? 1 : code,
                    "signing / keystore step",
                    "app/build.gradle",
                    0,
                    "Signing configuration failed: " + mSign.group(1).trim(),
                    "Verify SIGNING_KEYSTORE_B64, SIGNING_STORE_PASSWORD, SIGNING_KEY_PASSWORD, and SIGNING_KEY_ALIAS secrets and keystore path.",
                    false
            );
        }

        Matcher mCompile = P_JAVAC_ERR.matcher(log);
        if (mCompile.find()) {
            String file = mCompile.group(1);
            int line = 0;
            try { line = Integer.parseInt(mCompile.group(2)); } catch (NumberFormatException ignored) {}
            String msg = mCompile.group(3).trim();
            return new Diagnosis(
                    Category.JAVAC_COMPILE_ERROR,
                    code == 0 ? 1 : code,
                    "compile " + file + ":" + line,
                    file,
                    line,
                    "Compile error in " + file + ":" + line + " -> " + msg,
                    "Fix compile error in " + file + " at line " + line + " (" + msg + ") and ensure all referenced classes are in the javac/Gradle source set.",
                    false
            );
        }

        Matcher mCnf = P_CNF.matcher(log);
        if (mCnf.find()) {
            String cls = mCnf.group(1);
            return new Diagnosis(
                    Category.CLASS_NOT_FOUND,
                    code == 0 ? 1 : code,
                    "java " + cls,
                    cls,
                    0,
                    "ClassNotFoundException for " + cls + " (likely a masked javac failure or missing classpath entry)",
                    "Remove '|| true' after javac, enable 'set -euo pipefail', and include all required source/test files in the javac command.",
                    true
            );
        }

        Matcher mDep = P_GRADLE_DEP.matcher(log);
        if (mDep.find()) {
            return new Diagnosis(
                    Category.GRADLE_DEPENDENCY,
                    code == 0 ? 1 : code,
                    "gradlew dependency resolution",
                    "app/build.gradle",
                    0,
                    "Gradle dependency resolution failed: " + mDep.group(0).trim(),
                    "Align dependency coordinates/repositories in build.gradle and verify compileSdk/targetSdk compatibility.",
                    false
            );
        }

        Matcher mTask = P_GRADLE_TASK.matcher(log);
        if (mTask.find()) {
            String task = mTask.group(1);
            return new Diagnosis(
                    Category.GRADLE_TASK_FAILED,
                    code == 0 ? 1 : code,
                    "./gradlew " + task,
                    "app/build.gradle",
                    0,
                    "Gradle task failed: " + task,
                    "Inspect compiler/resource output for task " + task + ", fix the broken source or manifest, and re-run.",
                    false
            );
        }

        Matcher mYaml = P_YAML.matcher(log);
        if (mYaml.find()) {
            int ln = 0;
            if (mYaml.group(2) != null) { try { ln = Integer.parseInt(mYaml.group(2)); } catch (NumberFormatException ignored) {} }
            return new Diagnosis(
                    Category.YAML_WORKFLOW,
                    code == 0 ? 1 : code,
                    "workflow YAML validation",
                    ".github/workflows/build.yml",
                    ln,
                    "GitHub Actions workflow YAML error: " + mYaml.group(0).trim(),
                    "Repair workflow YAML indentation/keys and ensure defaults.run.shell=bash with set -euo pipefail.",
                    true
            );
        }

        Matcher mAssert = P_ASSERT.matcher(log);
        if (mAssert.find()) {
            return new Diagnosis(
                    Category.TEST_ASSERTION,
                    code == 0 ? 1 : code,
                    "unit test runner",
                    "tests/",
                    0,
                    "Unit test failed: " + mAssert.group(1).trim(),
                    "Fix the failing implementation or update the contract in source/tests so all assertions pass.",
                    false
            );
        }

        Matcher mLine = P_LINE_ERR.matcher(log);
        if (mLine.find()) {
            String script = mLine.group(3) != null ? mLine.group(3) : ".github/workflows/build.yml";
            int ln = 11;
            try {
                if (mLine.group(1) != null) ln = Integer.parseInt(mLine.group(1));
                else if (mLine.group(4) != null) ln = Integer.parseInt(mLine.group(4));
            } catch (NumberFormatException ignored) {}
            return new Diagnosis(
                    Category.LINE11_EXIT_CODE_1,
                    code == 0 ? 1 : code,
                    script + " line " + ln,
                    script,
                    ln,
                    "Shell script exited with code " + (code == 0 ? 1 : code) + " at " + script + " line " + ln,
                    "Add 'defaults: { run: { shell: bash } }' and 'set -euo pipefail', strip '|| true' after javac, and pre-check every input file.",
                    true
            );
        }

        return new Diagnosis(
                Category.UNKNOWN_NON_ZERO,
                code == 0 ? 1 : code,
                extractFailingLine(log),
                "",
                0,
                "Build exited with non-zero code " + (code == 0 ? 1 : code) + ": " + extractFailingLine(log),
                "Trace the failing command from CI logs, apply the fix, and retry until green.",
                false
        );
    }

    private static String extractFailingLine(String log) {
        if (log == null || log.trim().isEmpty()) return "(empty build log)";
        String[] lines = log.split("\\r?\\n");
        for (int i = lines.length - 1; i >= 0; i--) {
            String t = lines[i].trim();
            if (t.isEmpty()) continue;
            String low = t.toLowerCase(Locale.ROOT);
            if (low.contains("error") || low.contains("failed") || low.contains("exit code") || low.contains("exception")) {
                return t.length() > 180 ? t.substring(0, 180) : t;
            }
        }
        String last = lines[lines.length - 1].trim();
        return last.length() > 180 ? last.substring(0, 180) : last;
    }

    /** Applies deterministic, safe repairs to workflow YAML and shell scripts. Returns only changed files. */
    public static Map<String, String> applyDeterministicFixes(Map<String, String> repoFiles, Diagnosis diag) {
        Map<String, String> changed = new LinkedHashMap<>();
        if (repoFiles == null || repoFiles.isEmpty()) return changed;

        for (Map.Entry<String, String> e : repoFiles.entrySet()) {
            String path = e.getKey();
            String body = e.getValue();
            if (path == null || body == null) continue;
            if (BuildLogic.refusePath(path) != null) continue;
            String updated = body;

            if (path.startsWith(".github/workflows/") && (path.endsWith(".yml") || path.endsWith(".yaml"))) {
                updated = hardenWorkflowYaml(updated);
            }
            if (path.endsWith(".sh")) {
                updated = hardenShellScript(updated, diag);
            }
            if (diag != null && !diag.file.isEmpty()
                    && (diag.category == Category.JAVAC_FILE_NOT_FOUND || diag.category == Category.LINE11_EXIT_CODE_1)
                    && (path.endsWith(".sh") || path.endsWith(".yml") || path.endsWith(".yaml"))) {
                if (updated.contains(diag.file)) {
                    updated = updated.replace(" " + diag.file, "").replace(diag.file + " ", "");
                }
            }
            if (!updated.equals(body)) {
                changed.put(path, updated);
            }
        }
        return changed;
    }

    /** Ensures workflow YAML uses bash with pipefail and never swallows javac failures with '|| true'. */
    public static String hardenWorkflowYaml(String yaml) {
        if (yaml == null) return "";
        String out = yaml.replaceAll("(?m)^([^\\n]*javac[^\\n]*)\\|\\|\\s*true\\s*$", "$1");
        if (out.contains("\njobs:") && !out.contains("shell: bash")) {
            out = out.replaceFirst("(?m)^jobs:", "defaults:\n  run:\n    shell: bash\njobs:");
        }
        String[] lines = out.split("\\n", -1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            sb.append(lines[i]);
            if (i < lines.length - 1) sb.append('\n');
            if (lines[i].matches("^\\s*(?:-\\s*)?run:\\s*\\|\\s*$")) {
                if (i + 1 < lines.length && !lines[i + 1].contains("set -euo pipefail")) {
                    String indent = lines[i + 1].replaceAll("^(\\s*).*", "$1");
                    if (indent.isEmpty()) indent = lines[i].replaceAll("^(\\s*).*", "$1") + "  ";
                    sb.append(indent).append("set -euo pipefail\n");
                }
            }
        }
        return sb.toString();
    }

    /** Ensures shell scripts enable 'set -euo pipefail' and never swallow javac errors with '|| true'. */
    public static String hardenShellScript(String sh, Diagnosis diag) {
        if (sh == null) return "";
        String out = sh.replaceAll("(?m)^([^\\n]*javac[^\\n]*)\\|\\|\\s*true\\s*$", "$1");
        if (!out.contains("set -euo pipefail")) {
            if (out.startsWith("#!")) {
                int nl = out.indexOf('\n');
                if (nl > 0) {
                    out = out.substring(0, nl + 1) + "set -euo pipefail\n" + out.substring(nl + 1);
                }
            } else {
                out = "#!/usr/bin/env bash\nset -euo pipefail\n" + out;
            }
        }
        return out;
    }

    /** Builds a targeted prompt for CodeAi when code-level fixes are needed after a CI failure. */
    public static String repairPrompt(String originalRequest, Diagnosis diag, String logExcerpt, int attempt) {
        StringBuilder sb = new StringBuilder();
        sb.append("SELF-HEALING CI REPAIR (attempt ").append(attempt).append(" of ").append(DEFAULT_MAX_ATTEMPTS).append(").\n");
        if (originalRequest != null && !originalRequest.trim().isEmpty()) {
            sb.append("Original goal: ").append(originalRequest.trim()).append("\n");
        }
        if (diag != null) {
            sb.append("Traced failure: ").append(diag.summary()).append("\n");
            sb.append("Failing command: ").append(diag.failingCommand).append("\n");
            sb.append("Required fix: ").append(diag.fixPlan).append("\n");
        }
        if (logExcerpt != null && !logExcerpt.trim().isEmpty()) {
            String trimmed = logExcerpt.length() > 3000 ? logExcerpt.substring(logExcerpt.length() - 3000) : logExcerpt;
            sb.append("Relevant CI log:\n").append(trimmed).append("\n");
        }
        sb.append("Fix the root cause completely so the build and all unit tests pass with exit code 0. Never suppress errors with '|| true'.");
        return sb.toString();
    }

    /** Runs the autonomous self-healing loop until green; refuses delivery if still failing (Strict Rule #1). */
    public static LoopResult runLoop(BuildRunner runner, Fixer fixer, int maxAttempts) throws Exception {
        int limit = Math.max(1, maxAttempts);
        List<AttemptRecord> history = new ArrayList<>();
        Diagnosis lastDiag = null;

        for (int attempt = 1; attempt <= limit; attempt++) {
            RunOutcome outcome = runner.run(attempt);
            if (outcome != null && outcome.ok()) {
                history.add(new AttemptRecord(attempt, 0, true, null, ""));
                return new LoopResult(true, attempt, outcome.artifactRef, history,
                        attempt == 1 ? "Build passed clean on attempt 1."
                                : "Self-healed and passed clean on attempt " + attempt + " after " + (attempt - 1) + " fix(es).");
            }
            int code = outcome == null ? 1 : (outcome.exitCode == 0 ? 1 : outcome.exitCode);
            String log = outcome == null ? "Build runner returned null outcome." : outcome.log;
            Diagnosis diag = diagnose(log, code);
            lastDiag = diag;
            String fixDesc = null;
            if (attempt < limit && fixer != null) {
                fixDesc = fixer.fix(diag, attempt);
            }
            history.add(new AttemptRecord(attempt, code, false, diag, fixDesc == null ? "" : fixDesc));
            if (fixDesc == null && attempt < limit) {
                break;
            }
        }
        String reason = lastDiag == null ? "Build did not pass." : lastDiag.summary();
        return new LoopResult(false, history.size(), "", history,
                "Refused delivery (Strict Rule #1): build still failing after " + history.size() + " attempt(s). " + reason);
    }
}
