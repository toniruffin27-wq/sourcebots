package com.sourcebots.app;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * v0.6 AI for code edits: an OpenRouter key Kate types (Keystore, separate from the bots' brain key) and a model she
 * picks (blocked vendors and auto-routers are refused). It only ever sees file paths and file text from the repo,
 * never tokens or keys. It proposes edits; SourceBots shows them and nothing is committed until Kate confirms.
 */
final class CodeAi {
    private CodeAi() {}
    static final String S_KEY = "CODE_AI_KEY";
    static final String BASE = "https://openrouter.ai/api/v1";
    static final int MAX_CHARS = 360_000;

    static String model(SharedPreferences p) { return p.getString("codeModel", BuildLogic.DEFAULT_CODE_MODEL); }
    static boolean allowPaid(SharedPreferences p) { return "paid".equals(Brain.mode(p)); }
    /** Which brain wrote the last answer, shown to Kate. */
    static volatile String lastBrain = "";

    static final String RULES =
            "You are the coding helper inside SourceBots, changing an Android app (Java, Gradle, no AndroidX) for its owner. "
            + "Make the smallest correct change for what she asks. Never add keys, passwords or tokens. Never change signing, keystores, the Gradle wrapper or .github workflows. "
            + "Do not change versionCode or versionName; SourceBots bumps them. Keep the app's look and features unless she asks otherwise. "
            + "Never mention or use any AI model, vendor or product by name in the app's text unless she asks for it. If something can't be done safely, say so in SUMMARY and make no edits.";

    static final String PICK =
            "\n\nStep 1. Below is the list of files in the repo and her request. Reply with ONLY one line:\nFILES: path1, path2, ...\n"
            + "listing the files (at most 8) you need to read to make the change. Include app/build.gradle and AndroidManifest.xml only if needed.";

    static final String EDIT =
            "\n\nStep 2. Reply in exactly this format and nothing else:\n"
            + "SUMMARY:\n<2-6 plain sentences for a non-programmer: what changes and how she'll notice it>\n"
            + "=== FILE: path/of/existing/File.java\n<<<<<<< SEARCH\n<exact lines copied from the current file, enough to be unique>\n=======\n<new lines>\n>>>>>>> REPLACE\n"
            + "(repeat SEARCH/REPLACE blocks as needed; repeat === FILE: for other files)\n"
            + "=== NEWFILE: path/of/New.java\n<full content of a new file>\n=== END\n"
            + "SEARCH text must match the current file exactly, character for character.";

    static String pickFiles(SharedPreferences p, String appLabel, List<String> paths, String request) throws Exception {
        StringBuilder b = new StringBuilder("App: ").append(appLabel).append("\n\nFiles:\n");
        for (String s : paths) b.append(s).append('\n');
        b.append("\nHer request:\n").append(request);
        return chat(p, RULES + PICK, b.toString());
    }

    static String edits(SharedPreferences p, String appLabel, Map<String, String> files, String request) throws Exception {
        StringBuilder b = new StringBuilder("App: ").append(appLabel).append("\n\nHer request:\n").append(request).append("\n\nCurrent files:\n");
        for (Map.Entry<String, String> f : files.entrySet()) b.append("\n----- ").append(f.getKey()).append(" -----\n").append(f.getValue()).append('\n');
        if (b.length() > MAX_CHARS) throw new Exception("Those files are too big to send in one go. Describe the change more narrowly (for example which screen).");
        return chat(p, RULES + EDIT, b.toString());
    }

    static String chat(SharedPreferences p, String system, String user) throws Exception {
        String key = KeyBox.getSecret(p, S_KEY);
        String model = FreeModels.resolve(p, model(p), true);
        String why = BuildLogic.refuseModel(model, allowPaid(p));
        if (why != null) throw new Exception(why + " Change it in Settings \u2192 GitHub & Play Store.");
        if ("tablet".equals(Brain.mode(p))) return local(system, user, "tablet only (Settings)");
        if (key == null || key.isEmpty()) return local(system, user, "no OpenRouter key saved");
        JSONObject body = new JSONObject().put("model", model).put("temperature", 0.2).put("max_tokens", 16000)
                .put("messages", LocalLlm.msgs(system, user));
        int code; String text;
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(BASE + "/chat/completions").openConnection();
            c.setConnectTimeout(20000); c.setReadTimeout(300000);
            c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Authorization", "Bearer " + key);
            c.setRequestProperty("X-Title", "SourceBots");
            try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            code = c.getResponseCode();
            text = GitHub.read(code >= 400 ? c.getErrorStream() : c.getInputStream());
            c.disconnect();
        } catch (java.io.IOException e) { return local(system, user, "cloud unreachable"); }
        if (code == 401 || code == 403) throw new Exception("The AI refused the key (HTTP " + code + "). Check it in Settings \u2192 GitHub & Play Store.");
        if (BuildLogic.shouldFallBack(code)) return local(system, user, code == 429 ? "free model rate-limited" : "cloud error " + code);
        if (code >= 400) throw new Exception("The AI answered with an error (HTTP " + code + ").");
        JSONArray ch = new JSONObject(text).optJSONArray("choices");
        JSONObject m = ch == null || ch.length() == 0 ? null : ch.getJSONObject(0).optJSONObject("message");
        String out = m == null ? "" : m.optString("content", "");
        if (out.trim().isEmpty()) return local(system, user, "cloud sent an empty answer");
        lastBrain = (BuildLogic.isFreeId(model) ? "Free cloud model " : "Paid cloud model ") + model;
        return out;
    }

    private static String local(String system, String user, String reason) throws Exception {
        lastBrain = LocalLlm.LABEL + " \u2014 " + reason;
        return LocalLlm.chat(LocalLlm.msgs(system, user), 4096);
    }
}
