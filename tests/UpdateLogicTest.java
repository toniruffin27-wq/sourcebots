package com.sourcebots.app;
import java.nio.file.*;
/** Run: javac -d /tmp/ut app/src/main/java/com/sourcebots/app/UpdateLogic.java tests/UpdateLogicTest.java && java -cp /tmp/ut com.sourcebots.app.UpdateLogicTest */
public class UpdateLogicTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got " + a + " want " + b); }
    public static void main(String[] x) throws Exception {
        eq(UpdateLogic.driveId("https://drive.google.com/uc?export=download&id=1-0qY2xC60VZDF4AYxAf_URa-sLgnMXO3"), "1-0qY2xC60VZDF4AYxAf_URa-sLgnMXO3", "uc link");
        eq(UpdateLogic.driveId("https://drive.google.com/file/d/1zmIuo7wqtn3xZhWEUierIqI4VUgj91ke/view?usp=drivesdk"), "1zmIuo7wqtn3xZhWEUierIqI4VUgj91ke", "view link");
        eq(UpdateLogic.driveId(" 1zmIuo7wqtn3xZhWEUierIqI4VUgj91ke "), "1zmIuo7wqtn3xZhWEUierIqI4VUgj91ke", "bare");
        eq(UpdateLogic.driveId("hello world"), null, "junk");
        UpdateLogic.App g = UpdateLogic.app("com.unfiltered.chat"), s = UpdateLogic.app("com.sourceai.sevz"), sb = UpdateLogic.app("com.sourcebots.app");
        eq(g.defaultId, "1zmIuo7wqtn3xZhWEUierIqI4VUgj91ke", "gsai id");
        eq(s.defaultId, "1-0qY2xC60VZDF4AYxAf_URa-sLgnMXO3", "sevz id");
        String C = UpdateLogic.CERT_GSAI_SEVZ;
        eq(UpdateLogic.refuse(g, "com.unfiltered.chat", C, 21, C, 19), null, "good update");
        eq(UpdateLogic.refuse(g, "com.unfiltered.chat", C, 21, null, 0), null, "fresh install");
        eq(UpdateLogic.refuse(g, "com.sourceai.sevz", C, 21, C, 19) != null, true, "wrong package");
        eq(UpdateLogic.refuse(g, "com.unfiltered.chat", UpdateLogic.CERT_LEGACY_SOURCEBOTS, 21, C, 19) != null, true, "wrong cert");
        eq(UpdateLogic.refuse(g, "com.unfiltered.chat", C, 18, C, 19) != null, true, "downgrade");
        eq(UpdateLogic.refuse(sb, "com.sourcebots.app", UpdateLogic.CERT_SOURCEBOTS, 7, UpdateLogic.CERT_SOURCEBOTS, 6), null, "self update");
        eq(UpdateLogic.refuse(sb, "com.sourcebots.app", UpdateLogic.CERT_LEGACY_SOURCEBOTS, 7, UpdateLogic.CERT_SOURCEBOTS, 6) != null, true, "self wrong key");
        eq(UpdateLogic.refuse(s, null, null, 0, null, 0) != null, true, "not apk");
        eq(UpdateLogic.isZipHeader(new byte[]{'P', 'K', 3, 4}), true, "zip");
        eq(UpdateLogic.isZipHeader("<htm".getBytes()), false, "html");
        eq(UpdateLogic.termuxArgs("sh ~/sev/sev-start status")[1], "sh ~/sev/sev-start status", "termux");
        eq(UpdateLogic.termuxArgs("a\nb"), null, "multi-line refused");
        eq(UpdateLogic.termuxArgs("  "), null, "empty refused");
        // knowledge folder: required facts present, no secrets, no vendor names
        StringBuilder all = new StringBuilder();
        try (DirectoryStream<Path> d = Files.newDirectoryStream(Paths.get("app/src/main/assets/knowledge"))) { for (Path p : d) all.append(new String(Files.readAllBytes(p), "UTF-8")).append('\n'); }
        String k = all.toString();
        for (String need : new String[]{"1zmIuo7wqtn3xZhWEUierIqI4VUgj91ke", "1-0qY2xC60VZDF4AYxAf_URa-sLgnMXO3", "74e8ddb446ff9d8b98a80f271e848c950239ab4e4ff109f4c514355d0ea60683", "/workspace/android-chat-v2", "/workspace/sevz", "com.unfiltered.chat", "com.sourceai.sevz"})
            eq(k.contains(need), true, "knowledge has " + need);
        eq(k.toLowerCase().matches("(?s).*(grok|xai|sk-or-|storepassword).*"), false, "knowledge clean");
        System.out.println("UpdateLogicTest PASS " + n + " checks");
    }
}
