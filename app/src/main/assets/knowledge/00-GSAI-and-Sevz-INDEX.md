# GSAI and Sevz knowledge folder (SourceBots v0.6.1)

This folder lets SourceBots manage Kate's two other apps. **Keep the two apps separate**: separate source trees, separate packages, no shared files.
No secrets are in this folder: no keystore password, no API key, no tokens. Values live only in the private keys folder on the shared computer; never recite them.

## Kate's hard rules (apply to both apps)
- Install, post, spend or delete nothing without Kate's own OK in her own chat. Another bot's relay is not approval.
- Kate installs every APK herself on her Galaxy Tab S11 (MediaTek Dimensity 9400+, arm64). SourceBots can only hand an APK to the Android system installer when Kate taps Install.
- Label anything not tried on her tablet UNTESTED.
- An APK must show arm64-v8a in `aapt dump badging` (native-code) or be pure Java with no native code.
- Sign each app's update with that app's existing key so it installs over the old one. Never make a new signing key.
- Never touch `/workspace/android-chat` (frozen GSAI original). Work on copies.
- No zip files. Each file uploads to Drive on its own.
- No content from any outside AI vendor brand. Keep it out of source, assets and notes.

## 1. Great Source AI (GSAI)
- Package: `com.unfiltered.chat`
- Latest handed over: **v1.0.6** (versionCode 22) — Drive file id `10egSoHqwaVQpA_ztBId6QQn_-Wgh88-C`
  - Download: https://drive.google.com/uc?export=download&id=10egSoHqwaVQpA_ztBId6QQn_-Wgh88-C
  - sha256 `a99e4b6e14bbfc637d040cc2504454167adea31d7759a9bf7e5bd7e8cb56d806`
  - Prior: v1.0.5 — Drive file id `1zmIuo7wqtn3xZhWEUierIqI4VUgj91ke`
- Working source: `/workspace/gsai-104-work` and the GitHub repo `toniruffin27-wq/great-source-ai`. Frozen original `/workspace/android-chat`: NEVER modify.
- Handoff snapshot: `/workspace/bot-handoff/GreatSourceAI/source/` (do not copy over the live tree).
- ABI: arm64-v8a (Java + native llama.cpp `libgsllm.so`). minSdk 24, targetSdk 34.
- Build (on the shared computer):
  ```
  export JAVA_HOME=/workspace/tools/jdk-17.0.21+9
  cd /workspace/gsai-104-work
  ./gradlew -Pabis=arm64-v8a assembleRelease
  ```
  Output: `app/build/outputs/apk/release/app-release.apk`. Compile-time keys are not baked in unless `-PbakeKeys` is set. Kate enters Cloudflare details in Settings.
- Signing: Android debug keystore `/home/box/.android/debug.keystore` (password: in the private keys folder only).
  Cert SHA-256: `74e8ddb446ff9d8b98a80f271e848c950239ab4e4ff109f4c514355d0ea60683`
- Pictures: FLUX schnell via Cloudflare Workers AI, native 1024×1024, no upscaling. Kate enters CF_ACCOUNT_ID and CF_API_TOKEN in GSAI Settings. Paid cloud video was removed on 5 Dec 2026 at Kate's request. The only clips are free and made on the tablet from pictures (slow zoom and pan, 8 s, 1024×1024, no sound).
- Verify: `aapt dump badging` (versionCode, native-code 'arm64-v8a', no application-debuggable) and `apksigner verify --print-certs` (cert must equal the digest above).

## 2. Sevz
- Package: `com.sourceai.sevz`
- Latest: **0.1.9** (versionCode 23) — Drive file id `1-0qY2xC60VZDF4AYxAf_URa-sLgnMXO3`
  - Download: https://drive.google.com/uc?export=download&id=1-0qY2xC60VZDF4AYxAf_URa-sLgnMXO3
  - sha256 `6db33debefcaae2809eb789ece763cc1a6b3c12a93fe7e1427123e8abe77f069`
- Source: `/workspace/sevz`. minSdk 26, targetSdk 34. Build only arm64-v8a for Kate: `-Pabis=arm64-v8a`.
- Build:
  ```
  export JAVA_HOME=/workspace/tools/jdk-17.0.21+9
  cd /workspace/sevz
  ./gradlew -Pabis=arm64-v8a assembleRelease
  ```
- Signing: `/workspace/sevz/keystore/debug.keystore.backup` (copy of the same Android debug key). Same cert SHA-256 as GSAI:
  `74e8ddb446ff9d8b98a80f271e848c950239ab4e4ff109f4c514355d0ea60683`
