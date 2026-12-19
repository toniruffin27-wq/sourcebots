package com.sourcebots.app;

import android.content.Context;
import android.content.Intent;

import org.json.JSONObject;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * v0.8.13: Real-time signature-verified cross-app EcosystemBus for SEVZ, SourceBots, and Great Source AI.
 * Broadcasts state changes (memory writes, bot creations/deletions, turn completions, self-healing CI results)
 * to peer apps with com.sourceai.permission.ECOSYSTEM_AUTH and supports zero-reauth context handoffs.
 */
public final class EcosystemBus {
    private EcosystemBus() {}

    public interface Listener {
        void onEvent(JSONObject envelope);
    }

    private static final CopyOnWriteArrayList<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    public static void addListener(Listener l) { if (l != null) LISTENERS.addIfAbsent(l); }
    public static void removeListener(Listener l) { if (l != null) LISTENERS.remove(l); }

    public static void broadcast(Context ctx, String eventType, JSONObject payload) {
        JSONObject env = EcosystemBusLogic.envelope(eventType, EcosystemTrust.PKG_SELF, payload);
        EcosystemBusLogic.record(env);
        notifyLocal(env);
        if (ctx == null) return;
        Context app = ctx.getApplicationContext();
        String json = env.toString();
        for (String peer : EcosystemBusLogic.PEER_PACKAGES) {
            try {
                Intent i = new Intent(EcosystemBusLogic.ACTION_EVENT);
                i.setPackage(peer);
                i.putExtra("envelope", json);
                i.putExtra("type", eventType);
                i.putExtra("source", EcosystemTrust.PKG_SELF);
                app.sendBroadcast(i, EcosystemBusLogic.PERMISSION);
            } catch (Throwable ignored) {}
        }
    }

    public static boolean handoff(Context ctx, String targetPkg, String botId, String threadId, String summary) {
        if (ctx == null || targetPkg == null || !EcosystemBusLogic.isTrustedPeer(targetPkg)) return false;
        try {
            JSONObject p = EcosystemBusLogic.handoffPayload(targetPkg, botId, threadId, summary);
            broadcast(ctx, EcosystemBusLogic.EVT_CONTEXT_HANDOFF, p);
            Intent i = new Intent(EcosystemBusLogic.ACTION_HANDOFF);
            i.setPackage(targetPkg);
            i.putExtra("handoff", p.toString());
            i.putExtra("source", EcosystemTrust.PKG_SELF);
            i.putExtra("botId", botId == null ? "" : botId);
            i.putExtra("threadId", threadId == null ? "" : threadId);
            i.putExtra("summary", summary == null ? "" : summary);
            i.putExtra("zeroReauth", true);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    static void notifyLocal(JSONObject env) {
        for (Listener l : LISTENERS) {
            try { l.onEvent(env); } catch (Throwable ignored) {}
        }
    }
}
