package com.sourcebots.app;
import java.util.*;
/** v0.8.16/0.8.17: Settings index ids, Back targets and search. */
public class SettingsPagesTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    public static void main(String[] x) {
        ok(SettingsPages.IDS.length >= 15, "every settings item listed");
        eq(SettingsPages.IDS.length, SettingsPages.TITLES.length, "titles for every id");
        eq(SettingsPages.IDS.length, SettingsPages.SUBTITLES.length, "subtitles for every id");
        eq(SettingsPages.IDS.length, SettingsPages.KEYWORDS.length, "keywords for every id");
        Set<String> ids = new HashSet<>(Arrays.asList(SettingsPages.IDS));
        eq(ids.size(), SettingsPages.IDS.length, "unique ids");
        for (String must : new String[]{"brain", "cloud", "conversation", "memory", "voice", "appearance", "lock", "runtime", "works", "about"})
            ok(ids.contains(must), "settings item present: " + must);
        for (String id : SettingsPages.IDS) {
            ok(SettingsPages.isSettingsScreen(SettingsPages.screenFor(id)), "page is a settings screen: " + id);
            eq(SettingsPages.backTarget(SettingsPages.screenFor(id)), "settings", "sub-page Back -> Settings: " + id);
        }
        eq(SettingsPages.backTarget("settings"), "chat", "Settings Back -> chat");
        eq(SettingsPages.isSettingsScreen("settings:nope"), false, "unknown page rejected");
        ok(SettingsPages.search("grok").contains("cloud"), "search finds grok under Source Cloud models");
        eq(SettingsPages.search("zzzzqqq").size(), 0, "search no match");
        eq(SettingsPages.search("").size(), SettingsPages.IDS.length, "empty search lists all");
        System.out.println("SettingsPagesTest PASS (" + n + " checks)");
    }
}
