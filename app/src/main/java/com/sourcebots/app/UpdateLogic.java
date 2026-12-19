package com.sourcebots.app;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure-Java rules for Updates and Termux (no Android classes, so tests run on a plain JVM). */
final class UpdateLogic {
    private UpdateLogic() {}

    static final String CERT_GSAI_SEVZ = "74e8ddb446ff9d8b98a80f271e848c950239ab4e4ff109f4c514355d0ea60683";
    static final String CERT_LEGACY_SOURCEBOTS = "f449f737e0f64ec420e78c5b722640538e6855b3f8656b5958669f987cefcc18";
    static final String CERT_SOURCEBOTS = CERT_GSAI_SEVZ;

    static final class App {
        final String label, pkg, defaultId, cert, namePrefix;
        App(String label, String pkg, String defaultId, String cert, String namePrefix) { this.label = label; this.pkg = pkg; this.defaultId = defaultId; this.cert = cert; this.namePrefix = namePrefix; }
    }
    static final App[] APPS = {
            new App("SourceBots (this app)", "com.sourcebots.app", "", CERT_SOURCEBOTS, "SourceBots-v"),
            new App("Great Source AI", "com.unfiltered.chat", "1zmIuo7wqtn3xZhWEUierIqI4VUgj91ke", CERT_GSAI_SEVZ, "GreatSourceAI-v"),
            new App("Sevz", "com.sourceai.sevz", "1-0qY2xC60VZDF4AYxAf_URa-sLgnMXO3", CERT_GSAI_SEVZ, "Sevz"),
    };

    static App app(String pkg) { for (App a : APPS) if (a.pkg.equals(pkg)) return a; return null; }

    private static final Pattern ID = Pattern.compile("(?:/d/|[?&]id=)([A-Za-z0-9_-]{10,})");
    private static final Pattern RAW = Pattern.compile("^[A-Za-z0-9_-]{10,}$");

    /** A Drive file id from a pasted link or a bare id, or null. */
    static String driveId(String s) {
        if (s == null) return null;
        s = s.trim();
        Matcher m = ID.matcher(s);
        if (m.find()) return m.group(1);
        return RAW.matcher(s).matches() ? s : null;
    }

    static String publicUrl(String id) { return "https://drive.usercontent.google.com/download?id=" + id + "&export=download&confirm=t"; }

    static boolean isZipHeader(byte[] b) { return b != null && b.length >= 4 && b[0] == 'P' && b[1] == 'K' && b[2] == 3 && b[3] == 4; }

    /** Why an APK must not be handed to the installer, or null when it may. installedCert null = not installed yet. */
    static String refuse(App want, String apkPkg, String apkCert, long apkVc, String installedCert, long installedVc) {
        if (apkPkg == null) return "That file isn't an Android app (APK).";
        if (!want.pkg.equals(apkPkg)) return "That APK is " + apkPkg + ", not " + want.label + " (" + want.pkg + "). Not installed.";
        if (apkCert == null) return "Couldn't read the APK's signature. Not installed.";
        if (!want.cert.equalsIgnoreCase(apkCert)) return "The APK is signed with a different key than " + want.label + " always uses. Not installed.";
        if (installedCert != null && !installedCert.equalsIgnoreCase(apkCert)) return "The installed " + want.label + " has a different signer, so Android would refuse this update.";
        if (installedCert != null && apkVc < installedVc) return "That is an older version (" + apkVc + ") than the one installed (" + installedVc + "). Android won't downgrade.";
        return null;
    }

    static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x & 0xff)); return s.toString(); }

    // ----- Termux RUN_COMMAND -----
    static final String TERMUX_PKG = "com.termux";
    static final String TERMUX_SERVICE = "com.termux.app.RunCommandService";
    static final String TERMUX_ACTION = "com.termux.RUN_COMMAND";
    static final String TERMUX_PERMISSION = "com.termux.permission.RUN_COMMAND";
    static final String TERMUX_BASH = "/data/data/com.termux/files/usr/bin/bash";
    static final String TERMUX_HOME = "/data/data/com.termux/files/home";
    static final String[][] PRESETS = {
            {"Sev status", "sh ~/sev/sev-start status"},
            {"Start Sev", "sh ~/sev/sev-start"},
            {"Restart Sev", "sh ~/sev/sev-start restart"},
            {"Stop Sev", "sh ~/sev/sev-start stop"},
    };
    static final String TERMUX_SETUP_LINE = "mkdir -p ~/.termux && echo 'allow-external-apps=true' >> ~/.termux/termux.properties && termux-reload-settings";

    /** bash -c arguments for one command line; null when empty or multi-line (one line at a time, always confirmed). */
    static String[] termuxArgs(String cmd) {
        if (cmd == null) return null;
        String c = cmd.trim();
        if (c.isEmpty() || c.indexOf('\n') >= 0 || c.indexOf('\r') >= 0 || c.length() > 2000) return null;
        return new String[]{"-c", c};
    }
}
