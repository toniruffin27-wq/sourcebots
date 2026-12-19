package com.sourcebots.app;

import org.json.JSONObject;
import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;

/** Unit tests for v0.8.13 EcosystemTrust, EcosystemBusLogic, LongMemory, DeletionAudit, PdfText. */
public class EcosystemBusTest {
    static int n = 0;
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }

    public static void main(String[] args) throws Exception {
        // 1. EcosystemTrust pins unified 74e8ddb4... across all 3 apps and rejects legacy/foreign keys
        String suite = EcosystemTrust.SUITE_CERT;
        ok(suite.startsWith("74e8ddb4"), "unified suite cert");
        ok(EcosystemTrust.trusted(EcosystemTrust.PKG_SEVZ, Collections.singletonList(suite)), "SEVZ trusted");
        ok(EcosystemTrust.trusted(EcosystemTrust.PKG_GSAI, Collections.singletonList(suite)), "GSAI trusted");
        ok(EcosystemTrust.trusted(EcosystemTrust.PKG_HUB, Collections.singletonList(suite)), "SourceHub trusted");
        ok(!EcosystemTrust.trusted(EcosystemTrust.PKG_HUB, Collections.singletonList(EcosystemTrust.LEGACY_SOURCEBOTS_CERT)), "SourceHub legacy key rejected");
        ok(EcosystemTrust.trusted(EcosystemTrust.PKG_SELF, Collections.singletonList(suite)), "SourceBots trusted");
        ok(!EcosystemTrust.trusted(EcosystemTrust.PKG_SEVZ, Collections.singletonList(EcosystemTrust.LEGACY_SOURCEBOTS_CERT)), "legacy key rejected");
        ok(!EcosystemTrust.trusted("com.evil.fake", Collections.singletonList(suite)), "unlisted package rejected");

        // 2. EcosystemBusLogic envelopes, ring buffer, zero-reauth handoff
        EcosystemBusLogic.clearForTest();
        JSONObject env = EcosystemBusLogic.envelope(EcosystemBusLogic.EVT_CI_HEALED, EcosystemTrust.PKG_SELF, new JSONObject().put("repo", "toniruffin27-wq/sourcebots"));
        EcosystemBusLogic.record(env);
        eq(EcosystemBusLogic.recent(10).size(), 1, "event recorded");
        JSONObject parsed = EcosystemBusLogic.parseEnvelope(env.toString());
        ok(parsed != null && EcosystemBusLogic.EVT_CI_HEALED.equals(parsed.optString("type")), "envelope roundtrip");
        ok(EcosystemBusLogic.parseEnvelope("{}") == null, "invalid envelope rejected");
        JSONObject ho = EcosystemBusLogic.handoffPayload(EcosystemTrust.PKG_SEVZ, "bot-1", "t-9", "CI green");
        ok(ho.optBoolean("zeroReauth"), "zeroReauth handoff flag");
        eq(ho.optString("target"), EcosystemTrust.PKG_SEVZ, "handoff target");

        // 3. Shared LongMemory put/search/forget
        File tmp = Files.createTempDirectory("sb-eco-test").toFile();
        LongMemory lm = new LongMemory(tmp);
        LongMemory.Record r = lm.put(LongMemory.SHARED, "fact", "Kate uses Samsung Galaxy Tab S11 in Maryland", EcosystemTrust.PKG_SEVZ, System.currentTimeMillis());
        ok(r != null && !r.id.isEmpty(), "LongMemory put");
        List<LongMemory.Record> hits = lm.search("Galaxy Tab S11", null, null, 0, 0, 5);
        ok(!hits.isEmpty() && hits.get(0).text.contains("Tab S11"), "LongMemory search");
        ok(lm.forget(r.id), "LongMemory forget");

        // 4. DeletionAudit formatting
        JSONObject delRec = new JSONObject().put("time", System.currentTimeMillis()).put("botId", "b1").put("name", "TempBot").put("method", DeletionAudit.SPOKEN).put("via", "SEVZ").put("result", "deleted");
        DeletionAudit.Row row = DeletionAudit.row(delRec, TimeZone.getTimeZone("America/New_York"));
        ok(row.target.contains("TempBot") && row.method.toLowerCase().contains("spoken"), "DeletionAudit readable row");

        // 5. PdfText basic sanity (handles non-PDF gracefully)
        PdfText.Result nonPdf = PdfText.extract("not a pdf".getBytes("UTF-8"));
        ok(nonPdf != null, "PdfText handles non-PDF without crashing");

        System.out.println("EcosystemBusTest OK " + n + " checks");
    }
}
