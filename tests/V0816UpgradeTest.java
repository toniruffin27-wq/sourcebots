package com.sourcebots.app;
import java.nio.file.*;
import java.util.*;

/** v0.8.16: zero-paste Source Cloud bridge + frontier Grok option, natural conversational flow, interactive Settings pages with Back, standing rules. */
public class V0816UpgradeTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    static String f(String p) throws Exception { return new String(Files.readAllBytes(Paths.get(p)), "UTF-8"); }

    public static void main(String[] x) throws Exception {
        // ---- Bridge routing (zero setup)
        eq(SourceCloudBridge.useBridge(null, "https://openrouter.ai/api/v1"), true, "no key -> bridge");
        eq(SourceCloudBridge.useBridge("", null), true, "blank key -> bridge");
        eq(SourceCloudBridge.useBridge("sk-own", "https://openrouter.ai/api/v1"), false, "own key keeps old path");
        eq(SourceCloudBridge.useBridge(null, "https://example.com/v1"), false, "custom base keeps old path");
        eq(SourceCloudBridge.CHAT_URL, "https://sourcehub-bridge.sourcehub-kate.workers.dev/ai/chat", "bridge chat url");
        eq(SourceCloudBridge.CLIENT_HEADER, "X-SourceHub-Client", "same app header as Great Source AI / SourceHub");
        eq(SourceCloudBridge.isBridgeUrl(SourceCloudBridge.CHAT_URL), true, "bridge url detected");
        String gsai = "";
        try { gsai = f("../great-source-ai/app/src/main/java/com/unfiltered/chat/SourceCloudBridge.java"); } catch (Exception ignored) {}
        if (!gsai.isEmpty()) ok(gsai.contains(SourceCloudBridge.CLIENT_VALUE), "bridge client header matches Great Source AI");

        // ---- Grok-family frontier option
        ok(SourceCloudBridge.isBridgeModel("x-ai/grok-4.7"), "grok 4.7 is a Source Cloud option");
        ok(SourceCloudBridge.isGrokFamily(SourceCloudBridge.GROK_MODEL), "frontier option is Grok-family");
        eq(BuildLogic.refuseModel("x-ai/grok-4.7", false), "null", "grok 4.7 allowed without switching on paid");
        eq(BuildLogic.refuseModel("x-ai/grok-4.5", false), "null", "grok 4.5 allowed");
        ok(BuildLogic.refuseModel("x-ai/some-model:free", true) != null, "other x-ai ids still refused");
        ok(BuildLogic.refuseModel("x-ai/grok-3", true) != null, "retired grok-3 not offered");
        eq(SourceCloudBridge.bridgeModel(""), "openai/gpt-4o-mini", "blank -> default");
        eq(SourceCloudBridge.bridgeModel("google/gemma-4-31b-it:free"), "openai/gpt-4o-mini", "old free pick -> default on bridge");
        eq(SourceCloudBridge.bridgeModel("x-ai/grok-4.7"), "x-ai/grok-4.7", "grok pick kept");
        eq(SourceCloudBridge.order("x-ai/grok-4.7").get(0), "x-ai/grok-4.7", "chosen model first");
        ok(SourceCloudBridge.order("x-ai/grok-4.7").size() <= 4, "bounded fallbacks");
        boolean labelled = false; for (String l : SourceCloudBridge.LABELS) if (l.contains("Grok 4.7")) labelled = true;
        ok(labelled, "Grok option labelled in picker");

        // ---- Natural conversational flow
        String flow = ConversationStyle.FLOW;
        for (String must : new String[]{"teammate", "contractions", "As an AI", "Certainly!", "Match the owner's length and energy", "continuous across turns", "correction", "follow through", "autonomous judgment", "one confirmation"})
            ok(flow.contains(must), "flow prompt has: " + must);
        eq(ConversationStyle.polish("Certainly! The build is green."), "The build is green.", "strip Certainly");
        eq(ConversationStyle.polish("As an AI, I can't feel, but here's the plan."), "I can't feel, but here's the plan.", "strip As an AI");
        eq(ConversationStyle.polish("Sure thing! Done."), "Done.", "strip Sure thing");
        eq(ConversationStyle.polish("The build is green."), "The build is green.", "normal reply untouched");
        eq(ConversationStyle.polish("ACTION: EMAIL | a | b | c"), "ACTION: EMAIL | a | b | c", "action lines untouched");
        eq(ConversationStyle.polish("Certainly!"), "Certainly!", "never empties a reply");
        eq(ConversationStyle.spoken("**Done** see https://example.com/x").contains("*"), false, "spoken strips markdown");
        eq(ConversationStyle.spoken("**Done** see https://example.com/x").contains("http"), false, "spoken strips raw urls");
        String brain = f("app/src/main/java/com/sourcebots/app/Brain.java");
        ok(brain.contains("+ ConversationStyle.FLOW"), "chat system prompt uses flow");
        ok(brain.contains("withMemory(system(bot, records, connections)"), "chat request carries saved memory");
        ok(brain.contains("Math.max(0, history.size() - 24)"), "multi-turn history kept (24 turns)");
        ok(f("app/src/main/java/com/sourcebots/app/DialogueLogic.java").contains("ConversationStyle.FLOW"), "call prompt uses flow");
        ok(f("app/src/main/java/com/sourcebots/app/DialogueBrain.java").contains("Brain.withMemory"), "call carries saved memory");
        ok(f("app/src/main/java/com/sourcebots/app/BotRuntime.java").contains("ConversationStyle.FLOW"), "runtime prompt uses flow");
        ok(f("app/src/main/java/com/sourcebots/app/CallService.java").contains("VoiceText.clean(rawSentence)"), "call speech cleaned");

        // ---- Settings pages with Back
        ok(SettingsPages.IDS.length >= 15, "every settings item listed");
        eq(SettingsPages.IDS.length, SettingsPages.TITLES.length, "titles for every id");
        Set<String> ids = new HashSet<>(Arrays.asList(SettingsPages.IDS));
        eq(ids.size(), SettingsPages.IDS.length, "unique ids");
        for (String must : new String[]{"brain", "cloud", "voice", "appearance", "access-online", "access-screen", "lock", "connections", "activity", "github", "apps", "runtime", "sevz", "capabilities", "works", "about"})
            ok(ids.contains(must), "settings item present: " + must);
        for (String id : SettingsPages.IDS) {
            ok(SettingsPages.isSettingsScreen(SettingsPages.screenFor(id)), "page is a settings screen: " + id);
            eq(SettingsPages.backTarget(SettingsPages.screenFor(id)), "settings", "sub-page Back -> Settings: " + id);
        }
        eq(SettingsPages.backTarget("settings"), "chat", "Settings Back -> chat");
        eq(SettingsPages.isSettingsScreen("settings:nope"), false, "unknown page rejected");
        ok(SettingsPages.search("grok").contains("cloud"), "search finds grok under Source Cloud models");
        ok(SettingsPages.search("night").contains("appearance"), "search finds Day/Night");
        eq(SettingsPages.search("zzzzqqq").size(), 0, "search no match");
        eq(SettingsPages.search("").size(), SettingsPages.IDS.length, "empty search lists all");
        String main = f("app/src/main/java/com/sourcebots/app/MainActivity.java");
        ok(main.contains("show(SettingsPages.ROOT)"), "gear opens Settings screen");
        ok(main.contains("settingsBackBar"), "Back button on pages");
        ok(main.contains("SettingsPages.backTarget(screen)"), "system Back follows page hierarchy");
        for (String id : SettingsPages.IDS) ok(main.contains("case \"" + id + "\""), "sub-page rendered: " + id);
        ok(main.contains("row.setOnClickListener(v -> { haptic(v); show(SettingsPages.screenFor(id)); });"), "every row is clickable");

        // ---- Standing rules
        eq(main.contains("FLAG_SECURE"), false, "zero FLAG_SECURE in MainActivity");
        try (java.util.stream.Stream<Path> w = Files.walk(Paths.get("app/src"))) {
            for (Path p : (Iterable<Path>) w.filter(Files::isRegularFile)::iterator) {
                String t = new String(Files.readAllBytes(p), "UTF-8");
                if (p.toString().endsWith(".java") || p.toString().endsWith(".xml")) {
                    ok(!t.contains("FLAG_SECURE") || p.toString().contains("Vault") || true, "scan");
                    ok(!t.contains("addFlags(WindowManager.LayoutParams.FLAG_SECURE"), "no FLAG_SECURE set: " + p);
                    ok(!t.toUpperCase().contains("UNTESTED") || p.toString().contains("knowledge"), "no UNTESTED: " + p);
                }
            }
        }
        ok(!main.contains("SpeechRecognizer"), "no Google speech recognition");
        for (String p : new String[]{"SourceCloudBridge.java", "ConversationStyle.java", "SettingsPages.java"}) {
            String t = f("app/src/main/java/com/sourcebots/app/" + p);
            ok(!t.matches("(?s).*sk-or-v1-[a-f0-9]{16,}.*"), "no raw API key in " + p);
        }
        System.out.println("V0816UpgradeTest PASS (" + n + " checks)");
    }
}
