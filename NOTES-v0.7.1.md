# SourceBots 0.7.1 (versionCode 11) — UNTESTED on a device

## New
- **Share to SourceBots.** A small exported `ShareActivity` takes `ACTION_SEND` `text/plain` from any app (for example Great Source AI 1.0.8's "Send to SourceBots" button) and only forwards the text to `MainActivity`.
  - The app lock always comes first (a share into a running app forces the lock). The lock code, lock flow and 30 s timeout are unchanged.
  - After unlock: "Send to which bot?" with Cancel. The text lands in that bot's message box as a draft. Nothing is sent until she taps SEND; shared text never runs ACTION lines (those are only read from assistant replies).
  - No bots: offers "Create a bot", and the text waits in the new bot's box (dropped if she cancels).
  - Non-text shares: ignored with "SourceBots can only take shared text."
  - The password/PIN/card/one-time-code filter at SEND is unchanged.
- **One-tap Brain pill.** Tap: Free + tablet → Sev on tablet → Sevz core → Paid allowed → Free + tablet. Moving onto Paid still asks "Allow paid models?" (Keep free → Free + tablet). Long-press opens Settings. A bot with its own brain keeps it (the note says so).
- About text updated to 0.7.1.

## Files
- New: `ShareActivity.java`, `ShareLogic.java`, `BrainCycle.java`, `tests/ShareLogicTest.java`, `tests/BrainCycleTest.java`.
- Changed: `AndroidManifest.xml` (ShareActivity + SEND text/plain filter), `MainActivity.java` (takeShare/offerShare, draft into the box, brain pill tap/long-press), `app/build.gradle` (0.7.1 / vc11), `build.yml` (runs the two new tests).

## Tested
- Unit tests: ShareLogicTest 11 checks, BrainCycleTest 11 checks (plus the existing suites in CI).
- Emulator (x86_64, test copy with FLAG_SECURE removed only so screenshots work): share → lock → "Send to which bot?" → draft in the box, nothing sent; no-bots → "Create a bot"; Great Source AI's button opens SourceBots at the lock and then the picker.

## Untested
- Everything on her Galaxy Tab S11.
