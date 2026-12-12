# SourceBots 0.8.5 (versionCode 25): app-builder fixes (UNTESTED on a device)

Fixes the three bugs found by the music-app test runs (freemusicdownloader, freemusicdownloader2) on v0.8.4.

## 1. Free-model fallback on HTTP 429 / 5xx
- New pure `ModelCycle` (+ `AiHttp`): the chosen free model is asked first; on HTTP 429 (or 402/408/5xx, so 502/503/504 too) the next free model from the live `FreeModels` list is tried (never the one that just failed, never a paid or blocked id, at most 4 models).
- Used by `Brain.cloud`, `Brain.complete` (Hands) and `CodeAi.chat` (both `pickFiles` and `edits`). The on-device Sev brain answers only when every candidate free model failed, or the network is down.
- A 200 with an empty answer also moves on to the next model.

## 2. Truncation
- `CodeAi` reads `finish_reason`. `length`/`max_tokens`, or an unterminated block, triggers up to 3 follow-up passes: the unfinished file is dropped and resent from its header, then the remaining files. Output cap raised to 24000 tokens (steps down to 16000, then 8000 if a model refuses the cap).
- `BuildLogic.parse` now **requires `=== END`** on every `=== NEWFILE:` block, and rejects a SEARCH/REPLACE block left open, with a clear `IllegalArgumentException` (no more half-written files).
- The edit prompt asks for a compact, complete first version.

## 3. Strict check of the AI's edits (`BuildLogic.check`)
- Existing files only via SEARCH/REPLACE that matches the file; a whole file under `=== FILE:` is rejected with the NEWFILE hint.
- With `android.useAndroidX` not enabled: no `androidx.*`, Material components, and nothing that turns AndroidX on. Always: no Kotlin files, `kotlin-android`, `org.jetbrains.kotlin`, `kapt`.
- Every component class in `AndroidManifest.xml` (Application, activity, service, receiver, provider) must exist (existing files + new files).
- `CodeAi.edits` runs the check, and on a rejection asks again (up to 3 tries, moving to a different free model) with the exact error text.

## Also
- `Actions.lines` also picks up an `ACTION: TYPE | ...` glued to the end of a sentence (needs a known type and a ' | ' field, so plain prose is left alone).
- Unchanged: minor-safety and adult-content filters, free models only (a paid model needs her own switch), no AI vendor names in app text, signing.
- New unit tests: `ModelCycleTest` (429/5xx cycling, continuation, retry feedback), more checks in `BuildLogicTest` and `ParserTest` (also run in CI now).
