package com.sourcebots.app;

import java.util.Locale;

/**
 * v0.8.16: the Settings index. Every Settings item is a row that opens its own dedicated, interactive sub-page with a Back button.
 * Pure Java, unit-tested on a plain JVM (tests/SettingsPagesTest).
 */
final class SettingsPages {
    private SettingsPages() {}

    static final String ROOT = "settings";
    static final String PREFIX = "settings:";

    static final String[] IDS = {
            "brain", "cloud", "conversation", "memory", "voice", "appearance", "access-online", "access-screen",
            "lock", "connections", "activity", "github", "apps", "runtime", "sevz", "capabilities", "works", "about"};
    static final String[] TITLES = {
            "Brain", "Source Cloud models", "Conversation style", "Memory", "Voice", "Appearance (Day / Night)",
            "Online / web access", "Screen control (Hands)", "App lock", "Connections", "Activity log",
            "GitHub & Play Store", "Change or create apps", "Bot runtime", "Sevz core", "What bots can do",
            "What works and what's not yet", "About SourceBots"};
    static final String[] SUBTITLES = {
            "Where your bots think: Source Cloud, free models, tablet or Sevz core",
            "Pick the model, including the frontier Grok option. Connected automatically, nothing to paste",
            "How your bots talk: warm, direct, continuous back-and-forth",
            "Saved facts and preferences your bots remember across turns and apps",
            "Source Voice, voice choice and speed",
            "Switch between Day and Night",
            "Web search and the in-app browser",
            "Bots using the tablet with Hands",
            "Lock now and change your code",
            "How SourceBots emails, posts, buys, deletes or calls an API",
            "Every connection that ran",
            "Token and setup for builds",
            "Change, build and install apps through GitHub",
            "Local runtime API, bots and transcripts",
            "Sev's brain in Termux on this tablet",
            "Email, post, buy and delete, always with your say",
            "What this app can do on this tablet",
            "Version and what's new"};
    /** Extra words the Settings search matches. */
    static final String[] KEYWORDS = {
            "brain mode paid free tablet", "model grok gpt claude gemini deepseek llama qwen openrouter key base url cloud bridge",
            "conversation natural tone style flow", "memory remember facts preferences", "voice speech speak tts source voice",
            "appearance day night theme dark light", "online web access search browser internet", "screen control hands accessibility navigation",
            "lock code pin 0110 fingerprint face biometric assistant", "connections email post buy delete api", "activity log history", "github play store token",
            "apps change create build install", "runtime api token bots transcripts", "sevz sev termux core", "bots can do actions",
            "works not yet features", "about version"};

    static int indexOf(String id) { for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return i; return -1; }

    static boolean isSettingsScreen(String screen) { return ROOT.equals(screen) || (screen != null && screen.startsWith(PREFIX) && indexOf(screen.substring(PREFIX.length())) >= 0); }

    static String pageId(String screen) { return screen != null && screen.startsWith(PREFIX) ? screen.substring(PREFIX.length()) : null; }

    static String screenFor(String id) { return PREFIX + id; }

    /** Where Back goes: a sub-page returns to the Settings list, the Settings list returns to the chat. */
    static String backTarget(String screen) {
        if (screen != null && screen.startsWith(PREFIX)) return ROOT;
        return "chat";
    }

    /** Search: ids of rows whose title, subtitle or keywords contain every word of the query. */
    static java.util.List<String> search(String query) {
        java.util.List<String> out = new java.util.ArrayList<>();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.US);
        for (int i = 0; i < IDS.length; i++) {
            String hay = (TITLES[i] + " " + SUBTITLES[i] + " " + KEYWORDS[i]).toLowerCase(Locale.US);
            boolean hit = true;
            for (String w : q.split("\\s+")) if (!w.isEmpty() && !hay.contains(w)) { hit = false; break; }
            if (hit) out.add(IDS[i]);
        }
        return out;
    }
}
