package com.sourcebots.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * v0.7.2 open dialogue: a live voice call with one bot that keeps going while Kate uses other apps.
 * A foreground service of type microphone with an ongoing notification (End button). It listens all the time,
 * streams the reply and speaks it sentence by sentence, and stops speaking when she talks over it (barge-in).
 * Call lines are saved in the bot's chat. Nothing in a call runs actions, sends, buys or deletes.
 */
public class CallService extends Service {
    static final String ACTION_START = "com.sourcebots.app.CALL_START";
    static final String ACTION_END = "com.sourcebots.app.CALL_END";
    static final String ACTION_MUTE = "com.sourcebots.app.CALL_MUTE";
    static final String EXTRA_BOT = "bot";
    static final String CHANNEL = "sb_call";
    static final int NOTE_ID = 7202;
    static final long IDLE_END_MS = 15 * 60_000L;   // ends by itself after 15 minutes with nothing said

    enum State { STARTING, LISTENING, THINKING, SPEAKING, ENDED }

    interface Listener { void onCallChanged(); void onCallSaved(String botId); void onCallEnded(String why); }

    // Read by the call screen (main thread only).
    static volatile boolean active = false;
    static volatile State state = State.ENDED;
    static volatile boolean muted = false;
    static volatile String botId = null, botName = "", heard = "", said = "", brain = "";
    static Listener listener;
    private static CallService instance;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private Store store;
    private Store.Bot bot;
    private SpeechRecognizer rec;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private AudioManager am;
    private int oldMode = AudioManager.MODE_NORMAL;
    private boolean oldSpeaker = false;
    private final List<String[]> turns = new ArrayList<>();
    private int gen = 0;
    private AtomicBoolean cancel = new AtomicBoolean(false);
    private DialogueLogic.Splitter splitter;
    private final StringBuilder reply = new StringBuilder(), spoken = new StringBuilder();
    private final Map<String, String> utter = new HashMap<>();
    private int pending = 0, utterN = 0, errorsInRow = 0;
    private boolean streamDone = true, listening = false;
    private String nowSpeaking = "", lastSpoken = "";
    private long lastHeardAt, startedAt;

    static void start(Context c, String botId) {
        Intent i = new Intent(c, CallService.class).setAction(ACTION_START).putExtra(EXTRA_BOT, botId);
        c.startForegroundService(i);
    }

    static void end(Context c) { c.startService(new Intent(c, CallService.class).setAction(ACTION_END)); }
    static void toggleMute(Context c) { c.startService(new Intent(c, CallService.class).setAction(ACTION_MUTE)); }

