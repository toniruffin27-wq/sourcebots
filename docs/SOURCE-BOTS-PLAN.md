# Source Bots Plan

Owner: Kate. App: `com.sourcebots.app`. Zero spend. The shared bridge URL and baked bridge secret stay unchanged.

## Build and architecture

- Keep `MainActivity` and extract pure helpers as they are added: build rules in `BuildLogic`/`BuildGuard`, Hands rules in `HandsLogic`, ecosystem rules in `EcosystemProtocol`, and autonomy rules in `AutonomyPolicy`/`AutonomyEngine`.
- Keep GitHub changes on `bots/<task-id>` work branches with a pull request. Direct `main` changes need explicit target plus confirmation.
- Keep app lock and payment re-authentication persistent after restarts. Never log secrets, card numbers, or passwords.

## Confirmation limits

- Payments and purchases always ask for fresh details: amount, merchant or recipient, and source.
- Deletes that are hard to undo ask first; external deletes and app-lock-protected actions also ask for the app lock code.
- Code changes, releases, installs, Termux commands, and secret hand-over keep their own review screens.

## Autonomy addition (30 December 2026)

Source Bots can act on its own for the owner.

Source Bots may take actions without asking each time when:

- The owner has given it permission or access on the tablet, or
- The owner has asked it to do a task or reach a goal.

It uses those permissions to plan and carry out the steps itself, on the tablet and in the apps or accounts the owner connected. It does not ask for approval before each normal step.

Limits:

- Show a clear, plain log of every action it takes.
- Give the owner a Stop button that works at any time.
- Ask before it spends money or deletes data that is not easy to undo.

How this is built:

- `AutonomyPolicy` classifies each `ACTION` line. Normal steps (email, post, API call, local records, reminders, research, and normal Hands tasks in allowed apps) run alone. Money (`BUY`) and hard-to-undo deletes (`DELETE`, `ITEM_REMOVE`, and Hands money/delete tasks) ask first.
- `AutonomyEngine` runs a bounded plan loop (up to 4 planning rounds and 12 actions). It skips repeated steps, logs every start/result, and checks Stop between steps.
- After a reply, the app starts the engine for that bot's goal. The engine asks the bot's brain for the next steps after the first batch finishes. Cards for app changes and other review-only tools remain in the chat.
- `AutonomyLog` writes a plain text log in app storage. More → Activity log shows it under "Autonomous actions" and also includes it in the existing Activity log.
- Stop is available in the red bar at the top of the app while a task runs, in an ongoing notification action, and in the Hands overlay. Stop also stops the running Hands task and closes its confirmation dialog.
- `Hands` tasks the owner starts run at once in allowed apps unless the task spends money or deletes data. The same fresh amount/merchant/source confirmation and app lock re-authentication stay in place for money and deletes.
- Brain rules tell bots they may plan normal steps alone and must still ask for money or hard-to-undo deletes.

## Verification

- JVM tests cover policy classification, multi-step execution, money/delete confirmation, decline, Stop, duplicate skip, log format, and static wiring.
- Check on both tablets: normal action runs without a prompt, every step appears in the Activity log, Stop works from the app bar/notification/Hands overlay, BUY and DELETE still ask, and a declined step does not run.

## Open items

- Direct app code changes and Play uploads keep their review screens.
- Physical tablet sign-off is still required.
- Release signing secrets are still required for a signed release.
