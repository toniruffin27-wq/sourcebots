# SourceBots 0.7.3 (versionCode 13) — Floating windows — UNTESTED on a device

## New: floating windows (inside SourceBots only)
- Kinds: **Reply** (Pop out under any reply; selectable text, Copy, Speak in the bot's voice), **Reference** (Float button on each GSAI and Sevz knowledge file), **Picture** (More → Floating windows… → Open a picture…, decoded to at most 2048 px), **Pages** (Scratch pad saved to files/scratch.txt, Today's report, What works and what's not yet, the current bot's profile).
- Move by dragging the title bar; resize from the ◢ corner; double-tap the title to fill the screen and again to restore; – collapses to the title bar; ✕ closes. A tap anywhere on a window brings it to the front; the front one gets the bright gold edge and more shadow. Up to 8 open (the oldest closes, with a note). They're clamped back on screen when the screen turns or the window size changes.
- Taps on a window don't fall through to the chat; taps outside windows reach the app as normal.
- Lock: windows live in their own layer under the call screen and the app lock. Whenever the app locks they hide (also from TalkBack) and come back after the code. No SYSTEM_ALERT_WINDOW: nothing is drawn over other apps.
- More → Floating windows… lists open windows (top first), brings one to the front, or Close all windows.

## Files
- New: `FloatLogic.java` (pure geometry and stack rules), `FloatWindows.java` (Android layer and window frame), `tests/FloatLogicTest.java`.
- Changed: `MainActivity.java` (layer in the frame, lock hides/shows it, Pop out link, knowledge Float button, More → Floating windows…, picture picker result, About 0.7.3), `app/build.gradle` (0.7.3 / vc13), `build.yml` (runs FloatLogicTest).

## Tested
- FloatLogicTest 57 checks: cascade placement always inside the area (big, small and tiny screens), drag keeps the title bar reachable on every edge, resize minimum and right/bottom limits, clamp after rotation, maximize, stack order, 8-window eviction, close all, titles, picture sample size. Earlier suites still run in CI.
- Android build compiles (debug test copy) and in CI.

## Untested
- Nothing ran on a device or emulator (this box has no hardware virtualisation): touch dragging/resizing, double-tap, collapse, the look, picture decoding, the scratch pad saving, hiding under the lock.
