package com.sourcebots.app;
import java.util.*;
/** Run: javac -d /tmp/ut app/src/main/java/com/sourcebots/app/DialogueLogic.java tests/DialogueLogicTest.java && java -cp /tmp/ut com.sourcebots.app.DialogueLogicTest */
public class DialogueLogicTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static List<String> stream(String... parts) {
        DialogueLogic.Splitter s = new DialogueLogic.Splitter(); List<String> out = new ArrayList<>();
        for (String p : parts) out.addAll(s.feed(p)); out.addAll(s.flush()); return out;
    }
    public static void main(String[] x) {
        // sentence by sentence while streaming
        DialogueLogic.Splitter sp = new DialogueLogic.Splitter();
        eq(sp.feed("Hello the"), "[]", "no sentence yet");
        eq(sp.feed("re! How are"), "[Hello there!]", "first sentence as soon as it ends");
        eq(sp.feed(" you? I'm"), "[How are you?]", "second sentence");
        eq(sp.flush(), "[I'm]", "rest on flush");
        eq(stream("Dr. Smith is here. Ok."), "[Dr. Smith is here., Ok.]", "abbreviation not a sentence end");
        eq(stream("It costs 3.50 today. Yes"), "[It costs 3.50 today., Yes]", "decimal not a sentence end");
        eq(stream("Tips:\n1. Sleep early.\n2. No screens."), "[Tips:, 1. Sleep early., 2. No screens.]", "list numbers stay with their item");
        eq(stream("Tips: 1. Sleep early. Done."), "[Tips: 1. Sleep early., Done.]", "inline list number");
        eq(stream("I have 25. Then go."), "[I have 25., Then go.]", "number at the end of a sentence still ends it");
        eq(stream("Line one\nLine two"), "[Line one, Line two]", "newline ends a sentence");
        eq(stream("<think>secret plan. more.</think>Hi there. Bye."), "[Hi there., Bye.]", "think dropped");
        eq(stream("Ok. <thi", "nk>hidden. stuff</th", "ink>Shown now."), "[Ok., Shown now.]", "think split across pieces");
        eq(stream("Sure.\nACTION|email|a@b.c|hi\nDone."), "[Sure., Done.]", "ACTION lines never spoken");
        eq(stream("**Bold** and `code` # head."), "[Bold and code head.]", "markdown stripped");
        eq(stream("See [the docs](https://x.y/z) or https://a.b/c now."), "[See the docs or a link now.]", "links");
        eq(stream("\uD83D\uDE00\n"), "[]", "emoji-only line skipped");
        String longText = new String(new char[300]).replace('\0', 'a').replaceAll("(a{20})", "$1 ");
        List<String> l = stream(longText);
        eq(l.size() >= 2, true, "long run without full stop is chunked");
        eq(l.get(0).length() <= DialogueLogic.MAX_CHUNK, true, "chunk size");
        // barge-in
        eq(DialogueLogic.bargeIn("the weather today", "The weather today is sunny and warm"), false, "echo of bot's own words ignored");
        eq(DialogueLogic.bargeIn("no wait tell me about dinner", "The weather today is sunny"), true, "her own words interrupt");
        eq(DialogueLogic.bargeIn("hmm", "anything"), false, "one word is not enough");
        eq(DialogueLogic.bargeIn("sunny pizza", "it is sunny"), false, "half echo is not enough");
        eq(DialogueLogic.bargeIn("pizza tonight", "it is sunny"), true, "two new words");
        eq(DialogueLogic.stopWord("Stop!"), true, "stop word");
        eq(DialogueLogic.stopWord("stop the music app"), false, "not just stop");
        eq(DialogueLogic.endWords("Hang up."), true, "hang up");
        eq(DialogueLogic.endWords("goodbye"), true, "goodbye");
        eq(DialogueLogic.endWords("say goodbye to my mum"), false, "not an end");
        // SSE
        eq(DialogueLogic.sseData("data: {\"a\":1}"), "{\"a\":1}", "sse data");
        eq(DialogueLogic.sseData("data: [DONE]"), "", "sse done");
        eq(DialogueLogic.sseData(": OPENROUTER PROCESSING"), "null", "sse comment");
        eq(DialogueLogic.sseData(""), "null", "sse blank");
        // fitting history for the tablet brain
        List<String[]> turns = new ArrayList<>();
        for (int i = 0; i < 20; i++) { turns.add(new String[]{"user", "question " + i + " " + "x".repeat(200)}); turns.add(new String[]{"assistant", "answer " + i + " " + "y".repeat(200)}); }
        List<String[]> f = DialogueLogic.fit(turns, 1000, 16);
        int tot = 0; for (String[] t : f) tot += t[1].length();
        eq(tot <= 1000, true, "fits budget");
        eq(f.get(0)[0], "user", "starts on her turn");
        eq(f.get(f.size() - 1)[1].startsWith("answer 19"), true, "keeps newest");
        List<String[]> one = new ArrayList<>(); one.add(new String[]{"user", "z".repeat(5000)});
        eq(DialogueLogic.fit(one, 1000, 16).get(0)[1].length(), 1000, "newest cut to fit");
        eq(DialogueLogic.fit(turns, 100000, 4).size() <= 4, true, "turn cap");
        // prompt
        String p = DialogueLogic.callPrompt("Nova", "helper", "", "Be kind.", "Saturday");
        eq(p.contains("Nova") && p.contains("Be kind.") && p.contains("cannot run actions") && p.contains("Never ask for or repeat passwords"), true, "call prompt");
        eq(p.toLowerCase().contains("grok"), false, "no outside assistant names");
        System.out.println("DialogueLogicTest PASS (" + n + " checks)");
    }
}
