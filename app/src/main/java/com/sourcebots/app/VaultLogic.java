package com.sourcebots.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v0.7.6: rules for the secure hand-over panel (logins and cards). Pure Java so it can be unit-tested.
 * Bots only ever see placeholders such as {{login:netflix}}. Values leave the panel only when she copies one herself,
 * or when a connection she wrote uses {{login:name.field}} / {{card:name.field}} and she confirms that run.
 * The card security code (CVC) is never stored.
 */
final class VaultLogic {
    private VaultLogic() {}

    static final String LOGIN = "login", CARD = "card";
    static final String[] LOGIN_FIELDS = {"site", "user", "password"};
    static final String[] CARD_FIELDS = {"holder", "number", "expiry", "zip"};
    static final int MAX_ENTRIES = 60, MAX_VALUE = 200;
    static final long CLIP_CLEAR_MS = 45_000L;
    /** {{login:name}} or {{login:name.field}} (also card:). */
    static final Pattern REF = Pattern.compile("\\{\\{\\s*(login|card):([a-z0-9_-]{1,32})(?:\\.([a-z]+))?\\s*\\}\\}");
    private static final Pattern BARE = Pattern.compile("^(login|card):([a-z0-9_-]{1,32})(?:\\.([a-z]+))?$");

    static final class Entry {
        String kind = LOGIN, name = "";
        final Map<String, String> f = new LinkedHashMap<>();
        long updated;
        String get(String k) { String v = f.get(k); return v == null ? "" : v; }
    }

    static String cleanName(String s) {
        if (s == null) return "";
        String t = s.trim().toLowerCase(Locale.US).replaceAll("\\s+", "-").replaceAll("[^a-z0-9_-]", "");
        return t.length() > 32 ? t.substring(0, 32) : t;
    }

    static String[] fields(String kind) { return CARD.equals(kind) ? CARD_FIELDS : LOGIN_FIELDS; }

    static boolean knownField(String kind, String field) {
        for (String x : fields(kind)) if (x.equals(field)) return true;
        return false;
    }

    /** Fields that are hidden from every brain prompt if they ever appear in text (the user name, the password, the card number). */
    static boolean guarded(String kind, String field) {
        return LOGIN.equals(kind) ? ("user".equals(field) || "password".equals(field)) : "number".equals(field);
    }

    static String digits(String s) { return s == null ? "" : s.replaceAll("[^0-9]", ""); }

    static boolean luhn(String d) {
        if (d == null || d.length() < 12 || d.length() > 19 || !d.matches("\\d+")) return false;
        int sum = 0; boolean dbl = false;
        for (int i = d.length() - 1; i >= 0; i--) {
            int n = d.charAt(i) - '0';
            if (dbl) { n *= 2; if (n > 9) n -= 9; }
            sum += n; dbl = !dbl;
        }
        return sum % 10 == 0;
    }

    static boolean expiryOk(String s) {
        if (s == null) return false;
        Matcher m = Pattern.compile("^\\s*(\\d{1,2})\\s*/\\s*(\\d{2}|\\d{4})\\s*$").matcher(s);
        if (!m.find()) return false;
        int mo = Integer.parseInt(m.group(1));
        return mo >= 1 && mo <= 12;
    }

    /** null when the entry can be saved, else a plain reason. */
    static String validate(Entry e, List<Entry> others) {
        if (e == null) return "Nothing to save.";
        if (!LOGIN.equals(e.kind) && !CARD.equals(e.kind)) return "Pick login or card.";
        if (e.name.isEmpty() || !e.name.equals(cleanName(e.name))) return "Give it a short name: letters, numbers, - or _ (for example netflix).";
        for (String k : e.f.keySet()) {
            if (!knownField(e.kind, k)) return "Unknown field " + k + ".";
            if (e.f.get(k) != null && e.f.get(k).length() > MAX_VALUE) return "That " + k + " is too long.";
        }
        if (others != null) for (Entry o : others) if (o != e && o.kind.equals(e.kind) && o.name.equals(e.name)) return "There is already a " + e.kind + " called " + e.name + ".";
        if (LOGIN.equals(e.kind)) {
            if (e.get("password").isEmpty()) return "A login needs a password.";
        } else {
            String d = digits(e.get("number"));
            if (!luhn(d)) return "That card number doesn't look right. Check the digits.";
            if (!e.get("expiry").isEmpty() && !expiryOk(e.get("expiry"))) return "Expiry should look like 08/29.";
        }
        if (others != null && others.size() >= MAX_ENTRIES && !others.contains(e)) return "The panel holds up to " + MAX_ENTRIES + " entries.";
        return null;
    }

