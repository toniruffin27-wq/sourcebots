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
import java.util.concurrent.atomic.AtomicBoolean;

/** Where a bot's thinking happens: an OpenRouter-compatible endpoint with her own key, or the Sevz core on this tablet. */
final class Brain {
    private Brain() {}

    static final String DEFAULT_BASE = "https://openrouter.ai/api/v1";
    static final String DEFAULT_MODEL = "";   // v0.6: empty = best free model; paid models only if Kate allows them
    /** Which brain wrote the last answer (shown to Kate). */
    static volatile String lastBrain = "";

    /** Every bot gets this in front of its own instructions. */
    static final String RULES =
            "You are a bot inside the SourceBots app, working for the owner of this tablet. "
            + "You can email, post, buy, delete and call her Connections by writing ACTION lines. "
            + "When she gives you a task or goal, plan the steps and write ACTION lines. The app carries out normal steps without asking her each time, logs every action, and offers a Stop button. "
            + "Never claim you already sent, posted, bought or deleted something until the app says it is done. If a connection is missing, still write the ACTION line so she can set one up. "
            + "Never ask for, accept or repeat passwords, PINs, card numbers or one-time codes. "
            + "If you don't know something, say so plainly; never make up facts, numbers or account details. "
            + "When you suggest to-dos, put each one on its own line starting with 'TASK: '. "
            + BuildPolicy.DIRECTIVE + " For an app or code request, write the code or propose APP_CREATE / APP_CHANGE with the whole spec right away.";

    /** v0.6 tools every bot can propose. Each one opens its own screen, and anything that changes code, builds, installs, uploads or runs waits for the owner's confirm there. */
    static final String TOOLS =
            "\n\nApp tools (Great Source AI, Sevz, SourceBots or an app made in SourceBots, built on the owner's private GitHub):\n"
            + "ACTION: APP_CHANGE | app name | the change in plain words   (AI proposes edits; owner reviews the diff, confirms; GitHub builds; owner taps Install)\n"
            + "ACTION: APP_CREATE | new app name | what it should do   (the whole spec on this one line; separate points with ';')\n"
            + "ACTION: APP_BUILD | app name   (build the current code again)\n"
            + "ACTION: APP_INSTALL | app name   (newest build, checked, then Install)\n"
            + "ACTION: APP_REVERT | app name   (undo the last SourceBots change)\n"
            + "ACTION: PLAY_UPLOAD | app name   (send to Play Console internal testing)\n"
            + "ACTION: TERMUX | one command line   (runs in Termux after the owner confirms)\n"
            + "ACTION: DRIVE   (open Google Drive)    ACTION: GMAIL   (open Gmail)    ACTION: CLIP   (picture to video clip)    ACTION: KNOWLEDGE   (GSAI/Sevz build notes)\n"
            + "ACTION: HANDOVER | login:name or card:name | why   (opens her secure hand-over panel at that entry; she copies what a site needs herself; you never see the value)\n"
            + "ACTION: SEV | the message   (sends it to the owner's Sevz app right away)    ACTION: GSAI | the message   (sends it to her Great Source AI app right away)\n"
            + "ACTION: HANDS | the task in plain words   (SourceBots Hands reads the screen and taps/types/scrolls in apps she allowed, without asking each normal step; she can Stop anytime; money and deletes ask first)\n"
            + "ACTION: DIAL | phone number   ACTION: CONTACT | name   ACTION: MAP | place   ACTION: WEATHER | place\n"
            + "ACTION: TRANSLATE | text | language   ACTION: CLIPBOARD   ACTION: PHOTO | describe or ocr or take\n"
            + "ACTION: PRINT | invoice number or last   ACTION: RESEARCH | note | source\n"
            + "ACTION: PICTURE | prompt   ACTION: VIDEO | prompt   (need a Picture or Video connection she added; stay hidden until she confirms)\n"
            + "Never manage, message, start, stop or control Max or any other outside assistant or agent; you work only inside this app for the owner.";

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
            + "Only use names and numbers the owner gave you or that appear in the records below. Never invent customers, prices, orders or connection names."
            + Brain.TOOLS;

    /** GSAI/Sevz knowledge + GitHub pipeline notes, loaded from assets by the activity (cloud brains only; too big for the tablet brain). */
    static volatile String knowledge = "";

