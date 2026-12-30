package com.sourcebots.app;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** v0.7.7: More → Payments (recurring, PIN). Every change that lets money move asks for the payment PIN. */
@SuppressLint("ResourceType")
final class PayUi {
    private final MainActivity a;
    PayUi(MainActivity a) { this.a = a; }

    private static final String[] DAYS = {"Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"};

    void show() {
        a.closeDialogs();
        LinearLayout box = a.dialogBox();
        TextView warn = a.dialogText(PayLogic.DISCLAIMER);
        warn.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(warn);
        box.addView(a.dialogTextSmall("A rule reminds you to pay one merchant (one of your Buy connections) a set amount, weekly or monthly, never over its cap. "
                + "A scheduled rule stops and waits for you: every payment shows the amount, merchant, and source (connection address) and asks for the payment PIN before it runs. "
                + "A verification step the merchant asks for (2FA or a one-time code) also waits for you. You get a notification after every payment. "
                + "Bots can't create, change or run rules."));
        long lockMin = PayRun.lockedMinutes(a);
        if (lockMin > 0) box.addView(a.dialogTextSmall("\u26A0 Payments are locked after 5 wrong PINs. " + lockMin + " min left."));
        a.section(box, "Payment PIN");
        if (!PayRun.hasPin(a)) {
            box.addView(a.dialogTextSmall("Set a payment PIN first: 4 to 8 digits. Use a different code from your app lock. It is stored only as a salted hash."));
            a.addBtn(box, "Set a payment PIN\u2026", v -> setPin(null));
        } else {
            box.addView(a.dialogTextSmall("Set. Stored only as a salted hash (PBKDF2)."));
            a.addBtn(box, "Change the payment PIN\u2026", v -> askPin("Current payment PIN", pin -> setPin(pin)));
        }
        a.section(box, "Rules");
        List<PayLogic.Rule> rules = PayRun.load(a);
        if (rules.isEmpty()) box.addView(a.dialogTextSmall("No payment rules yet."));
        SimpleDateFormat df = new SimpleDateFormat("EEE MMM d, h:mm a", Locale.US);
        for (final PayLogic.Rule r : rules) {
            String st = PayLogic.WAITING.equals(r.status) ? "Waiting for your tap: " + r.waiting
                    : PayLogic.PAUSED.equals(r.status) ? "Paused" : "Next: " + df.format(new Date(r.next));
            TextView t = a.dialogText(PayLogic.describe(r) + "\n" + st);
            box.addView(t);
            if (PayLogic.WAITING.equals(r.status)) {
                ConnSpec waitingMerchant = a.conns.find(r.merchant);
                String srcHost = waitingMerchant == null ? r.host : PayLogic.hostOf(waitingMerchant.url);
                a.addBtn(box, "Pay now\u2026", v -> askPin(PayLogic.freshConfirmationText(r, r.merchant, srcHost), pin -> runNow(r)));
                if (r.waiting.contains("different address") || r.waiting.contains("address changed")) a.addBtn(box, "Review the changed address\u2026", v -> reconfirm(r));
                a.addBtn(box, "Skip this one\u2026", v -> askPin("Skip this payment and go on with the rule?", pin -> { PayRun.setStatus(a, r.id, PayLogic.ACTIVE, null); log("Skipped one payment: " + PayLogic.describe(r)); show(); }));
            } else if (PayLogic.PAUSED.equals(r.status)) {
                a.addBtn(box, "Resume\u2026", v -> askPin("Resume this rule?\n" + PayLogic.describe(r), pin -> { PayRun.setStatus(a, r.id, PayLogic.ACTIVE, null); log("Resumed: " + PayLogic.describe(r)); show(); }));
            } else {
                ConnSpec activeMerchant = a.conns.find(r.merchant);
                String srcHost = activeMerchant == null ? r.host : PayLogic.hostOf(activeMerchant.url);
                a.addBtn(box, "Pay now\u2026", v -> askPin(PayLogic.freshConfirmationText(r, r.merchant, srcHost), pin -> runNow(r)));
                a.addBtn(box, "Pause", v -> { PayRun.setStatus(a, r.id, PayLogic.PAUSED, null); log("Paused: " + PayLogic.describe(r)); show(); });
            }
            a.addBtn(box, "Remove\u2026", v -> askPin("Remove this rule?", pin -> { PayRun.remove(a, r.id); show(); }));
        }
        a.addBtn(box, "New payment rule\u2026", v -> newRule());   // v0.9.0: the rule is saved only after the payment PIN confirms amount, merchant and source
        a.showThemed(a.themedDialog("Payments (recurring, PIN)").setView(a.wrap(box)).setPositiveButton("Close", null));
    }

