# SourceBots Hardware Test Checklist — v0.9.0

Status: **not signed off on physical hardware yet**. Do not mark a release as hardware-verified until every box is checked on both tablets.

Target devices:
- Samsung Galaxy Tab A9+ 5G
- Samsung Galaxy Tab 11 (S11)

## Install and build
- [ ] Install the release-signed APK on both tablets.
- [ ] Confirm the package is `com.sourcebots.app` and About shows `v0.9.0 (versionCode 39)`.
- [ ] Confirm the Source Cloud bridge works on first install without pasting a key.
- [ ] Confirm no secret, token, or bridge value appears in logcat.

## Safety gates
- [ ] New payment rule shows amount, merchant, and source, then asks for the payment PIN.
- [ ] Scheduled payment stops at its due time and does not pay until Pay now plus the payment PIN.
- [ ] Payment with a changed merchant or connection address is refused.
- [ ] Hands payment/purchase/delete task shows the fresh confirmation screen before starting.
- [ ] Delete bot shows a first confirmation, then asks for the app lock code.
- [ ] Delete business record, saved login/card, and picked file ask for confirmation and re-authentication.
- [ ] Copy password/card number asks for the app lock code first.
- [ ] Wrong app lock codes persist across app restart and grow from 30 seconds to 60 seconds and longer.

## Autonomous operation
- [ ] Ask a bot to do a normal task in an allowed app or connection; normal steps run without a per-step question.
- [ ] Every action appears in More → Activity log under Autonomous actions, in plain words, with no secrets or message bodies.
- [ ] STOP in the app bar ends the run before the next step.
- [ ] STOP in the running notification ends the run while SourceBots is in the background.
- [ ] STOP in the Hands overlay ends a Hands task and the run.
- [ ] BUY and DELETE steps pause and ask first; Cancel skips the step and does not run it.
- [ ] A Hands money/delete task still asks for amount, merchant/source and app lock code.
- [ ] Normal Hands tasks in allowed apps start without the old “Let bot use the tablet?” prompt.

## GitHub flow
- [ ] Fine-grained PAT saves encrypted and Test GitHub access returns the login.
- [ ] A change commits to `bots/<task-id>`, opens a pull request, and triggers the build on that branch.
- [ ] No change is written directly to `main` without explicit target plus confirmation.
- [ ] Build failure log tail is readable and does not leak tokens.
- [ ] Revert also uses a work branch and pull request.

## Issue bus
- [ ] Turn off Wi-Fi or use a missing PAT; trigger an error; confirm the event stays in the local outbox.
- [ ] Restore network or save a PAT; confirm the outbox flushes to GitHub Issues with `issue-event`, `app:source_bots`, and `severity:*` labels.
- [ ] Confirm the local warning notification appears once per fingerprint, not repeatedly.
- [ ] Confirm no prompt text, secrets, or tokens appear in the issue body.

## Notifications and tablet UI
- [ ] Android 13+ asks for notification permission once with a clear reason; core features still work if denied.
- [ ] `source_status` and `ecosystem_issues` channels appear in Android Settings.
- [ ] Rotation, two-pane layout, font scale 130%, and dark/light system bars remain readable.
- [ ] Local Ollama/Termux loopback works over `http://127.0.0.1`; remote HTTP is blocked.

## Scheduling and battery
- [ ] Schedule wake survives reboot where Android allows it.
- [ ] Payment reminder wakes without auto-paying.
- [ ] Record battery use for 30 minutes of normal chat use.

Signed off by: ______________________  Date: ______________
