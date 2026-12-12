package com.sourcebots.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

/** v0.8.9: starts BotRuntime + its 127.0.0.1 API once per process, keeps the app's bots in the registry, brain = the bot's Brain setting. */
final class RuntimeHost {
    private RuntimeHost() {}
    static volatile BotRuntime runtime; static volatile BotHttpServer server; static volatile int port = -1; static volatile String error = "";

    static synchronized void start(Context ctx, final SharedPreferences prefs, List<Store.Bot> appBots) {
        if (runtime != null) return;
        final List<Store.Bot> copies = new ArrayList<>(); for (Store.Bot b : appBots) copies.add(b.copy());
        final Context app = ctx.getApplicationContext();
        Thread t = new Thread(() -> {
            try {
                BotRuntime.Config cfg = new BotRuntime.Config();
                BotRuntime rt = new BotRuntime(new File(app.getFilesDir(), "runtime"), (system, turns) -> {
                    List<String[]> msgs = new ArrayList<>(); for (BotRuntime.Turn x : turns) msgs.add(new String[]{x.role, x.text});
                    return Brain.converse(prefs, null, system, msgs);
                }, cfg);
                for (Store.Bot b : copies) rt.importBot(b.id, b.name, b.description);
                rt.startScheduler(); runtime = rt;
                BotHttpServer s = new BotHttpServer(rt, token(prefs)); port = s.start(BotHttpServer.DEFAULT_PORT); server = s;
            } catch (Throwable e) { error = String.valueOf(e.getMessage()); }
        }, "bot-runtime");
        t.setDaemon(true); t.start();
    }

    static String token(SharedPreferences p) {
        String t = p.getString("runtimeToken", "");
        if (t.isEmpty()) { byte[] b = new byte[24]; new SecureRandom().nextBytes(b); StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); t = s.toString(); p.edit().putString("runtimeToken", t).apply(); }
        return t;
    }
    static String summary() { return port > 0 ? "Bot runtime API on http://127.0.0.1:" + port + " (token needed)" : error.isEmpty() ? "Bot runtime starting\u2026" : "Bot runtime didn't start: " + error; }
}
