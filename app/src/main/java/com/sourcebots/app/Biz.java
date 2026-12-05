package com.sourcebots.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** Small-business records kept only on this tablet: customers, inventory, orders, invoices, reminders, money. */
final class Biz {
    static final String[] ORDER_STATUSES = {"new", "paid", "shipped", "done"};
    static final SimpleDateFormat WHEN = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
    static final SimpleDateFormat DAY = new SimpleDateFormat("yyyy-MM-dd", Locale.US);

    private final File f;
    JSONArray customers = new JSONArray(), items = new JSONArray(), orders = new JSONArray(), invoices = new JSONArray(),
            reminders = new JSONArray(), money = new JSONArray();
    int nextOrder = 1001;
    String businessName = "";

    Biz(File dir) {
        f = new File(dir, "business.json");
        try {
            if (!f.exists()) return;
            byte[] b = new byte[(int) f.length()];
            try (FileInputStream in = new FileInputStream(f)) { int o = 0, n; while (o < b.length && (n = in.read(b, o, b.length - o)) > 0) o += n; }
            JSONObject o = new JSONObject(new String(b, StandardCharsets.UTF_8));
            customers = o.optJSONArray("customers") != null ? o.optJSONArray("customers") : customers;
            items = o.optJSONArray("items") != null ? o.optJSONArray("items") : items;
            orders = o.optJSONArray("orders") != null ? o.optJSONArray("orders") : orders;
            invoices = o.optJSONArray("invoices") != null ? o.optJSONArray("invoices") : invoices;
            reminders = o.optJSONArray("reminders") != null ? o.optJSONArray("reminders") : reminders;
            money = o.optJSONArray("money") != null ? o.optJSONArray("money") : money;
            nextOrder = o.optInt("nextOrder", 1001);
            businessName = o.optString("businessName", "");
        } catch (Exception ignored) {}
    }

    void save() {
        try {
            JSONObject o = new JSONObject().put("customers", customers).put("items", items).put("orders", orders).put("invoices", invoices)
                    .put("reminders", reminders).put("money", money).put("nextOrder", nextOrder).put("businessName", businessName);
            File tmp = new File(f.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(o.toString().getBytes(StandardCharsets.UTF_8)); out.getFD().sync(); }
            tmp.renameTo(f);
        } catch (Exception ignored) {}
    }

    static List<JSONObject> list(JSONArray a) { List<JSONObject> l = new ArrayList<>(); for (int i = 0; i < a.length(); i++) l.add(a.optJSONObject(i)); return l; }

    static void remove(JSONArray a, JSONObject o) { for (int i = 0; i < a.length(); i++) if (a.opt(i) == o) { a.remove(i); return; } }

