package com.sourcebots.app;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * v0.8.6: SourceBots speaks with the shared Source Voice (Kokoro-82M in Termux, 127.0.0.1:8096), the same server Sevz and
 * Great Source AI use. Sentences are made one ahead of playback and played as one continuous AudioTrack stream with short
 * natural breaths and 6 ms fades (gapless, no clicks). If the server isn't running (or fails mid-reply) the rest of the reply
 * goes to the fallback (Android's on-device voice, which itself uses a Piper voice if that is the tablet's TTS engine).
 */
final class NeuralVoice {
    /** Android voice for a sentence; first = start a new utterance (flush), else queue after what is being said. */
    interface Fallback { void speak(String sentence, boolean first); }

    private static final class NText { final int gen; final String text; final String voice; final float speed; NText(int g, String t, String v, float s) { gen = g; text = t; voice = v; speed = s; } }
    private static final class NPcm { final int gen, rate; final byte[] pcm; NPcm(int g, int r, byte[] p) { gen = g; rate = r; pcm = p; } }

    private final Fallback fallback;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final LinkedBlockingQueue<NText> nText = new LinkedBlockingQueue<>();
    private final LinkedBlockingQueue<NPcm> nPcm = new LinkedBlockingQueue<>();
    private volatile int gen;
    private volatile boolean playing, fellBack, fallbackStarted, released;
    private Thread synthThread, playThread;
    private AudioTrack track; private int trackRate;

    NeuralVoice(Fallback fallback) { this.fallback = fallback; }

    /** Speaks a reply (any text; cleaned for speech first). */
    synchronized void speak(String text, String voice, float speed) {
        stop();
        List<String> parts = VoiceText.chunksFastStart(text, 80, 320);
        if (parts.isEmpty()) return;
        gen++; fellBack = false; fallbackStarted = false;
        if (synthThread == null) { synthThread = new Thread(this::synthLoop, "sb-voice-synth"); synthThread.setDaemon(true); synthThread.start(); }
        if (playThread == null) { playThread = new Thread(this::playLoop, "sb-voice-play"); playThread.setDaemon(true); playThread.start(); }
        for (String p : parts) nText.offer(new NText(gen, p, voice, speed));
    }

    synchronized void stop() {
        gen++;
        nText.clear(); nPcm.clear();
        AudioTrack t = track;
        if (t != null) { try { t.pause(); t.flush(); } catch (Exception ignored) {} }
        playing = false;
    }

    synchronized void release() {
        stop(); released = true;
        if (synthThread != null) synthThread.interrupt();
        if (playThread != null) playThread.interrupt();
        if (track != null) { try { track.release(); } catch (Exception ignored) {} track = null; }
    }

    private void synthLoop() {
        while (!released) {
            NText t;
            try { t = nText.take(); } catch (InterruptedException e) { return; }
            if (t.gen != gen) continue;
            try {
                if (fellBack || !SourceVoice.available()) { toFallback(t); continue; }
                byte[] wav = SourceVoice.synth(t.text, t.voice, t.speed);
                VoiceText.Wav w = VoiceText.parseWav(wav);
                byte[] pcm = VoiceText.smoothPcm(wav, w, 200, 70, 6);
                if (t.gen == gen && pcm.length > 0) nPcm.offer(new NPcm(t.gen, w.rate, pcm));
            } catch (Exception e) {
                Log.w("SourceBots", "Source Voice failed, Android voice instead: " + e.getMessage());
                SourceVoice.forget();
                toFallback(t);
            }
        }
    }

    private void toFallback(NText t) {
        fellBack = true;
        ui.post(() -> {
            if (t.gen != gen || fallback == null) return;
            boolean first = !fallbackStarted && !playing;
            fallbackStarted = true;
            fallback.speak(t.text, first);
        });
    }

    private void playLoop() {
        while (!released) {
            NPcm p;
            try { p = nPcm.poll(150, TimeUnit.MILLISECONDS); } catch (InterruptedException e) { return; }
            if (p == null) continue;
            if (p.gen != gen) continue;
            try {
                ensureTrack(p.rate);
                if (!playing) { playing = true; track.flush(); track.play(); }
                int off = 0, step = p.rate / 5 * 2;   // ~200 ms per write so Stop is quick
                while (off < p.pcm.length && p.gen == gen) { int n = track.write(p.pcm, off, Math.min(step, p.pcm.length - off)); if (n <= 0) break; off += n; }
                if (p.gen == gen) { byte[] gap = VoiceText.silence(p.rate, 1, 110); track.write(gap, 0, gap.length); }
            } catch (Exception e) { Log.w("SourceBots", "voice playback error: " + e); playing = false; }
        }
    }

    private void ensureTrack(int rate) {
        if (track != null && trackRate == rate) return;
        if (track != null) { try { track.release(); } catch (Exception ignored) {} }
        int min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(Math.max(min * 4, rate / 2 * 2))
                .setTransferMode(AudioTrack.MODE_STREAM).build();
        trackRate = rate;
    }
}
