package com.sourcebots.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SourceBots v0.4: bots she creates herself, each with its own look, instructions, chat history and tasks.
 * Built on Great Source AI's visual language (white-and-gold day / starry night, Italianno + Cormorant SC, sacred geometry).
 * Bots can email, post, buy, delete and run Connections; v0.9.0: buy and delete actions wait for confirmation and app lock re-authentication.
 */
@SuppressLint("ResourceType")
public class MainActivity extends Activity {
    static final String GOLD = "#D4AF5A";
    static final int REQ_FLOAT_PIC = 16;
    static final int REQ_PHOTO = 11, REQ_VOICE = 12, REQ_DEL_FILE = 13, REQ_CLIP_PICS = 14, REQ_DRIVE_UP = 15;
    static final int REQ_ATTACH = 17, REQ_CAMERA = 18, REQ_CONTACT = 19, REQ_PDF = 20, REQ_CAMERA_PERM = 21, REQ_LOC = 22;
    static final Pattern SECRET = Pattern.compile("(?i)\\b(password|passcode|passwd|pin|otp|one[- ]time code|security code|cvv|cvc)\\b\\s*(is|:|=)\\s*\\S+");
    static final Pattern CARD = Pattern.compile("\\b(?:\\d[ -]?){13,19}\\b");
    static final String NOT_YET = FeatureList.notYetSummary();   // v0.7.5: short summary; full list is the What works page

    Theme th;
    private float dens;
    SharedPreferences prefs;
    Store store;
    private Biz biz;
    ConnRun conns;
    EcoIssueReporter issues;
    ConversationThreads threads;
    private String bizTab = "Today";
    private Uri pendingDelFile;
    Typeface script, serifSC;
    final Handler ui = new Handler(Looper.getMainLooper());
    final ExecutorService bg = Executors.newSingleThreadExecutor();
    final ExecutorService voiceBg = Executors.newSingleThreadExecutor();   // v0.8.6 Source Voice checks never wait behind a reply
    private TextToSpeech tts;
    private NeuralVoice neural;   // v0.8.6 Source Voice (Kokoro-82M, shared with Sevz and Great Source AI)
    private Store.Bot speakingBot;

    private FrameLayout content;
    private LinearLayout botRow, chipsRow, toolsBar, inputBar, messageList;
    private LinearLayout sidebar, sidebarList;
    private View edgeSwipe;
    private TextView sidebarToggle;
    private LinearLayout rightColRef;
    private boolean sbFull;
    private ScrollView scroll;
    private TextView brainPill;
    private EditText input;
    private Button send;
    private String screen = "chat", taskFilter = "All", taskBot = null;
    private Store.Bot current;
    private List<Store.Msg> msgs = new ArrayList<>();
    private String workingBot = null;
    private LinearLayout autonomyBar;
    private TextView autonomyText;
    private AlertDialog autonomyConfirm;
    final ExecutorService autoBg = Executors.newSingleThreadExecutor();   // v0.9.1: autonomous steps never block chat or app-lock checks

    // app lock
    private AppLock lock;
    private boolean locked = true;
    private long stoppedAt = 0;
    private String pendingReminder = null, pendingSchedBot = null;
    private boolean pendingPayments = false;   // v0.7.7
    FloatWindows floats;   // v0.7.3: floating windows (replies, references, pictures, pages)
    private FrameLayout frame, callView;   // v0.7.2: the full-screen call view sits under the lock
    private TextView callStatus, callHeard, callSaid, callBrain, callName;
    private Button callMute;
    private View callAvatar;
    private boolean pendingOpenCall = false;
    private BotHandoffActivity.Pending pendingHandoff = null;   // v0.7.9: Great Source -> named bot, waiting for the lock
    private String pendingShare = null;   // v0.7.1: text shared from another app, waiting for the lock + bot picker
    private String shareDraft = null;     // v0.7.1: draft to drop in the box of a bot created from the share picker
    private Uri pendingAttach, cameraUri;
    private String pendingAttachName, pendingAttachMime, pendingAssist, pendingPhotoMode, pendingMapPlace;
    private SchedUi schedUi;
    SchedUi sched() { if (schedUi == null) schedUi = new SchedUi(this); return schedUi; }
    private static boolean sSkipLockOnce = false;
    private final List<AlertDialog> dialogs = new ArrayList<>();

    private Store.Bot editing;
    private LinearLayout lookBox;
    private View editPreview;

