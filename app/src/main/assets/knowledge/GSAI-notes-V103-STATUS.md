# HISTORICAL — superseded by Great Source AI v1.0.6 (versionCode 22)

This note describes v1.0.3 only. Do not treat it as current. The paid OpenRouter video path described below was off by default at the time. It was removed on 5 Dec 2026 at Kate's request. Kate chose free clips: on-device slow zoom and pan (Ken Burns) from pictures, which arrived in v1.0.5 and is the only video option from v1.0.6.

# Great Source AI v1.0.3 — UNTESTED ON DEVICE

Built 29 Nov 2026, about 4:20 PM America/New_York, from `/workspace/android-chat-v2`.

- Package `com.unfiltered.chat`, versionName `1.0.3`, versionCode `19`
- ABI arm64-v8a only (`libgsllm.so` present). minSdk 24, targetSdk 34.
- **Release** build: `debuggable=false` (no `application-debuggable` in aapt), R8 minify **on**, resource shrink **on**, PNG crunch **on**.
- APK: `GreatSourceAI-v1.0.3-UNTESTED-ON-DEVICE.apk` — 7,699,470 bytes
- sha256 `12573874ef003d397a3aabe24d137e1f4703123be943f83623712d3a131ce001`
- Signed with the same debug keystore as v1.0.2 / v1.0.1 / v1.0.0 / v0.5.0. apksigner v2 Verifies.
- Certificate SHA-256: `74e8ddb446ff9d8b98a80f271e848c950239ab4e4ff109f4c514355d0ea60683`
- Frozen `/workspace/android-chat` rechecked against `original-manifest.sha256`: 2702 ok, 0 mismatch, 0 missing.

This APK was not tested on a device or emulator. Treat it as **UNTESTED ON DEVICE**. Do not install it on Kate's tablet unless she says so in her own chat message.

No source zip was created or uploaded for v1.0.3 (Kate: no zip files).

## What changed (keeps v1.0.2 FLUX pictures)

- Retired the leftover direct-vendor chat option (picker row, Settings section, key pref, call path, allowlist host, paid-model special-case names). Saved chat prefs that still pointed at it fall back to `nvidia/nemotron-3-ultra-550b-a55b:free`.
- Persona: Jarvis spirit, now worded "candid and direct".
- Video generation is opt-in with an empty default model. OpenRouter `GET https://openrouter.ai/api/v1/videos/models` on 29 Nov 2026 returned 30 models, none free. Each clip still shows the price and asks first. Documented examples if Kate later opts in: `tbc/mischief-1` $0.005/s (480p) / $0.01/s (720p); `heygen/heygen-video-1` $0.02/s at 480p in the API (collection page: from $0.01/s); `google/veo-3.1-lite` $0.03/s at 720p without audio.
- Paid-model confirm remains for other paid models.
- Knowledge pack and handoff README updated. Confirm taps, hard pauses, and Settings toggles were left in place.

## Build status

- `debuggable=false`
- minify / R8: **on** (succeeded with conservative keep rules for the app package, AccessibilityService, foreground service, receivers, provider, widgets, and JNI/llama native methods)
- shrinkResources: **on**
- crunchPngs: **on**

## Speed changes (safe only)

1. Release / not debuggable, so the runtime skips debug hooks.
2. R8 minify + resource shrink + PNG crunch (APK 7,699,470 bytes vs 7,806,543 for the v1.0.2 debug APK).
3. Knowledge pack is warmed on a background thread at startup (already cached after first read).
4. Explicit `http.keepAlive=true` and `http.maxConnections=8` (connections were already left open for the platform pool; keep-alive header already set; connect timeout already 20s).
5. Sun/moon sky animation throttled from ~30 fps (33 ms) to ~20 fps (50 ms). Motion still stops when the window is hidden, “Moving background” is off, or Android “Remove animations” is on.
6. Reuse sun/moon gradient shaders and the moon clip path instead of allocating them every frame.
7. Cache the OpenRouter `/videos/models` catalog for 10 minutes when estimating a clip price (the confirm dialog still always appears; this does not skip a pause or spend).

Already present and left as-is: fonts cached once per process; TTS binds after the first frame; `loadTabs` does not fully parse every chat at start; TLS warmup / usage fetch already off the main thread; HTTP read timeouts stay long for video and FLUX.

## Left alone for safety

- MUI ask-before-paid-model pause (`:free` / `local/` / `auto/` remain the exceptions).
- Confirm taps for keys, lock, password/PIN/card typing, delete, share, spend, privacy, FLUX pictures, and video price.
- Settings toggles (MUI control, manage keys, web tools, Private mode, moving background, etc.).
- Lock screen, FLAG_SECURE, and NetPolicy allowlist checks.
- Did not move lock display or loading the active chat off the main thread (would race the lock).
- Did not shorten network timeouts for long video/FLUX jobs.
- Did not edit vendored llama.cpp or the launcher PNG just to dodge identifier or compressed-byte false positives (see grep notes in the delivery report).

## Grep


Hits that could not be removed, with reason:

- Some work-tree PNGs (test-shots and `app/src/main/res/mipmap-xxhdpi/ic_launcher.png`) match in compressed bytes only, not as UI text. The packed release APK's images did not match. The launcher art was left unchanged.
