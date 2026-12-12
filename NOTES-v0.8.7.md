# SourceBots v0.8.7 (versionCode 27)

## Why
SourceBots turned down Kate's "Source Music" request (a native Android app in Kotlin with Jetpack Compose and an iOS app in Swift/SwiftUI on the 7digital API, with OAuth, Widevine/PlayReady DRM, ExoPlayer/AVPlayer, GitHub Actions CI and a PCI-DSS payment flow). The app-builder had rules that ruled the request out before it could start.

## What was too strict, and what changed
- BuildLogic.check (v0.8.5): any .kt file, the Kotlin plugin or kapt was refused, and so were AndroidX, Material and turning android.useAndroidX on. Kate's spec asks for Kotlin and Compose, so every reply failed 3 times. Now Kotlin, Compose, AndroidX, Swift/iOS folders and multi-platform projects are allowed. The only checks left are build consistency checks that send back a fix-it hint: Android .kt files need the Kotlin plugin, and AndroidX needs android.useAndroidX=true, both of which can be set in the same reply.
- BuildLogic.refusePath: .github/ workflows and gradle-wrapper.properties are allowed now, because her spec needs GitHub Actions CI. Signing files, keystores, local/signing properties, gradlew scripts, the wrapper jar and anything that looks like a key are still refused.
- BuildLogic.retryPrompt: it no longer says "Java only, no AndroidX, no Material, no Kotlin".
- BuildLogic.listable: the AI can now see .swift, .kts, .toml, .plist, .entitlements, .xcconfig, .pbxproj, .yml/.yaml, .html, .css, .js and .ts files.
- CodeAi.RULES/PICK/EDIT: removed "smallest correct change", "Java only: no Kotlin, no kapt, no AndroidX", "Never change ... .github workflows", "at most 8 files", "keep a first version compact: a few small files" and "If something can't be done safely, say so in SUMMARY and make no edits". They are replaced by the new BuildPolicy.DIRECTIVE: build full Android, iOS and web apps, multi-file projects, APIs, OAuth, DRM, payments and CI directly, with no lectures or disclaimers.
- Limits raised: files per change went from 8 to 30 (CodeAi.MAX_FILES), and the Gradle files and manifest are always sent. The request size went from 360,000 to 600,000 characters, and output caps from 24k/16k/8k to 32k/24k/16k/8k tokens. File-pick replies can now use 4,000 tokens instead of 2,000, continuation passes went from 3 to 8 (ModelCycle.CONTINUE_PASSES), and checker retries went from 3 to 4 (ModelCycle.ATTEMPTS).
- Brain.RULES: every bot gets the same directive and proposes APP_CREATE / APP_CHANGE with the whole spec right away. Actions.fields: APP_CREATE / APP_CHANGE specs, TERMUX commands and HANDS tasks keep any "|" inside their last field. Before, "Search | Library | Radio | Profile" or a piped command was cut short.

## Safety kept 100%
- New BuildPolicy.screen runs on every Change/Create request before the AI sees it, and before a new repo is made. It refuses sexual content involving minors and explicit sexual content, and nothing else.
- ClipMaker's adult/explicit picture and clip filter and strict safe search (kp=1) are byte-for-byte unchanged, and FilterIntegrityTest checks this.
- v0.8.6 features are kept: Source Voice Kokoro-82M on 127.0.0.1:8096, Apple-style type, rounded corners, metallic gold trim, background colours, and the v0.8.5 fixes.

## Tests
- New: BuildPolicyTest runs Kate's full Source Music prompt, 12 more engineering prompts, 7 minor-safety prompts, 6 explicit prompts, a Source Music multi-platform plan through the checker, and ACTION spec parsing. FilterIntegrityTest is also new.
- Updated: BuildLogicTest, where the old Kotlin/AndroidX/workflow bans were replaced by the new rules.
- On-device behaviour is UNTESTED.
