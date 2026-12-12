package com.sourcebots.app;

import java.io.File;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** v0.8.9 bot runtime, sections 1-9, plus the process-wide app lock session. */
public class BotRuntimeTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got " + a + " want " + b); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    static File tmp() throws Exception { return Files.createTempDirectory("brt").toFile(); }
    static int expectErr(Runnable r, String part) { try { r.run(); } catch (BotRuntime.RuntimeError e) { ok(e.getMessage().contains(part), "error text '" + e.getMessage() + "' has " + part); return e.http; } throw new AssertionError("expected error " + part); }

    public static void main(String[] x) throws Exception {
        // ---- 1 + 2: registry, create, list, permanent
        File d = tmp(); final List<String> systems = new CopyOnWriteArrayList<>();
        BotRuntime.Llm echo = (sys, ctx) -> { systems.add(sys); return "echo: " + ctx.get(ctx.size() - 1).text; };
        BotRuntime rt = new BotRuntime(d, echo, null);
        BotRuntime.Bot max = rt.create("Max (Manager)", "You manage the other bots. Be exact.");
        ok(max.id != null && max.id.length() > 20, "unique id"); eq(max.status, "idle", "new bot idle"); ok(max.lastActive > 0, "lastActive set");
        BotRuntime.Bot avil = rt.create("Avil", null); eq(avil.description, "", "optional description");
        ok(!max.id.equals(avil.id), "ids differ");
        eq(rt.list().size(), 2, "list has both"); eq(rt.list().get(0).name, "Max (Manager)", "list keeps order");
        eq(expectErr(() -> rt.create("  ", "x"), "needs a name"), 400, "empty name 400");
        eq(expectErr(() -> rt.create("avil", "x"), "already exists"), 409, "duplicate name 409");
        eq(expectErr(() -> rt.delete(max.id), "confirmation required"), 409, "unconfirmed delete refused");
        eq(expectErr(() -> rt.deleteBot(max.id, false), "confirmation required"), 409, "deleteBot unconfirmed refused");
        eq(rt.list().size(), 2, "refused delete keeps bot");
        {   // v0.8.10 confirmed delete removes everything for that bot
            File dd = Files.createTempDirectory("del").toFile();
            BotRuntime dr = new BotRuntime(dd, echo, null);
            BotRuntime.Bot gone = dr.create("Temp", "t"); BotRuntime.Bot keep = dr.create("Keep", "k");
            dr.prompt(gone.id, "remember apples"); dr.memory.add(gone.id, dr.transcript(gone.id, 0, 0), System.currentTimeMillis());
            File ws = new File(dd, "workspace/" + gone.id); ws.mkdirs(); Files.write(new File(ws, "f.txt").toPath(), "x".getBytes("UTF-8"));
            dr.schedule(gone.id, "interval", System.currentTimeMillis() + 3_600_000L, 3_600_000L, Arrays.asList("check"));
            ok(new File(dd, "transcripts/" + gone.id + ".jsonl").exists() && new File(dd, "memory/" + gone.id + ".json").exists() && dr.wakes().size() == 1, "delete setup");
            eq(dr.recentTurns(gone.id, 5).size(), 1, "v0.8.11 finished turn summary saved"); ok(!dr.wasDeleted(gone.id), "not deleted yet");
            dr.deleteBot(gone.id, true);
            eq(dr.recentTurns(gone.id, 5).size(), 0, "v0.8.11 saved turn summaries removed on delete"); ok(dr.wasDeleted(gone.id) && !dr.wasDeleted(keep.id), "v0.8.11 deleted id remembered, no re-import");
            eq(dr.deletions(5).size(), 1, "v0.8.11 audit list"); eq(dr.deletions(5).get(0).optString("name"), "Temp", "audit names the bot");
            ok(dr.bot(gone.id) == null && dr.list().size() == 1 && dr.bot(keep.id) != null, "registry removed, other bot kept");
            ok(!new File(dd, "transcripts/" + gone.id + ".jsonl").exists(), "transcript removed");
            ok(!new File(dd, "memory/" + gone.id + ".json").exists() && dr.memory.all(gone.id).isEmpty(), "memory removed");
            ok(!ws.exists(), "workspace files removed"); eq(dr.wakes().size(), 0, "schedules removed");
            String log = new String(Files.readAllBytes(new File(dd, "deletions.log").toPath()), "UTF-8");
            ok(log.contains(gone.id) && log.contains("\"confirmed\":true") && log.contains("Temp"), "audit log written");
            dr.shutdown();
            BotRuntime dr2 = new BotRuntime(dd, echo, null); ok(dr2.bot(gone.id) == null && dr2.wakes().isEmpty(), "delete persists"); dr2.shutdown();
        }
        rt.shutdown();
        BotRuntime rt2 = new BotRuntime(d, echo, null); eq(rt2.list().size(), 2, "registry persists"); eq(rt2.bot(max.id).description, "You manage the other bots. Be exact.", "description persists");
        rt2.importBot(avil.id, "Avil", "Researcher"); eq(rt2.list().size(), 2, "import keeps id, no duplicate"); eq(rt2.bot(avil.id).description, "Researcher", "import updates description");

        // ---- 3: conversation engine
        eq(rt2.prompt(max.id, "hello"), "echo: hello", "sync reply");
        List<BotRuntime.Turn> t = rt2.transcript(max.id, 0, 0);
        eq(t.size(), 2, "two turns"); eq(t.get(0).seq, 1, "seq 1"); eq(t.get(0).role, "user", "user role"); eq(t.get(1).role, "assistant", "assistant role"); eq(t.get(1).seq, 2, "seq 2");
        ok(t.get(1).timestamp >= t.get(0).timestamp, "timestamps"); ok(systems.get(systems.size() - 1).startsWith("You manage the other bots."), "description is system prompt");
        eq(rt2.bot(max.id).status, "idle", "idle after turn");
        eq(rt2.transcript(max.id, 1, 0).size(), 1, "after cursor"); eq(rt2.transcript(max.id, 0, 1).size(), 1, "limit");
        rt2.shutdown(); BotRuntime rt3 = new BotRuntime(d, echo, null); eq(rt3.transcript(max.id, 0, 0).size(), 2, "transcript persists (append-only file)");
        rt3.shutdown();

        // ---- 4 + 5: async handles and busy policies
        final CountDownLatch gate = new CountDownLatch(1); final AtomicInteger calls = new AtomicInteger();
        BotRuntime.Llm slow = (sys, ctx) -> { calls.incrementAndGet(); String last = ctx.get(ctx.size() - 1).text; if (last.startsWith("slow")) gate.await(10, TimeUnit.SECONDS); return "done " + last; };
        BotRuntime.Config c = new BotRuntime.Config(); c.workerPoolSize = 2;
        BotRuntime ar = new BotRuntime(tmp(), slow, c); BotRuntime.Bot a = ar.create("A", "");
        BotRuntime.TurnHandle h1 = ar.send(a.id, "slow one", BotRuntime.BusyPolicy.SUPERSEDE, null);
        ok(h1.turnId.startsWith("turn-"), "handle returned immediately"); ok(!h1.finished(), "not finished yet");
        Thread.sleep(150); eq(ar.turn(h1.turnId).status, "running", "running"); eq(ar.bot(a.id).status, "busy", "busy while running");
        eq(expectErr(() -> ar.send(a.id, "nope", BotRuntime.BusyPolicy.REJECT, null), "rejected"), 409, "REJECT gives 409");
        BotRuntime.TurnHandle q1 = ar.send(a.id, "q one", BotRuntime.BusyPolicy.QUEUE, null);
        BotRuntime.TurnHandle q2 = ar.send(a.id, "q two", BotRuntime.BusyPolicy.QUEUE, null);
        eq(q1.status, "pending", "queued pending"); eq(ar.status(a.id).getInt("queued"), 2, "two queued");
        gate.countDown(); ar.await(q2.turnId, 5000);
        eq(h1.status, "completed", "first completes"); eq(q1.reply, "done q one", "queue 1"); eq(q2.reply, "done q two", "queue 2");
        List<BotRuntime.Turn> at = ar.transcript(a.id, 0, 0);
        eq(at.get(2).text, "q one", "FIFO 1"); eq(at.get(4).text, "q two", "FIFO 2");
        eq(ar.bot(a.id).status, "idle", "idle at end");
        // supersede (default)
        final CountDownLatch never = new CountDownLatch(1);
        BotRuntime sr = new BotRuntime(tmp(), (sys, ctx) -> { String l = ctx.get(ctx.size() - 1).text; if (l.equals("long")) never.await(); return "r " + l; }, c);
        BotRuntime.Bot b = sr.create("B", "");
        BotRuntime.TurnHandle old = sr.send(b.id, "long", null, null); Thread.sleep(100);
        BotRuntime.TurnHandle nw = sr.send(b.id, "short", null, null); sr.await(nw.turnId, 5000);
        eq(old.status, "superseded", "default policy supersedes"); eq(nw.status, "completed", "new turn runs"); eq(nw.reply, "r short", "new reply");
        Thread.sleep(100); boolean oldReplied = false; for (BotRuntime.Turn tt : sr.transcript(b.id, 0, 0)) if (tt.text.equals("r long")) oldReplied = true;
        ok(!oldReplied, "superseded turn never appends a reply"); eq(sr.bot(b.id).status, "idle", "idle after supersede");
        BotRuntime fr = new BotRuntime(tmp(), (sys, ctx) -> { throw new Exception("brain down"); }, c); BotRuntime.Bot fb = fr.create("F", "");
        BotRuntime.TurnHandle fh = fr.send(fb.id, "hi", null, null); fr.await(fh.turnId, 5000); eq(fh.status, "failed", "failed status"); eq(fh.error, "brain down", "error text"); eq(fr.bot(fb.id).status, "idle", "idle after failure");
        {   // v0.8.11: finished turn status survives a restart
            BotRuntime fr2 = new BotRuntime(fr.dir, echo, c); ok(fr2.turn(fh.turnId) == null, "handle gone after restart");
            eq(fr2.turnSummary(fh.turnId).optString("status"), "failed", "failed status survives restart"); eq(fr2.turnSummary(fh.turnId).optString("error"), "brain down", "error survives restart");
            eq(fr2.recentTurns(null, 5).size(), 1, "recent turns from disk"); ok(fr2.turnSummary("turn-nope") == null, "unknown turn null"); fr2.shutdown();
            BotRuntime sr2 = new BotRuntime(sr.dir, echo, c); eq(sr2.turnSummary(old.turnId).optString("status"), "superseded", "superseded status survives restart"); eq(sr2.turnSummary(nw.turnId).optString("reply"), "r short", "completed reply survives restart");
            eq(sr2.recentTurns(b.id, 0).get(0).optString("turnId"), nw.turnId, "newest first"); sr2.shutdown();
        }
        eq(BotRuntime.BusyPolicy.parse(""), BotRuntime.BusyPolicy.SUPERSEDE, "default policy"); eq(BotRuntime.BusyPolicy.parse("queue"), BotRuntime.BusyPolicy.QUEUE, "parse queue");
        // worker pool limit
        final AtomicInteger live = new AtomicInteger(), peak = new AtomicInteger();
        BotRuntime.Config c1 = new BotRuntime.Config(); c1.workerPoolSize = 1;
        BotRuntime pr = new BotRuntime(tmp(), (sys, ctx) -> { int v = live.incrementAndGet(); peak.accumulateAndGet(v, Math::max); Thread.sleep(80); live.decrementAndGet(); return "ok"; }, c1);
        List<BotRuntime.TurnHandle> hs = new ArrayList<>(); for (int i = 0; i < 3; i++) hs.add(pr.send(pr.create("P" + i, "").id, "go", null, null));
        for (BotRuntime.TurnHandle hh : hs) pr.await(hh.turnId, 5000);
        eq(peak.get(), 1, "workerPoolSize caps concurrency"); for (BotRuntime.TurnHandle hh : hs) eq(hh.status, "completed", "pool turn done");

        // ---- 6: token budget, overflow summaries, long-term recall
        BotRuntime.Config cm = new BotRuntime.Config(); cm.tokenBudget = 60;
        final List<Integer> ctxSizes = new ArrayList<>(); final List<String> sys6 = new ArrayList<>();
        BotRuntime mr = new BotRuntime(tmp(), (sys, ctx) -> { int tok = 0; for (BotRuntime.Turn tt : ctx) tok += BotRuntime.tokens(tt.text); ctxSizes.add(tok); sys6.add(sys); return "noted"; }, cm);
        BotRuntime.Bot m = mr.create("M", "");
        mr.prompt(m.id, "My favourite colour is peach gold and I love sunflowers very much indeed.");
        for (int i = 0; i < 6; i++) mr.prompt(m.id, "Filler message number " + i + " about the weather and nothing else at all.");
        for (int s : ctxSizes) ok(s <= 60, "context within budget: " + s);
        ok(mr.bot(m.id).summarizedThrough > 0, "older turns summarized");
        ok(!mr.memory.all(m.id).isEmpty(), "long-term store has entries");
        List<BotRuntime.Memory.Entry> hits = mr.recall(m.id, "what is my favourite colour?", 3);
        ok(!hits.isEmpty() && hits.get(0).text.contains("peach gold"), "keyword recall finds the colour");
        mr.prompt(m.id, "Remind me of my favourite colour");
        ok(sys6.get(sys6.size() - 1).contains("peach gold"), "relevant memory injected into system prompt");
        eq(mr.transcript(m.id, 0, 0).size(), 16, "raw transcript stays complete (append-only)");
        BotRuntime mr2 = new BotRuntime(mr.dir, (s2, c2) -> "x", cm); ok(!mr2.recall(m.id, "sunflowers", 1).isEmpty(), "long-term store persists");

        // ---- 7: attachments
        final List<String> seen = new ArrayList<>();
        BotRuntime fa = new BotRuntime(tmp(), (sys, ctx) -> { seen.add(ctx.get(ctx.size() - 1).text); return "read"; }, null);
        BotRuntime.Bot f = fa.create("Reader", "");
        Files.write(new File(fa.workspace, "notes.txt").toPath(), "Peach and gold theme".getBytes("UTF-8"));
        new File(fa.workspace, "sub").mkdirs(); Files.write(new File(fa.workspace, "sub/pic.bin").toPath(), new byte[]{1, 0, 2, 3});
        BotRuntime.TurnHandle ah = fa.send(f.id, "Summarize [[file:sub/pic.bin]]", null, Arrays.asList("notes.txt")); fa.await(ah.turnId, 5000);
        ok(seen.get(0).contains("Peach and gold theme"), "text file injected"); ok(seen.get(0).contains("binary file, 4 bytes"), "binary gives metadata"); ok(seen.get(0).contains("sha-256"), "hash in metadata");
        ok(fa.transcript(f.id, 0, 0).get(0).text.contains("[attachments: notes.txt sub/pic.bin]"), "transcript notes attachments");
        eq(fa.resolveAttachments(Arrays.asList(new File(fa.workspace, "notes.txt").getAbsolutePath()), "").get(0).path, "notes.txt", "absolute path rewritten to workspace-relative");
        eq(expectErr(() -> fa.resolveAttachments(Arrays.asList("../registry.json"), ""), "outside the workspace"), 400, "path traversal blocked");
        expectErr(() -> fa.resolveAttachments(Arrays.asList("/etc/passwd"), ""), "outside the workspace");
        expectErr(() -> fa.resolveAttachments(Arrays.asList("missing.txt"), ""), "not found");
        Files.write(new File(fa.workspace, "empty.txt").toPath(), new byte[0]); expectErr(() -> fa.resolveAttachments(Arrays.asList("empty.txt"), ""), "empty");
        BotRuntime.Config cs = new BotRuntime.Config(); cs.maxFileBytes = 10; BotRuntime small = new BotRuntime(fa.dir, (s2, c2) -> "x", cs);
        eq(expectErr(() -> small.send(f.id, "x", null, Arrays.asList("notes.txt")), "over the cap of 10 bytes"), 413, "over-cap rejected");
        eq(small.transcript(f.id, 0, 0).size(), 2, "rejected prompt never enters the transcript");
        List<String> nine = new ArrayList<>(); for (int i = 0; i < 9; i++) { String nm = "f" + i + ".txt"; Files.write(new File(fa.workspace, nm).toPath(), "x".getBytes()); nine.add(nm); }
        expectErr(() -> fa.resolveAttachments(nine, ""), "At most 8 files");
        BotRuntime.Config big = new BotRuntime.Config(); big.maxFileBytes = 1L << 40; eq(new BotRuntime(tmp(), echo, big).cfg.maxFileBytes, 25L * 1024 * 1024, "cap never above 25 MiB");

        // ---- 8: inter-bot orchestration
        BotRuntime.Llm boss = (sys, ctx) -> {
            String l = ctx.get(ctx.size() - 1).text;
            if (sys.contains("Your name is Lead.") && l.startsWith("plan")) return "[[ask:Worker]] count the files";
            if (sys.contains("Your name is Lead.")) return "Final: " + l;
            if (sys.contains("Your name is Worker.")) return "12 files";
            return "?";
        };
        BotRuntime orr = new BotRuntime(tmp(), boss, null); BotRuntime.Bot lead = orr.create("Lead", ""); BotRuntime.Bot wk = orr.create("Worker", "");
        eq(orr.prompt(lead.id, "plan the day"), "Final: Reply from Worker: 12 files", "delegation result fed back");
        List<BotRuntime.Turn> lt = orr.transcript(lead.id, 0, 0), wt = orr.transcript(wk.id, 0, 0);
        eq(lt.get(1).text, "Delegated to Worker: count the files", "A records delegation"); eq(lt.get(1).delegatedTo, wk.id, "delegatedTo id");
        eq(wt.get(0).text, "Request from Lead: count the files", "B records inbound"); eq(wt.get(0).fromBot, lead.id, "fromBot id"); eq(wt.get(1).text, "12 files", "B reply in B transcript");
        eq(orr.delegate(lead.id, "worker", "again", 1), "12 files", "SDK delegate by name (case-insensitive)");
        BotRuntime.Llm loop = (sys, ctx) -> sys.contains("Your name is Ping.") ? "[[ask:Pong]] hi" : sys.contains("Your name is Pong.") ? "[[ask:Ping]] hi" : "x";
        BotRuntime lr = new BotRuntime(tmp(), loop, null); BotRuntime.Bot ping = lr.create("Ping", ""); lr.create("Pong", "");
        BotRuntime.TurnHandle lh = lr.send(ping.id, "start", null, null); lr.await(lh.turnId, 10000);
        eq(lh.status, "completed", "recursion stopped, turn still completes");
        boolean depthNote = false; for (String bn : new String[]{"Ping", "Pong"}) for (BotRuntime.Turn tt : lr.transcript(lr.byName(bn).id, 0, 0)) if (tt.text.contains("Delegation depth limit (4) reached")) depthNote = true;
        ok(depthNote, "depth limit error recorded");
        n++; try { lr.delegate(ping.id, "Pong", "x", 5); throw new AssertionError("depth 5 allowed"); } catch (BotRuntime.DepthLimitError e) { ok(e.getMessage().contains("depth limit"), "clear depth error"); }
        expectErr(() -> { try { orr.delegate(lead.id, "Nobody", "x", 1); } catch (BotRuntime.RuntimeError e) { throw e; } catch (Exception e) { throw new RuntimeException(e); } }, "No bot named");

        // ---- 9: scheduler, heartbeats, shared report log
        final long[] clock = {1_000_000L};
        BotRuntime.Config ck = new BotRuntime.Config(); ck.clock = () -> clock[0];
        BotRuntime sch = new BotRuntime(tmp(), (sys, ctx) -> "Report: " + ctx.get(ctx.size() - 1).text.split("\n")[1], ck);
        BotRuntime.Bot mgr = sch.create("Max (Manager)", "Report start to finish."); sch.setTasks(mgr.id, Arrays.asList("check builds"));
        BotRuntime.Wake w = sch.schedule(mgr.id, "hourly", clock[0] + 1000, 0, Arrays.asList("audit bots"));
        BotRuntime.Wake once = sch.schedule(mgr.id, "once", clock[0] + 500, 0, null);
        eq(sch.tick(5000), 0, "nothing due yet");
        clock[0] += 1000; eq(sch.tick(5000), 2, "both due");
        List<org.json.JSONObject> reps = sch.reports(0); eq(reps.size(), 2, "two reports logged");
        eq(reps.get(0).getString("status"), "completed", "report status"); eq(reps.get(0).getString("botName"), "Max (Manager)", "report bot");
        ok(reps.get(0).getString("report").startsWith("Report: 1. "), "report text from the bot");
        boolean hasTasks = false; for (BotRuntime.Turn tt : sch.transcript(mgr.id, 0, 0)) if (tt.text.contains("audit bots") && tt.text.contains("check builds")) hasTasks = true; ok(hasTasks, "wake reads task list");
        eq(sch.tick(5000), 0, "once does not repeat, hourly not due"); clock[0] += 3_600_000L; eq(sch.tick(5000), 1, "hourly repeats");
        eq(sch.wakes().size(), 2, "wakes persisted"); ok(!sch.wakes().get(1).active, "once inactive");
        expectErr(() -> sch.schedule(mgr.id, "interval", 0, 1000, null), "at least 60000"); expectErr(() -> sch.schedule(mgr.id, "weekly", 0, 0, null), "kind must be");
        eq(new BotRuntime(sch.dir, echo, ck).wakes().size(), 2, "schedule survives restart");

        // ---- App lock session (v0.8.9): only a fresh process or a manual lock asks for the code
        LockSession.resetForNewProcess(); ok(LockSession.lockOnCreate(), "fresh process starts locked");
        LockSession.markUnlocked(); ok(!LockSession.lockOnCreate(), "unlocked");
        LockSession.onActivityPaused(); LockSession.onActivityStopped(); LockSession.onActivityResumed(); ok(LockSession.isUnlocked(), "pause/stop/resume keep it unlocked");
        ok(!LockSession.lockOnCreate(), "activity re-creation (DeX, Multi-Window, rotation) stays unlocked");
        LockSession.manualLock(); ok(LockSession.lockOnCreate(), "manual lock locks");
        LockSession.markUnlocked(); LockSession.resetForNewProcess(); ok(!LockSession.isUnlocked(), "new process locks again");

        for (BotRuntime r : new BotRuntime[]{rt2, ar, sr, fr, pr, mr, mr2, fa, small, orr, lr, sch}) r.shutdown();
        System.out.println("BotRuntimeTest: " + n + " checks passed");
        System.exit(0);
    }
}
