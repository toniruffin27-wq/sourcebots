package com.sourcebots.app;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v0.6 AI for code edits: an OpenRouter key Kate types (Keystore, separate from the bots' brain key) and a model she
 * picks (blocked vendors and auto-routers are refused). It only ever sees file paths and file text from the repo,
 * never tokens or keys. It proposes edits; SourceBots shows them and nothing is committed until Kate confirms.
 */
final class CodeAi {
    private CodeAi() {}
    static final String S_KEY = "CODE_AI_KEY";
    static final String BASE = "https://openrouter.ai/api/v1";
    static final int MAX_CHARS = 600_000;
    /** v0.8.7: files the AI may read for one change (was 8). */
    static final int MAX_FILES = 30;

    static String model(SharedPreferences p) { return p.getString("codeModel", BuildLogic.DEFAULT_CODE_MODEL); }
    static boolean allowPaid(SharedPreferences p) { return "paid".equals(Brain.mode(p)); }
    /** Which brain wrote the last answer, shown to Kate. */
    static volatile String lastBrain = "";

    static final String RULES =
            "You are the coding helper inside SourceBots, building and changing the owner's apps on her private GitHub: Android (Java, or Kotlin with Jetpack Compose), "
            + "iOS (Swift, SwiftUI), web, and the workflows that build them. " + BuildPolicy.DIRECTIVE + " "
            + "Make the complete change she asks for, and match the project's language and build setup unless she asks for another. "
            + "Never put real keys, passwords or tokens in code (use placeholders or build secrets) and never change signing files, keystores or the Gradle wrapper scripts. "
            + "Do not change versionCode or versionName; SourceBots bumps them. Keep the app's look and features unless she asks otherwise. "
            + "Never mention any AI model or AI vendor by name in the app's text unless she asks for it. " + BuildGuard.RULES;

    static final String PICK =
            "\n\nStep 1. Below is the list of files in the repo and her request. Reply with ONLY one line:\nFILES: path1, path2, ...\n"
            + "listing the files (up to " + MAX_FILES + ") you need to read or will change. The Gradle files and AndroidManifest.xml are always included for you.";

    static final String EDIT =
            "\n\nStep 2. Reply in exactly this format and nothing else:\n"
            + "SUMMARY:\n<2-6 plain sentences for a non-programmer: what changes and how she'll notice it>\n"
            + "=== FILE: path/of/existing/File.java\n<<<<<<< SEARCH\n<exact lines copied from the current file, enough to be unique>\n=======\n<new lines>\n>>>>>>> REPLACE\n"
            + "(repeat SEARCH/REPLACE blocks as needed; repeat === FILE: for other files)\n"
            + "=== NEWFILE: path/of/New.java\n<full content of a new file>\n=== END\n"
            + "SEARCH text must match the current file exactly, character for character. "
            + "An existing file is ONLY changed with SEARCH/REPLACE blocks; never paste a whole existing file under === FILE:. "
            + "EVERY === NEWFILE: block must finish with its own line === END. "
            + "Write every file in full. A complete multi-file project is fine; if the reply runs long, SourceBots asks you to continue. "
            + "Use the language the project uses or the owner asks for (Java, Kotlin with Jetpack Compose, Swift and so on). When you add Kotlin or AndroidX, "
            + "enable them in the Gradle files in the same reply (Kotlin Android plugin, android.useAndroidX=true, the dependencies). "
            + "Every activity, service, receiver or application class named in AndroidManifest.xml must exist.";

    /** Output-token caps tried in turn: higher first, lower if a model refuses the cap. */
    static final int[] LADDER = {32000, 24000, 16000, 8000};

    static String pickFiles(SharedPreferences p, String appLabel, List<String> paths, String request) throws Exception {
        StringBuilder b = new StringBuilder("App: ").append(appLabel).append("\n\nFiles:\n");
        for (String s : paths) b.append(s).append('\n');
        b.append("\nHer request:\n").append(request);
        return chat(p, LocalLlm.msgs(RULES + PICK, b.toString()), new int[]{4000}, Collections.<String>emptySet()).text;
    }

    static String edits(SharedPreferences p, String appLabel, Map<String, String> files, String request) throws Exception {
        return edits(p, appLabel, files, null, request);
    }

    /**
     * v0.8.5: writes the edits, finishes a cut-off reply with follow-up passes, runs BuildLogic.check on it (format, Java/no AndroidX,
     * manifest classes) and on a rejection asks again (up to 3 tries, moving to another free model) with the exact error.
     * allPaths = every file in the repo (for the manifest check); may be null.
     */
    static String edits(final SharedPreferences p, String appLabel, final Map<String, String> files, final Collection<String> allPaths, String request) throws Exception {
        StringBuilder b = new StringBuilder("App: ").append(appLabel).append("\n\nHer request:\n").append(request).append("\n\nCurrent files:\n");
        for (Map.Entry<String, String> f : files.entrySet()) b.append("\n----- ").append(f.getKey()).append(" -----\n").append(f.getValue()).append('\n');
        if (b.length() > MAX_CHARS) throw new Exception("Those files are too big to send in one go. Describe the change more narrowly (for example which screen).");
        final String system = RULES + EDIT, user = b.toString();
        final Set<String> avoid = new HashSet<>();
        final String[] lastModel = {""};
        return ModelCycle.refine((prev, feedback, attempt) -> {
            if (!lastModel[0].isEmpty() && attempt > 1) avoid.add(lastModel[0]);   // the next try goes to a different free model when one is available
            final JSONArray m = LocalLlm.msgs(system, user);
            if (feedback != null) {
                if (prev != null && prev.length() <= 80_000) m.put(new JSONObject().put("role", "assistant").put("content", prev));
                m.put(new JSONObject().put("role", "user").put("content", feedback));
            }
            ModelCycle.Answer first = chat(p, m, LADDER, avoid);
            lastModel[0] = first.model;
            return ModelCycle.finishReply(first, (kept, prompt) -> {
                JSONArray m2 = new JSONArray();
                for (int i = 0; i < m.length(); i++) m2.put(m.get(i));
                m2.put(new JSONObject().put("role", "assistant").put("content", kept.isEmpty() ? "(nothing yet)" : kept));
                m2.put(new JSONObject().put("role", "user").put("content", prompt));
                return chat(p, m2, LADDER, avoid);
            }, ModelCycle.CONTINUE_PASSES);
        }, reply -> BuildLogic.check(BuildLogic.parse(reply), files, allPaths), ModelCycle.ATTEMPTS);
    }

    /** One question to the AI. Tries the chosen free model, then other free models on a rate limit (429) or server trouble; the tablet brain only when all fail. */
    static ModelCycle.Answer chat(SharedPreferences p, final JSONArray msgs, final int[] ladder, Set<String> avoid) throws Exception {
        final String key = KeyBox.getSecret(p, S_KEY);
        String model = FreeModels.resolve(p, model(p), true);
        boolean bridge = (key == null || key.isEmpty()) && !"tablet".equals(Brain.mode(p));   // v0.8.16 zero-paste Source Cloud bridge
        String why = bridge ? null : BuildLogic.refuseModel(model, allowPaid(p));
        if (why != null) throw new Exception(why + " Change it in Settings \u2192 GitHub & Play Store.");
        if ("tablet".equals(Brain.mode(p))) return local(msgs, "tablet only (Settings)");
        if (bridge) {
            String bm = SourceCloudBridge.isBridgeModel(model(p)) ? model(p).trim() : SourceCloudBridge.DEFAULT_MODEL;
            ModelCycle.Outcome ob = ModelCycle.run(SourceCloudBridge.order(bm), m -> askBridge(m, msgs, ladder));
            if (ob.unreachable) return local(msgs, "cloud unreachable");
            if (ob.exhausted || ob.reply.code >= 400) return local(msgs, "Source Cloud busy");
            lastBrain = "Source Cloud model " + ob.model;
            return new ModelCycle.Answer(AiHttp.content(ob.reply.text), AiHttp.finish(ob.reply.text), ob.model);
        }
        if (key == null || key.isEmpty()) return local(msgs, "no OpenRouter key saved");
        List<String> order = ModelCycle.order(model, FreeModels.pool(p), true, avoid);
        ModelCycle.Outcome o = ModelCycle.run(order, m -> ask(key, m, msgs, ladder));
        if (o.unreachable) return local(msgs, "cloud unreachable");
        if (o.exhausted) return local(msgs, "all " + o.tried.size() + " free models busy or rate-limited");
        ModelCycle.Reply r = o.reply;
        if (r.code == 401 || r.code == 403) throw new Exception("The AI refused the key (HTTP " + r.code + "). Check it in Settings \u2192 GitHub & Play Store.");
        if (r.code >= 400) throw new Exception("The AI answered with an error (HTTP " + r.code + ").");
        lastBrain = (BuildLogic.isFreeId(o.model) ? "Free cloud model " : "Paid cloud model ") + o.model + (o.tried.size() > 1 ? " (after " + (o.tried.size() - 1) + " busy)" : "");
        return new ModelCycle.Answer(AiHttp.content(r.text), AiHttp.finish(r.text), o.model);
    }

    private static ModelCycle.Reply ask(String key, String model, JSONArray msgs, int[] ladder) throws Exception {
        ModelCycle.Reply r = null;
        for (int i = 0; i < ladder.length; i++) {
            r = AiHttp.post(BASE + "/chat/completions", key, new JSONObject().put("model", model).put("temperature", 0.2).put("max_tokens", ladder[i]).put("messages", msgs), 300000);
            if (r.code == 400 && i + 1 < ladder.length && ModelCycle.tokenLimitError(r.text)) continue;   // this model caps lower: ask again with a smaller cap
            break;
        }
        return AiHttp.checked(r);
    }

    private static ModelCycle.Reply askBridge(String model, JSONArray msgs, int[] ladder) throws Exception {
        ModelCycle.Reply r = null;
        for (int i = 0; i < ladder.length; i++) {
            r = AiHttp.post(SourceCloudBridge.CHAT_URL, null, new JSONObject().put("model", model).put("temperature", 0.2).put("max_tokens", ladder[i]).put("messages", msgs), 300000);
            if (r.code == 400 && i + 1 < ladder.length && ModelCycle.tokenLimitError(r.text)) continue;
            break;
        }
        return AiHttp.checked(r);
    }

    /** The on-device brain has a small context: system + first question + the last message only. */
    private static ModelCycle.Answer local(JSONArray msgs, String reason) throws Exception {
        JSONArray small = new JSONArray();
        small.put(msgs.get(0)); if (msgs.length() > 1) small.put(msgs.get(1));
        if (msgs.length() > 2) small.put(msgs.get(msgs.length() - 1));
        lastBrain = LocalLlm.LABEL + " \u2014 " + reason;
        return new ModelCycle.Answer(LocalLlm.chat(small, 4096), "", "local");
    }
}
