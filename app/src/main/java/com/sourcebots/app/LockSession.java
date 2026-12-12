package com.sourcebots.app;

/**
 * v0.8.9: the app lock session lives for the whole process, not for one screen. The code is asked for only when the
 * process starts fresh (cold start) or when Kate locks on purpose. Pausing, stopping, the Home button, the app switcher,
 * screen timeout, DeX or Multi-Window resizing and activity re-creation never lock again. Pure Java so it is unit tested.
 */
final class LockSession {
    private LockSession() {}
    private static volatile boolean unlocked = false;

    /** True when this process has already been unlocked with the right code. */
    static boolean isUnlocked() { return unlocked; }
    /** After the right code. */
    static void markUnlocked() { unlocked = true; }
    /** Only when Kate explicitly locks (manual Lock). */
    static void manualLock() { unlocked = false; }
    /** Activity lifecycle callbacks: deliberately do nothing, so leaving the screen never re-prompts. */
    static void onActivityPaused() {}
    static void onActivityStopped() {}
    static void onActivityResumed() {}
    /** Whether a newly created (or re-created) activity must show the lock. */
    static boolean lockOnCreate() { return !unlocked; }
    /** Test hook: what a brand-new process looks like. */
    static void resetForNewProcess() { unlocked = false; }
}
