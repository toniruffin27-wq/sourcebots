package com.sourcebots.app;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * v0.8.12 Priority 3: signature-verified ECOSYSTEM_AUTH without pasted tokens. Pure Java (tests/EcosystemTrustTest).
 * From v0.8.12 SourceBots is signed with the same suite key as Sevz and Great Source AI (SHA-256 74e8ddb4...0683), so
 * Android grants all three the signature-level com.sourceai.permission.ECOSYSTEM_AUTH. On top of that, every caller of the
 * ecosystem provider is checked here against the pinned signing-certificate SHA-256 of its package (Binder calling uid ->
 * packages -> signing certificates). Anything not pinned, unsigned, or signed by more than the pinned key is refused.
 */
public final class EcosystemTrust {
    private EcosystemTrust() {}
    /** Shared suite key: Sevz, Great Source AI and (from v0.8.12) SourceBots. */
    public static final String SUITE_CERT = "74e8ddb446ff9d8b98a80f271e848c950239ab4e4ff109f4c514355d0ea60683";
    /** The key SourceBots v0.7.x-v0.8.11 used. Never trusted for another package; kept so the switch can be explained. */
    public static final String LEGACY_SOURCEBOTS_CERT = "f449f737e0f64ec420e78c5b722640538e6855b3f8656b5958669f987cefcc18";
    public static final String PKG_SEVZ = "com.sourceai.sevz", PKG_GSAI = "com.unfiltered.chat", PKG_HUB = "com.source.hub", PKG_SELF = "com.sourcebots.app";
    public static final String PERMISSION = "com.sourceai.permission.ECOSYSTEM_AUTH";
    public static final String AUTHORITY = "com.sourcebots.app.ecosystem";

    /** package -> pinned signing-certificate SHA-256 values (lower-case hex, no colons). */
    static final Map<String, Set<String>> PINS;
    static {
        Map<String, Set<String>> m = new LinkedHashMap<>();
        m.put(PKG_SEVZ, Collections.unmodifiableSet(new HashSet<>(Collections.singletonList(SUITE_CERT))));
        m.put(PKG_GSAI, Collections.unmodifiableSet(new HashSet<>(Collections.singletonList(SUITE_CERT))));
        m.put(PKG_HUB, Collections.unmodifiableSet(new HashSet<>(Collections.singletonList(SUITE_CERT))));
        m.put(PKG_SELF, Collections.unmodifiableSet(new HashSet<>(Collections.singletonList(SUITE_CERT))));
        PINS = Collections.unmodifiableMap(m);
    }

    /** "74:E8:DD..." or "74e8 dd..." -> "74e8dd..."; null -> "". */
    public static String norm(String hex) { return hex == null ? "" : hex.replaceAll("[^0-9A-Fa-f]", "").toLowerCase(Locale.ROOT); }

    /** True when pkg is pinned and it is signed only by pinned certificates (at least one). */
    public static boolean trusted(String pkg, Collection<String> certs) {
        if (pkg == null || certs == null || certs.isEmpty()) return false;
        Set<String> pins = PINS.get(pkg);
        if (pins == null) return false;
        for (String c : certs) if (!pins.contains(norm(c))) return false;
        return true;
    }

    /** The first package of the calling uid that is trusted, or null. Every package sharing a uid shares its signer. */
    public static String trustedCaller(String[] packagesForUid, Map<String, List<String>> certsByPkg) {
        if (packagesForUid == null || certsByPkg == null) return null;
        for (String p : packagesForUid) if (trusted(p, certsByPkg.get(p))) return p;
        return null;
    }

    /** Readable reason for the audit line when a caller is refused. */
    public static String refusal(String[] packagesForUid, Map<String, List<String>> certsByPkg) {
        if (packagesForUid == null || packagesForUid.length == 0) return "unknown caller (no package for its uid)";
        StringBuilder s = new StringBuilder();
        for (String p : packagesForUid) {
            List<String> c = certsByPkg == null ? null : certsByPkg.get(p);
            if (s.length() > 0) s.append("; ");
            if (!PINS.containsKey(p)) s.append(p).append(" is not a Source app");
            else if (c == null || c.isEmpty()) s.append(p).append(" signing certificate unreadable");
            else s.append(p).append(" signed by ").append(short8(c.get(0))).append(", expected ").append(short8(SUITE_CERT));
        }
        return s.toString();
    }

    static String short8(String hex) { String n = norm(hex); return n.length() <= 8 ? n : n.substring(0, 8) + "\u2026"; }

    /** Installed SourceBots signed with the old key while the new APK uses the suite key: Android needs an uninstall first. */
    public static boolean needsUninstallForKeySwitch(String installedCert, String apkCert) {
        return LEGACY_SOURCEBOTS_CERT.equals(norm(installedCert)) && SUITE_CERT.equals(norm(apkCert));
    }

    static List<String> list(String... s) { return Arrays.asList(s); }
}