    private void log(String what) { a.conns.log("PAY", null, what, "by you", true); }

    private List<ConnSpec> merchants() {
        List<ConnSpec> out = new ArrayList<>();
        for (ConnSpec c : a.conns.list) if ("buy".equals(c.kind)) out.add(c);
        return out;
    }

    private void newRule() {
        final List<ConnSpec> ms = merchants();
        if (ms.isEmpty()) { a.notDone("Add a Buy connection for the merchant first (Settings \u2192 Connections). It describes exactly what is sent to pay. Its amount can use {{amount}} or {{num:amount_cents}}."); return; }
        a.closeDialogs();
        LinearLayout box = a.dialogBox();
        a.label(box, "Merchant (one per rule)");
        final RadioGroup mg = new RadioGroup(a);
        for (int i = 0; i < ms.size(); i++) { RadioButton rb = new RadioButton(a); rb.setId(5000 + i); rb.setText(ms.get(i).name); rb.setTextColor(a.th.dialogText); mg.addView(rb); }
        mg.check(5000);
        box.addView(mg);
        final EditText amount = a.field(box, "Amount each time (like 12.50)", "", false);
        amount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        final EditText cap = a.field(box, "Cap per payment (never more than this)", "", false);
        cap.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        a.label(box, "Repeat");
        final RadioGroup eg = new RadioGroup(a);
        RadioButton mo = new RadioButton(a); mo.setId(6001); mo.setText("Monthly"); mo.setTextColor(a.th.dialogText); eg.addView(mo);
        RadioButton wk = new RadioButton(a); wk.setId(6002); wk.setText("Weekly"); wk.setTextColor(a.th.dialogText); eg.addView(wk);
        eg.check(6001);
        final EditText day = a.field(box, "Day: 1 to 28 for monthly, or a weekday like Monday", "1", false);
        final EditText time = a.field(box, "Time (24-hour, like 09:00)", "09:00", false);
        final EditText note = a.field(box, "Note (optional, sent as {{note}})", "", false);
        a.showThemed(a.themedDialog("New payment rule").setView(a.wrap(box)).setNegativeButton("Cancel", null).setPositiveButton("Review", (x, y) -> {
            PayLogic.Rule r = new PayLogic.Rule();
            ConnSpec m = ms.get(Math.max(0, mg.getCheckedRadioButtonId() - 5000));
            r.merchant = m.name;
            r.amountCents = PayLogic.cents(amount.getText().toString());
            r.capCents = PayLogic.cents(cap.getText().toString());
            r.every = eg.getCheckedRadioButtonId() == 6002 ? PayLogic.WEEKLY : PayLogic.MONTHLY;
            String d = day.getText().toString().trim();
            r.day = -1;
            if (PayLogic.WEEKLY.equals(r.every)) { for (int i = 0; i < 7; i++) if (DAYS[i].toLowerCase(Locale.US).startsWith(d.toLowerCase(Locale.US)) && d.length() >= 2) r.day = i + 1; }
            else try { r.day = Integer.parseInt(d); } catch (Exception ignored) {}
            String[] hm = time.getText().toString().trim().split(":");
            try { r.hour = Integer.parseInt(hm[0]); r.minute = hm.length > 1 ? Integer.parseInt(hm[1]) : 0; } catch (Exception e) { r.hour = -1; }
            r.note = note.getText().toString().trim();
            String why = PayLogic.validate(r);
            if (why != null) { a.notDone(why); return; }
            review(r, m);
        }));
    }

