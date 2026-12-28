package com.sourcebots.app;

/** v0.7.1: the one-tap Brain pill. Pure rules (no Android classes, unit-tested). Order: Free + tablet, Sev on tablet, Sevz core, Paid allowed. */
final class BrainCycle {
    static final String[] ORDER = {"free", "tablet", "sevz", "paid"};

    private BrainCycle() {}

    /** The mode one tap moves to. Unknown modes go back to free. Paid always comes back round to free (never paid again by itself). */
    static String next(String mode) {
        for (int i = 0; i < ORDER.length; i++) if (ORDER[i].equals(mode)) return ORDER[(i + 1) % ORDER.length];
        return "free";
    }

    /** Paid models cost money, so moving onto paid needs her yes first (the same "Allow paid models?" question as Settings). */
    static boolean needsConfirm(String from, String to) { return "paid".equals(to) && !"paid".equals(from); }

    /** When she says "Keep free" to the paid question, the pill goes on to free instead. */
    static String declined() { return "free"; }

    static String explain(String mode) {
        switch (mode) {
            case "tablet": return "Sev on the tablet only (free, unlimited, private).";
            case "sevz": return "Sevz core bridge (Sev's own memory).";
            case "paid": return "Paid models allowed (they cost money through Source Cloud or your own key).";
            default: return "Free online models (Source Cloud first), with the tablet as fallback.";
        }
    }
}
