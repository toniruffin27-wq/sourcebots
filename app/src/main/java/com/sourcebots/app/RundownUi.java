package com.sourcebots.app;

import android.graphics.Typeface;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * v0.7.8 Rundown window: today's entries from SourceBots' activity log and Sev's logs (pulled through a Termux line
 * she confirms), read aloud one entry at a time with Play / Pause / Previous / Next / Stop. Nothing is made up:
 * the window shows and says only what was logged. Speech stops the moment the app locks.
 */
final class RundownUi {
    static volatile Runnable onSevPulled;   // TermuxResultReceiver calls this after a Sev pull, if the window is open

    private final MainActivity a;
    private final TimeZone tz = TimeZone.getDefault();
    private RundownLogic.Result res;
    private final List<TextView> rows = new ArrayList<>();
    private TextView head, play, sevNote;
    private ScrollView scroll;
    private LinearLayout list;
    private TextToSpeech tts;
    private boolean ready, playing, pendingPlay;
    private int idx = 0, gen = 0;
    private String winId;
    private final Runnable stopOnLock = this::pause;

    RundownUi(MainActivity a) { this.a = a; }

    void show() {
        if (a.floats == null) return;
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(a.dp(12), a.dp(6), a.dp(12), a.dp(6));
        head = text(14, true);
        body.addView(head);
        sevNote = text(12, false);
        body.addView(sevNote);
        LinearLayout tools = a.floats.footRow();
        tools.addView(a.floats.link("Pull Sev's logs\u2026", "Pull Sev's logs through Termux, after you confirm the command", v -> pullSev()));
        tools.addView(a.floats.link("Refresh", "Read the logs again", v -> reload()));
        tools.addView(a.floats.link("Copy", "Copy today's rundown as text", v -> a.copy(asText())));
        body.addView(tools);
        list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll = new ScrollView(a);
        scroll.addView(list);
        body.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout foot = a.floats.footRow();
        foot.addView(a.floats.link("\u23EE Prev", "Previous entry", v -> step(-1)));
        play = a.floats.link("\u25B6 Play", "Play, reading each entry aloud", v -> { if (playing) pause(); else play(); });
        foot.addView(play);
        foot.addView(a.floats.link("Next \u23ED", "Next entry", v -> step(1)));
        foot.addView(a.floats.link("\u25A0 Stop", "Stop and go back to the first entry", v -> stop()));

        onSevPulled = () -> a.ui.post(this::reload);
        a.floats.onLock.add(stopOnLock);
        winId = a.floats.openPanel("Rundown (today)", body, foot, 0.66f, 0.62f, this::closed);
        reload();
    }