    static JSONObject findByName(JSONArray a, String name) {
        if (name == null) return null;
        String n = name.trim().toLowerCase(Locale.US);
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null && o.optString("name").trim().toLowerCase(Locale.US).equals(n)) return o; }
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null && !n.isEmpty() && o.optString("name").toLowerCase(Locale.US).contains(n)) return o; }
        return null;
    }

    JSONObject order(int number) { for (JSONObject o : list(orders)) if (o.optInt("number") == number) return o; return null; }

    static boolean low(JSONObject item) { return item.optDouble("qty", 0) <= item.optDouble("lowAt", 0); }

    static String money(double v) { return String.format(Locale.US, "%.2f", v); }

    static long parseWhen(String s) {
        try { return WHEN.parse(s.trim()).getTime(); } catch (Exception e) {
            try { return DAY.parse(s.trim()).getTime() + 9 * 3600_000L; } catch (Exception e2) { return -1; }
        }
    }

    static String fmt(long t) { return new SimpleDateFormat("EEE d MMM, h:mm a", Locale.US).format(t); }

    /** Totals for the current month: {income, expenses}. */
    double[] monthTotals() {
        Calendar c = Calendar.getInstance();
        String ym = new SimpleDateFormat("yyyy-MM", Locale.US).format(c.getTime());
        double in = 0, out = 0;
        for (JSONObject m : list(money)) if (m.optString("date").startsWith(ym)) {
            if ("income".equals(m.optString("type"))) in += m.optDouble("amount", 0); else out += m.optDouble("amount", 0);
        }
        return new double[]{in, out};
    }

    /** Today's agenda, unpaid orders, low stock and follow-ups due, built only from what is stored here. */
    String summary() {
        Calendar end = Calendar.getInstance();
        end.set(Calendar.HOUR_OF_DAY, 23); end.set(Calendar.MINUTE, 59);
        Calendar start = Calendar.getInstance();
        start.set(Calendar.HOUR_OF_DAY, 0); start.set(Calendar.MINUTE, 0);
        StringBuilder b = new StringBuilder();
        b.append("Today, ").append(new SimpleDateFormat("EEEE d MMMM", Locale.US).format(start.getTime())).append("\n\nAgenda and reminders:\n");
        int n = 0;
        for (JSONObject r : list(reminders)) {
            long w = r.optLong("when");
            if (!r.optBoolean("done") && w >= start.getTimeInMillis() && w <= end.getTimeInMillis()) { b.append("\u2022 ").append(new SimpleDateFormat("h:mm a", Locale.US).format(w)).append("  ").append(r.optString("title")).append('\n'); n++; }
        }
        if (n == 0) b.append("\u2022 Nothing saved for today\n");
        b.append("\nUnpaid orders:\n"); n = 0; double owed = 0;
        for (JSONObject o : list(orders)) if ("new".equals(o.optString("status"))) { b.append("\u2022 #").append(o.optInt("number")).append("  ").append(o.optString("customer")).append("  ").append(money(o.optDouble("total"))).append('\n'); owed += o.optDouble("total"); n++; }
        b.append(n == 0 ? "\u2022 None\n" : "Total unpaid: " + money(owed) + "\n");
        b.append("\nLow stock:\n"); n = 0;
        for (JSONObject i : list(items)) if (low(i)) { b.append("\u2022 ").append(i.optString("name")).append(" (").append(fmtQty(i.optDouble("qty"))).append(" left)\n"); n++; }
        if (n == 0) b.append("\u2022 None\n");
        b.append("\nFollow-ups and payment reminders due:\n"); n = 0;
        for (JSONObject r : list(reminders)) {
            String k = r.optString("kind");
            if (!r.optBoolean("done") && ("followup".equals(k) || "payment".equals(k)) && r.optLong("when") <= end.getTimeInMillis()) { b.append("\u2022 ").append(r.optString("title")).append(" (").append(fmt(r.optLong("when"))).append(")\n"); n++; }
        }
        if (n == 0) b.append("\u2022 None\n");
        double[] t = monthTotals();
        b.append("\nThis month: income ").append(money(t[0])).append(", expenses ").append(money(t[1])).append(", net ").append(money(t[0] - t[1]));
        return b.toString();
    }

    static String fmtQty(double q) { return q == Math.floor(q) ? String.valueOf((long) q) : String.valueOf(q); }

    /** Short snapshot sent to the cloud brain so bots know names; no notes, phones or emails are sent. */
    String snapshot() {
        StringBuilder b = new StringBuilder();
        b.append("Customers: ");
        int n = 0; for (JSONObject c : list(customers)) { if (n++ >= 30) break; b.append(c.optString("name")).append("; "); }
        b.append("\nInventory: ");
        n = 0; for (JSONObject i : list(items)) { if (n++ >= 30) break; b.append(i.optString("name")).append(" qty ").append(fmtQty(i.optDouble("qty"))).append(" price ").append(money(i.optDouble("price"))).append(low(i) ? " LOW" : "").append("; "); }
        b.append("\nOrders: ");
        n = 0; for (JSONObject o : list(orders)) { if (n++ >= 20) break; b.append("#").append(o.optInt("number")).append(" ").append(o.optString("customer")).append(" ").append(money(o.optDouble("total"))).append(" ").append(o.optString("status")).append("; "); }
        return b.toString();
    }
}
