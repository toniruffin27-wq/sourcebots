package com.sourcebots.app;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Where a bot's thinking happens: an OpenRouter-compatible endpoint with her own key, or the Sevz core on this tablet. */
final class Brain {
    private Brain() {}

    static final String DEFAULT_BASE = "https://openrouter.ai/api/v1";
    static final String DEFAULT_MODEL = "openrouter/auto";

    /** Every bot gets this in front of its own instructions. */
    static final String RULES =
            "You are a bot inside the SourceBots app, working for the owner of this tablet. "
            + "You can email, post, buy, delete and call her Connections by writing ACTION lines. The app runs Email, Post and Do when she asks; Buy and Delete wait for one confirm from her. "
            + "Never claim you already sent, posted, bought or deleted something until the app says it is done. If a connection is missing, still write the ACTION line so she can set one up. "
            + "Never ask for, accept or repeat passwords, PINs, card numbers or one-time codes. "
            + "If you don't know something, say so plainly; never make up facts, numbers or account details. "
            + "When you suggest to-dos, put each one on its own line starting with 'TASK: '.";

    /** Business toolkit lines. Each becomes a card in the app; nothing happens until the owner taps it and confirms. */
    static final String ACTIONS =
            "\n\nYou can propose actions for the owner to confirm, one per line, exactly in these forms (fields separated by ' | ', dates as YYYY-MM-DD HH:MM):\n"
            + "ACTION: SCHEDULE | title | start | minutes | place\n"
            + "ACTION: MESSAGE | sms or email or whatsapp | customer name, phone or email | message text\n"
            + "ACTION: CUSTOMER | name | phone | email | notes\n"
            + "ACTION: ITEM_ADD | item | quantity | price | low-stock level\n"
            + "ACTION: ITEM_UPDATE | item | quantity | price\n"
            + "ACTION: ITEM_REMOVE | item\n"
            + "ACTION: ORDER | customer | items (separate with ;) | total | new or paid or shipped or done\n"
            + "ACTION: ORDER_STATUS | order number | new or paid or shipped or done\n"
            + "ACTION: INVOICE | order number\n"
            + "ACTION: REMIND | payment or followup | customer | when | sms or email or whatsapp | message text\n"
            + "ACTION: EXPENSE | expense or income | amount | note | YYYY-MM-DD\n"
            + "ACTION: SUMMARY\n"
            + "ACTION: EMAIL | to | subject | text   (or EMAIL | connection name | to=…; subject=…; text=…)\n"
            + "ACTION: POST | text   (or POST | connection name | text or k=v)\n"
            + "ACTION: BUY | item | store | price | url   (or BUY | connection name | k=v)\n"
            + "ACTION: DELETE | target   (a bot, chat, task, customer, item, order, reminder, money entry, or 'file')\n"
            + "ACTION: DO | connection name | k=v\n"
            + "Only use names and numbers the owner gave you or that appear in the records below. Never invent customers, prices, orders or connection names.";

    static String mode(SharedPreferences p) { return p.getString("brain", "none"); }

    static String label(SharedPreferences p) {
        String m = mode(p);
        if ("cloud".equals(m)) return KeyBox.has(p) ? "Cloud brain" : "Cloud: no key";
        if ("sevz".equals(m)) return "Sevz core";
        return "No brain";
    }

    static String system(Store.Bot b, String records, String connections) {
        return RULES + ACTIONS + "\n\nToday is " + new java.text.SimpleDateFormat("EEEE yyyy-MM-dd HH:mm", java.util.Locale.US).format(new java.util.Date()) + "."
                + (records == null ? "" : "\n\nThe owner's business records (names only):\n" + records) + (connections == null || connections.isEmpty() ? "" : "\n\n" + connections) + "\n\nYour name is " + b.name + "." + (b.tagline.isEmpty() ? "" : " Your job: " + b.tagline + ".")
                + (b.instructions.isEmpty() ? "" : "\n\nThe owner's instructions for you:\n" + b.instructions);
    }

    static String ask(SharedPreferences p, Store.Bot bot, List<Store.Msg> history, String records, String connections) throws Exception {
        String m = mode(p);
        if ("cloud".equals(m)) return cloud(p, bot, history, records, connections);
        if ("sevz".equals(m)) return sevz(bot, history);
        throw new Exception("No brain is chosen yet. Open Settings (the gear) and pick a brain.");
    }

    private static String cloud(SharedPreferences p, Store.Bot bot, List<Store.Msg> history, String records, String connections) throws Exception {
        String key = KeyBox.get(p);
        if (key == null || key.isEmpty()) throw new Exception("No key saved yet. Open Settings and type your own key for the cloud brain.");
        String base = p.getString("baseUrl", DEFAULT_BASE).trim().replaceAll("/+$", "");
        if (!base.startsWith("https://")) throw new Exception("The brain address must start with https://");
        String model = p.getString("model", DEFAULT_MODEL).trim();
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role", "system").put("content", system(bot, records, connections)));
        int from = Math.max(0, history.size() - 24);
        for (int i = from; i < history.size(); i++) {
            Store.Msg x = history.get(i);
            if ("user".equals(x.role) || "assistant".equals(x.role)) msgs.put(new JSONObject().put("role", x.role).put("content", x.text));
        }
        JSONObject body = new JSONObject().put("model", model).put("messages", msgs);
        HttpURLConnection c = (HttpURLConnection) new URL(base + "/chat/completions").openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(120000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Authorization", "Bearer " + key);
        c.setRequestProperty("X-Title", "SourceBots");
        try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        int code = c.getResponseCode();
        String text = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
        c.disconnect();
        if (code == 401 || code == 403) throw new Exception("The brain refused the key (HTTP " + code + "). Check the key in Settings.");
        if (code == 429) throw new Exception("The brain says too many requests or no credit left (HTTP 429).");
        if (code >= 400) throw new Exception("The brain answered with an error (HTTP " + code + "): " + snip(text));
        JSONObject r = new JSONObject(text);
        JSONArray ch = r.optJSONArray("choices");
        if (ch == null || ch.length() == 0) throw new Exception("The brain sent back no answer.");
        String out = ch.getJSONObject(0).optJSONObject("message") == null ? "" : ch.getJSONObject(0).getJSONObject("message").optString("content", "");
        if (out.trim().isEmpty()) throw new Exception("The brain sent back an empty answer.");
        return out.trim();
    }

    private static String sevz(Store.Bot bot, List<Store.Msg> history) throws Exception {
        String last = history.isEmpty() ? "" : history.get(history.size() - 1).text;
        String prompt = "[SourceBots] Answer as the bot \"" + bot.name + "\". You may propose ACTION lines (EMAIL, POST, BUY, DELETE, DO and the business ones). Do not claim an action is already done."
                + (bot.instructions.isEmpty() ? "" : " Its instructions: " + snip(bot.instructions)) + "\n" + last;
        try { return SevzCore.ask(prompt); }
        catch (SevzCore.CoreError e) { throw new Exception(e.getMessage()); }
    }

    private static String snip(String s) { s = s == null ? "" : s.replaceAll("\\s+", " ").trim(); return s.length() > 600 ? s.substring(0, 600) + "…" : s; }

    private static String read(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        in.close();
        return new String(b.toByteArray(), StandardCharsets.UTF_8);
    }
}
