# SourceBots 0.7.8 (versionCode 18): Rundown window (UNTESTED on a device)

## New: More → Rundown (today, read aloud)…
- **Floating window** (the 0.7.3 window frame): drag, resize, collapse. It hides when the app locks, and **speech stops on lock** through the new `FloatWindows.onLock` hook. The lock code, its flow and its timeout are unchanged.
- **Only real log entries.** `RundownLogic.build` reads:
  - `files/activity.json`: the existing masked activity log, every type as logged. Unknown types are kept under their logged name. An entry with no details says "(no details were logged)".
  - **Sev's logs**: the stdout of a Termux line she confirms. Only lines that begin with a date and time are used: `YYYY-MM-DD HH:MM[:SS][,ms][Z|±hh:mm]`, optionally in `[ ]`. Lines without a time, with a bad date, or from another day are left out and counted in the heading.
  - Entries are limited to today (local midnight to now), sorted oldest first, with exact duplicates dropped. The newest 120 are kept, and the heading says how many were left out.
  - An empty day shows and says **"Nothing was logged today."** Bad JSON or garbage gives no entries rather than a guess. There is no model involved.
- **Read aloud entry by entry:**
  - Uses on-device TextToSpeech with an `UtteranceProgressListener`. Each entry says the time, the kind, "didn't work" if it failed, and the logged words.
  - Controls: Play/Pause, Prev, Next, Stop (back to the first entry), and tap an entry to jump to it.
  - TalkBack reads the same words as each row's description.
- **Hidden:**
  - In shown and spoken text: digit runs of 7 or more (card, phone), "code/PIN/OTP is 123456", key-like strings, and anything matching a saved hand-over value (`VaultStore.guard`).
  - Text is capped at 240 characters per entry.
- **Pull Sev's logs…:**
  - The existing Termux confirm shows the exact line, and it runs only on **Run**:
    `for f in ~/sev/logs/*.log; do [ -f "$f" ] && echo "== $(basename "$f" .log)" && tail -n 150 "$f"; done; true`
  - The line reads only (a test checks there's no rm, redirect, curl, install and so on).
  - `TermuxResultReceiver` stores the stdout (last 60 KB) in the private prefs `rundownSev` / `rundownSevAt`, replacing the previous pull. It refreshes the window if it's open. A failed pull is shown in the window.
  - Sev lines are used only on the day they were pulled.
  - The run is logged as TERMUX as before. Opening the Rundown itself writes nothing to the log.
- Refresh and Copy (copied text goes through the same guard).
- Bots have no action to open the Rundown or pull logs.

## Unchanged
- The app lock, BuildLogic's blocklist, the Helper bubble's secure-window check, and Payments. Nothing is installed on her device.

## Tested
- **RundownLogicTest** (55 checks, run in New York time and UTC):
  - empty or missing or bad logs give "Nothing was logged today.";
  - only today's activity entries; yesterday and future entries left out; duplicates dropped; failures kept;
  - Sev parsing: headers, `[ ]` and `,ms` stamps, Z time converted, times without seconds, untimed, malformed and other-day lines counted;
  - card numbers, codes and keys hidden; amounts and short numbers kept;
  - the 120 cap; the spoken and window wording; the Termux line is one line and reads only.
- **FeatureListTest** (423 checks).
- The debug build compiles. CI builds the signed release.

## Untested
- Nothing ran on a device: the window, speech and auto-advance, stopping on lock, the Termux pull and result, and the **real format of Sev's log files**. If Sev writes lines without a leading date and time, they are left out and counted rather than guessed. The line format may then need a small change once a real `~/sev/logs` sample is seen.
