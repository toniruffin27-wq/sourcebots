# Source Bots 0.9.0

A personal Android app for Kate with bots you create. Each bot has its own look, instructions, chat, tasks and tools.
The app uses the Source family look: matte gold, champagne and peach, with fine-line sacred geometry.

- **Package:** `com.sourcebots.app`
- **Version:** 0.9.0, version code 39
- **Android:** 10 or newer (API 29), target API 35
- **Language:** Java + Android views. No paid services are required, and there are no ads or tracking.

Status: all JVM tests and the Android debug build pass locally. GitHub Actions runs the same checks for releases.
**UNTESTED on physical tablets.** Use [HARDWARE-TEST-CHECKLIST.md](HARDWARE-TEST-CHECKLIST.md) before calling a
release finished.

## What it does

- **Your own bots:** create bots with a name, look, instructions, model, voice and memory. Chat by text or voice.
- **Brains:** Source Cloud bridge works on first install. You can also use free online models, the tablet brain on
  loopback, or tablet-only mode. Paid models only run if you allow them. Labels tell you which route is active.
- **Voice:** speak to a bot, hear replies through Source Voice on `127.0.0.1` or Android TextToSpeech, and use Open
  dialogue for a live spoken call. Open dialogue never runs actions.
- **Autonomy:** when you give a bot a task or goal, it plans and runs normal steps in apps and accounts you allowed
  without asking for every step. It always asks before spending money or deleting data that is hard to undo.
- **Hands:** lets a bot read the screen and tap, type, scroll or open an allowed app through Android accessibility.
  It never works in Settings, installers, banking, payment or wallet apps, and never types passwords.
- **Tasks and records:** business records, reminders, schedules, email (SMTP/IMAP), contacts, SMS and chat drafts,
  PDF invoices, files, Google Drive, web search and research notes.
- **Schedules:** run a bot at times you pick, including after a reboot. Scheduled jobs keep their own rules and do
  not run money, delete, install, Hands or app-build steps by themselves.
- **Private GitHub work:** changes go to a `bots/<task-id>` work branch with a pull request. A direct change to
  `main` needs an explicit target and confirmation.
- **Secure hand-over:** logins and card details are encrypted on the tablet. Bots see placeholders, never values.
  Card security codes are never saved.
- **App lock:** the app starts on the `0110` pad. Failed tries and lockout deadlines are saved and survive restart.
  Fingerprint or face unlock can also be used if the tablet has it.
- **Sister apps:** Great Source AI and Source Hub can hand work to a named bot. Shared rules live in
  [docs/ecosystem/schemas.json](docs/ecosystem/schemas.json).
- **What works page:** More → What works lists built, doable and declined features in plain words, with the
  Android tool for each one.

## Autonomous operation

- **Runs without a prompt:** email, post, API connections, local records, reminders, research, and normal Hands
  tasks in apps you allowed.
- **Always asks first:** `BUY`, `DELETE`, `ITEM_REMOVE`, and Hands money or delete tasks. Hands money and delete
  tasks also need the app lock code again. Payments always name the amount, merchant or recipient, and source.
- **Plain log:** every step is written to a text log. Open **More → Activity log** to see it under
  **Autonomous actions**. Secrets and message bodies stay out of the log.
- **Stop:** use the red **STOP** bar in the app, **Stop** on the ongoing notification, or the Hands overlay STOP.
  Stop works between steps and closes an open confirmation.
- **Limits:** app code changes, Play uploads, installs, Termux commands, and secret hand-over keep their own review
  screens. Scheduled jobs do not use autonomous mode.

See [docs/SOURCE-BOTS-PLAN.md](docs/SOURCE-BOTS-PLAN.md) for the build plan, rules and verification list.

## Safety and privacy

- All remote traffic uses HTTPS. Plain HTTP is allowed only for `127.0.0.1` and `localhost` for local tests and the
  tablet brain.
- The Source Cloud bridge URL and baked shared bridge secret are unchanged for today. The secret is never written
  to logs, docs, tests or chat.
- API keys, login vault entries and card details use Android Keystore-backed encryption where available.
- Runtime failures go to a local issue outbox and then to GitHub Issues on Source-Hub when you add a fine-grained
  GitHub token. Without a token, nothing is sent.
- See [legal/PRIVACY_POLICY.md](legal/PRIVACY_POLICY.md) and [legal/THIRD_PARTY_TERMS.md](legal/THIRD_PARTY_TERMS.md).

## Install on Android

The build produces a debug APK at `app/build/outputs/apk/debug/app-debug.apk`. It is signed with the Android debug
key, so you can install it directly on a tablet:

1. Copy `app-debug.apk` to the tablet.
2. Allow "Install unknown apps" for your file manager.
3. Tap the APK and allow the install.

This is not a Play Store build and has not been checked on a real tablet yet. Release builds use CI signing
secrets; without them the local release output is unsigned.

## Build and test

JVM tests (JDK 17):
```
bash tests/run.sh
```
Android build:
```
./gradlew --no-daemon assembleDebug
```
Other checks:
```
./gradlew --no-daemon lintDebug
```
GitHub Actions runs the JVM tests, version checks, Android builds and signing checks on pushes and pull requests.

## Docs

- [docs/SOURCE-BOTS-PLAN.md](docs/SOURCE-BOTS-PLAN.md) — build plan, confirmation rules, autonomy, open items
- [HARDWARE-TEST-CHECKLIST.md](HARDWARE-TEST-CHECKLIST.md) — tablet sign-off list
- [docs/ecosystem/schemas.json](docs/ecosystem/schemas.json) — shared ecosystem schemas
- [LICENSE](LICENSE) — personal-use license
- [legal/PRIVACY_POLICY.md](legal/PRIVACY_POLICY.md) — privacy policy
- [legal/THIRD_PARTY_TERMS.md](legal/THIRD_PARTY_TERMS.md) — third-party terms and fonts