    private void review(final PayLogic.Rule r, final ConnSpec m) {
        a.closeDialogs();
        askPin(PayLogic.freshConfirmationText(r, m.name, PayLogic.hostOf(m.url)), pin -> {
            PayRun.confirmNew(a, r, m);
            a.toast("Rule saved");
            show();
        });
    }

    private void reconfirm(final PayLogic.Rule r) {
        final ConnSpec m = a.conns.find(r.merchant);
        if (m == null) { a.notDone("The " + r.merchant + " connection isn't there any more."); return; }
        askPin("Confirm the new connection address for " + r.merchant + ":\nAmount: " + PayLogic.money(r.amountCents)
                        + "\nMerchant: " + r.merchant + "\nSource: " + PayLogic.hostOf(m.url),
                pin -> { PayRun.setStatus(a, r.id, PayLogic.ACTIVE, PayLogic.hostOf(m.url)); log("Accepted a new address for " + r.merchant + " after confirmation"); show(); });
    }

    private void runNow(final PayLogic.Rule r) {
        a.toast("Paying\u2026");
        a.bg.execute(() -> {
            String res = PayRun.run(a.getApplicationContext(), r.id, true);
            a.ui.post(() -> { a.toast(res); show(); });
        });
    }

    interface PinOk { void ok(String pin); }

    /** Always asks for the payment PIN. The confirmation text names amount, merchant, and source. The PIN is never logged or kept. */
    void askPin(String title, final PinOk then) {
        if (!PayRun.hasPin(a)) { a.notDone("Set a payment PIN first."); show(); return; }
        long lockMin = PayRun.lockedMinutes(a);
        if (lockMin > 0) { a.notDone("Payments are locked after 5 wrong PINs. Try again in " + lockMin + " min."); return; }
        LinearLayout box = a.dialogBox();
        final EditText pin = a.field(box, "Payment PIN", "", true);
        pin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pin.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        box.addView(a.dialogTextSmall(title), 0);
        AlertDialog d = a.showThemed(a.themedDialog(title.contains("\n") ? "Confirm payment" : title).setView(box).setNegativeButton("Cancel", null).setPositiveButton("Confirm", (x, y) -> {
            final String p = pin.getText().toString();
            a.bg.execute(() -> {
                String why = PayRun.verify(a.getApplicationContext(), p);
                a.ui.post(() -> { if (why != null) a.notDone(why); else then.ok(p); });
            });
        }));
    }

    private void setPin(final String current) {
        LinearLayout box = a.dialogBox();
        box.addView(a.dialogTextSmall("4 to 8 digits. Not your app lock code. Not one digit repeated or a simple run like 1234."));
        final EditText p1 = a.field(box, "New payment PIN", "", true);
        final EditText p2 = a.field(box, "Type it again", "", true);
        for (EditText e : new EditText[]{p1, p2}) { e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD); e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO); }
        AlertDialog d = a.showThemed(a.themedDialog(current == null ? "Set a payment PIN" : "New payment PIN").setView(box).setNegativeButton("Cancel", null).setPositiveButton("Save", (x, y) -> {
            final String s1 = p1.getText().toString(), s2 = p2.getText().toString();
            if (!s1.equals(s2)) { a.notDone("The two PINs don't match."); return; }
            String why = PayLogic.pinProblem(s1);
            if (why != null) { a.notDone(why); return; }
            a.bg.execute(() -> {
                String err = null;
                try { PayRun.setPin(a.getApplicationContext(), s1); } catch (Exception e) { err = MainActivity.errText(e); }
                final String fe = err;
                a.ui.post(() -> { if (fe != null) a.notDone(fe); else { log(current == null ? "Payment PIN set" : "Payment PIN changed"); a.toast("Saved"); show(); } });
            });
        }));
    }
}
