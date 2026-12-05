package com.sourcebots.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.text.InputType;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.TimePicker;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** v0.7 screens for bot schedules: the global Schedules screen (More menu), the Schedules section on a bot's edit page, and the job editor. */
final class SchedUi {
    private final MainActivity a;

    SchedUi(MainActivity a) { this.a = a; }

    private int dp(float v) { return a.dp(v); }

    // ------------------------------------------------------------------ global screen

    View screen() {
        ScrollView sv = new ScrollView(a);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(12), dp(4), dp(12), dp(20));
        sv.addView(col);
        a.section(col, "Schedules");
        col.addView(a.dialogTextSmall("Every bot can run jobs on its own: pick when, how often, or pause it. Each run uses that bot's brain, logs to Today's report and the Activity log, posts the answer in the bot's chat and sends a notification."));
        col.addView(a.dialogTextSmall("Email, Post and Do run by themselves. Buy, Delete, Install, Hands and app builds wait for your tap: you get a notification and a card in the chat."));
        boolean exact = Sched.canExact(a);
        col.addView(a.dialogTextSmall("Timing: " + (exact ? "exact \u2713" : "approximate \u2717 (Android may run jobs a few minutes late until you allow exact alarms)")));
        if (!exact) a.addButton(col, "Allow exact timing", v -> {
            try { a.startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + a.getPackageName()))); } catch (Exception e) { a.toast("Open Android Settings \u2192 Apps \u2192 SourceBots \u2192 Alarms & reminders"); }
        });
        boolean notif = android.os.Build.VERSION.SDK_INT < 33 || a.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (!notif) {
            col.addView(a.dialogTextSmall("Notifications are off, so you won't be told when a run finishes or needs your tap."));
            a.addButton(col, "Allow notifications", v -> a.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7));
        }
        a.addButton(col, "+ New schedule", v -> newJob());
        List<Sched.Job> jobs = Sched.load(a.getFilesDir());
        final long now = System.currentTimeMillis();
        Collections.sort(jobs, (x, y) -> {
            long nx = SchedLogic.nextRun(x.spec(), now), ny = SchedLogic.nextRun(y.spec(), now);
            if ((nx < 0) != (ny < 0)) return nx < 0 ? 1 : -1;
            return Long.compare(nx, ny);
        });
        if (jobs.isEmpty()) a.empty(col, a.store.bots.isEmpty() ? "No bots yet. Create a bot first, then give it a schedule." : "No schedules yet. Tap \u201C+ New schedule\u201D, or open a bot's Edit page and use its Schedules section.");
        for (Sched.Job j : jobs) row(col, j, () -> a.show("schedules"), true);
        return sv;
    }

    private void newJob() {
        if (a.store.bots.isEmpty()) { a.toast("Create a bot first"); return; }
        final String[] names = new String[a.store.bots.size()];
        for (int i = 0; i < names.length; i++) names[i] = a.store.bots.get(i).name;
        a.showThemed(a.themedDialog("Which bot runs it?").setItems(names, (d, w) -> editJob(null, a.store.bots.get(w).id, () -> a.show("schedules"))));
    }

    // ------------------------------------------------------------------ bot edit page section

    void botSection(final LinearLayout box, final Store.Bot bot) {
        a.section(box, "Schedules");
        box.addView(a.dialogTextSmall(bot.name + " can run jobs by itself. Pick when and how often, or pause or turn off any of them."));
        final LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        final Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            list.removeAllViews();
            List<Sched.Job> jobs = Sched.forBot(a.getFilesDir(), bot.id);
            if (jobs.isEmpty()) list.addView(a.dialogTextSmall("No schedules yet."));
            for (Sched.Job j : jobs) row(list, j, fill[0], false);
        };
        fill[0].run();
        box.addView(list);
        a.addBtn(box, "+ Add a schedule", v -> editJob(null, bot.id, fill[0]));
    }

    // ------------------------------------------------------------------ one job row

    private void row(LinearLayout col, final Sched.Job j, final Runnable refresh, boolean showBot) {
        Store.Bot b = a.store.bot(j.botId);
        String title = (j.name.isEmpty() ? "Scheduled job" : j.name) + (showBot ? " \u00b7 " + (b == null ? "(bot removed)" : b.name) : "");
        StringBuilder d = new StringBuilder(SchedLogic.freqText(j.spec())).append('\n').append(Sched.nextText(j));
        if (!j.endDate.isEmpty()) d.append("\nEnds ").append(j.endDate);
        if (j.lastRun > 0) d.append("\nLast run ").append(Sched.when(j.lastRun)).append(j.lastResult.isEmpty() ? "" : ": " + j.lastResult);
        String flag = !j.waiting.isEmpty() ? "Needs your tap" : SchedLogic.PAUSED.equals(j.state) ? "Paused" : SchedLogic.OFF.equals(j.state) ? "Off" : null;
        final boolean on = SchedLogic.ON.equals(j.state);
        String toggle = on ? "Pause" : SchedLogic.PAUSED.equals(j.state) ? "Resume" : "Turn on";
        a.bizRow(col, title, d.toString(), flag, new String[]{toggle, "Run now", "Edit", "Delete"}, new View.OnClickListener[]{
                v -> { Sched.setState(a, j.id, on ? SchedLogic.PAUSED : SchedLogic.ON); a.toast(on ? "Paused" : "On"); refresh.run(); },
                v -> runNow(j, refresh),
                v -> editJob(j, j.botId, refresh),
                v -> confirmDelete(j, refresh)});
    }

    private void runNow(final Sched.Job j, final Runnable refresh) {
        a.toast("Running\u2026");
        Sched.RUN.execute(() -> {
            final String r = Sched.runJob(a, j.id, true);
            a.ui.post(() -> { a.toast(r); refresh.run(); });
        });
    }

    private void confirmDelete(final Sched.Job j, final Runnable refresh) {
        a.showThemed(a.themedDialog("Delete this schedule?").setView(a.dialogText("\u201C" + j.name + "\u201D will stop running and be removed. The bot, its chat and the messages it already posted stay.")
                ).setPositiveButton("Keep", null).setNegativeButton("Delete", (x, y) -> {
            Sched.cancelAlarm(a, j.id); Sched.delete(a.getFilesDir(), j.id); a.toast("Deleted"); refresh.run();
        }));
    }

    // ------------------------------------------------------------------ editor

    private static final String[][] ACTIONS = {
            {"Email (sends by itself)", "EMAIL | to@example.com | Subject | {reply}"},
            {"Post (posts by itself)", "POST | {reply}"},
            {"Do a Connection (runs by itself)", "DO | connection name | key=value"},
            {"Buy (waits for your tap)", "BUY | item | store | price | url"},
            {"Delete (waits for your tap)", "DELETE | target"},
            {"Hands (waits for your tap)", "HANDS | what to do on the tablet"},
            {"Build an app (waits for your tap)", "APP_BUILD | app name"},
            {"Install newest build (waits for your tap)", "APP_INSTALL | app name"},
            {"No action", ""}};

    void editJob(final Sched.Job existing, final String botId, final Runnable done) {
        final boolean create = existing == null;
        final Sched.Job j;
        if (create) {
            j = new Sched.Job();
            j.botId = botId;
            j.startDate = LocalDate.now().toString();
            LocalTime t = LocalTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0);
            j.startTime = t.toString().substring(0, 5);
            j.freq = SchedLogic.DAILY;
        } else j = existing.copy();
        Store.Bot bot = a.store.bot(botId);
        LinearLayout box = a.dialogBox();
        if (bot != null) box.addView(a.dialogTextSmall("Runs " + bot.name + " with its own brain setting."));
        final EditText nameF = a.field(box, "Name", j.name, false);
        final EditText promptF = a.field(box, "What to do (the instruction the bot follows each run)", j.prompt, false);
        promptF.setSingleLine(false); promptF.setMinLines(3); promptF.setMaxLines(8);
        final EditText actionF = a.field(box, "Tool action (optional)", j.action, false);
        actionF.setSingleLine(false); actionF.setMinLines(1); actionF.setMaxLines(4);
        box.addView(a.dialogTextSmall("Same format as a bot's ACTION line. {reply} is replaced with the bot's answer. Email, Post and Do run by themselves; anything else waits for your tap."));
        a.addBtn(box, "Choose an action type\u2026", v -> {
            String[] names = new String[ACTIONS.length];
            for (int i = 0; i < names.length; i++) names[i] = ACTIONS[i][0];
            a.showThemed(a.themedDialog("Action type").setItems(names, (dd, w) -> { actionF.setText(ACTIONS[w][1]); actionF.setSelection(actionF.length()); }));
        });
        a.section(box, "When");
        final TextView dateB = bigButton(box), timeB = bigButton(box);
        final Runnable showDT = () -> {
            LocalDate d = LocalDate.parse(j.startDate);
            dateB.setText("Start date: " + d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.US) + " " + d);
            timeB.setText("Start time: " + SchedLogic.time12(LocalTime.parse(j.startTime)));
            dateB.setContentDescription(dateB.getText() + ". Double-tap to change."); timeB.setContentDescription(timeB.getText() + ". Double-tap to change.");
        };
        showDT.run();
        dateB.setOnClickListener(v -> pickDate("Start date", LocalDate.parse(j.startDate), d -> { j.startDate = d.toString(); showDT.run(); }));
        timeB.setOnClickListener(v -> pickTime("Start time", LocalTime.parse(j.startTime), t -> { j.startTime = t.toString().substring(0, 5); showDT.run(); }));
        a.label(box, "How often");
        final TextView freqB = bigButton(box);
        final LinearLayout freqBox = new LinearLayout(a);
        freqBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(freqBox);
        final EditText[] num = new EditText[1];
        final Runnable[] fillFreq = new Runnable[1];
        final Runnable readNum = () -> {
            if (num[0] == null) return;
            try { int n = Integer.parseInt(num[0].getText().toString().trim()); if (SchedLogic.MONTHLY.equals(j.freq)) j.dom = n; else j.every = n; } catch (Exception ignored) {}
        };
        fillFreq[0] = () -> {
            freqBox.removeAllViews(); num[0] = null;
            freqB.setText("Frequency: " + SchedLogic.FREQ_NAMES[indexOf(j.freq)]);
            freqB.setContentDescription(freqB.getText() + ". Double-tap to change.");
            switch (j.freq) {
                case SchedLogic.MINUTES:
                    num[0] = a.field(freqBox, "Every how many minutes (" + SchedLogic.MIN_MINUTES + " or more)", String.valueOf(Math.max(j.every, SchedLogic.MIN_MINUTES)), false);
                    num[0].setInputType(InputType.TYPE_CLASS_NUMBER); break;
                case SchedLogic.HOURS:
                    num[0] = a.field(freqBox, "Every how many hours", String.valueOf(Math.max(1, Math.min(j.every, SchedLogic.MAX_HOURS))), false);
                    num[0].setInputType(InputType.TYPE_CLASS_NUMBER); break;
                case SchedLogic.WEEKDAYS:
                    freqBox.addView(a.dialogTextSmall("Runs on these days at the start time:"));
                    LinearLayout days = new LinearLayout(a);
                    for (int i = 0; i < 7; i++) {
                        final int bit = 1 << i;
                        TextView p = a.pill(SchedLogic.DAY_SHORT[i], (j.weekdays & bit) != 0);
                        p.setContentDescription(SchedLogic.DAY_SHORT[i] + ((j.weekdays & bit) != 0 ? ", selected" : ", not selected") + ". Double-tap to toggle.");
                        p.setOnClickListener(v -> { readNum.run(); j.weekdays ^= bit; fillFreq[0].run(); });
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(36), 1);
                        lp.rightMargin = dp(3);
                        days.addView(p, lp);
                    }
                    freqBox.addView(days); break;
                case SchedLogic.MONTHLY:
                    num[0] = a.field(freqBox, "Day of the month (1 to 31)", String.valueOf(Math.max(1, Math.min(31, j.dom))), false);
                    num[0].setInputType(InputType.TYPE_CLASS_NUMBER);
                    freqBox.addView(a.dialogTextSmall("A short month uses its last day (day 31 runs on Feb 28 or 29, Apr 30...).")); break;
                case SchedLogic.WEEKLY:
                    freqBox.addView(a.dialogTextSmall("Runs every " + LocalDate.parse(j.startDate).getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.US) + " (the weekday of the start date) at the start time.")); break;
                case SchedLogic.DAILY:
                    freqBox.addView(a.dialogTextSmall("Runs every day at the start time.")); break;
                case SchedLogic.ONCE:
                    freqBox.addView(a.dialogTextSmall("Runs one time, at the start date and time.")); break;
                default: break;
            }
        };
        fillFreq[0].run();
        freqB.setOnClickListener(v -> {
            readNum.run();
            a.showThemed(a.themedDialog("How often").setItems(SchedLogic.FREQ_NAMES, (dd, w) -> {
                j.freq = SchedLogic.FREQS[w];
                if (SchedLogic.MINUTES.equals(j.freq) && j.every < SchedLogic.MIN_MINUTES) j.every = 30;
                if (SchedLogic.HOURS.equals(j.freq) && (j.every < 1 || j.every > SchedLogic.MAX_HOURS)) j.every = 1;
                if (SchedLogic.WEEKDAYS.equals(j.freq) && j.weekdays == 0) j.weekdays = 1 | 2 | 4 | 8 | 16;
                fillFreq[0].run();
            }));
        });
        a.label(box, "End date (optional)");
        final TextView endB = bigButton(box);
        final Runnable showEnd = () -> {
            endB.setText(j.endDate.isEmpty() ? "No end date. Tap to pick one." : "Ends " + j.endDate + ". Tap to change.");
            endB.setContentDescription(endB.getText().toString());
        };
        showEnd.run();
        endB.setOnClickListener(v -> pickDate("End date", j.endDate.isEmpty() ? LocalDate.parse(j.startDate) : LocalDate.parse(j.endDate), d -> { j.endDate = d.toString(); showEnd.run(); }));
        a.addBtn(box, "Clear end date", v -> { j.endDate = ""; showEnd.run(); });
        a.label(box, "Status");
        final LinearLayout stateRow = new LinearLayout(a);
        box.addView(stateRow);
        final Runnable[] fillState = new Runnable[1];
        fillState[0] = () -> {
            stateRow.removeAllViews();
            String[] ids = {SchedLogic.ON, SchedLogic.PAUSED, SchedLogic.OFF}, names = {"On", "Paused", "Off"};
            for (int i = 0; i < 3; i++) {
                final String id = ids[i];
                TextView p = a.pill(names[i], id.equals(j.state));
                p.setContentDescription(names[i] + (id.equals(j.state) ? ", selected" : ". Double-tap to choose."));
                p.setOnClickListener(v -> { j.state = id; fillState[0].run(); });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
                lp.rightMargin = dp(8);
                stateRow.addView(p, lp);
            }
        };
        fillState[0].run();
        box.addView(a.dialogTextSmall("Paused keeps the schedule but skips its runs until you resume. Off is the same, switched off."));
        AlertDialog.Builder bld = a.themedDialog(create ? "New schedule" : "Edit schedule").setView(a.wrap(box)).setPositiveButton("Save", null).setNegativeButton("Cancel", null);
        if (!create) bld.setNeutralButton("Delete", null);
        final AlertDialog dlg = a.showThemed(bld);
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            readNum.run();
            String name = nameF.getText().toString().trim(), prompt = promptF.getText().toString().trim(), action = actionF.getText().toString().trim();
            if (name.isEmpty()) { nameF.setError("Give it a name"); nameF.requestFocus(); return; }
            if (name.length() > 40) { nameF.setError("40 letters at most"); nameF.requestFocus(); return; }
            if (prompt.isEmpty() && action.isEmpty()) { promptF.setError("Say what to do, or add a tool action"); promptF.requestFocus(); return; }
            if (MainActivity.SECRET.matcher(prompt + " " + action).find() || MainActivity.CARD.matcher(prompt + " " + action).find()) {
                promptF.setError("That looks like a password, PIN, code or card number. Bots never need those. Remove it."); promptF.requestFocus(); return;
            }
            if (!action.isEmpty()) {
                String line = action.replaceFirst("(?i)^\\s*ACTION\\s*:\\s*", "");
                String[] f = Actions.fields(line, 3);
                if (Actions.title(f[0]) == null) { actionF.setError("SourceBots doesn't know the action \u201C" + f[0] + "\u201D. Use Choose an action type."); actionF.requestFocus(); return; }
                action = line;
            }
            j.name = name; j.prompt = prompt; j.action = action;
            String bad = SchedLogic.validate(j.spec());
            if (bad != null) { a.toast(bad); return; }
            if (SchedLogic.ON.equals(j.state) && SchedLogic.nextRun(j.spec(), System.currentTimeMillis()) < 0) {
                a.toast(SchedLogic.ONCE.equals(j.freq) ? "That start time has passed. Pick a later time, or set it to Off." : "It has no more runs before the end date. Change the dates, or set it to Off.");
                return;
            }
            j.waiting = create ? "" : j.waiting;
            Sched.put(a.getFilesDir(), j);
            Sched.rescheduleAll(a, false);
            dlg.dismiss();
            a.toast(create ? "Schedule added" : "Saved");
            if (done != null) done.run();
        });
        if (!create) dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> confirmDelete(existing, () -> { dlg.dismiss(); if (done != null) done.run(); }));
    }

    private static int indexOf(String freq) { for (int i = 0; i < SchedLogic.FREQS.length; i++) if (SchedLogic.FREQS[i].equals(freq)) return i; return 3; }

    private TextView bigButton(LinearLayout box) {
        TextView t = a.pill("", false);
        t.setSingleLine(false);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setTextSize(15);
        t.setPadding(dp(14), 0, dp(14), 0);
        box.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        ((LinearLayout.LayoutParams) t.getLayoutParams()).topMargin = dp(6);
        return t;
    }

    // ------------------------------------------------------------------ pickers (spinner style, same sky as everything else)

    private interface DateDone { void done(LocalDate d); }
    private interface TimeDone { void done(LocalTime t); }

    private ContextThemeWrapper pickerContext() { return new ContextThemeWrapper(a, a.th.night ? R.style.SbPickersNight : R.style.SbPickersLight); }

    private void pickDate(String title, LocalDate cur, final DateDone done) {
        final DatePicker dp = new DatePicker(pickerContext());
        dp.updateDate(cur.getYear(), cur.getMonthValue() - 1, cur.getDayOfMonth());
        LinearLayout box = a.dialogBox();
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.addView(dp);
        a.showThemed(a.themedDialog(title).setView(box).setPositiveButton("OK", (x, y) -> done.done(LocalDate.of(dp.getYear(), dp.getMonth() + 1, dp.getDayOfMonth()))).setNegativeButton("Cancel", null));
    }

    private void pickTime(String title, LocalTime cur, final TimeDone done) {
        final TimePicker tp = new TimePicker(pickerContext());
        tp.setIs24HourView(false);
        tp.setHour(cur.getHour()); tp.setMinute(cur.getMinute());
        LinearLayout box = a.dialogBox();
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.addView(tp);
        a.showThemed(a.themedDialog(title).setView(box).setPositiveButton("OK", (x, y) -> done.done(LocalTime.of(tp.getHour(), tp.getMinute()))).setNegativeButton("Cancel", null));
    }
}