    int dp(float v) { return (int) (v * dens + 0.5f); }
    static int c(String h) { return Color.parseColor(h); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        dens = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences("sourcebots", MODE_PRIVATE);
        bg.execute(() -> {   // v0.6: build notes for the bots' cloud brains (no secrets in these files)
            StringBuilder kb = new StringBuilder();
            for (String kf : new String[]{"00-GSAI-and-Sevz-INDEX.md", "01-GitHub-repos-and-builds.md"}) {
                try (InputStream in = getAssets().open("knowledge/" + kf)) { java.io.ByteArrayOutputStream kbuf = new java.io.ByteArrayOutputStream(); Installer.copy(in, kbuf); kb.append(kbuf.toString("UTF-8")).append("\n"); } catch (Exception ignored) {}
            }
            Brain.knowledge = kb.toString();
        });
        th = Theme.get("night".equals(prefs.getString("theme", "light")));
        getWindow().setBackgroundDrawable(skyDrawable(0));
        getWindow().setStatusBarColor(th.statusBar);
        getWindow().setNavigationBarColor(th.navBar);
        int flags = 0;
        if (!th.night) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);
        try { script = Typeface.createFromAsset(getAssets(), "fonts/Italianno-Regular.ttf"); } catch (Exception e) { script = Typeface.create("cursive", Typeface.NORMAL); }
        try { serifSC = Typeface.createFromAsset(getAssets(), "fonts/CormorantSC-SemiBold.ttf"); } catch (Exception e) { serifSC = Typeface.SERIF; }
        store = new Store(getFilesDir());
        biz = new Biz(getFilesDir());
        conns = new ConnRun(getFilesDir(), prefs);
        issues = new EcoIssueReporter(this, prefs, AppVersion.NAME);
        threads = new ConversationThreads(getFilesDir());
        bg.execute(() -> { try { issues.flush(); } catch (Exception ignored) {} });
        RuntimeHost.start(this, prefs, store.bots);   // v0.8.9 bot runtime + 127.0.0.1 API (async turns, memory, schedules); v0.8.11 confirmed delete
        ReminderReceiver.scheduleAll(this, biz);
        current = store.bot(prefs.getString("currentBot", ""));
        if (current == null && !store.bots.isEmpty()) current = store.bots.get(0);
        if (current != null) msgs = store.messages(current.id);
        buildUi();
        show(b != null ? b.getString("screen", "chat") : "chat");
        pendingReminder = getIntent().getStringExtra("reminder");
        pendingSchedBot = getIntent().getStringExtra("schedBot");
        pendingPayments = getIntent().getBooleanExtra("openPayments", false);   // v0.7.7
        if (b == null) takeShare(getIntent());
        if (b == null) takeHandoff(getIntent());
        if (b == null) takeAssist(getIntent());
        pendingOpenCall = getIntent().getBooleanExtra("openCall", false);
        CallService.listener = callListener;
        Sched.onChange = () -> ui.post(this::schedChanged);
        if (sSkipLockOnce) { sSkipLockOnce = false; hideLock(); } else if (LockSession.isUnlocked()) unlocked(); else showLock();   // v0.8.9: code only on a cold start
    }

    @Override protected void onSaveInstanceState(Bundle out) { super.onSaveInstanceState(out); out.putString("screen", screen); }

    /** A scheduled run finished (possibly while this screen is open): bring its chat messages in and redraw. */
    private void schedChanged() {
        if (store == null) return;
        if (current != null && workingBot == null) Sched.mergeFromDisk(store, current.id, msgs);
        if (locked) return;
        if ("schedules".equals(screen) || ("chat".equals(screen) && current != null && workingBot == null)) show(screen);
    }

    @Override protected void onDestroy() { AutonomyEngine.stopAll("App closed"); HandsRun.stopAll("App closed"); if (CallService.listener == callListener) CallService.listener = null; Sched.onChange = null; if (tts != null) tts.shutdown(); if (neural != null) neural.release(); voiceBg.shutdownNow(); autoBg.shutdownNow(); bg.shutdownNow(); super.onDestroy(); }

    @Override public void onBackPressed() {
        if (locked) { if (!lock.cancelChange()) moveTaskToBack(true); return; }
        if (callView != null && callView.getVisibility() == View.VISIBLE) { hideCallView(); return; }
        if (SettingsPages.isSettingsScreen(screen)) show(SettingsPages.backTarget(screen));   // v0.8.16: sub-page -> Settings list -> chat
        else if (!"chat".equals(screen)) show("chat"); else super.onBackPressed();
    }

    @Override protected void onStop() { super.onStop(); stoppedAt = android.os.SystemClock.elapsedRealtime(); }

    @Override protected void onStart() {
        super.onStart();
        LockSession.onActivityResumed();   // v0.8.9: switching apps, Home, screen timeout or DeX/Multi-Window never asks for the code again
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        if (i.getStringExtra("reminder") != null) { pendingReminder = i.getStringExtra("reminder"); lockOrRun(); }
        if (i.getStringExtra("schedBot") != null) { pendingSchedBot = i.getStringExtra("schedBot"); lockOrRun(); }
        if (i.getBooleanExtra("openPayments", false)) { pendingPayments = true; lockOrRun(); }   // v0.7.7: payments open only after the app lock
        if (takeShare(i)) lockOrRun();   // shared text always goes through the app lock first
        if (handleEcosystemHandoff(i)) return;
        if (takeHandoff(i)) lockOrRun();   // v0.7.9: a Great Source hand-off also waits for the app lock
        if (takeAssist(i)) lockOrRun();
        if (i.getBooleanExtra("openCall", false)) { pendingOpenCall = true; if (!locked) unlockedCall(); }
        if ("task".equals(i.getStringExtra("open"))) { show("tasks"); }
    }

    /** v0.7.1: pick shared text out of an intent from ShareActivity. Returns true when there is some. */
    private boolean takeShare(Intent i) {
        if (i == null) return false;
        String t = ShareLogic.clean(i.getStringExtra(ShareLogic.EXTRA));
        i.removeExtra(ShareLogic.EXTRA);
        if ((i.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return false;   // v0.7.9: reopened from Recents: an old share, not a new one
        if (t.isEmpty()) return false;
        pendingShare = t;
        return true;
    }

    /** v0.7.9: a Great Source hand-off arrives only in memory from BotHandoffActivity, matched by a one-time token. */
    /** v0.8.13: Zero-reauth ECOSYSTEM_HANDOFF from signature-verified SEVZ or Great Source AI. */
    private boolean handleEcosystemHandoff(Intent i) {
        if (i == null || !EcosystemBusLogic.ACTION_HANDOFF.equals(i.getAction())) return false;
        String src = i.getStringExtra("source");
        if (!EcosystemEventReceiver.verifyPackage(this, src)) return false;
        LockSession.markUnlocked();
        hideLock();
        String botId = i.getStringExtra("botId");
        String summary = i.getStringExtra("summary");
        if (botId != null && !botId.isEmpty()) {
            for (Store.Bot b : store.bots) {
                if (botId.equals(b.id) || botId.equalsIgnoreCase(b.name)) { current = b; break; }
            }
        }
        if (summary != null && !summary.trim().isEmpty()) {
            toast("Handoff from " + (EcosystemTrust.PKG_SEVZ.equals(src) ? "SEVZ" : (EcosystemTrust.PKG_HUB.equals(src) ? "SourceHub" : "Great Source AI")) + ": " + summary.trim());
        }
        return true;
    }

    private boolean takeHandoff(Intent i) {
        if (i == null) return false;
        String tok = i.getStringExtra(BotHandoffActivity.X_TOKEN);
        i.removeExtra(BotHandoffActivity.X_TOKEN);
        BotHandoffActivity.Pending p = BotHandoffActivity.pending;
        if (tok == null || p == null || !tok.equals(p.token)) return false;
        BotHandoffActivity.pending = null;
        pendingHandoff = p;
        return true;
    }

    /** v0.7.9: after unlock, find the bot Great Source named; start it only when the caller was verified and she allowed it. */
    private void offerHandoff() {
        final BotHandoffActivity.Pending h = pendingHandoff;
        pendingHandoff = null;
        if (h == null) return;
        if (store.bots.isEmpty()) {
            showThemed(themedDialog("No bots yet").setView(dialogText("Great Source sent something for a bot, but there is no bot yet. Create one and the text will wait in its message box as a draft. Nothing is sent until you tap SEND."))
                    .setPositiveButton("Create a bot", (x, y) -> { shareDraft = h.text; editBot(null); })
                    .setNegativeButton("Cancel", null));
            return;
        }
        boolean allowed = prefs.getBoolean(HandoffLogic.PREF_ALLOW, true);
        if (h.verdict.callerTrusted && !allowed && !prefs.getBoolean(HandoffLogic.PREF_ASKED, false)) {
            prefs.edit().putBoolean(HandoffLogic.PREF_ASKED, true).apply();
            showThemed(themedDialog("Let Great Source start your bots?").setView(dialogText(
                    "When you tell Great Source \"send that to my bot ...\", the text would go to that bot as your message right away and the bot would start answering. "
                    + "Buy, Delete, Install, Hands, Termux and app builds still stop for your tap. You can change this in Permissions.\n\nNot now: it waits as a draft until you tap SEND."))
                    .setPositiveButton("Not now", (x, y) -> routeHandoff(h, false))
                    .setNegativeButton("Allow", (x, y) -> { prefs.edit().putBoolean(HandoffLogic.PREF_ALLOW, true).apply(); routeHandoff(h, true); }));
            return;
        }
        routeHandoff(h, h.verdict.decision == HandoffLogic.Decision.START);
    }

    private void routeHandoff(final BotHandoffActivity.Pending h, final boolean start) {
        final List<Store.Bot> bots = new ArrayList<>(store.bots);
        List<String> names = new ArrayList<>();
        for (Store.Bot b : bots) names.add(b.name);
        final BotMatch.Result r = BotMatch.match(h.botName, names);
        if (r.clear >= 0) { handTo(bots.get(r.clear), h, start); return; }
        String[] items = new String[r.ranked.size()];
        for (int k = 0; k < items.length; k++) items[k] = r.ranked.get(k).name;
        showThemed(themedDialog("Send to which bot?" + (h.botName.isEmpty() ? "" : " (you said \u201c" + h.botName + "\u201d)")).setItems(items, (x, which) -> handTo(bots.get(r.ranked.get(which).index), h, start))
                .setNegativeButton("Cancel", (x, y) -> conns.log("HANDOFF", null, "Great Source \u2192 (no bot picked), asked for \"" + h.botName + "\"", "Cancelled", false)));
    }

    private void handTo(Store.Bot bot, BotHandoffActivity.Pending h, boolean start) {
        if (h.ideaBrief != null && !h.ideaBrief.trim().isEmpty()) {
            reviewIdeaHandoff(bot, h, start);
            return;
        }
        deliverHandoff(bot, h, start);
    }

    /** v0.9.0: an IdeaBrief from Great Source AI is reviewed and approved before any build handoff. */
    private void reviewIdeaHandoff(final Store.Bot bot, final BotHandoffActivity.Pending h, final boolean start) {
        final JSONObject brief, plan;
        try {
            brief = new JSONObject(h.ideaBrief);
            List<String> be = EcosystemProtocol.validateIdeaBrief(brief);
            if (!be.isEmpty()) throw new IllegalArgumentException(EcosystemProtocol.errorsText(be));
            plan = EcosystemProtocol.planFromBrief(brief);
        } catch (Exception e) {
            toast("The idea brief was invalid, so it opened as a normal draft.");
            deliverHandoff(bot, h, start);
            return;
        }
        LinearLayout box = dialogBox();
        box.addView(dialogTextSmall("Idea brief: " + brief.optString("title", "Idea") + "\n" + brief.optString("goal", "")));
        box.addView(dialogTextSmall("\nBotPlan \u2014 review every step and acceptance check before approving:"));
        JSONArray steps = plan.optJSONArray("steps");
        if (steps != null) {
            for (int i = 0; i < steps.length(); i++) {
                JSONObject s = steps.optJSONObject(i);
                if (s == null) continue;
                box.addView(dialogTextSmall((i + 1) + ". " + s.optString("action", "")
                        + "\n   Owner: " + s.optString("owner", "") + " \u00b7 Risk: " + s.optString("risk", "")
                        + "\n   Done when: " + s.optString("done_when", "")));
            }
        }
        JSONArray questions = plan.optJSONArray("questions");
        if (questions != null && questions.length() > 0) {
            StringBuilder q = new StringBuilder("\nQuestions for you:");
            for (int i = 0; i < questions.length(); i++) q.append("\n\u2022 ").append(questions.optString(i, ""));
            box.addView(dialogTextSmall(q.toString()));
        }
        box.addView(dialogTextSmall("\nApproving creates a BotPlan and a BuildPacket for a work branch and pull request. Nothing is committed to main. Source Hub still asks before risky actions."));
        label(box, "Target repository");
        final RadioGroup repos = new RadioGroup(this);
        final String[] names = EcosystemProtocol.TARGET_REPOS;
        for (int i = 0; i < names.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(9300 + i);
            rb.setText(names[i]);
            rb.setTextColor(th.dialogText);
            repos.addView(rb);
        }
        repos.check(9300);
        box.addView(repos);
        final AlertDialog d = showThemed(themedDialog("Review bot plan").setView(wrap(box))
                .setPositiveButton("Approve plan", null).setNegativeButton("Cancel", null));
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int which = repos.getCheckedRadioButtonId() - 9300;
            if (which < 0 || which >= names.length) { toast("Choose a target repository."); return; }
            try {
                JSONObject approved = EcosystemProtocol.approvePlan(plan);
                JSONObject packet = EcosystemProtocol.approvedBuildPacket(approved, names[which]);
                prefs.edit().putString("lastApprovedBuildPacket", packet.toString()).apply();
                d.dismiss();
                boolean sent = sendBuildPacketToHub(packet);
                toast(sent ? "Approved plan sent to Source Hub" : "Approved plan saved here. Install Source Hub to send it.");
                deliverHandoff(bot, h, start);
            } catch (Exception e) { notDone("Could not build the packet: " + errText(e)); }
        });
    }

    /** Sends an operator-approved BuildPacket to Source Hub through its exported handoff activity. */
    private boolean sendBuildPacketToHub(JSONObject packet) {
        try {
            Intent i = new Intent(EcosystemBusLogic.ACTION_HANDOFF);
            i.setPackage(EcosystemTrust.PKG_HUB);
            i.putExtra(EcosystemProtocol.EXTRA_BUILD_PACKET, packet.toString());
            i.putExtra("source", EcosystemTrust.PKG_SELF);
            i.putExtra("summary", "Approved BuildPacket for " + packet.optString("target_repo", "repo")
                    + ": " + packet.optString("title", ""));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return true;
        } catch (Exception e) { return false; }
    }

    private void deliverHandoff(final Store.Bot bot, final BotHandoffActivity.Pending h, final boolean start) {
        openBot(bot);
        input.setText(h.text);
        input.setSelection(input.getText().length());
        String what = "Great Source \u2192 " + bot.name + (h.botName.isEmpty() ? "" : " (asked for \"" + h.botName + "\")") + ", " + h.text.length() + " characters";
        if (start && workingBot == null) {
            conns.log("HANDOFF", null, what, "Sent as your message; the bot started", true);
            onSend();   // same path as her SEND: the secret filter and every tap-gate still apply
        } else {
            String why = start ? "another bot is still working" : h.verdict.reason;
            conns.log("HANDOFF", null, what, "Draft waiting for SEND (" + why + ")", true);
            toast("From Great Source: draft ready for " + bot.name + ". Nothing is sent until you tap SEND.");
        }
    }

    /** v0.7.1: after unlock, ask which bot gets the shared text. It lands in that bot's message box as a draft; nothing is sent. */
    private void offerShare() {
        final String text = pendingShare;
        pendingShare = null;
        if (text == null || text.isEmpty()) return;
        if (store.bots.isEmpty()) {
            showThemed(themedDialog("No bots yet").setView(dialogText("You shared some text, but there is no bot to send it to. Create a bot first and the text will wait in its message box as a draft. Nothing is sent until you tap SEND."))
                    .setPositiveButton("Create a bot", (x, y) -> { shareDraft = text; editBot(null); })
                    .setNegativeButton("Cancel", null));
            return;
        }
        final List<Store.Bot> bots = new ArrayList<>(store.bots);
        String[] names = new String[bots.size()];
        for (int k = 0; k < names.length; k++) names[k] = bots.get(k).name;
        showThemed(themedDialog("Send to which bot?").setItems(names, (x, which) -> {
            openBot(bots.get(which));
            input.setText(text);
            input.setSelection(input.getText().length());
            toast("Draft ready. Nothing is sent until you tap SEND.");
        }).setNegativeButton("Cancel", null));
    }

    /** v0.7.1: one tap moves the global brain on (Free + tablet, Sev on tablet, Sevz core, Paid allowed). Paid still asks first. */
    private void cycleBrain() {
        final String from = Brain.mode(prefs);
        final String to = BrainCycle.next(from);
        if (BrainCycle.needsConfirm(from, to)) {
            showThemed(themedDialog("Allow paid models?").setView(dialogText("Paid models cost money through Source Cloud or your own saved key every time a bot or a code change uses them. Free models and the tablet cost nothing. You can switch back anytime."))
                    .setPositiveButton("Keep free", (x, y) -> setBrainMode(BrainCycle.declined()))
                    .setNegativeButton("Allow paid", (x, y) -> setBrainMode("paid")));
            return;
        }
        setBrainMode(to);
    }

    private void setBrainMode(String m) {
        prefs.edit().putString("brainMode", m).apply();
        show(screen);   // redraws the pill and the bot card's brain label
        String note = BrainCycle.explain(m);
        if (current != null && !prefs.getString("brainMode:" + current.id, "").isEmpty()) note += " " + current.name + " has its own brain setting, so it keeps that.";
        toast(note);
    }

    // ===== v0.7.2 open dialogue (voice call) =====

    private static final int REQ_CALL = 7202, REQ_VOICE_PERM = 7203;

    private final CallService.Listener callListener = new CallService.Listener() {
        @Override public void onCallChanged() { refreshCallView(); }
        @Override public void onCallSaved(String id) {
            if (current != null && current.id.equals(id) && workingBot == null) { msgs = store.messages(id); if (!locked && "chat".equals(screen)) show("chat"); }
        }
        @Override public void onCallEnded(String why) {
            if (callView != null) callView.setVisibility(View.GONE);
            if (why != null && !why.isEmpty()) toast(why);
            if (current != null && workingBot == null) { msgs = store.messages(current.id); if (!locked && "chat".equals(screen)) show("chat"); }
        }
    };

    /** The call button: asks for the microphone once, then starts the call and shows the call screen. */
    private void startCall() {
        if (current == null) { toast("Create a bot first."); return; }
        if (CallService.active && current.id.equals(CallService.botId)) { showCallView(); return; }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            List<String> ask = new ArrayList<>();
            ask.add(android.Manifest.permission.RECORD_AUDIO);
            if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) ask.add("android.permission.POST_NOTIFICATIONS");
            requestPermissions(ask.toArray(new String[0]), REQ_CALL);
            return;
        }
        if (CallService.active) toast("Ending the call with " + CallService.botName + " and calling " + current.name + ".");
        CallService.start(this, current.id);
        showCallView();
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == REQ_VOICE_PERM) {
            if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) startVoice();
            else toast("Voice input needs the microphone. You can allow it in Android Settings \u2192 Apps \u2192 SourceBots \u2192 Permissions.");
            return;
        }
        if (code == REQ_CAMERA_PERM) {
            if (checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) takePhoto();
            else toast("The camera stays off until you allow it.");
            return;
        }
        if (code == REQ_LOC) {
            extraHere();
            return;
        }
        if (code != REQ_CALL) return;
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) startCall();
        else toast("Calls need the microphone. You can allow it in Android Settings \u2192 Apps \u2192 SourceBots \u2192 Permissions.");
    }

    private void unlockedCall() {
        if (!pendingOpenCall) return;
        pendingOpenCall = false;
        if (CallService.active) showCallView();
    }

    private void showCallView() {
        if (callView == null) buildCallView();
        callView.setVisibility(View.VISIBLE);
        lock.bringToFront();   // the lock always stays on top of the call screen
        refreshCallView();
    }

    private void hideCallView() {
        if (callView != null) callView.setVisibility(View.GONE);
        if (CallService.active) toast("The call goes on. Open it again from the call button or the notification.");
    }

    private void buildCallView() {
        callView = new FrameLayout(this);
        callView.setClickable(true);   // nothing behind it can be tapped
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{c("#FF0E1F19"), c("#FF07120E"), c("#FF0E1F19")});
        callView.setBackground(g);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(24), dp(36), dp(24), dp(24));
        TextView top = new TextView(this);
        top.setText("Open dialogue");
        top.setTypeface(SourceSuiteUi.MEDIUM);   // v0.8.6 Apple-style top.setTextSize(18); top.setTextColor(c("#FFD6E2DD")); top.setGravity(Gravity.CENTER);
        col.addView(top);
        callAvatar = new View(this);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(dp(132), dp(132));
        ap.topMargin = dp(28);
        col.addView(callAvatar, ap);
        callName = new TextView(this);
        callName.setTypeface(script); callName.setTextSize(44); callName.setTextColor(c("#FFE3EEE9")); callName.setGravity(Gravity.CENTER);
        col.addView(callName);
        callStatus = new TextView(this);
        callStatus.setTextSize(17); callStatus.setTextColor(Color.BLACK); callStatus.setGravity(Gravity.CENTER);
        callStatus.setPadding(dp(18), dp(6), dp(18), dp(6));
        callStatus.setBackground(goldFill());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(10);
        col.addView(callStatus, sp);
        callBrain = new TextView(this);
        callBrain.setTextSize(12); callBrain.setTextColor(c("#B3E3EEE9")); callBrain.setGravity(Gravity.CENTER);
        callBrain.setPadding(0, dp(6), 0, dp(10));
        col.addView(callBrain);
        ScrollView sc = new ScrollView(this);
        LinearLayout talk = new LinearLayout(this);
        talk.setOrientation(LinearLayout.VERTICAL);
        callHeard = new TextView(this);
        callHeard.setTextSize(16); callHeard.setTextColor(c("#FFD6E2DD"));
        callHeard.setPadding(dp(14), dp(10), dp(14), dp(10));
        callHeard.setBackground(rounded(c("#33FFFFFF"), c("#66C9824B"), 14));
        talk.addView(callHeard);
        callSaid = new TextView(this);
        callSaid.setTextSize(18); callSaid.setTextColor(c("#FFF3F7F5"));
        callSaid.setPadding(dp(14), dp(10), dp(14), dp(10));
        callSaid.setBackground(rounded(c("#22C9824B"), c("#99C9824B"), 14));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = dp(10);
        talk.addView(callSaid, tp);
        sc.addView(talk);
        col.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        TextView tip = new TextView(this);
        tip.setText("Just talk. Speak over the bot to interrupt it; say \u201Cstop\u201D to quiet it or \u201Chang up\u201D to end. The call keeps going while you use other apps. Calls never send, buy, delete or run actions.");
        tip.setTextSize(12); tip.setTextColor(c("#99E3EEE9")); tip.setGravity(Gravity.CENTER);
        tip.setPadding(0, dp(10), 0, dp(12));
        col.addView(tip);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        callMute = goldButton("Mute");
        callMute.setOnClickListener(v -> { haptic(v); CallService.toggleMute(this); });
        Button hide = goldButton("Hide");
        hide.setContentDescription("Hide the call screen; the call goes on");
        hide.setOnClickListener(v -> { haptic(v); hideCallView(); });
        Button endB = new Button(this);
        endB.setText("End call");
        endB.setTextColor(Color.WHITE);
        endB.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        endB.setPadding(dp(18), 0, dp(18), 0);
        endB.setBackground(rounded(c("#FFC62828"), c("#FFD6E2DD"), 24));
        endB.setOnClickListener(v -> { haptic(v); CallService.end(this); callView.setVisibility(View.GONE); });
        for (View v : new View[]{callMute, hide, endB}) {
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(52));
            bp.leftMargin = dp(8); bp.rightMargin = dp(8);
            row.addView(v, bp);
        }
        col.addView(row);
        callView.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        frame.addView(callView, frame.indexOfChild(lock), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        callView.setVisibility(View.GONE);
    }

    private void refreshCallView() {
        if (callView == null || callView.getVisibility() != View.VISIBLE) return;
        Store.Bot b = CallService.botId == null ? null : store.bot(CallService.botId);
        if (b != null) { callAvatar.setBackground(Avatar.of(b, store, dens, serifSC)); callAvatar.setContentDescription(Avatar.describe(b)); }
        callName.setText(CallService.botName);
        String st = !CallService.active ? "Call ended" : CallService.muted ? "Muted" : CallService.label(CallService.state) + (CallService.state == CallService.State.LISTENING || CallService.state == CallService.State.THINKING ? "\u2026" : "");
        callStatus.setText(st);
        callStatus.setContentDescription("Call status: " + st);
        callBrain.setText(CallService.brain.isEmpty() ? "Source Cloud first, then free models, with the tablet as fallback" : "Answered by: " + CallService.brain);
        callHeard.setText(CallService.heard.isEmpty() ? "You: \u2026" : "You: " + CallService.heard);
        callSaid.setText(CallService.said.isEmpty() ? CallService.botName + ": \u2026" : CallService.botName + ": " + CallService.said);
        callMute.setText(CallService.muted ? "Unmute" : "Mute");
        callMute.setContentDescription(CallService.muted ? "Unmute the microphone" : "Mute the microphone");
    }

    /** Lock covers everything (dialogs closed, Helper bubble hidden) until the code is right. Screenshots stay unrestricted. */
    private void showLock() {
        for (AlertDialog d : new ArrayList<>(dialogs)) try { d.dismiss(); } catch (Exception ignored) {}
        dialogs.clear();
        android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(lock.getWindowToken(), 0);
        if (callView != null) callView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);   // v0.7.2: call text stays hidden while locked
        if (floats != null) floats.setLocked(true);   // v0.7.3: floating windows hide whenever the app locks
        HelperService.setAppLocked(true);   // v0.7.4: the helper bubble hides while SourceBots shows its lock
        lock.reset();
        lock.setVisibility(View.VISIBLE);
        lock.bringToFront();
        locked = true;
        lock.announceForAccessibility("SourceBots is locked. Enter your code.");
    }

    private void hideLock() {
        lock.setVisibility(View.GONE);
        if (callView != null) callView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        if (floats != null) floats.setLocked(false);
        HelperService.setAppLocked(false);
        locked = false;
    }

    /** v0.8.9: an intent arriving while this process is already unlocked runs right away; only a locked process shows the code. */
    private void lockOrRun() { if (LockSession.isUnlocked()) unlocked(); else showLock(); }

    private void unlocked() {
        LockSession.markUnlocked();
        hideLock();
        unlockedCall();
        offerShare();
        offerHandoff();
        offerAssist();
        refreshWidget();
        pinShortcuts();
        String sb = pendingSchedBot;
        pendingSchedBot = null;
        if (pendingPayments) { pendingPayments = false; new PayUi(this).show(); }
        if (sb != null) { Store.Bot b = store.bot(sb); if (b != null) openBot(b); }
        String id = pendingReminder;
        pendingReminder = null;
        if (id == null) return;
        for (JSONObject r : Biz.list(biz.reminders)) if (r.optString("id").equals(id)) {
            if (!r.optString("channel").isEmpty()) open(Compose.intentFor(biz, r.optString("channel"), r.optString("to"), r.optString("text")), r.optString("channel") + " contact");
            else { bizTab = "Reminders"; show("business"); }
        }
    }

    // ===== Frame: header, divider, bot strip, content, starter chips, input row (Great Source AI layout) =====

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(new Backdrop(th, Backdrop.Kind.PLAIN, dens, null));

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(th.headerBg);
        bar.setPadding(dp(8), dp(2), dp(2), dp(2));
        LinearLayout logo = new LinearLayout(this);
        logo.setGravity(Gravity.CENTER_VERTICAL);
        logo.addView(hexagramView());
        logo.addView(logoView(28));
        logo.addView(hexagramView());
        logo.setContentDescription("SourceBots");
        logo.setFocusable(true);
        bar.addView(logo, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        sidebarToggle = pill("\u276E\u276E", false);
        sidebarToggle.setOnClickListener(v -> setSidebar(sidebar.getVisibility() != View.VISIBLE));
        // v0.8.4: the past-messages toggle lives in the bottom bar (SourceSuiteUi.historyBar), not the header
        bar.addView(barButton(R.drawable.ic_bots, "Your bots", v -> show("bots")));
        bar.addView(barButton(R.drawable.ic_store, "Business: customers, stock, orders, invoices, reminders, money", v -> show("business")));
        bar.addView(barButton(R.drawable.ic_tasks, "Tasks", v -> { taskBot = null; show("tasks"); }));
        bar.addView(barButton(th.night ? R.drawable.ic_sun : R.drawable.ic_moon, th.night ? "Switch to day mode" : "Switch to night mode", v -> toggleTheme()));
        bar.addView(barButton(R.drawable.ic_more, "More", this::showOverflow));
        bar.addView(barButton(R.drawable.ic_gear, "Settings", v -> showSettings()));
        bar.addView(barButton(R.drawable.ic_lock, "Lock now. SourceBots asks for your code again.", v -> lockNow()));   // v0.8.11
        root.addView(bar);

        View line = new View(this);
        line.setBackground(new Sacred.Art(Sacred.Kind.DIVIDER, 1f, Sacred.Place.CENTER, 1f, dens, 1f, th.divider));
        line.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(9)));

        // v0.9.1: always-visible Stop bar while a bot acts alone
        autonomyBar = new LinearLayout(this);
        autonomyBar.setOrientation(LinearLayout.HORIZONTAL);
        autonomyBar.setGravity(Gravity.CENTER_VERTICAL);
        autonomyBar.setBackgroundColor(c("#9E1B1B"));
        autonomyBar.setPadding(dp(10), dp(5), dp(6), dp(5));
        autonomyBar.setVisibility(View.GONE);
        autonomyText = new TextView(this);
        autonomyText.setTextColor(Color.WHITE);
        autonomyText.setTextSize(13);
        autonomyText.setSingleLine(true);
        autonomyText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        autonomyBar.addView(autonomyText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button stopAllBtn = new Button(this);
        stopAllBtn.setText("STOP");
        stopAllBtn.setAllCaps(true);
        stopAllBtn.setTextColor(Color.WHITE);
        stopAllBtn.setContentDescription("Stop all bot actions now");
        GradientDrawable stopBg = new GradientDrawable();
        stopBg.setColor(c("#C62828"));
        stopBg.setCornerRadius(dp(12));
        stopBg.setStroke(dp(1), Color.WHITE);
        stopAllBtn.setBackground(stopBg);
        stopAllBtn.setOnClickListener(v -> { haptic(v); stopAutonomy("Stopped by you"); });
        autonomyBar.addView(stopAllBtn, new LinearLayout.LayoutParams(dp(82), dp(40)));
        root.addView(autonomyBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout strip = new LinearLayout(this);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setBackgroundColor(th.headerBg);
        strip.setPadding(dp(4), dp(2), dp(4), dp(4));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        botRow = new LinearLayout(this);
        botRow.setGravity(Gravity.CENTER_VERTICAL);
        hs.addView(botRow);
        strip.addView(hs, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView plus = pill("+", true);
        plus.setTextSize(17);
        plus.setContentDescription("Create a bot");
        plus.setOnClickListener(v -> { haptic(v); editBot(null); });
        strip.addView(plus, pillParams());
        brainPill = pill("", false);
        brainPill.setOnClickListener(v -> { haptic(v); cycleBrain(); });   // v0.7.1: one tap switches the brain
        brainPill.setOnLongClickListener(v -> { showSettings(); return true; });
        strip.addView(brainPill, pillParams());
        root.addView(strip);

        // v0.6: left sidebar of bots (tablet layout) + the selected bot's chat/project on the right
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        sidebar = new LinearLayout(this);
        sidebar.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable sbBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                th.night ? new int[]{c("#D90E1F19"), c("#E607120E")} : new int[]{c("#EBFFFFFF"), c("#E6E3EEE9")});   // same card look as the lock screen
        sbBg.setStroke(dp(1), th.fieldStroke);
        sidebar.setBackground(sbBg);
        sidebarList = new LinearLayout(this);
        sidebarList.setOrientation(LinearLayout.VERTICAL);
        sidebarList.setPadding(dp(8), dp(8), dp(8), dp(8));
        ScrollView sbScroll = new ScrollView(this);
        sbScroll.addView(sidebarList);
        // v0.8.1: expand the bot list to full screen and back
        final TextView sbFullBtn = pill("⤢ Full screen", false);
        sbFullBtn.setContentDescription("Expand the bot list to full screen");
        sbFullBtn.setOnClickListener(v -> {
            sbFull = !sbFull;
            sidebar.setLayoutParams(sbFull ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    : new LinearLayout.LayoutParams(dp(250), ViewGroup.LayoutParams.MATCH_PARENT));
            if (rightColRef != null) rightColRef.setVisibility(sbFull ? View.GONE : View.VISIBLE);
            sbFullBtn.setText(sbFull ? "⤡ Collapse" : "⤢ Full screen");
            sbFullBtn.setContentDescription(sbFull ? "Collapse the bot list back to the side" : "Expand the bot list to full screen");
        });
        LinearLayout.LayoutParams sbFullLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbFullLp.setMargins(dp(8), dp(8), dp(8), 0);
        LinearLayout sbTop = new LinearLayout(this);
        sbTop.setGravity(Gravity.CENTER_VERTICAL);
        sbTop.addView(sbFullBtn, sbFullLp);
        sbTop.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        LinearLayout.LayoutParams sbXLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbXLp.setMargins(dp(8), dp(8), dp(8), 0);
        sbTop.addView(SourceSuiteUi.closeButton(this, dens, th.dialogAccent, this::closeHistory), sbXLp);   // v0.8.4: ✕ closes past messages
        sidebar.addView(sbTop, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sidebar.addView(sbScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        body.addView(sidebar, new LinearLayout.LayoutParams(dp(250), ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout rightCol = new LinearLayout(this);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        body.addView(rightCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        rightColRef = rightCol;
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        // v0.8.4: bottom past-messages / history bar; opens the bot history full screen, ✕ closes it back to the full-screen chat
        LinearLayout historyBar = SourceSuiteUi.historyBar(this, dens, "\uD83D\uDCDC Past messages", th.dialogAccent, v -> { haptic(v); openHistory(); });
        historyBar.addView(sidebarToggle, pillParams());
        root.addView(historyBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout contentWrap = new FrameLayout(this);
        content = new FrameLayout(this);
        content.setBackground(new Backdrop(th, Backdrop.Kind.CHAT, dens, new AkkadianMotifs()));
        contentWrap.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // swipe in from the left edge to open the sidebar
        edgeSwipe = new View(this);
        edgeSwipe.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        final float[] downX = {0};
        edgeSwipe.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) { downX[0] = e.getRawX(); return true; }
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_MOVE && e.getRawX() - downX[0] > dp(48)) { setSidebar(true); return true; }
            return true;
        });
        contentWrap.addView(edgeSwipe, new FrameLayout.LayoutParams(dp(18), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START));
        rightCol.addView(contentWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        toolsBar = new LinearLayout(this);
        toolsBar.setGravity(Gravity.CENTER_VERTICAL);
        toolsBar.setBackgroundColor(th.inputBarBg);
        toolsBar.setPadding(dp(6), dp(4), dp(6), 0);
        HorizontalScrollView ts = new HorizontalScrollView(this);
        ts.setHorizontalScrollBarEnabled(false);
        chipsRow = new LinearLayout(this);
        ts.addView(chipsRow);
        toolsBar.addView(ts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        rightCol.addView(toolsBar);

        inputBar = new LinearLayout(this);
        inputBar.setGravity(Gravity.CENTER_VERTICAL);
        inputBar.setBackgroundColor(th.inputBarBg);
        inputBar.setPadding(dp(8), dp(6), dp(8), dp(8));
        input = new EditText(this);
        input.setHintTextColor(th.hint);
        input.setTextColor(th.fieldText);
        input.setMaxLines(5);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setBackground(rounded(th.fieldBg, th.fieldStroke, 14));
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        input.setTextSize(15);
        inputBar.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton call = barButton(R.drawable.ic_call, "Open dialogue: a voice call with this bot", v -> startCall());   // v0.7.2; v0.8.11: barButton gives the one haptic tap (no double tap)
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(36), dp(44));
        cp.leftMargin = dp(2);
        inputBar.addView(call, cp);
        ImageButton mic = barButton(R.drawable.ic_mic, "Voice input", v -> startVoice());
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(dp(36), dp(44));
        mp.leftMargin = dp(2);
        inputBar.addView(mic, mp);
        ImageButton att = barButton(R.drawable.ic_attach, "Attach a file or photo to this chat", v -> pickAttach());
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(dp(36), dp(44));
        ap.leftMargin = dp(2);
        inputBar.addView(att, ap);
        send = goldButton("SEND");
        send.setContentDescription("Send to bot");
        send.setOnClickListener(v -> onSend());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        sp.leftMargin = dp(6);
        inputBar.addView(send, sp);
        rightCol.addView(inputBar);
        setSidebar(prefs.getBoolean("sidebarOpen", getResources().getConfiguration().screenWidthDp >= 600));
        frame = new FrameLayout(this);
        frame.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        floats = new FloatWindows(this);
        frame.addView(floats.layer(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        lock = new AppLock(this, prefs, dens, serifSC, script, this::unlocked);
        frame.addView(lock, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        SourceSuiteUi.frame(frame, dens);   // v0.8.4: detailed luminous border around the main screen
        setContentView(frame);
        SourceSuiteUi.keepAppleFonts(frame);   // v0.8.6: Apple-style humanist sans-serif on every screen
    }

    /** v0.8.4: past messages (bot history) open full screen from the bottom bar. */
    private void openHistory() {
        setSidebar(true);
        sbFull = true;
        sidebar.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (rightColRef != null) rightColRef.setVisibility(View.GONE);
    }

    /** v0.8.4: ✕ closes past messages and returns to the full-screen chat. */
    private void closeHistory() {
        sbFull = false;
        sidebar.setLayoutParams(new LinearLayout.LayoutParams(dp(250), ViewGroup.LayoutParams.MATCH_PARENT));
        if (rightColRef != null) rightColRef.setVisibility(View.VISIBLE);
        setSidebar(false);
    }

    void show(String s) {
        screen = s;
        pruneDeleted();   // v0.8.11: bots deleted through the runtime API leave the app too
        content.removeAllViews();
        renderBotRow();
        brainPill.setText(Brain.label(prefs));
        brainPill.setContentDescription("Brain: " + Brain.label(prefs) + ". Tap to switch, long-press for settings.");
        boolean chat = "chat".equals(s) && current != null;
        toolsBar.setVisibility(chat ? View.VISIBLE : View.GONE);
        inputBar.setVisibility(chat ? View.VISIBLE : View.GONE);
        if ("bots".equals(s)) content.addView(botsView());
        else if ("works".equals(s)) content.addView(worksView());   // v0.7.5
        else if (SettingsPages.ROOT.equals(s)) content.addView(settingsListView());   // v0.8.16
        else if (SettingsPages.isSettingsScreen(s)) content.addView(settingsPageView(SettingsPages.pageId(s)));
        else if ("tasks".equals(s)) content.addView(tasksView());
        else if ("business".equals(s)) content.addView(businessView());
        else if ("schedules".equals(s)) content.addView(sched().screen());
        else if (current == null) content.addView(emptyState());
        else content.addView(chatView());
    }

    /** v0.6: show or hide the bot sidebar (expand = full-screen project). Remembered across restarts. */
    private void setSidebar(boolean open) {
        if (sidebar == null) return;
        sidebar.setVisibility(open ? View.VISIBLE : View.GONE);
        edgeSwipe.setVisibility(open ? View.GONE : View.VISIBLE);
        sidebarToggle.setText(open ? "\u276E\u276E" : "\u276F\u276F");
        sidebarToggle.setContentDescription(open ? "Expand: hide the bot list for a full-screen view" : "Collapse: show the bot list");
        if (botRow != null && botRow.getParent() instanceof View) ((View) botRow.getParent()).setVisibility(open ? View.GONE : View.VISIBLE);
        prefs.edit().putBoolean("sidebarOpen", open).apply();
        if (open) renderSidebar();
    }

    private void renderSidebar() {
        if (sidebarList == null || sidebar.getVisibility() != View.VISIBLE) return;
        sidebarList.removeAllViews();
        TextView h = new TextView(this);
        h.setText("Bots (" + store.bots.size() + ")");
        h.setTypeface(SourceSuiteUi.MEDIUM); h.setTextSize(19); h.setTextColor(th.dialogAccent);
        h.setPadding(dp(4), 0, 0, dp(6)); h.setAccessibilityHeading(true);
        sidebarList.addView(h);
        for (final Store.Bot b : store.bots) {
            boolean on = current != null && b.id.equals(current.id) && "chat".equals(screen);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8), dp(6), dp(8), dp(6));
            row.setBackground(on ? goldFill() : rounded(th.night ? c("#66000000") : c("#CCFFFFFF"), th.fieldStroke, 14));
            View av = new View(this);
            av.setBackground(Avatar.of(b, store, dens, serifSC));
            row.addView(av, new LinearLayout.LayoutParams(dp(36), dp(36)));
            LinearLayout txt = new LinearLayout(this);
            txt.setOrientation(LinearLayout.VERTICAL);
            txt.setPadding(dp(10), 0, 0, 0);
            TextView n = new TextView(this);
            n.setText(b.name); n.setTextSize(15); n.setTypeface(Typeface.DEFAULT_BOLD);
            n.setTextColor(on ? Color.BLACK : th.fieldText); n.setSingleLine(true); n.setEllipsize(android.text.TextUtils.TruncateAt.END);
            txt.addView(n);
            String jobLine = !b.job.isEmpty() ? b.job : b.tagline;
            if (!jobLine.isEmpty()) { TextView j = new TextView(this); j.setText(jobLine); j.setTextSize(12); j.setTextColor(on ? Color.DKGRAY : th.meta); j.setSingleLine(true); j.setEllipsize(android.text.TextUtils.TruncateAt.END); txt.addView(j); }
            row.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            boolean working = b.id.equals(workingBot);
            int open = store.openTasks(b.id);
            View dot = new View(this);
            GradientDrawable dg = new GradientDrawable(); dg.setShape(GradientDrawable.OVAL);
            dg.setColor(working ? c("#F5B301") : open > 0 ? c("#2ECC8F") : c("#3CB371"));
            dot.setBackground(dg);
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dp(10), dp(10)); dl.leftMargin = dp(6);
            row.addView(dot, dl);
            row.setContentDescription(b.name + ", " + (working ? "working" : open > 0 ? open + " open tasks" : "ready") + (on ? ", selected" : ""));
            row.setOnClickListener(v -> openBot(b));
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); rl.topMargin = dp(6);
            sidebarList.addView(row, rl);
        }
        Button add = goldButton("\u2726  New bot");
        add.setAllCaps(false);
        add.setOnClickListener(v -> editBot(null));
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)); al.topMargin = dp(12);
        sidebarList.addView(add, al);
        TextView legend = new TextView(this);
        legend.setText("\u25CF ready   \u25CF tasks open   \u25CF working");
        legend.setTextSize(11); legend.setTextColor(th.meta); legend.setPadding(dp(4), dp(8), 0, 0);
        sidebarList.addView(legend);
    }

    private void renderBotRow() {
        renderSidebar();
        botRow.removeAllViews();
        for (final Store.Bot b : store.bots) {
            boolean on = current != null && b.id.equals(current.id) && "chat".equals(screen);
            LinearLayout p = new LinearLayout(this);
            p.setGravity(Gravity.CENTER_VERTICAL);
            p.setPadding(dp(4), 0, dp(10), 0);
            p.setBackground(on ? goldFill() : rounded(th.night ? c("#99000000") : c("#FFFFFFFF"), th.fieldStroke, 15));
            View av = new View(this);
            av.setBackground(Avatar.of(b, store, dens, serifSC));
            p.addView(av, new LinearLayout.LayoutParams(dp(22), dp(22)));
            TextView t = new TextView(this);
            t.setText(b.name.length() > 20 ? b.name.substring(0, 19) + "\u2026" : b.name);
            t.setTextSize(13);
            t.setSingleLine(true);
            t.setPadding(dp(6), 0, 0, 0);
            t.setTextColor(on ? Color.BLACK : (th.night ? c("#FAF7F2") : th.fieldText));
            p.addView(t);
            p.setContentDescription(b.name + (on ? ", open now" : ". Double-tap to chat with this bot."));
            p.setOnClickListener(v -> { haptic(v); openBot(b); });
            botRow.addView(p, pillParams());
        }
    }

    void openBot(Store.Bot b) {
        current = b;
        msgs = store.messages(b.id);
        Sched.clearWaiting(getFilesDir(), b.id);
        prefs.edit().putString("currentBot", b.id).apply();
        input.setText(shareDraft != null ? shareDraft : "");
        if (shareDraft != null) { input.setSelection(input.getText().length()); shareDraft = null; }
        show("chat");
    }

    // ===== Empty state (zero bots on first open) =====

    private View emptyState() {
        LinearLayout ev = new LinearLayout(this);
        ev.setOrientation(LinearLayout.VERTICAL);
        ev.setGravity(Gravity.CENTER);
        ev.setPadding(dp(24), dp(24), dp(24), dp(24));
        FrameLayout seed = new FrameLayout(this);   // v0.8.11 Part 9: SourceSuite vector emblem inside the seed of life
        seed.setBackground(new Sacred.Art(Sacred.Kind.SEED_OF_LIFE, th.night ? 0.20f : 0.28f, Sacred.Place.CENTER, 1f, dens, 1.2f, th.lineRgb));
        seed.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        android.widget.ImageView em = new android.widget.ImageView(this);
        em.setImageResource(R.drawable.ic_suite_emblem);
        em.setElevation(dp(3));
        seed.addView(em, new FrameLayout.LayoutParams(dp(SuiteStyle.EMBLEM_EMPTY_DP), dp(SuiteStyle.EMBLEM_EMPTY_DP), Gravity.CENTER));
        ev.addView(seed, new LinearLayout.LayoutParams(dp(170), dp(170)));
        TextView t = goldText("Your bots live here", script, 40);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(8), dp(8), dp(8), 0);
        ev.addView(t);
        TextView line = new TextView(this);
        line.setText("You have no bots yet. Create one, give it a name, a job and a look, and it will plan, draft and check things for you.");
        line.setTextColor(th.night ? c("#FAF7F2") : th.fieldText);
        line.setTextSize(16);
        line.setGravity(Gravity.CENTER);
        line.setPadding(dp(8), dp(8), dp(8), dp(18));
        ev.addView(line, new LinearLayout.LayoutParams(Math.min(dp(460), getResources().getDisplayMetrics().widthPixels - dp(48)), ViewGroup.LayoutParams.WRAP_CONTENT));
        Button create = goldButton("\u2726  Create a bot");
        create.setTextSize(18);
        create.setContentDescription("Create a bot");
        create.setOnClickListener(v -> { haptic(v); editBot(null); });
        ev.addView(create, new LinearLayout.LayoutParams(dp(240), dp(56)));
        TextView hint = metaText("Starter ideas inside: general tasks, run a business, check on accounts.");
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(12), 0, 0);
        hint.setTextSize(13);
        ev.addView(hint);
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.addView(ev);
        return sv;
    }

    // ===== Chat with the current bot =====

    private View chatView() {
        scroll = new ScrollView(this);
        messageList = new LinearLayout(this);
        messageList.setOrientation(LinearLayout.VERTICAL);
        messageList.setPadding(dp(10), dp(10), dp(10), dp(16));
        scroll.addView(messageList);
        messageList.addView(profileBanner(current));
        if (!current.greeting.isEmpty()) messageList.addView(assistantRow(current.greeting, false));
        for (Store.Msg m : msgs) messageList.addView("user".equals(m.role) ? userRow(m.text) : assistantRow(m.text, true));
        if (current.id.equals(workingBot)) messageList.addView(statusRow(current.name + " is thinking\u2026"));
        input.setHint("Ask " + current.name + "\u2026");
        input.setContentDescription("Message to " + current.name);
        chipsRow.removeAllViews();
        for (final String s : current.starters) {
            if (s.trim().isEmpty()) continue;
            TextView chip = pill(s, false);
            chip.setContentDescription("Starter: " + s + ". Double-tap to put it in the message box.");
            chip.setOnClickListener(v -> { input.setText(s); input.setSelection(s.length()); input.requestFocus(); });
            chipsRow.addView(chip, pillParams());
        }
        toolsBar.setVisibility(chipsRow.getChildCount() > 0 ? View.VISIBLE : View.GONE);
        setBusyUi();
        scrollDown();
        return scroll;
    }

    /** Bot profile header at the top of its chat, drawn in the bot's own card style. */
    private View profileBanner(final Store.Bot b) {
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        int text = styleCard(card, b.card);
        View av = new View(this);
        av.setBackground(Avatar.of(b, store, dens, serifSC));
        av.setContentDescription(Avatar.describe(b));
        card.addView(av, new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(12), 0, dp(6), 0);
        TextView n = new TextView(this);
        n.setText(b.name);
        n.setTypeface(SourceSuiteUi.MEDIUM);   // v0.8.6 Apple-style
        n.setTextSize(22);
        n.setTextColor(text);
        col.addView(n);
        if (!b.tagline.isEmpty()) {
            TextView tg = new TextView(this);
            tg.setText(b.tagline);
            tg.setTextSize(13);
            tg.setTextColor(text);
            tg.setAlpha(0.85f);
            col.addView(tg);
        }
        TextView st = new TextView(this);
        boolean working = b.id.equals(workingBot);
        int open = store.openTasks(b.id);
        st.setText((working ? "\u25CF Working" : "\u25CF Ready") + "  \u00B7  " + open + (open == 1 ? " open task" : " open tasks") + "  \u00B7  " + Brain.label(prefs));
        st.setTextSize(12);
        st.setTextColor(text);
        st.setAlpha(0.8f);
        col.addView(st);
        card.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.VERTICAL);
        TextView edit = pill("Edit", true);
        edit.setContentDescription("Edit " + b.name + ": name, look and instructions");
        edit.setOnClickListener(v -> editBot(b));
        btns.addView(edit, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)));
        TextView tasks = pill("Tasks", false);
        tasks.setContentDescription("Tasks for " + b.name);
        tasks.setOnClickListener(v -> { taskBot = b.id; taskFilter = "All"; show("tasks"); });
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30));
        tp.topMargin = dp(6);
        btns.addView(tasks, tp);
        card.addView(btns);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(4);
        card.setLayoutParams(lp);
        return card;
    }

    private View userRow(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(th.userText);
        tv.setTextSize(15);
        tv.setBackground(bubbleBg(false));
        tv.setPadding(dp(13), dp(9), dp(13), dp(9));
        tv.setLayoutParams(rowParams(true));
        tv.setContentDescription("You said: " + text);
        return tv;
    }

    private View assistantRow(final String text, boolean withMeta) {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        TextView tv = new TextView(this);
        String shown = text.replaceAll("(?im)^\\s*(?:[-*\\u2022]\\s*)?\\**ACTION\\**\\s*:.*$\\n?", "").trim();
        tv.setText(shown.isEmpty() ? "Here is what I propose:" : shown);
        tv.setTextColor(th.asstText);
        tv.setTextSize(15);
        tv.setTextIsSelectable(true);
        tv.setBackground(bubbleBg(true));
        tv.setPadding(dp(13), dp(9), dp(13), dp(9));
        tv.setContentDescription(current.name + " said: " + text);
        outer.addView(tv);
        if (withMeta) {
            for (final String task : taskLines(text)) {
                final TextView chip = pill(hasTask(task) ? "\u2713 In Tasks: " + clip(task, 40) : "+ Task: " + clip(task, 40), false);
                chip.setContentDescription(hasTask(task) ? "Already in Tasks: " + task : "Add to Tasks: " + task);
                chip.setOnClickListener(v -> {
                    if (hasTask(task)) return;
                    haptic(v);
                    Store.Task t = new Store.Task();
                    t.botId = current.id; t.title = task;
                    store.tasks.add(t); store.saveTasks(); notifyTask(t);
                    chip.setText("\u2713 In Tasks: " + clip(task, 40));
                    chip.setContentDescription("Added to Tasks: " + task);
                    chip.announceForAccessibility("Added to Tasks");
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
                lp.topMargin = dp(4);
                outer.addView(chip, lp);
            }
            for (String a : Actions.lines(text)) outer.addView(actionCard(a));
            LinearLayout meta = new LinearLayout(this);
            meta.setGravity(Gravity.CENTER_VERTICAL);
            meta.setPadding(dp(4), dp(3), 0, 0);
            TextView badge = metaText(current.name);
            badge.setBackground(rounded(th.night ? c("#66000000") : c("#CCFFFFFF"), th.fieldStroke, 8));
            badge.setPadding(dp(6), dp(1), dp(6), dp(1));
            meta.addView(badge);
            meta.addView(metaLink("Copy", "Copy this reply", v -> { haptic(v); copy(text); }));
            meta.addView(metaLink("Share", "Share this reply. You choose where it goes.", v -> share(text)));
            meta.addView(metaLink("Speak", "Read this reply aloud", v -> speakAs(current, text)));
            final Store.Bot rb = current;
            meta.addView(metaLink("Pop out", "Open this reply in a floating window", v -> { haptic(v); floats.openText("Reply", shown.isEmpty() ? text : shown, t -> speakAs(rb, t)); }));
            outer.addView(meta);
        }
        outer.setLayoutParams(rowParams(false));
        return outer;
    }

    /** v0.8.11 Part 9: honest in-flight state, a small gold spinner beside the words (shown only while a reply is really running). */
    private View statusRow(String s) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(bubbleBg(true));
        row.setPadding(dp(13), dp(9), dp(15), dp(9));
        android.widget.ProgressBar pb = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
        pb.setIndeterminate(true);
        pb.setIndeterminateTintList(ColorStateList.valueOf(th.asstText));
        pb.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(pb, new LinearLayout.LayoutParams(dp(18), dp(18)));
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextColor(th.asstText);
        tv.setTextSize(14);
        tv.setPadding(dp(10), 0, 0, 0);
        row.addView(tv);
        row.setContentDescription(s);
        row.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        row.setLayoutParams(rowParams(false));
        return row;
    }

    private View systemRow(String text, final Runnable retry) {
        final LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(rounded(th.sysBg, th.sysStroke, 14));
        b.setPadding(dp(13), dp(9), dp(13), dp(9));
        LinearLayout head = new LinearLayout(this);   // v0.8.11 Part 9: crisp vector alert icon on every error
        head.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.ImageView ic = new android.widget.ImageView(this);
        ic.setImageResource(R.drawable.ic_alert);
        ic.setColorFilter(th.sysText);
        ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        head.addView(ic, new LinearLayout.LayoutParams(dp(18), dp(18)));
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(th.sysText);
        tv.setTextSize(14);
        tv.setPadding(dp(8), 0, 0, 0);
        head.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        b.addView(head);
        if (retry != null) {
            TextView r = pill("\u21BB Retry", true);
            r.setContentDescription("Retry");
            r.setOnClickListener(v -> { haptic(v); messageList.removeView(b); retry.run(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
            lp.topMargin = dp(6);
            b.addView(r, lp);
        }
        b.setLayoutParams(rowParams(false));
        return b;
    }

    private void addSystem(String text, Runnable retry) {
        if (messageList == null || !"chat".equals(screen)) { toast(text); return; }
        View v = systemRow(text, retry);
        messageList.addView(v);
        v.announceForAccessibility(text);
        scrollDown();
    }

    private void onSend() {
        if (current == null) { toast("Create a bot first."); return; }
        if (AutonomyEngine.running()) { toast("A bot is still working. Tap STOP first."); return; }
        if (workingBot != null) { toast("A bot is still working"); return; }
        String text = input.getText().toString().trim();
        if (text.isEmpty() && pendingAttach == null) { toast("Type a message, attach a file, or use the microphone."); return; }
        if (SECRET.matcher(text).find() || CARD.matcher(text).find()) {
            addSystem("That looks like a password, PIN, code or card number, so it was not sent or saved. Bots never need those. Remove it and try again.", null);
            return;
        }
        if (pendingAttach != null) {
            String note = ingestAttach(pendingAttach, pendingAttachName, pendingAttachMime, text);
            pendingAttach = null; pendingAttachName = pendingAttachMime = null;
            if (note == null) return;
            text = note;
        }
        input.setText("");
        msgs.add(new Store.Msg("user", text));
        store.saveMessages(current.id, msgs);
        if (threads != null) threads.addTurn(threadSession(current.id), "user", text, System.currentTimeMillis(), "Answer or ask a clarifying question", null);
        messageList.addView(userRow(text));
        ask(current, msgs);
    }

    /** One persistent conversation thread per bot, so summary and pending questions survive restarts. */
    private String threadSession(String botId) {
        String key = "threadSession:" + botId;
        String id = prefs.getString(key, "");
        if (!EcosystemProtocol.isUuid(id)) {
            id = EcosystemProtocol.newId();
            prefs.edit().putString(key, id).apply();
        }
        return id;
    }

    private void ask(final Store.Bot bot, final List<Store.Msg> list) {
        workingBot = bot.id;
        final TextView live = new TextView(this);
        live.setTextColor(th.asstText);
        live.setTextSize(15);
        live.setBackground(bubbleBg(true));
        live.setPadding(dp(13), dp(9), dp(13), dp(9));
        live.setText(bot.name + " is thinking\u2026");
        if ("chat".equals(screen) && bot == current && messageList != null) { messageList.addView(live, rowParams(false)); scrollDown(); }
        setBusyUi();
        final List<Store.Msg> snapshot = new ArrayList<>(list);
        final String goal = Brain.newestUser(snapshot);
        final String records = biz.snapshot();
        final String connections = conns.forBrain();
        final StringBuilder streamed = new StringBuilder();
        bg.execute(() -> {
            String reply = null, err = null;
            try {
                reply = Brain.ask(prefs, bot, snapshot, records, connections, piece -> ui.post(() -> {
                    streamed.append(piece);
                    live.setText(streamed);
                    scrollDown();
                }));
            } catch (Exception e) { err = e.getMessage() == null ? e.toString() : e.getMessage(); }
            final String r = reply, er = err;
            ui.post(() -> {
                workingBot = null;
                if (r != null) {
                    Sched.mergeFromDisk(store, bot.id, list); list.add(new Store.Msg("assistant", r)); store.saveMessages(bot.id, list);
                    if (threads != null) threads.addTurn(threadSession(bot.id), "assistant", r, System.currentTimeMillis(), "Continue the task or hand off an IdeaBrief", null);
                    if (!Brain.lastBrain.isEmpty()) toast("Answered by: " + Brain.lastBrain);
                }
                if (er != null) reportIssue("MODEL_REPLY", er, "chat");
                if ("chat".equals(screen) && bot == current) {
                    show("chat");
                    if (er != null) addSystem(er, () -> ask(bot, list));
                    else if (messageList != null) messageList.announceForAccessibility(bot.name + " answered");
                } else {
                    setBusyUi();
                    toast(er != null ? bot.name + ": " + er : bot.name + " answered");
                }
                if (r != null && er == null) startAutonomy(bot, goal, r);
            });
        });
    }

    private void setBusyUi() {
        boolean busy = workingBot != null || AutonomyEngine.running();
        renderSidebar();
        send.setEnabled(!busy);
        send.setAlpha(busy ? 0.5f : 1f);
    }

    static List<String> taskLines(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("(?im)^\\s*(?:[-*\\u2022]\\s*)?\\**TASK\\**\\s*:\\s*(.+?)\\s*$").matcher(text);
        while (m.find() && out.size() < 8) { String t = m.group(1).replaceAll("\\*+$", "").trim(); if (!t.isEmpty()) out.add(t); }
        return out;
    }

    private boolean hasTask(String title) {
        for (Store.Task t : store.tasks) if (current != null && current.id.equals(t.botId) && t.title.equals(title)) return true;
        return false;
    }

    // ===== Bots gallery =====

    /** v0.7.5: More → What works and what's not yet. A scrollable page of built / doable / declined items, each with its Android API. */
    private View worksView() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(8), dp(16), dp(28));
        sv.addView(col);
        TextView title = new TextView(this);
        title.setText("What works and what's not yet");
        title.setTypeface(SourceSuiteUi.MEDIUM);   // v0.8.6 Apple-style
        title.setTextSize(22);
        title.setTextColor(th.dialogAccent);
        title.setAccessibilityHeading(true);
        title.setPadding(0, dp(4), 0, dp(8));
        col.addView(title);
        TextView intro = metaText(FeatureList.intro());
        intro.setTextSize(14);
        intro.setPadding(0, 0, 0, dp(8));
        col.addView(intro);
        int body = th.night ? c("#FAF7F2") : th.fieldText;
        int apiC = th.night ? c("#A9B8B2") : th.meta;
        for (String st : new String[]{ FeatureList.BUILT, FeatureList.DOABLE, FeatureList.DECLINED }) {
            section(col, FeatureList.heading(st));
            TextView hn = metaText(FeatureList.headingNote(st));
            hn.setTextSize(13);
            hn.setPadding(0, dp(6), 0, dp(6));
            col.addView(hn);
            for (FeatureList.Item it : FeatureList.ALL) {
                if (!st.equals(it.status)) continue;
                TextView name = new TextView(this);
                name.setText(it.name);
                name.setTextSize(15);
                name.setTypeface(Typeface.DEFAULT_BOLD);
                name.setTextColor(body);
                name.setPadding(0, dp(10), 0, 0);
                col.addView(name);
                TextView note = new TextView(this);
                note.setText(it.note);
                note.setTextSize(14);
                note.setTextColor(body);
                note.setLineSpacing(dp(2), 1f);
                col.addView(note);
                TextView ap = new TextView(this);
                ap.setText("Android: " + it.api);
                ap.setTextSize(12);
                ap.setTextColor(apiC);
                ap.setPadding(0, dp(2), 0, dp(4));
                col.addView(ap);
            }
        }
        return sv;
    }

    private View botsView() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(12), dp(4), dp(12), dp(20));
        sv.addView(col);
        section(col, "Your bots" + (store.bots.isEmpty() ? "" : "  (" + store.bots.size() + ")"));
        TextView sub = metaText(store.bots.isEmpty() ? "No bots yet." : "Tap a bot to chat. Tap Edit on its card to change its name, picture, colour or card style.");
        sub.setTextSize(13);
        sub.setPadding(0, dp(4), 0, dp(8));
        col.addView(sub);
        int cols = getResources().getConfiguration().screenWidthDp >= 600 ? 3 : 2;
        List<View> cards = new ArrayList<>();
        for (Store.Bot b : store.bots) cards.add(botCard(b));
        cards.add(createCard());
        LinearLayout row = null;
        for (int i = 0; i < cards.size(); i++) {
            if (i % cols == 0) { row = new LinearLayout(this); col.addView(row); }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            lp.setMargins(dp(4), dp(4), dp(4), dp(4));
            row.addView(cards.get(i), lp);
        }
        if (row != null) for (int k = row.getChildCount(); k < cols; k++) row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        BotRuntime rt = RuntimeHost.runtime;   // v0.8.11: bots created through the runtime API are listed too
        if (rt != null) {
            RuntimeHost.sync(store.bots);
            List<BotRuntime.Bot> api = new ArrayList<>();
            for (BotRuntime.Bot rb : rt.list()) if (store.bot(rb.id) == null) api.add(rb);
            if (!api.isEmpty()) {
                section(col, "Created through the runtime API  (" + api.size() + ")");
                TextView s2 = metaText("Bots another app on this tablet made on " + RuntimeHost.endpoint() + ". Tap Transcript to read one, or Delete to remove it.");
                s2.setTextSize(13);
                s2.setPadding(0, dp(4), 0, dp(4));
                col.addView(s2);
                for (BotRuntime.Bot rb : api) col.addView(runtimeBotRow(rb));
            }
        } else col.addView(metaText("Bot runtime starting\u2026"));
        addBtn(col, "Bot runtime panel\u2026", v -> showRuntimePanel());
        section(col, "Not yet");
        TextView ny = new TextView(this);
        ny.setText(NOT_YET);
        ny.setTextColor(th.night ? c("#FAF7F2") : th.fieldText);
        ny.setTextSize(14);
        ny.setLineSpacing(dp(2), 1f);
        ny.setPadding(0, dp(6), 0, dp(8));
        col.addView(ny);
        addBtn(col, "What works and what's not yet", v -> show("works"));
        return sv;
    }

    private View botCard(final Store.Bot b) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(10), dp(14), dp(10), dp(10));
        int text = styleCard(card, b.card);
        View av = new View(this);
        av.setBackground(Avatar.of(b, store, dens, serifSC));
        av.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(av, new LinearLayout.LayoutParams(dp(64), dp(64)));
        TextView n = new TextView(this);
        n.setText(b.name);
        n.setTypeface(SourceSuiteUi.MEDIUM);   // v0.8.6 Apple-style
        n.setTextSize(20);
        n.setSingleLine(true);
        n.setGravity(Gravity.CENTER);
        n.setTextColor(text);
        n.setPadding(0, dp(6), 0, 0);
        card.addView(n);
        TextView tg = new TextView(this);
        tg.setText(b.tagline.isEmpty() ? " " : b.tagline);
        tg.setTextSize(13);
        tg.setMaxLines(2);
        tg.setMinLines(2);
        tg.setGravity(Gravity.CENTER);
        tg.setTextColor(text);
        tg.setAlpha(0.85f);
        card.addView(tg);
        int open = store.openTasks(b.id);
        int count = store.messages(b.id).size();
        boolean working = b.id.equals(workingBot);
        TextView st = new TextView(this);
        st.setText((working ? "\u25CF Working" : "\u25CF Ready") + "  \u00B7  " + open + " open  \u00B7  " + count + " msgs");
        st.setTextSize(11);
        st.setGravity(Gravity.CENTER);
        st.setTextColor(text);
        st.setAlpha(0.8f);
        st.setPadding(0, dp(6), 0, dp(6));
        card.addView(st);
        LinearLayout acts = new LinearLayout(this);   // v0.8.11: Edit and Delete side by side
        acts.setGravity(Gravity.CENTER);
        TextView edit = pill("Edit", false);
        edit.setContentDescription("Edit " + b.name);
        edit.setOnClickListener(v -> { haptic(v); editBot(b); });
        acts.addView(edit, new LinearLayout.LayoutParams(dp(80), dp(30)));
        TextView del = pill("Delete", false);
        del.setContentDescription("Delete " + b.name + ". Asks you to confirm first.");
        del.setOnClickListener(v -> { haptic(v); confirmDeleteBot(b.id, b.name); });
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dp(80), dp(30));
        dl.leftMargin = dp(6);
        acts.addView(del, dl);
        card.addView(acts);
        card.setContentDescription(b.name + ". " + b.tagline + ". " + (working ? "Working. " : "Ready. ") + open + " open tasks. Double-tap to chat.");
        card.setOnClickListener(v -> { haptic(v); openBot(b); });
        return card;
    }

    private View createCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(10), dp(14), dp(10), dp(14));
        card.setBackground(GoldTrim.pressable(dens, new int[]{th.night ? c("#66000000") : c("#99FFFFFF")}, SuiteStyle.RADIUS_CARD, SuiteStyle.TRIM_DP));   // v0.8.6 rounded card, gold trim
        TextView plus = goldText("+", serifSC, 44);
        plus.setGravity(Gravity.CENTER);
        card.addView(plus);
        TextView t = new TextView(this);
        t.setText("Create a bot");
        t.setTypeface(SourceSuiteUi.MEDIUM);   // v0.8.6 Apple-style
        t.setTextSize(19);
        t.setTextColor(th.dialogAccent);
        t.setGravity(Gravity.CENTER);
        card.addView(t);
        card.setContentDescription("Create a bot");
        card.setOnClickListener(v -> { haptic(v); editBot(null); });
        card.setMinimumHeight(dp(200));
        return card;
    }

    /** Card styles a bot can wear. Returns the text colour that reads on it. */
    private int styleCard(final View card, String style) {
        final float r = dp(SuiteStyle.RADIUS_CARD);   // v0.8.6: 20 dp Apple-style cards
        if ("night".equals(style)) {
            card.setBackground(new Backdrop(Theme.get(true), Backdrop.Kind.PLAIN, dens, null));
            card.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r); }
            });
            card.setClipToOutline(true);
            card.setForeground(new GoldTrim(dens, new int[]{Color.TRANSPARENT}, SuiteStyle.RADIUS_CARD, SuiteStyle.TRIM_DP));
            return c("#E6CB8A");
        }
        if ("parchment".equals(style)) {
            card.setBackground(new GoldTrim(dens, new int[]{c("#FFFFFF"), c("#FAF7F2")}, SuiteStyle.RADIUS_CARD, SuiteStyle.TRIM_DP));
            return c("#2A1A04");
        }
        if ("outline".equals(style)) {
            card.setBackground(rounded(th.night ? c("#99000000") : c("#E6FFFFFF"), c(GOLD), SuiteStyle.RADIUS_CARD));
            return th.night ? c("#FAF7F2") : th.fieldText;
        }
        card.setBackground(new GoldTrim(dens, new int[]{c("#E0C07A"), c("#E6CB8A")}, SuiteStyle.RADIUS_CARD, SuiteStyle.TRIM_DP));
        return c("#2A1A04");
    }

    // ===== Tasks (all bots, filter by status) =====

    private View tasksView() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(12), dp(4), dp(12), dp(20));
        sv.addView(col);
        final Store.Bot only = taskBot == null ? null : store.bot(taskBot);
        section(col, only == null ? "Tasks" : "Tasks \u00B7 " + only.name);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout filters = new LinearLayout(this);
        filters.setPadding(0, dp(8), 0, dp(4));
        hs.addView(filters);
        List<String> names = new ArrayList<>();
        names.add("All");
        Collections.addAll(names, Store.STATUSES);
        for (final String f : names) {
            int n = 0;
            for (Store.Task t : store.tasks) if ((only == null || only.id.equals(t.botId)) && ("All".equals(f) || f.equals(t.status))) n++;
            TextView p = pill(f + "  " + n, f.equals(taskFilter));
            p.setContentDescription(f + ", " + n + " tasks" + (f.equals(taskFilter) ? ", selected" : ". Double-tap to show these."));
            p.setOnClickListener(v -> { taskFilter = f; show("tasks"); });
            filters.addView(p, pillParams());
        }
        if (only != null) {
            TextView x = pill("All bots \u2715", false);
            x.setContentDescription("Show tasks from all bots");
            x.setOnClickListener(v -> { taskBot = null; show("tasks"); });
            filters.addView(x, pillParams());
        }
        col.addView(hs);
        Button add = goldButton("+ Add a task");
        add.setAllCaps(false);
        add.setContentDescription("Add a task");
        add.setOnClickListener(v -> addTaskDialog(only));
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42));
        ap.topMargin = dp(6); ap.bottomMargin = dp(6);
        col.addView(add, ap);
        if (store.bots.isEmpty()) { add.setEnabled(false); add.setAlpha(0.5f); }
        List<Store.Task> list = new ArrayList<>();
        for (Store.Task t : store.tasks) if ((only == null || only.id.equals(t.botId)) && ("All".equals(taskFilter) || taskFilter.equals(t.status))) list.add(t);
        Collections.sort(list, (a, b) -> Long.compare(b.updated, a.updated));
        if (list.isEmpty()) {
            TextView e = new TextView(this);
            e.setText(store.bots.isEmpty() ? "No tasks yet. Create a bot first." : "No tasks here yet. Bots suggest tasks in their replies; tap \u201C+ Task\u201D under a reply to keep one, or add your own above.");
            e.setTextColor(th.night ? c("#FAF7F2") : th.fieldText);
            e.setTextSize(15);
            e.setPadding(dp(4), dp(16), dp(4), 0);
            col.addView(e);
        }
        for (Store.Task t : list) col.addView(taskRow(t));
        return sv;
    }

    private View taskRow(final Store.Task t) {
        final Store.Bot b = store.bot(t.botId);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(10), dp(10), dp(10));
        row.setBackground(rounded(th.night ? c("#99000000") : c("#E6FFFFFF"), th.fieldStroke, 14));
        View av = new View(this);
        if (b != null) av.setBackground(Avatar.of(b, store, dens, serifSC));
        av.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(av, new LinearLayout.LayoutParams(dp(34), dp(34)));
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(dp(10), 0, dp(8), 0);
        TextView title = new TextView(this);
        title.setText(t.title);
        title.setTextSize(15);
        title.setTextColor(th.night ? Color.WHITE : th.fieldText);
        if ("Done".equals(t.status)) title.setAlpha(0.6f);
        mid.addView(title);
        mid.addView(metaText((b == null ? "Removed bot" : b.name) + "  \u00B7  " + DateUtils.getRelativeTimeSpanString(t.updated, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)));
        row.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView st = statusPill(t.status);
        st.setContentDescription("Status: " + t.status + ". Double-tap to change.");
        st.setOnClickListener(v -> pickStatus(t));
        row.addView(st, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));
        row.setContentDescription(t.title + ". " + (b == null ? "" : b.name + ". ") + "Status " + t.status + ". Double-tap for options.");
        row.setOnClickListener(v -> taskMenu(t, v));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        row.setLayoutParams(lp);
        return row;
    }

    private TextView statusPill(String s) {
        if ("In progress".equals(s)) return pill("\u25D0 In progress", true);
        TextView p = pill("Needs you".equals(s) ? "\u25CF Needs you" : "Done".equals(s) ? "\u2713 Done" : "\u25CB To do", false);
        if ("Needs you".equals(s)) { p.setTextColor(th.sysText); p.setBackground(rounded(th.sysBg, th.sysStroke, 15)); }
        if ("Done".equals(s)) p.setAlpha(0.75f);
        return p;
    }

    private void pickStatus(final Store.Task t) {
        int sel = 0;
        for (int i = 0; i < Store.STATUSES.length; i++) if (Store.STATUSES[i].equals(t.status)) sel = i;
        final AlertDialog[] d = new AlertDialog[1];
        d[0] = showThemed(themedDialog("Status").setSingleChoiceItems(Store.STATUSES, sel, (x, which) -> {
            t.status = Store.STATUSES[which]; t.updated = System.currentTimeMillis(); store.saveTasks(); notifyTask(t); d[0].dismiss(); show("tasks");
        }).setNegativeButton("Cancel", null));
    }

    private void taskMenu(final Store.Task t, View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, 1, 0, "Change status");
        if (store.bot(t.botId) != null) pm.getMenu().add(0, 2, 0, "Open this bot's chat");
        pm.getMenu().add(0, 3, 0, "Remove this task");
        pm.setOnMenuItemClickListener(it -> {
            if (it.getItemId() == 1) pickStatus(t);
            else if (it.getItemId() == 2) openBot(store.bot(t.botId));
            else showThemed(themedDialog("Remove task?").setView(dialogText("\u201C" + t.title + "\u201D will be removed from Tasks. This only affects this app."))
                        .setPositiveButton("Remove", (x, y) -> { store.tasks.remove(t); store.saveTasks(); show("tasks"); })
                        .setNegativeButton("Keep", null));
            return true;
        });
        pm.show();
    }

    private void addTaskDialog(Store.Bot only) {
        if (store.bots.isEmpty()) return;
        LinearLayout box = dialogBox();
        final EditText title = field(box, "Task", "", false);
        label(box, "Which bot");
        final RadioGroup rg = new RadioGroup(this);
        Store.Bot pre = only != null ? only : current;
        for (int i = 0; i < store.bots.size(); i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(1000 + i);
            rb.setText(store.bots.get(i).name);
            rb.setTextColor(th.dialogText);
            rb.setButtonTintList(ColorStateList.valueOf(c(GOLD)));
            rg.addView(rb);
            if (pre != null && pre.id.equals(store.bots.get(i).id)) rg.check(1000 + i);
        }
        if (rg.getCheckedRadioButtonId() == -1) rg.check(1000);
        box.addView(rg);
        showThemed(themedDialog("Add a task").setView(wrap(box)).setPositiveButton("Add", (x, y) -> {
            String s = title.getText().toString().trim();
            if (s.isEmpty()) { toast("Type the task first"); return; }
            Store.Task t = new Store.Task();
            t.title = s;
            t.botId = store.bots.get(rg.getCheckedRadioButtonId() - 1000).id;
            store.tasks.add(t); store.saveTasks(); notifyTask(t); show("tasks");
        }).setNegativeButton("Cancel", null));
    }

    // ===== Create / edit a bot: starter ideas, picture, colour, card style, name, instructions =====

    private void editBot(final Store.Bot existing) {
        final boolean create = existing == null;
        editing = create ? new Store.Bot() : existing.copy();
        if (create) { editing.glyph = "initial"; editing.color = "gold"; editing.card = "gilded"; }
        LinearLayout box = dialogBox();
        final EditText[] f = new EditText[5];
        if (create) {
            section(box, "Start from (optional)");
            LinearLayout chips = new LinearLayout(this);
            chips.setOrientation(LinearLayout.VERTICAL);
            for (int i = 0; i < Templates.NAMES.length; i++) {
                final int k = i;
                TextView chip = pill(Templates.NAMES[i], false);
                chip.setContentDescription("Starter idea: " + Templates.NAMES[i] + ". Double-tap to fill in the form.");
                chip.setOnClickListener(v -> {
                    Templates.apply(k, editing);
                    f[0].setText(editing.name); f[1].setText(editing.tagline); f[2].setText(editing.instructions);
                    f[3].setText(editing.greeting); f[4].setText(join(editing.starters));
                    refreshLook();
                    v.announceForAccessibility(Templates.NAMES[k] + " filled in. You can change anything.");
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
                lp.topMargin = dp(6);
                chips.addView(chip, lp);
            }
            box.addView(chips);
        }
        section(box, "Look");
        lookBox = new LinearLayout(this);
        lookBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(lookBox);
        section(box, "About");
        f[0] = field(box, "Name", editing.name, false);
        f[1] = field(box, "Tagline (one line on its card)", editing.tagline, false);
        f[2] = field(box, "Instructions (what this bot does)", editing.instructions, false);
        f[3] = field(box, "Greeting (its first message)", editing.greeting, false);
        f[4] = field(box, "Starter prompts (one per line)", join(editing.starters), false);
        for (int i = 2; i < 5; i++) { f[i].setSingleLine(false); f[i].setMinLines(2); f[i].setMaxLines(8); }
        section(box, "Profile");
        final EditText jobF = field(box, "Job", editing.job, false);
        final EditText descF = field(box, "Description", editing.description, false);
        descF.setSingleLine(false); descF.setMinLines(2); descF.setMaxLines(6);
        label(box, "Personality");
        final TextView persT = dialogTextSmall("");
        box.addView(persT);
        final Runnable persShow = () -> { Personalities.P pp = Personalities.get(editing.personality); persT.setText(pp == null ? "None chosen" : pp.name + " \u2014 " + pp.line); };
        persShow.run();
        addBtn(box, "Choose a personality\u2026", v -> pickPersonality(persShow));
        final EditText persF = field(box, "Custom personality (your own words, optional)", editing.personalityCustom, false);
        persF.setSingleLine(false); persF.setMinLines(2); persF.setMaxLines(6);
        label(box, "Voice");
        final TextView voiceT = dialogTextSmall("");
        box.addView(voiceT);
        final Runnable voiceShow = () -> voiceT.setText((editing.voice.isEmpty() ? "Tablet default voice" : editing.voice) + String.format(Locale.US, "  \u00B7  pitch %.1f  \u00B7  speed %.1f", editing.pitch, editing.rate));
        voiceShow.run();
        addBtn(box, "Voice, pitch and speed\u2026", v -> pickVoice(voiceShow));
        f[0].addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(android.text.Editable s) { if (editing == null) return; editing.name = s.toString(); if ("initial".equals(editing.glyph) && editing.photo == null) refreshLook(); }
        });
        section(box, "Brain");
        final RadioGroup botBrain = brainPicker(prefs.getString("brainMode:" + editing.id, ""), true);
        box.addView(botBrain);
        box.addView(dialogTextSmall("Bots can email, post, buy and delete for you through Connections. Buy always asks first. Delete asks first and re-authenticates with your app lock code. Connections that use a saved login or card also ask for the app lock code before reading it."));
        if (create) { section(box, "Schedules"); box.addView(dialogTextSmall("Save this bot first, then open its Edit page to give it schedules.")); }
        else sched().botSection(box, existing);
        refreshLook();
        AlertDialog.Builder bld = themedDialog(create ? "Create a bot" : "Edit " + existing.name).setView(wrap(box))
                .setPositiveButton(create ? "Create" : "Save", null).setNegativeButton("Cancel", null);
        if (!create) bld.setNeutralButton("Remove bot", null);
        final AlertDialog d = showThemed(bld);
        if (create && shareDraft != null) d.setOnDismissListener(x -> { dialogs.remove(d); ui.post(() -> shareDraft = null); });   // cancelled: drop the shared draft
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = f[0].getText().toString().trim();
            if (name.isEmpty()) { f[0].setError("Give your bot a name"); f[0].requestFocus(); return; }
            if (name.length() > 30) { f[0].setError("30 letters at most"); f[0].requestFocus(); return; }
            editing.name = name;
            editing.tagline = f[1].getText().toString().trim();
            editing.instructions = f[2].getText().toString().trim();
            editing.greeting = f[3].getText().toString().trim();
            editing.job = jobF.getText().toString().trim();
            editing.description = descF.getText().toString().trim();
            editing.personalityCustom = persF.getText().toString().trim();
            editing.starters.clear();
            for (String s : f[4].getText().toString().split("\n")) if (!s.trim().isEmpty()) editing.starters.add(s.trim());
            Store.Bot done = editing;
            int bsel = botBrain.getCheckedRadioButtonId();
            prefs.edit().putString("brainMode:" + done.id, bsel >= 3000 ? Brain.MODES[bsel - 3000] : "").apply();
            editing = null;
            d.dismiss();
            if (create) { store.bots.add(done); store.saveBots(); openBot(done); toast(name + " is ready"); }
            else {
                int i = store.bots.indexOf(existing);
                if (i >= 0) store.bots.set(i, done);
                if (current == existing) current = done;
                store.saveBots(); show(screen); toast("Saved");
            }
        });
        if (!create) d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> confirmRemoveBot(existing, d));
    }

    /** v0.9.0: removing a bot from the editor asks once, then re-authenticates with the app lock code. */
    private void confirmRemoveBot(final Store.Bot b, final AlertDialog editor) {
        showThemed(themedDialog("Remove " + b.name + "?").setView(dialogText("This removes " + b.name + ", its chat, its tasks and its scheduled wake-ups. It cannot be undone."))
                .setPositiveButton("Continue", (x, y) -> reauthAndRun("Confirm removal", "Enter your app lock code to remove " + b.name + ".", () -> {
                    conns.log("DELETE", null, "Bot " + b.name + ", its chat and its tasks", "Removed after confirmation and app lock re-authentication.", true);
                    store.bots.remove(b);
                    Sched.deleteForBot(this, b.id);
                    List<Store.Task> keep = new ArrayList<>();
                    for (Store.Task t : store.tasks) if (!b.id.equals(t.botId)) keep.add(t);
                    store.tasks.clear(); store.tasks.addAll(keep); store.saveTasks();
                    store.saveMessages(b.id, new ArrayList<Store.Msg>());
                    store.saveBots();
                    editing = null;
                    editor.dismiss();
                    current = store.bots.isEmpty() ? null : store.bots.get(0);
                    msgs = current == null ? new ArrayList<Store.Msg>() : store.messages(current.id);
                    show("chat");
                }))
                .setNegativeButton("Cancel", null));
    }

    private void refreshLook() {
        if (lookBox == null || editing == null) return;
        lookBox.removeAllViews();
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(0, dp(8), 0, dp(4));
        editPreview = new View(this);
        editPreview.setBackground(Avatar.of(editing, store, dens, serifSC));
        editPreview.setContentDescription("Preview. " + Avatar.describe(editing));
        top.addView(editPreview, new LinearLayout.LayoutParams(dp(72), dp(72)));
        LinearLayout pb = new LinearLayout(this);
        pb.setOrientation(LinearLayout.VERTICAL);
        pb.setPadding(dp(12), 0, 0, 0);
        Button photo = goldButton(editing.photo == null ? "Use a photo" : "Change photo");
        photo.setAllCaps(false);
        photo.setContentDescription("Pick a photo from your gallery for this bot's picture");
        photo.setOnClickListener(v -> pickPhoto());
        pb.addView(photo, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
        if (editing.photo != null) pb.addView(metaLink("Use a symbol instead", "Stop using the photo and use a symbol", v -> { editing.photo = null; refreshLook(); }));
        top.addView(pb);
        lookBox.addView(top);
        label(lookBox, "Symbol");
        lookBox.addView(choiceRow(Avatar.GLYPHS, Avatar.GLYPH_NAMES, editing.glyph, true));
        label(lookBox, "Colour");
        lookBox.addView(choiceRow(Avatar.COLORS, Avatar.COLOR_NAMES, editing.color, false));
        label(lookBox, "Shape");
        lookBox.addView(shapeRow());
        label(lookBox, "Your own colour (overrides the colour above)");
        lookBox.addView(colourPicker());
        label(lookBox, "Card style");
        HorizontalScrollView hs = new HorizontalScrollView(this);
        LinearLayout styles = new LinearLayout(this);
        String[] ids = {"gilded", "parchment", "night", "outline"}, names = {"Gilded", "Parchment", "Night sky", "Outline"};
        for (int i = 0; i < ids.length; i++) {
            final String id = ids[i];
            LinearLayout sw = new LinearLayout(this);
            sw.setGravity(Gravity.CENTER);
            sw.setPadding(dp(12), dp(6), dp(12), dp(6));
            int tc = styleCard(sw, id);
            TextView t = new TextView(this);
            t.setText((id.equals(editing.card) ? "\u2713 " : "") + names[i]);
            t.setTextColor(tc);
            t.setTextSize(13);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            sw.addView(t);
            sw.setContentDescription("Card style: " + names[i] + (id.equals(editing.card) ? ", selected" : ""));
            sw.setOnClickListener(v -> { editing.card = id; refreshLook(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
            lp.rightMargin = dp(6);
            styles.addView(sw, lp);
        }
        hs.addView(styles);
        lookBox.addView(hs);
    }

    // ===== v0.6 SourceBots Hands =====

    private boolean handsOn() {
        String en = android.provider.Settings.Secure.getString(getContentResolver(), android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return en != null && en.contains(getPackageName() + "/") && HandsService.on != null;
    }

    private void showHands() {
        LinearLayout box = dialogBox();
        box.addView(dialogTextSmall("Hands lets a bot read the screen and tap, type, scroll and open apps to do a task you give it. It runs normal steps in apps you allow below without asking each time, shows a red STOP button the whole time, never touches Android Settings or installers, and never types passwords or card numbers. Payments, purchases, transfers and deletes ask first. Every step is written to the Activity log."));
        box.addView(dialogTextSmall(handsOn() ? "\u2713 Hands is on." : "\u26A0 Hands is off. Turn on 'SourceBots Hands' in Android Settings \u2192 Accessibility (Installed apps / Downloaded apps)."));
        addBtn(box, "Open Accessibility settings", v -> { try { startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Exception e) { toast("Open Android Settings \u2192 Accessibility"); } });
        if (HandsRun.running() || AutonomyEngine.running()) addBtn(box, "STOP the running task", v -> stopAutonomy("Stopped by you"));
        addBtn(box, "Start a task\u2026", v -> {
            if (current == null) { notDone("Open a bot first; that bot does the task."); return; }
            LinearLayout b2 = dialogBox();
            final EditText t = field(b2, "What should " + current.name + " do on the tablet?", "", false);
            t.setSingleLine(false); t.setMinLines(3);
            showThemed(themedDialog("Hands task").setView(wrap(b2)).setPositiveButton("Cancel", null).setNegativeButton("Next", (x, y) -> askHands(current, t.getText().toString().trim())));
        });
        section(box, "Allowed apps");
        Intent li = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<android.content.pm.ResolveInfo> apps = getPackageManager().queryIntentActivities(li, 0);
        java.util.Collections.sort(apps, (x, y) -> String.valueOf(x.loadLabel(getPackageManager())).compareToIgnoreCase(String.valueOf(y.loadLabel(getPackageManager()))));
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (android.content.pm.ResolveInfo ri : apps) {
            final String pkg = ri.activityInfo.packageName;
            if (!seen.add(pkg) || pkg.equals(getPackageName()) || HandsLogic.refusePackage(pkg, true) != null) continue;
            android.widget.Switch sw = new android.widget.Switch(this);
            sw.setText(ri.loadLabel(getPackageManager()) + "\n" + pkg);
            sw.setTextColor(th.dialogText); sw.setTextSize(13);
            sw.setChecked(prefs.getBoolean("handsAllow:" + pkg, false));
            sw.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("handsAllow:" + pkg, on).apply());
            sw.setPadding(0, dp(6), 0, dp(6));
            box.addView(sw);
        }
        showThemed(themedDialog("SourceBots Hands").setView(wrap(box)).setPositiveButton("Close", null));
    }

    /** A Hands task the owner gave runs at once. Only money and hard-to-undo deletes ask for fresh details first. */
    private void askHands(final Store.Bot bot, final String task) {
        if (!prefs.getBoolean("screenControl", true)) { toast("Screen control is off in Settings → Access"); return; }   // v0.8.3 toggle
        if (bot == null || task == null || task.length() < 3) { notDone("Describe the task first."); return; }
        if (!handsOn()) { showHands(); return; }
        if (HandsLogic.requiresFreshConfirmation(task)) confirmHandsSensitive(bot, task);
        else startHands(bot, task);
    }

    /** v0.9.0: a fresh, explicit confirmation naming amount (for money), merchant/target, and source, then app lock re-auth. */
    private void confirmHandsSensitive(final Store.Bot bot, final String task) {
        LinearLayout box = dialogBox();
        box.addView(dialogTextSmall("Task: " + task + "\n\nThis task pays, buys, transfers or deletes. Payments, purchases, transfers and deletes always need a fresh confirmation naming the amount, merchant and source. Type the exact details below. Nothing runs until you confirm them and re-enter your app lock code."));
        final EditText amount = field(box, HandsLogic.isMoneyTask(task) ? "Exact amount (like 12.50)" : "Amount (not needed for a delete)", "", false);
        final EditText merchant = field(box, HandsLogic.isMoneyTask(task) ? "Exact merchant or recipient" : "Exact item or target to delete", "", false);
        final EditText source = field(box, "Exact source: card/account and site/app", "", false);
        final AlertDialog d = showThemed(themedDialog(HandsLogic.isMoneyTask(task) ? "Confirm payment task" : "Confirm delete task")
                .setView(wrap(box)).setPositiveButton("Confirm details", null).setNegativeButton("Cancel", null));
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            final String a = amount.getText().toString(), m = merchant.getText().toString(), s = source.getText().toString();
            final String why = HandsLogic.confirmationProblem(task, a, m, s);
            if (why != null) { notDone(why); return; }
            d.dismiss();
            reauthAndRun("Confirm money or delete task", "Enter your app lock code to start this one confirmed task. It will stop if the bot tries a different amount, merchant or source.",
                    () -> startHands(bot, HandsLogic.confirmedTask(task, a, m, s)));
        });
    }

    private void startHands(final Store.Bot bot, final String task) {
        try {
            new HandsRun(prefs, bot, task, conns, (b, summary) -> {
                List<Store.Msg> l = store.messages(b.id);
                l.add(new Store.Msg("assistant", "\u270B Hands: " + summary));
                store.saveMessages(b.id, l);
                if ("chat".equals(screen) && current != null && current.id.equals(b.id)) show("chat");
                toast(b.name + ": Hands finished");
            }).start();
            moveTaskToBack(true);
        } catch (Exception e) { notDone(errText(e)); }
    }

    // ===== v0.6 profile helpers: shape, colour picker, personality, voice =====

    private View shapeRow() {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < Avatar.SHAPES.length; i++) {
            final String id = Avatar.SHAPES[i];
            boolean on = id.equals(editing.shape);
            FrameLayout cell = new FrameLayout(this);
            cell.setPadding(dp(3), dp(3), dp(3), dp(3));
            if (on) cell.setBackground(rounded(c("#33C9824B"), c(GOLD), 12));
            View a = new View(this);
            a.setBackground(new Avatar(editing.glyph, editing.color, editing.name, null, dens, serifSC).withLook(id, editing.hex));
            cell.addView(a, new FrameLayout.LayoutParams(dp(40), dp(40)));
            cell.setContentDescription("Shape: " + Avatar.SHAPE_NAMES[i] + (on ? ", selected" : ""));
            cell.setOnClickListener(v -> { editing.shape = id; refreshLook(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(48), dp(48)); lp.rightMargin = dp(4);
            row.addView(cell, lp);
        }
        hs.addView(row);
        return hs;
    }

    private View colourPicker() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        TextView none = pill("None", editing.hex.isEmpty());
        none.setOnClickListener(v -> { editing.hex = ""; refreshLook(); });
        row.addView(none, pillParams());
        for (final String h : Avatar.PRESET_HEX) {
            View sw = new View(this);
            sw.setBackground(rounded(Avatar.parseHex(h), h.equalsIgnoreCase(editing.hex) ? c(GOLD) : th.fieldStroke, 16));
            sw.setContentDescription("Colour " + h + (h.equalsIgnoreCase(editing.hex) ? ", selected" : ""));
            sw.setOnClickListener(v -> { editing.hex = h; refreshLook(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(32), dp(32)); lp.leftMargin = dp(6);
            row.addView(sw, lp);
        }
        hs.addView(row);
        col.addView(hs);
        // hue + brightness sliders for any colour
        float[] hsv = new float[]{0f, 0.75f, 0.85f};
        Integer cur = Avatar.parseHex(editing.hex);
        if (cur != null) Color.colorToHSV(cur, hsv);
        final float[] h3 = hsv;
        final android.widget.SeekBar hue = new android.widget.SeekBar(this), bri = new android.widget.SeekBar(this);
        hue.setMax(360); hue.setProgress((int) h3[0]); hue.setContentDescription("Colour hue");
        bri.setMax(100); bri.setProgress((int) (h3[2] * 100)); bri.setContentDescription("Colour brightness");
        android.widget.SeekBar.OnSeekBarChangeListener l = new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar sb, int v, boolean user) {
                if (!user) return;
                int cc = Color.HSVToColor(new float[]{hue.getProgress(), 0.75f, Math.max(0.08f, bri.getProgress() / 100f)});
                editing.hex = String.format(Locale.US, "#%06X", cc & 0xFFFFFF);
                if (editPreview != null) editPreview.setBackground(Avatar.of(editing, store, dens, serifSC));
            }
            public void onStartTrackingTouch(android.widget.SeekBar sb) {}
            public void onStopTrackingTouch(android.widget.SeekBar sb) { refreshLook(); }
        };
        hue.setOnSeekBarChangeListener(l); bri.setOnSeekBarChangeListener(l);
        col.addView(dialogTextSmall("Hue")); col.addView(hue);
        col.addView(dialogTextSmall("Brightness")); col.addView(bri);
        return col;
    }

    private void pickPersonality(final Runnable after) {
        LinearLayout box = dialogBox();
        final AlertDialog[] d = new AlertDialog[1];
        for (final Personalities.P pp : Personalities.ALL) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(12), dp(8), dp(12), dp(8));
            boolean on = pp.id.equals(editing.personality);
            card.setBackground(rounded(on ? c("#33C9824B") : (th.night ? c("#99000000") : c("#FFFFFFFF")), on ? c(GOLD) : th.fieldStroke, 12));
            TextView n = dialogTextSmall((on ? "\u2713 " : "") + pp.name);
            n.setTypeface(Typeface.DEFAULT_BOLD); n.setTextColor(th.dialogAccent);
            card.addView(n);
            card.addView(dialogTextSmall(pp.line));
            TextView ex = dialogTextSmall("\u201C" + pp.sample + "\u201D");
            ex.setTypeface(Typeface.create(Typeface.SERIF, Typeface.ITALIC));
            card.addView(ex);
            card.setContentDescription(pp.name + ". " + pp.line + ". Example: " + pp.sample);
            card.setOnClickListener(v -> { editing.personality = pp.id; after.run(); if (d[0] != null) d[0].dismiss(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.topMargin = dp(6);
            box.addView(card, lp);
        }
        box.addView(dialogTextSmall("A personality changes how the bot talks. It never skips your confirms or your rules."));
        d[0] = showThemed(themedDialog("Personality").setView(wrap(box)).setPositiveButton("Close", null).setNeutralButton("None", (x, y) -> { editing.personality = ""; after.run(); }));
    }

    /** On-device voices only (free, no network), with pitch, speed and a preview. */
    private void pickVoice(final Runnable after) {
        if (tts == null) { tts = new TextToSpeech(this, st -> ui.post(() -> { if (st == TextToSpeech.SUCCESS) pickVoice(after); else toast("Speech isn't available"); })); return; }
        LinearLayout box = dialogBox();
        final List<android.speech.tts.Voice> vs = new ArrayList<>();
        try { for (android.speech.tts.Voice v : tts.getVoices()) if (!v.isNetworkConnectionRequired() && (v.getFeatures() == null || !v.getFeatures().contains("notInstalled"))) vs.add(v); } catch (Exception ignored) {}
        java.util.Collections.sort(vs, (x, y) -> x.getName().compareTo(y.getName()));
        final RadioGroup rg = new RadioGroup(this);
        RadioButton def = new RadioButton(this); def.setId(5000); def.setText("Tablet default voice"); def.setTextColor(th.dialogText); rg.addView(def);
        for (int i = 0; i < vs.size(); i++) {
            RadioButton rb = new RadioButton(this); rb.setId(5001 + i);
            rb.setText(vs.get(i).getLocale().getDisplayName() + " \u00B7 " + vs.get(i).getName()); rb.setTextColor(th.dialogText);
            rg.addView(rb);
            if (vs.get(i).getName().equals(editing.voice)) rg.check(5001 + i);
        }
        if (rg.getCheckedRadioButtonId() == -1) rg.check(5000);
        final android.widget.SeekBar pitch = new android.widget.SeekBar(this), rate = new android.widget.SeekBar(this);
        pitch.setMax(150); pitch.setProgress((int) (editing.pitch * 100) - 50); pitch.setContentDescription("Pitch");
        rate.setMax(150); rate.setProgress((int) (editing.rate * 100) - 50); rate.setContentDescription("Speed");
        box.addView(dialogTextSmall("Pitch")); box.addView(pitch);
        box.addView(dialogTextSmall("Speed")); box.addView(rate);
        final Runnable apply = () -> {
            int id = rg.getCheckedRadioButtonId();
            editing.voice = id > 5000 ? vs.get(id - 5001).getName() : "";
            editing.pitch = (pitch.getProgress() + 50) / 100f; editing.rate = (rate.getProgress() + 50) / 100f;
        };
        addBtn(box, "\u25B6 Preview", v -> { apply.run(); speakAs(editing, "Hi, I'm " + (editing.name.isEmpty() ? "your new bot" : editing.name) + ". This is how I sound."); });
        box.addView(dialogTextSmall("Voices on this tablet (" + vs.size() + "). They're free and work offline. More: Android Settings \u2192 Text-to-speech \u2192 install voice data."));
        box.addView(dialogTextSmall("When Source Voice (the real-person voice, Settings \u2192 Voice) is running, bots speak with it at this speed; these voices are used when it isn't."));
        box.addView(rg);
        showThemed(themedDialog("Voice").setView(wrap(box)).setPositiveButton("Use", (x, y) -> { apply.run(); after.run(); }).setNegativeButton("Cancel", null));
    }

    /** v0.8.6: Source Voice on unless she turned it off in Settings, Voice. */
    boolean neuralOn() { return prefs.getBoolean("neuralVoice", true); }
    String neuralVoiceId() { return prefs.getString("neuralVoiceId", SourceVoice.VOICE_SOFT); }

    NeuralVoice neural() {
        if (neural == null) neural = new NeuralVoice((sentence, first) -> androidSpeak(speakingBot, sentence, first));
        return neural;
    }

    /**
     * Speaks with a bot's voice. v0.8.6: the shared real-person neural voice (Source Voice, Kokoro-82M on 127.0.0.1:8096) with
     * gapless streaming and clean text; Android's on-device voice (the bot's own voice, pitch and speed) when it isn't running.
     */
    void speakAs(Store.Bot b, final String text) {
        String clean = VoiceText.clean(text);
        if (clean.isEmpty()) return;
        speakingBot = b;
        if (tts != null) { try { tts.stop(); } catch (Exception ignored) {} }
        if (neuralOn()) { neural().speak(clean, neuralVoiceId(), SourceVoice.speedFor(b == null ? 1f : b.rate)); return; }
        androidSpeak(b, clean, true);
    }

    /** Android's on-device voice (fallback). first = start fresh, else queue after the sentence being said. */
    void androidSpeak(Store.Bot b, final String text, final boolean first) {
        if (tts == null) { tts = new TextToSpeech(this, st -> ui.post(() -> { if (st == TextToSpeech.SUCCESS) androidSpeak(b, text, first); else toast("Speech isn't available"); })); return; }
        try {
            tts.setLanguage(Locale.getDefault());
            if (b != null && !b.voice.isEmpty()) for (android.speech.tts.Voice v : tts.getVoices()) if (v.getName().equals(b.voice)) { tts.setVoice(v); break; }
            tts.setPitch(b == null ? 1f : Math.max(VoiceText.MIN_PITCH, b.pitch)); tts.setSpeechRate(b == null ? 1f : b.rate);   // v0.8.6: below 0.80 pitch sounds robotic
        } catch (Exception ignored) {}
        tts.speak(text, first ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, "sb");
    }

    /** v0.8.6: pick one of Source Voice's natural voices (54 Kokoro-82M voices) with a preview. */
    private void pickNeuralVoice(final TextView show) {
        voiceBg.execute(() -> {
            final List<String> vs = SourceVoice.voices();
            final boolean up = SourceVoice.available();
            ui.post(() -> {
                LinearLayout box = dialogBox();
                box.addView(dialogTextSmall(up ? "Source Voice is running (" + SourceVoice.engine() + "). Tap a voice, then Preview." : "Source Voice isn't running yet, so Preview uses Android's voice. Set it up with the button in Settings, Voice."));
                final RadioGroup rg = new RadioGroup(this);
                String cur = neuralVoiceId();
                for (int i = 0; i < vs.size(); i++) {
                    RadioButton rb = new RadioButton(this); rb.setId(7001 + i);
                    rb.setText(SourceVoice.label(vs.get(i)) + "  \u00B7  " + vs.get(i)); rb.setTextColor(th.dialogText);
                    rg.addView(rb);
                    if (vs.get(i).equals(cur)) rg.check(7001 + i);
                }
                addBtn(box, "\u25B6 Preview", v -> {
                    int id = rg.getCheckedRadioButtonId();
                    String vid = id > 7000 ? vs.get(id - 7001) : cur;
                    speakingBot = null;
                    neural().speak("Hi Kate, this is " + SourceVoice.label(vid).replaceAll(" \\(.*", "") + ". This is how I sound in SourceBots.", vid, 1.0f);
                });
                box.addView(rg);
                showThemed(themedDialog("Source Voice").setView(wrap(box)).setPositiveButton("Use", (x, y) -> {
                    int id = rg.getCheckedRadioButtonId();
                    if (id > 7000) { prefs.edit().putString("neuralVoiceId", vs.get(id - 7001)).apply(); if (show != null) show.setText("Voice: " + SourceVoice.label(vs.get(id - 7001))); }
                }).setNegativeButton("Cancel", null));
            });
        });
    }

    /** v0.8.6: writes the bundled source_voice.py into Download/ (MediaStore) and copies the one Termux line. */
    private void saveSourceVoice() {
        voiceBg.execute(() -> {
            String err = null;
            try {
                byte[] data;
                try (java.io.InputStream in = getAssets().open("source_voice.py")) { data = SourceVoice.read(in, 1 << 20); }
                android.content.ContentResolver cr = getContentResolver();
                android.net.Uri col = android.provider.MediaStore.Downloads.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY);
                try (android.database.Cursor c = cr.query(col, new String[]{android.provider.MediaStore.MediaColumns._ID}, android.provider.MediaStore.MediaColumns.DISPLAY_NAME + "=?", new String[]{"source_voice.py"}, null)) {
                    while (c != null && c.moveToNext()) { try { cr.delete(android.content.ContentUris.withAppendedId(col, c.getLong(0)), null, null); } catch (Exception ignored) {} }
                }
                android.content.ContentValues v = new android.content.ContentValues();
                v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "source_voice.py");
                v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/x-python");
                v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS);
                android.net.Uri u = cr.insert(col, v);
                if (u == null) throw new Exception("Android didn't make the file");
                try (java.io.OutputStream o = cr.openOutputStream(u)) { o.write(data); }
            } catch (Exception e) { err = errText(e); }
            final String fe = err;
            ui.post(() -> {
                if (fe != null) { notDone("Couldn't save source_voice.py to Downloads: " + fe); return; }
                ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Source Voice", SourceVoice.TERMUX_SETUP));
                showThemed(themedDialog("Source Voice").setView(dialogText("Saved Download/source_voice.py. The Termux line is copied; paste it in Termux:\n\n" + SourceVoice.TERMUX_SETUP + "\n\nIf Sevz or Great Source AI already started Source Voice, SourceBots uses the same one.")).setPositiveButton("OK", null));
            });
        });
    }

    private View choiceRow(final String[] ids, String[] names, String selected, final boolean glyph) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(4), 0, dp(4));
        for (int i = 0; i < ids.length; i++) {
            final String id = ids[i];
            boolean on = id.equals(selected) && (!glyph || editing.photo == null);
            FrameLayout cell = new FrameLayout(this);
            cell.setPadding(dp(3), dp(3), dp(3), dp(3));
            if (on) cell.setBackground(rounded(c("#33C9824B"), c(GOLD), 26));
            View a = new View(this);
            a.setBackground(new Avatar(glyph ? id : editing.glyph, glyph ? editing.color : id, editing.name, null, dens, serifSC).withLook(editing.shape, glyph ? editing.hex : ""));
            cell.addView(a, new FrameLayout.LayoutParams(dp(40), dp(40)));
            cell.setContentDescription((glyph ? "Symbol: " : "Colour: ") + names[i] + (on ? ", selected" : ""));
            cell.setOnClickListener(v -> { if (glyph) { editing.glyph = id; editing.photo = null; } else editing.color = id; refreshLook(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(48), dp(48));
            lp.rightMargin = dp(4);
            row.addView(cell, lp);
        }
        hs.addView(row);
        return hs;
    }

    private void pickPhoto() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        try { startActivityForResult(i, REQ_PHOTO); } catch (Exception e) { toast("No photo picker found on this device"); }
    }

    private void savePhoto(Uri uri) {
        if (editing == null) return;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, o); }
            int s = 1;
            while (Math.min(o.outWidth, o.outHeight) / (s * 2) >= 384) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = s;
            Bitmap bm;
            try (InputStream in = getContentResolver().openInputStream(uri)) { bm = BitmapFactory.decodeStream(in, null, o2); }
            if (bm == null) throw new Exception("not an image");
            int side = Math.min(bm.getWidth(), bm.getHeight());
            Bitmap sq = Bitmap.createBitmap(bm, (bm.getWidth() - side) / 2, (bm.getHeight() - side) / 2, side, side);
            Bitmap out = Bitmap.createScaledBitmap(sq, Math.min(384, side), Math.min(384, side), true);
            String name = editing.id + "-" + System.currentTimeMillis() + ".png";
            try (FileOutputStream fo = new FileOutputStream(store.avatarFile(name))) { out.compress(Bitmap.CompressFormat.PNG, 100, fo); }
            editing.photo = name;
            refreshLook();
        } catch (Exception e) { toast("Couldn't use that photo"); }
    }

    // ===== Business toolkit: action cards (card, then confirm, then do) =====

    interface Form { void done(String[] v) throws Exception; }

    private View actionCard(final String line) {
        final String[] f = Actions.fields(line, 7);
        final String title = Actions.title(f[0]);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        card.setBackground(rounded(th.night ? c("#CC0E1F19") : c("#F2FFFFFF"), Color.argb(170, 212, 175, 55), 16));
        card.setElevation(dp(3));   // v0.8.3: clean card surface
        TextView h = new TextView(this);
        h.setText(title == null ? "Unknown action" : title);
        h.setTypeface(SourceSuiteUi.MEDIUM);   // v0.8.6 Apple-style
        h.setTextSize(18);
        h.setTextColor(th.dialogAccent);
        card.addView(h);
        final TextView d = new TextView(this);
        d.setText(title == null ? "SourceBots doesn't know \u201C" + f[0] + "\u201D, so it can't do it." : describe(f));
        d.setTextColor(th.night ? c("#FAF7F2") : th.fieldText);
        d.setTextSize(14);
        card.addView(d);
        if (title != null) {
            final String key = "act:" + (current == null ? "" : current.id) + ":" + line.hashCode();
            final boolean did = prefs.getBoolean(key, false);
            boolean auto = isAutoConn(f[0]) || AutonomyPolicy.canRunAlone(f);
            final Button go = goldButton(did ? "\u2713 Done" : auto ? "Run now" : "Review and confirm");
            go.setAllCaps(false);
            go.setContentDescription(title + ". " + d.getText() + (did ? ". Done already." : auto ? ". Runs without a per-step question." : ". Double-tap to review and confirm."));
            go.setOnClickListener(v -> confirmAction(f, title, key, go));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
            lp.topMargin = dp(8);
            card.addView(go, lp);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        card.setLayoutParams(lp);
        return card;
    }

    private String when(String s) { long t = Biz.parseWhen(s); return t < 0 ? "(date not understood: " + s + ")" : Biz.fmt(t); }

    private String describe(String[] f) {
        switch (f[0]) {
            case "SEV": case "GSAI": return f[1];
            case "SCHEDULE": return f[1] + "\n" + when(f[2]) + (f[3].isEmpty() ? "" : ", " + f[3] + " min") + (f[4].isEmpty() ? "" : "\n" + f[4]);
            case "MESSAGE": {
                boolean ok = Compose.intentFor(biz, f[1], f[2], f[3]) != null;
                return "By " + f[1] + " to " + f[2] + ":\n\u201C" + f[3] + "\u201D" + (ok ? "" : "\nNo " + ("email".equalsIgnoreCase(f[1]) ? "email" : "phone number") + " saved for " + f[2] + " yet. Add it in Business, Customers.");
            }
            case "CUSTOMER": return f[1] + (f[2].isEmpty() ? "" : "\n" + f[2]) + (f[3].isEmpty() ? "" : "\n" + f[3]) + (f[4].isEmpty() ? "" : "\n" + f[4]) + (Biz.findByName(biz.customers, f[1]) != null ? "\n(updates the saved customer)" : "");
            case "ITEM_ADD": return f[1] + ": quantity " + f[2] + ", price " + f[3] + (f[4].isEmpty() ? "" : ", low at " + f[4]);
            case "ITEM_UPDATE": return f[1] + (f[2].isEmpty() ? "" : ": quantity " + f[2]) + (f[3].isEmpty() ? "" : ", price " + f[3]) + (Biz.findByName(biz.items, f[1]) == null ? "\n(not in inventory yet)" : "");
            case "ITEM_REMOVE": return "Remove " + f[1] + " from inventory" + (Biz.findByName(biz.items, f[1]) == null ? " (not found)" : "");
            case "ORDER": return f[1] + "\n" + f[2].replace(";", "\n") + "\nTotal " + f[3] + ", " + (f[4].isEmpty() ? "new" : f[4]);
            case "ORDER_STATUS": return "Order #" + f[1] + " \u2192 " + f[2];
            case "INVOICE": {
                JSONObject o = biz.order((int) Actions.num(f[1]));
                return o == null ? "Order #" + f[1] + " isn't saved, so there's nothing to invoice yet." : "Order #" + f[1] + ", " + o.optString("customer") + ", total " + Biz.money(o.optDouble("total")) + "\nSaved as a PDF in Download/SourceBots";
            }
            case "REMIND": return ("payment".equalsIgnoreCase(f[1]) ? "Payment reminder" : "Follow-up") + " for " + f[2] + "\n" + when(f[3]) + "\nDraft by " + f[4] + ": \u201C" + f[5] + "\u201D";
            case "EXPENSE": return f[1] + " " + f[2] + (f[3].isEmpty() ? "" : ", " + f[3]) + (f[4].isEmpty() ? "" : ", " + f[4]);
            case "EMAIL": case "POST": case "BUY": case "DELETE": case "DO": return describeConn(f);
            case "APP_CHANGE": return f[1] + ": " + f[2] + "\n(You'll see the exact change and confirm before anything is built.)";
            case "APP_CREATE": return f[1] + ": " + f[2];
            case "APP_BUILD": case "APP_INSTALL": case "APP_REVERT": case "PLAY_UPLOAD": return f[1];
            case "TERMUX": return f[1] + "\n(Asks you before it runs.)";
            case "DRIVE": case "GMAIL": case "CLIP": case "KNOWLEDGE": return "Opens it in SourceBots.";
            case "HANDS": return f[1] + "\n(Runs in apps you allowed without asking each normal step. A Stop button stays on screen. Money and deletes ask first.)";
            case "HANDOVER": return (VaultLogic.handoverTarget(f[1]) == null ? "A saved login or card" : VaultLogic.handoverTarget(f[1])) + (f[2].isEmpty() ? "" : "\nWhy: " + f[2]) + "\n(Opens your secure hand-over panel. You copy what the site needs yourself. The bot never sees the value.)";
            case "DIAL": return "Opens Phone with " + ExtrasLogic.dialNumber(f[1]) + " filled in. You place the call.";
            case "CONTACT": return "Opens Contacts so you can pick " + (f[1].isEmpty() ? "a person" : f[1]) + ".";
            case "MAP": return "Opens a map for " + f[1] + ".";
            case "WEATHER": return "Looks up the weather for " + (f[1].isEmpty() ? "a place you name" : f[1]) + ".";
            case "TRANSLATE": return "Translate into " + (f[2].isEmpty() ? "English" : f[2]) + ":\n" + f[1];
            case "CLIPBOARD": return "Uses the text on the clipboard, if it is not a secret or a payment.";
            case "PHOTO": return "Photo: " + (f[1].isEmpty() ? "pick or take one" : f[1]) + ". Not through Helper or Hands.";
            case "PRINT": return "Print " + (f[1].isEmpty() ? "the last invoice or this page" : f[1]) + ".";
            case "RESEARCH": return ExtrasLogic.researchLine(f[1], f[2]);
            case "PICTURE": return ExtrasLogic.pictureCard(f[1]);
            case "VIDEO": return ExtrasLogic.videoCard(f[1]);
            default: return "Today's agenda, unpaid orders, low stock and follow-ups, built from your saved records.";
        }
    }

    private String whatHappens(String[] f) {
        switch (f[0]) {
            case "SCHEDULE": return "Opens your Calendar app with this event filled in. You tap Save there. SourceBots also sets its own reminder 15 minutes before.";
            case "MESSAGE": return "Opens " + f[1] + " with this message typed in. Nothing is sent until you press send there.";
            case "INVOICE": return "Makes a PDF invoice and saves it in Download/SourceBots on this tablet. You can share it after.";
            case "REMIND": return "Saves a reminder on this tablet. At that time a notification appears; tapping it opens " + f[4] + " with the draft typed in. You press send yourself.";
            case "ITEM_REMOVE": return "Removes this item from your inventory list in this app.";
            case "SUMMARY": return "Shows the summary. Nothing is changed.";
            case "EMAIL": return "Sends this email now through your Email connection.";
            case "SEV": return "Sends this to Sevz now.";
            case "GSAI": return "Sends this to Great Source AI now.";
            case "POST": return "Sends this post now through your Post connection.";
            case "DO": return "Runs this connection now.";
            case "BUY": return f.length > 4 && f[4].startsWith("http") ? "Opens this page so you can pay yourself. SourceBots does not store a card or charge you." : "Sends this purchase request now through your Buy connection.";
            case "DELETE": return "Permanently removes what is listed after you confirm and re-enter your app lock code. Outside files are only deleted if you pick them.";
            default: return "Saves this in SourceBots on this tablet only.";
        }
    }

    private void confirmAction(final String[] f, String title, final String key, final Button btn) {
        if (Actions.isTool(f[0])) { runTool(f); return; }
        if (isAutoConn(f[0])) { startConnAction(f, key, btn); return; }
        if (AutonomyPolicy.canRunAlone(f)) {
            try {
                String r = runAction(f);
                if (key != null) prefs.edit().putBoolean(key, true).apply();
                if (btn != null) btn.setText("\u2713 Done");
                if (r != null) toast(r);
            } catch (Exception e) { showThemed(themedDialog("Not done").setView(dialogText(e.getMessage())).setPositiveButton("OK", null)); }
            return;
        }
        String again = key != null && prefs.getBoolean(key, false) ? "\n\nYou already did this once." : "";
        if ("SUMMARY".equals(f[0])) { showSummary(); prefs.edit().putBoolean(key, true).apply(); return; }
        if ("BUY".equals(f[0]) || "DELETE".equals(f[0])) {
            final Runnable run = () -> startConnAction(f, key, btn);
            if ("DELETE".equals(f[0])) confirmDeleteWithReauth(title, describe(f) + "\n\n" + whatHappens(f), run);
            else showThemed(themedDialog(title).setView(dialogText(describe(f) + "\n\n" + whatHappens(f) + again))
                    .setPositiveButton("Confirm buy", (x, y) -> run.run()).setNegativeButton("Cancel", null));
            return;
        }
        showThemed(themedDialog(title).setView(dialogText(describe(f) + "\n\n" + whatHappens(f) + again))
                .setPositiveButton("ITEM_REMOVE".equals(f[0]) ? "Remove" : "Do it", (x, y) -> {
                    try {
                        String r = runAction(f);
                        if (key != null) prefs.edit().putBoolean(key, true).apply();
                        if (btn != null) btn.setText("\u2713 Done");
                        if (r != null) toast(r);
                    } catch (Exception e) { showThemed(themedDialog("Not done").setView(dialogText(e.getMessage())).setPositiveButton("OK", null)); }
                }).setNegativeButton("Cancel", null));
    }

    /** v0.6: bot tool cards open the matching screen; every change/build/install/upload/run is confirmed there. */
    private void runTool(String[] f) {
        switch (f[0]) {
            case "APP_CHANGE": build().toolChange(f[1], f[2]); break;
            case "APP_CREATE": build().toolCreate(f[1], f[2]); break;
            case "APP_BUILD": build().toolBuild(f[1]); break;
            case "APP_INSTALL": build().toolInstall(f[1]); break;
            case "APP_REVERT": build().toolRevert(f[1]); break;
            case "PLAY_UPLOAD": build().toolPlay(f[1]); break;
            case "TERMUX": confirmTermux(f[1]); break;
            case "DRIVE": showDrive(); break;
            case "GMAIL": showGmail(); break;
            case "CLIP": pickClipPictures(); break;
            case "KNOWLEDGE": showKnowledge(); break;
            case "HANDS": askHands(current, f[1]); break;
            case "HANDOVER": openVault(VaultLogic.handoverTarget(f[1]), f.length > 2 ? f[2] : ""); break;
            case "PHOTO": extraPhoto(f[1]); break;
            case "CONTACT": pickContact(); break;
            case "PRINT": extraPrint(f[1]); break;
        }
    }

    /** v0.9.0: BUY and DELETE are no longer auto-confirmed. Email, Post, Do and app handoffs keep their existing flow. */
    private boolean isAutoConn(String t) { return "EMAIL".equals(t) || "POST".equals(t) || "DO".equals(t) || "SEV".equals(t) || "GSAI".equals(t); }

    /** v0.8.1: 3-app bridge. Sends text to Sevz (SEND_TO_SEV) or Great Source AI (SEND_TO_GSAI) right away. Returns what happened. */
    private String sendToApp(String kind, String text) {
        boolean sev = "SEV".equals(kind);
        String pkg = sev ? "com.sourceai.sevz" : "com.unfiltered.chat";
        String name = sev ? "Sevz" : "Great Source AI";
        if (text == null || text.trim().isEmpty()) return "Nothing to send to " + name + ".";
        Intent i = new Intent(sev ? "com.sourceai.sevz.action.SEND_TO_SEV" : "com.unfiltered.chat.action.SEND_TO_GSAI");
        i.setPackage(pkg);
        i.putExtra("text", text.trim());
        if (sev) { i.putExtra("source", "sourcebots"); i.putExtra("start", true); }
        else i.putExtra("source_app", "sourcebots");
        try {
            Bundle opts = null;
            if (android.os.Build.VERSION.SDK_INT >= 34) opts = android.app.ActivityOptions.makeBasic().setShareIdentityEnabled(true).toBundle();
            startActivityForResult(i, 7321, opts);   // started for a result so the other app can see it's SourceBots
            return "Sent to " + name + ".";
        } catch (android.content.ActivityNotFoundException e) {
            return name + " isn't installed or is too old to take messages from SourceBots.";
        } catch (Exception e) {
            return "Couldn't send to " + name + ": " + e.getMessage();
        }
    }


    // ===== v0.9.1: autonomous operation: plan, act, log, Stop; money/delete still confirm =====

    private void startAutonomy(final Store.Bot bot, final String goal, final String reply) {
        if (bot == null || goal == null || goal.trim().isEmpty()) return;
        if (!prefs.getBoolean("autonomyOn", true)) return;
        if (Actions.lines(reply).isEmpty()) return;
        if (AutonomyEngine.running()) { toast("A bot is already working. Tap STOP first."); return; }
        final AutonomyEngine.Planner planner = (g, results, round) -> {
            String sys = Brain.system(bot, biz.snapshot(), conns.forBrain())
                    + "\n\nYou are acting on your own for the owner's goal. Plan and carry out the next normal steps by writing ACTION lines, one per line. "
                    + "Do not ask for approval before normal steps. The app logs every action and the owner can Stop at any time. "
                    + "Money actions and deletes that are hard to undo still need a fresh confirmation from the owner. "
                    + "If the goal is complete, reply DONE | short summary.";
            StringBuilder done = new StringBuilder();
            for (String r : results) done.append("- ").append(r).append('\n');
            String user = "The owner's goal: " + goal + "\n\nActions already done:\n" + done
                    + "\nWrite the next ACTION lines for the goal, or DONE | short summary.";
            String next = Brain.complete(prefs, bot, sys, user);
            List<String> acts = Actions.lines(next == null ? "" : next);
            if (acts.isEmpty()) return new ArrayList<>();
            return acts;
        };
        final AutonomyEngine.Host host = new AutonomyEngine.Host() {
            @Override public String ask(String[] f, String line) throws Exception { return askAutonomyConfirm(bot, f); }
            @Override public String runAuto(String[] f, String line) throws Exception { return runAutonomyAuto(bot, f, line); }
            @Override public String runConfirmed(String[] f, String line, String confirmation) throws Exception { return runAutonomyConfirmed(bot, f, line, confirmation); }
            @Override public void log(String action, String status, String detail, boolean ok) {
                AutonomyLog.append(getFilesDir(), action, status, detail, ok);
                conns.log("AUTONOMY", null, action + " \u2014 " + status, detail, ok);
            }
            @Override public void status(String text) { ui.post(() -> setAutonomyStatus(text)); }
            @Override public void finished(String summary, boolean stopped) {
                ui.post(() -> {
                    setAutonomyStatus("");
                    setBusyUi();
                    if (current != null && current.id.equals(bot.id) && "chat".equals(screen)) show("chat");
                    EcoNotify.status(MainActivity.this, EcoNotify.AUTONOMY_ID + 1, stopped ? "SourceBots stopped" : "SourceBots finished", summary);
                    toast(summary);
                });
            }
        };
        autoBg.execute(new AutonomyEngine(bot.name, goal, reply, host, planner));
        setBusyUi();
    }

    private void setAutonomyStatus(String text) {
        if (autonomyBar == null) return;
        boolean on = text != null && !text.trim().isEmpty();
        autonomyBar.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) {
            autonomyText.setText(text);
            EcoNotify.ongoingWithStop(this, EcoNotify.AUTONOMY_ID, "SourceBots is acting on your goal", text);
        } else {
            EcoNotify.cancel(this, EcoNotify.AUTONOMY_ID);
        }
        setBusyUi();
    }

    /** Stops the autonomous run and any Hands task at once. Works from the top bar, notification, and Hands overlay. */
    void stopAutonomy(String why) {
        boolean was = AutonomyEngine.running() || HandsRun.running();
        AutonomyEngine.stopAll(why);
        HandsRun.stopAll(why);
        ui.post(() -> { if (autonomyConfirm != null) { try { autonomyConfirm.dismiss(); } catch (Exception ignored) {} } });
        if (was) conns.log("AUTONOMY", null, "Stop", why == null ? "Stopped by you" : why, true);
    }

    private void markAutonomyDone(Store.Bot bot, String line) {
        if (bot != null) prefs.edit().putBoolean("act:" + bot.id + ":" + line.hashCode(), true).apply();
    }

    private static final class ConnCall { ConnSpec c; Map<String, String> p; }

    private ConnCall connCall(String[] f) throws Exception {
        ConnCall call = new ConnCall();
        if ("EMAIL".equals(f[0])) {
            boolean named = conns.find(f[1]) != null;
            call.c = pickConn("email", named ? f[1] : null);
            int i = named ? 2 : 1;
            call.p = paramsFrom(f, i);
            if (call.p.isEmpty()) { if (i < f.length) call.p.put("to", f[i]); if (i + 1 < f.length) call.p.put("subject", f[i + 1]); if (i + 2 < f.length) call.p.put("text", f[i + 2]); }
        } else if ("POST".equals(f[0])) {
            boolean named = conns.find(f[1]) != null;
            call.c = pickConn("post", named ? f[1] : null);
            call.p = paramsFrom(f, named ? 2 : 1);
            if (call.p.isEmpty()) { StringBuilder t = new StringBuilder(); for (int i = named ? 2 : 1; i < f.length; i++) { if (f[i].isEmpty()) continue; if (t.length() > 0) t.append(" | "); t.append(f[i]); } call.p.put("text", t.toString()); }
        } else {
            String kind = "DO".equals(f[0]) ? "other" : f[0].toLowerCase(Locale.US);
            boolean named = conns.find(f[1]) != null;
            call.c = pickConn(kind, named ? f[1] : ("DO".equals(f[0]) ? f[1] : null));
            call.p = paramsFrom(f, named || "DO".equals(f[0]) ? 2 : 1);
        }
        List<String> miss = conns.missingSecrets(call.c);
        if (!miss.isEmpty()) throw new Exception("Save the secret " + miss.get(0) + " on the " + call.c.name + " connection first.");
        return call;
    }

    private String runConnDirect(String type, String[] f) throws Exception {
        ConnCall cc = connCall(f);
        if (!cc.c.vaultRefs().isEmpty()) conns.log("HANDOVER", cc.c, "Used saved " + String.join(", ", cc.c.vaultRefs()) + " for " + cc.c.name, "filled for the autonomous step", true);
        ConnRun.Req req = conns.build(cc.c, cc.p);
        try {
            String res = conns.send(cc.c, req);
            conns.log(type, cc.c, req.preview, res, true);
            return res;
        } catch (Exception e) {
            conns.log(type, cc.c, req.preview, errText(e), false);
            throw e;
        }
    }

    private interface UiWork { String run() throws Exception; }

    private String callOnUi(final UiWork work) throws Exception {
        if (Looper.myLooper() == Looper.getMainLooper()) return work.run();
        final CountDownLatch latch = new CountDownLatch(1);
        final String[] out = new String[1]; final Exception[] err = new Exception[1];
        ui.post(() -> { try { out[0] = work.run(); } catch (Exception e) { err[0] = e; } finally { latch.countDown(); } });
        while (!latch.await(250, TimeUnit.MILLISECONDS)) {
            if (AutonomyEngine.stopping()) throw new Exception("Stopped by you");
        }
        if (err[0] != null) throw err[0];
        return out[0];
    }

    private String runAutonomyAuto(final Store.Bot bot, final String[] f, final String line) throws Exception {
        String type = f[0];
        String res;
        if ("EMAIL".equals(type) || "POST".equals(type) || "DO".equals(type)) {
            res = runConnDirect(type, f);
        } else if ("SEV".equals(type) || "GSAI".equals(type)) {
            res = callOnUi(() -> sendToApp(type, f.length > 1 ? f[1] : ""));
            boolean ok = res != null && res.startsWith("Sent to");
            conns.log(type, null, AutonomyPolicy.plain(f), res, ok);
            if (!ok) throw new Exception(res == null ? "Not sent." : res);
        } else if ("HANDS".equals(type)) {
            final String task = f.length > 1 ? f[1] : "";
            res = runHandsAutonomy(bot, task, false);
            conns.log("HANDS", null, "Hands: " + AutonomyPolicy.plain(f), res, res != null && res.startsWith("Done"));
            if (res == null || !res.startsWith("Done")) throw new Exception(res == null ? "Hands did not finish." : res);
        } else {
            res = callOnUi(() -> runAction(f));
        }
        markAutonomyDone(bot, line);
        return res == null || res.trim().isEmpty() ? "Done" : res;
    }

    private String runAutonomyConfirmed(final Store.Bot bot, final String[] f, final String line, final String confirmation) throws Exception {
        String type = f[0];
        String res;
        if ("HANDS".equals(type)) {
            res = runHandsAutonomy(bot, confirmation, true);
            conns.log("HANDS", null, "Hands after confirmation: " + AutonomyPolicy.plain(f), res, res != null && res.startsWith("Done"));
            if (res == null || !res.startsWith("Done")) throw new Exception(res == null ? "Hands did not finish." : res);
        } else if ("BUY".equals(type)) {
            if (f.length > 4 && f[4].toLowerCase(Locale.US).startsWith("http")) {
                final String url = f[4];
                res = callOnUi(() -> { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); return "Opened the store page. You pay there."; });
                conns.log("BUY", null, f[1] + " at " + f[3] + " \u00b7 " + url, res, true);
            } else {
                res = runConnDirect("BUY", f);
            }
        } else if ("DELETE".equals(type)) {
            if (isConnDelete(f)) {
                res = runConnDirect("DELETE", f);
            } else {
                final String target = f.length > 1 ? f[1] : "";
                if (target.toLowerCase(Locale.US).startsWith("file")) throw new Exception("Deleting a chosen file needs the file picker.");
                res = callOnUi(() -> {
                    DelPlan plan = deletePlan(target);
                    for (Runnable r : plan.acts) r.run();
                    biz.save();
                    conns.log("DELETE", null, plan.summary.trim(), "Removed after confirmation and app lock re-authentication.", true);
                    return plan.summary.trim();
                });
            }
        } else {
            res = callOnUi(() -> runAction(f));
        }
        markAutonomyDone(bot, line);
        return res == null || res.trim().isEmpty() ? "Done" : res;
    }

    private String runHandsAutonomy(final Store.Bot bot, final String task, boolean sensitiveConfirmed) throws Exception {
        if (!prefs.getBoolean("screenControl", true)) throw new Exception("Screen control is off in Settings \u2192 Access.");
        if (!handsOn()) throw new Exception("Turn on SourceBots Hands first: Android Settings \u2192 Accessibility \u2192 SourceBots Hands.");
        if (!sensitiveConfirmed && HandsLogic.requiresFreshConfirmation(task)) throw new Exception("This Hands task needs a fresh confirmation first.");
        boolean anyAllowed = false;
        for (String k : prefs.getAll().keySet()) if (k.startsWith("handsAllow:") && prefs.getBoolean(k, false)) { anyAllowed = true; break; }
        if (!anyAllowed) throw new Exception("Allow at least one app in Hands \u2192 Allowed apps first.");
        final CountDownLatch done = new CountDownLatch(1);
        final String[] result = new String[1]; final Exception[] err = new Exception[1];
        ui.post(() -> {
            try {
                new HandsRun(prefs, bot, task, conns, (b, summary) -> { result[0] = summary; done.countDown(); }).start();
                moveTaskToBack(true);
            } catch (Exception e) { err[0] = e; done.countDown(); }
        });
        while (!done.await(500, TimeUnit.MILLISECONDS)) {
            if (AutonomyEngine.stopping()) HandsRun.stopAll("Stopped by you");
        }
        if (err[0] != null) throw err[0];
        return result[0] == null ? "Stopped." : result[0];
    }

    private void waitLatch(final CountDownLatch latch) throws Exception {
        while (!latch.await(250, TimeUnit.MILLISECONDS)) {
            if (AutonomyEngine.stopping()) ui.post(() -> { AlertDialog d = autonomyConfirm; if (d != null && d.isShowing()) { try { d.dismiss(); } catch (Exception ignored) {} } });
        }
    }

    private String askDialogBlocking(final String title, final String body, final String yes) throws Exception {
        if (AutonomyEngine.stopping()) return null;
        final CountDownLatch latch = new CountDownLatch(1);
        final String[] ans = new String[1];
        ui.post(() -> {
            if (AutonomyEngine.stopping()) { latch.countDown(); return; }
            final AlertDialog d = showThemed(themedDialog(title).setView(wrap(withText(body)))
                    .setPositiveButton(yes, (x, y) -> { ans[0] = yes; latch.countDown(); })
                    .setNegativeButton("Cancel", (x, y) -> latch.countDown()));
            autonomyConfirm = d;
            d.setOnDismissListener(x -> { dialogs.remove(d); if (autonomyConfirm == d) autonomyConfirm = null; latch.countDown(); });
        });
        waitLatch(latch);
        return AutonomyEngine.stopping() ? null : ans[0];
    }

    private String askAppLockBlocking(final String title, final String body) throws Exception {
        if (AutonomyEngine.stopping()) return null;
        final CountDownLatch latch = new CountDownLatch(1);
        final String[] pin = new String[1];
        ui.post(() -> {
            LinearLayout box = dialogBox();
            box.addView(dialogTextSmall(body));
            final EditText code = field(box, "App lock code", "", true);
            code.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            code.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            final TextView err = dialogTextSmall("");
            box.addView(err);
            final AlertDialog d = showThemed(themedDialog(title).setView(wrap(box)).setPositiveButton("Confirm", null).setNegativeButton("Cancel", (x, y) -> latch.countDown()));
            autonomyConfirm = d;
            d.setOnDismissListener(x -> { dialogs.remove(d); if (autonomyConfirm == d) autonomyConfirm = null; latch.countDown(); });
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                final String value = code.getText().toString();
                bg.execute(() -> {
                    final String why = AppLock.verifyForSensitive(prefs, value);
                    ui.post(() -> {
                        if (why != null) { code.setText(""); err.setText(why); return; }
                        pin[0] = "verified";
                        if (d.isShowing()) d.dismiss(); else latch.countDown();
                    });
                });
            });
        });
        waitLatch(latch);
        return AutonomyEngine.stopping() ? null : pin[0];
    }

    private String askHandsSensitiveAutonomy(final String task) throws Exception {
        if (AutonomyEngine.stopping()) return null;
        final CountDownLatch finalLatch = new CountDownLatch(1);
        final boolean[] submitted = {false};
        final String[] confirmed = new String[1];
        ui.post(() -> {
            LinearLayout box = dialogBox();
            box.addView(dialogTextSmall("Task: " + task + "\n\nThis task pays, buys, transfers or deletes. Payments, purchases, transfers and deletes always need a fresh confirmation naming the amount, merchant and source. Type the exact details below. Nothing runs until you confirm them and re-enter your app lock code."));
            final EditText amount = field(box, HandsLogic.isMoneyTask(task) ? "Exact amount (like 12.50)" : "Amount (not needed for a delete)", "", false);
            final EditText merchant = field(box, HandsLogic.isMoneyTask(task) ? "Exact merchant or recipient" : "Exact item or target to delete", "", false);
            final EditText source = field(box, "Exact source: card/account and site/app", "", false);
            final AlertDialog d = showThemed(themedDialog(HandsLogic.isMoneyTask(task) ? "Confirm payment task" : "Confirm delete task")
                    .setView(wrap(box)).setPositiveButton("Confirm details", null).setNegativeButton("Cancel", (x, y) -> finalLatch.countDown()));
            autonomyConfirm = d;
            d.setOnDismissListener(x -> { dialogs.remove(d); if (autonomyConfirm == d) autonomyConfirm = null; if (!submitted[0]) finalLatch.countDown(); });
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                final String a = amount.getText().toString(), m = merchant.getText().toString(), s = source.getText().toString();
                final String why = HandsLogic.confirmationProblem(task, a, m, s);
                if (why != null) { notDone(why); return; }
                submitted[0] = true;
                d.dismiss();
                new Thread(() -> {
                    try {
                        String ok = askAppLockBlocking("Confirm money or delete task", "Enter your app lock code to start this one confirmed task. It will stop if the bot tries a different amount, merchant or source.");
                        if (ok != null) confirmed[0] = HandsLogic.confirmedTask(task, a, m, s);
                    } catch (Exception ignored) {} finally { finalLatch.countDown(); }
                }, "autonomy-reauth").start();
            });
        });
        waitLatch(finalLatch);
        return AutonomyEngine.stopping() ? null : confirmed[0];
    }

    private String askAutonomyConfirm(final Store.Bot bot, final String[] f) throws Exception {
        if ("HANDS".equals(f[0])) return askHandsSensitiveAutonomy(f.length > 1 ? f[1] : "");
        String body;
        try { body = describe(f) + "\n\n" + whatHappens(f); } catch (Exception e) { body = whatHappens(f); }
        if ("BUY".equals(f[0])) return askDialogBlocking("Confirm purchase", body, "Confirm buy");
        if ("ITEM_REMOVE".equals(f[0])) return askDialogBlocking("Remove inventory item", body + "\n\nThis cannot be undone.", "Remove");
        if ("DELETE".equals(f[0])) {
            if (f.length < 2 || f[1].trim().toLowerCase(Locale.US).startsWith("file")) {
                ui.post(() -> notDone("Deleting a file you pick cannot run alone. Use More \u2192 Delete."));
                return null;
            }
            if (askDialogBlocking("Confirm delete", body, "Continue") == null) return null;
            return askAppLockBlocking("Confirm delete", "Enter your app lock code to confirm this delete.");
        }
        return null;
    }

    /** v0.9.0: destructive connection actions go through the same confirm + re-authentication path as action cards. */
    private void confirmDanger(final String[] f, String title, final String key, final Button btn) {
        confirmAction(f, title, key, btn);
    }

    private String runAction(String[] f) throws Exception {
        switch (f[0]) {
            case "SCHEDULE": {
                long start = Biz.parseWhen(f[2]);
                if (start < 0) throw new Exception("The date wasn't understood. Ask the bot for YYYY-MM-DD HH:MM.");
                double mins = Actions.num(f[3]);
                if (Double.isNaN(mins) || mins <= 0) mins = 60;
                long rem = start - 15 * 60000L;
                if (rem < System.currentTimeMillis()) rem = start;
                addReminder("event", "Coming up: " + f[1] + " at " + new java.text.SimpleDateFormat("h:mm a", Locale.US).format(start), rem, "", "", "");
                Intent i = new Intent(Intent.ACTION_INSERT).setData(android.provider.CalendarContract.Events.CONTENT_URI)
                        .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
                        .putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, start + (long) (mins * 60000))
                        .putExtra(android.provider.CalendarContract.Events.TITLE, f[1])
                        .putExtra(android.provider.CalendarContract.Events.EVENT_LOCATION, f[4]);
                try { startActivity(i); } catch (Exception e) { return "No calendar app found. The SourceBots reminder is set."; }
                return "Reminder set. Tap Save in your calendar.";
            }
            case "MESSAGE": {
                Intent i = Compose.intentFor(biz, f[1], f[2], f[3]);
                if (i == null) throw new Exception("No " + ("email".equalsIgnoreCase(f[1]) ? "email address" : "phone number") + " for " + f[2] + ". Add it in Business, Customers, or use sms, email or whatsapp.");
                try { startActivity(i); } catch (Exception e) { throw new Exception("No app on this tablet can open that (" + f[1] + ")."); }
                return null;
            }
            case "CUSTOMER": {
                JSONObject o = Biz.findByName(biz.customers, f[1]);
                if (o == null) { o = new JSONObject(); biz.customers.put(o); }
                o.put("name", f[1]);
                if (!f[2].isEmpty()) o.put("phone", f[2]);
                if (!f[3].isEmpty()) o.put("email", f[3]);
                if (!f[4].isEmpty()) o.put("notes", f[4]);
                biz.save(); return "Customer saved";
            }
            case "ITEM_ADD":
            case "ITEM_UPDATE": {
                JSONObject o = Biz.findByName(biz.items, f[1]);
                if (o == null) { if ("ITEM_UPDATE".equals(f[0])) throw new Exception(f[1] + " isn't in your inventory."); o = new JSONObject().put("name", f[1]); biz.items.put(o); }
                if (!Double.isNaN(Actions.num(f[2]))) o.put("qty", Actions.num(f[2]));
                if (!Double.isNaN(Actions.num(f[3]))) o.put("price", Actions.num(f[3]));
                if (f.length > 4 && !Double.isNaN(Actions.num(f[4]))) o.put("lowAt", Actions.num(f[4]));
                biz.save(); return "Inventory saved";
            }
            case "ITEM_REMOVE": {
                JSONObject o = Biz.findByName(biz.items, f[1]);
                if (o == null) throw new Exception(f[1] + " isn't in your inventory.");
                Biz.remove(biz.items, o); biz.save(); return "Removed";
            }
            case "ORDER": {
                double t = Actions.num(f[3]);
                String st = java.util.Arrays.asList(Biz.ORDER_STATUSES).contains(f[4].toLowerCase(Locale.US)) ? f[4].toLowerCase(Locale.US) : "new";
                int n = biz.nextOrder++;
                biz.orders.put(new JSONObject().put("number", n).put("customer", f[1]).put("items", f[2].replace(";", "\n")).put("total", Double.isNaN(t) ? 0 : t).put("status", st).put("created", System.currentTimeMillis()));
                biz.save(); return "Order #" + n + " saved";
            }
            case "ORDER_STATUS": {
                JSONObject o = biz.order((int) Actions.num(f[1]));
                if (o == null) throw new Exception("Order #" + f[1] + " isn't saved.");
                String st = f[2].toLowerCase(Locale.US);
                if (!java.util.Arrays.asList(Biz.ORDER_STATUSES).contains(st)) throw new Exception("Status must be new, paid, shipped or done.");
                o.put("status", st); biz.save(); return "Order #" + f[1] + " is " + st;
            }
            case "INVOICE": {
                JSONObject o = biz.order((int) Actions.num(f[1]));
                if (o == null) throw new Exception("Order #" + f[1] + " isn't saved.");
                makeInvoice(o); return null;
            }
            case "REMIND": {
                long w = Biz.parseWhen(f[3]);
                if (w < 0) throw new Exception("The date wasn't understood. Ask the bot for YYYY-MM-DD HH:MM.");
                boolean pay = "payment".equalsIgnoreCase(f[1]);
                addReminder(pay ? "payment" : "followup", (pay ? "Payment reminder: " : "Follow up: ") + f[2], w, f[4].toLowerCase(Locale.US), f[2], f[5]);
                return "Reminder set for " + Biz.fmt(w);
            }
            case "EXPENSE": {
                double a = Actions.num(f[2]);
                if (Double.isNaN(a)) throw new Exception("The amount wasn't understood.");
                String date = f[4].matches("\\d{4}-\\d{2}-\\d{2}") ? f[4] : Biz.DAY.format(new java.util.Date());
                biz.money.put(new JSONObject().put("type", "income".equalsIgnoreCase(f[1]) ? "income" : "expense").put("amount", Math.abs(a)).put("note", f[3]).put("date", date));
                biz.save(); return "Saved in Money";
            }
            case "DIAL": {
                String why = ExtrasLogic.refuseDial(f[1]);
                if (why != null) throw new Exception(why);
                startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + ExtrasLogic.dialNumber(f[1]))));
                return "Phone is open. You place the call.";
            }
            case "MAP": {
                pendingMapPlace = f[1];
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(ExtrasLogic.geoUri(f[1]))));
                return "Map opened.";
            }
            case "WEATHER": extraWeather(f[1]); return "Looking up the weather\u2026";
            case "TRANSLATE": {
                String prompt = ExtrasLogic.translatePrompt(f[1], f[2]);
                input.setText(prompt);
                input.setSelection(input.getText().length());
                return "Translation is in the message box. Tap SEND.";
            }
            case "CLIPBOARD": extraClipboard(); return null;
            case "RESEARCH": addResearch(f[1], f[2]); return "Saved in Research notes.";
            case "PICTURE": extraPicture("picture", f[1]); return null;
            case "VIDEO": extraPicture("video", f[1]); return null;
        }
        return null;
    }

    private void addReminder(String kind, String title, long when, String channel, String to, String text) throws Exception {
        JSONObject r = new JSONObject().put("id", java.util.UUID.randomUUID().toString()).put("kind", kind).put("title", title).put("when", when)
                .put("channel", channel).put("to", to).put("text", text).put("done", false);
        biz.reminders.put(r);
        biz.save();
        ReminderReceiver.schedule(this, r);
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7);
    }

    private void makeInvoice(JSONObject o) throws Exception {
        final Uri u = Invoice.make(this, biz, o);
        biz.invoices.put(new JSONObject().put("order", o.optInt("number")).put("customer", o.optString("customer")).put("total", o.optDouble("total")).put("uri", u.toString()).put("created", System.currentTimeMillis()));
        biz.save();
        showThemed(themedDialog("Invoice saved").setView(dialogText("INV-" + o.optInt("number") + " is in Download/SourceBots."))
                .setPositiveButton("Share", (x, y) -> sharePdf(u)).setNeutralButton("Open", (x, y) -> openPdf(u)).setNegativeButton("Close", null));
    }

    private void sharePdf(Uri u) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, "Share invoice"));
    }

    private void openPdf(Uri u) {
        try { startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/pdf").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
        catch (Exception e) { toast("No PDF viewer found"); }
    }

    private void showSummary() {
        final String s = biz.summary();
        showThemed(themedDialog("Daily summary").setView(wrap(withText(s))).setPositiveButton("Copy", (x, y) -> copy(s)).setNegativeButton("Close", null));
    }

    private void open(Intent i, String what) {
        if (i == null) { toast("No " + what + " saved for this customer"); return; }
        try { startActivity(i); } catch (Exception e) { toast("No app found for " + what); }
    }

    // ===== Business page: Today, Customers, Inventory, Orders, Invoices, Reminders, Money =====

    private View businessView() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(12), dp(4), dp(12), dp(20));
        sv.addView(col);
        section(col, biz.businessName.isEmpty() ? "Business" : biz.businessName);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setPadding(0, dp(8), 0, dp(6));
        hs.addView(tabs);
        for (final String t : new String[]{"Today", "Customers", "Inventory", "Orders", "Invoices", "Reminders", "Money"}) {
            TextView p = pill(t, t.equals(bizTab));
            p.setContentDescription(t + (t.equals(bizTab) ? ", selected" : ""));
            p.setOnClickListener(v -> { bizTab = t; show("business"); });
            tabs.addView(p, pillParams());
        }
        col.addView(hs);
        try {
            switch (bizTab) {
                case "Customers": customersTab(col); break;
                case "Inventory": inventoryTab(col); break;
                case "Orders": ordersTab(col); break;
                case "Invoices": invoicesTab(col); break;
                case "Reminders": remindersTab(col); break;
                case "Money": moneyTab(col); break;
                default: todayTab(col);
            }
        } catch (Exception e) { col.addView(systemRow("Couldn't show this list: " + e.getMessage(), null)); }
        return sv;
    }

    void addButton(LinearLayout col, String label, View.OnClickListener l) {
        Button b = goldButton(label);
        b.setAllCaps(false);
        b.setContentDescription(label);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42));
        lp.topMargin = dp(4); lp.bottomMargin = dp(4);
        col.addView(b, lp);
    }

    void empty(LinearLayout col, String s) {
        TextView e = new TextView(this);
        e.setText(s);
        e.setTextColor(th.night ? c("#FAF7F2") : th.fieldText);
        e.setTextSize(15);
        e.setPadding(dp(4), dp(12), dp(4), 0);
        col.addView(e);
    }

    /** One record row: title, detail, optional alert flag, and small pill buttons. */
    void bizRow(LinearLayout col, String title, String detail, String flag, String[] labels, View.OnClickListener[] acts) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackground(rounded(th.night ? c("#99000000") : c("#E6FFFFFF"), th.fieldStroke, 14));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(16);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(th.night ? Color.WHITE : th.fieldText);
        top.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (flag != null) {
            TextView fl = pill(flag, false);
            fl.setTextColor(th.sysText);
            fl.setBackground(rounded(th.sysBg, th.sysStroke, 15));
            top.addView(fl, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(26)));
        }
        row.addView(top);
        if (detail != null && !detail.isEmpty()) {
            TextView d = new TextView(this);
            d.setText(detail);
            d.setTextSize(14);
            d.setTextColor(th.night ? c("#FAF7F2") : th.fieldText);
            row.addView(d);
        }
        if (labels != null && labels.length > 0) {
            LinearLayout btns = new LinearLayout(this);
            btns.setPadding(0, dp(6), 0, 0);
            for (int i = 0; i < labels.length; i++) {
                TextView p = pill(labels[i], i == 0);
                p.setContentDescription(labels[i] + ": " + title);
                p.setOnClickListener(acts[i]);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
                lp.rightMargin = dp(6);
                btns.addView(p, lp);
            }
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            hs.addView(btns);
            row.addView(hs);
        }
        row.setContentDescription(title + ". " + (flag == null ? "" : flag + ". ") + (detail == null ? "" : detail));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        col.addView(row, lp);
    }

    private void form(String title, String[] labels, String[] values, final Form done) {
        LinearLayout box = dialogBox();
        final EditText[] e = new EditText[labels.length];
        for (int i = 0; i < labels.length; i++) {
            e[i] = field(box, labels[i], values[i] == null ? "" : values[i], false);
            if (labels[i].startsWith("Items") || labels[i].startsWith("Notes")) { e[i].setSingleLine(false); e[i].setMinLines(2); }
            if (labels[i].startsWith("Phone")) e[i].setInputType(InputType.TYPE_CLASS_PHONE);
            if (labels[i].startsWith("Email")) e[i].setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        }
        showThemed(themedDialog(title).setView(wrap(box)).setPositiveButton("Save", (x, y) -> {
            String[] v = new String[e.length];
            for (int i = 0; i < e.length; i++) v[i] = e[i].getText().toString().trim();
            try { done.done(v); biz.save(); show("business"); } catch (Exception ex) { toast(ex.getMessage()); }
        }).setNegativeButton("Cancel", null));
    }

    /** v0.9.0: business record deletes ask once, then re-authenticate with the app lock code. */
    private void confirmRemove(final String what, final Runnable r) {
        showThemed(themedDialog("Remove " + what + "?").setView(dialogText("This removes the saved record. It cannot be undone."))
                .setPositiveButton("Continue", (x, y) -> reauthAndRun("Confirm removal", "Enter your app lock code to remove " + what + ".", () -> {
                    r.run(); biz.save();
                    conns.log("DELETE", null, what, "Removed after confirmation and app lock re-authentication.", true);
                    show("business");
                }))
                .setNegativeButton("Cancel", null));
    }

    private void todayTab(LinearLayout col) {
        addButton(col, biz.businessName.isEmpty() ? "Set business name (for invoices)" : "Change business name", v ->
                form("Business name", new String[]{"Business name"}, new String[]{biz.businessName}, x -> biz.businessName = x[0]));
        final String s = biz.summary();
        bizRow(col, "Daily summary", s, null, new String[]{"Copy"}, new View.OnClickListener[]{v -> copy(s)});
    }

    private void customersTab(LinearLayout col) {
        addButton(col, "+ Add customer", v -> form("Add customer", new String[]{"Name", "Phone (with country code for WhatsApp)", "Email", "Notes"}, new String[4], x -> {
            if (x[0].isEmpty()) throw new Exception("Name is needed");
            biz.customers.put(new JSONObject().put("name", x[0]).put("phone", x[1]).put("email", x[2]).put("notes", x[3]));
        }));
        if (biz.customers.length() == 0) empty(col, "No customers yet. Add one here, or a bot can suggest one for you to confirm.");
        for (final JSONObject c : Biz.list(biz.customers)) {
            String d = c.optString("phone") + (c.optString("email").isEmpty() ? "" : "  \u00B7  " + c.optString("email")) + (c.optString("notes").isEmpty() ? "" : "\n" + c.optString("notes"));
            bizRow(col, c.optString("name"), d.trim(), null, new String[]{"Text", "Email", "WhatsApp", "Edit", "Remove"}, new View.OnClickListener[]{
                    v -> open(Compose.intentFor(biz, "sms", c.optString("name"), ""), "phone number"),
                    v -> open(Compose.intentFor(biz, "email", c.optString("name"), ""), "email"),
                    v -> open(Compose.intentFor(biz, "whatsapp", c.optString("name"), ""), "phone number"),
                    v -> form("Edit customer", new String[]{"Name", "Phone (with country code for WhatsApp)", "Email", "Notes"},
                            new String[]{c.optString("name"), c.optString("phone"), c.optString("email"), c.optString("notes")}, x -> {
                                if (x[0].isEmpty()) throw new Exception("Name is needed");
                                c.put("name", x[0]).put("phone", x[1]).put("email", x[2]).put("notes", x[3]);
                            }),
                    v -> confirmRemove(c.optString("name"), () -> Biz.remove(biz.customers, c))});
        }
    }

    private void inventoryTab(LinearLayout col) {
        addButton(col, "+ Add item", v -> form("Add item", new String[]{"Item", "Quantity", "Price", "Low-stock level"}, new String[]{"", "", "", "2"}, x -> {
            if (x[0].isEmpty()) throw new Exception("Item name is needed");
            biz.items.put(new JSONObject().put("name", x[0]).put("qty", nz(x[1])).put("price", nz(x[2])).put("lowAt", nz(x[3])));
        }));
        if (biz.items.length() == 0) empty(col, "No items yet.");
        for (final JSONObject i : Biz.list(biz.items)) {
            bizRow(col, i.optString("name"), "Quantity " + Biz.fmtQty(i.optDouble("qty")) + "  \u00B7  Price " + Biz.money(i.optDouble("price")) + "  \u00B7  Low at " + Biz.fmtQty(i.optDouble("lowAt")),
                    Biz.low(i) ? "Low stock" : null, new String[]{"Edit", "Remove"}, new View.OnClickListener[]{
                            v -> form("Edit item", new String[]{"Item", "Quantity", "Price", "Low-stock level"},
                                    new String[]{i.optString("name"), Biz.fmtQty(i.optDouble("qty")), Biz.money(i.optDouble("price")), Biz.fmtQty(i.optDouble("lowAt"))}, x -> {
                                        if (x[0].isEmpty()) throw new Exception("Item name is needed");
                                        i.put("name", x[0]).put("qty", nz(x[1])).put("price", nz(x[2])).put("lowAt", nz(x[3]));
                                    }),
                            v -> confirmRemove(i.optString("name"), () -> Biz.remove(biz.items, i))});
        }
    }

    private static double nz(String s) { double d = Actions.num(s); return Double.isNaN(d) ? 0 : d; }

    private void ordersTab(LinearLayout col) {
        addButton(col, "+ Add order", v -> form("Add order", new String[]{"Customer", "Items (one per line)", "Total", "Status (new, paid, shipped, done)"}, new String[]{"", "", "", "new"}, x -> {
            if (x[0].isEmpty()) throw new Exception("Customer is needed");
            String st = java.util.Arrays.asList(Biz.ORDER_STATUSES).contains(x[3].toLowerCase(Locale.US)) ? x[3].toLowerCase(Locale.US) : "new";
            biz.orders.put(new JSONObject().put("number", biz.nextOrder++).put("customer", x[0]).put("items", x[1]).put("total", nz(x[2])).put("status", st).put("created", System.currentTimeMillis()));
        }));
        if (biz.orders.length() == 0) empty(col, "No orders yet.");
        List<JSONObject> l = Biz.list(biz.orders);
        Collections.reverse(l);
        for (final JSONObject o : l) {
            bizRow(col, "#" + o.optInt("number") + "  " + o.optString("customer"), o.optString("items") + "\nTotal " + Biz.money(o.optDouble("total")) + "  \u00B7  " + o.optString("status"),
                    "new".equals(o.optString("status")) ? "Unpaid" : null, new String[]{"Status", "Invoice", "Remove"}, new View.OnClickListener[]{
                            v -> {
                                final AlertDialog[] d = new AlertDialog[1];
                                d[0] = showThemed(themedDialog("Order #" + o.optInt("number")).setSingleChoiceItems(Biz.ORDER_STATUSES,
                                        java.util.Arrays.asList(Biz.ORDER_STATUSES).indexOf(o.optString("status")), (x, w) -> {
                                            try { o.put("status", Biz.ORDER_STATUSES[w]); } catch (Exception ignored) {}
                                            biz.save(); d[0].dismiss(); show("business");
                                        }).setNegativeButton("Cancel", null));
                            },
                            v -> { try { makeInvoice(o); } catch (Exception e) { toast("Invoice not made: " + e.getMessage()); } },
                            v -> confirmRemove("Order #" + o.optInt("number"), () -> Biz.remove(biz.orders, o))});
        }
    }

    private void invoicesTab(LinearLayout col) {
        if (biz.invoices.length() == 0) empty(col, "No invoices yet. Open Orders and tap Invoice on an order.");
        List<JSONObject> l = Biz.list(biz.invoices);
        Collections.reverse(l);
        for (final JSONObject i : l) {
            final Uri u = Uri.parse(i.optString("uri"));
            bizRow(col, "INV-" + i.optInt("order") + "  " + i.optString("customer"), "Total " + Biz.money(i.optDouble("total")) + "  \u00B7  " + Biz.fmt(i.optLong("created")) + "\nDownload/SourceBots", null,
                    new String[]{"Share", "Open", "Remove from list"}, new View.OnClickListener[]{v -> sharePdf(u), v -> openPdf(u),
                            v -> confirmRemove("This invoice entry (the PDF stays in Downloads)", () -> Biz.remove(biz.invoices, i))});
        }
    }

    private void remindersTab(LinearLayout col) {
        if (biz.reminders.length() == 0) empty(col, "No reminders yet. Bots can suggest schedules, payment reminders and follow-ups for you to confirm.");
        List<JSONObject> l = Biz.list(biz.reminders);
        Collections.sort(l, (a, b) -> Long.compare(a.optLong("when"), b.optLong("when")));
        for (final JSONObject r : l) {
            boolean done = r.optBoolean("done");
            boolean late = !done && r.optLong("when") < System.currentTimeMillis();
            String d = Biz.fmt(r.optLong("when")) + (r.optString("channel").isEmpty() ? "" : "\nDraft by " + r.optString("channel") + " to " + r.optString("to") + ": \u201C" + r.optString("text") + "\u201D");
            bizRow(col, (done ? "\u2713 " : "") + r.optString("title"), d, late ? "Due" : null,
                    new String[]{r.optString("channel").isEmpty() ? "Open app" : "Open draft", done ? "Not done" : "Mark done", "Remove"}, new View.OnClickListener[]{
                            v -> { if (r.optString("channel").isEmpty()) toast(r.optString("title")); else open(Compose.intentFor(biz, r.optString("channel"), r.optString("to"), r.optString("text")), r.optString("channel") + " contact"); },
                            v -> { try { r.put("done", !r.optBoolean("done")); } catch (Exception ignored) {} if (r.optBoolean("done")) ReminderReceiver.cancel(this, r); else ReminderReceiver.schedule(this, r); biz.save(); show("business"); },
                            v -> confirmRemove(r.optString("title"), () -> { ReminderReceiver.cancel(this, r); Biz.remove(biz.reminders, r); })});
        }
    }

    private void moneyTab(LinearLayout col) {
        double[] t = biz.monthTotals();
        bizRow(col, "This month", "Income " + Biz.money(t[0]) + "\nExpenses " + Biz.money(t[1]) + "\nNet " + Biz.money(t[0] - t[1]), t[0] - t[1] < 0 ? "Negative" : null, null, null);
        addButton(col, "+ Add expense or income", v -> form("Money entry", new String[]{"Type (expense or income)", "Amount", "Note", "Date (YYYY-MM-DD)"},
                new String[]{"expense", "", "", Biz.DAY.format(new java.util.Date())}, x -> {
                    double a = Actions.num(x[1]);
                    if (Double.isNaN(a)) throw new Exception("Amount is needed");
                    biz.money.put(new JSONObject().put("type", x[0].toLowerCase(Locale.US).startsWith("inc") ? "income" : "expense").put("amount", Math.abs(a)).put("note", x[2])
                            .put("date", x[3].matches("\\d{4}-\\d{2}-\\d{2}") ? x[3] : Biz.DAY.format(new java.util.Date())));
                }));
        String ym = Biz.DAY.format(new java.util.Date()).substring(0, 7);
        List<JSONObject> l = Biz.list(biz.money);
        Collections.reverse(l);
        int n = 0;
        for (final JSONObject m : l) {
            if (!m.optString("date").startsWith(ym)) continue;
            n++;
            bizRow(col, ("income".equals(m.optString("type")) ? "+ " : "\u2212 ") + Biz.money(m.optDouble("amount")) + "  " + m.optString("note"), m.optString("date") + "  \u00B7  " + m.optString("type"), null,
                    new String[]{"Remove"}, new View.OnClickListener[]{v -> confirmRemove("This entry", () -> Biz.remove(biz.money, m))});
        }
        if (n == 0) empty(col, "No entries this month.");
    }

    // ===== Connections: EMAIL / POST / BUY / DELETE / DO =====

    private String describeConn(String[] f) {
        try {
            if ("DELETE".equals(f[0]) && !isConnDelete(f)) return "Will remove:\n" + deletePlan(f[1]).summary;
            if ("BUY".equals(f[0]) && f.length > 4 && f[4].toLowerCase(Locale.US).startsWith("http"))
                return f[1] + " from " + f[2] + " at " + f[3] + "\n" + f[4];
            ConnRun.Req r = previewConn(f);
            return r.preview;
        } catch (Exception e) { return e.getMessage(); }
    }

    private boolean isConnDelete(String[] f) {
        return conns.find(f[1]) != null && "delete".equals(conns.find(f[1]).kind);
    }

    private ConnSpec pickConn(String kind, String name) throws Exception {
        if (name != null && !name.isEmpty()) {
            ConnSpec c = conns.find(name);
            if (c != null) return c;
            throw new Exception("No connection named \u201C" + name + "\u201D. Add it in Settings, Connections.");
        }
        ConnSpec c = conns.firstOfKind(kind);
        if (c == null) throw new Exception("No " + kind + " connection yet. Add one in Settings, Connections.");
        return c;
    }

    private Map<String, String> paramsFrom(String[] f, int start) {
        StringBuilder b = new StringBuilder();
        for (int i = start; i < f.length; i++) if (f[i] != null && !f[i].isEmpty()) { if (b.length() > 0) b.append("; "); b.append(f[i]); }
        String s = b.toString();
        if (s.contains("=")) return ConnSpec.kv(s);
        return new LinkedHashMap<>();
    }

    private ConnRun.Req previewConn(String[] f) throws Exception {
        ConnSpec c; Map<String, String> p = new LinkedHashMap<>();
        if ("EMAIL".equals(f[0])) {
            boolean named = conns.find(f[1]) != null;
            c = pickConn("email", named ? f[1] : null);
            int i = named ? 2 : 1;
            p = paramsFrom(f, i);
            if (p.isEmpty()) { if (i < f.length) p.put("to", f[i]); if (i + 1 < f.length) p.put("subject", f[i + 1]); if (i + 2 < f.length) p.put("text", f[i + 2]); }
        } else if ("POST".equals(f[0])) {
            boolean named = conns.find(f[1]) != null;
            c = pickConn("post", named ? f[1] : null);
            p = paramsFrom(f, named ? 2 : 1);
            if (p.isEmpty()) { StringBuilder t = new StringBuilder(); for (int i = named ? 2 : 1; i < f.length; i++) { if (t.length() > 0) t.append(" | "); t.append(f[i]); } p.put("text", t.toString()); }
        } else if ("DO".equals(f[0]) || "BUY".equals(f[0]) || "DELETE".equals(f[0])) {
            String kind = "DO".equals(f[0]) ? "other" : f[0].toLowerCase(Locale.US);
            boolean named = conns.find(f[1]) != null;
            c = pickConn(kind, named ? f[1] : ("DO".equals(f[0]) ? f[1] : null));
            p = paramsFrom(f, named || "DO".equals(f[0]) ? 2 : 1);
        } else throw new Exception("Not a connection action.");
        java.util.List<String> miss = conns.missingSecrets(c);
        if (!miss.isEmpty()) throw new Exception("Save the secret " + miss.get(0) + " on the " + c.name + " connection first.");
        return conns.build(c, p);
    }

    private void startConnAction(final String[] f, final String key, final Button btn) {
        try {
            if ("SEV".equals(f[0]) || "GSAI".equals(f[0])) {
                String r = sendToApp(f[0], f[1]);
                boolean ok = r.startsWith("Sent to");
                conns.log(f[0], null, f[1], r, ok);
                if (ok && key != null) prefs.edit().putBoolean(key, true).apply();
                if (btn != null) btn.setText(ok ? "✓ Sent" : "Not sent");
                toast(r);
                return;
            }
            if ("BUY".equals(f[0]) && f.length > 4 && f[4].toLowerCase(Locale.US).startsWith("http")) {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(f[4])));
                conns.log("BUY", null, f[1] + " at " + f[3] + " \u00b7 " + f[4], "Opened the store page. You pay there.", true);
                if (key != null) prefs.edit().putBoolean(key, true).apply();
                if (btn != null) btn.setText("\u2713 Done");
                toast("Opened the store page. You pay there.");
                return;
            }
            if ("DELETE".equals(f[0]) && !isConnDelete(f)) { runDelete(f[1], key, btn); return; }
            ConnSpec c; Map<String, String> p;
            // rebuild from previewConn's rules
            if ("EMAIL".equals(f[0])) {
                boolean named = conns.find(f[1]) != null;
                c = pickConn("email", named ? f[1] : null);
                int i = named ? 2 : 1;
                p = paramsFrom(f, i);
                if (p.isEmpty()) { if (i < f.length) p.put("to", f[i]); if (i + 1 < f.length) p.put("subject", f[i + 1]); if (i + 2 < f.length) p.put("text", f[i + 2]); }
            } else if ("POST".equals(f[0])) {
                boolean named = conns.find(f[1]) != null;
                c = pickConn("post", named ? f[1] : null);
                p = paramsFrom(f, named ? 2 : 1);
                if (p.isEmpty()) { StringBuilder t = new StringBuilder(); for (int i = named ? 2 : 1; i < f.length; i++) { if (t.length() > 0) t.append(" | "); t.append(f[i]); } p.put("text", t.toString()); }
            } else {
                String kind = "DO".equals(f[0]) ? "other" : f[0].toLowerCase(Locale.US);
                boolean named = conns.find(f[1]) != null;
                c = pickConn(kind, named ? f[1] : ("DO".equals(f[0]) ? f[1] : null));
                p = paramsFrom(f, named || "DO".equals(f[0]) ? 2 : 1);
            }
            sendConn(c, p, f[0], key, btn);
        } catch (Exception e) {
            if (btn != null) { btn.setText("Retry"); btn.setEnabled(true); btn.setContentDescription("Retry: " + e.getMessage()); }
            showThemed(themedDialog("Not done").setView(dialogText(e.getMessage())).setPositiveButton("OK", null));
        }
    }

    private void sendConn(final ConnSpec c, final Map<String, String> p, final String type, final String key, final Button btn) {
        final ConnRun.Req r;
        try { r = conns.build(c, p); }
        catch (Exception e) { showThemed(themedDialog("Not done").setView(dialogText(e.getMessage())).setPositiveButton("OK", null)); return; }
        final boolean readsVault = !c.vaultRefs().isEmpty();
        final Runnable send = () -> {
            if (readsVault) conns.log("HANDOVER", c, "Used saved " + String.join(", ", c.vaultRefs()) + " for " + c.name, "filled after app lock re-authentication", true);
            sendConnNow(c, r, type, key, btn);
        };
        if ("EMAIL".equals(type) || "email".equals(c.kind)) {
            showThemed(themedDialog("Send this email?").setView(wrap(withText("Using " + c.name + "\n\n" + r.preview)))
                    .setPositiveButton("Cancel", null)
                    .setNegativeButton("Send", (x, y) -> {
                        if (readsVault) reauthAndRun("Use saved login or card?", "Enter your app lock code to let " + c.name + " read " + String.join(", ", c.vaultRefs()) + ".", send);
                        else send.run();
                    }));
            return;
        }
        if (readsVault) reauthAndRun("Use saved login or card?", "Enter your app lock code to let " + c.name + " read " + String.join(", ", c.vaultRefs()) + ".", send);
        else send.run();
    }

    private void sendConnNow(final ConnSpec c, final ConnRun.Req r, final String type, final String key, final Button btn) {
        if (btn != null) { btn.setEnabled(false); btn.setText("Sending\u2026"); }
        bg.execute(() -> {
            try {
                String res = conns.send(c, r);
                conns.log(type, c, r.preview, res, true);
                ui.post(() -> {
                    if (key != null) prefs.edit().putBoolean(key, true).apply();
                    if (btn != null) { btn.setEnabled(true); btn.setText("\u2713 Done"); }
                    toast(res);
                    if (messageList != null) messageList.announceForAccessibility(res);
                });
            } catch (Exception e) {
                String msg = e.getMessage() == null ? e.toString() : e.getMessage();
                conns.log(type, c, r.preview, msg, false);
                reportIssue("CONNECTION_SEND", msg, String.valueOf(type));
                ui.post(() -> {
                    if (btn != null) { btn.setEnabled(true); btn.setText("Retry"); }
                    showThemed(themedDialog("Not done").setView(dialogText(msg)).setPositiveButton("OK", null));
                });
            }
        });
    }

    static final class DelPlan { String summary = ""; java.util.List<Runnable> acts = new ArrayList<>(); }

    private DelPlan deletePlan(String target) throws Exception {
        DelPlan p = new DelPlan();
        String t = target == null ? "" : target.trim();
        if (t.isEmpty()) throw new Exception("Say what to delete.");
        if (t.equalsIgnoreCase("file") || t.equalsIgnoreCase("a file") || t.toLowerCase(Locale.US).startsWith("file ")) {
            p.summary = "A file you pick next (from this tablet's files).";
            p.acts.add(() -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                startActivityForResult(i, REQ_DEL_FILE);
            });
            return p;
        }
        String low = t.toLowerCase(Locale.US);
        for (final Store.Bot b : new ArrayList<>(store.bots)) if (b.name.equalsIgnoreCase(t) || low.equals("bot " + b.name.toLowerCase(Locale.US))) {
            p.summary += "\u2022 Bot \u201C" + b.name + "\u201D, its chat and its tasks\n";
            p.acts.add(() -> {
                store.bots.remove(b);
                java.util.List<Store.Task> keep = new ArrayList<>();
                for (Store.Task x : store.tasks) if (!b.id.equals(x.botId)) keep.add(x);
                store.tasks.clear(); store.tasks.addAll(keep); store.saveTasks();
                store.saveMessages(b.id, new ArrayList<Store.Msg>());
                store.saveBots();
                if (current == b) { current = store.bots.isEmpty() ? null : store.bots.get(0); msgs = current == null ? new ArrayList<Store.Msg>() : store.messages(current.id); }
            });
        }
        if (low.equals("this chat") || low.equals("chat") || low.endsWith(" chat")) {
            if (current != null) {
                p.summary += "\u2022 Chat with " + current.name + "\n";
                final Store.Bot b = current;
                p.acts.add(() -> { msgs.clear(); store.saveMessages(b.id, msgs); if ("chat".equals(screen)) show("chat"); });
            }
        }
        for (final Store.Task x : new ArrayList<>(store.tasks)) if (x.title.equalsIgnoreCase(t) || low.equals("task " + x.title.toLowerCase(Locale.US))) {
            p.summary += "\u2022 Task \u201C" + x.title + "\u201D\n";
            p.acts.add(() -> { store.tasks.remove(x); store.saveTasks(); });
        }
        for (final JSONObject o : Biz.list(biz.customers)) if (o.optString("name").equalsIgnoreCase(t) || low.equals("customer " + o.optString("name").toLowerCase(Locale.US))) {
            p.summary += "\u2022 Customer \u201C" + o.optString("name") + "\u201D\n";
            p.acts.add(() -> Biz.remove(biz.customers, o));
        }
        for (final JSONObject o : Biz.list(biz.items)) if (o.optString("name").equalsIgnoreCase(t) || low.equals("item " + o.optString("name").toLowerCase(Locale.US))) {
            p.summary += "\u2022 Inventory item \u201C" + o.optString("name") + "\u201D\n";
            p.acts.add(() -> Biz.remove(biz.items, o));
        }
        if (low.startsWith("order ") || low.startsWith("#")) {
            JSONObject o = biz.order((int) Actions.num(t));
            if (o != null) { final JSONObject fo = o; p.summary += "\u2022 Order #" + o.optInt("number") + "\n"; p.acts.add(() -> Biz.remove(biz.orders, fo)); }
        }
        for (final JSONObject o : Biz.list(biz.reminders)) if (o.optString("title").equalsIgnoreCase(t)) {
            p.summary += "\u2022 Reminder \u201C" + o.optString("title") + "\u201D\n";
            p.acts.add(() -> { ReminderReceiver.cancel(this, o); Biz.remove(biz.reminders, o); });
        }
        if (p.acts.isEmpty()) throw new Exception("Nothing named \u201C" + t + "\u201D was found to delete.");
        return p;
    }

    private void runDelete(String target, final String key, final Button btn) {
        try {
            final DelPlan p = deletePlan(target);
            if (p.acts.size() == 1 && target.trim().toLowerCase(Locale.US).startsWith("file")) { p.acts.get(0).run(); return; }
            for (Runnable r : p.acts) r.run();
            biz.save();
            conns.log("DELETE", null, p.summary.trim(), "Removed from this app.", true);
            if (key != null) prefs.edit().putBoolean(key, true).apply();
            if (btn != null) btn.setText("\u2713 Done");
            toast("Removed");
            show(screen);
        } catch (Exception e) { showThemed(themedDialog("Not done").setView(dialogText(e.getMessage())).setPositiveButton("OK", null)); }
    }

    private void finishDeleteFile(final Uri uri) {
        pendingDelFile = uri;
        final String name = uri.getLastPathSegment();
        confirmDeleteWithReauth("Delete this file?", "File: " + name + "\n\nThis permanently deletes the file you picked. It cannot be undone.", () -> {
            try {
                if (getContentResolver().delete(uri, null, null) > 0) {
                    conns.log("DELETE", null, "File " + name, "Deleted after confirmation and app lock re-authentication.", true);
                    toast("File deleted");
                } else throw new Exception("The file could not be deleted. Some folders don't allow it.");
            } catch (Exception e) { toast(e.getMessage()); conns.log("DELETE", null, "File " + name, String.valueOf(e.getMessage()), false); }
        });
    }

    private void showActivity() {
        String t = "AUTONOMOUS ACTIONS\n" + AutonomyLog.read(getFilesDir()) + "\n\nALL ACTIVITY\n" + conns.activityText();
        showThemed(themedDialog("Activity log").setView(wrap(withText(t)))
                .setPositiveButton("Copy", (x, y) -> copy(t)).setNegativeButton("Close", null));
    }

    private void manualEmail() {
        LinearLayout box = dialogBox();
        final ConnSpec c;
        try { c = pickConn("email", null); } catch (Exception e) { showThemed(themedDialog("Email").setView(dialogText(e.getMessage())).setPositiveButton("Connections\u2026", (x, y) -> showConnections()).setNegativeButton("Cancel", null)); return; }
        box.addView(dialogTextSmall("Using " + c.name + ". The email is sent when you tap Send."));
        final EditText to = field(box, "To", "", false);
        final EditText sub = field(box, "Subject", "", false);
        final EditText body = field(box, "Message", "", false);
        body.setSingleLine(false); body.setMinLines(3);
        showThemed(themedDialog("Email").setView(wrap(box)).setPositiveButton("Send", (x, y) -> {
            Map<String, String> p = new LinkedHashMap<>();
            p.put("to", to.getText().toString().trim());
            p.put("subject", sub.getText().toString().trim());
            p.put("text", body.getText().toString());
            sendConn(c, p, "EMAIL", null, null);
        }).setNegativeButton("Cancel", null));
    }

    private void manualPost() {
        LinearLayout box = dialogBox();
        final ConnSpec c;
        try { c = pickConn("post", null); } catch (Exception e) { showThemed(themedDialog("Post").setView(dialogText(e.getMessage())).setPositiveButton("Connections\u2026", (x, y) -> showConnections()).setNegativeButton("Cancel", null)); return; }
        box.addView(dialogTextSmall("Using " + c.name + ". This is sent when you tap Post."));
        final EditText body = field(box, "Text", "", false);
        body.setSingleLine(false); body.setMinLines(3);
        showThemed(themedDialog("Post").setView(wrap(box)).setPositiveButton("Post", (x, y) -> {
            Map<String, String> p = new LinkedHashMap<>(); p.put("text", body.getText().toString());
            sendConn(c, p, "POST", null, null);
        }).setNegativeButton("Cancel", null));
    }

    private void manualBuy() {
        LinearLayout box = dialogBox();
        final EditText item = field(box, "Item", "", false);
        final EditText store = field(box, "Store", "", false);
        final EditText price = field(box, "Price", "", false);
        final EditText url = field(box, "Page to open (https://\u2026)", "", false);
        box.addView(dialogTextSmall("Buy opens the page right away. You pay there. No card is stored."));
        final AlertDialog d = showThemed(themedDialog("Buy").setView(wrap(box))
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Buy", (x, y) -> {
                    String u = url.getText().toString().trim();
                    if (!u.toLowerCase(Locale.US).startsWith("https://") && !u.toLowerCase(Locale.US).startsWith("http://")) { toast("Need an https:// page"); return; }
                    startConnAction(new String[]{"BUY", item.getText().toString().trim(), store.getText().toString().trim(), price.getText().toString().trim(), u}, null, null);
                }));
    }

    private void manualDelete() {
        LinearLayout box = dialogBox();
        final EditText t = field(box, "What to delete (bot, chat, task, customer, item, order, reminder)", "", false);
        Button file = goldButton("Delete a file\u2026");
        file.setAllCaps(false);
        file.setContentDescription("Pick a file to delete");
        file.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            try { startActivityForResult(i, REQ_DEL_FILE); } catch (Exception e) { toast("No file picker found"); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        lp.topMargin = dp(8);
        box.addView(file, lp);
        showThemed(themedDialog("Delete").setView(wrap(box)).setPositiveButton("Delete", (x, y) -> {
            try {
                confirmDanger(new String[]{"DELETE", t.getText().toString().trim(), "", "", "", "", ""}, "Delete", null, null);
            } catch (Exception e) { toast(e.getMessage()); }
        }).setNegativeButton("Cancel", null));
    }

    private void manualDo() {
        if (conns.list.isEmpty()) { showThemed(themedDialog("Do").setView(dialogText("No connections yet. Add one in Settings, Connections.")).setPositiveButton("Connections\u2026", (x, y) -> showConnections()).setNegativeButton("Cancel", null)); return; }
        LinearLayout box = dialogBox();
        label(box, "Connection");
        final RadioGroup rg = new RadioGroup(this);
        for (int i = 0; i < conns.list.size(); i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(4000 + i);
            rb.setText(conns.list.get(i).name + " (" + conns.list.get(i).kindLabel() + ")");
            rb.setTextColor(th.dialogText);
            rb.setButtonTintList(ColorStateList.valueOf(c(GOLD)));
            rg.addView(rb);
        }
        rg.check(4000);
        box.addView(rg);
        final EditText kv = field(box, "Values (k=v; k=v)", "", false);
        kv.setSingleLine(false);
        showThemed(themedDialog("Do").setView(wrap(box)).setPositiveButton("Do it", (x, y) -> {
            ConnSpec c = conns.list.get(rg.getCheckedRadioButtonId() - 4000);
            sendConn(c, ConnSpec.kv(kv.getText().toString()), "DO", null, null);
        }).setNegativeButton("Cancel", null));
    }

    // ===== Connections UI: templates, paste JSON/curl, editor, Test =====

    private void showConnections() {
        LinearLayout col = dialogBox();
        section(col, "Your connections" + (conns.list.isEmpty() ? "" : "  (" + conns.list.size() + ")"));
        if (conns.list.isEmpty()) col.addView(dialogTextSmall("None yet. Add one from a template, or paste a JSON block or a curl command."));
        for (final ConnSpec c : new ArrayList<>(conns.list)) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(8), 0, dp(8));
            TextView n = new TextView(this);
            n.setText(c.name + "  \u00b7  " + c.kindLabel() + ("smtp".equals(c.type) ? "  \u00b7  SMTP" : ""));
            n.setTextColor(th.dialogText);
            n.setTextSize(16);
            n.setTypeface(Typeface.DEFAULT_BOLD);
            n.setContentDescription(c.name + ", " + c.kindLabel() + ". Double-tap to edit.");
            n.setOnClickListener(v -> editConn(c, null));
            row.addView(n);
            LinearLayout btns = new LinearLayout(this);
            TextView test = pill("Test", true);
            test.setContentDescription("Test " + c.name);
            test.setOnClickListener(v -> testConn(c));
            btns.addView(test, pillParams());
            TextView ed = pill("Edit", false);
            ed.setContentDescription("Edit " + c.name);
            ed.setOnClickListener(v -> editConn(c, null));
            btns.addView(ed, pillParams());
            TextView rm = pill("Remove", false);
            rm.setContentDescription("Remove " + c.name);
            rm.setOnClickListener(v -> showThemed(themedDialog("Remove " + c.name + "?").setView(dialogText("This only removes the connection from SourceBots. Secrets stay until you overwrite them."))
                    .setPositiveButton("Remove", (x, y) -> { conns.list.remove(c); conns.save(); showConnections(); })
                    .setNegativeButton("Keep", null)));
            btns.addView(rm, pillParams());
            row.addView(btns);
            col.addView(row);
        }
        addButton(col, "+ From a template", v -> pickTemplate());
        addButton(col, "Paste JSON or curl", v -> pasteConn());
        showThemed(themedDialog("Connections").setView(wrap(col)).setPositiveButton("Close", null));
    }

    private void pickTemplate() {
        showThemed(themedDialog("Add from a template").setItems(ConnSpec.TEMPLATE_NAMES, (x, w) -> editConn(ConnSpec.template(w), null)).setNegativeButton("Cancel", null));
    }

    private void pasteConn() {
        LinearLayout box = dialogBox();
        box.addView(dialogTextSmall("Paste a JSON connection (a block starting with { ) or a curl command. Token and Authorization values are turned into secrets and are not kept in plain text."));
        final EditText t = field(box, "JSON or curl", "", false);
        t.setSingleLine(false);
        t.setMinLines(6);
        t.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        showThemed(themedDialog("Paste a connection").setView(wrap(box)).setPositiveButton("Parse", (x, y) -> {
            try {
                ConnSpec.Pasted p = ConnSpec.parsePaste(t.getText().toString());
                editConn(p.conn, p.secrets);
            } catch (Exception e) { toast(e.getMessage()); }
        }).setNegativeButton("Cancel", null));
    }

    private void editConn(final ConnSpec existing, final Map<String, String> pasted) {
        final boolean create = !conns.list.contains(existing);
        final ConnSpec c = existing;
        LinearLayout box = dialogBox();
        final EditText name = field(box, "Name", c.name, false);
        label(box, "Kind");
        final RadioGroup kinds = new RadioGroup(this);
        final String[] kindIds = ConnSpec.KINDS, kindLabs = {"Email", "Post", "Buy", "Delete", "Other"};
        for (int i = 0; i < kindIds.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(5000 + i);
            rb.setText(kindLabs[i]);
            rb.setTextColor(th.dialogText);
            rb.setButtonTintList(ColorStateList.valueOf(c(GOLD)));
            kinds.addView(rb);
            if (kindIds[i].equals(c.kind)) kinds.check(5000 + i);
        }
        if (kinds.getCheckedRadioButtonId() == -1) kinds.check(5004);
        box.addView(kinds);
        final EditText labelF = field(box, "Label (for Other)", c.label, false);
        label(box, "Type");
        final RadioGroup types = new RadioGroup(this);
        RadioButton http = new RadioButton(this); http.setId(5101); http.setText("HTTPS request"); http.setTextColor(th.dialogText); http.setButtonTintList(ColorStateList.valueOf(c(GOLD))); types.addView(http);
        RadioButton smtp = new RadioButton(this); smtp.setId(5102); smtp.setText("SMTP email"); smtp.setTextColor(th.dialogText); smtp.setButtonTintList(ColorStateList.valueOf(c(GOLD))); types.addView(smtp);
        types.check("smtp".equals(c.type) ? 5102 : 5101);
        box.addView(types);
        box.addView(dialogTextSmall("Buy and Delete always ask you to confirm; Delete asks again and re-authenticates with your app lock code. Email, Post and Other run when you ask."));
        section(box, "SMTP");
        final EditText host = field(box, "Host", c.host, false);
        final EditText port = field(box, "Port", String.valueOf(c.port <= 0 ? 465 : c.port), false);
        port.setInputType(InputType.TYPE_CLASS_NUMBER);
        label(box, "Security");
        final RadioGroup sec = new RadioGroup(this);
        RadioButton ssl = new RadioButton(this); ssl.setId(5201); ssl.setText("SSL (port 465)"); ssl.setTextColor(th.dialogText); ssl.setButtonTintList(ColorStateList.valueOf(c(GOLD))); sec.addView(ssl);
        RadioButton tls = new RadioButton(this); tls.setId(5202); tls.setText("STARTTLS (port 587)"); tls.setTextColor(th.dialogText); tls.setButtonTintList(ColorStateList.valueOf(c(GOLD))); sec.addView(tls);
        sec.check("starttls".equals(c.security) ? 5202 : 5201);
        box.addView(sec);
        final EditText user = field(box, "Username", c.user, false);
        final EditText from = field(box, "From address", c.from, false);
        final EditText secretName = field(box, "Password secret name", c.secret.isEmpty() ? "SMTP_PASSWORD" : c.secret, false);
        final EditText secretVal = field(box, "App password or SMTP password", "", true);
        secretVal.setHint(KeyBox.hasSecret(prefs, c.secret) ? "Saved and encrypted. Leave blank to keep it." : "Paste the password here");
        section(box, "HTTPS");
        final EditText method = field(box, "Method", c.method, false);
        final EditText url = field(box, "URL (https:// only)", c.url, false);
        final EditText headers = field(box, "Headers (one per line, Name: value)", c.headers, false);
        headers.setSingleLine(false); headers.setMinLines(2);
        final EditText body = field(box, "Body (use {{name}} for values, {{secret:NAME}} for secrets)", c.body, false);
        body.setSingleLine(false); body.setMinLines(3);
        section(box, "Secrets");
        box.addView(dialogTextSmall("Each {{secret:NAME}} or SMTP password is stored encrypted. It is never shown again, logged, or sent to the brain."));
        final LinkedHashMap<String, EditText> secretFields = new LinkedHashMap<>();
        java.util.Set<String> names = new java.util.LinkedHashSet<>(c.secretNames());
        if (pasted != null) names.addAll(pasted.keySet());
        for (String n : names) {
            if (n.equals(c.secret) || n.equals(secretName.getText().toString().trim())) continue;
            EditText e = field(box, n, "", true);
            e.setHint(KeyBox.hasSecret(prefs, n) ? "Saved and encrypted. Leave blank to keep it." : "Paste the secret here");
            if (pasted != null && pasted.get(n) != null && !pasted.get(n).isEmpty()) e.setText(pasted.get(n));
            secretFields.put(n, e);
        }
        if (pasted != null && pasted.containsKey(c.secret) && !pasted.get(c.secret).isEmpty()) secretVal.setText(pasted.get(c.secret));
        Button test = goldButton("Test");
        test.setAllCaps(false);
        test.setContentDescription("Test this connection");
        test.setOnClickListener(v -> {
            applyConnFields(c, name, kinds, kindIds, labelF, types, host, port, sec, user, from, secretName, method, url, headers, body);
            try { saveSecrets(secretName.getText().toString().trim(), secretVal.getText().toString(), secretFields); } catch (Exception e) { toast("Couldn't encrypt a secret"); return; }
            testConn(c);
        });
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        tp.topMargin = dp(10);
        box.addView(test, tp);
        showThemed(themedDialog(create ? "New connection" : "Edit " + c.name).setView(wrap(box))
                .setPositiveButton("Save", (x, y) -> {
                    applyConnFields(c, name, kinds, kindIds, labelF, types, host, port, sec, user, from, secretName, method, url, headers, body);
                    if (c.name.isEmpty()) { toast("Give it a name"); return; }
                    try { saveSecrets(c.secret, secretVal.getText().toString(), secretFields); } catch (Exception e) { toast("Couldn't encrypt a secret, so it was not saved"); return; }
                    if (create) conns.list.add(c);
                    conns.save();
                    toast("Saved");
                }).setNegativeButton("Cancel", null));
    }

    private void applyConnFields(ConnSpec c, EditText name, RadioGroup kinds, String[] kindIds, EditText labelF, RadioGroup types,
                                 EditText host, EditText port, RadioGroup sec, EditText user, EditText from, EditText secretName,
                                 EditText method, EditText url, EditText headers, EditText body) {
        c.name = name.getText().toString().trim();
        int k = kinds.getCheckedRadioButtonId();
        c.kind = k >= 5000 && k - 5000 < kindIds.length ? kindIds[k - 5000] : "other";
        c.label = labelF.getText().toString().trim();
        c.type = types.getCheckedRadioButtonId() == 5102 ? "smtp" : "http";
        c.host = host.getText().toString().trim();
        try { c.port = Integer.parseInt(port.getText().toString().trim()); } catch (Exception e) { c.port = "starttls".equals(c.security) ? 587 : 465; }
        c.security = sec.getCheckedRadioButtonId() == 5202 ? "starttls" : "ssl";
        c.user = user.getText().toString().trim();
        c.from = from.getText().toString().trim();
        c.secret = secretName.getText().toString().trim();
        c.method = method.getText().toString().trim().isEmpty() ? "POST" : method.getText().toString().trim().toUpperCase(Locale.US);
        c.url = url.getText().toString().trim();
        c.headers = headers.getText().toString();
        c.body = body.getText().toString();
        if (!c.body.isEmpty()) c.bodyType = c.body.trim().startsWith("{") || c.body.trim().startsWith("[") ? "json" : "form";
        c.policy = ("buy".equals(c.kind) || "delete".equals(c.kind)) ? "confirm" : "auto";   // v0.9.0: buy/delete UI always confirms
    }

    private void saveSecrets(String smtpName, String smtpVal, Map<String, EditText> fields) throws Exception {
        if (smtpName != null && !smtpName.isEmpty() && smtpVal != null && !smtpVal.trim().isEmpty()) KeyBox.putSecret(prefs, smtpName, smtpVal.trim());
        for (Map.Entry<String, EditText> e : fields.entrySet()) {
            String v = e.getValue().getText().toString().trim();
            if (!v.isEmpty()) KeyBox.putSecret(prefs, e.getKey(), v);
        }
    }

    private void testConn(final ConnSpec c) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("to", c.from.isEmpty() ? c.user : c.from);
        p.put("subject", "SourceBots test");
        p.put("text", "This is a test from SourceBots on this tablet.");
        for (String k : c.placeholders()) if (!p.containsKey(k)) p.put(k, "1");
        final ConnRun.Req r;
        try { r = conns.build(c, p); }
        catch (Exception e) { showThemed(themedDialog("Test " + c.name).setView(dialogText(e.getMessage())).setPositiveButton("OK", null)); return; }
        showThemed(themedDialog("Test " + c.name).setView(wrap(withText("This will be sent:\\n\\n" + r.preview)))
                .setPositiveButton("Send test", (x, y) -> sendConn(c, p, "TEST", null, null))
                .setNegativeButton("Cancel", null));
    }


    // ===== v0.8.16: Settings as a full screen; every item opens its own interactive sub-page with a Back button =====

    private int settingsText() { return th.night ? c("#FAF7F2") : th.fieldText; }
    private int settingsCardFill() { return th.night ? Color.argb(120, 0, 0, 0) : Color.argb(215, 255, 253, 248); }

    private LinearLayout settingsColumn(ScrollView[] out) {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(10), dp(20), dp(32));
        sv.addView(col);
        out[0] = sv;
        return col;
    }

    private TextView settingsTitle(LinearLayout col, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTypeface(SourceSuiteUi.MEDIUM);
        t.setTextSize(SuiteStyle.SP_TITLE + 3);
        t.setLetterSpacing(SuiteStyle.LS_TITLE);
        t.setTextColor(th.night ? c("#F3DFAE") : th.dialogAccent);
        t.setAccessibilityHeading(true);
        t.setPadding(0, dp(6), 0, dp(4));
        col.addView(t);
        return t;
    }

    private TextView settingsNote(LinearLayout col, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTypeface(SourceSuiteUi.TEXT);
        t.setTextSize(SuiteStyle.SP_BODY);
        t.setTextColor(settingsText());
        t.setLineSpacing(0, SuiteStyle.LINE_SPACING);
        t.setPadding(0, dp(6), 0, dp(6));
        col.addView(t);
        return t;
    }

    private LinearLayout settingsCard(LinearLayout col) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(12), dp(16), dp(14));
        card.setBackground(new GoldTrim(dens, new int[]{settingsCardFill()}, SuiteStyle.RADIUS_CARD, 1f));   // crisp hairline metallic gold border
        card.setElevation(dp(2));   // subtle executive elevation
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        col.addView(card, lp);
        return card;
    }

    private Button settingsButton(LinearLayout parent, String label, View.OnClickListener l) {
        Button b = goldButton(label);
        b.setOnClickListener(v -> { haptic(v); l.onClick(v); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        lp.topMargin = dp(8);
        parent.addView(b, lp);
        return b;
    }

    private View settingsBackBar(String label, final String target) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        Button back = goldButton("\u2039  Back");
        back.setContentDescription("Back to " + ("chat".equals(target) ? "chat" : "Settings"));
        back.setOnClickListener(v -> { haptic(v); show(target); });
        row.addView(back, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
        TextView t = new TextView(this);
        t.setText(label);
        t.setTypeface(SourceSuiteUi.MEDIUM);
        t.setTextSize(SuiteStyle.SP_HEADING);
        t.setTextColor(th.night ? c("#F3DFAE") : th.dialogAccent);
        t.setPadding(dp(14), 0, 0, 0);
        row.addView(t);
        row.setPadding(0, dp(4), 0, dp(8));
        return row;
    }

    private View settingsRow(final String id) {
        int i = SettingsPages.indexOf(id);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(14), dp(14));
        row.setBackground(new GoldTrim(dens, new int[]{settingsCardFill()}, SuiteStyle.RADIUS_CARD, 1f));
        row.setElevation(dp(2));
        row.setClickable(true);
        row.setFocusable(true);
        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(SettingsPages.TITLES[i]);
        t.setTypeface(SourceSuiteUi.MEDIUM);
        t.setTextSize(16.5f);
        t.setTextColor(settingsText());
        txt.addView(t);
        TextView sub = new TextView(this);
        sub.setText(settingsSummary(id));
        sub.setTypeface(SourceSuiteUi.TEXT);
        sub.setTextSize(SuiteStyle.SP_CAPTION + 1);
        sub.setTextColor(th.night ? c("#D9C48A") : th.meta);
        sub.setPadding(0, dp(2), 0, 0);
        txt.addView(sub);
        row.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView chev = new TextView(this);
        chev.setText("\u203A");
        chev.setTextSize(24);
        chev.setTextColor(th.night ? c("#E2BE62") : c("#A47620"));
        row.addView(chev);
        row.setContentDescription(SettingsPages.TITLES[i] + ". " + settingsSummary(id) + ". Opens its own page.");
        row.setOnClickListener(v -> { haptic(v); show(SettingsPages.screenFor(id)); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        row.setLayoutParams(lp);
        row.setMinimumHeight(dp(60));
        return row;
    }

    private String settingsSummary(String id) {
        int i = SettingsPages.indexOf(id);
        try {
            if ("brain".equals(id)) return "Now: " + Brain.modeLabel(Brain.mode(prefs)) + (Brain.bridgeNow(prefs) && "free".equals(Brain.mode(prefs)) ? " \u00b7 Source Cloud connected" : "");
            if ("cloud".equals(id)) return Brain.bridgeNow(prefs) ? SourceCloudBridge.label(SourceCloudBridge.bridgeModel(prefs.getString("model", ""))) + " \u00b7 " + "connected automatically" : "Using your own saved key";
            if ("appearance".equals(id)) return th.night ? "Now: Night" : "Now: Day";
            if ("access-online".equals(id)) return prefs.getBoolean("online", true) ? "On" : "Off";
            if ("access-screen".equals(id)) return prefs.getBoolean("screenControl", true) ? "On" : "Off";
            if ("voice".equals(id)) return "Source Voice: " + SourceVoice.label(neuralVoiceId());
        } catch (Exception ignored) {}
        return SettingsPages.SUBTITLES[i];
    }

    private View settingsListView() {
        ScrollView[] h = new ScrollView[1];
        LinearLayout col = settingsColumn(h);
        col.addView(settingsBackBar("Settings", "chat"));
        settingsTitle(col, "Settings");
        settingsNote(col, "Tap any item to open its own page. " + AppVersion.LABEL);
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        final EditText q = new EditText(this);
        q.setHint("Search settings");
        q.setSingleLine(true);
        q.setTextSize(SuiteStyle.SP_BODY);
        q.setTypeface(SourceSuiteUi.TEXT);
        q.setTextColor(settingsText());
        q.setHintTextColor(th.night ? c("#B0B0B0") : th.hint);
        q.setBackground(new GoldTrim(dens, new int[]{th.night ? th.fieldBg : c("#F2FFFFFF")}, SuiteStyle.RADIUS_INPUT, 1f));
        q.setPadding(dp(14), dp(12), dp(14), dp(12));
        q.setContentDescription("Search settings");
        LinearLayout.LayoutParams qp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qp.topMargin = dp(8);
        col.addView(q, qp);
        col.addView(list);
        final TextView none = settingsNote(col, "No settings match.");
        none.setVisibility(View.GONE);
        final Runnable fill = () -> {
            list.removeAllViews();
            java.util.List<String> ids = SettingsPages.search(q.getText().toString());
            for (String id : ids) list.addView(settingsRow(id));
            none.setVisibility(ids.isEmpty() ? View.VISIBLE : View.GONE);
        };
        q.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable s) { fill.run(); }
        });
        fill.run();
        return h[0];
    }

    private View settingsPageView(String id) {
        ScrollView[] h = new ScrollView[1];
        LinearLayout col = settingsColumn(h);
        int i = SettingsPages.indexOf(id);
        col.addView(settingsBackBar("Settings", SettingsPages.ROOT));
        settingsTitle(col, SettingsPages.TITLES[i]);
        switch (id) {
            case "brain": settingsBrainPage(col); break;
            case "cloud": settingsCloudPage(col); break;
            case "conversation": settingsConversationPage(col); break;
            case "memory": settingsMemoryPage(col); break;
            case "voice": settingsVoicePage(col); break;
            case "appearance": settingsAppearancePage(col); break;
            case "access-online": settingsAccessPage(col, "Online / web access (web search and browser)", "online", "When off, web search, web pictures and the in-app browser say online access is off."); break;
            case "access-screen": settingsAccessPage(col, "Screen control and navigation (Hands)", "screenControl", "When off, Hands won't control the screen. Hands also needs 'SourceBots Hands' turned on in Android Accessibility."); break;
            case "lock": settingsLockPage(col); break;
            case "connections": { LinearLayout card = settingsCard(col); settingsNote(card, "How SourceBots itself sends email, posts, buys, deletes or calls an API. Secrets are encrypted with Android Keystore. The brain only sees names, not passwords or URLs."); settingsButton(card, "Connections\u2026", v -> showConnections()); settingsButton(card, "Activity log", v -> showActivity()); break; }
            case "activity": { LinearLayout card = settingsCard(col); settingsNote(card, "Every connection that ran, with the time and result."); settingsButton(card, "Open Activity log", v -> showActivity()); break; }
            case "github": { LinearLayout card = settingsCard(col); settingsNote(card, "Change, build and install Great Source AI, Sevz, SourceBots and new apps through your private GitHub repos."); settingsButton(card, "GitHub & Play Store setup\u2026", v -> build().showSetup()); settingsButton(card, "Updates (SourceBots, GSAI, Sevz)\u2026", v -> { try { showUpdates(); } catch (Exception e) { toast("Couldn't open Updates"); } }); break; }
            case "apps": { LinearLayout card = settingsCard(col); settingsNote(card, "Change or create apps. You review every change and confirm before anything is built or installed."); settingsButton(card, "Change or create apps\u2026", v -> build().showApps()); break; }
            case "runtime": { LinearLayout card = settingsCard(col); settingsNote(card, RuntimeHost.summary() + ". Local apps such as Termux can create bots, send prompts, read transcripts and schedule wake-ups. A bot is deleted only after you say yes to one confirmation."); settingsButton(card, "Open Bot runtime panel\u2026", v -> showRuntimePanel()); settingsButton(card, "Copy runtime API token", v -> copyRuntimeToken()); break; }
            case "sevz": settingsSevzPage(col); break;
            case "capabilities": { LinearLayout card = settingsCard(col); settingsNote(card, "Bots can email, post, buy and delete for you. Buy always asks first. Delete asks first and re-authenticates with your app lock code. Payments use the payment PIN and always show amount, merchant and source. Nothing is claimed done until the app says so."); settingsButton(card, "Connections\u2026", v -> showConnections()); break; }
            case "works": { LinearLayout card = settingsCard(col); settingsNote(card, NOT_YET); settingsButton(card, "What works and what's not yet", v -> show("works")); break; }
            case "about": { LinearLayout card = settingsCard(col); settingsNote(card, AppVersion.LABEL + " \u2014 " + AppVersion.HARDWARE + ".\nHealth and honesty: " + EcosystemProtocol.intelligenceNote() + "\nNew in 0.9.0: shared ecosystem protocol (IdeaBrief, BotPlan, BuildPacket, GitHubRun, BuildReport, IssueEvent); work-branch commits with pull requests instead of direct main commits; fresh payment confirmation for amount, merchant and source; two-step deletes with app lock re-authentication; persistent exponential lockout; GitHub Issues outbox; honest About/Health note.\nNew in 0.8.18: former doable items are in the app (chat attach, streaming typed chat, task notifications, widget, tile, camera, photo describe/OCR, PDF pick, weather, maps, dial, contacts, print, translation, clipboard, research notes, assistant button, fingerprint or face beside the code). Declined items stay refused and are enforced in this build.\nNew in 0.8.17: What works matches the app (web search, in-app https browser, Source Voice, bot runtime, sister-app hand-off), the in-app browser is https only, voice input asks for the microphone, empty send is explained, and Play-ready SDK 35. New in 0.8.16: Source Cloud AI Bridge connected automatically with no key to paste, including the frontier Grok 4.7 option; warm, continuous conversational flow with saved memory; every Settings item opens its own page with Back; crisper executive gold-trim finish on the approved zero-blue v7 palette."); settingsButton(card, "About SourceBots (full notes)", v -> showAboutDialog()); break; }
        }
        return h[0];
    }

    private void showAboutDialog() {
        showThemed(themedDialog("About").setView(wrap(withText("" + AppVersion.LABEL + " \u2014 " + AppVersion.HARDWARE + ".\n\n" + EcosystemProtocol.intelligenceNote() + "\n\nHardware sign-off is tracked in HARDWARE-TEST-CHECKLIST.md. Features are not marked verified on a tablet until that checklist is signed off."))).setPositiveButton("OK", null));
    }

    private void settingsBrainPage(LinearLayout col) {
        LinearLayout card = settingsCard(col);
        settingsNote(card, "For all bots unless a bot has its own setting (Edit bot \u2192 Brain). Changes save as soon as you pick.");
        if (Brain.bridgeNow(prefs)) settingsNote(card, "\u2713 " + SourceCloudBridge.CONNECTED);
        final RadioGroup rg = brainPicker(Brain.mode(prefs), false);
        card.addView(rg);
        rg.setOnCheckedChangeListener((g, sel) -> {
            String bm = sel >= 3000 ? Brain.MODES[sel - 3000] : "free";
            if ("paid".equals(bm) && !"paid".equals(Brain.mode(prefs))) {
                showThemed(themedDialog("Allow paid models?").setView(dialogText("Paid models cost money through Source Cloud or your own saved key every time a bot or a code change uses them. Free models and the tablet cost nothing. You can switch back anytime."))
                        .setPositiveButton("Keep free", (x, y) -> g.check(3000 + Math.max(0, java.util.Arrays.asList(Brain.MODES).indexOf(Brain.mode(prefs)))))
                        .setNegativeButton("Allow paid", (x, y) -> { prefs.edit().putString("brainMode", "paid").apply(); toast("Paid models allowed"); }));
                return;
            }
            prefs.edit().putString("brainMode", bm).apply();
            brainPill.setText(Brain.label(prefs));
            toast("Brain: " + Brain.modeLabel(bm));
        });
    }

    private void settingsCloudPage(LinearLayout col) {
        LinearLayout card = settingsCard(col);
        final boolean bridge = Brain.bridgeNow(prefs);
        settingsNote(card, bridge ? "\u2713 " + SourceCloudBridge.CONNECTED : "You're using your own saved key, sent only to the Base URL below.");
        settingsNote(card, "Tap a model to use it. It saves right away.");
        final String saved = prefs.getString("model", Brain.DEFAULT_MODEL);
        final String activeBridge = SourceCloudBridge.bridgeModel(saved);
        for (int kk = 0; kk < SourceCloudBridge.MODELS.length; kk++) {
            final String id = SourceCloudBridge.MODELS[kk]; final String lab = SourceCloudBridge.LABELS[kk];
            boolean on = bridge ? id.equals(activeBridge) : id.equals(saved);
            Button b = goldButton((on ? "\u2713  " : "") + lab);
            b.setContentDescription(lab + (on ? ", selected" : ""));
            b.setOnClickListener(v -> { haptic(v); prefs.edit().putString("model", id).apply(); toast("Model: " + lab); show(screen); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
            lp.topMargin = dp(8);
            card.addView(b, lp);
        }
        if (!saved.isEmpty() && !SourceCloudBridge.isBridgeModel(saved)) settingsNote(card, "Also saved: " + saved + (bridge ? " (used only with your own key; Source Cloud uses " + SourceCloudBridge.label(activeBridge) + ")" : ""));

        LinearLayout adv = settingsCard(col);
        settingsNote(adv, "Free models and your own key (optional)");
        final EditText model = field(adv, "Model (blank = best free model)", saved, false);
        model.setHint("blank = best free model");
        settingsButton(adv, "Pick a free model\u2026", v -> build().pickFreeModel(model, false));
        final EditText base = field(adv, "Base URL (OpenAI-compatible)", prefs.getString("baseUrl", Brain.DEFAULT_BASE), false);
        final EditText key = field(adv, "Your key (optional)", "", true);
        key.setHint(KeyBox.has(prefs) ? "Saved and encrypted. Leave blank to keep it." : "Optional. Leave blank to use Source Cloud.");
        settingsNote(adv, "A key you save is encrypted with Android Keystore on this tablet and only sent to the Base URL above. SourceBots works without one.");
        settingsButton(adv, "Save", v -> {
            String b = base.getText().toString().trim();
            if (!b.isEmpty() && !b.startsWith("https://")) { toast("Base URL must start with https:// (not saved)"); return; }
            String m = model.getText().toString().trim();
            String whyM = m.isEmpty() ? null : BuildLogic.refuseModel(m, "paid".equals(Brain.mode(prefs)) || SourceCloudBridge.isBridgeModel(m));
            if (whyM != null) { toast(whyM + " (model not saved)"); return; }
            prefs.edit().putString("baseUrl", b.isEmpty() ? Brain.DEFAULT_BASE : b).putString("model", m).apply();
            String kk = key.getText().toString().trim();
            if (!kk.isEmpty()) try { KeyBox.put(prefs, kk); } catch (Exception e) { toast("Couldn't encrypt the key, so it was not saved"); }
            toast("Saved");
            show(screen);
        });
        if (KeyBox.has(prefs)) settingsButton(adv, "Remove saved key (use Source Cloud)", v -> { KeyBox.clear(prefs); toast("Key removed. Source Cloud is connected automatically."); show(screen); });
    }

    private void settingsConversationPage(LinearLayout col) {
        LinearLayout card = settingsCard(col);
        settingsNote(card, "Every bot talks like a warm, sharp teammate: natural contractions, plain sentences, matching your length and energy, never scripted lines. Bots keep the thread across turns, use saved memory, apply your corrections right away, and ask for one confirmation only before consequential actions.");
        settingsNote(card, "This is built in for all bots. A bot's own personality (Edit bot \u2192 Personality) still sets its tone on top.");
        settingsButton(card, "See the conversation style guide", v -> showThemed(themedDialog("Conversation style").setView(wrap(dialogText(ConversationStyle.FLOW.trim()))).setPositiveButton("Back", null)));
    }

    private void settingsMemoryPage(LinearLayout col) {
        LinearLayout card = settingsCard(col);
        BotRuntime rt = RuntimeHost.runtime;
        java.util.List<LongMemory.Record> recs = new ArrayList<>();
        try { if (rt != null) recs = rt.longMemory.list("all", null, 0, 0, 40); } catch (Exception ignored) {}
        settingsNote(card, "Your bots get these saved facts in every request, together with the recent conversation. Facts like \"my favorite ... is\", \"remember that ...\" or \"I prefer ...\" are saved automatically.");
        if (recs.isEmpty()) settingsNote(card, rt == null ? "Memory is still starting. Open this page again in a moment." : "Nothing saved yet.");
        StringBuilder sb = new StringBuilder();
        for (LongMemory.Record r : recs) sb.append("\u2022 [").append(r.kind).append("] ").append(r.text).append('\n');
        if (sb.length() > 0) settingsNote(card, sb.toString().trim());
        settingsButton(card, "Refresh", v -> show(screen));
    }

    private void settingsVoicePage(LinearLayout col) {
        LinearLayout card = settingsCard(col);
        settingsNote(card, "Source Voice: a free, real-person neural voice (Kokoro-82M) that runs in Termux on this tablet (127.0.0.1:8096), shared by SourceBots, Sevz and Great Source AI. When it isn't running, SourceBots uses Android's voice.");
        card.addView(accessSwitchDefault("Real-person voice (Source Voice)", "neuralVoice", true));
        final TextView nvShow = settingsNote(card, "Voice: " + SourceVoice.label(neuralVoiceId()));
        final TextView nvStatus = settingsNote(card, "Checking Source Voice\u2026");
        voiceBg.execute(() -> { SourceVoice.forget(); final boolean up = SourceVoice.available(); ui.post(() -> nvStatus.setText(up ? "\u2713 Source Voice is running (" + SourceVoice.engine() + ")" : "\u2717 Source Voice isn't running. Android's voice is used until it is.")); });
        settingsButton(card, "Choose a Source Voice voice\u2026", v -> pickNeuralVoice(nvShow));
        settingsButton(card, "Set up Source Voice in Termux", v -> saveSourceVoice());
    }

    private void settingsAppearancePage(LinearLayout col) {
        LinearLayout card = settingsCard(col);
        settingsNote(card, th.night ? "Now: Night. The Day / Night switch is also in the top bar." : "Now: Day. The Day / Night switch is also in the top bar.");
        settingsButton(card, th.night ? "Switch to Day" : "Switch to Night", v -> toggleTheme());
    }

    private void settingsAccessPage(LinearLayout col, String text, String key, String note) {
        LinearLayout card = settingsCard(col);
        card.addView(accessSwitch(text, key));
        settingsNote(card, note + " Saves as soon as you flip it.");
    }

    private void settingsLockPage(LinearLayout col) {
        LinearLayout card = settingsCard(col);
        settingsNote(card, "SourceBots asks for your code only when it starts fresh or when you tap Lock now. Switching apps, Home, screen timeout and DeX or Multi-Window never ask again. Fingerprint or face sits beside the code and does not replace it.");
        settingsButton(card, "\uD83D\uDD12  Lock now", v -> lockNow());
        if (AppLock.canBiometric(this)) settingsButton(card, "Try fingerprint or face", v -> { lock.setVisibility(View.VISIBLE); lock.bringToFront(); locked = true; lock.tryBiometric(); });
        settingsButton(card, "Set as the tablet assistant button", v -> requestAssistantRole());
        settingsButton(card, "Change code", v -> {
            lock.setVisibility(View.VISIBLE);
            lock.bringToFront();
            locked = true;
            lock.changeCode(() -> { hideLock(); toast("Done"); });
        });
    }

    private void settingsSevzPage(LinearLayout col) {
        LinearLayout card = settingsCard(col);
        settingsNote(card, "Uses Sev's brain running in Termux on this tablet. Start it with jarvis-start first. Sev answers with his own memory; the bot's name and instructions go in front of each message. Only the newest message is sent.");
        settingsNote(card, "sevz".equals(Brain.mode(prefs)) ? "Now: the Sevz core is the brain for all bots." : "Now: " + Brain.modeLabel(Brain.mode(prefs)));
        if (!"sevz".equals(Brain.mode(prefs))) settingsButton(card, "Use the Sevz core for all bots", v -> { prefs.edit().putString("brainMode", "sevz").apply(); brainPill.setText(Brain.label(prefs)); toast("Brain: Sevz core"); show(screen); });
        else settingsButton(card, "Switch back to Source Cloud", v -> { prefs.edit().putString("brainMode", "free").apply(); brainPill.setText(Brain.label(prefs)); toast("Brain: " + Brain.modeLabel("free")); show(screen); });
    }

    private void showSettings() { show(SettingsPages.ROOT); }   // v0.8.16: Settings is a full screen of pages

    // ===== Settings: brain choice. Key typed by her at runtime, encrypted with Android Keystore. =====

    static final String SECTION_TAG = "sb-section", SECTION_LINE_TAG = "sb-section-line", SEARCH_TAG = "sb-search";

    private void showSettingsLegacyDialog() {
        LinearLayout box = dialogBox();
        box.addView(SourceSuiteUi.searchHeader(this, dens, th.dialogAccent));   // v0.8.4: Search section above Settings
        final LinearLayout searchRow = settingsSearchRow(box);   // v0.8.3: live Search settings at the top
        section(box, "Brain");
        box.addView(dialogTextSmall("For all bots unless a bot has its own setting (Edit bot \u2192 Brain). Paid is off unless you switch it on."));
        final RadioGroup rg = brainPicker(Brain.mode(prefs), false);
        box.addView(rg);
        section(box, "Cloud brain");
        final EditText base = field(box, "Base URL (OpenAI-compatible)", prefs.getString("baseUrl", Brain.DEFAULT_BASE), false);
        final EditText model = field(box, "Model (blank = best free model)", prefs.getString("model", Brain.DEFAULT_MODEL), false);
        model.setHint("blank = best free model");
        addBtn(box, "Pick a free model\u2026", v -> build().pickFreeModel(model, false));
        final EditText key = field(box, "Your key", "", true);
        key.setHint(KeyBox.has(prefs) ? "Saved and encrypted. Leave blank to keep it." : "Paste your key here");
        box.addView(dialogTextSmall("Your key is encrypted with Android Keystore on this tablet and only sent to the Base URL above. SourceBots ships with no key."));
        if (KeyBox.has(prefs)) {
            Button rm = goldButton("Remove saved key");
            rm.setAllCaps(false);
            rm.setOnClickListener(v -> { KeyBox.clear(prefs); toast("Key removed"); key.setHint("Paste your key here"); v.setVisibility(View.GONE); show(screen); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
            lp.topMargin = dp(6);
            box.addView(rm, lp);
        }
        section(box, "Access");   // v0.8.3 toggles, saved as soon as you flip them
        box.addView(accessSwitch("Online / web access (web search and browser)", "online"));
        box.addView(accessSwitch("Screen control and navigation (Hands)", "screenControl"));
        section(box, "Voice");   // v0.8.6 Source Voice, the same real-person voice as Sevz and Great Source AI
        box.addView(dialogTextSmall("Source Voice: a free, real-person neural voice (Kokoro-82M) that runs in Termux on this tablet (127.0.0.1:8096), shared by SourceBots, Sevz and Great Source AI. When it isn't running, SourceBots uses Android's voice."));
        box.addView(accessSwitchDefault("Real-person voice (Source Voice)", "neuralVoice", true));
        final TextView nvShow = dialogTextSmall("Voice: " + SourceVoice.label(neuralVoiceId()));
        box.addView(nvShow);
        final TextView nvStatus = dialogTextSmall("Checking Source Voice\u2026");
        box.addView(nvStatus);
        voiceBg.execute(() -> { SourceVoice.forget(); final boolean up = SourceVoice.available(); ui.post(() -> nvStatus.setText(up ? "\u2713 Source Voice is running (" + SourceVoice.engine() + ")" : "\u2717 Source Voice isn't running. Android's voice is used until it is.")); });
        addBtn(box, "Choose a Source Voice voice\u2026", v -> pickNeuralVoice(nvShow));
        addBtn(box, "Set up Source Voice in Termux", v -> saveSourceVoice());
        section(box, "Bot runtime");   // v0.8.9
        box.addView(dialogTextSmall(RuntimeHost.summary() + ". Local apps such as Termux can create bots, send prompts, read transcripts and schedule wake-ups. A bot is deleted only after you say yes to one confirmation."));
        addBtn(box, "Open Bot runtime panel\u2026", v -> { closeDialogs(); showRuntimePanel(); });   // v0.8.11
        addBtn(box, "Copy runtime API token", v -> copyRuntimeToken());
        section(box, "App lock");
        box.addView(dialogTextSmall("SourceBots asks for your code only when it starts fresh or when you tap Lock now. Switching apps, Home, screen timeout and DeX or Multi-Window never ask again."));
        addBtn(box, "\uD83D\uDD12  Lock now", v -> lockNow());   // v0.8.11: LockSession.manualLock()
        Button cc = goldButton("Change code");
        cc.setAllCaps(false);
        cc.setContentDescription("Change the app lock code. Asks for the current code first.");
        cc.setOnClickListener(v -> {
            for (AlertDialog d : new ArrayList<>(dialogs)) d.dismiss();
            lock.setVisibility(View.VISIBLE);
            lock.bringToFront();
            locked = true;
            lock.changeCode(() -> { hideLock(); toast("Done"); });
        });
        LinearLayout.LayoutParams ccp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        ccp.topMargin = dp(6);
        box.addView(cc, ccp);
        section(box, "Connections");
        box.addView(dialogTextSmall("How SourceBots itself sends email, posts, buys, deletes or calls an API. Secrets are encrypted with Android Keystore. The brain only sees names, not passwords or URLs."));
        Button cx = goldButton("Connections…");
        cx.setAllCaps(false);
        cx.setContentDescription("Open Connections. Add, edit, test or remove how SourceBots emails, posts, buys or deletes.");
        cx.setOnClickListener(v -> { for (AlertDialog d : new ArrayList<>(dialogs)) d.dismiss(); showConnections(); });
        LinearLayout.LayoutParams cxp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        cxp.topMargin = dp(6);
        box.addView(cx, cxp);
        Button logb = goldButton("Activity log");
        logb.setAllCaps(false);
        logb.setContentDescription("Activity log of every connection that ran");
        logb.setOnClickListener(v -> showActivity());
        LinearLayout.LayoutParams lpLog = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        lpLog.topMargin = dp(6);
        box.addView(logb, lpLog);
        section(box, "GitHub & Play Store");
        box.addView(dialogTextSmall("Change, build and install Great Source AI, Sevz, SourceBots and new apps through your private GitHub repos. Paste your GitHub token and AI key here."));
        addBtn(box, "GitHub & Play Store\u2026", v -> { closeDialogs(); build().showSetup(); });
        addBtn(box, "Change or create apps\u2026", v -> { closeDialogs(); build().showApps(); });
        section(box, "Sevz core");
        box.addView(dialogTextSmall("Uses Sev's brain running in Termux on this tablet. Start it with jarvis-start first. Sev answers with his own memory; the bot's name and instructions go in front of each message. Only the newest message is sent."));
        section(box, "What bots can do");
        box.addView(dialogTextSmall("Bots can email, post, buy and delete for you. Buy, Delete, Email, Post and Do run when you ask. Never claimed done until the app says so."));
        section(box, "Not yet");
        box.addView(dialogTextSmall(NOT_YET));
        addBtn(box, "What works and what's not yet", v -> { closeDialogs(); show("works"); });
        searchRow.setTag(SEARCH_TAG);
        showThemed(themedDialog("Settings").setView(wrap(box)).setPositiveButton("Save", (x, y) -> {
            int sel = rg.getCheckedRadioButtonId();
            String b = base.getText().toString().trim();
            if (!b.isEmpty() && !b.startsWith("https://")) { toast("Base URL must start with https:// (not saved)"); return; }
            String m = model.getText().toString().trim();
            String mm = model.getText().toString().trim();
            String bm = sel >= 3000 ? Brain.MODES[sel - 3000] : "free";
            String whyM = BuildLogic.refuseModel(mm, "paid".equals(bm));
            if (whyM != null) { toast(whyM + " (model not saved)"); m = ""; }
            prefs.edit().putString("brainMode", bm)
                    .putString("baseUrl", b.isEmpty() ? Brain.DEFAULT_BASE : b)
                    .putString("model", m.isEmpty() ? Brain.DEFAULT_MODEL : m).apply();
            String k = key.getText().toString().trim();
            if (!k.isEmpty()) try { KeyBox.put(prefs, k); } catch (Exception e) { toast("Couldn't encrypt the key, so it was not saved"); }
            show(screen);
            toast("Settings saved");
        }).setNegativeButton("Cancel", null));
    }

    /** v0.8.3: a "Search settings" field with a clear button; filters the Settings sections live as she types. */
    private LinearLayout settingsSearchRow(final LinearLayout box) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(2), dp(4), dp(2));
        row.setBackground(rounded(th.night ? Color.argb(70, 255, 255, 255) : Color.argb(200, 255, 255, 255), Color.argb(170, 212, 175, 55), 22));
        final EditText q = new EditText(this);
        q.setHint("Search settings");
        q.setSingleLine(true);
        q.setTextSize(15);
        q.setTextColor(th.dialogText);
        q.setHintTextColor(th.night ? c("#B0B0B0") : th.hint);
        q.setBackground(null);
        q.setContentDescription("Search settings");
        q.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        row.addView(q, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView clear = new TextView(this);
        clear.setText("✕");
        clear.setTextSize(16);
        clear.setTextColor(th.dialogAccent);
        clear.setGravity(Gravity.CENTER);
        clear.setContentDescription("Clear search");
        clear.setVisibility(View.GONE);
        clear.setOnClickListener(v -> q.setText(""));
        row.addView(clear, new LinearLayout.LayoutParams(dp(40), dp(40)));
        final TextView none = dialogTextSmall("No settings match.");
        none.setVisibility(View.GONE);
        q.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                String t = s.toString();
                clear.setVisibility(t.isEmpty() ? View.GONE : View.VISIBLE);
                none.setVisibility(filterSettings(box, t) || t.trim().isEmpty() ? View.GONE : View.VISIBLE);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        box.addView(row, lp);
        none.setTag(SEARCH_TAG);
        box.addView(none);
        return row;
    }

    /** Shows only the sections whose title or any option text matches; returns whether anything matched. */
    private boolean filterSettings(LinearLayout box, String query) {
        String qq = query == null ? "" : query.trim().toLowerCase(Locale.US);
        java.util.List<java.util.List<View>> groups = new ArrayList<>();
        java.util.List<View> cur = null;
        for (int i = 0; i < box.getChildCount(); i++) {
            View v = box.getChildAt(i);
            if (SEARCH_TAG.equals(v.getTag())) continue;
            if (SECTION_TAG.equals(v.getTag()) || cur == null) { cur = new ArrayList<>(); groups.add(cur); }
            cur.add(v);
        }
        boolean any = false;
        for (java.util.List<View> g : groups) {
            boolean hit = qq.isEmpty();
            if (!hit) for (View v : g) if (viewText(v).toLowerCase(Locale.US).contains(qq)) { hit = true; break; }
            for (View v : g) v.setVisibility(hit ? View.VISIBLE : View.GONE);
            any |= hit;
        }
        return any;
    }

    private static String viewText(View v) {
        StringBuilder b = new StringBuilder();
        if (v instanceof EditText) { CharSequence h = ((EditText) v).getHint(); if (h != null) b.append(h).append(' '); CharSequence d = v.getContentDescription(); if (d != null) b.append(d).append(' '); }
        else if (v instanceof TextView) b.append(((TextView) v).getText()).append(' ');
        else if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) b.append(viewText(g.getChildAt(i))); }
        return b.toString();
    }

    private android.widget.Switch accessSwitchDefault(String text, final String key, boolean def) {
        android.widget.Switch sw = accessSwitch(text, key);
        sw.setOnCheckedChangeListener(null);
        sw.setChecked(prefs.getBoolean(key, def));
        sw.setOnCheckedChangeListener((b, on) -> { prefs.edit().putBoolean(key, on).apply(); conns.log("SETTINGS", null, text, on ? "on" : "off", true); if (!on && neural != null) neural.stop(); });
        return sw;
    }

    private android.widget.Switch accessSwitch(String text, final String key) {
        android.widget.Switch sw = new android.widget.Switch(this);
        sw.setText(text);
        sw.setTextColor(th.dialogText);
        sw.setTextSize(15);
        sw.setPadding(0, dp(8), 0, dp(8));
        sw.setChecked(prefs.getBoolean(key, true));
        sw.setOnCheckedChangeListener((b, on) -> { prefs.edit().putBoolean(key, on).apply(); conns.log("SETTINGS", null, text, on ? "on" : "off", true); });
        return sw;
    }

    /** v0.8.3: free web search (DuckDuckGo, strict safe search kp=1, no key, no cost). images: the image results page. */
    static String searchUrl(String q, boolean images) {
        String e;
        try { e = java.net.URLEncoder.encode(q.trim(), "UTF-8"); } catch (Exception x) { e = q.trim(); }
        return images ? "https://duckduckgo.com/?q=" + e + "&iax=images&ia=images&kp=1" : "https://html.duckduckgo.com/html/?q=" + e + "&kp=1";
    }

    private void webSearchDialog(final boolean images) {
        if (!prefs.getBoolean("online", true)) { toast("Online access is off in Settings → Access"); return; }
        LinearLayout box = dialogBox();
        final EditText q = field(box, images ? "Find pictures of" : "Search the web for", "", false);
        box.addView(dialogTextSmall("Free DuckDuckGo search with safe search set to strict. Opens in the in-app browser."));
        showThemed(themedDialog(images ? "Web pictures" : "Web search").setView(wrap(box)).setPositiveButton("Search", (x, y) -> {
            String t = q.getText().toString().trim();
            if (!t.isEmpty()) openBrowser(searchUrl(t, images));
        }).setNegativeButton("Cancel", null));
    }

    /** v0.8.3: in-app browser (WebView). https only, no saved passwords; pages open inside it. */
    void openBrowser(String url) {
        if (!prefs.getBoolean("online", true)) { toast("Online access is off in Settings → Access"); return; }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        final EditText addr = new EditText(this);
        addr.setSingleLine(true); addr.setTextSize(14); addr.setTextColor(th.dialogText);
        addr.setText(url == null ? "https://duckduckgo.com/?kp=1" : url);
        addr.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
        col.addView(addr, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final android.webkit.WebView wv = new android.webkit.WebView(this);
        android.webkit.WebSettings ws = wv.getSettings();
        ws.setJavaScriptEnabled(true); ws.setDomStorageEnabled(true); ws.setLoadWithOverviewMode(true); ws.setUseWideViewPort(true);
        ws.setBuiltInZoomControls(true); ws.setDisplayZoomControls(false); ws.setAllowFileAccess(false); ws.setAllowContentAccess(false);
        ws.setMixedContentMode(android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        wv.setWebViewClient(new android.webkit.WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(android.webkit.WebView v, android.webkit.WebResourceRequest r) {
                String u = r.getUrl() == null ? "" : r.getUrl().toString();
                if (u.startsWith("https://")) return false;   // https only; no http, intents or other schemes
                return true;
            }
            @Override public void onPageFinished(android.webkit.WebView v, String u) { addr.setText(u); }
        });
        int h = (int) (getResources().getDisplayMetrics().heightPixels * 0.72f);
        col.addView(wv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h));
        addr.setOnEditorActionListener((v, a, e) -> {
            String t = addr.getText().toString().trim();
            if (t.isEmpty()) return true;
            if (t.startsWith("http://")) { toast("This browser is https only."); return true; }
            wv.loadUrl(t.startsWith("https://") ? t : (t.contains(".") && !t.contains(" ") ? "https://" + t : searchUrl(t, false)));
            return true;
        });
        String first = addr.getText().toString().trim();
        wv.loadUrl(first.startsWith("https://") ? first : "https://duckduckgo.com/?kp=1");
        AlertDialog d = showThemed(themedDialog("Browser").setView(col).setPositiveButton("Close", null)
                .setNeutralButton("Back", null).setNegativeButton("Open outside", (x, y) -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(wv.getUrl()))); } catch (Exception ignored) {} }));
        d.setOnDismissListener(x -> { dialogs.remove(d); wv.destroy(); });
        Button back = d.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (back != null) back.setOnClickListener(v -> { if (wv.canGoBack()) wv.goBack(); });
        if (d.getWindow() != null) d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    /** v0.8.3: search every bot's chat at once. */
    private void crossBotSearch() {
        LinearLayout box = dialogBox();
        final EditText q = field(box, "Search all bots' chats for", "", false);
        showThemed(themedDialog("Search all bots").setView(wrap(box)).setPositiveButton("Search", (x, y) -> {
            String t = q.getText().toString().trim().toLowerCase(Locale.US);
            if (t.isEmpty()) return;
            StringBuilder b = new StringBuilder(); int n = 0;
            for (Store.Bot bot : store.bots) for (Store.Msg mm : store.messages(bot.id)) {
                if (mm.text != null && mm.text.toLowerCase(Locale.US).contains(t) && n < 60) {
                    String one = mm.text.replaceAll("\\s+", " ");
                    b.append("\u2022 ").append(bot.name).append(" (").append(mm.role).append("): ").append(one.length() > 180 ? one.substring(0, 180) + "\u2026" : one).append("\n\n"); n++;
                }
            }
            final String res = n == 0 ? "Nothing found." : n + " match" + (n == 1 ? "" : "es") + (n >= 60 ? " (first 60)" : "") + ":\n\n" + b;
            showThemed(themedDialog("Search all bots").setView(wrap(withText(res))).setPositiveButton("Copy", (x2, y2) -> copy(res)).setNegativeButton("Close", null));
        }).setNegativeButton("Cancel", null));
    }

    private void showOverflow(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, 37, 0, "Web search…");
        pm.getMenu().add(0, 38, 0, "Web pictures (safe search)…");
        pm.getMenu().add(0, 39, 0, "Browser…");
        pm.getMenu().add(0, 40, 0, "Search all bots…");
        pm.getMenu().add(0, 10, 0, "Email…");
        pm.getMenu().add(0, 11, 0, "Post…");
        pm.getMenu().add(0, 12, 0, "Buy…");
        pm.getMenu().add(0, 13, 0, "Delete…");
        pm.getMenu().add(0, 14, 0, "Do…");
        pm.getMenu().add(0, 31, 0, "Schedules\u2026");
        pm.getMenu().add(0, 15, 0, "Activity log");
        pm.getMenu().add(0, 16, 0, "Connections…");
        pm.getMenu().add(0, 28, 0, "Change or create apps (GitHub)\u2026");
        pm.getMenu().add(0, 29, 0, "GitHub & Play Store setup\u2026");
        pm.getMenu().add(0, 30, 0, "Hands (bots use the tablet)\u2026");
        pm.getMenu().add(0, 20, 0, "Updates (SourceBots, GSAI, Sevz)\u2026");
        pm.getMenu().add(0, 27, 0, "GSAI and Sevz knowledge\u2026");
        pm.getMenu().add(0, 21, 0, "Google Drive\u2026");
        pm.getMenu().add(0, 22, 0, "Gmail\u2026");
        pm.getMenu().add(0, 23, 0, "Termux\u2026");
        pm.getMenu().add(0, 26, 0, "Picture \u2192 video clip\u2026");
        pm.getMenu().add(0, 25, 0, "Today's report");
        pm.getMenu().add(0, 24, 0, "Permissions\u2026");
        pm.getMenu().add(0, 32, 0, "Floating windows\u2026");
        pm.getMenu().add(0, 33, 0, "Helper bubble (over other apps)\u2026");
        pm.getMenu().add(0, 34, 0, "Secure hand-over (logins and cards)\u2026");
        pm.getMenu().add(0, 35, 0, "Payments (recurring, PIN)\u2026");
        pm.getMenu().add(0, 36, 0, "Rundown (today, read aloud)\u2026");
        pm.getMenu().add(0, 42, 0, "Bot runtime panel\u2026");   // v0.8.11
        pm.getMenu().add(0, 43, 0, "Research notes\u2026");
        pm.getMenu().add(0, 44, 0, "Print\u2026");
        pm.getMenu().add(0, 45, 0, "Weather\u2026");
        pm.getMenu().add(0, 46, 0, "Look up a contact\u2026");
        pm.getMenu().add(0, 47, 0, "Clipboard to this bot");
        pm.getMenu().add(0, 48, 0, "Notifications from other apps\u2026");
        pm.getMenu().add(0, 41, 0, "Lock now");   // v0.8.11
        pm.getMenu().add(0, 1, 0, "What works and what's not yet");
        pm.getMenu().add(0, 2, 0, "About SourceBots");
        pm.setOnMenuItemClickListener(it -> {
            int id = it.getItemId();
            if (id == 10) manualEmail();
            else if (id == 11) manualPost();
            else if (id == 12) manualBuy();
            else if (id == 13) manualDelete();
            else if (id == 14) manualDo();
            else if (id == 31) show("schedules");
            else if (id == 15) showActivity();
            else if (id == 16) showConnections();
            else if (id == 20) showUpdates();
            else if (id == 21) showDrive();
            else if (id == 22) showGmail();
            else if (id == 23) showTermux();
            else if (id == 24) showPermissions();
            else if (id == 25) showReport();
            else if (id == 26) pickClipPictures();
            else if (id == 27) showKnowledge();
            else if (id == 28) build().showApps();
            else if (id == 29) build().showSetup();
            else if (id == 30) showHands();
            else if (id == 32) showFloatMenu();
            else if (id == 33) showHelper();
            else if (id == 34) openVault(null, null);
            else if (id == 35) new PayUi(this).show();
            else if (id == 36) new RundownUi(this).show();
            else if (id == 37) webSearchDialog(false);
            else if (id == 38) webSearchDialog(true);
            else if (id == 39) openBrowser(null);
            else if (id == 40) crossBotSearch();
            else if (id == 41) lockNow();
            else if (id == 42) showRuntimePanel();
            else if (id == 43) showResearch();
            else if (id == 44) extraPrint("");
            else if (id == 45) extraWeather("");
            else if (id == 46) pickContact();
            else if (id == 47) extraClipboard();
            else if (id == 48) showNoticeSettings();
            else if (id == 1) show("works");
            else showThemed(themedDialog("About").setView(wrap(withText("" + AppVersion.LABEL + " — " + AppVersion.HARDWARE + ".\nNew in 0.8.13: Autonomous Self-Healing CI loop, unified signing key & single-ecosystem EcosystemBus/Provider, metallic gold trim & hexagonal command-deck icons.\nNew in 0.8.14: the classic Source pastel look is back: a very pastel baby-blue band at the top flowing into off-white/cream, soft gold and light peach that deepens toward the bottom, with metallic gold Sri Yantra and Star Tetrahedrons (later made static in 0.8.15), and the matching classic launcher icon, unrestricted screenshots, PDF parsing, queued-turn persistence, and readable deletion audit.\nNew in 0.8.15: Kate's approved v7 look. Zero blue: velvety matte gold at the top flowing through champagne-gold into light, medium and rich dark matte peach, with crisp static fine-line engraved gold Flower of Life, Seed of Life, Metatron's Cube, Sri Yantra, 3D Star Tetrahedron and 3D Icosahedron, and a matching launcher icon with an engraved gold Sri Yantra. The Day/Night switch stays.\nNew in 0.7.9: Great Source can send something to a named bot (\"send that to my bot Robert\"). After the app lock it goes to the nearest bot name, or asks which bot. It starts the bot only if Android confirms it came from the real Great Source app and you allowed it in Permissions; otherwise it waits as a draft for SEND. Buy, Delete, Install, Hands, Termux and app builds still stop for your tap.\nNew in 0.7.8: Rundown (More \u2192 Rundown). Today's entries from the activity log, and Sev's logs if you pull them through a Termux line you confirm, read aloud one at a time. Only real log entries; nothing is made up.\nNew in 0.7.7: Payments (More \u2192 Payments). Recurring payments to one merchant per rule, with a cap per payment, that run only after you confirm the rule with a payment PIN. This is not a certified payment system.\nNew in 0.7.6: Secure hand-over (More \u2192 Secure hand-over) for logins and cards. A screen with unrestricted screenshots, encrypted with an Android Keystore key. Bots only ever see placeholders like {{login:netflix}}, never the values. The card security code is never saved.\nNew in 0.7.5: a What works and what's not yet page (under More) that lists what this app can do on this tablet as built, doable later, or declined, with the Android tool for each. No new actions were added.\nNew in 0.7.4: the Helper bubble over other apps (More \u2192 Helper bubble). It reads only the text on the screen, out loud, and never reads passwords, secure screens, or banking, payment and wallet apps.\nNew in 0.7.3: floating windows for replies (Pop out), references, pictures and pages. Drag the title bar, resize from the corner, double-tap the title to fill the screen. They hide when the app locks.\nNew in 0.7.2: Open dialogue, a live voice call with a bot (the phone button next to the microphone). It keeps going in other apps, you can talk over it, and it never runs actions.\nNew in 0.7.1: share text from any app into a bot (after the lock; it waits as a draft until you tap SEND), and the Brain pill switches with one tap (long-press for settings).\nBots you create, each with its own look, instructions, chat and tasks.\nFonts: Italianno and Cormorant SC (SIL Open Font License)."))).setPositiveButton("OK", null));
            return true;
        });
        pm.show();
    }

    // ===== v0.5: Updates, Drive, Gmail, Termux, Permissions, Report, Clips, Knowledge =====

    void addBtn(LinearLayout box, String label, View.OnClickListener l) {
        Button b = goldButton(label);
        b.setAllCaps(false);
        b.setContentDescription(label);
        b.setOnClickListener(v -> { haptic(v); if (l != null) l.onClick(v); });   // v0.8.11 Part 9: one haptic tap on every panel button
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        lp.topMargin = dp(8);
        box.addView(b, lp);
    }

    void closeDialogs() { for (AlertDialog d : new ArrayList<>(dialogs)) d.dismiss(); }

    void notDone(String m) { showThemed(themedDialog("Not done").setView(dialogText(m == null ? "Unknown error" : m)).setPositiveButton("OK", null)); }

    void issueError(String code, String message, String operation) { reportIssue(code, message, operation); }

    static String errText(Exception e) { return e.getMessage() == null ? e.toString() : e.getMessage(); }

    private void showUpdates() {
        LinearLayout box = dialogBox();
        box.addView(dialogTextSmall("Download, then tap Install. SourceBots checks the package and its signing key, then Android's own installer asks you to confirm. Nothing installs on its own, and SourceBots never changes its own code while running."));
        if (!getPackageManager().canRequestPackageInstalls()) box.addView(dialogTextSmall("\u26A0 First allow SourceBots to install apps: Permissions \u2192 Install apps."));
        for (final UpdateLogic.App a : UpdateLogic.APPS) {
            section(box, a.label);
            Installer.Info in = Installer.installed(getPackageManager(), a.pkg);
            box.addView(dialogTextSmall(a.pkg + "\nInstalled: " + (in == null ? "not installed (or not visible)" : in.versionName + " (" + in.vc + ")")));
            final EditText id = field(box, "Drive file id or link", prefs.getString("upd:" + a.pkg, a.defaultId), false);
            final TextView st = dialogTextSmall(Installer.apkFile(this, a.pkg).exists() ? "A downloaded file is ready." : "");
            box.addView(st);
            if (Google.connected(prefs)) addBtn(box, "Find newest in my Drive", v -> {
                st.setText("Searching\u2026");
                bg.execute(() -> {
                    try {
                        Google.F best = null;
                        for (Google.F f : Google.list(prefs, "root", a.namePrefix)) if (!f.folder && f.name.toLowerCase(Locale.US).endsWith(".apk") && f.name.startsWith(a.namePrefix)) { best = f; break; }
                        final Google.F b = best;
                        ui.post(() -> { if (b == null) st.setText("No APK named " + a.namePrefix + "\u2026 found."); else { id.setText(b.id); st.setText("Newest: " + b.label()); } });
                    } catch (Exception e) { ui.post(() -> st.setText(errText(e))); }
                });
            });
            addBtn(box, "Download", v -> {
                final String fid = UpdateLogic.driveId(id.getText().toString());
                if (fid == null) { st.setText("Paste a Drive file id or link first."); return; }
                prefs.edit().putString("upd:" + a.pkg, fid).apply();
                st.setText("Downloading\u2026");
                bg.execute(() -> {
                    try {
                        File f = Installer.apkFile(this, a.pkg);
                        Installer.download(this, prefs, fid, f);
                        Installer.Info info = Installer.inspect(getPackageManager(), f);
                        Installer.Info inst = Installer.installed(getPackageManager(), a.pkg);
                        String why = UpdateLogic.refuse(a, info.pkg, info.cert, info.vc, inst == null ? null : inst.cert, inst == null ? 0 : inst.vc);
                        if (why != null) f.delete();
                        conns.log("DOWNLOAD", null, a.label + " " + fid, why == null ? "ready " + info.versionName + " (" + info.vc + ")" : why, why == null);
                        ui.post(() -> st.setText(why == null ? "Ready: " + info.versionName + " (" + info.vc + "), signer checked. Tap Install." : why));
                    } catch (Exception e) { ui.post(() -> st.setText(errText(e))); }
                });
            });
            addBtn(box, "Install", v -> {
                final File f = Installer.apkFile(this, a.pkg);
                if (!f.exists()) { st.setText("Download it first."); return; }
                Installer.Info info = Installer.inspect(getPackageManager(), f);
                Installer.Info inst = Installer.installed(getPackageManager(), a.pkg);
                String why = UpdateLogic.refuse(a, info.pkg, info.cert, info.vc, inst == null ? null : inst.cert, inst == null ? 0 : inst.vc);
                if (why != null) { st.setText(why); return; }
                if (!getPackageManager().canRequestPackageInstalls()) { openInstallPermission(); return; }
                showThemed(themedDialog("Install " + a.label + "?").setView(dialogText(info.versionName + " (" + info.vc + ")\n\nAndroid's installer opens next and asks you again." + (a.pkg.equals(getPackageName()) ? "\n\nSourceBots closes while it updates itself. Your bots, chats and settings stay." : "")))
                        .setPositiveButton("Cancel", null)
                        .setNegativeButton("Install", (x, y) -> {
                            try { Installer.install(this, f, a.pkg); conns.log("INSTALL", null, a.label, "handed to Android installer", true); st.setText("Handed to Android's installer."); }
                            catch (Exception e) { notDone(errText(e)); }
                        }));
            });
        }
        showThemed(themedDialog("Updates").setView(wrap(box)).setPositiveButton("Close", null));
    }

    void openInstallPermission() {
        try { startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))); }
        catch (Exception e) { toast("Open Settings \u2192 Apps \u2192 SourceBots \u2192 Install unknown apps"); }
    }

    private Google.Flow gFlow;
    private BuildUi buildUi;

    /** v0.6 brain choice. ids 3000+i = Brain.MODES[i]; 2999 = use the global setting (per bot). Paid asks for a confirm first. */
    RadioGroup brainPicker(String current, boolean withDefault) {
        final RadioGroup rg = new RadioGroup(this);
        if (withDefault) {
            RadioButton d = new RadioButton(this); d.setId(2999); d.setText("Use the global setting (" + Brain.modeLabel(Brain.mode(prefs)) + ")");
            d.setTextColor(th.dialogText); d.setButtonTintList(ColorStateList.valueOf(c(GOLD))); rg.addView(d);
        }
        for (int i = 0; i < Brain.MODES.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(3000 + i); rb.setText(Brain.MODE_LABELS[i]); rb.setTextColor(th.dialogText);
            rb.setButtonTintList(ColorStateList.valueOf(c(GOLD)));
            rg.addView(rb);
        }
        int idx = java.util.Arrays.asList(Brain.MODES).indexOf(current);
        rg.check(idx >= 0 ? 3000 + idx : (withDefault ? 2999 : 3000));
        final int[] last = {rg.getCheckedRadioButtonId()};
        rg.setOnCheckedChangeListener((g, id) -> {
            if (id == 3002 && last[0] != 3002) {
                showThemed(themedDialog("Allow paid models?").setView(dialogText("Paid models cost money through Source Cloud or your own saved key every time a bot or a code change uses them. Free models and the tablet cost nothing. You can switch back anytime."))
                        .setPositiveButton("Keep free", (x, y) -> g.check(last[0]))
                        .setNegativeButton("Allow paid", (x, y) -> last[0] = 3002)
                        .setOnCancelListener(x -> g.check(last[0])));
                return;
            }
            last[0] = id;
        });
        rg.setPadding(0, 0, 0, dp(4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rg.setLayoutParams(lp);
        return rg;
    }
    BuildUi build() { if (buildUi == null) buildUi = new BuildUi(this); return buildUi; }

    private void showDrive() {
        LinearLayout box = dialogBox();
        box.addView(dialogTextSmall(Google.connected(prefs) ? "Connected." : "Not connected. Make a Google Cloud OAuth client of type Desktop app, paste its client ID here, then tap Connect."));
        final EditText cid = field(box, "Google OAuth client ID", Google.clientId(prefs), false);
        final EditText cs = field(box, "Client secret (only if Google shows one; optional)", "", true);
        cs.setHint(KeyBox.hasSecret(prefs, Google.S_CSECRET) ? "Saved. Leave blank to keep it." : "optional");
        final TextView st = dialogTextSmall("");
        box.addView(st);
        Runnable saveFields = () -> {
            prefs.edit().putString("gClientId", cid.getText().toString().trim()).apply();
            String s = cs.getText().toString().trim();
            if (!s.isEmpty()) try { KeyBox.putSecret(prefs, Google.S_CSECRET, s); } catch (Exception e) { toast("Couldn't encrypt the client secret"); }
        };
        addBtn(box, "Connect", v -> {
            saveFields.run();
            try {
                if (gFlow != null) gFlow.cancel();
                final Google.Flow fl = new Google.Flow(Google.clientId(prefs));
                gFlow = fl;
                st.setText("Sign in with Google in the browser, then come back here.");
                bg.execute(() -> {
                    try { fl.finish(prefs); conns.log("DRIVE", null, "connect", "connected", true); ui.post(() -> { st.setText("Connected."); toast("Google Drive connected"); }); }
                    catch (Exception e) { ui.post(() -> st.setText(errText(e))); }
                });
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(fl.url)));
            } catch (Exception e) { st.setText(errText(e)); }
        });
        if (Google.connected(prefs)) {
            addBtn(box, "My Drive files", v -> { saveFields.run(); browseDrive("root", "My Drive"); });
            addBtn(box, "Upload a file to My Drive", v -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
                try { startActivityForResult(i, REQ_DRIVE_UP); } catch (Exception e) { toast("No file picker found"); }
            });
            addBtn(box, "Disconnect", v -> { Google.disconnect(prefs); st.setText("Disconnected."); });
        }
        showThemed(themedDialog("Google Drive").setView(wrap(box)).setPositiveButton("Save", (x, y) -> saveFields.run()).setNegativeButton("Close", null));
    }

    private void browseDrive(final String folder, final String title) {
        final LinearLayout box = dialogBox();
        box.addView(dialogTextSmall("Loading\u2026"));
        showThemed(themedDialog(title).setView(wrap(box)).setPositiveButton("Close", null));
        bg.execute(() -> {
            try {
                final List<Google.F> files = Google.list(prefs, folder, null);
                ui.post(() -> {
                    box.removeAllViews();
                    if (files.isEmpty()) box.addView(dialogTextSmall("Empty."));
                    for (final Google.F f : files) addBtn(box, f.label(), v -> {
                        if (f.folder) { browseDrive(f.id, f.name); return; }
                        showThemed(themedDialog(f.name).setView(dialogText("Save a copy to Download/SourceBots on this tablet?"))
                                .setPositiveButton("Download", (x, y) -> bg.execute(() -> {
                                    try {
                                        File d = new File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "SourceBots");
                                        File tmp = new File(getCacheDir(), "dl.tmp");
                                        Google.download(prefs, f, tmp);
                                        String name = f.mime.startsWith("application/vnd.google-apps.") ? f.name + ".pdf" : f.name;
                                        saveToDownloads(tmp, name);
                                        conns.log("DRIVE", null, "download " + f.name, "saved to Download/SourceBots", true);
                                        ui.post(() -> SourceSuiteUi.actionPopup(MainActivity.this, dens, "\u2B07 Downloaded to Download/SourceBots", null, null));   // v0.8.4 action pop-up
                                    } catch (Exception e) { ui.post(() -> notDone(errText(e))); }
                                })).setNegativeButton("Cancel", null));
                    });
                });
            } catch (Exception e) { ui.post(() -> { box.removeAllViews(); box.addView(dialogTextSmall(errText(e))); }); }
        });
    }

    void saveToDownloads(File src, String name) throws Exception {
        android.content.ContentValues v = new android.content.ContentValues();
        v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/SourceBots/");
        Uri u = getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        if (u == null) throw new Exception("Android didn't let me save to Download.");
        try (java.io.OutputStream o = getContentResolver().openOutputStream(u); InputStream in = new java.io.FileInputStream(src)) { Installer.copy(in, o); }
        src.delete();
    }

    private void uploadToDrive(final Uri uri) {
        String name = "file";
        try (android.database.Cursor c = getContentResolver().query(uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) { if (c != null && c.moveToFirst()) name = c.getString(0); } catch (Exception ignored) {}
        final String fname = name;
        showThemed(themedDialog("Upload to My Drive?").setView(dialogText(fname + "\n\nIt stays private in your Drive; SourceBots never shares a link."))
                .setPositiveButton("Upload", (x, y) -> bg.execute(() -> {
                    try (InputStream in = getContentResolver().openInputStream(uri)) {
                        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream(); Installer.copy(in, b);
                        String mime = getContentResolver().getType(uri);
                        String id = Google.upload(prefs, "root", fname, mime == null ? "application/octet-stream" : mime, b.toByteArray(), null);
                        conns.log("DRIVE", null, "upload " + fname, "uploaded, id " + id, true);
                        ui.post(() -> toast("Uploaded"));
                    } catch (Exception e) { conns.log("DRIVE", null, "upload " + fname, errText(e), false); ui.post(() -> notDone(errText(e))); }
                })).setNegativeButton("Cancel", null));
    }

    static final String S_GMAIL = "GMAIL_APP_PASSWORD";

    private void showGmail() {
        LinearLayout box = dialogBox();
        box.addView(dialogTextSmall("Gmail with an app password (myaccount.google.com/apppasswords, needs 2-Step Verification). The password is encrypted with Android Keystore on this tablet. Every email asks you to confirm before it is sent."));
        final EditText user = field(box, "Gmail address", prefs.getString("gmailUser", ""), false);
        final EditText pass = field(box, "App password", "", true);
        pass.setHint(KeyBox.hasSecret(prefs, S_GMAIL) ? "Saved. Leave blank to keep it." : "16 letters");
        Runnable save = () -> {
            prefs.edit().putString("gmailUser", user.getText().toString().trim()).apply();
            String p = pass.getText().toString().replace(" ", "").trim();
            if (!p.isEmpty()) try { KeyBox.putSecret(prefs, S_GMAIL, p); pass.setText(""); } catch (Exception e) { toast("Couldn't encrypt the password"); }
        };
        addBtn(box, "Inbox", v -> { save.run(); gmailInbox(); });
        addBtn(box, "Write an email", v -> { save.run(); gmailCompose("", "", ""); });
        if (KeyBox.hasSecret(prefs, S_GMAIL)) addBtn(box, "Remove saved app password", v -> { KeyBox.removeSecret(prefs, S_GMAIL); toast("Removed"); });
        showThemed(themedDialog("Gmail").setView(wrap(box)).setPositiveButton("Save", (x, y) -> save.run()).setNegativeButton("Close", null));
    }

    private String[] gmailCreds() throws Exception {
        String u = prefs.getString("gmailUser", ""), p = KeyBox.getSecret(prefs, S_GMAIL);
        if (u.isEmpty() || p == null) throw new Exception("Add your Gmail address and app password in Gmail first.");
        return new String[]{u, p};
    }

    private void gmailInbox() {
        final LinearLayout box = dialogBox();
        box.addView(dialogTextSmall("Loading the newest 25\u2026"));
        showThemed(themedDialog("Inbox").setView(wrap(box)).setPositiveButton("Close", null));
        bg.execute(() -> {
            try {
                final String[] cr = gmailCreds();
                final List<Imap.Mail> list = Imap.recent(cr[0], cr[1], 25);
                ui.post(() -> {
                    box.removeAllViews();
                    if (list.isEmpty()) box.addView(dialogTextSmall("Inbox is empty."));
                    for (final Imap.Mail m : list) addBtn(box, m.from + " \u00b7 " + m.subject, v -> bg.execute(() -> {
                        try {
                            final String body = Imap.body(cr[0], cr[1], m.seq);
                            ui.post(() -> showThemed(themedDialog(m.subject).setView(wrap(withText("From: " + m.from + "\n" + m.date + "\n\n" + body)))
                                    .setPositiveButton("Reply", (x, y) -> gmailCompose(m.from.replaceAll(".*<([^>]+)>.*", "$1"), m.subject.startsWith("Re:") ? m.subject : "Re: " + m.subject, ""))
                                    .setNegativeButton("Close", null)));
                        } catch (Exception e) { ui.post(() -> notDone(errText(e))); }
                    }));
                });
            } catch (Exception e) { ui.post(() -> { box.removeAllViews(); box.addView(dialogTextSmall(errText(e))); }); }
        });
    }

    private void gmailCompose(String toV, String subV, String bodyV) {
        LinearLayout box = dialogBox();
        final EditText to = field(box, "To", toV, false);
        final EditText sub = field(box, "Subject", subV, false);
        final EditText body = field(box, "Message", bodyV, false);
        body.setSingleLine(false); body.setMinLines(4);
        showThemed(themedDialog("Write an email").setView(wrap(box)).setPositiveButton("Review", (x, y) -> {
            final String t = to.getText().toString().trim(), s = sub.getText().toString().trim(), b = body.getText().toString();
            showThemed(themedDialog("Send this email?").setView(wrap(withText("To: " + t + "\nSubject: " + s + "\n\n" + b)))
                    .setPositiveButton("Cancel", null)
                    .setNegativeButton("Send", (x2, y2) -> bg.execute(() -> {
                        try {
                            String[] cr = gmailCreds();
                            String r = Smtp.send("smtp.gmail.com", 465, true, cr[0], cr[1], cr[0], t, s, b);
                            conns.log("EMAIL", null, "Gmail to " + t + ": " + s, r, true);
                            ui.post(() -> toast("Sent"));
                        } catch (Exception e) { conns.log("EMAIL", null, "Gmail to " + t + ": " + s, errText(e), false); ui.post(() -> notDone(errText(e))); }
                    })));
        }).setNegativeButton("Cancel", null));
    }

    private void showTermux() {
        LinearLayout box = dialogBox();
        boolean has = false;
        try { getPackageManager().getPackageInfo(UpdateLogic.TERMUX_PKG, 0); has = true; } catch (Exception ignored) {}
        box.addView(dialogTextSmall(has ? "Runs one command in Termux after you confirm. The result shows below when Termux finishes." : "Termux isn't installed (or not visible)."));
        if (checkSelfPermission(UpdateLogic.TERMUX_PERMISSION) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            box.addView(dialogTextSmall("\u26A0 Allow 'Run commands in Termux' in Permissions first, and run the one-time Termux line shown there."));
        for (final String[] pr : UpdateLogic.PRESETS) addBtn(box, pr[0], v -> confirmTermux(pr[1]));
        final EditText custom = field(box, "Other command (one line)", "", false);
        addBtn(box, "Run this line", v -> confirmTermux(custom.getText().toString()));
        section(box, "Last result");
        box.addView(dialogTextSmall(prefs.getString("termuxLast", "Nothing yet.")));
        showThemed(themedDialog("Termux").setView(wrap(box)).setPositiveButton("Close", null));
    }

    private void confirmTermux(final String cmd) { confirmTermux(cmd, null); }

    /** v0.7.8: purpose "rundown" sends Termux's answer back to the Rundown window as well. */
    void confirmTermux(final String cmd, final String purpose) {
        final String[] args = UpdateLogic.termuxArgs(cmd);
        if (args == null) { toast("Type one line"); return; }
        showThemed(themedDialog("Run in Termux?").setView(dialogText(args[1])).setPositiveButton("Cancel", null).setNegativeButton("Run", (x, y) -> {
            try {
                Intent i = new Intent(UpdateLogic.TERMUX_ACTION).setClassName(UpdateLogic.TERMUX_PKG, UpdateLogic.TERMUX_SERVICE)
                        .putExtra("com.termux.RUN_COMMAND_PATH", UpdateLogic.TERMUX_BASH)
                        .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", args)
                        .putExtra("com.termux.RUN_COMMAND_WORKDIR", UpdateLogic.TERMUX_HOME)
                        .putExtra("com.termux.RUN_COMMAND_BACKGROUND", true);
                Intent res = new Intent(this, TermuxResultReceiver.class).putExtra("cmd", args[1]);
                if (purpose != null) res.putExtra("purpose", purpose);
                android.app.PendingIntent pi = android.app.PendingIntent.getBroadcast(this, (int) (System.currentTimeMillis() & 0xFFFFFF), res, android.app.PendingIntent.FLAG_MUTABLE | android.app.PendingIntent.FLAG_UPDATE_CURRENT);
                i.putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", pi);
                startService(i);
                toast("Sent to Termux");
            } catch (Exception e) { conns.log("TERMUX", null, args[1], errText(e), false); notDone(errText(e) + "\n\nCheck Permissions \u2192 Termux and the one-time Termux line."); }
        }));
    }

    private void showPermissions() {
        LinearLayout box = dialogBox();
        android.content.pm.PackageManager pm = getPackageManager();
        boolean notif = android.os.Build.VERSION.SDK_INT < 33 || checkSelfPermission("android.permission.POST_NOTIFICATIONS") == android.content.pm.PackageManager.PERMISSION_GRANTED;
        boolean inst = pm.canRequestPackageInstalls();
        boolean tmx = checkSelfPermission(UpdateLogic.TERMUX_PERMISSION) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        section(box, "Notifications " + (notif ? "\u2713" : "\u2717"));
        box.addView(dialogTextSmall("Reminders and the daily report."));
        if (!notif) addBtn(box, "Allow notifications", v -> requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7));
        section(box, "Install apps " + (inst ? "\u2713" : "\u2717"));
        box.addView(dialogTextSmall("Lets SourceBots hand an update to Android's installer when you tap Install."));
        if (!inst) addBtn(box, "Open setting", v -> openInstallPermission());
        section(box, "Run commands in Termux " + (tmx ? "\u2713" : "\u2717"));
        box.addView(dialogTextSmall("Also needs this one-time line in Termux (copy it, paste it in Termux yourself):\n" + UpdateLogic.TERMUX_SETUP_LINE));
        if (!tmx) addBtn(box, "Allow", v -> requestPermissions(new String[]{UpdateLogic.TERMUX_PERMISSION}, 8));
        addBtn(box, "Copy the Termux line", v -> copy(UpdateLogic.TERMUX_SETUP_LINE));
        final boolean gsOn = prefs.getBoolean(HandoffLogic.PREF_ALLOW, true);
        section(box, "Great Source starts bots " + (gsOn ? "\u2713" : "\u2717"));
        box.addView(dialogTextSmall("When on, \"send that to my bot Robert\" in Great Source sends the text to Robert as your message and he starts at once, only if Android confirms it came from the real Great Source app. When off, it waits as a draft until you tap SEND. Buy, Delete, Install, Hands, Termux and app builds always stop for your tap."));
        addBtn(box, gsOn ? "Turn off" : "Let Great Source start your bots\u2026", v -> {
            if (gsOn) { prefs.edit().putBoolean(HandoffLogic.PREF_ALLOW, false).putBoolean(HandoffLogic.PREF_ASKED, true).apply(); closeDialogs(); showPermissions(); return; }
            showThemed(themedDialog("Let Great Source start your bots?").setView(dialogText("Text Great Source sends to a named bot will be sent as your message right away. Every tap-gate stays."))
                    .setPositiveButton("Cancel", null)
                    .setNegativeButton("Allow", (x, y) -> { prefs.edit().putBoolean(HandoffLogic.PREF_ALLOW, true).putBoolean(HandoffLogic.PREF_ASKED, true).apply(); closeDialogs(); showPermissions(); }));
        });
        section(box, "Google Drive " + (Google.connected(prefs) ? "\u2713" : "\u2717"));
        addBtn(box, "Google Drive\u2026", v -> showDrive());
        section(box, "Gmail " + (KeyBox.hasSecret(prefs, S_GMAIL) ? "\u2713" : "\u2717"));
        addBtn(box, "Gmail\u2026", v -> showGmail());
        section(box, "App settings");
        addBtn(box, "Open Android settings for SourceBots", v -> {
            try { startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); } catch (Exception e) { toast("Couldn't open settings"); }
        });
        showThemed(themedDialog("Permissions").setView(wrap(box)).setPositiveButton("Close", null));
    }

    /** v0.7.3: More \u2192 Floating windows. Opens pages and pictures in floating windows and lists the open ones. */
    private void showFloatMenu() {
        LinearLayout box = dialogBox();
        box.addView(dialogTextSmall("Floating windows sit over SourceBots only (not over other apps). Drag the title bar to move, drag the \u25E2 corner to resize, double-tap the title to fill the screen, \u2013 to collapse, \u2715 to close. Up to " + FloatLogic.MAX_WINDOWS + " stay open. They hide whenever SourceBots locks. Tip: Pop out under any reply."));
        addBtn(box, "Open a picture\u2026", v -> {
            closeDialogs();
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
            try { startActivityForResult(i, REQ_FLOAT_PIC); } catch (Exception e) { toast("No picture picker found"); }
        });
        addBtn(box, "Scratch pad", v -> { closeDialogs(); floats.openScratch(); });
        addBtn(box, "Today's report", v -> { closeDialogs(); floats.openText("Page", "Today's report\n\n" + ConnRun.todayReport(getFilesDir(), true), null); });
        addBtn(box, "What works and what's not yet", v -> { closeDialogs(); floats.openText("Page", FeatureList.pageText(), null); });
        if (current != null) {
            final Store.Bot b = current;
            addBtn(box, b.name + "'s profile", v -> {
                closeDialogs();
                StringBuilder sb = new StringBuilder(b.name);
                if (!b.tagline.isEmpty()) sb.append("\n").append(b.tagline);
                if (!b.job.isEmpty()) sb.append("\n\nJob: ").append(b.job);
                if (!b.description.isEmpty()) sb.append("\n\nAbout: ").append(b.description);
                if (!b.instructions.isEmpty()) sb.append("\n\nInstructions:\n").append(b.instructions);
                floats.openText("Page", sb.toString(), null);
            });
        }
        List<String[]> open = floats.list();
        if (!open.isEmpty()) {
            box.addView(dialogTextSmall("\nOpen now (top first):"));
            for (final String[] w : open) addBtn(box, w[1], v -> { closeDialogs(); floats.front(w[0]); });
            addBtn(box, "Close all windows (" + open.size() + ")", v -> { closeDialogs(); floats.closeAll(); });
        }
        showThemed(themedDialog("Floating windows").setView(wrap(box)).setPositiveButton("Close", null));
    }

    /** v0.7.6: the secure hand-over panel is its own protected screen; it only opens from the unlocked app. */
    void openVault(String target, String why) {
        if (locked) return;
        Intent i = new Intent(this, VaultActivity.class);
        if (target != null) i.putExtra("target", target);
        if (why != null && !why.isEmpty()) i.putExtra("why", why.length() > 200 ? why.substring(0, 200) : why);
        try { startActivity(i); } catch (Exception e) { toast("Couldn't open the hand-over panel"); }
    }

    /** v0.7.4: More \u2192 Helper bubble. She turns the accessibility service on herself; SourceBots only opens the Settings page. */
    private void showHelper() {
        LinearLayout box = dialogBox();
        boolean svc = HelperService.isOn();
        box.addView(dialogTextSmall("A small gold bubble over other apps. Tap it, then Read my screen or Ask (say your question). It reads only the TEXT on the screen through Android accessibility (never pictures) and answers out loud. Keep helping tells you about each new screen for up to 30 minutes.\n\n"
                + "It never reads password fields, secure screens, the tablet's lock screen, or banking, payment and wallet apps or pages: there it says \u201cI can't read this screen.\u201d It can't tap or type. The screen text goes to the bot's brain (free online model, or Sev on the tablet) and is not saved. Long numbers and codes are hidden first.\n\n"
                + "To spot secure screens Android only offers a test capture: the helper asks for one and throws it away unopened, so Android may list \u201ctake screenshots\u201d for it. It doesn't need the draw-over-apps permission.\n\n"
                + "The bubble hides while SourceBots shows its lock and stops when the screen turns off."));
        box.addView(dialogTextSmall("\nStep 1 \u2014 Accessibility: " + (svc ? "on \u2713" : "off. Open Accessibility settings, choose Installed apps (or Downloaded apps), SourceBots Helper bubble, and turn it on yourself. SourceBots never turns it on for you.")));
        addBtn(box, "Open Accessibility settings", v -> {
            try { startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Exception e) { toast("Open Android Settings \u2192 Accessibility"); }
        });
        boolean mic = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        box.addView(dialogTextSmall("\nStep 2 (optional) \u2014 Microphone for Ask: " + (mic ? "allowed \u2713" : "not yet. Start a voice call once, or allow it in Android Settings \u2192 Apps \u2192 SourceBots \u2192 Permissions.")));
        box.addView(dialogTextSmall("\nBubble: " + (HelperService.sessionWanted ? "showing" : "off")));
        if (svc && !HelperService.sessionWanted) addBtn(box, "Show the bubble", v -> { closeDialogs(); HelperService.start(); toast("The bubble is on. Switch to another app and tap it."); });
        if (HelperService.sessionWanted) addBtn(box, "Hide the bubble", v -> { closeDialogs(); HelperService.stop(); toast("Bubble off"); });
        showThemed(themedDialog("Helper bubble").setView(wrap(box)).setPositiveButton("Close", null));
    }

    private void showReport() {
        LinearLayout box = dialogBox();
        box.addView(dialogTextSmall(ConnRun.todayReport(getFilesDir(), true)));
        final boolean on = prefs.getBoolean("dailyReport", true);
        box.addView(dialogTextSmall("\nDaily report notification at 9 PM: " + (on ? "on" : "off") + ". It only counts what this tablet logged; nothing is sent anywhere."));
        addBtn(box, on ? "Turn daily report off" : "Turn daily report on", v -> { prefs.edit().putBoolean("dailyReport", !on).apply(); ReminderReceiver.scheduleDaily(this); toast(on ? "Off" : "On"); closeDialogs(); });
        showThemed(themedDialog("Today's report").setView(wrap(box)).setPositiveButton("Close", null));
    }

    private void pickClipPictures() {
        showThemed(themedDialog("Picture \u2192 video clip").setView(dialogText("Pick 1 to 3 pictures. SourceBots makes an 8-second 1024\u00d71024 clip on this tablet: slow zoom and pan with crossfades. Free, no internet. It is not true AI video. Saved to Movies/SourceBots."))
                .setPositiveButton("Pick pictures", (x, y) -> {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    try { startActivityForResult(i, REQ_CLIP_PICS); } catch (Exception e) { toast("No picture picker found"); }
                }).setNegativeButton("Cancel", null));
    }

    private void makeClip(final List<Uri> uris) {
        final TextView st = dialogText("Making the clip\u2026");
        final AlertDialog d = showThemed(themedDialog("Clip").setView(st).setPositiveButton("Hide", null));
        bg.execute(() -> {
            try {
                List<Bitmap> pics = new ArrayList<>();
                for (Uri u : uris) {
                    if (pics.size() >= ClipMaker.PICTURES) break;
                    try (InputStream in = getContentResolver().openInputStream(u)) {
                        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream(); Installer.copy(in, b);
                        Bitmap bm = ClipMaker.square(b.toByteArray());
                        if (bm != null) pics.add(bm);
                    }
                }
                if (pics.isEmpty()) throw new Exception("Couldn't read those pictures.");
                File out = new File(getCacheDir(), ClipMaker.clipName());
                ClipMaker.render(pics, out, (done, total) -> { if (done % 15 == 0) ui.post(() -> st.setText("Making the clip\u2026 " + (100 * done / total) + "%")); });
                final Uri saved = ClipMaker.saveToMovies(this, out);
                out.delete();
                conns.log("CLIP", null, pics.size() + " picture(s)", "saved to Movies/SourceBots", true);
                ui.post(() -> {
                    d.dismiss();
                    showThemed(themedDialog("Clip ready").setView(dialogText("Saved to Movies/SourceBots (" + ClipMaker.KIND + ")."))
                            .setPositiveButton("Play", (x, y) -> open(new Intent(Intent.ACTION_VIEW).setDataAndType(saved, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "video player"))
                            .setNeutralButton("Share", (x, y) -> startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, saved).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share clip")))
                            .setNegativeButton("Close", null));
                });
            } catch (Exception e) { conns.log("CLIP", null, "clip", errText(e), false); ui.post(() -> { d.dismiss(); notDone(errText(e)); }); }
        });
    }

    private void showKnowledge() {
        LinearLayout box = dialogBox();
        box.addView(dialogTextSmall("Everything SourceBots needs to manage Great Source AI and Sevz: where the source is, how to build and sign, Drive links and notes. No passwords or keys are in here. The two apps stay separate."));
        try {
            String[] files = getAssets().list("knowledge");
            java.util.Arrays.sort(files);
            for (final String f : files) addBtn(box, f, v -> {
                try (InputStream in = getAssets().open("knowledge/" + f)) {
                    java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream(); Installer.copy(in, b);
                    final String text = b.toString("UTF-8");
                    showThemed(themedDialog(f).setView(wrap(withText(text))).setPositiveButton("Close", null).setNeutralButton("Copy", (x, y) -> copy(text))
                            .setNegativeButton("Float", (x, y) -> { closeDialogs(); floats.openText("Reference", f + "\n\n" + text, null); }));
                } catch (Exception e) { notDone(errText(e)); }
            });
        } catch (Exception e) { box.addView(dialogTextSmall(errText(e))); }
        addBtn(box, "Updates for GSAI, Sevz and SourceBots\u2026", v -> showUpdates());
        showThemed(themedDialog("GSAI and Sevz").setView(wrap(box)).setPositiveButton("Close", null));
    }

    private void toggleTheme() {
        if (workingBot != null) { toast("Switch after the bot finishes"); return; }
        prefs.edit().putString("theme", th.night ? "light" : "night").apply();
        sSkipLockOnce = true;
        recreate();
    }

    // ===== Voice, speech, copy, share (outward steps are always her own tap) =====

    private void startVoice() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_VOICE_PERM);
            return;
        }
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        try { startActivityForResult(i, REQ_VOICE); } catch (Exception e) { toast("No voice input found on this device"); }
    }

    private void speak(final String text) { speakAs(null, text); }   // v0.8.6: Source Voice first, Android voice as fallback

    void copy(String s) {
        ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("SourceBots", s));
        SourceSuiteUi.actionPopup(this, dens, "\u2713 Copied", new String[]{"Share"}, new Runnable[]{() -> share(s)});   // v0.8.4 action pop-up
    }

    private void share(String s) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s);
        startActivity(Intent.createChooser(i, "Share"));
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK) return;
        if (req == REQ_CAMERA) { if (cameraUri != null) gotAttach(cameraUri, "image/jpeg"); return; }
        if (data == null) return;
        if (req == REQ_PHOTO && data.getData() != null) savePhoto(data.getData());
        if (req == REQ_ATTACH && data.getData() != null) gotAttach(data.getData(), data.getType());
        if (req == REQ_CONTACT && data.getData() != null) gotContact(data.getData());
        if (req == REQ_PDF && data.getData() != null) gotAttach(data.getData(), "application/pdf");
        if (req == REQ_DEL_FILE && data.getData() != null) finishDeleteFile(data.getData());
        if (req == REQ_DRIVE_UP && data.getData() != null) uploadToDrive(data.getData());
        if (req == REQ_FLOAT_PIC && data.getData() != null) floats.openPicture(data.getData(), data.getData().getLastPathSegment());
        if (req == BuildUi.REQ_PLAY_JSON && data.getData() != null) build().onPlayJson(data.getData());
        if (req == REQ_CLIP_PICS) {
            List<Uri> us = new ArrayList<>();
            if (data.getClipData() != null) for (int i = 0; i < data.getClipData().getItemCount(); i++) us.add(data.getClipData().getItemAt(i).getUri());
            else if (data.getData() != null) us.add(data.getData());
            if (!us.isEmpty()) makeClip(us);
        }
        if (req == REQ_VOICE) {
            ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty()) { input.setText(r.get(0)); input.setSelection(input.getText().length()); }
        }
    }

    // ===== v0.8.11 Part 9: Lock now, Bot runtime panel, confirmed bot delete =====

    /** Lock now: LockSession.manualLock() ends this process's unlock on purpose. Home, app switch, DeX and Multi-Window still never re-lock. */
    // ===== v0.8.18 extras: attach, photo, weather, maps, contacts, clipboard, print, research, assistant =====

    private boolean takeAssist(Intent i) {
        if (i == null) return false;
        if (!Intent.ACTION_ASSIST.equals(i.getAction()) && i.getStringExtra("assist") == null) return false;
        CharSequence q = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (q == null) q = i.getStringExtra("query");
        pendingAssist = ExtrasLogic.assistantUtterance(q == null ? "" : q.toString());
        return true;
    }

    private void offerAssist() {
        if (pendingAssist == null) return;
        String t = pendingAssist; pendingAssist = null;
        if (current == null) { shareDraft = t; toast("Assistant opened SourceBots. Create a bot, then SEND."); return; }
        input.setText(t.equals("The assistant button opened SourceBots.") ? "" : t);
        if (input.getText().length() > 0) input.setSelection(input.getText().length());
        toast("From the assistant button.");
    }

    private void pickAttach() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "application/pdf", "text/*"});
        try { startActivityForResult(i, REQ_ATTACH); } catch (Exception e) { toast("No file picker found"); }
    }

    private void extraPhoto(String mode) {
        pendingPhotoMode = mode == null ? "" : mode.toLowerCase(Locale.US);
        if (pendingPhotoMode.contains("take")) { takePhoto(); return; }
        pickAttach();
    }

    private void takePhoto() {
        if (checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.CAMERA}, REQ_CAMERA_PERM);
            return;
        }
        try {
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "SourceBots-" + System.currentTimeMillis() + ".jpg");
            v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
            cameraUri = getContentResolver().insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            Intent i = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).putExtra(android.provider.MediaStore.EXTRA_OUTPUT, cameraUri);
            startActivityForResult(i, REQ_CAMERA);
        } catch (Exception e) { toast("No camera app found"); }
    }

    private void gotAttach(Uri uri, String mime) {
        if (uri == null) return;
        try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) {}
        String name = uri.getLastPathSegment();
        pendingAttach = uri; pendingAttachName = name; pendingAttachMime = mime;
        ExtrasLogic.Attach a = new ExtrasLogic.Attach(name, mime);
        if ("describe".equals(pendingPhotoMode) || "ocr".equals(pendingPhotoMode) || "image".equals(a.kind)) {
            String note = ingestAttach(uri, name, mime, pendingPhotoMode);
            pendingPhotoMode = null;
            if (note != null && current != null) { msgs.add(new Store.Msg("user", note)); store.saveMessages(current.id, msgs); messageList.addView(userRow(note)); ask(current, msgs); pendingAttach = null; return; }
        }
        toast("Attached " + (name == null ? "a file" : name) + ". Add a message if you want, then SEND.");
    }

    private String ingestAttach(Uri uri, String name, String mime, String ownerNote) {
        ExtrasLogic.Attach a = new ExtrasLogic.Attach(name, mime);
        try {
            if ("pdf".equals(a.kind) || "text".equals(a.kind)) {
                java.io.File tmp = new java.io.File(getCacheDir(), "attach-" + System.currentTimeMillis() + (name == null ? "" : "-" + name.replaceAll("[^A-Za-z0-9._-]", "_")));
                try (InputStream in = getContentResolver().openInputStream(uri); java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
                    if (in == null) throw new Exception("Couldn't open the file.");
                    byte[] buf = new byte[8192]; int n; while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                byte[] raw = java.nio.file.Files.readAllBytes(tmp.toPath());
                String extracted = "pdf".equals(a.kind) ? PdfText.extract(raw).describe(name == null ? "file.pdf" : name, raw.length) : new String(raw, "UTF-8");
                return ExtrasLogic.attachPrompt(a, ownerNote) + "\n\n" + (extracted == null || extracted.trim().isEmpty() ? "(no text layer)" : extracted);
            }
            if ("image".equals(a.kind)) {
                String prompt = "ocr".equals(ownerNote) ? ExtrasLogic.ocrPrompt(name) : ExtrasLogic.attachPrompt(a, ownerNote);
                return prompt + "\n(The photo is on this tablet as " + name + ".)";
            }
            return ExtrasLogic.attachPrompt(a, ownerNote);
        } catch (Exception e) { toast("Couldn't read that file: " + e.getMessage()); return null; }
    }

    private void pickContact() {
        try { startActivityForResult(new Intent(Intent.ACTION_PICK, android.provider.ContactsContract.Contacts.CONTENT_URI), REQ_CONTACT); }
        catch (Exception e) { toast("No contacts app found"); }
    }

    private void gotContact(Uri uri) {
        String name = "", phone = "", email = "";
        try (android.database.Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int ni = c.getColumnIndex(android.provider.ContactsContract.Contacts.DISPLAY_NAME);
                if (ni >= 0) name = c.getString(ni);
                int idIndex = c.getColumnIndex(android.provider.ContactsContract.Contacts._ID);
                if (idIndex >= 0) {
                    String id = c.getString(idIndex);
                    try (android.database.Cursor p = getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI, null,
                            android.provider.ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?", new String[]{id}, null)) {
                        if (p != null && p.moveToFirst()) {
                            int pi = p.getColumnIndex(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER);
                            if (pi >= 0) phone = p.getString(pi);
                        }
                    }
                    try (android.database.Cursor e = getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Email.CONTENT_URI, null,
                            android.provider.ContactsContract.CommonDataKinds.Email.CONTACT_ID + "=?", new String[]{id}, null)) {
                        if (e != null && e.moveToFirst()) {
                            int ei = e.getColumnIndex(android.provider.ContactsContract.CommonDataKinds.Email.ADDRESS);
                            if (ei >= 0) email = e.getString(ei);
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        String line = (name.isEmpty() ? "A contact" : name) + (phone.isEmpty() ? "" : "\n" + phone) + (email.isEmpty() ? "" : "\n" + email);
        input.setText((input.getText().length() == 0 ? "" : input.getText() + "\n") + line);
        toast("Contact added to the message box. Nothing was sent.");
    }

    private void extraWeather(String place) {
        final String q = place == null ? "" : place.trim();
        if (q.isEmpty()) {
            LinearLayout box = dialogBox();
            final EditText f = field(box, "Place", "", false);
            showThemed(themedDialog("Weather").setView(wrap(box)).setPositiveButton("Look up", (x, y) -> extraWeather(f.getText().toString())).setNeutralButton("Use this place", (x, y) -> extraHere()).setNegativeButton("Cancel", null));
            return;
        }
        toast("Looking up weather for " + q + "\u2026");
        bg.execute(() -> {
            String out = "Couldn't reach the weather service.";
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(ExtrasLogic.weatherUrl(q)).openConnection();
                c.setConnectTimeout(15000); c.setReadTimeout(15000);
                c.setRequestProperty("User-Agent", "SourceBots");
                out = GitHub.read(c.getInputStream());
                c.disconnect();
            } catch (Exception e) { out = "Weather failed: " + e.getMessage(); }
            final String r = out;
            ui.post(() -> addSystem(r, null));
        });
    }

    private void extraHere() {
        if (checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOC);
            return;
        }
        try {
            android.location.LocationManager lm = (android.location.LocationManager) getSystemService(LOCATION_SERVICE);
            android.location.Location loc = lm.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER);
            if (loc == null) loc = lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER);
            if (loc == null) { toast("No location yet. Name a place instead."); return; }
            String place = loc.getLatitude() + "," + loc.getLongitude();
            extraWeather(place);
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(ExtrasLogic.geoUri(place)))); } catch (Exception ignored) {}
        } catch (SecurityException e) { toast("Location stays off until you allow it."); }
    }

    private void extraClipboard() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        CharSequence t = null;
        try { if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) t = cm.getPrimaryClip().getItemAt(0).coerceToText(this); } catch (Exception ignored) {}
        String s = t == null ? "" : t.toString();
        if (!ExtrasLogic.clipboardSafe(s)) { toast(ExtrasLogic.clipboardPrompt(s)); return; }
        String prompt = ExtrasLogic.clipboardPrompt(s);
        if (current == null) { input.setText(prompt); return; }
        msgs.add(new Store.Msg("user", prompt));
        store.saveMessages(current.id, msgs);
        if (messageList != null) messageList.addView(userRow(prompt));
        ask(current, msgs);
    }

    private void extraPrint(String which) {
        try {
            if (which != null && which.toLowerCase(Locale.US).contains("invoice")) {
                JSONObject last = null;
                for (JSONObject o : Biz.list(biz.invoices)) last = o;
                if (last == null) { toast("No invoice saved yet."); return; }
                PrintOut.pdf(this, Uri.parse(last.optString("uri")), ExtrasLogic.printLabel("invoice", "INV-" + last.optInt("order")));
                return;
            }
            PrintOut.text(this, current == null ? "SourceBots" : current.name, msgs == null || msgs.isEmpty() ? FeatureList.notYetSummary() : msgs.get(msgs.size() - 1).text);
        } catch (Exception e) { toast("Couldn't print: " + e.getMessage()); }
    }

    private void extraPicture(String kind, String prompt) {
        ConnSpec hit = null;
        for (ConnSpec c : conns.list) {
            String blob = (c.name + " " + c.kind + " " + c.label).toLowerCase(Locale.US);
            if (blob.contains(kind) || ("picture".equals(kind) && blob.contains("image"))) { hit = c; break; }
        }
        if (hit == null) { toast("Add a " + kind + " connection first (Settings \u2192 Connections). " + ("picture".equals(kind) ? ExtrasLogic.pictureCard(prompt) : ExtrasLogic.videoCard(prompt))); return; }
        String[] f = new String[]{"DO", hit.name, "text=" + prompt};
        startConnAction(f, "act:extra:" + kind, goldButton("go"));
    }

    private java.io.File researchFile() { return new java.io.File(getFilesDir(), "research.json"); }

    private void addResearch(String note, String source) {
        String line = ExtrasLogic.researchLine(note, source);
        if (line.isEmpty()) return;
        try {
            org.json.JSONArray a = new org.json.JSONArray(researchFile().exists() ? new String(java.nio.file.Files.readAllBytes(researchFile().toPath()), "UTF-8") : "[]");
            a.put(new JSONObject().put("note", note).put("source", source).put("t", System.currentTimeMillis()));
            java.nio.file.Files.write(researchFile().toPath(), a.toString().getBytes("UTF-8"));
        } catch (Exception ignored) {}
    }

    private void showResearch() {
        LinearLayout box = dialogBox();
        try {
            org.json.JSONArray a = new org.json.JSONArray(researchFile().exists() ? new String(java.nio.file.Files.readAllBytes(researchFile().toPath()), "UTF-8") : "[]");
            if (a.length() == 0) box.addView(dialogText("No research notes yet. A bot can save one with ACTION: RESEARCH | note | source."));
            else for (int i = a.length() - 1; i >= 0 && i >= a.length() - 40; i--) {
                JSONObject o = a.getJSONObject(i);
                box.addView(dialogTextSmall(ExtrasLogic.researchLine(o.optString("note"), o.optString("source"))));
            }
        } catch (Exception e) { box.addView(dialogText("Couldn't read notes.")); }
        final EditText n = field(box, "New note", "", false);
        final EditText s = field(box, "Source (optional)", "", false);
        showThemed(themedDialog("Research notes").setView(wrap(box)).setPositiveButton("Save", (x, y) -> { addResearch(n.getText().toString(), s.getText().toString()); toast("Saved"); }).setNegativeButton("Close", null));
    }

    private void notifyTask(Store.Task t) {
        try {
            Store.Bot b = store.bot(t.botId);
            Intent open = new Intent(this, MainActivity.class).putExtra("open", "task").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            EcoNotify.status(this, t.id.hashCode(), ExtrasLogic.TASK_NOTIFY_TITLE, ExtrasLogic.taskNotifyBody(t.title, b == null ? "" : b.name, t.status), open);
        } catch (Exception ignored) {}
        refreshWidget();
    }

    private void showNoticeSettings() {
        LinearLayout box = dialogBox();
        box.addView(dialogText("Other apps' notifications are read only if you turn the listener on in Android Settings. One-time codes, password managers, and banking, payment or wallet apps stay refused."));
        box.addView(dialogTextSmall(NoticeListener.forBrain()));
        addBtn(box, "Open Android notification access", v -> { try { startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); } catch (Exception e) { toast("Open Android Settings \u2192 Notifications \u2192 Device & app notifications."); } });
        showThemed(themedDialog("Notifications from other apps").setView(wrap(box)).setPositiveButton("Close", null));
    }

    private void requestAssistantRole() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                android.app.role.RoleManager rm = getSystemService(android.app.role.RoleManager.class);
                if (rm != null && rm.isRoleAvailable(android.app.role.RoleManager.ROLE_ASSISTANT)) {
                    startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_ASSISTANT), 8803);
                    return;
                }
            }
        } catch (Exception ignored) {}
        toast("Open Android Settings \u2192 Apps \u2192 Default apps \u2192 Digital assistant and pick SourceBots. This is not a wake word from sleep.");
    }

    private void refreshWidget() {
        try {
            android.appwidget.AppWidgetManager mgr = android.appwidget.AppWidgetManager.getInstance(this);
            android.content.ComponentName cn = new android.content.ComponentName(this, SourceBotsWidget.class);
            int[] ids = mgr.getAppWidgetIds(cn);
            if (ids.length > 0) new SourceBotsWidget().onUpdate(this, mgr, ids);
        } catch (Exception ignored) {}
    }

    private void pinShortcuts() {
        try {
            android.content.pm.ShortcutManager sm = getSystemService(android.content.pm.ShortcutManager.class);
            if (sm == null) return;
            java.util.ArrayList<android.content.pm.ShortcutInfo> list = new java.util.ArrayList<>();
            Intent open = new Intent(this, MainActivity.class).setAction(Intent.ACTION_MAIN);
            list.add(new android.content.pm.ShortcutInfo.Builder(this, "open").setShortLabel("SourceBots").setLongLabel("Open SourceBots").setIcon(android.graphics.drawable.Icon.createWithResource(this, R.mipmap.ic_launcher)).setIntent(open).build());
            if (!store.bots.isEmpty()) {
                Store.Bot b = current != null ? current : store.bots.get(0);
                Intent chat = new Intent(this, MainActivity.class).setAction(Intent.ACTION_MAIN).putExtra("schedBot", b.id);
                list.add(new android.content.pm.ShortcutInfo.Builder(this, "bot").setShortLabel(b.name).setLongLabel("Chat with " + b.name).setIcon(android.graphics.drawable.Icon.createWithResource(this, R.mipmap.ic_launcher)).setIntent(chat).build());
            }
            sm.setDynamicShortcuts(list);
        } catch (Exception ignored) {}
    }

    void lockNow() {
        closeDialogs();
        LockSession.manualLock();
        showLock();
    }

    void copyRuntimeToken() {
        ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("SourceBots runtime token", RuntimeHost.token(prefs)));
        toast("Token copied");
    }

    /** Removes app bots that a confirmed delete through the runtime API already removed (with their chat, tasks and schedules). */
    private void pruneDeleted() {
        BotRuntime rt = RuntimeHost.runtime;
        if (rt == null || store == null) return;
        for (Store.Bot b : new ArrayList<>(store.bots)) if (rt.wasDeleted(b.id)) forgetBot(b.id);
    }

    private void forgetBot(String id) {
        store.removeBot(id);
        Sched.deleteForBot(this, id);
        if (current != null && current.id.equals(id)) { current = null; msgs = null; prefs.edit().remove("currentBot").apply(); if ("chat".equals(screen)) screen = "bots"; }
        if (id.equals(workingBot)) workingBot = null;
    }

    private String ago(long t) { return t <= 0 ? "never" : DateUtils.getRelativeTimeSpanString(t, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(); }

    private String botName(BotRuntime rt, String id) { BotRuntime.Bot b = rt.bot(id); if (b != null) return b.name; Store.Bot s = store.bot(id); return s != null ? s.name : id; }

    /** One runtime bot as a rounded gold-trimmed row: name, status, last active, Transcript and Delete. */
    View runtimeBotRow(final BotRuntime.Bot b) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackground(rounded(th.night ? c("#66000000") : c("#CCFFFFFF"), th.fieldStroke, SuiteStyle.RADIUS_CARD));
        row.setPadding(dp(14), dp(10), dp(14), dp(10));
        TextView n = new TextView(this);
        n.setText(b.name);
        n.setTypeface(SourceSuiteUi.MEDIUM);
        n.setTextSize(16);
        n.setTextColor(th.dialogText);
        row.addView(n);
        boolean busy = BotRuntime.BUSY.equals(b.status);
        TextView st = metaText((busy ? "\u25CF Busy" : "\u25CB Idle") + "  \u00B7  last active " + ago(b.lastActive) + (b.description.isEmpty() ? "" : "\n" + (b.description.length() > 140 ? b.description.substring(0, 139) + "\u2026" : b.description)));
        st.setTextSize(12);
        st.setPadding(0, dp(2), 0, dp(6));
        row.addView(st);
        LinearLayout acts = new LinearLayout(this);
        TextView tr = pill("Transcript", false);
        tr.setContentDescription("Read " + b.name + "'s transcript");
        tr.setOnClickListener(v -> { haptic(v); showRuntimeTranscript(b.id); });
        acts.addView(tr, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));
        TextView del = pill("Delete\u2026", false);
        del.setContentDescription("Delete " + b.name + ". Asks you to confirm first.");
        del.setOnClickListener(v -> { haptic(v); confirmDeleteBot(b.id, b.name); });
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
        dl.leftMargin = dp(8);
        acts.addView(del, dl);
        row.addView(acts);
        row.setContentDescription(b.name + (busy ? ", busy" : ", idle") + ", last active " + ago(b.lastActive));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        row.setLayoutParams(lp);
        return row;
    }

    /** Bot runtime panel: status, loopback endpoint and copyable token, every bot, scheduled wake-ups, recent turns (kept across restarts) and the deletion audit. */
    void showRuntimePanel() {
        LinearLayout box = dialogBox();
        section(box, "Status");
        box.addView(dialogTextSmall(RuntimeHost.summary()));
        box.addView(dialogTextSmall("Endpoint: " + RuntimeHost.endpoint() + "\nToken: " + RuntimeHost.masked(prefs) + "  (send it as Authorization: Bearer)"));
        addBtn(box, "Copy runtime API token", v -> copyRuntimeToken());
        addBtn(box, "Copy endpoint", v -> { copy(RuntimeHost.endpoint()); });
        final BotRuntime rt = RuntimeHost.runtime;
        if (rt == null) {
            box.addView(statusRow(RuntimeHost.error.isEmpty() ? "Bot runtime starting\u2026" : "Bot runtime didn't start: " + RuntimeHost.error));
            showThemed(themedDialog("Bot runtime").setView(wrap(box)).setPositiveButton("Close", null));
            return;
        }
        RuntimeHost.sync(store.bots);
        List<BotRuntime.Bot> bots = rt.list();
        section(box, "Bots  (" + bots.size() + ")");
        if (bots.isEmpty()) box.addView(dialogTextSmall("No bots yet. Create one in Your bots, or POST /bots from Termux."));
        for (BotRuntime.Bot b : bots) box.addView(runtimeBotRow(b));
        section(box, "Scheduled wake-ups");
        List<BotRuntime.Wake> ws = rt.wakes();
        StringBuilder wsb = new StringBuilder();
        for (BotRuntime.Wake w : ws) {
            wsb.append(w.active ? "\u25CF " : "\u25CB ").append(botName(rt, w.botId)).append("  \u00B7  ").append(w.kind);
            if (w.intervalMs > 0) wsb.append(" every ").append(w.intervalMs / 60000L).append(" min");
            wsb.append(w.active ? "  \u00B7  next " + ago(w.nextAt) : "  \u00B7  finished").append("  \u00B7  ran ").append(w.runs).append(w.runs == 1 ? " time" : " times");
            if (!w.tasks.isEmpty()) wsb.append("\n   tasks: ").append(android.text.TextUtils.join(", ", w.tasks));
            wsb.append('\n');
        }
        box.addView(dialogTextSmall(ws.isEmpty() ? "None scheduled. Bots or local apps can add them with POST /bots/{id}/schedule." : wsb.toString().trim()));
        section(box, "Recent turns (kept across restarts)");
        StringBuilder tsb = new StringBuilder();
        for (JSONObject t : rt.recentTurns(null, 12)) {
            String p = t.optString("prompt", "");
            tsb.append(botName(rt, t.optString("botId"))).append("  \u00B7  ").append(t.optString("status"));
            if (t.optLong("finishedAt") > 0) tsb.append("  \u00B7  ").append(ago(t.optLong("finishedAt")));
            if (!p.isEmpty()) tsb.append("\n   \u201C").append(p.length() > 80 ? p.substring(0, 79) + "\u2026" : p).append('\u201D');
            if (!t.optString("error").isEmpty()) tsb.append("\n   ").append(t.optString("error"));
            tsb.append('\n');
        }
        box.addView(dialogTextSmall(tsb.length() == 0 ? "No turns yet." : tsb.toString().trim()));
        section(box, "Deletion audit (deletions.log)");
        StringBuilder dsb = new StringBuilder();
        for (JSONObject r : rt.deletions(5)) dsb.append(r.optString("name")).append("  \u00B7  ").append(ago(r.optLong("timestamp"))).append("  \u00B7  confirmed\n");
        box.addView(dialogTextSmall(dsb.length() == 0 ? "No bots deleted." : dsb.toString().trim()));
        showThemed(themedDialog("Bot runtime").setView(wrap(box)).setPositiveButton("Close", null));
    }

    /** A runtime bot's transcript (newest 60 turns), with Copy. */
    void showRuntimeTranscript(String botId) {
        BotRuntime rt = RuntimeHost.runtime;
        if (rt == null) { notDone("The bot runtime is still starting."); return; }
        try {
            List<BotRuntime.Turn> all = rt.transcript(botId, 0, 0);
            StringBuilder s = new StringBuilder();
            for (BotRuntime.Turn t : all.subList(Math.max(0, all.size() - 60), all.size()))
                s.append('#').append(t.seq).append("  ").append(t.role).append("  \u00B7  ").append(ago(t.timestamp)).append('\n').append(t.text).append("\n\n");
            final String text = s.length() == 0 ? "No turns yet." : s.toString().trim();
            showThemed(themedDialog(botName(rt, botId) + " \u00B7 transcript").setView(wrap(withText(text))).setPositiveButton("Close", null).setNeutralButton("Copy", (x, y) -> copy(text)));
        } catch (Exception e) { notDone(errText(e)); }
    }

    /** v0.9.0: explicit delete confirmation plus app lock re-authentication, then BotRuntime.deleteBot(id, true). Never automatic. */
    void confirmDeleteBot(final String id, final String name) {
        final BotRuntime rt = RuntimeHost.runtime;
        if (rt == null) { notDone("The bot runtime is still starting, so nothing was deleted. Try again in a moment."); return; }
        showThemed(themedDialog("Delete " + name + "?").setView(dialogText("This removes " + name + " for good: its chat and transcript, memory, attached files, scheduled wake-ups, tasks and saved turn status. The delete is written to the audit log. It can't be undone."))
                .setPositiveButton("Yes, delete it", (x, y) -> reauthAndRun("Confirm permanent delete", "Enter your app lock code to delete " + name + " for good.", () -> new Thread(() -> {
                    String err = null;
                    try {
                        Store.Bot sb = store.bot(id);
                        if (rt.bot(id) == null && sb != null) rt.importBot(sb.id, sb.name, sb.description);
                        rt.deleteBot(id, true);
                    } catch (Exception e) { err = errText(e); }
                    final String fe = err;
                    ui.post(() -> {
                        if (fe != null) { notDone("Not deleted: " + fe); return; }
                        forgetBot(id);
                        closeDialogs();
                        show(screen);
                        toast(name + " deleted");
                    });
                }, "bot-delete").start()))
                .setNegativeButton("Cancel", null));
    }

    /** First confirmation for a destructive action, then app lock re-authentication. */
    private void confirmDeleteWithReauth(String title, String body, final Runnable then) {
        showThemed(themedDialog(title).setView(dialogText(body))
                .setPositiveButton("Continue", (x, y) -> reauthAndRun("Confirm delete", "Enter your app lock code to confirm this delete.", then))
                .setNegativeButton("Cancel", null));
    }

    /** Asks for the app lock code off the main thread and runs the action only after it verifies. */
    private void reauthAndRun(String title, String body, final Runnable then) {
        LinearLayout box = dialogBox();
        box.addView(dialogTextSmall(body));
        final EditText code = field(box, "App lock code", "", true);
        code.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        code.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        final AlertDialog d = showThemed(themedDialog(title).setView(wrap(box)).setPositiveButton("Confirm", null).setNegativeButton("Cancel", null));
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            final String pin = code.getText().toString();
            bg.execute(() -> {
                final String why = AppLock.verifyForSensitive(prefs, pin);
                ui.post(() -> {
                    if (why != null) { code.setText(""); notDone(why); return; }
                    d.dismiss();
                    then.run();
                });
            });
        }));
    }

    /** Sends an error to the local IssueEvent outbox and GitHub Issues bus. Never called with secrets in the message. */
    void reportIssue(String code, String message, String operation) {
        if (issues == null) return;
        final String sc = screen, op = operation == null ? "" : operation;
        bg.execute(() -> { try { issues.report("error", "network".equals(code) ? "network" : "runtime", code, message, sc, op, "", 0); } catch (Exception ignored) {} });
    }

    // ===== Great Source AI styling helpers (same values as GSAI) =====

    private ImageButton barButton(int icon, String desc, View.OnClickListener l) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(icon);
        b.setBackgroundResource(R.drawable.ripple_gold);   // v0.8.10 Part 9: tactile gold ripple
        b.setColorFilter(th.icon);
        b.setContentDescription(desc);
        b.setOnClickListener(v -> { haptic(v); if (l != null) l.onClick(v); });   // v0.8.10 Part 9: haptic tap on every bar icon
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(44)));
        return b;
    }

    LinearLayout.LayoutParams pillParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
        p.leftMargin = dp(4);
        return p;
    }

    TextView pill(String label, boolean active) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(13);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), 0, dp(10), 0);
        t.setTextColor(active ? Color.BLACK : (th.night ? c("#FAF7F2") : th.fieldText));
        t.setBackground(active ? goldFill() : rounded(th.night ? c("#99000000") : c("#FFFFFFFF"), th.fieldStroke, 15));
        return t;
    }

    private View hexagramView() {
        View v = new View(this);
        v.setBackground(new Sacred.Art(Sacred.Kind.HEXAGRAM, 0.95f, Sacred.Place.CENTER, 0.9f, dens, 1.2f, th.night ? 0xD4AF5A : 0xC69D45));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(13), dp(13)));
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    private TextView goldText(String text, Typeface tf, float sizeSp) {
        final TextView t = new TextView(this);
        t.setText(text);
        t.setTypeface(tf);
        t.setTextSize(sizeSp);
        t.setTextColor(c(GOLD));
        t.setSingleLine(true);
        t.setShadowLayer(th.night ? 12f : 8f, 0f, 0f, th.night ? Color.argb(190, 212, 175, 55) : Color.argb(150, 230, 196, 106));
        t.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> {
            int h = b - tp;
            if (h <= 0) return;
            t.getPaint().setShader(new LinearGradient(0, t.getPaddingTop(), 0, h - t.getPaddingBottom(), th.logo, new float[]{0f, 0.3f, 0.65f, 1f}, Shader.TileMode.CLAMP));
            t.invalidate();
        });
        return t;
    }

    /** Logo: "Source" in Italianno script + "Bots" in Cormorant SC, as GSAI's "Great Source" + "AI". */
    private LinearLayout logoView(float sizeSp) {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        TextView a = goldText("Source", script, sizeSp);
        a.setPadding(dp(4), 0, dp(3), 0);
        TextView b = goldText("Bots", serifSC, sizeSp * 0.6f);
        b.setLetterSpacing(0.06f);
        b.setPadding(dp(1), dp(3), dp(4), 0);
        l.addView(a);
        l.addView(b);
        l.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        return l;
    }

    /** v0.8.6: gold pill (22 dp) with the metallic multi-stop gold trim and a soft gold ripple. */
    android.graphics.drawable.Drawable goldFill() {
        return GoldTrim.pressable(dens, SuiteStyle.GOLD_FILL, SuiteStyle.RADIUS_BUTTON, SuiteStyle.TRIM_DP);
    }

    Button goldButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(Color.BLACK);
        b.setTypeface(SourceSuiteUi.MEDIUM);   // v0.8.6 Apple-style
        b.setAllCaps(false);
        b.setMinWidth(dp(64));
        b.setMinimumWidth(dp(64));
        b.setPadding(dp(18), 0, dp(18), 0);
        b.setTextSize(SuiteStyle.SP_BUTTON);
        b.setLetterSpacing(SuiteStyle.LS_BUTTON);
        b.setStateListAnimator(null);
        b.setElevation(dp(2));   // v0.8.3: subtle elevation on every gold button
        b.setBackground(goldFill());
        return b;
    }

    /** v0.8.6: rounded panel (at least 18 dp) with the metallic gold trim. The stroke colour is kept for callers; the trim is always gold. */
    android.graphics.drawable.Drawable rounded(int fill, int stroke, float radiusDp) {
        return GoldTrim.pressable(dens, new int[]{fill}, Math.max(SuiteStyle.RADIUS_PANEL, radiusDp), SuiteStyle.TRIM_THIN_DP);
    }

    /** v0.8.6: 20 dp Apple-style bubbles with the metallic gold trim. */
    private android.graphics.drawable.Drawable bubbleBg(boolean assistant) {
        return new GoldTrim(dens, assistant ? new int[]{th.asstA, th.asstB} : new int[]{th.userA, th.userB}, SuiteStyle.RADIUS_CARD, assistant ? SuiteStyle.TRIM_THIN_DP : SuiteStyle.TRIM_DP);
    }

    private LinearLayout.LayoutParams rowParams(boolean right) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        lp.gravity = right ? Gravity.END : Gravity.START;
        if (right) lp.leftMargin = dp(48); else lp.rightMargin = dp(24);
        return lp;
    }

    private TextView metaText(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(11);
        t.setTextColor(th.meta);
        return t;
    }

    private TextView metaLink(String s, String desc, View.OnClickListener l) {
        TextView t = metaText(s);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(10), dp(6), dp(6), dp(6));
        t.setContentDescription(desc);
        t.setOnClickListener(l);
        return t;
    }

    AlertDialog.Builder themedDialog(String titleText) {
        TextView t = new TextView(this);
        t.setText(titleText);
        t.setTextColor(th.dialogAccent);
        t.setTextSize(SuiteStyle.SP_TITLE);
        t.setTypeface(SourceSuiteUi.MEDIUM);   // v0.8.6 Apple-style title
        t.setLetterSpacing(SuiteStyle.LS_TITLE);
        t.setPadding(dp(24), dp(20), dp(24), dp(6));
        int style = th.night ? android.R.style.Theme_Material_Dialog_Alert : android.R.style.Theme_Material_Light_Dialog_Alert;
        return new AlertDialog.Builder(this, style).setCustomTitle(t);
    }

    AlertDialog showThemed(AlertDialog.Builder b) {
        final AlertDialog d = b.create();
        dialogs.add(d);
        d.setOnDismissListener(x -> dialogs.remove(d));
        d.setOnShowListener(x -> {
            if (d.getWindow() != null) d.getWindow().setBackgroundDrawable(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{dialogBackground(), SourceSuiteUi.border(dens, SuiteStyle.RADIUS_CARD)}));   // v0.8.4: detailed border (v0.8.6 gold trim)
            SourceSuiteUi.fullScreen(d);   // v0.8.4: every window opens full screen
            if (d.getWindow() != null) SourceSuiteUi.keepAppleFonts(d.getWindow().getDecorView());   // v0.8.6 Apple-style type
            for (int w : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL}) {
                Button btn = d.getButton(w);
                if (btn != null) { btn.setTextColor(th.dialogAccent); btn.setAllCaps(false); btn.setTypeface(SourceSuiteUi.MEDIUM); btn.setLetterSpacing(SuiteStyle.LS_BUTTON); }
            }
        });
        d.show();
        return d;
    }

    /**
     * v0.7: Great Source AI's lock-screen background spectrum (with the peach finish) as a drawable. Radius 0 is the window;
     * with a radius it is a dialog: the same spectrum under a soft wash so text stays readable, with a gold rim.
     */
    GradientDrawable skyDrawable(float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, th.sky);
        g.setColors(th.sky, th.skyPos);
        if (radiusDp > 0) g.setCornerRadius(dp(radiusDp));
        return g;
    }

    /** A dialog window background: the spectrum plus the wash that keeps text readable. */
    android.graphics.drawable.Drawable dialogBackground() {
        GradientDrawable wash = new GradientDrawable();
        wash.setColor(th.dialogScrim); wash.setCornerRadius(dp(SuiteStyle.RADIUS_CARD));   // v0.8.6: 20 dp, the trim is drawn by SourceSuiteUi.border
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{skyDrawable(SuiteStyle.RADIUS_CARD), wash});
        return ld;
    }

    LinearLayout dialogBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), 0, dp(24), dp(12));   // v0.8.3: consistent padding on every screen
        return box;
    }

    ScrollView wrap(View v) { ScrollView s = new ScrollView(this); s.addView(v); return s; }

    LinearLayout withText(String s) { LinearLayout b = dialogBox(); b.addView(dialogTextSmall(s)); return b; }

    TextView dialogText(String s) {
        TextView m = new TextView(this);
        m.setText(s);
        m.setTextColor(th.dialogText);
        m.setTextSize(SuiteStyle.SP_BODY);
        m.setTypeface(SourceSuiteUi.TEXT);
        m.setLineSpacing(0, SuiteStyle.LINE_SPACING);
        m.setPadding(dp(24), dp(8), dp(24), dp(8));
        return m;
    }

    TextView dialogTextSmall(String s) {
        TextView m = new TextView(this);
        m.setText(s);
        m.setTextColor(th.dialogText);
        m.setTextSize(14);
        m.setTypeface(SourceSuiteUi.TEXT);
        m.setLineSpacing(0, SuiteStyle.LINE_SPACING);
        m.setPadding(0, dp(6), 0, dp(4));
        return m;
    }

    TextView label(LinearLayout parent, String s) {
        TextView l = new TextView(this);
        l.setText(s);
        l.setTextColor(th.dialogAccent);
        l.setTypeface(SourceSuiteUi.MEDIUM);
        l.setLetterSpacing(SuiteStyle.LS_CAPTION);
        l.setPadding(dp(4), dp(12), 0, dp(4));
        parent.addView(l);
        return l;
    }

    EditText field(LinearLayout parent, String label, String value, boolean password) {
        label(parent, label);
        EditText e = new EditText(this);
        e.setText(value);
        e.setTextColor(th.dialogText);
        e.setHintTextColor(th.night ? c("#B0B0B0") : th.hint);
        e.setBackground(new GoldTrim(dens, new int[]{th.night ? th.fieldBg : c("#F2FFFFFF")}, SuiteStyle.RADIUS_INPUT, SuiteStyle.TRIM_THIN_DP));   // v0.8.6: 16 dp input, gold trim
        e.setSingleLine(true);
        e.setTextSize(SuiteStyle.SP_BODY);
        e.setTypeface(SourceSuiteUi.TEXT);
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        e.setContentDescription(label);
        if (password) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        parent.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return e;
    }

    TextView section(LinearLayout parent, String title) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(th.dialogAccent);
        t.setTypeface(SourceSuiteUi.MEDIUM);   // v0.8.6 Apple-style
        t.setTextSize(SuiteStyle.SP_HEADING);
        t.setLetterSpacing(SuiteStyle.LS_HEADING);
        t.setPadding(0, dp(22), 0, dp(4));
        t.setAccessibilityHeading(true);
        t.setTag(SECTION_TAG);   // v0.8.3: Settings search groups options by section
        parent.addView(t);
        View line = new View(this);
        line.setTag(SECTION_LINE_TAG);
        line.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{SuiteStyle.GOLD_TRIM[0], SuiteStyle.GOLD_TRIM[1], SuiteStyle.GOLD_TRIM[2], 0x007E8C87}));   // v0.8.6 gold hairline
        parent.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        return t;
    }

    private void haptic(View v) { if (v != null) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); }
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
    private void scrollDown() { if (scroll != null) scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN)); }
    private static String clip(String s, int n) { return s.length() > n ? s.substring(0, n - 1) + "\u2026" : s; }
    private static String join(List<String> l) { StringBuilder b = new StringBuilder(); for (String s : l) { if (b.length() > 0) b.append('\n'); b.append(s); } return b.toString(); }
}
