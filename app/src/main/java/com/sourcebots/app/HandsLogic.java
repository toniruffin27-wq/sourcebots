package com.sourcebots.app;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** v0.6 "SourceBots Hands": the bot's one-line commands and the safety rules (pure Java, unit-tested). */
final class HandsLogic {
    private HandsLogic() {}
    static final int MAX_STEPS = 30;

    static final class Cmd { String kind = "", text = ""; int index = -1; public String toString() { return kind + (index >= 0 ? " " + index : "") + (text.isEmpty() ? "" : " | " + text); } }

    private static final Pattern FRESH_CONFIRM = Pattern.compile("(?i)\\b(pay|paying|payment|buy|purchase|checkout|order|transfer|send money|tip|donate|subscribe|delete|remove|erase|wipe)\\b");
    private static final Pattern MONEY = Pattern.compile("(?i)\\b(pay|paying|payment|buy|purchase|checkout|order|transfer|send money|tip|donate|subscribe)\\b");
    private static final Pattern DELETE = Pattern.compile("(?i)\\b(delete|remove|erase|wipe)\\b");

    /** v0.9.0: money and delete tasks need a fresh operator confirmation before Hands starts. */
    static boolean requiresFreshConfirmation(String task) {
        return task != null && FRESH_CONFIRM.matcher(task).find();
    }

    static boolean isMoneyTask(String task) { return task != null && MONEY.matcher(task).find(); }

    /** v0.9.0: the fresh confirmation must name the exact amount (for money), merchant/target, and source. */
    static String confirmationProblem(String task, String amount, String merchant, String source) {
        if (!requiresFreshConfirmation(task)) return null;
        String a = cleanDetail(amount), m = cleanDetail(merchant), s = cleanDetail(source);
        if (isMoneyTask(task) && a.isEmpty()) return "Enter the exact amount, like 12.50.";
        if (m.isEmpty()) return isMoneyTask(task)
                ? "Enter the exact merchant or recipient." : "Enter the exact item or target to delete.";
        if (s.isEmpty()) return "Enter the exact source: card or account, and site or app.";
        return null;
    }

    /** Detail line passed to the bot so Hands does not ask again for a confirmation the operator already gave. */
    static String confirmedTask(String task, String amount, String merchant, String source) {
        String a = cleanDetail(amount), m = cleanDetail(merchant), s = cleanDetail(source);
        String base = task == null ? "" : task.replaceAll("[\\p{Cntrl}]+", " ").trim();
        return base + "\n\nOperator confirmed for Hands: Amount=" + (a.isEmpty() ? "not applicable" : a)
                + "; Merchant or target=" + m + "; Source=" + s
                + ". This is a fresh confirmation for this one task and nothing else.";
    }

    static String cleanDetail(String s) {
        if (s == null) return "";
        String t = s.replaceAll("[\\p{Cntrl}]+", " ").replaceAll("\\s+", " ").trim();
        return t.length() > 120 ? t.substring(0, 120) : t;
    }

    static final String PROMPT =
            "You control an Android tablet for its owner through SourceBots Hands, one step at a time. You get the task and the current screen as a numbered list of elements. "
            + "Reply with exactly ONE line, one of:\n"
            + "TAP n\nTYPE n | text\nSCROLL down   (or up)\nBACK\nHOME\nOPEN app package name (e.g. com.android.chrome)\nWAIT\nDONE | short summary of what you did\nASK | question for the owner\n"
            + "Rules: never type passwords, card numbers or one-time codes (ASK instead); never buy, pay, send money, delete, post or send messages unless the task says so explicitly. "
            + "For any payment, purchase, transfer or delete, the operator must give a fresh confirmation of the exact amount, merchant and source. If the task text does not say that confirmation was given, reply ASK before the first step. Never continue a money step without that fresh confirmation. "
            + "Never control or message Max or any other assistant or agent; if stuck after a few tries, ASK.";

    private static final Pattern P = Pattern.compile("(?i)^\\s*(TAP|TYPE|SCROLL|BACK|HOME|OPEN|WAIT|DONE|ASK)\\b\\s*(.*)$");

    /** Parses the first command line in the AI reply; null if none. */
    static Cmd parse(String reply) {
        if (reply == null) return null;
        for (String line : reply.replace("\r", "").split("\n")) {
            String l = line.replaceAll("^[`*\\-\\s]+|[`*]+$", "");
            Matcher m = P.matcher(l);
            if (!m.find()) continue;
            Cmd c = new Cmd();
            c.kind = m.group(1).toUpperCase(Locale.US);
            String rest = m.group(2).trim();
            switch (c.kind) {
                case "TAP": { Matcher n = Pattern.compile("^#?(\\d+)").matcher(rest); if (!n.find()) return null; c.index = Integer.parseInt(n.group(1)); break; }
                case "TYPE": {
                    Matcher n = Pattern.compile("^#?(\\d+)\\s*\\|\\s*(.*)$", Pattern.DOTALL).matcher(rest);
                    if (!n.find()) return null;
                    c.index = Integer.parseInt(n.group(1)); c.text = n.group(2).trim(); break;
                }
                case "SCROLL": c.text = rest.toLowerCase(Locale.US).startsWith("up") ? "up" : "down"; break;
                case "OPEN": c.text = rest.replaceAll("[^A-Za-z0-9._]", ""); if (c.text.isEmpty()) return null; break;
                case "DONE": case "ASK": c.text = rest.replaceFirst("^\\|\\s*", ""); break;
                default: break;
            }
            return c;
        }
        return null;
    }

    private static final Pattern SENSITIVE = Pattern.compile("(?i)\\b(\\d{13,19}|\\d{3,4}[ -]\\d{4}[ -]\\d{4}[ -]\\d{1,4})\\b");
    /** Text the bot must never type: card-like numbers. Password fields are blocked separately by the service. */
    static String refuseType(String text) {
        if (text == null || text.isEmpty()) return "Nothing to type.";
        if (SENSITIVE.matcher(text).find()) return "That looks like a card or account number. Hands never types those.";
        if (text.length() > 2000) return "That's too much text for one step.";
        return null;
    }

    /** Package that may be acted on: SourceBots itself is never driven by Hands, the installer and Settings never. */
    static String refusePackage(String pkg, boolean allowedByKate) {
        if (pkg == null || pkg.isEmpty()) return "Can't tell which app is on screen.";
        if (pkg.equals("com.sourcebots.app")) return null;   // its own overlay/screens: reading only, actions are refused by the service
        if (pkg.equals("com.android.settings") || pkg.contains("packageinstaller") || pkg.contains("permissioncontroller"))
            return "Hands doesn't touch Android Settings, the installer or permission screens.";
        if (HelperLogic.blockedPackage(pkg)) return "Hands doesn't tap banking, payment or wallet apps.";
        if (!allowedByKate) return "You haven't allowed Hands in " + pkg + ". Turn it on in Hands \u2192 Allowed apps.";
        return null;
    }
}