    /** Test hook (package-private, not reachable from other apps): treat text as if she had said it. */
    static void inject(String text) { if (instance != null) instance.ui.post(() -> instance.onFinal(text)); }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        String a = i == null ? null : i.getAction();
        if (ACTION_END.equals(a)) { finish("Call ended."); return START_NOT_STICKY; }
        if (ACTION_MUTE.equals(a)) { setMuted(!muted); return START_NOT_STICKY; }
        if (!ACTION_START.equals(a)) { stopSelf(); return START_NOT_STICKY; }
        String id = i.getStringExtra(EXTRA_BOT);
        if (active && id != null && id.equals(botId)) { changed(); return START_NOT_STICKY; }
        if (active) cleanUp();
        prefs = getSharedPreferences("sourcebots", MODE_PRIVATE);
        store = new Store(getFilesDir());
        bot = id == null ? null : store.bot(id);
        botName = bot == null ? "" : bot.name;
        startedAt = System.currentTimeMillis();
        try { startInForeground(); }   // Android needs this within a few seconds of startForegroundService, even if we stop at once
        catch (Exception e) { active = false; if (listener != null) listener.onCallEnded("Android didn't let the call use the microphone: " + e.getMessage()); stopSelf(); return START_NOT_STICKY; }
        if (bot == null) { stopForeground(true); stopSelf(); return START_NOT_STICKY; }
        instance = this;
        active = true; muted = false; botId = bot.id; botName = bot.name; heard = ""; said = ""; brain = ""; state = State.STARTING;
        turns.clear();
        List<Store.Msg> old = store.messages(bot.id);
        for (int k = Math.max(0, old.size() - 6); k < old.size(); k++) {
            Store.Msg m = old.get(k);
            if ("user".equals(m.role) || "assistant".equals(m.role)) turns.add(new String[]{m.role, DialogueLogic.cap(m.text.replace("\uD83D\uDCDE ", ""), 600)});
        }
        lastHeardAt = System.currentTimeMillis();
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am != null) {
            oldMode = am.getMode(); oldSpeaker = am.isSpeakerphoneOn();
            try { am.setMode(AudioManager.MODE_IN_COMMUNICATION); am.setSpeakerphoneOn(true); } catch (Exception ignored) {}   // turns on the tablet's own echo cancelling for calls
        }
        tts = new TextToSpeech(this, st -> ui.post(() -> {
            if (!active) return;
            if (st != TextToSpeech.SUCCESS) { finish("Speech isn't available on this tablet."); return; }
            ttsReady = true;
            setUpVoice();
            String hello = bot.greeting.isEmpty() ? "Hi, it's " + bot.name + ". I'm listening." : DialogueLogic.speakable(bot.greeting);
            said = hello;
            speak(hello);
            streamDone = true;
            listen();
        }));
        changed();
        return START_NOT_STICKY;
    }

    private void startInForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Voice calls", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Shown while a SourceBots voice call is using the microphone.");
            nm.createNotificationChannel(ch);
        }
        Notification n = note();
        if (Build.VERSION.SDK_INT >= 30) {
            startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } else {
            startForeground(NOTE_ID, n);
        }
    }

    private Notification note() {
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent open = PendingIntent.getActivity(this, 1, new Intent(this, MainActivity.class).putExtra("openCall", true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP), fl);
        PendingIntent endI = PendingIntent.getService(this, 2, new Intent(this, CallService.class).setAction(ACTION_END), fl);
        PendingIntent muteI = PendingIntent.getService(this, 3, new Intent(this, CallService.class).setAction(ACTION_MUTE), fl);
        String what = muted ? "Muted" : label(state);
        Notification.Builder b = new Notification.Builder(this, CHANNEL);
        Notification pub = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify).setContentTitle("SourceBots call in progress").build();
        return b.setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("Call with " + (botName.isEmpty() ? "your bot" : botName))
                .setContentText(what + " \u00B7 the microphone is on")
                .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(true).setWhen(startedAt).setUsesChronometer(true)
                .setCategory(Notification.CATEGORY_CALL)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(pub)
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, muted ? "Unmute" : "Mute", muteI).build())
                .addAction(new Notification.Action.Builder(null, "End call", endI).build())
                .build();
    }

    static String label(State s) {
        switch (s) {
            case LISTENING: return "Listening";
            case THINKING: return "Thinking";
            case SPEAKING: return "Speaking";
            case ENDED: return "Ended";
            default: return "Starting";
        }
    }

    private void changed() {
        if (active) { NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE); if (nm != null) try { nm.notify(NOTE_ID, note()); } catch (Exception ignored) {} }
        if (listener != null) listener.onCallChanged();
    }

    private void setUpVoice() {
        try {
            tts.setLanguage(Locale.getDefault());
            if (!bot.voice.isEmpty()) for (android.speech.tts.Voice v : tts.getVoices()) if (v.getName().equals(bot.voice)) { tts.setVoice(v); break; }
            tts.setPitch(bot.pitch); tts.setSpeechRate(bot.rate);
            tts.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
        } catch (Exception ignored) {}
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) { ui.post(() -> { String t = utter.get(id); if (t != null) { lastSpoken = nowSpeaking; nowSpeaking = t; } }); }
            @Override public void onDone(String id) { ui.post(() -> spokeOne(id, true)); }
            @Override public void onError(String id) { ui.post(() -> spokeOne(id, false)); }
            @Override public void onStop(String id, boolean interrupted) { ui.post(() -> spokeOne(id, false)); }
        });
    }

    private void speak(String rawSentence) {
        String sentence = VoiceText.clean(rawSentence);   // v0.8.16: no markdown symbols or raw links in spoken replies
        if (!ttsReady || sentence.isEmpty()) return;
        String id = "c" + gen + "-" + (utterN++);
        utter.put(id, sentence);
        pending++;
        state = State.SPEAKING;
        tts.speak(sentence, TextToSpeech.QUEUE_ADD, null, id);
        changed();
    }

    private void spokeOne(String id, boolean done) {
        String t = utter.remove(id);
        if (t == null) return;
        if (done && id.startsWith("c" + gen + "-")) { if (spoken.length() > 0) spoken.append(' '); spoken.append(t); }
        pending = Math.max(0, pending - 1);
        if (pending == 0 && streamDone && active) { nowSpeaking = ""; state = State.LISTENING; changed(); }
    }

    // ===== Listening =====

    private void listen() {
        if (!active || muted || listening) return;
        if (System.currentTimeMillis() - lastHeardAt > IDLE_END_MS) { finish("The call ended after 15 quiet minutes."); return; }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { finish("Speech recognition isn't available on this tablet. Install or turn on Speech Recognition and Synthesis from Google."); return; }
        if (rec == null) {
            rec = SpeechRecognizer.createSpeechRecognizer(this);
            rec.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle b) { errorsInRow = 0; if (state == State.STARTING) { state = State.LISTENING; changed(); } }
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float v) {}
                @Override public void onBufferReceived(byte[] b) {}
                @Override public void onEndOfSpeech() {}
                @Override public void onEvent(int t, Bundle b) {}
                @Override public void onPartialResults(Bundle b) { onPartial(first(b)); }
                @Override public void onResults(Bundle b) { listening = false; onFinal(first(b)); }
                @Override public void onError(int e) { listening = false; onRecError(e); }
            });
        }
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName())
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L);
        try { rec.startListening(i); listening = true; } catch (Exception e) { listening = false; ui.postDelayed(this::listen, 800); }
    }

    private static String first(Bundle b) {
        ArrayList<String> r = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return r == null || r.isEmpty() || r.get(0) == null ? "" : r.get(0).trim();
    }

    private void onPartial(String text) {
        if (text.isEmpty() || !active) return;
        boolean botBusy = state == State.SPEAKING || state == State.THINKING;
        if (botBusy && (DialogueLogic.stopWord(text) || DialogueLogic.bargeIn(text, nowSpeaking + " " + lastSpoken))) interrupt();
        if (!botBusy || state == State.LISTENING) { heard = text; changed(); }
    }

    private void onFinal(String text) {
        if (!active) return;
        if (text == null || text.trim().isEmpty()) { ui.postDelayed(this::listen, 100); return; }
        text = text.trim();
        boolean botBusy = state == State.SPEAKING || state == State.THINKING;
        if (state == State.SPEAKING && !DialogueLogic.stopWord(text) && !DialogueLogic.bargeIn(text, nowSpeaking + " " + lastSpoken + " " + said)) { ui.postDelayed(this::listen, 100); return; }   // our own voice (echo)
        lastHeardAt = System.currentTimeMillis();
        if (DialogueLogic.endWords(text)) { interrupt(); finish("Call ended."); return; }
        if (DialogueLogic.stopWord(text)) { interrupt(); ui.postDelayed(this::listen, 100); return; }
        if (botBusy) interrupt();
        heard = text;
        ui.postDelayed(this::listen, 100);
        turn(text);
    }

    private void onRecError(int e) {
        if (!active) return;
        switch (e) {
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: finish("SourceBots needs the microphone permission for calls."); return;
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY: ui.postDelayed(this::listen, 600); return;
            case SpeechRecognizer.ERROR_NETWORK: case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: case SpeechRecognizer.ERROR_SERVER:
                if (++errorsInRow == 3) { heard = "(I can't hear well right now: speech recognition needs the network or offline speech data.)"; changed(); }
                ui.postDelayed(this::listen, 1500); return;
            case SpeechRecognizer.ERROR_CLIENT:
                if (++errorsInRow > 4) { try { rec.destroy(); } catch (Exception ignored) {} rec = null; errorsInRow = 0; }
                ui.postDelayed(this::listen, 400); return;
            default: ui.postDelayed(this::listen, 150);   // no match / silence: keep listening
        }
    }

    // ===== One turn =====

    private void turn(String text) {
        if (MainActivity.SECRET.matcher(text).find() || MainActivity.CARD.matcher(text).find()) {
            heard = "(not sent: it sounded like a password, code or card number)";
            streamDone = true;
            gen++;
            speak("That sounded like a password, code or card number, so I didn't send or save it. Bots never need those.");
            return;
        }
        turns.add(new String[]{"user", text});
        while (turns.size() > 24) turns.remove(0);
        save("user", "\uD83D\uDCDE " + text);
        final int my = ++gen;
        cancel = new AtomicBoolean(false);
        final AtomicBoolean myCancel = cancel;
        splitter = new DialogueLogic.Splitter();
        reply.setLength(0); spoken.setLength(0);
        streamDone = false;
        state = State.THINKING; said = ""; brain = "";
        changed();
        final String system = DialogueLogic.callPrompt(bot.name, bot.job, Brain.personality(bot), bot.instructions,
                new java.text.SimpleDateFormat("EEEE d MMMM yyyy, h:mm a", Locale.US).format(new java.util.Date()));
        final List<String[]> snap = new ArrayList<>(turns);
        bg.execute(() -> {
            String who = null, err = null;
            try { who = DialogueBrain.stream(prefs, bot, system, snap, piece -> ui.post(() -> onPiece(my, piece)), myCancel); }
            catch (Exception e) { err = e.getMessage() == null ? e.toString() : e.getMessage(); }
            final String w = who, er = err;
            ui.post(() -> onReplyDone(my, w, er));
        });
    }

    private void onPiece(int my, String piece) {
        if (my != gen || !active) return;
        reply.append(piece);
        for (String s : splitter.feed(piece)) { said = (said.isEmpty() ? "" : said + " ") + s; speak(s); }
        changed();
    }

    private void onReplyDone(int my, String who, String err) {
        if (my != gen || !active) return;
        if (err != null) { said = DialogueLogic.spokenError(err); streamDone = true; speak(said); return; }
        for (String s : splitter.flush()) { said = (said.isEmpty() ? "" : said + " ") + s; speak(s); }
        streamDone = true;
        brain = who == null ? "" : who;
        String full = DialogueLogic.speakable(reply.toString());
        if (!full.isEmpty()) { turns.add(new String[]{"assistant", full}); save("assistant", full); }
        if (pending == 0) { state = State.LISTENING; changed(); } else changed();
    }

    /** She talked over the bot: stop speaking now, drop the rest of this reply, keep only what she heard. */
    private void interrupt() {
        boolean wasStreaming = !streamDone;
        cancel.set(true);
        gen++;
        if (tts != null) try { tts.stop(); } catch (Exception ignored) {}
        utter.clear(); pending = 0; nowSpeaking = "";
        streamDone = true;
        if (wasStreaming) {
            String heardPart = spoken.toString().trim();
            if (!heardPart.isEmpty()) { turns.add(new String[]{"assistant", heardPart + " \u2026"}); save("assistant", heardPart + " \u2026"); }
        }
        state = State.LISTENING;
        changed();
    }

    private void setMuted(boolean m) {
        if (!active) return;
        muted = m;
        if (m) { if (rec != null) try { rec.cancel(); } catch (Exception ignored) {} listening = false; }
        else { lastHeardAt = System.currentTimeMillis(); listen(); }
        changed();
    }

    private void save(String role, String text) {
        try {
            List<Store.Msg> list = store.messages(bot.id);
            list.add(new Store.Msg(role, text));
            store.saveMessages(bot.id, list);
            if (listener != null) listener.onCallSaved(bot.id);
        } catch (Exception ignored) {}
    }

    private void finish(String why) {
        cleanUp();
        if (listener != null) listener.onCallEnded(why);
        stopForeground(true);
        stopSelf();
    }

    private void cleanUp() {
        active = false;
        state = State.ENDED;
        cancel.set(true);
        gen++;
        ui.removeCallbacksAndMessages(null);
        if (rec != null) { try { rec.cancel(); rec.destroy(); } catch (Exception ignored) {} rec = null; }
        listening = false;
        if (tts != null) { try { tts.stop(); tts.shutdown(); } catch (Exception ignored) {} tts = null; }
        ttsReady = false;
        if (am != null) try { am.setSpeakerphoneOn(oldSpeaker); am.setMode(oldMode); } catch (Exception ignored) {}
        instance = null;
    }

    @Override public void onDestroy() { if (active) { cleanUp(); if (listener != null) listener.onCallEnded("Call ended."); } bg.shutdownNow(); super.onDestroy(); }
}
