package com.sourcebots.app;

/** v0.7.1: pure rules for text shared into SourceBots from other apps (no Android classes, unit-tested). */
final class ShareLogic {
    static final int MAX_CHARS = 12000;
    static final String EXTRA = "sbShareText";

    private ShareLogic() {}

    /** Only a plain-text ACTION_SEND counts as a text share. */
    static boolean isTextShare(String action, String type) {
        return "android.intent.action.SEND".equals(action) && type != null && type.toLowerCase(java.util.Locale.US).startsWith("text/plain");
    }

    /**
     * v0.7.8: the text of this share, fresh from this intent: EXTRA_TEXT as a CharSequence, else as a String, else the
     * first ClipData item's text. Never an older share's text.
     */
    static String pick(CharSequence extraCs, String extraStr, CharSequence clipText) {
        String s = clean(extraCs);
        if (s.isEmpty()) s = clean(extraStr);
        if (s.isEmpty()) s = clean(clipText);
        return s;
    }

    /** Trim and cap the shared text. Returns "" when there is nothing usable. The text is only ever a draft; ACTION lines stay plain text. */
    static String clean(CharSequence raw) {
        if (raw == null) return "";
        String s = raw.toString().replace("\u0000", "").trim();
        if (s.length() > MAX_CHARS) s = s.substring(0, MAX_CHARS);
        return s;
    }
}