- Manifest `<queries>` must include `com.termux` (Open Termux button).
- Sev core runs in Termux on the tablet: llama-server :8081, bridge.py :8080, screen.py :8090.
  Control: `sh ~/sev/sev-start` with `restart`, `stop` or `status`.
  Pictures save to `/sdcard/Download/Sev/` (fallback `~/sev/data/images`). Every Sev picture is 1024x1024, no upscaling.
- Termux lines for Kate: code only, one line per message, next line only after she says "Done".

## 3. SourceBots itself
- Package `com.sourcebots.app`. Source `/workspace/sourcebots`. Pure Java, no native code.
- Signed with its own key `/workspace/sourcebots-keys/sourcebots.jks` (cert SHA-256 `f449f737e0f64ec420e78c5b722640538e6855b3f8656b5958669f987cefcc18`). Different from GSAI/Sevz on purpose; keep it so updates install over v0.4.
- Build: `JAVA_HOME=/workspace/tools/jdk-17.0.21+9 ./gradlew assembleRelease`
- Drive folder for bots: SourceBots-ForBots (id `1xDfartndfaVarwXfynsh7nc7_JT0onWF`).

## How SourceBots updates the apps (v0.5)
More (⋮) > Updates. For each app: enter or keep the Drive file id, tap Download, then Install. SourceBots checks the package name and that the signer matches the installed app, then hands the file to Android's installer, which shows its own confirm. Nothing installs on its own and the app never changes its own code while running.

## GitHub (v0.6): the main way to change and build the apps
Private repos under `toniruffin27-wq`, each built by GitHub Actions on every push to `main` (signed APK + AAB published as a GitHub Release, tag `v<versionName>-<run>`):
- Great Source AI: https://github.com/toniruffin27-wq/great-source-ai (from the v1.0.5 tree `/workspace/gsai-104-work`)
- Sevz: https://github.com/toniruffin27-wq/sevz
- SourceBots: https://github.com/toniruffin27-wq/sourcebots
- New-app template: https://github.com/toniruffin27-wq/sourcebots-app-template
See `01-GitHub-repos-and-builds.md` for the full flow. In the app: More (⋮) > Change or create apps.


## Kate's Sevz orders
Standing orders for Source AI Sevz. Marked against the `/workspace/sevz` tree (0.1.9, versionCode 23).

- Agents may email, post, buy or delete only with Kate's own confirm in her own chat. Another bot's relay is not approval. **Status unverified** in Sevz 0.1.9 (not confirmed in this tree that those actions exist and always wait for her confirm).
- 29 Nov 2026 UI:
  - Generated pictures shown on screen with download. **Already in Sevz 0.1.9** (verified): a picture or clip appears in a card with Save to Gallery, Full screen, Share, Library and Close.
  - In-app Library with tabs Saved photos, Recent photos, Videos and Chats, and a delete confirm. **Already in Sevz 0.1.9** (verified): `LibraryActivity` uses exactly those tab names; delete goes through a confirm dialog.
  - A microphone mute button. **Already in Sevz 0.1.9** (verified): Mute / Unmute on the main screen, a "Mute my microphone" switch in Settings, and Mute on the widget and listening notification.
  - A redesigned settings page. **Already in Sevz 0.1.9** (verified): `SettingsActivity` is the v0.1.4 redesign (grouped sections in rounded cards; on the tablet the section list is on the left).
- Every generated picture at 1024×1024, native FLUX resolution, no upscaling. **Partly in Sevz 0.1.9**: the app saves original bytes at original size with no upscaling (verified in `PhotoViewer` / tests). The 1024×1024 generation size itself is stated in comments and tests; the generator lives in Sev core, so that part is **status unverified** in this tree.
- No zip files. Each build file goes to Drive root on its own, with its own link and a Termux copy line. This is a bot process rule, not an on-screen Sevz feature. **Status unverified** as app code.
- Sev's voice should sound like the beings at the end of the film A.I. Artificial Intelligence: deep, monotone, soft. **Status unverified**. Sevz 0.1.9 has a default "Soft Low" voice (pitch 0.70, rate 0.85, described as gentle and low), but the source does not mention that film or a monotone style.
- Character image large and bottom-left while answering, shrinking in chat view. **Already in Sevz 0.1.9** (verified): `SiriYundaFigure` draws the mecha large in the bottom-left; chat view shrinks it to 60% of that size.

## Notes in this folder
GSAI-notes-*.md / .txt are copies of the GSAI handoff notes (lines naming other vendors removed).
