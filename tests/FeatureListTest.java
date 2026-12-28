package com.sourcebots.app;
/** Run: javac -d /tmp/ut app/src/main/java/com/sourcebots/app/FeatureList.java tests/FeatureListTest.java && java -cp /tmp/ut com.sourcebots.app.FeatureListTest */
public class FeatureListTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got " + a + " want " + b); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    public static void main(String[] x) {
        ok(FeatureList.ALL.length >= 60, "enough items: " + FeatureList.ALL.length);
        ok(FeatureList.count(FeatureList.BUILT) >= 25, "built " + FeatureList.count(FeatureList.BUILT));
        ok(FeatureList.count(FeatureList.DOABLE) >= 0, "doable " + FeatureList.count(FeatureList.DOABLE));
        ok(FeatureList.count(FeatureList.DECLINED) >= 15, "declined " + FeatureList.count(FeatureList.DECLINED));
        eq(FeatureList.count(FeatureList.BUILT) + FeatureList.count(FeatureList.DOABLE) + FeatureList.count(FeatureList.DECLINED),
                FeatureList.ALL.length, "all items have a known status");

        boolean handoff = false, rundown = false, pay = false, vault = false, chat = false, voice = false, helper = false, hands = false, sched = false, share = false, drive = false, email = false, lock = false, clip = false;
        boolean attach = false, stream = false, tasks = false, widgets = false, push = false, vision = false, ocrPick = false;
        boolean autogrant = false, passwords = false, secure = false, banks = false, ocrOverlay = false, autoinstall = false, card = false, wake = false, buildTab = false, bgLoc = false, bypass = false, sms = false;
        for (FeatureList.Item it : FeatureList.ALL) {
            ok(it.name != null && !it.name.trim().isEmpty(), "name");
            ok(it.api != null && !it.api.trim().isEmpty(), "api for " + it.name);
            ok(it.note != null && it.note.length() > 20, "note for " + it.name);
            ok(FeatureList.BUILT.equals(it.status) || FeatureList.DOABLE.equals(it.status) || FeatureList.DECLINED.equals(it.status), "status " + it.name);
            ok(!hasForbidden(it.name + " " + it.api + " " + it.note), "forbidden in " + it.name);
            String blob = (it.name + " " + it.note + " " + it.api).toLowerCase();
            if (FeatureList.BUILT.equals(it.status)) {
                if (blob.contains("chat with a bot")) chat = true;
                if (blob.contains("open dialogue")) voice = true;
                if (blob.contains("helper bubble") && blob.contains("accessibilityservice")) helper = true;
                if (blob.contains("hands") && blob.contains("performaction")) hands = true;
                if (it.name.toLowerCase().equals("schedules")) sched = true;
                if (blob.contains("share text")) share = true;
                if (blob.contains("google drive")) drive = true;
                if (it.name.toLowerCase().startsWith("email")) email = true;
                if (it.name.toLowerCase().equals("app lock")) lock = true;
                if (blob.contains("hand-over") && blob.contains("keystore") && blob.contains("hand-over")) vault = true;
                if (blob.contains("pbkdf2") && blob.contains("not a certified payment system")) pay = true;
                if (blob.contains("rundown") && blob.contains("utteranceprogresslistener") && blob.contains("nothing was logged today")) rundown = true;
                if (blob.contains("send_to_bot") && blob.contains("get_signing_certificates") && blob.contains("draft")) handoff = true;
                if (blob.contains("mediacodec")) clip = true;
                if (blob.contains("attach files") || blob.contains("attach a file")) attach = true;
                if (blob.contains("streaming") && blob.contains("typed")) stream = true;
                if (blob.contains("notifications for tasks")) tasks = true;
                if (blob.contains("appwidgetprovider")) widgets = true;
                if (blob.contains("8097") && blob.contains("schedule")) push = true;
                if (blob.contains("photo you pick") && blob.contains("vision")) vision = true;
                if (blob.contains("read text out of a photo") || blob.contains("read all the text")) ocrPick = true;
            }
            if (FeatureList.DECLINED.equals(it.status)) {
                if (blob.contains("permission") && (blob.contains("by itself") || blob.contains("grant"))) autogrant = true;
                if (blob.contains("password field")) passwords = true;
                if (blob.contains("protected system windows") || blob.contains("secure (")) secure = true;
                if (blob.contains("banking") || blob.contains("wallet")) banks = true;
                if (blob.contains("helper") && (blob.contains("ocr") || blob.contains("vision") || blob.contains("pictures"))) ocrOverlay = true;
                if (blob.contains("installing") && blob.contains("by itself")) autoinstall = true;
                if (blob.contains("security code") || blob.contains("cvc")) card = true;
                if (blob.contains("wake word") && blob.contains("hotworddetectionservice")) wake = true;
                if (blob.contains("building apps on this tablet")) buildTab = true;
                if (blob.contains("background") && blob.contains("location")) bgLoc = true;
                if (blob.contains("bypassing the app lock")) bypass = true;
                if (blob.contains("sms inbox") || blob.contains("call log")) sms = true;
            }
        }
        ok(vault, "built has the hand-over panel");
        ok(pay, "built has PIN payments with the plain disclaimer");
        ok(rundown, "built has the Rundown from real logs");
        ok(handoff, "built has the Great Source hand-off");
        ok(chat && voice && helper && hands && sched && share && drive && email && lock && clip, "built coverage " + chat + voice + helper + hands + sched + share + drive + email + lock + clip);
        ok(attach && stream && tasks && widgets && push && vision && ocrPick, "former doable items are now built");
        ok(autogrant && passwords && secure && banks && ocrOverlay && autoinstall && card && wake && buildTab && bgLoc && bypass && sms, "declined coverage");

        String page = FeatureList.pageText();
        ok(page.startsWith("What works and what's not yet"), "page title");
        ok(page.contains("Built") && page.contains("Declined"), "built and declined sections");
        ok(FeatureList.count(FeatureList.DOABLE) == 0 || page.contains("Doable later"), "doable section only if items remain");
        ok(page.contains("Android:"), "apis on the page");
        ok(!hasForbidden(page), "page clean");
        ok(!hasForbidden(FeatureList.intro()), "intro clean");
        ok(!hasForbidden(FeatureList.notYetSummary()), "summary clean");
        ok(!hasForbidden(FeatureList.allWords()), "all words clean");
        ok(hasForbidden("talks like grok today"), "detects grok");
        ok(hasForbidden("see x.ai docs"), "detects x.ai");
        ok(hasForbidden("an xAI model"), "detects xAI");
        ok(!hasForbidden("background location stays off"), "ordinary text is fine");
        ok(FeatureList.notYetSummary().contains("What works and what's not yet"), "summary points at the page");
        ok(FeatureList.notYetSummary().contains("attaching files"), "summary still mentions attachments");
        ok(FeatureList.heading(FeatureList.BUILT).equals("Built"), "heading built");
        ok(FeatureList.line(FeatureList.ALL[0]).contains("Android:"), "line has api");
        // Every built/doable/declined heading note is present on the page
        ok(page.contains(FeatureList.headingNote(FeatureList.BUILT)), "built note");
        ok(page.contains(FeatureList.headingNote(FeatureList.DECLINED)), "declined note");
        System.out.println("FeatureListTest PASS (" + n + " checks)");
    }

    static boolean hasForbidden(String s) {
        if (s == null) return false;
        String u = s.toLowerCase();
        if (u.contains("x.ai")) return true;
        int i = 0;
        while (true) {
            int at = u.indexOf("grok", i);
            if (at < 0) break;
            boolean left = at == 0 || !nameChar(u.charAt(at - 1));
            boolean right = at + 4 >= u.length() || !nameChar(u.charAt(at + 4));
            if (left && right) return true;
            i = at + 4;
        }
        i = 0;
        while (true) {
            int at = u.indexOf("xai", i);
            if (at < 0) break;
            boolean left = at == 0 || !nameChar(u.charAt(at - 1));
            boolean right = at + 3 >= u.length() || !nameChar(u.charAt(at + 3));
            if (left && right) return true;
            i = at + 3;
        }
        return false;
    }
    static boolean nameChar(char c) { return (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9'); }
}