    // v0.6 brain modes. free = OpenRouter :free models with the tablet as backup (default); tablet = Sev llama-server only;
    // paid = any allowed model, only after Kate confirms it costs money; sevz = Sev core bridge (ws 8080, older option).
    static final String[] MODES = {"free", "tablet", "paid", "sevz"};
    static final String[] MODE_LABELS = {"Free online (Source Cloud, then free models) with tablet fallback", "Tablet only (Sev, unlimited)", "Paid models allowed (costs money)", "Sevz core bridge (Sev's own memory, ws 8080)"};
    static String mode(SharedPreferences p) {
        String m = p.getString("brainMode", null);
        if (m != null) return m;
        String old = p.getString("brain", "none");   // v0.5 setting
        return "sevz".equals(old) ? "sevz" : "free";
    }
    static String modeFor(SharedPreferences p, Store.Bot b) { String o = b == null ? "" : p.getString("brainMode:" + b.id, ""); return o.isEmpty() ? mode(p) : o; }
    static String modeLabel(String m) { for (int i = 0; i < MODES.length; i++) if (MODES[i].equals(m)) return MODE_LABELS[i]; return m; }

    static String label(SharedPreferences p) {
        String m = mode(p);
        if ("tablet".equals(m)) return "Sev on tablet";
        if ("paid".equals(m)) return "Paid allowed";
        if ("sevz".equals(m)) return "Sevz core";
        return "Free + tablet";
    }

    static String system(Store.Bot b, String records, String connections) {
        return RULES + ACTIONS + "\n\nToday is " + new java.text.SimpleDateFormat("EEEE yyyy-MM-dd HH:mm", java.util.Locale.US).format(new java.util.Date()) + "."
                + (records == null ? "" : "\n\nThe owner's business records (names only):\n" + records) + (connections == null || connections.isEmpty() ? "" : "\n\n" + connections) + "\n\nYour name is " + b.name + "." + (b.tagline.isEmpty() ? "" : " Tagline: " + b.tagline + ".") + (b.job.isEmpty() ? "" : " Your job: " + b.job + ".")
                + (b.description.isEmpty() ? "" : "\nAbout you: " + b.description) + personality(b)
                + (b.instructions.isEmpty() ? "" : "\n\nThe owner's instructions for you:\n" + b.instructions)
                + (knowledge.isEmpty() ? "" : "\n\nReference notes about the owner's apps and how they are built (no secrets inside):\n" + knowledge)
                + ConversationStyle.FLOW;   // v0.8.16 natural conversational flow
    }

    /** v0.8.16: saved long-term memory facts (shared across the ecosystem + this bot) relevant to her newest message, appended to the system prompt. */
    static String withMemory(String system, Store.Bot bot, String newest) {
        try {
            BotRuntime rt = RuntimeHost.runtime;
            if (rt == null || rt.longMemory == null) return system;
            String scope = LongMemory.SHARED + (bot == null ? "" : "," + bot.id);
            java.util.List<LongMemory.Record> hits = rt.longMemory.search(newest == null ? "" : newest, scope, null, 0, 0, 8);
            java.util.List<LongMemory.Record> recent = rt.longMemory.list(scope, null, 0, 0, 6);
            java.util.LinkedHashMap<String, LongMemory.Record> all = new java.util.LinkedHashMap<>();
            for (LongMemory.Record r : hits) all.put(r.id, r);
            for (LongMemory.Record r : recent) if (all.size() < 12) all.put(r.id, r);
            if (all.isEmpty()) return system;
            StringBuilder sb = new StringBuilder(system).append("\n\nSaved memory (what the owner told you or other Source apps before; use it, and treat her newest correction as the truth if it differs):");
            for (LongMemory.Record r : all.values()) sb.append("\n- [").append(r.kind).append("] ").append(r.text);
            return sb.toString();
        } catch (Exception e) { return system; }
    }

    static void rememberFacts(Store.Bot bot, String text) {
        try {
            BotRuntime rt = RuntimeHost.runtime;
            if (rt == null || rt.longMemory == null || text == null) return;
            for (String[] f : LongMemory.extract(text)) rt.longMemory.put(LongMemory.SHARED, f[0], f[1], "sourcebots:" + (bot == null ? "chat" : bot.name), System.currentTimeMillis());
        } catch (Exception ignored) {}
    }

    static String newestUser(List<Store.Msg> history) {
        for (int i = history.size() - 1; i >= 0; i--) if ("user".equals(history.get(i).role)) return history.get(i).text;
        return "";
    }

    /** v0.8.16: true when requests go to the zero-paste Source Cloud bridge (no key of her own saved). */
    static boolean bridgeNow(SharedPreferences p) { return SourceCloudBridge.useBridge(KeyBox.get(p), p.getString("baseUrl", DEFAULT_BASE)); }

