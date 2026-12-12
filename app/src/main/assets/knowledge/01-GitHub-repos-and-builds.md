# GitHub repos and cloud builds (SourceBots v0.6)

SourceBots changes, builds and updates Kate's apps through private GitHub repos. No secret is stored in any repo: signing keys and passwords live only as encrypted GitHub Actions secrets.

## Repos (owner `toniruffin27-wq`, all private)
| App | Repo | Package | Signer cert SHA-256 | Native code |
|---|---|---|---|---|
| Great Source AI | great-source-ai | com.unfiltered.chat | 74e8ddb446ff9d8b98a80f271e848c950239ab4e4ff109f4c514355d0ea60683 | arm64-v8a (llama.cpp, NDK 26.3.11579264, CMake 3.22.1) |
| Sevz | sevz | com.sourceai.sevz | 74e8ddb446ff9d8b98a80f271e848c950239ab4e4ff109f4c514355d0ea60683 | arm64-v8a |
| SourceBots | sourcebots | com.sourcebots.app | f449f737e0f64ec420e78c5b722640538e6855b3f8656b5958669f987cefcc18 | none (pure Java) |
| New apps | (one repo each, from sourcebots-app-template) | com.sourcebots.gen.<name> | its own key, made on its first build | none |

## Builds
- Workflow `.github/workflows/build.yml`: runs on every push to `main` and on demand (workflow_dispatch).
- Builds `assembleRelease` + `bundleRelease`, signs with the repo secrets `SIGNING_KEYSTORE_B64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_PASSWORD`, `SIGNING_KEY_ALIAS`.
- Publishes a GitHub Release tagged `v<versionName>-<run number>` with the APK and AAB, plus a 30-day build artifact.
- Typical time: SourceBots ~1-2 min, Sevz/GSAI ~4-6 min (native engine).
- Free GitHub plan: 2,000 Actions minutes a month for private repos. Linux minutes count 1:1.

## Change an app (in SourceBots: More > Change or create apps)
1. Kate picks the app and describes the change in plain words.
2. The code AI (her own OpenRouter key and a model she picks; blocked vendors and auto-routers refused) sees the file list, picks up to 30 files (the Gradle files and the manifest always come along), reads them via the GitHub API and answers with SEARCH/REPLACE edits.
3. SourceBots refuses edits to signing files, keystores and the Gradle wrapper scripts, and anything that looks like a key. Since v0.8.7 Kotlin, Jetpack Compose, AndroidX, Swift/iOS folders and `.github/` workflows are allowed; requests are refused only for sexual content involving minors or explicit sexual content.
4. Kate sees a summary and the exact diff and taps Confirm & build.
5. SourceBots bumps versionCode/versionName in `app/build.gradle`, commits to `main` (one commit, message starts `SourceBots change:`), and follows the Actions run step by step.
6. When it's green it downloads the release APK, checks the package, the signer and that it isn't a downgrade, then offers Install (Android's installer asks again).
- Revert last change: only when the newest commit is a SourceBots change. Files go back to before; the version still goes up so Android accepts it.
- SourceBots never rewrites or loads its own code while running. Its own changes arrive as a new APK Kate installs.

## Create a new app
SourceBots makes `toniruffin27-wq/<name>` from `sourcebots-app-template`, saves Kate's token once as the repo secret `SETUP_TOKEN`, and the AI writes the first version. The first build makes a new release key, stores it as the repo's signing secrets and deletes `SETUP_TOKEN`. SourceBots pins the signer of that first build and refuses later APKs signed differently.

## Play Store (optional)
Workflow `play.yml` (on demand only, from the Send to Play Store button after Kate confirms) builds an AAB and uploads it to Play Console internal testing, only when the repo secret `PLAY_SERVICE_ACCOUNT_JSON` exists. Kate does the account, the $25 fee, the first manual upload and the service account herself (guide in Settings > GitHub & Play Store). Play won't accept debug-key builds: GSAI and Sevz need a separate upload key in `PLAY_UPLOAD_*` secrets.

## Token Kate makes (fine-grained, resource owner toniruffin27-wq)
Repository access: All repositories. Permissions: Contents RW, Actions RW, Workflows RW, Secrets RW, Administration RW (new apps only), Metadata R.

## Brains (v0.6)
Settings > Brain (global) and Edit bot > Brain (per bot): Free online (OpenRouter models ending in :free) with the tablet as backup (default) / Tablet only (Sev llama-server, http://127.0.0.1:8081, start with `sh ~/sev/sev-start`) / Paid models allowed (off by default, confirm that it costs money) / Sevz core bridge. Rate limits, no credit, server errors or no internet fall back to the tablet automatically. SourceBots shows which brain answered.

## Bot tools (v0.6)
Every bot can propose cards: APP_CHANGE, APP_CREATE, APP_BUILD, APP_INSTALL, APP_REVERT, PLAY_UPLOAD, TERMUX, DRIVE, GMAIL, CLIP, KNOWLEDGE, HANDS. Each opens its SourceBots screen; anything that changes code, builds, installs, uploads, runs or uses the tablet waits for the owner's confirm there. Bots never manage or contact Max or any outside assistant.

## SourceBots Hands (v0.6)
Accessibility service the owner turns on in Android Settings > Accessibility. Per task: owner approves, a STOP button stays on screen, only apps she allowed, never Settings/installers/permission screens, never types into password fields or card-like numbers. Loop: screen text in, one step out (TAP/TYPE/SCROLL/BACK/HOME/OPEN/WAIT/DONE/ASK), max 30 steps, every step in the Activity log.
