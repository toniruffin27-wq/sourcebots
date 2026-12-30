package com.sourcebots.app;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** v0.9.1 autonomous operation: safe steps run alone, money/delete ask, every action is logged, Stop works. */
public class AutonomyTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    static String[] f(String line) { return Actions.fields(line, 7); }

    static class FakeHost implements AutonomyEngine.Host {
        final List<String> calls = new ArrayList<>();
        final List<String> logs = new ArrayList<>();
        final List<String> confirms = new ArrayList<>();
        boolean stopOnAuto = false;
        String finishedSummary = "";
        boolean finishedStopped = false;

        @Override public String ask(String[] fields, String line) {
            calls.add("ASK " + fields[0]);
            return confirms.isEmpty() ? null : confirms.remove(0);
        }
        @Override public String runAuto(String[] fields, String line) {
            calls.add("AUTO " + fields[0]);
            if (stopOnAuto) AutonomyEngine.stopAll("Stopped by you");
            return "ok";
        }
        @Override public String runConfirmed(String[] fields, String line, String confirmation) {
            calls.add("CONF " + fields[0] + " " + confirmation);
            return "done";
        }
        @Override public void log(String action, String status, String detail, boolean ok) {
            logs.add(status + " | " + action + " | " + detail);
        }
        @Override public void status(String text) {}
        @Override public void finished(String summary, boolean stopped) {
            finishedSummary = summary;
            finishedStopped = stopped;
        }
    }

    public static void main(String[] args) throws Exception {
        // Policy: normal steps run alone; money and hard-to-undo deletes never do.
        ok(AutonomyPolicy.canRunAlone(f("EMAIL | ana@example.com | Hi | private body")), "email runs alone");
        ok(AutonomyPolicy.canRunAlone(f("POST | Hello")), "post runs alone");
        ok(AutonomyPolicy.canRunAlone(f("DO | CRM | id=1")), "do runs alone");
        ok(AutonomyPolicy.canRunAlone(f("CUSTOMER | Ana | 555 | ana@example.com | note")), "customer runs alone");
        ok(AutonomyPolicy.canRunAlone(f("HANDS | open the weather page")), "normal hands task runs alone");
        ok(AutonomyPolicy.requiresConfirmation(f("BUY | Coffee | Cafe | 4.50 | https://example.com")), "buy asks first");
        ok(!AutonomyPolicy.canRunAlone(f("BUY | Coffee | Cafe | 4.50 | https://example.com")), "buy never runs alone");
        ok(AutonomyPolicy.requiresConfirmation(f("DELETE | Ana")), "delete asks first");
        ok(AutonomyPolicy.requiresConfirmation(f("ITEM_REMOVE | Coffee")), "inventory delete asks first");
        ok(AutonomyPolicy.requiresConfirmation(f("HANDS | buy coffee with my card")), "money hands task asks first");
        ok(AutonomyPolicy.requiresConfirmation(f("HANDS | delete the old note")), "delete hands task asks first");
        ok(!AutonomyPolicy.canRunAlone(f("HANDS | buy coffee with my card")), "money hands task never runs alone");
        ok(!AutonomyPolicy.canRunAlone(f("APP_CHANGE | SourceBots | change X")), "code review stays a separate card");
        ok(!AutonomyPolicy.requiresConfirmation(f("APP_CHANGE | SourceBots | change X")), "code review is not a money/delete prompt");

        String plain = AutonomyPolicy.plain(f("EMAIL | ana@example.com | Hello | private body text"));
        ok(!plain.contains("private body"), "log keeps message body out");
        ok(plain.contains("Send email"), "log says the action in plain words");
        ok(!AutonomyPolicy.plain(f("HANDS | buy coffee with my card")).contains("card number"), "log stays plain");

        // Log file: plain, persistent, newest first.
        File dir = Files.createTempDirectory("sb-autonomy").toFile();
        AutonomyLog.append(dir, "Send email: ana@example.com", "Started", "bot is working", true);
        AutonomyLog.append(dir, "Send email: ana@example.com", "Done", "OK 200", true);
        String log = AutonomyLog.read(dir);
        ok(log.contains("DONE"), "log keeps the result");
        ok(log.indexOf("DONE") < log.indexOf("STARTED"), "log shows newest first");
        ok(log.contains("Send email: ana@example.com"), "log names the action");

        // Multi-step run: normal steps run without asking; the delete asks first; every step is logged.
        FakeHost h = new FakeHost();
        h.confirms.add("yes");
        String first = "I will handle Ana.\nACTION: EMAIL | ana@example.com | Hello | private body\nACTION: CUSTOMER | Ana | 555 | ana@example.com | note";
        AutonomyEngine.Planner planner = (goal, results, round) -> {
            if (round == 1) return Arrays.asList("ACTION: DELETE | Ana");
            return new ArrayList<>();
        };
        new AutonomyEngine("Bot", "Handle Ana", first, h, planner).run();
        eq(h.calls.toString(), "[AUTO EMAIL, AUTO CUSTOMER, ASK DELETE, CONF DELETE yes]", "normal steps run, delete asks");
        ok(h.logs.toString().contains("Done | Send email"), "email logged as done");
        ok(h.logs.toString().contains("Needs your confirmation | Delete: Ana"), "delete logged before asking");
        ok(h.logs.toString().contains("Confirmed | Delete: Ana"), "delete confirmation logged");
        ok(h.logs.toString().contains("Finished"), "finish logged");
        ok(h.finishedSummary.startsWith("Finished 3 actions"), "summary counts the actions");
        ok(!h.finishedStopped, "not stopped");
        ok(!AutonomyEngine.running(), "engine clears its running state");

        // Declining the confirmation skips the step and never runs it.
        FakeHost declined = new FakeHost();
        new AutonomyEngine("Bot", "Remove Ana", "ACTION: DELETE | Ana", declined, (g, r, round) -> new ArrayList<>()).run();
        eq(declined.calls.toString(), "[ASK DELETE]", "declined delete is not run");
        ok(declined.logs.toString().contains("Skipped | Delete: Ana"), "decline is logged");

        // Sensitive Hands task passes the fresh confirmed details to Hands.
        FakeHost hands = new FakeHost();
        hands.confirms.add("Operator confirmed for Hands: Amount=4.50; Merchant or target=Cafe; Source=Visa 4242");
        new AutonomyEngine("Bot", "Buy coffee", "ACTION: HANDS | buy coffee from Cafe", hands, (g, r, round) -> new ArrayList<>()).run();
        eq(hands.calls.toString(), "[ASK HANDS, CONF HANDS Operator confirmed for Hands: Amount=4.50; Merchant or target=Cafe; Source=Visa 4242]", "confirmed hands task is passed on");

        // Stop during one step prevents the next step.
        FakeHost stopper = new FakeHost();
        stopper.stopOnAuto = true;
        new AutonomyEngine("Bot", "Send two things", "ACTION: EMAIL | a@example.com | Hi | body\nACTION: CUSTOMER | Ana", stopper, (g, r, round) -> new ArrayList<>()).run();
        eq(stopper.calls.toString(), "[AUTO EMAIL]", "Stop prevents the next action");
        ok(stopper.finishedStopped, "run reports stopped");
        ok(stopper.logs.toString().contains("Stopped"), "Stop is logged");

        // The same step is not repeated in one task.
        FakeHost repeat = new FakeHost();
        new AutonomyEngine("Bot", "Save Ana", "ACTION: CUSTOMER | Ana\nACTION: CUSTOMER | Ana", repeat, (g, r, round) -> new ArrayList<>()).run();
        eq(repeat.calls.toString(), "[AUTO CUSTOMER]", "duplicate action is skipped");
        ok(repeat.logs.toString().contains("already tried"), "duplicate is logged");

        // Static contracts: the activity wires the log, Stop, permission gate, notification action and Hands.
        String main = new String(Files.readAllBytes(java.nio.file.Paths.get("app/src/main/java/com/sourcebots/app/MainActivity.java")), "UTF-8");
        for (String part : new String[]{"startAutonomy(", "setAutonomyStatus(", "stopAutonomy(", "AutonomyLog.append(", "EcoNotify.ongoingWithStop(", "askAutonomyConfirm(", "askHandsSensitiveAutonomy(", "runHandsAutonomy("})
            ok(main.contains(part), "MainActivity wires " + part);
        String notify = new String(Files.readAllBytes(java.nio.file.Paths.get("app/src/main/java/com/sourcebots/app/EcoNotify.java")), "UTF-8");
        ok(notify.contains("AutonomyStopReceiver") && notify.contains("addAction"), "notification has the Stop action");
        ok(main.contains("AutonomyPolicy.requiresConfirmation") || main.contains("AutonomyPolicy.canRunAlone"), "activity uses the autonomy policy");
        String manifest = new String(Files.readAllBytes(java.nio.file.Paths.get("app/src/main/AndroidManifest.xml")), "UTF-8");
        ok(manifest.contains("AutonomyStopReceiver"), "stop receiver is registered");
        String plan = new String(Files.readAllBytes(java.nio.file.Paths.get("docs/SOURCE-BOTS-PLAN.md")), "UTF-8");
        ok(plan.contains("act on its own") && plan.contains("Stop button"), "Source Bots plan carries the autonomy addition");

        System.out.println("AutonomyTest PASS (" + n + " checks)");
    }
}
