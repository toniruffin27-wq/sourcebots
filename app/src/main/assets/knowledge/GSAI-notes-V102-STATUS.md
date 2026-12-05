# HISTORICAL — superseded by Great Source AI v1.0.6 (versionCode 22)

This note describes v1.0.2 only. Do not treat it as current. Paid cloud video was removed on 5 Dec 2026 at Kate's request. Kate chose free clips: on-device slow zoom and pan (Ken Burns) from pictures, which arrived in v1.0.5 and is the only video option from v1.0.6.

# Great Source AI v1.0.2 — UNTESTED ON DEVICE

Built 29 Nov 2026, about 4:09 PM America/New_York, from `/workspace/android-chat-v2`.

- Package `com.unfiltered.chat`, versionName `1.0.2`, versionCode `18`
- ABI arm64-v8a only (`libgsllm.so` present). minSdk 24, targetSdk 34.
- APK: `GreatSourceAI-v1.0.2-UNTESTED-ON-DEVICE.apk` — 7,806,543 bytes
- sha256 `2c948f41d231d2b5c9d432b02316ca1a65e6d63123cda75ffb4c90e5139be4f3`
- Signed with the same debug keystore as v1.0.1 / v1.0.0 / v0.5.0. apksigner v2 Verifies.
- Certificate SHA-256: `74e8ddb446ff9d8b98a80f271e848c950239ab4e4ff109f4c514355d0ea60683`
- Frozen `/workspace/android-chat` rechecked against `original-manifest.sha256`: 2702 ok, 0 mismatch, 0 missing.

This APK was not tested on a device or emulator. Treat it as **UNTESTED ON DEVICE**. Do not install it on Kate's tablet unless she says so in her own chat message.

No source zip was created or uploaded for v1.0.2 (Kate: no zip files).

What's new in v1.0.2 (inspected in the packed APK's classes.dex / classes2.dex and assets/mui_knowledge.txt, not only source):

- FLUX.1 schnell picture generation in Java (`@cf/black-forest-labs/flux-1-schnell` at `https://api.cloudflare.com/client/v4`). Payload is `{prompt, steps}` only. Native 1024×1024, no upscaling. Saved to `Pictures/GreatSourceAI`.
- When a picture is made, a card pops up with the Sevz 0.1.6 plasma look (glow, borders, background, picture inside), re-implemented in GSAI's own code. Options: Full screen, Share, Save/download at original 1024, Delete (confirm). In-app Picture library. `bg_plasma_card` is in the APK.
- MUI actions `generate_picture` / `draw_picture` and `open_library`. Needs env/prefs `CF_ACCOUNT_ID` and `CF_API_TOKEN` (names only; neither was set in this box build, BuildConfig preset lengths 0).
- Cloudflare Workers AI free tier is what Sev's client uses; Sev notes it resets daily at 00:00 UTC. Not claimed as always-free forever. Existing OpenRouter image/video paths are unchanged. No new video generation.

v1.0.1 features remain (whole-web search, MUI keys/lock, password-field typing after confirm).

Kate still turns on Accessibility, notifications, and Install unknown apps herself if she wants those parts. She also needs to enter Cloudflare credentials in Settings (or have the env vars present at build time) before FLUX pictures will run.
