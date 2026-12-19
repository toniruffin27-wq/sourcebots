package com.sourcebots.app;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v0.8.12 Priority 4: shared long-term personal memory for every bot and for Sevz / Great Source AI (through EcosystemProvider).
 * Each record has an id, a scope ("shared" or a bot id), a kind (preference, fact, conversation, history, note), the text,
 * created / updated timestamps in epoch ms (no expiry, so recall works across years) and the app that wrote it.
 * Stored on disk as an append-only JSON-lines log (records.jsonl, put / forget operations), compacted when it grows, with an
 * in-memory inverted index for full-text search (TF-IDF over words, prefix match, British/American spelling folds,
 * phrase bonus, newest wins ties). Pure Java + org.json (tests/LongMemoryTest).
 */
public final class LongMemory {
    public static final String SHARED = "shared";
    public static final Set<String> KINDS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList("preference", "fact", "conversation", "history", "note")));
    static final int MAX_TEXT = 4000;

    public static final class Record {
        public String id, scope, kind, text, source; public long createdAt, updatedAt; public double score;
        JSONObject json() {
            JSONObject o = new JSONObject();
            try { o.put("id", id).put("scope", scope).put("kind", kind).put("text", text).put("source", source).put("createdAt", createdAt).put("updatedAt", updatedAt); } catch (Exception ignored) {}
            return o;
        }
        static Record from(JSONObject o) {
            Record r = new Record(); r.id = o.optString("id"); r.scope = o.optString("scope", SHARED); r.kind = o.optString("kind", "note");
            r.text = o.optString("text"); r.source = o.optString("source", "sourcebots"); r.createdAt = o.optLong("createdAt"); r.updatedAt = o.optLong("updatedAt", r.createdAt); return r;
        }
        Record copy() { Record r = Record.from(json()); r.score = score; return r; }
    }

    private final File log;
    private final LinkedHashMap<String, Record> records = new LinkedHashMap<>();
    private final Map<String, Set<String>> index = new HashMap<>();
    private int ops;

    public LongMemory(File dir) {
        dir.mkdirs(); log = new File(dir, "records.jsonl");
        for (String line : BotRuntime.read(log, "").split("\n")) {
            if (line.trim().isEmpty()) continue;
            try { JSONObject o = new JSONObject(line); ops++;
                if ("forget".equals(o.optString("op"))) unindex(records.remove(o.optString("id")));
                else { Record r = Record.from(o); unindex(records.remove(r.id)); records.put(r.id, r); indexRecord(r); }
            } catch (Exception ignored) {}
        }
    }

    // ---------- words
    private static final Set<String> STOP = new HashSet<>(Arrays.asList("the", "and", "for", "you", "that", "this", "with", "are", "was", "what", "have", "but", "not", "your", "from", "can", "about", "its", "his", "her", "they", "them", "she", "him", "our", "who", "how", "did", "does", "has", "had", "were", "will", "would", "there", "their", "when", "which", "is", "it", "my", "me", "to", "of", "in", "on", "at", "an", "do", "be", "so", "or"));
    private static final Map<String, String> FOLD = new HashMap<>();
    static { String[][] f = {{"colour", "color"}, {"colours", "colors"}, {"favourite", "favorite"}, {"favourites", "favorites"}, {"fav", "favorite"}, {"fave", "favorite"}, {"centre", "center"}, {"theatre", "theater"}, {"grey", "gray"}, {"organise", "organize"}, {"realise", "realize"}};
        for (String[] p : f) FOLD.put(p[0], p[1]); }
    static List<String> words(String s) {
        List<String> w = new ArrayList<>();
        for (String x : (s == null ? "" : s.toLowerCase(Locale.ROOT)).split("[^\\p{L}\\p{N}]+")) {
            if (x.length() < 2 || STOP.contains(x)) continue;
            String f = FOLD.get(x); if (f != null) x = f;
            if (x.length() > 4 && x.endsWith("s") && !x.endsWith("ss")) x = x.substring(0, x.length() - 1);   // colors -> color
            w.add(x);
        }
        return w;
    }
    private void indexRecord(Record r) { if (r == null) return; for (String w : new HashSet<>(words(r.text + " " + r.kind))) { Set<String> s = index.get(w); if (s == null) { s = new HashSet<>(); index.put(w, s); } s.add(r.id); } }
    private void unindex(Record r) { if (r == null) return; for (String w : new HashSet<>(words(r.text + " " + r.kind))) { Set<String> s = index.get(w); if (s != null) { s.remove(r.id); if (s.isEmpty()) index.remove(w); } } }

    static String normText(String s) { return String.join(" ", words(s)); }

    // ---------- write
    /** Adds a memory, or refreshes updatedAt when the same text already exists in that scope. Returns the stored copy. */
    public synchronized Record put(String scope, String kind, String text, String source, long when) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) throw new IllegalArgumentException("A memory needs some text.");
        if (t.length() > MAX_TEXT) t = t.substring(0, MAX_TEXT);
        String sc = scope == null || scope.trim().isEmpty() ? SHARED : scope.trim();
        String k = kind == null ? "note" : kind.trim().toLowerCase(Locale.ROOT); if (!KINDS.contains(k)) k = "note";
        String nt = normText(t);
        if (!nt.isEmpty()) for (Record r : records.values()) if (r.scope.equals(sc) && normText(r.text).equals(nt)) {
            r.updatedAt = Math.max(r.updatedAt, when); if ("note".equals(r.kind)) r.kind = k; appendOp(r.json()); return r.copy();
        }
        Record r = new Record(); r.id = "mem-" + UUID.randomUUID(); r.scope = sc; r.kind = k; r.text = t; r.source = source == null || source.isEmpty() ? "sourcebots" : source;
        r.createdAt = when; r.updatedAt = when; records.put(r.id, r); indexRecord(r); appendOp(r.json()); return r.copy();
    }
    public synchronized boolean forget(String id) {
        Record r = records.remove(id); if (r == null) return false; unindex(r);
        JSONObject o = new JSONObject(); try { o.put("op", "forget").put("id", id); } catch (Exception ignored) {} appendOp(o); return true;
    }
    /** A deleted bot's own memories go with it; shared ones stay. Returns how many were removed. */
    public synchronized int forgetScope(String scope) {
        List<String> ids = new ArrayList<>(); for (Record r : records.values()) if (r.scope.equals(scope)) ids.add(r.id);
        for (String id : ids) forget(id); return ids.size();
    }
    private void appendOp(JSONObject o) {
        try (FileOutputStream out = new FileOutputStream(log, true)) { out.write((o.toString() + "\n").getBytes(StandardCharsets.UTF_8)); } catch (Exception ignored) {}
        if (++ops > Math.max(200, records.size() * 3)) compact();
    }
    synchronized void compact() {
        StringBuilder b = new StringBuilder(); for (Record r : records.values()) b.append(r.json().toString()).append('\n');
        try { BotRuntime.write(log, b.toString()); ops = records.size(); } catch (Exception ignored) {}
    }

    // ---------- read
    public synchronized int size() { return records.size(); }
    public synchronized Record get(String id) { Record r = records.get(id); return r == null ? null : r.copy(); }
    /** Newest first (by updatedAt), filtered; limit <= 0 = 50. */
    public synchronized List<Record> list(String scope, String kind, long since, long until, int limit) {
        List<Record> out = new ArrayList<>();
        Set<String> scopes = scopes(scope);
        for (Record r : records.values()) if (match(r, scopes, kind, since, until)) out.add(r.copy());
        Collections.sort(out, (a, b) -> Long.compare(b.updatedAt, a.updatedAt));
        int lim = limit <= 0 ? 50 : limit; return out.size() > lim ? new ArrayList<>(out.subList(0, lim)) : out;
    }
    /** null = every scope; "a,b" = either. */
    private static Set<String> scopes(String scope) {
        if (scope == null || scope.trim().isEmpty() || "all".equals(scope.trim())) return null;
        Set<String> s = new HashSet<>(); for (String x : scope.split(",")) if (!x.trim().isEmpty()) s.add(x.trim()); return s;
    }
    private static boolean match(Record r, Set<String> scopes, String kind, long since, long until) {
        if (scopes != null && !scopes.contains(r.scope)) return false;
        if (kind != null && !kind.isEmpty() && !r.kind.equals(kind)) return false;
        if (since > 0 && r.createdAt < since) return false;
        if (until > 0 && r.createdAt > until) return false;
        return true;
    }
    /** Full-text search, best first. scope null/"all" = every scope; comma-separated list = any of them. */
    public synchronized List<Record> search(String query, String scope, String kind, long since, long until, int limit) {
        List<String> q = words(query); int lim = limit <= 0 ? 10 : limit;
        if (q.isEmpty()) return list(scope, kind, since, until, lim);
        Set<String> scopes = scopes(scope);
        Map<String, Double> score = new HashMap<>(); int n = Math.max(1, records.size());
        for (String w : new HashSet<>(q)) {
            Set<String> hits = new HashSet<>(); Set<String> exact = index.get(w); if (exact != null) hits.addAll(exact);
            if (w.length() >= 4) for (Map.Entry<String, Set<String>> e : index.entrySet()) if (e.getKey().startsWith(w) && !e.getKey().equals(w)) hits.addAll(e.getValue());
            if (hits.isEmpty()) continue;
            double idf = Math.log(1.0 + (double) n / hits.size()) + 0.1;
            for (String id : hits) score.merge(id, idf, Double::sum);
        }
        String phrase = String.join(" ", q);
        List<Record> out = new ArrayList<>();
        for (Map.Entry<String, Double> e : score.entrySet()) {
            Record r = records.get(e.getKey()); if (r == null || !match(r, scopes, kind, since, until)) continue;
            Record c = r.copy(); c.score = e.getValue();
            if (q.size() > 1 && normText(r.text).contains(phrase)) c.score += 1.5;
            if ("preference".equals(r.kind) || "fact".equals(r.kind)) c.score += 0.05;
            out.add(c);
        }
        Collections.sort(out, (a, b) -> a.score != b.score ? Double.compare(b.score, a.score) : Long.compare(b.updatedAt, a.updatedAt));
        return out.size() > lim ? new ArrayList<>(out.subList(0, lim)) : out;
    }

    // ---------- automatic capture of personal facts from what Kate says
    private static final Pattern[] PREF = {
        Pattern.compile("(?i)\\bmy\\s+(?:favou?rite|fave|fav)\\s+([\\p{L} ]{2,30}?)\\s+(?:is|are|was)\\s+([^.!?\\n]{1,80})"),
        Pattern.compile("(?i)\\bi\\s+(?:really\\s+)?(?:prefer|love|like|adore|hate|dislike|can't stand|cannot stand)\\s+([^.!?\\n]{2,80})"),
        Pattern.compile("(?i)\\bremember\\s+(?:that\\s+)?([^.!?\\n]{4,160})"),
        Pattern.compile("(?i)\\bmy\\s+(birthday|anniversary|name|nickname|hometown|zodiac sign)\\s+is\\s+([^.!?\\n]{1,80})"),
    };
    /** Personal facts and preferences in one of Kate's messages: {kind, sentence}. */
    public static List<String[]> extract(String text) {
        List<String[]> out = new ArrayList<>(); if (text == null) return out;
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < PREF.length; i++) {
            Matcher m = PREF[i].matcher(text);
            while (m.find()) {
                String s, kind;
                if (i == 0) { s = "Kate's favorite " + m.group(1).trim() + " is " + m.group(2).trim(); kind = "preference"; }
                else if (i == 1) { s = "Kate said: " + m.group(0).trim(); kind = "preference"; }
                else if (i == 2) { s = "Kate asked to remember: " + m.group(1).trim(); kind = "fact"; }
                else { s = "Kate's " + m.group(1).trim().toLowerCase(Locale.ROOT) + " is " + m.group(2).trim(); kind = "fact"; }
                if (seen.add(s.toLowerCase(Locale.ROOT))) out.add(new String[]{kind, s});
            }
        }
        return out;
    }
}
