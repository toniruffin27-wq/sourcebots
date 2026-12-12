package com.sourcebots.app;
import java.util.*;
/** Run: javac -d /tmp/ut app/src/main/java/com/sourcebots/app/{UpdateLogic,BuildLogic,ModelCycle}.java tests/ModelCycleTest.java && java -cp /tmp/ut com.sourcebots.app.ModelCycleTest */
public class ModelCycleTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got " + a + " want " + b); }
    static final List<String> POOL = Arrays.asList("google/gemma-4-31b-it:free", "nvidia/nemotron-3-ultra-550b-a55b:free", "qwen/qwen3-coder:free", "x-ai/thing:free", "meta/llama-3:free", "anthropic/claude-sonnet-4.5", "deepseek/deepseek-v3:free");

    public static void main(String[] x) throws Exception {
        // ---- order: first, then other free allowed models by preference; never paid/blocked; at most 4
        List<String> o = ModelCycle.order("google/gemma-4-31b-it:free", POOL, true, Collections.<String>emptySet());
        eq(o.size(), 4, "capped at MAX_MODELS");
        eq(o.get(0), "google/gemma-4-31b-it:free", "chosen model first");
        eq(o.contains("x-ai/thing:free") || o.contains("anthropic/claude-sonnet-4.5"), false, "no blocked/paid alternates");
        eq(o.get(1), "qwen/qwen3-coder:free", "coder preferred for code");
        eq(new HashSet<>(o).size(), 4, "no duplicates");
        List<String> av = ModelCycle.order("google/gemma-4-31b-it:free", Arrays.asList("google/gemma-4-31b-it:free", "meta/llama-3:free"), true, new HashSet<>(Arrays.asList("google/gemma-4-31b-it:free")));
        eq(av.toString(), "[meta/llama-3:free, google/gemma-4-31b-it:free]", "avoided model goes last (last resort)");
        eq(ModelCycle.order("google/gemma-4-31b-it:free", POOL, true, new HashSet<>(Arrays.asList("google/gemma-4-31b-it:free"))).contains("google/gemma-4-31b-it:free"), false, "avoided model dropped when enough others");
        eq(ModelCycle.order("", Arrays.asList("a/b:free"), false, null).toString(), "[a/b:free]", "blank first = pool only");
        eq(ModelCycle.order("only/one:free", null, false, null).toString(), "[only/one:free]", "no pool still tries the chosen model");

        // ---- 1. HTTP 429 fallback across free models
        final List<String> asked = new ArrayList<>();
        ModelCycle.Outcome r1 = ModelCycle.run(o, m -> { asked.add(m); return asked.size() < 3 ? new ModelCycle.Reply(429, "{\"error\":\"rate\"}") : new ModelCycle.Reply(200, "ok"); });
        eq(r1.exhausted, false, "not exhausted");
        eq(r1.model, o.get(2), "third model answered after two 429s");
        eq(asked.toString(), o.subList(0, 3).toString(), "failed models are not asked twice, next one is");
        eq(r1.reply.text, "ok", "reply kept");
        eq(r1.notes.toString(), "[" + o.get(0) + ": HTTP 429, " + o.get(1) + ": HTTP 429]", "notes say which models were busy");
        // transient 502/503/504 also cycle
        for (int code : new int[]{502, 503, 504}) {
            final int cc = code; final int[] k = {0};
            ModelCycle.Outcome t = ModelCycle.run(o, m -> k[0]++ == 0 ? new ModelCycle.Reply(cc, "") : new ModelCycle.Reply(200, "fine"));
            eq(t.model, o.get(1), code + " moves to the next free model");
        }
        // all busy -> exhausted (caller then uses the tablet brain)
        ModelCycle.Outcome r2 = ModelCycle.run(o, m -> new ModelCycle.Reply(429, ""));
        eq(r2.exhausted, true, "all 429 = exhausted"); eq(r2.tried.size(), 4, "every candidate tried"); eq(r2.reply == null, true, "no reply");
        // a refused key or a bad request does NOT cycle
        final int[] cnt = {0};
        ModelCycle.Outcome r3 = ModelCycle.run(o, m -> { cnt[0]++; return new ModelCycle.Reply(401, "no"); });
        eq(cnt[0], 1, "401 stops at once"); eq(r3.reply.code, 401, "401 returned");
        // offline stops at once
        final int[] c2 = {0};
        ModelCycle.Outcome r4 = ModelCycle.run(o, m -> { c2[0]++; throw new java.io.IOException("down"); });
        eq(r4.unreachable, true, "offline flagged"); eq(c2[0], 1, "offline not retried on every model");
        // an empty 200 is flagged retry by the caller
        ModelCycle.Outcome r5 = ModelCycle.run(o, m -> m.equals(o.get(0)) ? new ModelCycle.Reply(200, "", true) : new ModelCycle.Reply(200, "text"));
        eq(r5.model, o.get(1), "empty answer moves on");
        eq(ModelCycle.shouldCycle(429) && ModelCycle.shouldCycle(503) && !ModelCycle.shouldCycle(400) && !ModelCycle.shouldCycle(200) && !ModelCycle.shouldCycle(401), true, "cycle codes");

        // ---- 2. truncation: finish_reason length -> continuation, merged into a complete reply
        String cut = "SUMMARY:\nNew music app.\n=== NEWFILE: app/src/main/java/a/A.java\nclass A {}\n=== END\n=== NEWFILE: app/src/main/java/a/B.java\nclass B {\n  int x";
        eq(BuildLogic.truncation(cut), "app/src/main/java/a/B.java", "unfinished file named");
        eq(BuildLogic.dropUnfinished(cut).endsWith("class A {}\n=== END\n"), true, "unfinished block dropped");
        final List<String> prompts = new ArrayList<>();
        String done = ModelCycle.finishReply(new ModelCycle.Answer(cut, "length", "m"), (kept, prompt) -> { prompts.add(prompt); return new ModelCycle.Answer("=== NEWFILE: app/src/main/java/a/B.java\nclass B { int x; }\n=== END\n", "stop", "m"); }, 3);
        eq(prompts.size(), 1, "one follow-up pass"); eq(prompts.get(0).contains("app/src/main/java/a/B.java"), true, "follow-up names the unfinished file");
        eq(BuildLogic.truncation(done), null, "merged reply complete");
        BuildLogic.Plan merged = BuildLogic.parse(done);
        eq(merged.edits.size(), 2, "both files present after merge"); eq(merged.edits.get(1).content, "class B { int x; }\n", "second file whole");
        // cut exactly between files (finish=length, nothing unfinished): continue with remaining files
        final List<String> p2 = new ArrayList<>();
        String between = "SUMMARY:\nx\n=== NEWFILE: a/A.java\nclass A {}\n=== END\n";
        String d2 = ModelCycle.finishReply(new ModelCycle.Answer(between, "length", "m"), (k, pr) -> { p2.add(pr); return new ModelCycle.Answer("=== NEWFILE: a/C.java\nclass C {}\n=== END\n", "stop", "m"); }, 3);
        eq(BuildLogic.parse(d2).edits.size(), 2, "files before and after the cut kept");
        eq(p2.get(0).contains("remaining files"), true, "between-files prompt");
        // complete reply, finish=stop: no follow-up
        final int[] f = {0};
        ModelCycle.finishReply(new ModelCycle.Answer(between, "stop", "m"), (k, pr) -> { f[0]++; return new ModelCycle.Answer("", "", ""); }, 3);
        eq(f[0], 0, "no follow-up when complete");
        // keeps cut-off block when the model gives up (so the checker rejects instead of silently dropping a file)
        String gu = ModelCycle.finishReply(new ModelCycle.Answer(cut, "length", "m"), (k, pr) -> new ModelCycle.Answer("DONE", "stop", "m"), 3);
        eq(BuildLogic.truncation(gu) != null, true, "still flagged truncated");
        // passes are bounded
        final int[] g = {0};
        ModelCycle.finishReply(new ModelCycle.Answer(cut, "length", "m"), (k, pr) -> { g[0]++; return new ModelCycle.Answer("=== NEWFILE: z/Z.java\nclass Z {\n", "length", "m"); }, 3);
        eq(g[0], 3, "at most 3 follow-up passes");
        eq(ModelCycle.isCut("length") && ModelCycle.isCut("MAX_TOKENS") && !ModelCycle.isCut("stop") && !ModelCycle.isCut(""), true, "finish reasons");
        eq(ModelCycle.tokenLimitError("{\"error\":{\"message\":\"max_tokens is too large: 24000\"}}"), true, "token cap error");
        eq(ModelCycle.tokenLimitError("{\"error\":\"bad key\"}"), false, "other 400 is not a cap error");

        // ---- 3. retry loop feeds back the EXACT validation error
        final List<String> fb = new ArrayList<>(), prevs = new ArrayList<>();
        String goodReply = "SUMMARY: ok\n=== NEWFILE: a/A.java\nclass A {}\n=== END\n";
        String res = ModelCycle.refine((prev, feedback, attempt) -> { prevs.add(prev); fb.add(feedback); return attempt == 1 ? "SUMMARY: x\n=== FILE: a/B.java\nwhole file\n" : goodReply; }, reply -> BuildLogic.parse(reply), 3);
        eq(res, goodReply, "second try accepted");
        eq(fb.get(0), null, "first try has no feedback");
        eq(fb.get(1).contains("The AI's change for a/B.java has no SEARCH/REPLACE block."), true, "exact parse error fed back");
        eq(prevs.get(1).startsWith("SUMMARY: x"), true, "previous reply handed back");
        final int[] tries = {0};
        try { ModelCycle.refine((pv, fk, at) -> { tries[0]++; return "=== FILE: a/B.java\nx\n"; }, reply -> BuildLogic.parse(reply), 3); throw new AssertionError("should fail"); }
        catch (Exception e) { n++; eq(tries[0], 3, "3 attempts"); eq(e.getMessage().contains("rejected after 3 tries") && e.getMessage().contains("no SEARCH/REPLACE"), true, "final message carries last error"); }
        System.out.println("ModelCycleTest PASS " + n + " checks");
    }
}
