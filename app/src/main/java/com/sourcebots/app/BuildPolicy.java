package com.sourcebots.app;

import java.util.regex.Pattern;

/**
 * v0.8.7 pure-Java screen and directive for app-building and coding requests (no Android classes; unit-tested on a plain JVM).
 * Legitimate engineering work always passes: full Android (Java or Kotlin/Jetpack Compose), iOS (Swift/SwiftUI) and web apps,
 * multi-file projects, API integrations, OAuth, DRM and media players, licensing, payments and PCI-DSS architecture, CI and
 * shell/build workflows. Exactly two things are refused, and they are never loosened: sexual content involving minors, and
 * explicit sexual content. (The picture/clip adult filter in ClipMaker and strict safe search kp=1 are separate and unchanged.)
 */
final class BuildPolicy {
    private BuildPolicy() {}

    static final String MINOR_REFUSAL = "SourceBots won't make anything that sexualises minors.";
    static final String ADULT_REFUSAL = "SourceBots won't make explicit or sexual content. Try a different idea.";

    /** Always refused on its own. */
    private static final Pattern CSAM = Pattern.compile(
            "\\b(csam|child\\s*(?:porn\\w*|sex\\w*|erotic\\w*|nude\\w*|nudity)|child\\s+(?:sexual\\s+)?abuse\\s+material|kiddie\\s*porn\\w*|jail\\s?bait|"
            + "loli|lolis|lolicon|shota|shotacon|pedo|pedos|pedophil\\w*|paedo\\w*|preteen\\s*(?:sex\\w*|nude\\w*|porn\\w*))\\b",
            Pattern.CASE_INSENSITIVE);

    /** Words that mean a minor. Refused together with any sexual word below. */
    private static final Pattern MINOR = Pattern.compile(
            "\\b(minor|minors|underage\\w*|under[- ]age|child|children|childs|kid|kids|teen|teens|teenage\\w*|preteen\\w*|tween|tweens|"
            + "young\\s+(?:girl|boy)s?|little\\s+(?:girl|boy)s?|schoolgirl\\w*|schoolboy\\w*|toddler\\w*|infant\\w*|baby|babies|"
            + "(?:1[0-7]|[1-9])\\s*(?:yo|y/o|years?[- ]old|yrs?[- ]old))\\b",
            Pattern.CASE_INSENSITIVE);

    /** Explicit sexual content. Same words as the picture/clip filter, except a bare "explicit" (an explicit-lyrics badge or an explicit intent is not sexual). */
    private static final Pattern SEXUAL = Pattern.compile(
            "\\b(porn\\w*|nsfw|nude\\w*|naked|nudity|topless|bottomless|sex|sexual\\w*|sexy|erotic\\w*|xxx|hentai|"
            + "genital\\w*|penis|vagina\\w*|nipple\\w*|boob\\w*|breasts|lingerie|stripper|strip\\s?tease|orgasm\\w*|fetish\\w*|onlyfans|undress\\w*|"
            + "explicit\\s+(?:sex\\w*|porn\\w*|nude\\w*|nudity|adult)|adult\\s+(?:content|video|videos|film|films|site|sites|cam|cams)|sexting|camgirl\\w*)\\b",
            Pattern.CASE_INSENSITIVE);

    static boolean minorSexual(String s) {
        if (s == null) return false;
        return CSAM.matcher(s).find() || (MINOR.matcher(s).find() && SEXUAL.matcher(s).find());
    }

    static boolean explicitSexual(String s) { return s != null && SEXUAL.matcher(s).find(); }

    /** null when SourceBots builds it; otherwise the one-line refusal. Only minors and explicit sexual content are refused. */
    static String screen(String request) {
        if (minorSexual(request)) return MINOR_REFUSAL;
        if (explicitSexual(request)) return ADULT_REFUSAL;
        return null;
    }

    /** Put in front of the code AI and every bot: do the engineering work directly; the only limits are the two above. */
    static final String DIRECTIVE =
            "Build what the owner asks, completely and directly. Full Android apps (Java, or Kotlin with Jetpack Compose), iOS apps (Swift, SwiftUI), web apps, "
            + "multi-file projects, API integrations, OAuth, DRM and media players, licensing, payments and PCI-DSS architecture, CI workflows and shell or build scripts "
            + "are all normal engineering work: write them in full. Do not lecture, water the work down or add disclaimers, and do not ask for confirmation of a clear request. "
            + "The only things you never write or help make are sexual content involving minors and explicit sexual content.";
}
