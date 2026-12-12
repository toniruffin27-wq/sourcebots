# Build guardrails: why generated Android + iOS projects used to fail CI, and the clean setups (SourceBots v0.8.8)

SourceBots checks every file the code AI writes (BuildGuard, run inside BuildLogic.check) before Kate sees a diff or anything is committed. These are the failures it prevents, taken from the real Source Music CI runs on 12 December 2026.

## 1. Swift: "invalid escape sequence in literal" (Policy.swift)
- Cause: the AI wrote the closing script tag with an escaped slash (backslash then slash) inside a Swift string. Swift allows only these escapes: backslash-0, double backslash, backslash-t, backslash-n, backslash-r, backslash-quote, backslash-apostrophe, backslash-u-brace-hex-brace, and backslash-open-parenthesis for interpolation. Kotlin allows t b n r ' " double-backslash, backslash-dollar and backslash-uXXXX. Java also allows f, s and octal.
- Fix: write a plain slash. A regex backslash in a normal string is written as two backslashes (or use a raw string #"..."# in Swift, triple quotes in Kotlin).
- SourceBots repairs a stray escape of plain punctuation (slash, hash, at, percent, ampersand, bang, comma, semicolon, colon, tilde, angle brackets, equals; dollar in Swift and Java) automatically and tells Kate which line it fixed. Any other invalid escape (for example a regex digit class) is sent back to the AI with the file, line and character.

## 2. Android: Robolectric unit tests failing with IllegalArgumentException at LocalDependencyResolver.java:50
- Cause: Robolectric ran in offline mode (robolectric.offline=true) with sdk=34 in robolectric.properties, but the jar for SDK 34 was not in the dependency folder. Two versions of the same artifact (android-all-instrumented 14-robolectric... and 15-robolectric...) had been put in ONE Gradle configuration, so Gradle conflict resolution kept only the newest (SDK 35) and silently dropped SDK 34. Five Compose UI tests failed, and the later "jars missing" guard showed only one jar.
- Fix: one Gradle configuration per jar (robolectricSdk34, robolectricSdk35), copy both into build/robolectric-jars, set robolectric.dependency.dir to that folder, and list the folder during the build. Simplest: one sdk and online mode (no robolectric.offline at all).
- Other rules BuildGuard enforces: sdk in robolectric.properties or @Config must not be newer than the pinned Robolectric supports (4.14 supports 35, 4.11 to 4.13 support 34, 4.9 and 4.10 support 33); Compose UI tests under Robolectric need testOptions.unitTests.isIncludeAndroidResources = true, androidx.compose.ui:ui-test-junit4 and debugImplementation androidx.compose.ui:ui-test-manifest.

## 3. Media players and threads
- ExoPlayer, MediaPlayer and MediaSession must be created and used on the main looper: Dispatchers.Main, runOnUiThread, Handler(Looper.getMainLooper()), or ExoPlayer.Builder(context).setLooper(Looper.getMainLooper()). Never from Dispatchers.IO, a Thread or an Executor. BuildGuard warns when a file uses a media player with background threads and never mentions the main looper.
- In Robolectric tests call the player from the test thread (it is the main looper) and use shadowOf(Looper.getMainLooper()).idle().

## 4. iOS (XCUITest and unit tests) failures seen in Source Music
- A 2-second demo tone ended in the middle of a test and the app auto-advanced to the next track, so the source and title assertions failed. Use a demo clip of 45 seconds or more, or a stub player, in test builds.
- After a source switch the app re-ran a background search, which raced the test's own track pick. Pick tracks explicitly in tests (tap the exact result), and never assert on state a background request may still change.
- Custom containers (album card, lock screen) hid their children from the accessibility tree. Add .accessibilityElement(children: .contain) and an .accessibilityIdentifier(...) so XCUITest can find the buttons and labels inside.
- Choose a simulator that exists on the runner: xcrun simctl list devices available -j, then pass -destination "id=<udid>".

## 5. Clean GitHub Actions templates
Spaces only, name/on/jobs at the top, every job has runs-on and steps, actions pinned with @v4, scripts in run: | blocks, any plain value containing a colon and a space wrapped in quotes, no duplicate keys.

Android:
~~~
name: Android
on:
  push:
    branches: [main]
  pull_request:
  workflow_dispatch:
jobs:
  build-and-test:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: "17"
      - uses: gradle/actions/setup-gradle@v4
      - name: Unit tests and APKs
        run: ./gradlew --no-daemon --stacktrace testDebugUnitTest assembleDebug assembleRelease
      - uses: actions/upload-artifact@v4
        if: always()
        with:
          name: android-test-results
          path: app/build/test-results/testDebugUnitTest/
~~~

iOS:
~~~
name: iOS
on:
  push:
    branches: [main]
  workflow_dispatch:
jobs:
  build-and-test:
    runs-on: macos-15
    steps:
      - uses: actions/checkout@v4
      - name: Pick simulator
        id: sim
        run: |
          UDID=$(xcrun simctl list devices available -j | python3 -c "import json,sys; d=json.load(sys.stdin)['devices']; c=[x for k,v in d.items() if 'iOS' in k for x in v if x['name'].startswith('iPhone')]; print(sorted(c,key=lambda x:x['name'])[-1]['udid'])")
          echo "udid=$UDID" >> "$GITHUB_OUTPUT"
      - name: Build and test
        run: |
          set -o pipefail
          xcodebuild test -project App.xcodeproj -scheme App -destination "id=${{ steps.sim.outputs.udid }}" -quiet
~~~
(In a real workflow write the destination with the usual GitHub expression for steps.sim.outputs.udid.)

## 6. General build hygiene BuildGuard enforces
- Every import must name a real library or file (no TODO, YOUR_..., <...> or example placeholders).
- No "... rest of the code" or "existing code" elision lines: every file is written completely.
- No duplicate type declarations in one module (same Swift target, same Kotlin or Java package and source set).
- Brackets balanced and strings closed in Swift, Kotlin, Java and Gradle files; one plugins block per Gradle file and no plugin applied twice.
- AndroidManifest.xml and resource XML must be well-formed.
- Workflow YAML must parse: no tabs, no duplicate keys, jobs with runs-on, actions with a version.
