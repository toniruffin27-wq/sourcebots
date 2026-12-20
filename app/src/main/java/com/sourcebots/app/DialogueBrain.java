package com.sourcebots.app;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * v0.7.2 open dialogue brain: streams the reply so the call can start speaking after the first sentence.
 * Follows the bot's brain mode: free online models (paid only if she allowed them) with Sev on the tablet as fallback,
 * tablet only, or the Sevz core (not streamed; spoken sentence by sentence once it arrives). Never runs actions.
 */
final class DialogueBrain {
    private DialogueBrain() {}

    interface Sink { void piece(String text); }

    /** Streams one reply into the sink. Returns which brain answered. Throws with a plain message when no brain could. */
    static String stream(SharedPreferences p, Store.Bot bot, String system, List<String[]> turns, Sink sink, AtomicBoolean cancel) throws Exception {
        String mode = Brain.modeFor(p, bot);
        String newestTurn = "";
        for (int i = turns.size() - 1; i >= 0; i--) if (!"assistant".equals(turns.get(i)[0])) { newestTurn = turns.get(i)[1]; break; }
        Brain.rememberFacts(bot, newestTurn);
        system = Brain.withMemory(system, bot, newestTurn);   // v0.8.16 saved memory facts
        system = VaultStore.guard(p, system);   // v0.7.6: saved logins and cards never reach a brain
        List<String[]> safe = new java.util.ArrayList<>();
        for (String[] t : turns) safe.add(new String[]{t[0], VaultStore.guard(p, t[1])});
        turns = safe;
        if ("sevz".equals(mode)) {
            String last = turns.isEmpty() ? "" : turns.get(turns.size() - 1)[1];
            String out;
            try { out = SevzCore.ask("[SourceBots call] Answer as the bot \"" + bot.name + "\" in one to three short spoken sentences, no ACTION lines.\n" + last); }
            catch (SevzCore.CoreError e) { throw new Exception(e.getMessage()); }
            if (!cancel.get()) sink.piece(out);
            return "Sevz core";
        }
        if ("tablet".equals(mode)) return sev(system, turns, sink, cancel, "tablet only");
        String key = KeyBox.get(p);
        if (SourceCloudBridge.useBridge(key, p.getString("baseUrl", Brain.DEFAULT_BASE))) {   // v0.8.16 zero-paste Source Cloud bridge
            String bm = SourceCloudBridge.bridgeModel(p.getString("model", Brain.DEFAULT_MODEL));
            JSONArray bmsgs = messages(system, DialogueLogic.fit(turns, 12000, DialogueLogic.MAX_TURNS));
            int last = 0;
            for (String mm : SourceCloudBridge.order(bm)) {
                JSONObject body = new JSONObject().put("model", mm).put("messages", bmsgs).put("stream", true).put("max_tokens", SourceCloudBridge.MAX_TOKENS);
                int[] code = {0}; boolean[] gotAny = {false};
                try { streamFrom(SourceCloudBridge.CHAT_URL, null, body, sink, cancel, code, gotAny, 20000); }
                catch (java.io.IOException e) {
                    if (gotAny[0] || cancel.get()) return "Source Cloud: " + SourceCloudBridge.label(mm);
                    return sev(system, turns, sink, cancel, "offline or Source Cloud unreachable");
                }
                if (gotAny[0] || cancel.get()) return "Source Cloud: " + SourceCloudBridge.label(mm);
                last = code[0];
            }
            return sev(system, turns, sink, cancel, last == 429 ? "Source Cloud rate-limited" : "Source Cloud error " + last);
        }
        if (key == null || key.isEmpty()) return sev(system, turns, sink, cancel, "no cloud key saved");
        String base = p.getString("baseUrl", Brain.DEFAULT_BASE).trim().replaceAll("/+$", "");
        if (!base.startsWith("https://")) throw new Exception("the brain address must start with https.");
        String model = FreeModels.resolve(p, p.getString("model", Brain.DEFAULT_MODEL), false);
        String why = BuildLogic.refuseModel(model, "paid".equals(mode));
        if (why != null) throw new Exception(why);
        JSONArray msgs = messages(system, DialogueLogic.fit(turns, 12000, DialogueLogic.MAX_TURNS));
        JSONObject body = new JSONObject().put("model", model).put("messages", msgs).put("stream", true).put("max_tokens", DialogueLogic.CLOUD_MAX_TOKENS);
        int[] code = {0};
        boolean[] gotAny = {false};
        try {
            streamFrom(base + "/chat/completions", key, body, sink, cancel, code, gotAny, 20000);
        } catch (java.io.IOException e) {
            if (gotAny[0] || cancel.get()) return label(model);   // cut off mid-reply: keep what was spoken
            return sev(system, turns, sink, cancel, "offline or cloud unreachable");
        }
        if (code[0] == 401 || code[0] == 403) throw new Exception("the online brain refused the key. Check it in Settings.");
        if (code[0] >= 400 && !gotAny[0]) return sev(system, turns, sink, cancel, code[0] == 429 ? "free model rate-limited" : "cloud error " + code[0]);
        if (!gotAny[0] && !cancel.get()) return sev(system, turns, sink, cancel, "cloud sent an empty answer");
        return label(model);
    }

    private static String label(String model) { return (BuildLogic.isFreeId(model) ? "Free cloud: " : "Paid cloud: ") + model; }

    /** Sev on the tablet (llama-server, 2048-token context): short system prompt, newest turns only, short replies. */
    private static String sev(String system, List<String[]> turns, Sink sink, AtomicBoolean cancel, String reason) throws Exception {
        JSONArray msgs = messages(DialogueLogic.cap(system, 1500), DialogueLogic.fit(turns, DialogueLogic.SEV_HISTORY_CHARS, 8));
        JSONObject body = new JSONObject().put("model", "local").put("messages", msgs).put("stream", true).put("temperature", 0.5).put("max_tokens", DialogueLogic.SEV_MAX_TOKENS);
        int[] code = {0};
        boolean[] gotAny = {false};
        try { streamFrom(LocalLlm.URL_BASE + "/chat/completions", null, body, sink, cancel, code, gotAny, 3000); }
        catch (java.io.IOException e) {
            if (gotAny[0] || cancel.get()) return LocalLlm.LABEL + " \u2014 " + reason;
            throw new Exception("Sev on the tablet isn't running. Start it in Termux with sh ~/sev/sev-start.");
        }
        if (code[0] >= 400) throw new Exception("Sev on the tablet answered with an error.");
        if (!gotAny[0] && !cancel.get()) throw new Exception("Sev on the tablet sent back an empty answer.");
        return LocalLlm.LABEL + " \u2014 " + reason;
    }

    private static JSONArray messages(String system, List<String[]> turns) throws Exception {
        JSONArray a = new JSONArray().put(new JSONObject().put("role", "system").put("content", system));
        for (String[] t : turns) a.put(new JSONObject().put("role", t[0]).put("content", t[1]));
        return a;
    }

    private static void streamFrom(String url, String key, JSONObject body, Sink sink, AtomicBoolean cancel, int[] code, boolean[] gotAny, int connectMs) throws Exception {
        DialogueStream.post(url, key, body, sink::piece, cancel, code, gotAny, connectMs);
    }
}
