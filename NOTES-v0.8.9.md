# SourceBots v0.8.9 (versionCode 29)

## Why
Kate asked for her 10-section bot runtime spec to be installed on top of SourceBots (skip what is already there), and for the app lock to stop asking for her code every time she leaves the screen.

## App lock
- New LockSession: the unlocked state lives for the whole process. The code is asked for only on a fresh start (cold start) or a manual lock.
- Removed the 30-second re-lock in onStart. Home, app switcher, screen timeout, DeX and Multi-Window resizing and activity re-creation no longer ask again. Reminders, shares, hand-offs and payments opened while already unlocked run right away.

## Bot runtime (BotRuntime, BotHttpServer, RuntimeHost)
1. Registry of permanent bots: id, name, optional description, idle/busy status, lastActive. The app's existing bots are imported with their own ids. Brain = the bot's Brain setting (any OpenAI-compatible endpoint or the on-tablet model).
2. create and list. No delete in the runtime or API (DELETE answers 405). The existing chat-list Delete in the app is unchanged and does not remove the runtime record.
3. Append-only transcript per bot (seq, role, text, timestamp) in runtime/transcripts/<id>.jsonl. Description is the system prompt.
4. Async turns: send returns a turnId at once; poll pending/running/completed/superseded/failed with reply or error. Worker pool size = workerPoolSize (4).
5. Busy policies: SUPERSEDE (default), REJECT (409), QUEUE (FIFO).
6. Short-term transcript capped at tokenBudget (4000, chars/4 estimate). Overflow is summarized into a long-term store with an inverted keyword index; relevant memories are injected each turn and searchable on demand.
7. Attachments: explicit list or [[file:path]] references, workspace-relative (absolute paths inside the workspace are rewritten), at most 8, non-empty, default cap 1 MiB (never above 25 MiB), traversal blocked. Text is injected; binary gives metadata and SHA-256.
8. Bots ask other bots by name with a [[ask:Name]] line or the SDK delegate call. Nested turn; caller records the delegation and reply, callee records the inbound request. Depth limit 4.
9. Scheduler (once, hourly, daily, interval >= 60 s) wakes a bot with its task list; the status report goes to runtime/reports.jsonl.
10. Java SDK facade (BotRuntime) and HTTP API on 127.0.0.1:8097 only, bearer token required (Settings, Bot runtime, Copy runtime API token): POST /bots, GET /bots, POST /bots/{id}/prompts, GET /bots/{id}/transcript, GET /bots/{id}/status (?turn=) and GET /turns/{turnId}, POST /bots/{id}/schedule. Extras: GET /bots/{id}/memory?q=, GET /reports, GET /health.

## Known gaps (flagged, not hidden)
- Turn handles are kept in memory: after the app process ends, old turnIds can't be polled (transcripts and schedules persist).
- The runtime scheduler and API run while the app process is alive; the existing AlarmManager schedules are unchanged.
- Bots created through the API live in the runtime registry; they are not added to the chat list.

## Safety kept
BuildPolicy, ClipMaker filters, BuildPolicyTest and FilterIntegrityTest untouched. No vendor model names added.

## Tests
New BotRuntimeTest (117 checks) and BotHttpServerTest (35 checks over real loopback sockets). On-device behaviour is UNTESTED.
