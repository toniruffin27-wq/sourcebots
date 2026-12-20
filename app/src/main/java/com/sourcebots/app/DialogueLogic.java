package com.sourcebots.app;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * v0.7.2 open dialogue (voice call): pure rules, no Android classes, unit-tested on a computer.
 * Splits a streamed reply into sentences for text-to-speech, cleans text for speaking, decides barge-in,
 * reads server-sent-event lines and fits the call history into the tablet brain's small context.
 */
final class DialogueLogic {
    private DialogueLogic() {}

    /** Longest stretch spoken without a sentence end; past this it breaks at a comma or space so speech starts quickly. */
    static final int MAX_CHUNK = 220;
    /** Sev on the tablet: 2048-token context, about 3 characters a token, minus room for the reply. */
    static final int SEV_HISTORY_CHARS = 3600;
    static final int SEV_MAX_TOKENS = 200;
    static final int CLOUD_MAX_TOKENS = 350;
    static final int MAX_TURNS = 16;

    /** Feeds streamed text in, hands complete sentences out. Anything inside <think>...</think> is never spoken. */
    static final class Splitter {
        private final StringBuilder buf = new StringBuilder();
        private final StringBuilder think = new StringBuilder();
        private boolean inThink = false;

        /** Adds a streamed piece and returns any sentences that are now complete (already cleaned for speech). */
        List<String> feed(String piece) {
            List<String> out = new ArrayList<>();
            if (piece == null || piece.isEmpty()) return out;
            if (inThink) {
                think.append(piece);
                int e = think.indexOf("</think>");
                if (e < 0) { if (think.length() > 16) think.delete(0, think.length() - 16); return out; }
                piece = think.substring(e + 8);
                think.setLength(0);
                inThink = false;
            }
            buf.append(piece);
            String rest = null;
            int t = buf.indexOf("<think>");
            if (t >= 0) { rest = buf.substring(t + 7); buf.setLength(t); inThink = true; }
            while (true) {
                int cut = cutPoint(buf, false);
                if (cut < 0) break;
                String s = buf.substring(0, cut);
                buf.delete(0, cut);
                add(out, s);
            }
            if (rest != null && !rest.isEmpty()) out.addAll(feed(rest));
            return out;
        }

        /** The stream ended: whatever is left is the last sentence. */
        List<String> flush() {
            List<String> out = new ArrayList<>();
            add(out, buf.toString());
            buf.setLength(0);
            think.setLength(0);
            inThink = false;
            return out;
        }

        private static void add(List<String> out, String s) {
            String c = speakable(s);
            if (!c.isEmpty()) out.add(c);
        }
    }

    /** Where the first complete sentence ends (index after it), or -1 if none yet. */
    static int cutPoint(CharSequence b, boolean end) {
        int n = b.length();
        for (int i = 0; i < n; i++) {
            char ch = b.charAt(i);
            if (ch == '\n') return i + 1;
            if (ch == '.' || ch == '!' || ch == '?' || ch == '\u2026' || ch == ';') {
                int j = i + 1;
                while (j < n && (b.charAt(j) == '.' || b.charAt(j) == '!' || b.charAt(j) == '?' || b.charAt(j) == '"' || b.charAt(j) == '\'' || b.charAt(j) == ')' || b.charAt(j) == '\u201D')) j++;
                if (j < n && Character.isWhitespace(b.charAt(j))) {
                    if (ch == '.' && isAbbrevOrNumber(b, i)) continue;
                    return j + 1;
                }
            }
        }
        if (n > MAX_CHUNK) {
            for (int i = MAX_CHUNK; i > MAX_CHUNK / 2; i--) if (b.charAt(i) == ',') return i + 1;
            for (int i = MAX_CHUNK; i > MAX_CHUNK / 2; i--) if (b.charAt(i) == ' ') return i + 1;
            return MAX_CHUNK;
        }
        return -1;
    }

    private static boolean isAbbrevOrNumber(CharSequence b, int dot) {
        int d = dot;
        while (d > 0 && Character.isDigit(b.charAt(d - 1))) d--;
        if (dot - d >= 1 && dot - d <= 2 && (d == 0 || b.charAt(d - 1) == '\n' || b.charAt(d - 1) == ' ' && lineStart(b, d - 1))) return true;   // list number like "2. "
        int s = dot;
        while (s > 0 && Character.isLetter(b.charAt(s - 1))) s--;
        String w = b.subSequence(s, dot).toString().toLowerCase(Locale.US);
        if (w.equals("mr") || w.equals("mrs") || w.equals("ms") || w.equals("dr") || w.equals("st") || w.equals("vs") || w.equals("etc") || w.equals("e.g") || w.equals("i.e")) return true;
        if (w.length() == 1 && Character.isUpperCase(b.charAt(s))) return true;   // initials like "J. Smith"
        return false;
    }

    private static boolean lineStart(CharSequence b, int i) {
        while (i >= 0 && b.charAt(i) == ' ') i--;
        return i < 0 || b.charAt(i) == '\n' || b.charAt(i) == ':';
    }

