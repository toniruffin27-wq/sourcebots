package com.sourcebots.app;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * v0.8.5 pure rules (no Android classes, unit-tested on a plain JVM) for talking to free models:
 * cycle to the next free model on HTTP 429 / 5xx, finish a reply that was cut off, and retry a reply the checker rejected
 * with the exact error fed back. Free models only: nothing here can pick a paid or blocked model.
 */
final class ModelCycle {
    private ModelCycle() {}

    /** Most models tried for one question (the first plus alternates). */
    static final int MAX_MODELS = 4;
    /** Follow-up passes allowed to finish a reply that was cut off. */
    static final int CONTINUE_PASSES = 8;
    /** Whole-reply attempts when the checker rejects the AI's edits. */
    static final int ATTEMPTS = 4;

    static final class Reply {
        final int code; final String text; final boolean retry;
        Reply(int code, String text, boolean retry) { this.code = code; this.text = text == null ? "" : text; this.retry = retry; }
        Reply(int code, String text) { this(code, text, shouldCycle(code)); }
    }

    /** What a model said: text, finish_reason ("stop", "length", ...) and which model said it. */
    static final class Answer {
        final String text, finish, model;
        Answer(String text, String finish, String model) { this.text = text == null ? "" : text; this.finish = finish == null ? "" : finish; this.model = model == null ? "" : model; }
    }

    static final class Outcome {
        String model; Reply reply; boolean unreachable, exhausted;
        final List<String> tried = new ArrayList<>(), notes = new ArrayList<>();
    }

    interface Caller { Reply call(String model) throws Exception; }
    interface More { Answer next(String kept, String prompt) throws Exception; }
    interface Gen { String generate(String prevReply, String feedback, int attempt) throws Exception; }
    interface Check { void check(String reply) throws IllegalArgumentException; }

    /** Codes that mean "this model is busy right now, try another": rate limit, no credit, timeout, any server error (502/503/504 included). */
    static boolean shouldCycle(int code) { return code == 429 || code == 402 || code == 408 || code >= 500; }

    /** The model first, then other free, allowed models (best first), at most MAX_MODELS. Models in avoid go last. Never a paid or blocked id in the alternates. */
    static List<String> order(String first, Collection<String> pool, boolean forCode, Collection<String> avoid) {
        List<String> out = new ArrayList<>();
        List<String> alts = new ArrayList<>();
        String f = first == null ? "" : first.trim();
        if (pool != null) for (String id : pool) if (id != null && BuildLogic.isFreeId(id) && BuildLogic.refuseModel(id, false) == null && !id.equals(f) && !alts.contains(id)) alts.add(id);
        alts.sort((a, b) -> Integer.compare(BuildLogic.rank(a, forCode), BuildLogic.rank(b, forCode)));
        List<String> all = new ArrayList<>();
        if (!f.isEmpty()) all.add(f);
        all.addAll(alts);
        List<String> late = new ArrayList<>();
        for (String id : all) { if (avoid != null && avoid.contains(id) && all.size() > 1) late.add(id); else out.add(id); }
        if (out.size() > MAX_MODELS) return new ArrayList<>(out.subList(0, MAX_MODELS));   // enough fresh models: the avoided one is not asked again
        for (String id : late) if (out.size() < MAX_MODELS) out.add(id);               // otherwise it is the last resort
        return out;
    }

    /** Calls each model in turn until one gives a usable reply. A network error (offline) stops at once; every model busy = exhausted. */
    static Outcome run(List<String> order, Caller c) throws Exception {
        Outcome o = new Outcome();
        for (String m : order) {
            Reply r;
            o.tried.add(m);
            try { r = c.call(m); }
            catch (java.io.IOException e) { o.notes.add(m + ": unreachable"); o.unreachable = true; return o; }
            if (!r.retry) { o.model = m; o.reply = r; return o; }
            o.notes.add(m + ": HTTP " + r.code);
        }
        o.exhausted = true;
        return o;
    }

    static boolean isCut(String finish) { String f = finish == null ? "" : finish.toLowerCase(Locale.US); return f.equals("length") || f.equals("max_tokens") || f.equals("max_output_tokens"); }

    /** A 400 that complains about the output-token limit (so the caller can ask again with a smaller cap). */
    static boolean tokenLimitError(String body) {
        String b = body == null ? "" : body.toLowerCase(Locale.US);
        return b.contains("max_tokens") || b.contains("max tokens") || b.contains("maximum context") || b.contains("context length") || b.contains("too many tokens") || b.contains("max_completion_tokens");
    }

    /** Finishes a reply that was cut off (finish_reason length, or an unterminated block): asks the model to resend the unfinished file and the rest, up to passes times. */
    static String finishReply(Answer first, More more, int passes) throws Exception {
        String acc = first.text; String fin = first.finish;
        for (int i = 0; i < passes; i++) {
            String tr = BuildLogic.truncation(acc);
            if (tr == null && !isCut(fin)) break;
            String kept = tr == null ? acc : BuildLogic.dropUnfinished(acc);
            Answer b = more.next(kept, BuildLogic.continuePrompt(tr));
            String add = b.text.trim();
            if (add.isEmpty() || add.equalsIgnoreCase("DONE")) { if (tr == null) acc = kept; break; }   // an unfinished block stays, so the checker rejects it instead of dropping a file
            acc = kept + (kept.isEmpty() || kept.endsWith("\n") ? "" : "\n") + add;
            fin = b.finish;
        }
        return acc;
    }

    /** Asks for a reply, checks it, and on a rejection asks again (up to attempts) with the exact error. Throws with the last error when all fail. */
    static String refine(Gen g, Check c, int attempts) throws Exception {
        String prev = null, feedback = null, err = "";
        for (int a = 1; a <= attempts; a++) {
            String text = g.generate(prev, feedback, a);
            try { c.check(text); return text; }
            catch (IllegalArgumentException e) { err = e.getMessage() == null ? "invalid reply" : e.getMessage(); prev = text; feedback = BuildLogic.retryPrompt(err); }
        }
        throw new Exception("The AI's change was rejected after " + attempts + " tries. Last problem: " + err + " Nothing was changed; try a smaller or clearer request.");
    }
}
