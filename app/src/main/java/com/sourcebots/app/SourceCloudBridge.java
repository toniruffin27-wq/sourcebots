package com.sourcebots.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * v0.8.16: zero-paste Source Cloud AI Bridge. Kate's OpenRouter access lives only as an encrypted Cloudflare Workers
 * secret on the bridge; SourceBots sends the same app-scoped bridge client header Great Source AI v1.0.19+ and
 * SourceHub v2.1.1 use. No personal API key is stored in this app. A key Kate saves herself still overrides the bridge.
 * Pure Java (no Android classes) so it is unit-tested on a plain JVM.
 */
final class SourceCloudBridge {
    private SourceCloudBridge() {}

    static final String BRIDGE_URL = "https://sourcehub-bridge.sourcehub-kate.workers.dev";
    static final String BRIDGE_HOST = "sourcehub-bridge.sourcehub-kate.workers.dev";
    static final String CHAT_URL = BRIDGE_URL + "/ai/chat";
    static final String CLIENT_HEADER = "X-SourceHub-Client";
    static final String CLIENT_VALUE = "shb_c54c5d6f17cd78983d25ba82678f6a8256f99bec02e2dd24";
    static final String CONNECTED = "Connected automatically through the Source Cloud AI Bridge. Nothing to paste or turn on.";

    /** Bridge models live-verified (HTTP 200, streaming) on the bridge on Dec 19, 2026. */
    static final String DEFAULT_MODEL = "openai/gpt-4o-mini";
    /** Frontier Grok-family option, live-verified on the bridge Dec 19, 2026 (x-ai/grok-3 and x-ai/grok-4 are retired: HTTP 404). */
    static final String GROK_MODEL = "x-ai/grok-4.7";
    static final String[] MODELS = {
            "openai/gpt-4o-mini",
            "x-ai/grok-4.7",
            "x-ai/grok-4.5",
            "anthropic/claude-haiku-4.5",
            "google/gemini-2.5-flash-lite",
            "deepseek/deepseek-chat",
            "meta-llama/llama-3.3-70b-instruct",
            "qwen/qwen-2.5-72b-instruct"};
    static final String[] LABELS = {
            "Source Cloud \u2014 GPT-4o Mini (default)",
            "Source Cloud \u2014 Grok 4.7 (frontier intelligence)",
            "Source Cloud \u2014 Grok 4.5 (frontier)",
            "Source Cloud \u2014 Claude Haiku 4.5",
            "Source Cloud \u2014 Gemini 2.5 Flash Lite",
            "Source Cloud \u2014 DeepSeek Chat",
            "Source Cloud \u2014 Llama 3.3 70B",
            "Source Cloud \u2014 Qwen 2.5 72B"};
    /** Tried in this order when the chosen bridge model is busy (429/5xx). */
    static final String[] FALLBACKS = {"openai/gpt-4o-mini", "google/gemini-2.5-flash-lite", "meta-llama/llama-3.3-70b-instruct", "deepseek/deepseek-chat"};
    static final int MAX_TOKENS = 4000;

    static boolean isBridgeUrl(String url) { return url != null && url.toLowerCase(Locale.US).startsWith("https://" + BRIDGE_HOST); }

    static boolean isBridgeModel(String m) {
        if (m == null) return false;
        String t = m.trim().toLowerCase(Locale.US);
        for (String s : MODELS) if (s.equals(t)) return true;
        return false;
    }

    static boolean isGrokFamily(String m) { return m != null && m.trim().toLowerCase(Locale.US).startsWith("x-ai/grok-"); }

    static String label(String m) {
        if (m == null) return "";
        for (int i = 0; i < MODELS.length; i++) if (MODELS[i].equals(m.trim())) return LABELS[i];
        return m;
    }

    /** Bridge is used when Kate saved no key of her own and the base address is the default OpenRouter one or the bridge. */
    static boolean useBridge(String savedKey, String savedBase) {
        if (savedKey != null && !savedKey.trim().isEmpty()) return false;
        String b = savedBase == null ? "" : savedBase.trim().toLowerCase(Locale.US);
        return b.isEmpty() || b.contains("openrouter.ai") || isBridgeUrl(b);
    }

    /** The model a bridge request uses: Kate's pick when it is a bridge model, otherwise the live default. */
    static String bridgeModel(String saved) {
        if (saved != null && isBridgeModel(saved)) return saved.trim().toLowerCase(Locale.US);
        return DEFAULT_MODEL;
    }

    /** Chosen model first, then the fallback list, at most 4. */
    static List<String> order(String first) {
        List<String> out = new ArrayList<>();
        if (first != null && !first.trim().isEmpty()) out.add(first.trim());
        for (String f : FALLBACKS) if (!out.contains(f) && out.size() < 4) out.add(f);
        return out;
    }
}