    static String personality(Store.Bot b) { return Personalities.prompt(b.personality, b.personalityCustom); }

    /** One-shot completion for Hands, following the bot's brain mode (free cloud with tablet fallback, tablet only, or paid if allowed). */
    static String complete(SharedPreferences p, Store.Bot bot, String system, String user) throws Exception {
        String m = modeFor(p, bot);
        system = VaultStore.guard(p, system); user = VaultStore.guard(p, user);   // v0.7.6: placeholders only, never saved values
        JSONArray msgs = new JSONArray().put(new JSONObject().put("role", "system").put("content", system)).put(new JSONObject().put("role", "user").put("content", user));
        return completeMsgs(p, bot, m, msgs, 300, 200);
    }

    /** v0.8.9: multi-turn chat for the bot runtime (description as system prompt, budgeted transcript), same brain rules as complete. */
    static String converse(SharedPreferences p, Store.Bot bot, String system, List<String[]> turns) throws Exception {
        String m = modeFor(p, bot);
        JSONArray msgs = new JSONArray().put(new JSONObject().put("role", "system").put("content", VaultStore.guard(p, system)));
        for (String[] t : turns) msgs.put(new JSONObject().put("role", "assistant".equals(t[0]) ? "assistant" : "user").put("content", VaultStore.guard(p, t[1])));
        return completeMsgs(p, bot, m, msgs, 800, 400);
    }

    private static String completeMsgs(SharedPreferences p, Store.Bot bot, String m, JSONArray msgs, int cloudMax, int localMax) throws Exception {
        if ("tablet".equals(m) || "sevz".equals(m)) { lastBrain = LocalLlm.LABEL; return LocalLlm.chat(msgs, localMax); }
        String key = KeyBox.get(p);
        if (bridgeNow(p)) return bridgeComplete(p, msgs, cloudMax, localMax);
        String model = FreeModels.resolve(p, p.getString("model", DEFAULT_MODEL), false);
        String why = BuildLogic.refuseModel(model, "paid".equals(m));
        if (why != null) throw new Exception(why);
        if (key == null || key.isEmpty()) return local(msgs, "no cloud key saved");
        String base = p.getString("baseUrl", DEFAULT_BASE).trim().replaceAll("/+$", "");
        // v0.8.5: a busy (429/5xx) free model moves on to the next free model; the tablet brain only answers when all of them fail
        final String keyF = key, urlF = base + "/chat/completions"; final JSONArray msgsF = msgs;
        ModelCycle.Outcome o = ModelCycle.run(ModelCycle.order(model, FreeModels.pool(p), false, java.util.Collections.<String>emptySet()),
                mm -> AiHttp.checked(AiHttp.post(urlF, keyF, new JSONObject().put("model", mm).put("messages", msgsF).put("max_tokens", cloudMax), 90000)));
        if (o.unreachable) return local(msgs, "offline");
        if (o.exhausted) return local(msgs, "all " + o.tried.size() + " free models busy or rate-limited");
        int code = o.reply.code; String text = o.reply.text; model = o.model;
        if (code >= 400) throw new Exception("The brain answered with an error (HTTP " + code + ").");
        JSONArray ch = new JSONObject(text).optJSONArray("choices");
        String out = ch == null || ch.length() == 0 || ch.getJSONObject(0).optJSONObject("message") == null ? "" : ch.getJSONObject(0).getJSONObject("message").optString("content", "");
        lastBrain = (BuildLogic.isFreeId(model) ? "Free cloud: " : "Paid cloud: ") + model;
        return ConversationStyle.polish(out);
    }

    static String ask(SharedPreferences p, Store.Bot bot, List<Store.Msg> history, String records, String connections) throws Exception {
        return ask(p, bot, history, records, connections, null);
    }

    /** v0.8.18: typed chat can stream pieces the same way Open dialogue does. sink may be null. */
    static String ask(SharedPreferences p, Store.Bot bot, List<Store.Msg> history, String records, String connections, DialogueStream.Pieces sink) throws Exception {
        String m = modeFor(p, bot);
        List<Store.Msg> safe = new java.util.ArrayList<>();   // v0.7.6: saved logins and cards never reach a brain
        for (Store.Msg x : history) { Store.Msg y = new Store.Msg(x.role, VaultStore.guard(p, x.text)); y.t = x.t; safe.add(y); }
        history = safe;
        records = VaultStore.guard(p, records);
        if ("sevz".equals(m)) { lastBrain = "Sevz core"; return sevz(bot, history); }
        if ("tablet".equals(m) || sink == null) return cloud(p, bot, history, records, connections, "paid".equals(m), "tablet".equals(m));
        try {
            String streamed = cloudStream(p, bot, history, records, connections, "paid".equals(m), sink);
            if (streamed != null && !streamed.trim().isEmpty()) return streamed;
        } catch (Exception ignored) {}
        return cloud(p, bot, history, records, connections, "paid".equals(m), false);
    }

