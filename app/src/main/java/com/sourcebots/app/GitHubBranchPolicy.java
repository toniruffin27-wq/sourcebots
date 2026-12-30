package com.sourcebots.app;

import org.json.JSONObject;

import java.util.Locale;
import java.util.UUID;

/**
 * v0.9.0 GitHub branch policy. Pure Java. Source Bots commits land on bots/<task-id> work branches,
 * and every change opens a pull request. Touching main needs an explicit target and confirmation.
 */
public final class GitHubBranchPolicy {
    private GitHubBranchPolicy() {}

    public static final String MAIN = "main";
    public static final String BOTS_PREFIX = "bots/";
    public static final String OVERHAUL_PREFIX = "overhaul/";

    public static String workBranch(String taskId) {
        String raw = taskId == null ? "" : taskId.trim().toLowerCase(Locale.US);
        String safe = raw.replaceAll("[^a-z0-9._-]+", "-").replaceAll("-+", "-").replaceAll("^[-.]+|[-.]+$", "");
        if (safe.isEmpty()) safe = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        if (safe.length() > 32) safe = safe.substring(0, 32);
        if ("main".equals(safe) || "master".equals(safe)) safe = "task-" + safe;
        return BOTS_PREFIX + safe;
    }

    public static boolean validWorkBranch(String branch) {
        if (branch == null) return false;
        String b = branch.trim();
        String prefix = b.startsWith(BOTS_PREFIX) ? BOTS_PREFIX : b.startsWith(OVERHAUL_PREFIX) ? OVERHAUL_PREFIX : "";
        if (prefix.isEmpty() || b.length() <= prefix.length()) return false;
        String tail = b.substring(prefix.length());
        return tail.matches("[A-Za-z0-9._-]+") && !isMain(b);
    }

    public static boolean isMain(String branch) {
        if (branch == null) return false;
        String b = branch.trim().toLowerCase(Locale.US);
        return "main".equals(b) || "master".equals(b) || "refs/heads/main".equals(b) || "refs/heads/master".equals(b);
    }

    /** Returns null when the target is allowed, otherwise a plain refusal. */
    public static String requireMainConfirmation(String branch, boolean explicitTarget, boolean confirmed) {
        if (!isMain(branch)) return null;
        if (!explicitTarget) return "Choose the exact branch. Commits to main are blocked unless main is named explicitly.";
        if (!confirmed) return "A commit to main needs a fresh explicit confirmation. Use a work branch and pull request instead.";
        return null;
    }

    public static JSONObject prRequest(String workBranch, String baseBranch, String title, String body) {
        try {
            return new JSONObject().put("title", title == null ? "SourceBots change" : title)
                    .put("head", workBranch).put("base", baseBranch == null || baseBranch.isEmpty() ? MAIN : baseBranch)
                    .put("body", body == null ? "" : body).put("draft", false);
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    public static boolean validBranchName(String branch) {
        if (branch == null) return false;
        String b = branch.trim();
        return !b.isEmpty() && !b.startsWith("/") && !b.endsWith("/") && !b.contains("..")
                && !b.contains(" ") && !b.contains("~") && !b.contains("^") && !b.contains(":");
    }
}
