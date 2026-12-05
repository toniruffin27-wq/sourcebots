# SourceBots 0.7.9 (versionCode 19): Great Source → named bot hand-off (UNTESTED on a device)

## Contract (Great Source 1.0.9 sends)
- An explicit intent to `com.sourcebots.app`, action `com.sourcebots.action.SEND_TO_BOT`, with extras:
  - `bot_name`: the name as spoken
  - `text`
  - `source=great_source`
  - `start=true`: a boolean or "true"/"1"/"yes"
- Received by the new exported `BotHandoffActivity`: translucent, noHistory, excluded from Recents. It does no UI work and passes the hand-off to MainActivity **in memory only**, matched by a one-time random token. Another app can't fake "start" through MainActivity extras.
- **The app lock comes first.** The lock code, its flow and its timeout are unchanged. The hand-off is handled in `unlocked()`.

## Matching the bot (`BotMatch`, pure)
- Ignores case, accents, punctuation, possessives and filler words: "my", "bot", "the", "named", "called", "to", "please"…
- Nearest by Levenshtein distance:
  - 0 typos for names up to 3 letters, 1 up to 6, 2 after that;
  - clear only if the next bot is at least 2 further away;
  - a start of the name ("Rob") counts when it fits exactly one bot.
- An exact name always wins. Two bots with the same name, close ties, no name or no match all show **"Send to which bot?"** with every bot listed, best guesses first.

## Trust (`HandoffLogic`, pure, plus `BotHandoffActivity.callerIsGreatSource`)
- **The caller.** The package must be `com.unfiltered.chat` as reported by Android, through one of:
  - `getCallingPackage()`;
  - `getLaunchedFromPackage()` on Android 14+ (its uid is checked against the installed package);
  - `getReferrer()`, only when the intent carries no self-set `EXTRA_REFERRER` / `EXTRA_REFERRER_NAME`, since those can be faked.
- **The certificate.** Every current signing certificate of the installed `com.unfiltered.chat` (PackageManager `GET_SIGNING_CERTIFICATES`) must be SHA-256 `74e8ddb446ff9d8b98a80f271e848c950239ab4e4ff109f4c514355d0ea60683`.
- **Her switch.** "Let Great Source start your bots" must be on: pref `gsStartBots`, off by default. The first verified hand-off asks once (Allow / Not now). It can be changed in Permissions → Great Source starts bots.
- **Start.** Needs start=true, source=great_source, a verified caller and the switch on. The text is then put in that bot's box and sent through the same `onSend()` as her SEND: the password/card filter applies and the bot starts its reply or plan.
- **Draft otherwise.** Any check failing, or another bot still working, leaves a draft that waits for SEND. A toast says so.
- **Activity log.** Each hand-off is logged as `HANDOFF`: the bot, the name asked for, the text length (never the text), started or draft, and why.
- **Existing rules.** Buy, Delete, Install, Hands, Termux and app builds still stop for her tap. Only the auto-run connection actions (Email, Post, Do) run as before. Shared text from any other app never auto-runs.
- **Tip for Great Source 1.0.9.** For the strongest caller check, start the activity with `ActivityOptions.setShareIdentityEnabled(true)` (Android 14+), or with `startActivityForResult`. The plain referrer also works.

## Share fix (plain ACTION_SEND)
- `ShareActivity` reads this intent's own text every time: `EXTRA_TEXT` as a CharSequence, then as a String, then the first ClipData item (`ShareLogic.pick`). It also handles `onNewIntent`.
- MainActivity ignores share text when reopened from Recents (`FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY`). Before, stale or empty text was seen on the emulator.

## Tested
- **HandoffTest** (55 checks): the matcher, the trust check (caller sources, a faked referrer, the wrong certificate, multiple signers, a uid mismatch, the switch, start and source) and `ShareLogic.pick`.
- **FeatureListTest** (429 checks) and **ShareLogicTest** (11).
- The debug build compiles. CI builds the signed release.

## Untested
- A real hand-off from Great Source 1.0.9 on the tablet; which caller signal Android actually provides there; the lock-then-bot flow; the Allow question; the bot auto-starting.
- The share fix on the emulator or tablet.