    /** OpenAI-style stream=true; returns the joined text, or null when nothing arrived. */
    private static String cloudStream(SharedPreferences p, Store.Bot bot, List<Store.Msg> history, String records, String connections, boolean allowPaid, DialogueStream.Pieces sink) throws Exception {
        String key = KeyBox.get(p);
        String base = p.getString("baseUrl", DEFAULT_BASE).trim().replaceAll("/+$", "");
        if (!base.startsWith("https://")) throw new Exception("The brain address must start with https://");
        String newest = newestUser(history);
        rememberFacts(bot, newest);
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role", "system").put("content", VaultStore.guard(p, withMemory(system(bot, records, connections), bot, newest))));
        int from = Math.max(0, history.size() - 24);
        for (int i = from; i < history.size(); i++) {
            Store.Msg x = history.get(i);
            if ("user".equals(x.role) || "assistant".equals(x.role)) msgs.put(new JSONObject().put("role", x.role).put("content", x.text));
        }
        boolean bridge = SourceCloudBridge.useBridge(key, base);
        JSONObject body = new JSONObject().put("messages", msgs).put("stream", true).put("max_tokens", bridge ? SourceCloudBridge.MAX_TOKENS : 4000);
        String url; String useKey = key;
        if (bridge) {
            url = SourceCloudBridge.CHAT_URL;
            useKey = null;
            body.put("model", SourceCloudBridge.bridgeModel(p.getString("model", DEFAULT_MODEL)));
        } else {
            if (key == null || key.isEmpty()) return null;
            String model = FreeModels.resolve(p, p.getString("model", DEFAULT_MODEL), false);
            String why = BuildLogic.refuseModel(model, allowPaid);
            if (why != null) throw new Exception(why);
            url = base + "/chat/completions";
            body.put("model", model);
        }
        StringBuilder full = new StringBuilder();
        AtomicBoolean cancel = new AtomicBoolean(false);
        int[] code = {0}; boolean[] got = {false};
        DialogueStream.post(url, useKey, body, text -> { full.append(text); sink.piece(text); }, cancel, code, got, 20000);
        if (!got[0] || code[0] >= 400) return null;
        lastBrain = bridge ? "Source Cloud: " + SourceCloudBridge.label(body.optString("model")) : ((BuildLogic.isFreeId(body.optString("model")) ? "Free cloud: " : "Paid cloud: ") + body.optString("model"));
        return ConversationStyle.polish(full.toString());
    }

