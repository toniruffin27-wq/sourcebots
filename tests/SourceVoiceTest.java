package com.sourcebots.app;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.InetSocketAddress;
import java.util.*;
/** v0.8.6 Source Voice client against a fake Kokoro server on loopback (same protocol as source_voice.py). */
public class SourceVoiceTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    static String lastBody = "";
    public static void main(String[] x) throws Exception {
        eq(SourceVoice.HOST, "127.0.0.1", "loopback only");
        eq(SourceVoice.port, 8096, "shared port 8096");
        eq(SourceVoice.KOKORO_VOICES.length, 54, "54 Kokoro voices");
        eq(new HashSet<>(Arrays.asList(SourceVoice.KOKORO_VOICES)).size(), 54, "no duplicate voices");
        for (String v : new String[]{"am_michael", "bm_george", "af_heart"}) ok(Arrays.asList(SourceVoice.KOKORO_VOICES).contains(v), "has " + v);
        eq(SourceVoice.voiceFor("lady"), "af_heart", "lady preset"); eq(SourceVoice.voiceFor("gentleman"), "bm_george", "gentleman preset"); eq(SourceVoice.voiceFor(null), "am_michael", "default voice");
        eq(SourceVoice.label("am_michael"), "Michael (American English, male)", "label");
        eq(SourceVoice.label("bf_emma"), "Emma (British English, female)", "label GB");
        eq(SourceVoice.speedFor(2.0f), 1.2f, "speed capped"); eq(SourceVoice.speedFor(0.5f), 0.8f, "speed floor"); eq(SourceVoice.speedFor(0f), 1.0f, "bad rate -> 1.0");
        eq(SourceVoice.parseVoices("{\"ok\": true, \"voices\": [\"af_heart\", \"am_michael\"]}").toString(), "[af_heart, am_michael]", "parse voices");
        ok(SourceVoice.parseVoices("{}").isEmpty() && SourceVoice.parseVoices(null).isEmpty(), "parse voices empty");
        eq(SourceVoice.json("a\"b\\c\n"), "\"a\\\"b\\\\c\\u000a\"", "json escaping");
        ok(SourceVoice.TERMUX_SETUP.contains("source_voice.py --setup"), "Termux setup line");

        // server down -> not available (Android fallback), built-in voice list
        HttpServer probe = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0); int free = probe.getAddress().getPort(); probe.stop(0);
        SourceVoice.port = free; SourceVoice.forget();
        ok(!SourceVoice.available(), "down -> not available");
        eq(SourceVoice.voices().size(), 54, "down -> built-in voices");
        boolean threw = false; try { SourceVoice.synth("hi", "am_michael", 1f); } catch (Exception e) { threw = true; } ok(threw, "synth throws when down (caller falls back)");

        // fake Kokoro server
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/health", h -> { byte[] b = "{\"ok\": true, \"engine\": \"kokoro\", \"model\": \"kokoro-v1.0-int8\", \"sample_rate\": 24000, \"voices\": [\"af_heart\", \"am_michael\", \"bm_george\"]}".getBytes("UTF-8"); h.sendResponseHeaders(200, b.length); h.getResponseBody().write(b); h.close(); });
        s.createContext("/voices", h -> { byte[] b = "{\"voices\": [\"af_heart\", \"am_michael\", \"bm_george\"]}".getBytes("UTF-8"); h.sendResponseHeaders(200, b.length); h.getResponseBody().write(b); h.close(); });
        s.createContext("/tts", h -> {
            try { lastBody = new String(SourceVoice.read(h.getRequestBody(), 65536), "UTF-8"); } catch (Exception e) { throw new IOException(e); }
            short[] pcm = new short[2400]; for (int i = 0; i < pcm.length; i++) pcm[i] = (short) (Math.sin(i / 5.0) * 9000);
            byte[] b = VoiceTextTest.wav(24000, pcm);
            h.getResponseHeaders().add("Content-Type", "audio/wav"); h.sendResponseHeaders(200, b.length); h.getResponseBody().write(b); h.close();
        });
        s.start();
        try {
            SourceVoice.port = s.getAddress().getPort(); SourceVoice.forget();
            ok(SourceVoice.available(), "up -> available");
            eq(SourceVoice.engine(), "kokoro", "engine read from /health");
            eq(SourceVoice.voices().toString(), "[af_heart, am_michael, bm_george]", "voices from server");
            byte[] w = SourceVoice.synth("Hello \"Kate\"", "af_heart", 1.05f);
            VoiceText.Wav p = VoiceText.parseWav(w);
            eq(p.rate, 24000, "24 kHz WAV"); eq(p.channels, 1, "mono WAV");
            eq(lastBody, "{\"text\":\"Hello \\\"Kate\\\"\",\"voice\":\"af_heart\",\"speed\":1.05}", "POST /tts body");
        } finally { s.stop(0); }
        System.out.println("SourceVoiceTest OK " + n + " checks");
    }
}
