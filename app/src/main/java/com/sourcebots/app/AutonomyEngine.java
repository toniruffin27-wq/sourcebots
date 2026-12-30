package com.sourcebots.app;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * v0.9.1: carries out a goal step by step without asking for each normal step.
 * The host performs the actions and the confirmation screens. The engine only
 * decides the order, enforces the money/delete gates, logs every step, and
 * checks for Stop between steps. Pure Java (no Android classes), unit-tested.
 */
final class AutonomyEngine implements Runnable {
    interface Planner { List<String> next(String goal, List<String> results, int round) throws Exception; }

    interface Host {
        /** Blocking confirmation. Returns null when declined, "yes" for a confirmed step, or a confirmed Hands task. */
        String ask(String[] fields, String line) throws Exception;
        /** Runs a normal step without a per-step question. Returns a plain result. */
        String runAuto(String[] fields, String line) throws Exception;
        /** Runs a step after the owner confirmed it. Returns a plain result. */
        String runConfirmed(String[] fields, String line, String confirmation) throws Exception;
        /** One plain log entry for every action attempt. */
        void log(String action, String status, String detail, boolean ok);
        /** Shows progress. An empty string hides the running bar. */
        void status(String text);
        /** Called once when the run ends. */
        void finished(String summary, boolean stopped);
    }

    static final class Token {
        volatile boolean stopped;
        volatile String reason = "";
    }

    private static final Object LOCK = new Object();
    private static Token active;

    private final String botName, goal, firstReply;
    private final Host host;
    private final Planner planner;
    private final Token token = new Token();

    AutonomyEngine(String botName, String goal, String firstReply, Host host, Planner planner) {
        this.botName = botName == null ? "Bot" : botName;
        this.goal = goal == null ? "" : goal;
        this.firstReply = firstReply == null ? "" : firstReply;
        this.host = host;
        this.planner = planner;
    }

    static boolean running() { synchronized (LOCK) { return active != null; } }

    static boolean stopping() {
        synchronized (LOCK) { return active != null && active.stopped; }
    }

    static void stopAll(String why) {
        synchronized (LOCK) {
            if (active != null) {
                active.reason = why == null || why.trim().isEmpty() ? "Stopped by you" : why;
                active.stopped = true;
            }
        }
    }

    private boolean stopped() { return token.stopped || stopping(); }
    private String stopReason() { return token.reason.isEmpty() ? "Stopped by you" : token.reason; }

    @Override public void run() {
        synchronized (LOCK) {
            if (active != null) {
                host.log("Autonomy", "Not started", "Another task is already running. Stop it first.", false);
                host.finished("Another task is already running.", false);
                return;
            }
            active = token;
        }
        int done = 0;
        String summary = "Finished.";
        try {
            host.log("Goal: " + AutonomyPolicy.safe(goal), "Started", botName + " is planning and carrying out the steps.", true);
            List<String> results = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            List<String> lines = new ArrayList<>(Actions.lines(firstReply));
            int actions = 0;
            boolean stoppedNow = false;
            for (int round = 0; round < AutonomyPolicy.MAX_ROUNDS; round++) {
                if (stopped()) { stoppedNow = true; break; }
                if (round > 0) {
                    host.status(botName + " is planning the next step\u2026");
                    List<String> next;
                    try {
                        next = planner == null ? new ArrayList<>() : planner.next(goal, new ArrayList<>(results), round);
                    } catch (Exception e) {
                        host.log("Plan next step", "Failed", err(e), false);
                        break;
                    }
                    lines = new ArrayList<>();
                    if (next != null) for (String s : next) {
                        if (s == null || s.trim().isEmpty()) continue;
                        List<String> parsed = Actions.lines(s);
                        if (parsed.isEmpty()) lines.add(s.trim()); else lines.addAll(parsed);
                    }
                }
                if (lines.isEmpty()) break;
                boolean acted = false;
                for (String line : lines) {
                    if (stopped()) { stoppedNow = true; break; }
                    if (actions >= AutonomyPolicy.MAX_ACTIONS) {
                        host.log("Limit", "Reached", "Stopped after " + AutonomyPolicy.MAX_ACTIONS + " actions.", false);
                        break;
                    }
                    String[] f = Actions.fields(line, 7);
                    String action = AutonomyPolicy.plain(f);
                    if (Actions.title(f[0]) == null) {
                        host.log(action, "Skipped", "SourceBots does not know this action.", false);
                        results.add("Skipped unknown " + f[0]);
                        continue;
                    }
                    String key = String.join(" | ", f);
                    if (!seen.add(key)) {
                        host.log(action, "Skipped", "The same step was already tried in this task.", false);
                        continue;
                    }
                    actions++;
                    host.status(botName + ": " + action);
                    if (AutonomyPolicy.requiresConfirmation(f)) {
                        host.log(action, "Needs your confirmation", "Paused before spending money or deleting data that is hard to undo.", true);
                        String confirmation;
                        try {
                            confirmation = host.ask(f, line);
                        } catch (Exception e) {
                            host.log(action, "Failed", err(e), false);
                            results.add(action + " failed: " + err(e));
                            continue;
                        }
                        if (stopped()) { stoppedNow = true; break; }
                        if (confirmation == null) {
                            host.log(action, "Skipped", "You did not confirm this step.", false);
                            results.add(action + ": skipped because it was not confirmed");
                            continue;
                        }
                        host.log(action, "Confirmed", "You confirmed this step.", true);
                        try {
                            String r = host.runConfirmed(f, line, confirmation);
                            host.log(action, "Done", safeResult(r), true);
                            results.add(action + ": " + safeResult(r));
                            done++;
                            acted = true;
                        } catch (Exception e) {
                            host.log(action, "Failed", err(e), false);
                            results.add(action + " failed: " + err(e));
                        }
                        continue;
                    }
                    if (!AutonomyPolicy.canRunAlone(f)) {
                        host.log(action, "Waiting for you", "This step opens its own screen and keeps its review card.", true);
                        results.add(action + ": needs your review in its card");
                        continue;
                    }
                    try {
                        String r = host.runAuto(f, line);
                        host.log(action, "Done", safeResult(r), true);
                        results.add(action + ": " + safeResult(r));
                        done++;
                        acted = true;
                    } catch (Exception e) {
                        host.log(action, "Failed", err(e), false);
                        results.add(action + " failed: " + err(e));
                    }
                }
                if (stoppedNow || actions >= AutonomyPolicy.MAX_ACTIONS) break;
                if (!acted) break;   // only manual steps were left; the cards wait for the owner
            }
            if (stopped()) stoppedNow = true;
            if (stoppedNow) {
                summary = stopReason();
                host.log("Task", "Stopped", summary, false);
            } else {
                summary = "Finished " + done + " action" + (done == 1 ? "" : "s") + ".";
                host.log("Task", "Finished", summary, true);
            }
        } catch (Exception e) {
            summary = "Stopped: " + err(e);
            host.log("Task", "Failed", err(e), false);
        } finally {
            synchronized (LOCK) { if (active == token) active = null; }
            host.status("");
            host.finished(summary, stopped());
        }
    }

    private static String err(Exception e) {
        String m = e == null || e.getMessage() == null ? "Unknown error" : e.getMessage();
        return AutonomyPolicy.safe(m);
    }

    private static String safeResult(String r) {
        String s = AutonomyPolicy.safe(r);
        return s.isEmpty() ? "Done" : s;
    }
}
