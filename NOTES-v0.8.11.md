# SourceBots v0.8.11 (vc31) - Part 9 luxury pass + remaining UI wiring

- Lock screen: soft light peach at the bottom of the gradient (SuiteStyle.LOCK_PEACH_BOTTOM #FFE5D4, opaque by day, soft glow by night), SourceSuite vector emblem above the name, champagne-gold trim on every key, one haptic tap + gold ripple per key. 0110 default code and process-lifetime LockSession unchanged.
- Lock now: lock icon in the top bar, Settings > App lock > Lock now, and More > Lock now. All call LockSession.manualLock(); Home, app switch, screen timeout, DeX and Multi-Window still never re-lock.
- Call button double haptic fixed: barButton gives exactly one tap. Every panel button (addBtn) now gives one haptic tap too.
- Empty state: vector emblem inside the seed of life. Loading state: small gold spinner beside "is thinking". Error state: vector alert icon (ic_alert).
- Bot runtime panel (Settings, Your bots, More): status, 127.0.0.1:8097 endpoint, masked token with Copy, every runtime bot (idle/busy, last active, Transcript, Delete), scheduled wake-ups, recent turns, deletion audit.
- Bot delete UI: Delete on every bot card and runtime row, one "Yes, delete it" confirmation, then BotRuntime.deleteBot(id, true) plus the app's chat, tasks, picture and app schedules. Deleted ids are never re-imported at start-up; bots deleted through the API leave the app list too.
- API-created bots are listed in Your bots ("Created through the runtime API"); bots created in the app after start-up are synced into the runtime.
- Turn status survives restarts: finished turns are saved to runtime/turns.jsonl (last 500); GET /turns/{id} falls back to it; new GET /turns?botId=&limit=. Delete removes that bot's saved turns.
- Tests: BotRuntimeTest, BotHttpServerTest, ThemeTokensTest extended; BuildGuard, BuildPolicy, ClipMaker filters untouched.
- UNTESTED on hardware.
