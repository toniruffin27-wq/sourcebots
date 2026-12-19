package com.sourcebots.app;

/** v0.8.13: one place for the version shown in About, Settings, the What works page and the ecosystem status. */
public final class AppVersion {
    private AppVersion() {}
    public static final String NAME = "0.8.13";
    public static final int CODE = 33;
    /** "v0.8.13 (versionCode 33)" */
    public static final String LABEL = "v" + NAME + " (versionCode " + CODE + ")";
    /** Target hardware profile . */
    public static final String HARDWARE = "Samsung Galaxy Tab S11 (2560x1600, 120 Hz, S Pen, DeX & Multi-Window)";
}
