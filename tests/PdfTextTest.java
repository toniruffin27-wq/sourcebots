package com.sourcebots.app;
import java.nio.charset.StandardCharsets;
/** v0.8.12/0.8.17: PDF text extract — non-PDF, encrypted, image-only and a tiny text PDF. */
public class PdfTextTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    public static void main(String[] x) {
        ok(!PdfText.isPdf(null) && !PdfText.isPdf(new byte[0]) && !PdfText.isPdf("not".getBytes(StandardCharsets.UTF_8)), "short/non-pdf");
        ok(!PdfText.isPdf("%PDF".getBytes(StandardCharsets.ISO_8859_1)), "needs the dash");
        ok(PdfText.isPdf("%PDF-1.4 rest".getBytes(StandardCharsets.ISO_8859_1)), "real header");

        PdfText.Result miss = PdfText.extract("hello".getBytes(StandardCharsets.UTF_8));
        ok(!miss.pdf && miss.text.isEmpty(), "non-PDF extract");
        ok(miss.describe("x.pdf", 5).contains("does not start like a PDF"), "non-PDF describe");

        PdfText.Result enc = PdfText.extract("%PDF-1.4\n/Encrypt /Standard\n".getBytes(StandardCharsets.ISO_8859_1));
        ok(enc.pdf && enc.encrypted, "encrypted flag");
        ok(enc.describe("secret.pdf", 20).toLowerCase().contains("encrypted"), "encrypted describe");

        String tiny = "%PDF-1.1\n"
                + "1 0 obj\n<< /Length 28 >>\nstream\n"
                + "BT (Hello invoice) Tj ET\n"
                + "endstream\nendobj\n";
        PdfText.Result text = PdfText.extract(tiny.getBytes(StandardCharsets.ISO_8859_1));
        ok(text.pdf && !text.encrypted, "tiny pdf");
        ok(text.text.contains("Hello invoice"), "Tj text: [" + text.text + "]");
        ok(text.describe("inv.pdf", tiny.length()).contains("Hello invoice"), "describe includes text");

        String img = "%PDF-1.1\n1 0 obj\n<< /Subtype /Image /Filter /DCTDecode /Length 3 >>\nstream\nJPG\nendstream\nendobj\n";
        PdfText.Result scanned = PdfText.extract(img.getBytes(StandardCharsets.ISO_8859_1));
        ok(scanned.pdf && scanned.imageOnly && scanned.images >= 1, "image-only counted");
        ok(scanned.describe("scan.pdf", 40).toLowerCase().contains("ocr"), "image-only asks for OCR");

        ok(PdfText.readable("Invoice #12, $30.00"), "readable English");
        ok(!PdfText.readable("\u0001\u0002\u0003\u0004\u0005\u0006\u0007"), "glyph noise unread");
        System.out.println("PdfTextTest PASS (" + n + " checks)");
    }
}
