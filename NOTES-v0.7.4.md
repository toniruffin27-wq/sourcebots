# SourceBots 0.7.4 (versionCode 14) — Helper bubble over other apps — UNTESTED on a device

## New: SourceBots Helper bubble
- A separate accessibility service, `HelperService` ("SourceBots Helper bubble"), apart from Hands. Kate turns it on herself in Android Settings → Accessibility; SourceBots only opens that Settings page (More → Helper bubble (over other apps)… → Open Accessibility settings). Nothing is granted automatically.
- The bubble is the service's own `TYPE_ACCESSIBILITY_OVERLAY` window, so **no SYSTEM_ALERT_WINDOW / draw-over-apps permission** is requested or needed. It shows only after she taps Show the bubble in SourceBots; draggable (position remembered); tap opens Read my screen / Ask / Keep helping / Quiet / Close.
- Spoken replies through on-device TTS in the voice of the bot last open; the brain is that bot's Brain setting through the existing `Brain.complete` (free online first, Sev on the tablet as fallback; paid only if allowed).
- **Keep helping**: on each new app window (window-state change, 1.5 s settle) it reads again and says one short sentence if the screen really changed (digits ignored in the fingerprint), at most every 8 s, and turns itself off after 30 min.
- **Ask**: on-device speech recognizer inside the service (needs the microphone permission she already gave for calls). Spoken passwords/codes/card numbers are not used.

## Hard lines (HelperLogic, unit-tested)
- Accessibility **text only**: node text / content descriptions of visible `TYPE_APPLICATION` windows. No OCR, no vision, no pictures ever sent; never keyboards, system bars or other overlays; never its own app.
- **Password fields**: never read (not even hints); a password field anywhere on screen → "I can't read this screen."
- **FLAG_SECURE**: Android exposes this only through a capture request, so the helper calls `takeScreenshot` and closes the buffer immediately without reading it. `ERROR_TAKE_SCREENSHOT_SECURE_WINDOW`, any other failure, or Android < 11 → refuse (fail closed). This needs `canTakeScreenshot` in the service config; Android may show that in the service's permission summary.
- **Banking, payment, wallet**: exact package blocklist (≈50 banks, wallets, payment, transfer, card and trading apps) plus any package-name part containing bank/wallet/pay/payment/credit/card/finance/cash/money/crypto/coin/invest/trading/broker/loan/mortgage/insurance. Split screen with such an app → refuse the whole screen.
- **Money or secret screens in any app/browser**: card number, CVV/CVC, security code, expiry, routing/account number, IBAN/sort code, balance, online banking, transfer/send money, pay now, payment method, billing address, checkout, place order, add card, one-time/verification code, passcode, password, PIN, seed/recovery phrase, private key, SSN → refuse.
- Tablet lock screen (keyguard) → refuse. The words she hears are exactly "I can't read this screen." (the panel adds a short reason).
- Before text goes to a brain: digit runs of 6+ become [number]; "code: …"/"password: …" become [hidden]; capped at 4000 characters. Nothing from the screen is saved or logged.
- Lock: the bubble hides whenever SourceBots shows its lock and comes back after the code; it stops when the screen turns off.

## Files
- New: `HelperService.java`, `HelperLogic.java`, `res/xml/helper_service.xml`, `tests/HelperLogicTest.java`.
- Changed: `AndroidManifest.xml` (HelperService), `strings.xml` (label, description), `MainActivity.java` (More → Helper bubble…, lock hooks, About 0.7.4), `app/build.gradle` (0.7.4 / vc14), `build.yml` (runs HelperLogicTest).

## Tested
- HelperLogicTest 74 checks: listed and name-matched money apps blocked, ordinary apps (Chrome, Gmail, WhatsApp, Settings, YouTube, Great Source AI) allowed; 15 money/secret screen phrases refused, ordinary screens allowed ("river bank" passes); split screen with a bank app, password field, secure window, tablet locked, only our own app, empty screen all refused; numbers/codes scrubbed and capped; Keep helping timing and 30-minute expiry; prompts contain no outside assistant names.
- Android build compiles (debug test copy) and in CI.

## Untested
- Nothing ran on a device or emulator (no hardware virtualisation on this box): the overlay bubble, reading real app trees, the secure-window probe, Keep helping events, voice Ask and speech.
