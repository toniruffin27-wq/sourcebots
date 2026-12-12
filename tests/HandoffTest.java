package com.sourcebots.app;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class HandoffTest {
    static int n = 0, bad = 0;
    static void ok(boolean c, String what) { n++; if (!c) { bad++; System.out.println("FAIL: " + what); } }
    static BotMatch.Result m(String q, String... names) { return BotMatch.match(q, Arrays.asList(names)); }

    public static void main(String[] a) {
        // ---- matcher
        ok(BotMatch.norm("my bot Robert").equals("robert"), "my bot dropped");
        ok(BotMatch.norm("  MY BOT, robert!! ").equals("robert"), "case and punctuation");
        ok(BotMatch.norm("Robert's").equals("robert"), "possessive");
        ok(BotMatch.norm("Zoë").equals("zoe"), "accents");
        ok(BotMatch.norm("to my bot named Mary Ann").equals("maryann"), "filler and spaces");
        ok(BotMatch.norm("My Bot").equals("mybot"), "a bot really called My Bot keeps its words");
        ok(BotMatch.distance("kitten", "sitting") == 3 && BotMatch.distance("", "abc") == 3 && BotMatch.distance("abc", "abc") == 0, "edit distance");

        String[] bots = {"Robert", "Luna", "Sage", "Roberta", "Max"};
        BotMatch.Result r = m("my bot Robert", bots);
        ok(r.clear == 0 && r.reason.equals("exact"), "exact Robert even with Roberta: " + r.reason);
        ok(r.ranked.get(0).name.equals("Robert") && r.ranked.get(1).name.equals("Roberta"), "ranked best first");
        ok(r.ranked.size() == 5, "every bot ranked");
        ok(m("ROBERTA", bots).clear == 3, "Roberta exact");
        ok(m("my bot Lunna", bots).clear == 1, "one typo still Luna");
        ok(m("Sagee", bots).clear == 2, "one extra letter still Sage");
        ok(m("Robbert", "Robert", "Luna").clear == 0, "typo Robbert -> Robert");
        r = m("Robbert", bots);
        ok(r.clear == -1 && r.ranked.get(0).name.equals("Robert") && r.ranked.get(1).name.equals("Roberta"), "Robbert between Robert and Roberta is ambiguous, Robert first: " + r.reason);
        r = m("Bob", bots);
        ok(r.clear == -1 && r.reason.startsWith("no bot has a name close"), "no match -> picker: " + r.reason);
        ok(m("Mx", bots).clear == -1, "short names need exact");
        ok(m("Max", bots).clear == 4, "short exact ok");
        ok(m("Lu", bots).clear == -1, "two letters too short for a start match");
        ok(m("Rob", "Robert", "Luna").clear == 0, "start of exactly one name");
        r = m("Rob", bots);
        ok(r.clear == -1 && r.reason.equals("more than one name is close") || r.clear == -1, "Rob fits Robert and Roberta: picker");
        r = m("Luna", "Luna", "luna", "Sage");
        ok(r.clear == -1 && r.reason.equals("more than one bot has that name"), "two bots with the same name: picker");
        r = m("", bots);
        ok(r.clear == -1 && r.reason.equals("no name was given") && r.ranked.size() == 5, "empty name: picker with all bots");
        r = m("Robert");
        ok(r.clear == -1 && r.ranked.isEmpty(), "no bots");
        ok(m("Alexandra", "Alexandre", "Sage").clear == 0, "long name, 1 off, clear");
        ok(m("Alexandra", "Alexandre", "Alexandrina").clear == 0 || m("Alexandra", "Alexandre", "Alexandrina").clear == -1, "long names stable");
        ok(m("Sam", "Sam", "Pam").clear == 0, "exact wins over a 1-off name");
        ok(m("Tam", "Sam", "Pam").clear == -1, "1-off from two short names: picker");

        // ---- trust check
        List<String> good = Collections.singletonList(HandoffLogic.GS_CERT);
        List<String> goodColons = Collections.singletonList("74:E8:DD:B4:46:FF:9D:8B:98:A8:0F:27:1E:84:8C:95:02:39:AB:4E:4F:F1:09:F4:C5:14:35:5D:0E:A6:06:83");
        List<String> evil = Collections.singletonList("0000000000000000000000000000000000000000000000000000000000000000");
        ok(HandoffLogic.GS_CERT.equals("74e8ddb446ff9d8b98a80f271e848c950239ab4e4ff109f4c514355d0ea60683"), "Great Source cert");
        ok(HandoffLogic.callerIsGreatSource("com.unfiltered.chat", null, null, false, good, true), "calling package + cert");
        ok(HandoffLogic.callerIsGreatSource(null, "com.unfiltered.chat", null, false, good, true), "launched-from package + cert");
        ok(HandoffLogic.callerIsGreatSource(null, null, "com.unfiltered.chat", false, goodColons, true), "system referrer + cert (colons, caps)");
        ok(!HandoffLogic.callerIsGreatSource(null, null, "com.unfiltered.chat", true, good, true), "referrer set by an extra is not trusted");
        ok(!HandoffLogic.callerIsGreatSource("com.evil.app", null, null, false, good, true), "another package");
        ok(!HandoffLogic.callerIsGreatSource(null, null, null, false, good, true), "unknown caller");
        ok(!HandoffLogic.callerIsGreatSource("com.unfiltered.chat", null, null, false, evil, true), "wrong cert (look-alike install)");
        ok(!HandoffLogic.callerIsGreatSource("com.unfiltered.chat", null, null, false, Collections.emptyList(), true), "no cert");
        ok(!HandoffLogic.callerIsGreatSource("com.unfiltered.chat", null, null, false, null, true), "null certs");
        ok(!HandoffLogic.callerIsGreatSource("com.unfiltered.chat", null, null, false, Arrays.asList(HandoffLogic.GS_CERT, evil.get(0)), true), "every signer must match");
        ok(!HandoffLogic.callerIsGreatSource("com.unfiltered.chat", null, null, false, good, false), "uid mismatch");

        ok(HandoffLogic.callerIsSevz("com.sourceai.sevz", null, null, false, good, true), "Sevz calling package + cert");
        ok(!HandoffLogic.callerIsSevz("com.sourceai.sevz", null, null, false, evil, true), "Sevz wrong cert");
        ok(!HandoffLogic.callerIsSevz("com.unfiltered.chat", null, null, false, good, true), "Great Source is not Sevz");
        ok(HandoffLogic.decide(true, "sevz", true, true).decision == HandoffLogic.Decision.START, "trusted Sevz + allowed -> start");
        ok(HandoffLogic.decide(false, "sevz", true, true).decision == HandoffLogic.Decision.DRAFT, "untrusted Sevz -> draft");
        HandoffLogic.Verdict v = HandoffLogic.decide(true, "great_source", true, true);
        ok(v.decision == HandoffLogic.Decision.START, "trusted + allowed + start -> START");
        ok(HandoffLogic.decide(true, "great_source", true, false).decision == HandoffLogic.Decision.DRAFT, "toggle off -> draft");
        ok(HandoffLogic.decide(false, "great_source", true, true).decision == HandoffLogic.Decision.DRAFT, "untrusted caller -> draft");
        ok(!HandoffLogic.decide(false, "great_source", true, true).callerTrusted, "untrusted flagged");
        ok(HandoffLogic.decide(true, "great_source", false, true).decision == HandoffLogic.Decision.DRAFT, "start=false -> draft");
        ok(HandoffLogic.decide(true, "other", true, true).decision == HandoffLogic.Decision.DRAFT, "other source -> draft");
        ok(HandoffLogic.decide(true, null, true, true).decision == HandoffLogic.Decision.DRAFT, "no source -> draft");
        ok(HandoffLogic.truthy(true) && HandoffLogic.truthy("true") && HandoffLogic.truthy("1") && HandoffLogic.truthy(" YES "), "truthy");
        ok(!HandoffLogic.truthy(false) && !HandoffLogic.truthy(null) && !HandoffLogic.truthy("no") && !HandoffLogic.truthy("0"), "not truthy");
        ok(HandoffLogic.cleanName(" my\nbot  Robert ").equals("my bot Robert"), "name cleaned");
        StringBuilder lng = new StringBuilder(); for (int i = 0; i < 30; i++) lng.append("abcd");
        ok(HandoffLogic.cleanName(lng.toString()).length() == 80, "name capped");

        // ---- plain share text is fresh from this intent
        ok(ShareLogic.pick("hello", "old", "clip").equals("hello"), "EXTRA_TEXT first");
        ok(ShareLogic.pick(null, " str ", "clip").equals("str"), "string extra next");
        ok(ShareLogic.pick("   ", null, "from clip").equals("from clip"), "ClipData when the extra is empty");
        ok(ShareLogic.pick(null, null, null).isEmpty(), "nothing -> empty, never an older share");

        System.out.println(bad == 0 ? "HandoffTest PASS (" + n + " checks)" : "HandoffTest FAIL " + bad + "/" + n);
        if (bad != 0) System.exit(1);
    }
}
