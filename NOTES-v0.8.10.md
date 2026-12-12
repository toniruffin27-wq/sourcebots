# SourceBots v0.8.10 (vc30) - Part 9 luxury visual pass

- Replaced every low-res Android system bitmap icon (call, mic, notification small icons) with crisp VectorDrawables: ic_call, ic_mic, ic_notify - sharp at any DPI on the Tab S11.
- New pure-vector SourceSuite emblem (ic_suite_emblem): warm peach radial core, 4-stop champagne-gold trim ring and crown, same gold stops as SuiteStyle.GOLD_TRIM.
- Every bar icon button now has a borderless champagne-gold ripple (ripple_gold) and a haptic tap.
- Background colours, fonts, radii, gold trim tokens unchanged (ThemeTokensTest), bot runtime, LockSession, BuildGuard, BuildPolicy and ClipMaker filters untouched.
- UNTESTED on hardware.

## Bot deletion override (Kate, Dec 12 2026)
- BotRuntime.deleteBot(id, confirmed) and DELETE /bots/{id}?confirmed=true (or JSON body confirmed=true). Unconfirmed deletes are refused with 409, so nothing auto-deletes.
- A confirmed delete removes the registry entry, the transcript file, long-term memory, workspace/{id} files, scheduled wakes and turn handles, and appends {botId, name, timestamp, confirmed:true} to deletions.log.
- BotRuntimeTest and BotHttpServerTest now check refused unconfirmed deletes and a clean confirmed delete with the audit log.
