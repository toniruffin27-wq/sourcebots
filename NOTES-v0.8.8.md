# SourceBots v0.8.8 (versionCode 28)

## Why
Kate asked SourceBots to stop the CI errors that hit Source Music (toniruffin27-wq/source-music) on 12 December 2026 from ever happening again.

## Root causes captured from the Source Music runs
- iOS run 49019179452 (commit e85e6f0): Policy.swift lines 52 and 68, "error: invalid escape sequence in literal". The AI wrote an escaped slash inside a Swift string (the closing script tag). Swift has no such escape.
- iOS runs 49019505228 (91e899a) and 49019909210 (81ccf42): unit and XCUITest failures: a 2 s demo tone ended mid-test and the app auto-advanced to the next track; a background re-search after a source switch raced the test's track pick; album card and lock screen did not expose their children to XCUITest.
- Android runs 49019909306 (81ccf42) and 49020991607 (52326c9): Robolectric tests failed with IllegalArgumentException at LocalDependencyResolver.java:50 (5 of 33 Compose UI tests). Offline Robolectric needed both the SDK 34 and SDK 35 android-all jars, but both were declared in one Gradle configuration, so Gradle conflict resolution kept only SDK 35 (run 49021557885 listed a single jar and the guard stopped with "Robolectric runtime jars missing").
- Earlier fix kept: ExoPlayer calls are marshalled to the main looper (744c3f6).

## What changed
- New BuildGuard.java (pure Java), run by BuildLogic.check on every file the AI writes, before Kate sees a diff and before any commit:
  - Swift, Kotlin and Java string escapes: stray punctuation escapes (like the escaped slash) are repaired automatically and listed in the summary; any other invalid escape is sent back to the AI with file, line and character.
  - Unbalanced brackets and unterminated strings in Swift, Kotlin, Java and Gradle files (a file that was already broken before is not blamed again).
  - Robolectric: sdk newer than the pinned version supports; offline mode with two jar versions in one Gradle configuration, with no jar for a configured sdk, or without robolectric.dependency.dir; Compose UI tests without isIncludeAndroidResources, ui-test-manifest or ui-test-junit4.
  - GitHub Actions YAML: tabs, duplicate keys, a plain value with a colon and a space, jobs without runs-on, actions without a version, missing on or jobs.
  - Malformed XML, placeholder imports, elision markers, duplicate type declarations, two Gradle plugins blocks, a plugin applied twice.
  - Warning (not a blocker) when ExoPlayer or MediaPlayer is used with background threads and no main looper.
- CodeAi.RULES now ends with BuildGuard.RULES (short build-safety rules the AI is told on every change).
- New knowledge note 02-Build-guardrails.md (root causes, clean Android and iOS workflow templates) loaded with the other notes.
- BuildLogic.check calls BuildGuard last; unchanged otherwise.
- New unit test BuildGuardTest (68 checks including the exact Source Music failures); build.yml compiles and runs it.

## Safety kept 100%
- BuildPolicy (minor-safety and explicit sexual content refusal), ClipMaker's adult filter and strict safe search kp=1 are untouched; BuildPolicyTest and FilterIntegrityTest still run in CI.
- No new vendor or model names anywhere.

## Tests
- BuildGuardTest new; all earlier tests unchanged and run in CI. On-device behaviour is UNTESTED.
