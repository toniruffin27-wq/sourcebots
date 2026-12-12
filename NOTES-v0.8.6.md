# SourceBots v0.8.6 (versionCode 26)

## Shared real-person voice (Source Voice, Kokoro-82M)
- New: SourceVoice.java, VoiceText.java (ported from Sevz 0.1.24 commit 467f409), NeuralVoice.java, assets/source_voice.py.
- SourceBots talks to the same local server as Sevz and Great Source AI: http://127.0.0.1:8096 (GET /health, GET /voices, POST /tts -> 24 kHz mono WAV).
- Speech is cleaned first (no markdown, emoji or URLs read out), the first sentence starts right away, and the rest plays as one gapless AudioTrack stream (short pauses, 6 ms fades).
- If Source Voice isn't running, or fails partway through, SourceBots falls back to Android's on-device voice (the bot's own voice, pitch floor 0.80).
- New Settings section "Voice": real-person voice on/off switch, voice picker with 54 Kokoro voices (am_michael by default, plus bm_george, af_heart and others) with Preview, live status, and "Set up Source Voice in Termux" (saves Download/source_voice.py and copies the Termux line).

## Apple-style finish with 4K gold trim
- GoldTrim.java: anti-aliased rounded shape with a multi-stop metallic gold gradient stroke (#FFF2B2 -> #E6BE68 -> #C89B3C -> #8F6B24, 1.25-1.5 dp) and a thin inner highlight. It is vector-drawn at full density.
- SuiteStyle.java: tokens for fonts (sans-serif / sans-serif-medium / sans-serif-light), letter spacing, 22-24 dp pills, 18-20 dp cards and panels, and 16 dp inputs.
- Buttons, pills, cards, bubbles, inputs, dialogs, frames, pop-ups and section lines use the new tokens. The app theme defaults to sans-serif with no all-caps buttons, and SourceSuiteUi.appleFonts keeps every screen and dialog on Apple-style type. The logo script and avatar glyphs are left as they were.
- Background colours are unchanged. Kate asked for the colour change on Sevz only.

## Kept
- All v0.8.5 fixes are kept (ModelCycle, AiHttp, truncation handling, BuildLogic.check, Actions.lines), and so are the adult/explicit filter (ClipMaker) and strict safe search (kp=1).

## Tests
- New: VoiceTextTest, SourceVoiceTest (runs against a fake Kokoro server on loopback), ThemeTokensTest.
- On-device behaviour is UNTESTED.
