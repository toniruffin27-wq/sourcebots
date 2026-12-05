# SourceBots 0.7.7 (versionCode 17) — PIN-gated recurring payments — UNTESTED on a device

**This is not a certified payment system.** The app text says so plainly (`PayLogic.DISCLAIMER`, shown first on the Payments screen and in the rule review): SourceBots isn't a bank, card company or payment processor, and isn't PCI-certified. It only sends the request her merchant connection describes.

## New: More → Payments (recurring, PIN)…
- **Payment PIN:** 4–8 digits, separate from the app lock (which is unchanged). Repeated digits and simple runs are refused. Stored only as `pbkdf2-sha256$150000$salt$hash` (PBKDF2WithHmacSHA256, 16-byte random salt, 256-bit), checked in constant time, never logged.
- **Lockout:** 5 wrong PINs lock payments for 30 minutes. The counter and lock are persisted. If the clock is moved back past the lock time, it locks for a full 30 minutes again.
- **Rules:**
  - One merchant per rule (one of her **Buy** connections), a fixed amount, a cap per payment, weekly (a weekday) or monthly (day 1–28), a time, and a note.
  - Validation refuses amount > cap.
  - The rule pays by itself only after she reviews it and taps **Confirm with PIN**. That records the connection's address (`scheme://host`) at that moment.
- **When due** (AlarmManager exact or inexact, `PayReceiver` → `PayRun.run` off the main thread), `PayLogic.check` must pass:
  - the rule was confirmed with the PIN;
  - it is active;
  - it is the same merchant, still a Buy connection, at the same address;
  - the amount is above 0 and at or under the cap.

  The request is built with `ConnRun.build(c, params, pinRule=true)`. Params are `{{amount}}`, `{{num:amount_cents}}`, `{{currency}}`, `{{note}}` and `{{merchant}}`. A saved card from the hand-over panel can be used in her template.
- **Stops and waits for her tap:**
  - over the cap, a different merchant or address, or not a Buy connection;
  - a missing secret, or a failed payment (no automatic retry);
  - any **verification step** (2FA, OTP or one-time code, MFA, 3-D Secure, `requires_action`, `authentication_required`, challenge, SCA, step-up), whether it arrives as an error or a 2xx answer;
  - a payment that came due while the tablet was off (no catch-up).

  The rule becomes *Waiting for your tap*, its alarm is cancelled, and she gets a notification.
- **Her choices for a waiting rule:**
  - **Pay now…** (PIN; still never over the cap; her tap counts only for that run);
  - **Confirm the new address…** (PIN);
  - **Skip this one…** (PIN).

  Pause needs no PIN. Resume and Remove need the PIN.
- **Notifications:** one after every payment (amount, merchant, the merchant's masked answer, next date) and after every stop. They are private on the lock screen. Tapping one opens Payments only after the app lock.
- **Bots** have no action to create, change or run a rule. Schedules can't pay.
- **Activity log:** every payment, stop, new or removed rule and wrong PIN is logged as `PAY`. The PIN never is.
- Reboots, time changes and time-zone changes re-set the alarms (ReminderReceiver and SchedReceiver).

## Unchanged
- The app lock code, its flow and the 30 s timeout. BuildLogic's blocklist. The Helper bubble's secure-window check.

## Tested
- **PayLogicTest** (70 checks, run in New York and UTC time):
  - PBKDF2-HMAC-SHA256 known vectors (c=1, c=4096);
  - PIN rules, salted hashes, the stored text never containing the PIN, too few iterations refused;
  - the 5-try lock, 30 minutes, unlocking afterwards, clock-back, and a right PIN resetting the count;
  - amount parsing;
  - rule validation, merchant, address, kind, the cap (even on her tap), paused and waiting rules;
  - verification detection (10 positive and 5 negative cases);
  - next monthly and weekly runs, including 9 AM kept across the March DST change;
  - the disclaimer wording.
- **FeatureListTest** (412 checks): PIN payments are built; paying without a PIN rule and answering 2FA are declined.
- The debug build compiles. CI builds the signed release.

## Untested
- Nothing ran on a device or emulator: the alarm firing, a real merchant request, notifications, the PIN screens (FLAG_SECURE dialogs) and rescheduling after a reboot. No money was sent by any test.
