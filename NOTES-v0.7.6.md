# SourceBots 0.7.6 (versionCode 16) — Secure hand-over for logins and cards — UNTESTED on a device

## New: More → Secure hand-over (logins and cards)…
- A separate screen, `VaultActivity` (not exported, excluded from Recents). It sets `FLAG_SECURE` before any content is shown, and on its dialogs too, so there are no screenshots, no screen recording and a blank Recents thumbnail. On Android 13+ it also calls `setRecentsScreenshotEnabled(false)`. It finishes itself in `onStop`, so it can only be reopened from the unlocked app. `MainActivity.openVault` does nothing while SourceBots is locked.
- **Storage:** `VaultStore` keeps the whole list as one AES-256-GCM blob under its own Android Keystore key (`sourcebots_vault_key`, separate from the brain/connection key). Nothing is exported or logged.
- **Logins:** site, user, password. **Cards:** holder, number (Luhn-checked), expiry, ZIP. The card security code (CVC) is never stored; there is no field for it and validation refuses one. Passwords show as dots and card numbers as the last four digits only.
- **Hand-over:** Copy user / password / number / expiry puts the value on the clipboard, marked sensitive (`ClipDescription.EXTRA_IS_SENSITIVE`), and clears it after 45 s if it's still our clip. The Activity log says *"Copied the password of login:netflix"*, never the value.

## What a brain sees
- Only placeholders: `{{login:netflix}}`, `{{card:visa}}` (appended to the connections list the brain gets), plus a new tool line `ACTION: HANDOVER | login:name or card:name | why`. That card opens the panel at that entry with the bot's reason; she copies what the site needs herself.
- **Guard:** before any text reaches a brain (`Brain.complete`, the chat brain including history, business records and the Sevz bridge, the call stream in `DialogueBrain`, so the Helper bubble too), every saved user name, password or card number (4+ characters; card numbers also with spaces or dashes) is swapped for its placeholder.

## Connections
- A template she writes may use `{{login:name.user|password}}` and `{{card:name.number|expiry|holder|zip}}`. Values are filled in on the tablet, escaped for where they land, and masked (raw, JSON-escaped, URL-encoded and digits-only forms) in previews, results and the Activity log.
- Such a connection must be **Ask me first** (or buy/delete); otherwise `ConnRun.build` refuses it. In chat it always shows a "Use your saved …?" confirm with Cancel first. **Schedules never use it** (`Sched.runAuto` refuses).
- Text a bot fills in (`{{to}}`, `{{text}}`, …) is inserted literally and never expanded, so a bot can't pull a saved value into a field it controls (tested).

## Unchanged
- The app lock code, lock flow and 30 s timeout. The Helper bubble's secure-window check. BuildLogic's blocklist.

## Tested
- VaultLogicTest (35 checks): names, Luhn, expiry, no CVC, masks, placeholders only for the brain, resolve, hand-over targets, template refs, and redaction (passwords, users, card numbers with separators; ZIP and expiry left alone; longer digit runs are not matched).
- VaultConnTest (12 checks, org.json): templates fill and JSON/URL-escape vault values; bot-filled text stays literal; a field is required; a missing entry gives a plain message; no resolver means no vault access; values are masked; buy connections always ask.
- FeatureListTest (401 checks): updated list (hand-over built; showing values to a bot, CVC and one-time codes declined).
- Debug build compiles; CI builds the release.

## Untested
- Nothing ran on a device or emulator (no hardware virtualisation on this box): the screen, FLAG_SECURE, Keystore on her tablet, the sensitive clipboard and its 45 s clear, the HANDOVER card, and a connection using a saved login.