    private TextView text(int sp, boolean bold) {
        TextView t = new TextView(a);
        t.setTextSize(sp);
        t.setTextColor(a.th.dialogText);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, a.dp(2), 0, a.dp(2));
        return t;
    }

    /** Builds the list again from the files as they are now. */
    private void reload() {
        if (!a.floats.isOpen(winId)) return;
        String json = Store.read(new File(a.getFilesDir(), "activity.json"), "[]");
        long at = a.prefs.getLong("rundownSevAt", 0L), now = System.currentTimeMillis();
        boolean sevToday = RundownLogic.sameDay(at, now, tz);
        String sev = sevToday ? a.prefs.getString("rundownSev", "") : null;
        res = RundownLogic.build(json, sev, now, tz);
        head.setText(RundownLogic.summary(res, sevToday));
        String err = a.prefs.getString("rundownSevErr", "");
        sevNote.setText(sevToday ? "Sev's logs pulled at " + RundownLogic.clock(at, tz) + "."
                : (err == null || err.isEmpty() ? "Sev's logs: tap Pull Sev's logs\u2026 and confirm the Termux line." : "The last Sev pull didn't work: " + err));
        list.removeAllViews();
        rows.clear();
        if (res.empty()) {
            TextView t = text(15, false);
            t.setText(RundownLogic.EMPTY);
            list.addView(t);
        }
        for (int i = 0; i < res.entries.size(); i++) {
            final int k = i;
            RundownLogic.Entry e = res.entries.get(i);
            TextView t = text(14, false);
            t.setText(RundownLogic.line(e, tz));
            t.setPadding(a.dp(6), a.dp(6), a.dp(6), a.dp(6));
            t.setContentDescription(RundownLogic.speech(e, tz));
            t.setOnClickListener(v -> { idx = k; mark(); if (playing) speakCurrent(); });
            rows.add(t);
            list.addView(t);
        }
        if (idx >= rows.size()) idx = Math.max(0, rows.size() - 1);
        mark();
    }

    private void mark() {
        for (int i = 0; i < rows.size(); i++) {
            TextView t = rows.get(i);
            boolean on = i == idx;
            t.setBackgroundColor(on ? (a.th.meta & 0x00FFFFFF) | 0x33000000 : 0);
            t.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        if (idx < rows.size()) { final TextView t = rows.get(idx); scroll.post(() -> scroll.smoothScrollTo(0, Math.max(0, t.getTop() - a.dp(24)))); }
        play.setText(playing ? "\u23F8 Pause" : "\u25B6 Play");
        play.setContentDescription(playing ? "Pause" : "Play, reading each entry aloud");
    }

    private void play() {
        if (tts == null) { pendingPlay = true; initTts(); return; }
        if (!ready) { pendingPlay = true; return; }
        playing = true;
        mark();
        speakCurrent();
    }

    private void pause() {
        playing = false; pendingPlay = false; gen++;
        if (tts != null) try { tts.stop(); } catch (Exception ignored) {}
        if (play != null) mark();
    }

    private void stop() { pause(); idx = 0; mark(); }

    private void step(int d) {
        if (rows.isEmpty()) return;
        idx = Math.max(0, Math.min(rows.size() - 1, idx + d));
        mark();
        if (playing) speakCurrent();
        else if (rows.size() > 0) rows.get(idx).announceForAccessibility(RundownLogic.speech(res.entries.get(idx), tz));
    }

    private void speakCurrent() {
        if (tts == null || !ready) return;
        gen++;
        String say = res == null || res.empty() ? RundownLogic.EMPTY : RundownLogic.speech(res.entries.get(idx), tz);
        say = VaultStore.guard(a.prefs, say);   // a saved login or card value is never said aloud
        tts.speak(say, TextToSpeech.QUEUE_FLUSH, null, "rd-" + gen);
    }

    private void spoken(String id) {
        a.ui.post(() -> {
            if (!playing || !("rd-" + gen).equals(id)) return;
            if (res == null || res.empty() || idx >= rows.size() - 1) { playing = false; mark(); return; }
            idx++;
            mark();
            speakCurrent();
        });
    }

    private void initTts() {
        tts = new TextToSpeech(a, st -> a.ui.post(() -> {
            if (st != TextToSpeech.SUCCESS || tts == null) { a.toast("Speech isn't available"); pendingPlay = false; return; }
            ready = true;
            try { tts.setLanguage(Locale.getDefault()); } catch (Exception ignored) {}
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) {}
                @Override public void onDone(String id) { spoken(id); }
                @Override public void onError(String id) { spoken(id); }
            });
            if (pendingPlay) { pendingPlay = false; play(); }
        }));
    }

    private void pullSev() {
        a.confirmTermux(RundownLogic.SEV_COMMAND, RundownLogic.SEV_PURPOSE);
    }

    private String asText() {
        StringBuilder b = new StringBuilder("Rundown, ").append(new java.text.SimpleDateFormat("EEE MMM d", Locale.US).format(new java.util.Date())).append('\n');
        b.append(RundownLogic.summary(res, RundownLogic.sameDay(a.prefs.getLong("rundownSevAt", 0L), System.currentTimeMillis(), tz))).append("\n\n");
        if (res != null) for (RundownLogic.Entry e : res.entries) b.append(RundownLogic.line(e, tz)).append('\n');
        return VaultStore.guard(a.prefs, b.toString().trim());
    }

    private void closed() {
        pause();
        if (tts != null) try { tts.shutdown(); } catch (Exception ignored) {}
        tts = null; ready = false;
        a.floats.onLock.remove(stopOnLock);
        onSevPulled = null;
    }
}
