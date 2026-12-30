package com.sourcebots.app;

import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

/**
 * v0.6 one Hands task: screen text in, one action out, repeated. Only started after Kate approves the task.
 * Every step is shown on the overlay (with Stop) and written to the Activity log. Stops on DONE, ASK, error, Stop,
 * a disallowed app, or after HandsLogic.MAX_STEPS.
 */
final class HandsRun implements Runnable {
    interface Listener { void finished(Store.Bot bot, String summary); }
    private static volatile HandsRun current;
    private volatile boolean stop = false;
    private volatile String stopWhy = "";
    private final SharedPreferences p;
    private final Store.Bot bot;
    private final String task;
    private final ConnRun log;
    private final Listener done;
    private final Handler ui = new Handler(Looper.getMainLooper());

    HandsRun(SharedPreferences p, Store.Bot bot, String task, ConnRun log, Listener done) { this.p = p; this.bot = bot; this.task = task; this.log = log; this.done = done; }

    static boolean running() { return current != null; }
    static void stopAll(String why) { HandsRun r = current; if (r != null) { r.stopWhy = why; r.stop = true; } }

    void start() throws Exception {
        if (HandsService.on == null) throw new Exception("Turn on SourceBots Hands first: Android Settings \u2192 Accessibility \u2192 SourceBots Hands.");
        if (current != null) throw new Exception("Hands is already doing a task. Stop it first.");
        current = this;
        new Thread(this, "hands").start();
    }

    private void overlay(String s) { ui.post(() -> { HandsService h = HandsService.on; if (h != null) h.showOverlay(s); }); }

    @Override public void run() {
        StringBuilder history = new StringBuilder();
        String result = "Stopped.";
        int okSteps = 0; String lastFail = null;
        try {
            log.log("HANDS", null, bot.name + ": start", task, true);
            for (int step = 1; step <= HandsLogic.MAX_STEPS; step++) {
                if (stop) { result = stopWhy; break; }
                HandsService h = HandsService.on;
                if (h == null) { result = "Hands was turned off."; break; }
                overlay("step " + step + ": looking at the screen\u2026");
                Thread.sleep(700);
                HandsService.Screen s = h.read();
                String user = "Task from the owner: " + task
                        + (HandsLogic.requiresFreshConfirmation(task) ? "\n\nOperator confirmation: the owner confirmed this payment/purchase/transfer/delete task on a fresh confirmation screen before Hands started." : "")
                        + "\n\nSteps so far:\n" + (history.length() == 0 ? "(none)\n" : history) + "\nCurrent screen:\n" + s.text();
                String reply = Brain.complete(p, bot, HandsLogic.PROMPT + Brain.personality(bot), user);
                if (stop) { result = stopWhy; break; }
                HandsLogic.Cmd c = HandsLogic.parse(reply);
                if (c == null) { history.append(step).append(". (bot gave no valid step)\n"); continue; }
                if ("DONE".equals(c.kind)) {
                    // v0.8.0: report Done only when real steps worked and the last step didn't fail
                    if (lastFail != null) result = "Not finished: the bot said done, but the last step failed (" + lastFail + ").";
                    else if (okSteps == 0) result = "Not finished: the bot said done, but no step was carried out.";
                    else result = "Done: " + c.text;
                    break;
                }
                if ("ASK".equals(c.kind)) { result = "Question: " + c.text; break; }
                boolean acts = "TAP".equals(c.kind) || "TYPE".equals(c.kind) || "SCROLL".equals(c.kind);
                if (acts) {
                    if ("com.sourcebots.app".equals(s.pkg)) { history.append(step).append(". Refused: Hands doesn't tap inside SourceBots. OPEN the app first.\n"); continue; }
                    String why = HandsLogic.refusePackage(s.pkg, p.getBoolean("handsAllow:" + s.pkg, false));
                    if (why != null) { result = why; log.log("HANDS", null, bot.name + ": refused", why, false); break; }
                }
                if ("OPEN".equals(c.kind)) {
                    String why = HandsLogic.refusePackage(c.text, p.getBoolean("handsAllow:" + c.text, false));
                    if (why != null) { result = why; log.log("HANDS", null, bot.name + ": refused", why, false); break; }
                }
                String did;
                try { did = h.act(c, s); } catch (Exception e) { did = "Couldn't: " + e.getMessage(); }
                history.append(step).append(". ").append(c).append(" \u2192 ").append(did).append('\n');
                overlay("step " + step + ": " + did);
                boolean stepOk = !did.startsWith("Couldn't");
                if (stepOk) { if (!"WAIT".equals(c.kind)) okSteps++; lastFail = null; } else lastFail = did;
                log.log("HANDS", null, bot.name + " step " + step, did, stepOk);
                Thread.sleep(1200);
                if (step == HandsLogic.MAX_STEPS) result = "Stopped after " + HandsLogic.MAX_STEPS + " steps.";
            }
        } catch (Exception e) {
            result = "Stopped: " + (e.getMessage() == null ? e.toString() : e.getMessage());
        } finally {
            current = null;
            final String r = result, steps = history.toString();
            log.log("HANDS", null, bot.name + ": end", r, r.startsWith("Done:"));
            ui.post(() -> { HandsService h = HandsService.on; if (h != null) h.hideOverlay(); if (done != null) done.finished(bot, r + (steps.isEmpty() ? "" : "\n\nSteps:\n" + steps)); });
        }
    }
}
