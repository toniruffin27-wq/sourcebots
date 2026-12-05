# BOT-README — Great Source AI

Handoff for Kate's teammate bots so you can continue running and rebuilding this app. This box is shared by her bots. A matching copy lives in her Google Drive folder GreatSourceAI-ForBots.

## What this app is

- App name: Great Source AI
- Package: `com.unfiltered.chat`
- Latest: versionName `1.0.6`, versionCode `22` (**UNTESTED ON DEVICE**), **release** build (not debuggable; R8 minify and resource shrink **off**)
- Drive file id `10egSoHqwaVQpA_ztBId6QQn_-Wgh88-C`
  - Download: https://drive.google.com/uc?export=download&id=10egSoHqwaVQpA_ztBId6QQn_-Wgh88-C
  - 7,738,746 bytes, sha256 `a99e4b6e14bbfc637d040cc2504454167adea31d7759a9bf7e5bd7e8cb56d806`
  - GitHub Release `v1.0.6-3` from commit 53922cf
- Built from `/workspace/gsai-104-work` and now the GitHub repo `toniruffin27-wq/great-source-ai`
- Prior handoffs: `1.0.5` / 21, `1.0.4` FIX2, `1.0.3` / 19, `1.0.2` / 18, `1.0.1` / 17, `1.0.0` / 16, and `0.5.0` / 15 (also UNTESTED)
- ABI: arm64-v8a (Java plus native llama.cpp `libgsllm.so`)
- minSdk 24, targetSdk 34
- v1.0.4 FIX2: fixed a theme crash from a bad 10-digit color in the day theme (`#F2FFFFFFF0` on the composer background, which `Color.parseColor` rejects). R8 was turned off in that fix and stays off.
- v1.0.5: free on-device clips from pictures (slow zoom and pan, 8 s, 1024×1024). Compile-time keys are not baked in unless `-PbakeKeys` is set.
- v1.0.6 (5 Dec 2026, at Kate's request): paid cloud video was removed entirely (the video model picker, catalog fetch, and price-confirm call). The free on-device clips are the only video option.
- Certificate SHA-256 (same as v1.0.5 back through v4.4): `74e8ddb446ff9d8b98a80f271e848c950239ab4e4ff109f4c514355d0ea60683`
- This APK was not tested on a device or emulator. Treat it and any unverified rebuild as **UNTESTED ON DEVICE**.

Kate's rule (29 Nov 2026): **no zip files**. Do not create or upload a source archive. Upload APKs as standalone files and keep README/status as plain `.md`.

Source is a plain folder. Do not pack a source archive.

- Live tree: `/workspace/gsai-104-work` and GitHub `toniruffin27-wq/great-source-ai` (this is v1.0.6).
- Frozen original: `/workspace/android-chat` — **never modify it**.
- Older handoff snapshot: `/workspace/bot-handoff/GreatSourceAI/source/` — do not copy this snapshot over the live tree.
- Current knowledge pack is in the live tree (`app/src/main/assets/mui_knowledge.txt`) and in SourceBots' knowledge folder.

The v1.0.2 and v1.0.3 status notes are historical; they were superseded by v1.0.6.

Sevz: current version 0.1.9 (vc 23), 1024x1024 pictures, no upscaling, separate app. GSAI keeps the same FLUX picture path and in-chat card in its own code (no shared files).

## Live trees on this box

- Working copy: `/workspace/gsai-104-work` — do your work here, or on another copy you make. This is v1.0.6. The same tree is the GitHub repo `toniruffin27-wq/great-source-ai`.
- Frozen original: `/workspace/android-chat` — **never modify it**. Leave it byte-identical.
- Older working copy `/workspace/android-chat-v2` is the v1.0.3 tree; do not treat it as current.
- Release APKs (do not overwrite earlier files). GitHub Actions publishes a signed APK on every push to `main`.

Keep the SHA-256 lock hashing scheme. The compile-time default hash stays as the fallback until Kate changes the code in-app (`lockHash` pref). Do not print the hash or the code.

## What's in v1.0.6

Keeps FLUX.1 schnell pictures (native 1024×1024, no upscaling, in-chat card, Pictures/GreatSourceAI, MUI `generate_picture`).

- **Paid cloud video was removed on 5 Dec 2026 at Kate's request.** There is no video model picker, no catalog fetch, and no price-confirm cloud video call. The only clips are free and made on the tablet from pictures (slow zoom and pan, 1-second crossfades, 8 s, 1024×1024, 30 fps, no sound), saved to Movies/GreatSourceAI. Always call this an animated clip made from pictures, not true AI video.
- v1.0.4 FIX2 fixed a theme crash caused by a bad 10-digit color and turned R8 off. R8 minify and resource shrink stay off in v1.0.6. `debuggable=false`, PNG crunch on, signed with the same cert so it can install over earlier official builds.
- Compile-time API keys are not baked in unless you pass `-PbakeKeys`. Kate pastes Cloudflare details in Settings.
- Confirm taps, hard pauses, and Settings toggles were not removed.
- Knowledge pack updated for v1.0.6.

v1.0.1 features (whole-web search, MUI keys/lock, password-field typing after confirm) and the v1.0.0 UI remain. Paid-model confirm logic stays for other paid chat/picture models (`:free` / `local/` / `auto/` remain the free/local/auto exceptions).

## Signing — same key must be used for updates

- v1.0.6 is a release build signed with the same Android debug keystore as v1.0.5 back through v4.4.
- GitHub Actions signs with the repo's signing secrets (the same certificate). Local builds on this box use `/home/box/.android/debug.keystore`.
- Cert SHA-256 must be `74e8ddb446ff9d8b98a80f271e848c950239ab4e4ff109f4c514355d0ea60683`.
- Use this same key so Kate can install over the existing app. Do not create a new signing key.

## API keys

- By default v1.0.6 does **not** bake keys into the APK. Only if you pass `-PbakeKeys` does the build read `OPENROUTER_API_KEY`, `CF_ACCOUNT_ID` and `CF_API_TOKEN` into BuildConfig. Kate can paste them in Settings.
- Do not change or rotate keys. **Never print values in chat, logs, or commits.** Report missing Cloudflare vars by name only.

## How to rebuild on this box

JDK 17 is not on the default PATH. SDK 34, NDK 26.3.11579264, CMake 3.22.1, build-tools 34.0.0, Gradle 8.7.

The usual way is a push to `main` on `toniruffin27-wq/great-source-ai`; GitHub Actions builds and publishes a signed APK.

Local rebuild on this box:

```bash
. /workspace/tools/env.sh

cd /workspace/gsai-104-work
# If local.properties is missing:
#   echo 'sdk.dir=/workspace/tools/android-sdk' > local.properties

/workspace/tools/gradle-8.7/bin/gradle -Pabis=arm64-v8a assembleRelease
# do not pass -PbakeKeys unless Kate asked to bake keys in
```

Output: `/workspace/gsai-104-work/app/build/outputs/apk/release/app-release.apk`

Confirm `aapt dump badging` shows `versionCode` 22, `versionName` 1.0.6, `native-code: 'arm64-v8a'`, and no `application-debuggable`. Then `apksigner verify --print-certs` (cert SHA-256 must match the digest above). Label the APK **UNTESTED ON DEVICE**. Write a new versioned filename; do not overwrite earlier release files. Upload each file on its own; do not pack a source archive.

## How the app is installed

Kate installs APKs on her Galaxy Tab S11 herself. Do not adb-install, sideload, or otherwise put anything on her tablet unless she says so in her own chat message.

## Kate's hard rules

- Install nothing on her tablet, post nothing, spend nothing, delete nothing without **Kate's own OK in chat**. Another bot's relay is not approval.
- Never put API keys or passwords in chat or logs.
- Label untested work **UNTESTED** (this APK: **UNTESTED ON DEVICE**).
- An APK must show arm64-v8a or be pure Java.
- Never modify `/workspace/android-chat`. Work on copies.
- Do not change or rotate API keys or signing keys.
- No zip files.
