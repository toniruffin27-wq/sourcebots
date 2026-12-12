package com.sourcebots.app;
import java.util.*;
/** v0.8.6 smooth voice text + WAV helpers (ported from Sevz 0.1.24). */
public class VoiceTextTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    static byte[] wav(int rate, short[] s) {
        byte[] b = new byte[44 + s.length * 2];
        System.arraycopy("RIFF".getBytes(), 0, b, 0, 4); le32(b, 4, 36 + s.length * 2); System.arraycopy("WAVEfmt ".getBytes(), 0, b, 8, 8);
        le32(b, 16, 16); le16(b, 20, 1); le16(b, 22, 1); le32(b, 24, rate); le32(b, 28, rate * 2); le16(b, 32, 2); le16(b, 34, 16);
        System.arraycopy("data".getBytes(), 0, b, 36, 4); le32(b, 40, s.length * 2);
        for (int i = 0; i < s.length; i++) le16(b, 44 + i * 2, s[i]);
        return b;
    }
    static void le16(byte[] b, int i, int v) { b[i] = (byte) v; b[i + 1] = (byte) (v >> 8); }
    static void le32(byte[] b, int i, int v) { le16(b, i, v); le16(b, i + 2, v >> 16); }
    public static void main(String[] x) {
        eq(VoiceText.clean("**Hello** there"), "Hello there", "markdown removed");
        eq(VoiceText.clean("See [the docs](https://x.y/z) now"), "See the docs now", "link label kept");
        eq(VoiceText.clean("Go to https://example.com today"), "Go to the link today", "bare URL not read aloud");
        eq(VoiceText.clean("Wait... what"), "Wait, what", "ellipsis is one soft pause");
        eq(VoiceText.clean("- one\n- two\n- three"), "one. two. three", "bullets flow as sentences");
        eq(VoiceText.clean("Done \u2705 \uD83D\uDE80"), "Done", "emoji not read");
        eq(VoiceText.clean("Code: \u0060\u0060\u0060x=1\u0060\u0060\u0060 ok"), "Code: ok", "code blocks skipped");
        eq(VoiceText.clean(null), "", "null safe");
        eq(VoiceText.clean("a \u2014 b"), "a, b", "dash is a breath");
        List<String> c = VoiceText.chunksFastStart("Hi. This is a much longer second sentence that keeps going on. And a third one here.", 40, 200);
        eq(c.get(0), "Hi.", "first sentence alone for a fast start");
        ok(c.size() >= 2, "rest chunked");
        for (String s : VoiceText.chunks("One. Two. Three. Four. Five. Six.", 10, 20)) ok(s.length() <= 20, "chunk within max: " + s);
        ok(VoiceText.chunks("", 10, 20).isEmpty(), "empty text -> no chunks");
        eq(VoiceText.migratePitch(0.70f), VoiceText.SOFT_PITCH, "old robotic pitch migrated");
        eq(VoiceText.migratePitch(0.5f), VoiceText.MIN_PITCH, "pitch floor");
        eq(VoiceText.migrateRate(0.85f), VoiceText.SOFT_RATE, "old rate migrated");
        short[] s = new short[24000]; for (int i = 8000; i < 16000; i++) s[i] = (short) (i % 2 == 0 ? 8000 : -8000);
        byte[] w = wav(24000, s);
        VoiceText.Wav p = VoiceText.parseWav(w);
        ok(p != null, "parses 24 kHz mono WAV"); eq(p.rate, 24000, "rate"); eq(p.channels, 1, "mono"); eq(p.length, 48000, "length");
        ok(VoiceText.parseWav(new byte[50]) == null, "rejects non-WAV");
        byte[] pcm = VoiceText.smoothPcm(w, p, 200, 70, 6);
        eq(pcm.length, (8000 + 2 * 1680) * 2, "long silences trimmed to 70 ms each side");
        eq((short) ((pcm[0] & 0xff) | (pcm[1] << 8)), 0, "starts silent (fade)");
        eq(VoiceText.silence(24000, 1, 110).length, 5280, "110 ms breath");
        System.out.println("VoiceTextTest OK " + n + " checks");
    }
}
