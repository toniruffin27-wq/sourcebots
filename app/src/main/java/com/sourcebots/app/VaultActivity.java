package com.sourcebots.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * v0.7.6: the secure hand-over panel for logins and cards. Screenshots remain unrestricted across all windows. Values are encrypted with an Android Keystore key (VaultStore). Bots only see placeholders.
 * It closes itself whenever it leaves the screen, so it can only be opened again from the unlocked app.
 */
public class VaultActivity extends Activity {
    private SharedPreferences prefs;
    private Theme th;
    private float dens;
    private LinearLayout list;
    private String target, why;
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final String CLIP_LABEL = "SourceBots hand-over";

    int dp(float v) { return (int) (v * dens + 0.5f); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dens = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences("sourcebots", MODE_PRIVATE);
        th = Theme.get("night".equals(prefs.getString("theme", "light")));
        target = getIntent().getStringExtra("target");
        why = getIntent().getStringExtra("why");
        getWindow().getDecorView().setBackgroundColor(th.dialogBg);
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(18), dp(18), dp(28));
        sv.addView(col);
        TextView h = text("Secure hand-over", 24, th.dialogAccent);
        h.setTypeface(Typeface.create(SuiteStyle.FONT_MEDIUM, Typeface.NORMAL));   // v0.8.6 Apple-style heading
        h.setAccessibilityHeading(true);
        col.addView(h);
        col.addView(text("Logins and cards saved here are encrypted on this tablet with an Android Keystore key. Bots only ever see placeholders such as {{login:netflix}} or {{card:visa}}, never the values. "
                + "Screenshots stay unrestricted on this screen. The card security code (CVC) is never saved: type it yourself when a site asks. "
                + "This panel closes when you leave it.", 14, th.dialogText));
        if (target != null) {
            TextView ask = text("A bot asked for " + target + (why == null || why.isEmpty() ? "." : " (" + why + ").") + " Copy what the site needs below. The bot doesn't get it.", 15, th.dialogText);
            ask.setTypeface(Typeface.DEFAULT_BOLD);
            ask.setBackground(box(th.night ? Color.argb(90, 212, 175, 55) : Color.argb(70, 212, 175, 55)));
            ask.setPadding(dp(12), dp(10), dp(12), dp(10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(12);
            col.addView(ask, lp);
        }
        LinearLayout row = new LinearLayout(this);
        row.addView(button("Add a login", v -> edit(null, VaultLogic.LOGIN)));
        row.addView(button("Add a card", v -> edit(null, VaultLogic.CARD)));
        row.addView(button("Close", v -> finish()));
        col.addView(row);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list);
        setContentView(sv);
        render();
    }

    @Override protected void onStop() { super.onStop(); if (!isChangingConfigurations()) finish(); }

