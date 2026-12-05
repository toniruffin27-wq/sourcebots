package com.sourcebots.app;

import android.accessibilityservice.AccessibilityService;
import android.annotation.SuppressLint;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * v0.7.4 "SourceBots Helper bubble" accessibility service. Kate turns it on herself in Android Settings > Accessibility;
 * SourceBots never turns it on. The bubble only appears after she starts it from SourceBots (More > Helper bubble),
 * hides while SourceBots shows its lock, and stops when the tablet screen turns off.
 *
 * Hard lines (see HelperLogic): accessibility TEXT only. No OCR, no vision, no pictures sent anywhere. Never reads
 * password fields, secure (FLAG_SECURE) windows, the tablet's lock screen, or banking, payment and wallet apps or screens;
 * there it says "I can't read this screen". To know whether a secure window is showing, it asks Android for a test
 * capture and throws it away unopened: a failure with "secure window" (or any failure) means it won't read.
 * It never taps, types or changes anything, and never keeps or logs what was on the screen.
 */
public final class HelperService extends AccessibilityService {
    static volatile HelperService on;
    static volatile boolean sessionWanted = false;   // she started the bubble from SourceBots
    static volatile boolean appLocked = true;        // SourceBots is showing its lock

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private WindowManager wm;
    private LinearLayout root, panel;
    private TextView bubble, answer, keepBtn;
    private WindowManager.LayoutParams lp;
    private TextToSpeech tts;
    private boolean ttsReady = false, busy = false, keepHelping = false;
    private long keepStartedAt = 0, lastSpokeAt = 0;
    private String lastSig = "";
    private SpeechRecognizer rec;
    private final Runnable keepCheck = this::keepHelpingTick;

    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { stopSession(); }
    };

    // ===== Called by SourceBots =====

    static boolean isOn() { return on != null; }

    static void start() { sessionWanted = true; HelperService s = on; if (s != null) s.ui.post(s::refreshVisible); }

    static void stop() { HelperService s = on; sessionWanted = false; if (s != null) s.ui.post(s::stopSession); }

    static void setAppLocked(boolean locked) { appLocked = locked; HelperService s = on; if (s != null) s.ui.post(s::refreshVisible); }

    // ===== Service =====

    @Override protected void onServiceConnected() {
        on = this;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        try { registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF)); } catch (Exception ignored) {}
        refreshVisible();
    }

    @Override public boolean onUnbind(Intent i) { cleanUp(); return super.onUnbind(i); }
    @Override public void onDestroy() { cleanUp(); super.onDestroy(); }
    @Override public void onInterrupt() { if (tts != null) tts.stop(); }

    private void cleanUp() {
        on = null;
        sessionWanted = false;
        try { unregisterReceiver(screenOff); } catch (Exception ignored) {}
        removeBubble();
        if (tts != null) { try { tts.shutdown(); } catch (Exception ignored) {} tts = null; }
        if (rec != null) { try { rec.destroy(); } catch (Exception ignored) {} rec = null; }
        ui.removeCallbacksAndMessages(null);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (!keepHelping || !sessionWanted || appLocked || e == null) return;
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence p = e.getPackageName();
        if (p != null && HelperLogic.skipPackage(p.toString(), getPackageName())) return;
        ui.removeCallbacks(keepCheck);
        ui.postDelayed(keepCheck, HelperLogic.SETTLE_MS);   // let the new screen finish drawing
    }

    private void stopSession() {
        sessionWanted = false;
        keepHelping = false;
        ui.removeCallbacks(keepCheck);
        if (tts != null) tts.stop();
        removeBubble();
    }

    /** Shows the bubble only while she wants it and SourceBots isn't locked. */
    private void refreshVisible() {
        boolean show = sessionWanted && !appLocked;
        if (show) addBubble(); else { removeBubble(); if (tts != null) tts.stop(); }
    }

    // ===== Bubble =====

    @SuppressLint("ClickableViewAccessibility")
    private void addBubble() {
        if (root != null || wm == null) return;
        float d = getResources().getDisplayMetrics().density;
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        bubble = new TextView(this);
        bubble.setText("\u2726");
        bubble.setTextSize(26);
        bubble.setTextColor(Color.BLACK);
        bubble.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{Color.parseColor("#FFF6E27A"), Color.parseColor("#FFC9A24A")});
        g.setShape(GradientDrawable.OVAL);
        g.setStroke((int) (2 * d), Color.parseColor("#FF6B4E16"));
        bubble.setBackground(g);
        bubble.setElevation(8 * d);
        bubble.setContentDescription("SourceBots helper. Tap to open. Drag to move.");
        root.addView(bubble, new LinearLayout.LayoutParams((int) (56 * d), (int) (56 * d)));

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding((int) (12 * d), (int) (10 * d), (int) (12 * d), (int) (10 * d));
        GradientDrawable pg = new GradientDrawable();
        pg.setColor(Color.parseColor("#F2141A2B"));
        pg.setCornerRadius(16 * d);
        pg.setStroke((int) (1.5f * d), Color.parseColor("#FFC9A24A"));
        panel.setBackground(pg);
        answer = new TextView(this);
        answer.setTextColor(Color.parseColor("#FFF3E2B3"));
        answer.setTextSize(15);
        answer.setText("Tap Read my screen, or Ask and say your question. I only read the text on the screen.");
        ScrollView sc = new ScrollView(this);
        sc.addView(answer);
        panel.addView(sc, new LinearLayout.LayoutParams((int) (300 * d), (int) (150 * d)));
        LinearLayout r1 = row(), r2 = row();
        r1.addView(btn("Read my screen", v -> help(null)));
        r1.addView(btn("Ask", v -> askByVoice()));
        keepBtn = btn("Keep helping: off", v -> setKeepHelping(!keepHelping));
        r2.addView(keepBtn);
        r2.addView(btn("Quiet", v -> { if (tts != null) tts.stop(); }));
        r2.addView(btn("Close", v -> stopSession()));
        panel.addView(r1);
        panel.addView(r2);
        panel.setVisibility(View.GONE);
        root.addView(panel);

        lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,   // the accessibility service's own overlay: no draw-over-apps permission needed
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        SharedPreferences p = getSharedPreferences("sourcebots", MODE_PRIVATE);
        lp.x = p.getInt("helperX", (int) (8 * d));
        lp.y = p.getInt("helperY", (int) (240 * d));

        final float[] down = new float[4];
        bubble.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: down[0] = e.getRawX(); down[1] = e.getRawY(); down[2] = lp.x; down[3] = lp.y; return true;
                case MotionEvent.ACTION_MOVE:
                    lp.x = (int) (down[2] + e.getRawX() - down[0]); lp.y = (int) Math.max(0, down[3] + e.getRawY() - down[1]);
                    try { wm.updateViewLayout(root, lp); } catch (Exception ignored) {}
                    return true;
                case MotionEvent.ACTION_UP:
                    if (Math.abs(e.getRawX() - down[0]) < 12 * d && Math.abs(e.getRawY() - down[1]) < 12 * d) {
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                        panel.setVisibility(panel.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                        try { wm.updateViewLayout(root, lp); } catch (Exception ignored) {}
                    } else p.edit().putInt("helperX", lp.x).putInt("helperY", lp.y).apply();
                    return true;
                default: return true;
            }
        });
        try { wm.addView(root, lp); } catch (Exception e) { root = null; }
    }

    private void removeBubble() {
        if (root != null && wm != null) try { wm.removeView(root); } catch (Exception ignored) {}
        root = null; panel = null; bubble = null; answer = null; keepBtn = null;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, (int) (6 * getResources().getDisplayMetrics().density), 0, 0);
        return r;
    }

    private TextView btn(String s, View.OnClickListener l) {
        float d = getResources().getDisplayMetrics().density;
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(13);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(Color.BLACK);
        t.setPadding((int) (10 * d), (int) (7 * d), (int) (10 * d), (int) (7 * d));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.parseColor("#FFD4AF37"));
        g.setCornerRadius(14 * d);
        g.setStroke((int) d, Color.parseColor("#FF6B4E16"));
        t.setBackground(g);
        t.setOnClickListener(v -> { v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); l.onClick(v); });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.rightMargin = (int) (6 * d);
        t.setLayoutParams(p);
        return t;
    }

    private void show(String s) { if (answer != null) answer.setText(s); }

    // ===== Reading the screen (text only) =====

    interface ReadDone { void done(HelperLogic.Read r, String pkg); }

    /** Gathers the accessibility text of the app(s) on screen, then checks for a secure window. Never reads password fields. */
    private void readScreen(ReadDone cb) {
        HelperLogic.Read r = new HelperLogic.Read();
        r.packages = new ArrayList<>();
        KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        r.deviceLocked = km != null && km.isKeyguardLocked();
        String mainPkg = null;
        StringBuilder text = new StringBuilder();
        boolean[] pw = {false};
        try {
            List<AccessibilityWindowInfo> ws = getWindows();
            for (AccessibilityWindowInfo w : ws) {
                if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;   // never keyboards, system bars or other overlays
                AccessibilityNodeInfo n = w.getRoot();
                if (n == null || n.getPackageName() == null) continue;
                String pkg = n.getPackageName().toString();
                r.packages.add(pkg);
                if (HelperLogic.skipPackage(pkg, getPackageName()) || HelperLogic.blockedPackage(pkg)) continue;
                if (mainPkg == null || w.isActive()) mainPkg = pkg;
                walk(n, text, pw, 0);
            }
        } catch (Exception ignored) {}
        r.text = text.toString();
        r.passwordField = pw[0];
        final String main = mainPkg;
        secureCheck(secure -> { r.secureWindow = secure; cb.done(r, main); });
    }

    private static void walk(AccessibilityNodeInfo n, StringBuilder out, boolean[] pw, int depth) {
        if (n == null || depth > 40 || out.length() > HelperLogic.MAX_SCREEN_CHARS * 2) return;
        if (n.isPassword()) { pw[0] = true; return; }   // never read a password field, not even its hint
        if (!n.isVisibleToUser()) return;
        CharSequence t = n.getText(), d = n.getContentDescription();
        String s = t != null ? t.toString() : d != null ? d.toString() : "";
        s = s.replaceAll("\\s+", " ").trim();
        if (!s.isEmpty()) out.append(s.length() > 300 ? s.substring(0, 300) : s).append('\n');
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), out, pw, depth + 1);
    }

    interface SecureDone { void done(boolean secure); }

    /**
     * Is a secure (FLAG_SECURE) window on screen? Android only says so through a capture request, so we make one and
     * close it at once without looking at it. A secure-window failure, any other failure, or Android older than 11 all
     * count as "secure", so the helper won't read.
     */
    private void secureCheck(SecureDone cb) { secureCheck(cb, 0); }

    private void secureCheck(SecureDone cb, int tries) {
        if (Build.VERSION.SDK_INT < 30) { cb.done(true); return; }
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
                @Override public void onSuccess(ScreenshotResult res) {
                    try { res.getHardwareBuffer().close(); } catch (Exception ignored) {}   // never opened, never kept
                    cb.done(false);
                }
                @Override public void onFailure(int code) {
                    if (code == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT && tries < 3) { ui.postDelayed(() -> secureCheck(cb, tries + 1), 400); return; }
                    cb.done(true);
                }
            });
        } catch (Exception e) { cb.done(true); }
    }

    // ===== Helping =====

    /** Read the screen and answer (question may be null). Speaks the answer, or "I can't read this screen". */
    private void help(final String question) {
        if (busy) return;
        busy = true;
        show("Reading the text on your screen\u2026");
        readScreen((r, pkg) -> {
            String why = HelperLogic.refuse(r, getPackageName());
            if (why != null) { busy = false; show(HelperLogic.CANT_READ + "\n(" + why + ")"); say(HelperLogic.CANT_READ); return; }
            show("Thinking\u2026");
            final String prompt = HelperLogic.userPrompt(pkg, r.text, question);
            bg.execute(() -> {
                String out, err = null;
                try { out = Brain.complete(prefs(), bot(), HelperLogic.SYSTEM, prompt); } catch (Exception e) { out = null; err = e.getMessage(); }
                final String o = out == null ? null : DialogueLogic.speakable(out), er = err;
                ui.post(() -> {
                    busy = false;
                    if (o == null || o.isEmpty()) { String m = "Sorry, I couldn't get an answer" + (er == null ? "." : ": " + er); show(m); say(m); return; }
                    show(o);
                    say(o);
                });
            });
        });
    }

    private void setKeepHelping(boolean onNow) {
        keepHelping = onNow;
        keepStartedAt = System.currentTimeMillis();
        lastSig = "";
        lastSpokeAt = 0;
        if (keepBtn != null) keepBtn.setText(onNow ? "Keep helping: on" : "Keep helping: off");
        String m = onNow ? "Keep helping is on. I'll tell you about each new screen for the next 30 minutes." : "Keep helping is off.";
        show(m);
        say(m);
        if (!onNow) ui.removeCallbacks(keepCheck); else ui.postDelayed(keepCheck, 600);
    }

    private void keepHelpingTick() {
        if (!keepHelping || !sessionWanted || appLocked || busy) return;
        long now = System.currentTimeMillis();
        if (HelperLogic.keepHelpingExpired(keepStartedAt, now)) { setKeepHelping(false); return; }
        readScreen((r, pkg) -> {
            String why = HelperLogic.refuse(r, getPackageName());
            String sig = why != null ? "refused|" + (r.packages == null ? "" : r.packages.toString()) : HelperLogic.signature(pkg, r.text);
            long t = System.currentTimeMillis();
            if (!HelperLogic.keepHelpingShouldSpeak(lastSig, sig, lastSpokeAt, t, keepStartedAt)) return;
            lastSig = sig;
            lastSpokeAt = t;
            if (why != null) { show(HelperLogic.CANT_READ + "\n(" + why + ")"); say(HelperLogic.CANT_READ); return; }
            busy = true;
            final String prompt = HelperLogic.userPrompt(pkg, r.text, HelperLogic.KEEP_HELPING_Q);
            bg.execute(() -> {
                String out;
                try { out = Brain.complete(prefs(), bot(), HelperLogic.SYSTEM, prompt); } catch (Exception e) { out = null; }
                final String o = out == null ? null : DialogueLogic.speakable(out);
                ui.post(() -> { busy = false; if (o != null && !o.isEmpty() && keepHelping) { show(o); say(o); } });
            });
        });
    }

    private void askByVoice() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            String m = "To ask by voice, allow the microphone for SourceBots (start a call once, or Android Settings, Apps, SourceBots, Permissions).";
            show(m); say(m); return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { show("Speech recognition isn't available on this tablet."); return; }
        if (tts != null) tts.stop();
        if (rec == null) {
            rec = SpeechRecognizer.createSpeechRecognizer(this);
            rec.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle b) { show("Listening\u2026 ask about this screen."); }
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float v) {}
                @Override public void onBufferReceived(byte[] b) {}
                @Override public void onEndOfSpeech() {}
                @Override public void onEvent(int t, Bundle b) {}
                @Override public void onPartialResults(Bundle b) {}
                @Override public void onResults(Bundle b) {
                    ArrayList<String> r = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    String q = r == null || r.isEmpty() ? "" : r.get(0);
                    if (q.trim().isEmpty()) { show("I didn't catch that."); return; }
                    if (MainActivity.SECRET.matcher(q).find() || MainActivity.CARD.matcher(q).find()) { show("That sounded like a password, code or card number, so I didn't use it."); return; }
                    help(q);
                }
                @Override public void onError(int e) { show("I didn't catch that. Tap Ask to try again."); }
            });
        }
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        try { rec.startListening(i); } catch (Exception e) { show("Couldn't start listening."); }
    }

    private void say(final String s) {
        if (s == null || s.isEmpty()) return;
        if (tts == null) {
            tts = new TextToSpeech(this, st -> ui.post(() -> { ttsReady = st == TextToSpeech.SUCCESS; if (ttsReady) { voice(); tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "h"); } }));
            return;
        }
        if (ttsReady) tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "h");
    }

    private void voice() {
        try {
            tts.setLanguage(Locale.getDefault());
            Store.Bot b = bot();
            if (b != null) {
                if (!b.voice.isEmpty()) for (android.speech.tts.Voice v : tts.getVoices()) if (v.getName().equals(b.voice)) { tts.setVoice(v); break; }
                tts.setPitch(b.pitch); tts.setSpeechRate(b.rate);
            }
        } catch (Exception ignored) {}
    }

    private SharedPreferences prefs() { return getSharedPreferences("sourcebots", MODE_PRIVATE); }

    /** The bot whose brain setting and voice the helper uses: the bot last open in SourceBots. */
    private Store.Bot bot() {
        Store s = new Store(getFilesDir());
        Store.Bot b = s.bot(prefs().getString("currentBot", ""));
        return b != null ? b : s.bots.isEmpty() ? null : s.bots.get(0);
    }
}