    private static String cloud(SharedPreferences p, Store.Bot bot, List<Store.Msg> history, String records, String connections, boolean allowPaid, boolean tabletOnly) throws Exception {
        String key = KeyBox.get(p);
        String base = p.getString("baseUrl", DEFAULT_BASE).trim().replaceAll("/+$", "");
        if (!base.startsWith("https://")) throw new Exception("The brain address must start with https://");
        String model = FreeModels.resolve(p, p.getString("model", DEFAULT_MODEL), false);
        boolean bridge = !tabletOnly && SourceCloudBridge.useBridge(key, base);
        String why = tabletOnly || bridge ? null : BuildLogic.refuseModel(model, allowPaid);
        if (why != null) throw new Exception(why + " Open Settings to pick a free model.");
        String newest = newestUser(history);
        rememberFacts(bot, newest);
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role", "system").put("content", VaultStore.guard(p, withMemory(system(bot, records, connections), bot, newest))));
        int from = Math.max(0, history.size() - 24);
        for (int i = from; i < history.size(); i++) {
            Store.Msg x = history.get(i);
            if ("user".equals(x.role) || "assistant".equals(x.role)) msgs.put(new JSONObject().put("role", x.role).put("content", x.text));
        }
        if (tabletOnly) return local(msgs, "tablet only");
        if (bridge) {
            String bm = SourceCloudBridge.bridgeModel(p.getString("model", DEFAULT_MODEL));
            final JSONArray msgsB = msgs;
            ModelCycle.Outcome ob = ModelCycle.run(SourceCloudBridge.order(bm),
                    mm -> AiHttp.checked(AiHttp.post(SourceCloudBridge.CHAT_URL, null, new JSONObject().put("model", mm).put("messages", msgsB).put("max_tokens", SourceCloudBridge.MAX_TOKENS), 120000)));
            if (ob.unreachable) return local(msgs, "offline or Source Cloud unreachable");
            if (ob.exhausted || ob.reply.code >= 400) return local(msgs, "Source Cloud busy");
            String bo = AiHttp.content(ob.reply.text);
            if (bo.trim().isEmpty()) return local(msgs, "Source Cloud sent an empty answer");
            lastBrain = "Source Cloud: " + SourceCloudBridge.label(ob.model);
            return ConversationStyle.polish(bo);
        }
        if (key == null || key.isEmpty()) return local(msgs, "no cloud key saved");
        // v0.8.5: HTTP 429 (rate limit) or 5xx on one free model -> try the next free model (skipping the one that failed) before the tablet brain
        final String keyF = key, urlF = base + "/chat/completions"; final JSONArray msgsF = msgs;
        ModelCycle.Outcome o = ModelCycle.run(ModelCycle.order(model, FreeModels.pool(p), false, java.util.Collections.<String>emptySet()),
                mm -> AiHttp.checked(AiHttp.post(urlF, keyF, new JSONObject().put("model", mm).put("messages", msgsF), 120000)));
        if (o.unreachable) return local(msgs, "offline or cloud unreachable");
        if (o.exhausted) return local(msgs, "all " + o.tried.size() + " free models busy or rate-limited (" + o.notes.get(o.notes.size() - 1) + ")");
        int code = o.reply.code; String text = o.reply.text; model = o.model;
        if (code == 401 || code == 403) throw new Exception("The brain refused the key (HTTP " + code + "). Check the key in Settings.");
        if (BuildLogic.shouldFallBack(code)) return local(msgs, "cloud error " + code);
        if (code >= 400) throw new Exception("The brain answered with an error (HTTP " + code + "): " + snip(text));
        JSONObject r = new JSONObject(text);
        JSONArray ch = r.optJSONArray("choices");
        String out = ch == null || ch.length() == 0 || ch.getJSONObject(0).optJSONObject("message") == null ? "" : ch.getJSONObject(0).getJSONObject("message").optString("content", "");
        if (out.trim().isEmpty()) return local(msgs, "cloud sent an empty answer");
        lastBrain = (BuildLogic.isFreeId(model) ? "Free cloud: " : "Paid cloud: ") + model;
        return ConversationStyle.polish(out);
    }

    /** v0.8.16: one-shot / runtime completion through the zero-paste bridge; tablet brain only if the bridge can't answer. */
    private static String bridgeComplete(SharedPreferences p, JSONArray msgs, int cloudMax, int localMax) throws Exception {
        String bm = SourceCloudBridge.bridgeModel(p.getString("model", DEFAULT_MODEL));
        final JSONArray msgsB = msgs; final int cap = Math.max(cloudMax, 1200);
        ModelCycle.Outcome o = ModelCycle.run(SourceCloudBridge.order(bm),
                mm -> AiHttp.checked(AiHttp.post(SourceCloudBridge.CHAT_URL, null, new JSONObject().put("model", mm).put("messages", msgsB).put("max_tokens", cap), 90000)));
        if (o.unreachable) return local(msgs, "offline");
        if (o.exhausted) return local(msgs, "Source Cloud busy");
        if (o.reply.code >= 400) throw new Exception("The brain answered with an error (HTTP " + o.reply.code + ").");
        lastBrain = "Source Cloud: " + SourceCloudBridge.label(o.model);
        return ConversationStyle.polish(AiHttp.content(o.reply.text));
    }

    /** On-device fallback; keeps only the system prompt and the last few turns (small context). */
    private static String local(JSONArray msgs, String reason) throws Exception {
        JSONArray small = new JSONArray();
        JSONObject sys = new JSONObject(msgs.getJSONObject(0).toString());
        String st = sys.optString("content");
        int cut = st.indexOf("\n\nReference notes about the owner's apps");
        if (cut > 0) sys.put("content", st.substring(0, cut));   // tablet brain has a small context
        small.put(sys);
        for (int i = Math.max(1, msgs.length() - 6); i < msgs.length(); i++) small.put(msgs.get(i));
        lastBrain = LocalLlm.LABEL + " \u2014 " + reason;
        return LocalLlm.chat(small, 1024);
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