    private void render() {
        list.removeAllViews();
        List<VaultLogic.Entry> all = VaultStore.load(prefs);
        if (all.isEmpty()) { list.addView(text(VaultStore.has(prefs) ? "The panel couldn't be read on this tablet." : "Nothing saved yet.", 14, th.hint)); return; }
        for (final VaultLogic.Entry e : all) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(12), dp(10), dp(12), dp(10));
            boolean hit = target != null && target.equals(e.kind + ":" + e.name);
            card.setBackground(box(hit ? Color.argb(110, 212, 175, 55) : (th.night ? Color.argb(60, 255, 255, 255) : Color.argb(150, 255, 255, 255))));
            TextView n = text(e.name + "  \u00b7  " + (VaultLogic.CARD.equals(e.kind) ? "card" : "login"), 16, th.dialogText);
            n.setTypeface(Typeface.DEFAULT_BOLD);
            card.addView(n);
            StringBuilder s = new StringBuilder();
            for (String k : VaultLogic.fields(e.kind)) if (!e.get(k).isEmpty()) s.append(k).append(": ").append(VaultLogic.mask(e.kind, k, e.get(k))).append('\n');
            s.append("Bots see: ").append(VaultLogic.placeholder(e)).append("\nIn a connection: ");
            if (VaultLogic.CARD.equals(e.kind)) s.append(VaultLogic.ref(e.kind, e.name, "number")).append(", ").append(VaultLogic.ref(e.kind, e.name, "expiry"));
            else s.append(VaultLogic.ref(e.kind, e.name, "user")).append(", ").append(VaultLogic.ref(e.kind, e.name, "password"));
            card.addView(text(s.toString().trim(), 13, th.dialogText));
            LinearLayout btns = new LinearLayout(this);
            if (VaultLogic.CARD.equals(e.kind)) {
                btns.addView(button("Copy number", v -> copy(e, "number")));
                if (!e.get("expiry").isEmpty()) btns.addView(button("Copy expiry", v -> copy(e, "expiry")));
            } else {
                if (!e.get("user").isEmpty()) btns.addView(button("Copy user", v -> copy(e, "user")));
                btns.addView(button("Copy password", v -> copy(e, "password")));
            }
            btns.addView(button("Edit", v -> edit(e, e.kind)));
            btns.addView(button("Remove", v -> remove(e)));
            card.addView(btns);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(10);
            list.addView(card, lp);
        }
    }

    /** Re-authentication gate for key reads and key deletion. Uses the same persisted lockout as the lock screen. */
    private void askReauth(String title, String why, final Runnable then) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(dp(18), dp(8), dp(18), dp(8));
        b.addView(text(why, 14, th.dialogText));
        final EditText code = field(b, "App lock code", "", true);
        code.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        code.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        final AlertDialog d = new AlertDialog.Builder(this).setTitle(title).setView(b)
                .setNegativeButton("Cancel", null).setPositiveButton("Confirm", null).create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            final String pin = code.getText().toString();
            new Thread(() -> {
                final String whyBad = AppLock.verifyForSensitive(prefs, pin);
                runOnUiThread(() -> {
                    if (whyBad != null) { code.setText(""); Toast.makeText(this, whyBad, Toast.LENGTH_LONG).show(); return; }
                    d.dismiss();
                    then.run();
                });
            }, "vault-reauth").start();
        }));
        d.show();
    }

    /** Copies one value as sensitive clipboard text and clears it after 45 seconds if it is still there. */
    private void copy(final VaultLogic.Entry e, final String field) {
        final String v = e.get(field);
        if (v.isEmpty()) return;
        askReauth("Copy " + field + "?", "Enter your app lock code to copy the " + field + " of " + e.kind + ":" + e.name + ". The clipboard clears in 45 seconds.", () -> doCopy(e, field, v));
    }

    private void doCopy(VaultLogic.Entry e, String field, String v) {
        final Context app = getApplicationContext();
        final ClipboardManager cm = (ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = ClipData.newPlainText(CLIP_LABEL, "number".equals(field) ? VaultLogic.digits(v) : v);
        PersistableBundle extras = new PersistableBundle();
        extras.putBoolean(Build.VERSION.SDK_INT >= 33 ? ClipDescription.EXTRA_IS_SENSITIVE : "android.content.extra.IS_SENSITIVE", true);
        clip.getDescription().setExtras(extras);
        cm.setPrimaryClip(clip);
        H.postDelayed(() -> {
            try {
                ClipDescription d = cm.getPrimaryClipDescription();
                if (d != null && CLIP_LABEL.contentEquals(d.getLabel())) cm.clearPrimaryClip();
            } catch (Exception ignored) {}
        }, VaultLogic.CLIP_CLEAR_MS);
        new ConnRun(app.getFilesDir(), prefs).log("HANDOVER", null, "Copied the " + field + " of " + e.kind + ":" + e.name, "copied by you; clears in 45 s", true);
        Toast.makeText(this, "Copied. Paste it where it belongs. It clears in 45 seconds.", Toast.LENGTH_LONG).show();
    }

    private void edit(final VaultLogic.Entry old, final String kind) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(dp(18), dp(8), dp(18), dp(8));
        final EditText name = field(b, "Short name (for example " + (VaultLogic.CARD.equals(kind) ? "visa" : "netflix") + ")", old == null ? "" : old.name, false);
        final String[] keys = VaultLogic.fields(kind);
        final EditText[] vals = new EditText[keys.length];
        for (int i = 0; i < keys.length; i++) {
            boolean secret = "password".equals(keys[i]) || "number".equals(keys[i]);
            String hint = labelFor(keys[i]) + (old != null && secret ? " (leave empty to keep)" : "");
            vals[i] = field(b, hint, old == null || secret ? "" : old.get(keys[i]), secret);
            if ("number".equals(keys[i])) vals[i].setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        }
        AlertDialog d = new AlertDialog.Builder(this).setTitle(old == null ? (VaultLogic.CARD.equals(kind) ? "Add a card" : "Add a login") : "Edit " + old.name)
                .setView(b).setNegativeButton("Cancel", null).setPositiveButton("Save", null).create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            List<VaultLogic.Entry> all = VaultStore.load(prefs);
            VaultLogic.Entry e = new VaultLogic.Entry();
            e.kind = kind; e.name = VaultLogic.cleanName(name.getText().toString());
            VaultLogic.Entry prev = old == null ? null : VaultLogic.find(all, old.kind, old.name);
            for (int i = 0; i < keys.length; i++) {
                String s = vals[i].getText().toString().trim();
                if (s.isEmpty() && prev != null && ("password".equals(keys[i]) || "number".equals(keys[i]))) s = prev.get(keys[i]);
                if (!s.isEmpty()) e.f.put(keys[i], s);
            }
            e.updated = System.currentTimeMillis();
            if (prev != null) all.remove(prev);
            String why = VaultLogic.validate(e, all);
            if (why != null) { Toast.makeText(this, why, Toast.LENGTH_LONG).show(); return; }
            all.add(e);
            try { VaultStore.save(prefs, all); } catch (Exception ex) { Toast.makeText(this, "Couldn't save it on this tablet.", Toast.LENGTH_LONG).show(); return; }
            new ConnRun(getFilesDir(), prefs).log("HANDOVER", null, (prev == null ? "Saved " : "Changed ") + e.kind + ":" + e.name, "saved in the secure hand-over panel", true);
            d.dismiss();
            render();
        }));
        d.show();
    }

    /** v0.9.0: two-step delete plus app lock re-authentication. Saved music and other entries are untouched. */
    private void remove(final VaultLogic.Entry e) {
        new AlertDialog.Builder(this).setTitle("Remove " + e.kind + ":" + e.name + "?")
                .setMessage("This removes the saved " + e.kind + " from the secure hand-over panel. It cannot be undone.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Continue", (d, w) -> askReauth("Confirm removal", "Enter your app lock code to remove " + e.kind + ":" + e.name + ".", () -> doRemove(e)))
                .show();
    }

    private void doRemove(VaultLogic.Entry e) {
        List<VaultLogic.Entry> all = VaultStore.load(prefs);
        VaultLogic.Entry hit = VaultLogic.find(all, e.kind, e.name);
        if (hit != null) all.remove(hit);
        try { VaultStore.save(prefs, all); } catch (Exception ex) { Toast.makeText(this, "Couldn't save it on this tablet.", Toast.LENGTH_LONG).show(); return; }
        new ConnRun(getFilesDir(), prefs).log("HANDOVER", null, "Removed " + e.kind + ":" + e.name, "removed after confirmation and app lock re-authentication", true);
        render();
    }

    private static String labelFor(String k) {
        switch (k) {
            case "site": return "Site or app (optional)";
            case "user": return "User name or email";
            case "password": return "Password";
            case "holder": return "Name on the card (optional)";
            case "number": return "Card number";
            case "expiry": return "Expiry, like 08/29 (optional)";
            case "zip": return "Billing ZIP (optional)";
            default: return k;
        }
    }

    private EditText field(LinearLayout parent, String hint, String val, boolean secret) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(val);
        e.setSingleLine(true);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setInputType(secret ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        parent.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return e;
    }

    private TextView text(String s, float size, int color) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setLineSpacing(dp(2), 1f);
        t.setPadding(0, dp(6), 0, dp(2));
        return t;
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label); b.setAllCaps(false); b.setTextSize(13);
        b.setTextColor(Color.BLACK);
        b.setBackground(box(Color.rgb(212, 175, 55)));
        b.setContentDescription(label);
        b.setOnClickListener(l);
        b.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        lp.setMargins(0, dp(8), dp(8), 0);
        b.setLayoutParams(lp);
        b.setPadding(dp(12), 0, dp(12), 0);
        return b;
    }

    private GradientDrawable box(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(12));
        return g;
    }
}
