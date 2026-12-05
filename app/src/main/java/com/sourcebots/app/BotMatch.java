package com.sourcebots.app;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * v0.7.8 (pure): which of her bots a spoken name means ("send that to my bot Robert"). Case, accents, punctuation
 * and filler like "my bot" are ignored; the nearest name by edit distance wins only when it is clearly nearest.
 * Otherwise the caller shows the "Send to which bot?" picker with these guesses first.
 */
final class BotMatch {
    private BotMatch() {}

    static final class Guess {
        final int index; final String name; final int distance;
        Guess(int index, String name, int distance) { this.index = index; this.name = name; this.distance = distance; }
    }

    static final class Result {
        /** Index into the names list of the one clear match, or -1 (then show the picker). */
        int clear = -1;
        /** Every bot, best guess first. */
        final List<Guess> ranked = new ArrayList<>();
        String reason = "";
    }

    private static final String[] FILLER = {"please", "to", "for", "my", "the", "a", "bot", "bots", "named", "called", "assistant", "sourcebot", "sourcebots"};

    /** Lower case, no accents, letters and digits only, filler words dropped ("my bot Robert" -> "robert"). */
    static String norm(String s) {
        if (s == null) return "";
        String t = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
        t = t.replaceAll("['\u2019]s\\b", "").replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        StringBuilder b = new StringBuilder();
        for (String w : t.split(" ")) {
            if (w.isEmpty()) continue;
            boolean skip = false;
            for (String f : FILLER) if (f.equals(w)) { skip = true; break; }
            if (!skip) b.append(b.length() == 0 ? "" : " ").append(w);
        }
        String out = b.toString();
        // a bot really named "My Bot" keeps its words
        return out.isEmpty() ? t.replace(" ", "") : out.replace(" ", "");
    }

    static int distance(String a, String b) {
        int n = a.length(), m = b.length();
        int[] prev = new int[m + 1], cur = new int[m + 1];
        for (int j = 0; j <= m; j++) prev[j] = j;
        for (int i = 1; i <= n; i++) {
            cur[0] = i;
            for (int j = 1; j <= m; j++) {
                int c = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + c);
            }
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[m];
    }

    /** How many typos still count as the same name: 0 up to 3 letters, 1 up to 6, 2 after that. */
    static int allowed(int len) { return len <= 3 ? 0 : len <= 6 ? 1 : 2; }

    static Result match(String spoken, List<String> names) {
        Result r = new Result();
        String q = norm(spoken);
        for (int i = 0; i < names.size(); i++) {
            String n = norm(names.get(i));
            int d = q.isEmpty() || n.isEmpty() ? Integer.MAX_VALUE / 2 : distance(q, n);
            r.ranked.add(new Guess(i, names.get(i), d));
        }
        Collections.sort(r.ranked, (x, y) -> x.distance != y.distance ? Integer.compare(x.distance, y.distance) : Integer.compare(x.index, y.index));
        if (q.isEmpty()) { r.reason = "no name was given"; return r; }
        if (r.ranked.isEmpty()) { r.reason = "there are no bots yet"; return r; }
        Guess best = r.ranked.get(0);
        int second = r.ranked.size() > 1 ? r.ranked.get(1).distance : Integer.MAX_VALUE;
        if (best.distance == 0) {
            if (second == 0) { r.reason = "more than one bot has that name"; return r; }
            r.clear = best.index; r.reason = "exact"; return r;
        }
        if (q.length() >= 3) {   // "Rob" for "Robert": a start that fits exactly one name
            int hit = -1, hits = 0;
            for (int i = 0; i < names.size(); i++) if (norm(names.get(i)).startsWith(q)) { hit = i; hits++; }
            if (hits == 1 && best.distance > 0) {
                for (int k = 0; k < r.ranked.size(); k++) if (r.ranked.get(k).index == hit) { r.ranked.add(0, r.ranked.remove(k)); break; }
                r.clear = hit; r.reason = "start of the name"; return r;
            }
        }
        int lim = allowed(Math.max(q.length(), norm(best.name).length()));
        if (best.distance > lim) { r.reason = "no bot has a name close to \"" + spoken.trim() + "\""; return r; }
        if (second - best.distance < 2) { r.reason = "more than one name is close"; return r; }
        r.clear = best.index; r.reason = "close (" + best.distance + (best.distance == 1 ? " letter" : " letters") + " off)";
        return r;
    }
}