    /** What the panel shows for a value: never the password, only the last 4 of a card number. */
    static String mask(String kind, String field, String v) {
        if (v == null || v.isEmpty()) return "";
        if ("password".equals(field)) return "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022";
        if ("number".equals(field)) { String d = digits(v); return "\u2022\u2022\u2022\u2022 " + (d.length() >= 4 ? d.substring(d.length() - 4) : ""); }
        if ("user".equals(field)) {
            int at = v.indexOf('@');
            if (at > 0) return v.charAt(0) + "\u2022\u2022\u2022" + v.substring(at);
            return v.length() <= 2 ? "\u2022\u2022" : v.charAt(0) + "\u2022\u2022\u2022";
        }
        return v;
    }

    static String placeholder(Entry e) { return "{{" + e.kind + ":" + e.name + "}}"; }
    static String ref(String kind, String name, String field) { return "{{" + kind + ":" + name + (field == null ? "" : "." + field) + "}}"; }

    /** What a brain may know: placeholders only. */
    static String forBrain(List<Entry> list) {
        if (list == null || list.isEmpty()) return "";
        StringBuilder b = new StringBuilder("Saved logins and cards in her secure hand-over panel (placeholders only; you never see the values): ");
        for (int i = 0; i < list.size(); i++) { if (i > 0) b.append(", "); b.append(placeholder(list.get(i))); }
        b.append(". To use one, propose ACTION: HANDOVER | ").append(list.get(0).kind).append(':').append(list.get(0).name)
                .append(" | why. Never ask her to type a password, card number or code into the chat.");
        return b.toString();
    }

    static Entry find(List<Entry> list, String kind, String name) {
        if (list == null) return null;
        for (Entry e : list) if (e.kind.equals(kind) && e.name.equals(name)) return e;
        return null;
    }

    /** "login:netflix.password" (with or without braces) -> the value, or null. A field is required. */
    static String resolve(List<Entry> list, String ref) {
        String[] p = parse(ref);
        if (p == null || p[2] == null) return null;
        Entry e = find(list, p[0], p[1]);
        if (e == null || !knownField(e.kind, p[2])) return null;
        String v = e.get(p[2]);
        return v.isEmpty() ? null : v;
    }

    /** {kind, name, field-or-null}, or null. Accepts "{{login:x.user}}" or "login:x.user". */
    static String[] parse(String ref) {
        if (ref == null) return null;
        String t = ref.trim();
        Matcher m = REF.matcher(t);
        if (m.matches()) return new String[]{m.group(1), m.group(2), m.group(3)};
        m = BARE.matcher(t);
        if (m.matches()) return new String[]{m.group(1), m.group(2), m.group(3)};
        return null;
    }

    /** The hand-over target a bot asked for in ACTION: HANDOVER | login:name | why. null if it isn't a plain placeholder. */
    static String handoverTarget(String s) {
        String[] p = parse(s);
        return p == null ? null : p[0] + ":" + p[1];
    }

    /** Vault references in a connection template ("login:x.password"). */
    static Set<String> refsIn(String tpl) {
        Set<String> out = new LinkedHashSet<>();
        if (tpl == null) return out;
        Matcher m = REF.matcher(tpl);
        while (m.find()) out.add(m.group(1) + ":" + m.group(2) + (m.group(3) == null ? "" : "." + m.group(3)));
        return out;
    }

    /** [value, placeholder] pairs for every guarded value of 4+ characters, longest first. */
    static List<String[]> guardPairs(List<Entry> list) {
        List<String[]> out = new ArrayList<>();
        if (list == null) return out;
        for (Entry e : list) for (Map.Entry<String, String> x : e.f.entrySet()) {
            String v = x.getValue();
            if (v == null || v.trim().length() < 4 || !guarded(e.kind, x.getKey())) continue;
            out.add(new String[]{v.trim(), ref(e.kind, e.name, x.getKey()), x.getKey()});
        }
        Collections.sort(out, (a, b) -> b[0].length() - a[0].length());
        return out;
    }

    /** Replaces any saved value that shows up in text with its placeholder (card numbers also with spaces or dashes). */
    static String redact(String text, List<String[]> pairs) {
        if (text == null || text.isEmpty() || pairs == null || pairs.isEmpty()) return text;
        String out = text;
        for (String[] p : pairs) {
            if (out.contains(p[0])) out = out.replace(p[0], p[1]);
            if ("number".equals(p[2])) {
                String d = digits(p[0]);
                if (d.length() >= 12) {
                    StringBuilder rx = new StringBuilder("(?<!\\d)");
                    for (int i = 0; i < d.length(); i++) { if (i > 0) rx.append("[ -]?"); rx.append(d.charAt(i)); }
                    rx.append("(?!\\d)");
                    out = out.replaceAll(rx.toString(), Matcher.quoteReplacement(p[1]));
                }
            }
        }
        return out;
    }
}