    /** Makes text fit to be read aloud: no ACTION lines, markdown, links, code or emoji-only bits. */
    static String speakable(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder();
        for (String line : s.split("\n")) {
            String t = line.trim();
            if (t.startsWith("ACTION|") || t.startsWith("FOLLOWUPS") || t.startsWith("```")) continue;
            out.append(t).append(' ');
        }
        String r = out.toString()
                .replaceAll("\\[([^\\]]+)\\]\\([^)]*\\)", "$1")
                .replaceAll("https?://\\S+", "a link")
                .replaceAll("[*_#`>|~]+", "")
                .replaceAll("^\\s*[-\u2022]\\s+", "")
                .replaceAll("\\s+", " ").trim();
        boolean hasWord = false;
        for (int i = 0; i < r.length(); i++) if (Character.isLetterOrDigit(r.charAt(i))) { hasWord = true; break; }
        return hasWord ? r : "";
    }

    private static Set<String> words(String s) {
        Set<String> w = new HashSet<>();
        if (s == null) return w;
        for (String x : s.toLowerCase(Locale.US).split("[^\\p{L}\\p{N}']+")) if (!x.isEmpty()) w.add(x);
        return w;
    }

    /**
     * Barge-in: she started talking while the bot speaks. The tablet's microphone also hears the bot, so a partial result
     * that is mostly the bot's own words is echo, not her. Interrupt only for at least two words, most of which the bot isn't saying.
     */
    static boolean bargeIn(String heardPartial, String botSpeaking) {
        Set<String> h = words(heardPartial);
        if (h.size() < 2) return false;
        Set<String> b = words(botSpeaking);
        int mine = 0;
        for (String x : h) if (!b.contains(x)) mine++;
        return mine * 100 >= h.size() * 60;
    }

    /** A short stop word on its own ("stop", "wait") always interrupts. */
    static boolean stopWord(String heard) {
        String t = heard == null ? "" : heard.trim().toLowerCase(Locale.US).replaceAll("[^a-z ]", "");
        return t.equals("stop") || t.equals("wait") || t.equals("hold on") || t.equals("shh") || t.equals("quiet") || t.equals("stop talking");
    }

    /** "End call", "hang up", "goodbye" end the call. */
    static boolean endWords(String heard) {
        String t = heard == null ? "" : heard.trim().toLowerCase(Locale.US).replaceAll("[^a-z ]", "").trim();
        return t.equals("end call") || t.equals("end the call") || t.equals("hang up") || t.equals("goodbye") || t.equals("bye") || t.equals("bye bye");
    }

    /** One server-sent-event line: the JSON after "data:", "" for [DONE], or null for anything else. */
    static String sseData(String line) {
        if (line == null) return null;
        String t = line.trim();
        if (!t.startsWith("data:")) return null;
        String d = t.substring(5).trim();
        if (d.equals("[DONE]")) return "";
        return d;
    }

    /** Keeps the newest turns (role, text pairs) that fit in maxChars, always at least the newest one (cut if it must be). */
    static List<String[]> fit(List<String[]> turns, int maxChars, int maxTurns) {
        List<String[]> out = new ArrayList<>();
        int used = 0;
        for (int i = turns.size() - 1; i >= 0 && out.size() < maxTurns; i--) {
            String[] t = turns.get(i);
            int len = t[1].length();
            if (out.isEmpty() && len > maxChars) { out.add(0, new String[]{t[0], t[1].substring(t[1].length() - maxChars)}); break; }
            if (used + len > maxChars) break;
            used += len;
            out.add(0, t);
        }
        while (!out.isEmpty() && !"user".equals(out.get(0)[0])) out.remove(0);   // start on her turn
        return out;
    }

    /** The call's system prompt: the bot's own name, job, personality and instructions, plus how to talk on a call. */
    static String callPrompt(String name, String job, String personality, String instructions, String today) {
        StringBuilder s = new StringBuilder();
        s.append("You are ").append(name.isEmpty() ? "a helpful bot" : name).append(", on a live voice call with the owner, like a phone call.");
        if (!job.isEmpty()) s.append(" Your job: ").append(job).append('.');
        if (!personality.isEmpty()) s.append(' ').append(personality.trim());
        if (!instructions.isEmpty()) s.append("\nThe owner's instructions for you: ").append(cap(instructions, 1200));
        s.append("\nTalk naturally, like a person on the phone: short replies of one to three sentences, plain words, no lists, headings, markdown, links or emoji. "
                + "If she interrupts, follow the new thing she said. Ask a short question back when it helps. "
                + "You cannot run actions, send anything, buy, delete or use tools during a call; if she asks, say she can do that in the chat. "
                + "Never ask for or repeat passwords, PINs, codes or card numbers."
                + " Speak like a warm, sharp teammate: natural contractions, plain sentences, matching her length and energy, never scripted lines like \"Certainly!\" or \"As an AI\"."
                + " Remember what was said earlier in this call and any saved memory, apply her corrections right away, and follow through instead of starting over."
                + ConversationStyle.FLOW);   // v0.8.16
        if (today != null && !today.isEmpty()) s.append("\nToday is ").append(today).append('.');
        return s.toString();
    }

    static String cap(String s, int n) { return s.length() > n ? s.substring(0, n) + "\u2026" : s; }

    /** Error words for the brain, short enough to be spoken. */
    static String spokenError(String err) {
        if (err == null || err.isEmpty()) return "Sorry, I couldn't get an answer. Say it again?";
        return "Sorry, " + cap(err.replaceAll("\\s+", " ").trim(), 160);
    }
}
