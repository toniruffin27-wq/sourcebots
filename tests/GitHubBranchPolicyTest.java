package com.sourcebots.app;

import org.json.JSONObject;

/** v0.9.0 work-branch default, pull request payload, and explicit main guard. */
public class GitHubBranchPolicyTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }

    public static void main(String[] args) throws Exception {
        eq(GitHubBranchPolicy.workBranch("task-42"), "bots/task-42", "work branch from task id");
        eq(GitHubBranchPolicy.workBranch("Fix/UI Bug!"), "bots/fix-ui-bug", "task id sanitized");
        eq(GitHubBranchPolicy.workBranch("main"), "bots/task-main", "main task id cannot become main branch");
        String auto = GitHubBranchPolicy.workBranch("");
        ok(auto.startsWith("bots/") && auto.length() > 5, "empty task id gets generated branch");
        ok(GitHubBranchPolicy.validWorkBranch("bots/abc-123"), "valid work branch");
        ok(GitHubBranchPolicy.validWorkBranch("overhaul/abc-123"), "valid shared-protocol overhaul branch");
        ok(!GitHubBranchPolicy.validWorkBranch("main"), "main is not a work branch");
        ok(!GitHubBranchPolicy.validWorkBranch("bots/"), "empty suffix rejected");
        ok(!GitHubBranchPolicy.validWorkBranch("feature/x"), "wrong prefix rejected");
        ok(GitHubBranchPolicy.isMain("main") && GitHubBranchPolicy.isMain("master") && GitHubBranchPolicy.isMain("refs/heads/main"), "main names detected");
        ok(!GitHubBranchPolicy.isMain("bots/x"), "work branch not main");

        ok(GitHubBranchPolicy.requireMainConfirmation("main", false, false) != null, "main needs explicit target");
        ok(GitHubBranchPolicy.requireMainConfirmation("main", true, false) != null, "main needs confirmation");
        ok(GitHubBranchPolicy.requireMainConfirmation("main", false, true) != null, "confirmation alone still needs explicit target");
        eq(GitHubBranchPolicy.requireMainConfirmation("main", true, true), null, "explicit + confirmed main allowed");
        eq(GitHubBranchPolicy.requireMainConfirmation("bots/abc", false, false), null, "work branch allowed by default");

        JSONObject pr = GitHubBranchPolicy.prRequest("bots/abc", "main", "Add queue", "Body");
        eq(pr.getString("head"), "bots/abc", "PR head");
        eq(pr.getString("base"), "main", "PR base");
        eq(pr.getString("title"), "Add queue", "PR title");
        eq(pr.getBoolean("draft"), false, "PR not draft");
        eq(GitHubBranchPolicy.prRequest("bots/abc", "", "", null).getString("base"), "main", "PR defaults base to main");

        ok(GitHubBranchPolicy.validBranchName("bots/abc"), "valid branch name");
        ok(!GitHubBranchPolicy.validBranchName("bad branch"), "space rejected");
        ok(!GitHubBranchPolicy.validBranchName("../bad"), "traversal rejected");
        System.out.println("GitHubBranchPolicyTest PASS (" + n + " checks)");
    }
}
