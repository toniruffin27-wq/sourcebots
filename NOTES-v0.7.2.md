# SourceBots 0.7.2 (versionCode 12) — Open dialogue — UNTESTED on a device

## New: Open dialogue (live voice call with a bot)
- Phone button next to the microphone in a bot's chat. Asks for RECORD_AUDIO (and POST_NOTIFICATIONS on Android 13+) the first time.
- `CallService`: foreground service, `foregroundServiceType="microphone"`, ongoing notification "Call with <bot>" (timer, Mute, End call; lock-screen shows only "SourceBots call in progress"). Keeps running while she uses other apps. Ends by itself after 15 quiet minutes, or on "hang up"/"goodbye".
- Continuous listening: Android `SpeechRecognizer` with partial results, restarted after every result/silence/error (busy, network and client errors back off).
- Barge-in: while the bot thinks or speaks, a partial result of at least two words, mostly not the bot's own words, stops TTS at once, cancels the stream, and keeps only what she heard in the history. "stop"/"wait" just quiets it.
- Echo: `AudioManager.MODE_IN_COMMUNICATION` + speakerphone during the call (platform echo cancelling), TTS on `USAGE_VOICE_COMMUNICATION`, plus the echo filter above (final results that match what the bot is saying are ignored).
- Streaming TTS: replies stream (`stream: true`, SSE) and are spoken sentence by sentence as each sentence completes (`DialogueLogic.Splitter`: abbreviations, decimals, list numbers, long runs chunked at 220 chars, `<think>` blocks, ACTION lines, markdown and links never spoken).
- Conversational: own call prompt (bot's name, job, personality, instructions; one to three short spoken sentences; may ask back; no actions/tools; never asks for passwords). Last 6 chat messages seed the call.
- Brain: follows the bot's Brain mode. Free/paid → OpenRouter streaming (paid only if allowed, same `refuseModel` rule); no key, offline, 429/5xx/400 or empty → Sev on the tablet (llama-server 127.0.0.1:8081, history fitted to ~3600 chars for its 2048 context, max_tokens 200). Tablet only → Sev. Sevz core → one answer, spoken sentence by sentence.
- Safety: a call never runs ACTION lines, sends, buys, deletes or uses tools. Speech that matches the password/PIN/code/card filter is not sent or saved. Call lines are saved in the bot's chat (user lines marked with a phone sign).
- Full-screen call view (avatar, name, status, "You:"/"<bot>:" text, Answered by, Mute / Hide / End call). It sits under the app lock (hidden while locked, also from TalkBack). Back hides it; the call goes on.

## Files
- New: `CallService.java`, `DialogueBrain.java`, `DialogueStream.java`, `DialogueLogic.java`, `tests/DialogueLogicTest.java`, `tests/DialogueStreamTest.java`.
- Changed: `AndroidManifest.xml` (RECORD_AUDIO, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MICROPHONE, CallService), `MainActivity.java` (phone button, call view, permission result, lock hides call view, About 0.7.2), `app/build.gradle` (0.7.2 / vc12), `build.yml` (new tests; org.json from Maven Central for the stream test).

## Tested
- Unit tests: DialogueLogicTest 39 checks, DialogueStreamTest 7 checks (plus all earlier suites in CI).
- Live, on a computer, against Sev's llama-server (`-c 2048`, qwen2.5 1.5B): a 25-turn history fitted to 7 turns, HTTP 200, first sentence ready in about 0.5–2.8 s and spoken sentence by sentence; a barge-in after the first sentence stopped reading the stream at once.
- Android build compiles (debug test copy).

## Untested
- No emulator run: this box has no hardware virtualisation any more, so microphone, recognizer loop, TTS, notification, foreground service and the call screen have not run on any device. The OpenRouter streaming path and the cloud → Sev fallback were not run live (no key used).
