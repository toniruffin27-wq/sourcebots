package com.sourcebots.app;

import android.content.Context;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PrintManager;

import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** v0.8.18: send a page or a PDF to the tablet's printer. */
final class PrintOut {
    private PrintOut() {}

    static void pdf(Context ctx, Uri uri, String job) {
        PrintManager pm = (PrintManager) ctx.getSystemService(Context.PRINT_SERVICE);
        if (pm == null) throw new IllegalStateException("No print service on this tablet.");
        final String name = job == null || job.isEmpty() ? "SourceBots" : job;
        pm.print(name, new PrintDocumentAdapter() {
            @Override public void onLayout(PrintAttributes oldA, PrintAttributes newA, CancellationSignal cancel, LayoutResultCallback cb, Bundle extras) {
                if (cancel.isCanceled()) { cb.onLayoutCancelled(); return; }
                PrintDocumentInfo info = new PrintDocumentInfo.Builder(name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build();
                cb.onLayoutFinished(info, true);
            }
            @Override public void onWrite(PageRange[] pages, ParcelFileDescriptor dest, CancellationSignal cancel, WriteResultCallback cb) {
                try (InputStream in = ctx.getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(dest.getFileDescriptor())) {
                    if (in == null) throw new Exception("Couldn't open the PDF.");
                    byte[] buf = new byte[8192]; int n;
                    while ((n = in.read(buf)) > 0) { if (cancel.isCanceled()) { cb.onWriteCancelled(); return; } out.write(buf, 0, n); }
                    cb.onWriteFinished(new PageRange[]{PageRange.ALL_PAGES});
                } catch (Exception e) { cb.onWriteFailed(e.getMessage()); }
            }
        }, null);
    }

    static void text(Context ctx, String title, String body) throws Exception {
        PdfDocument doc = new PdfDocument();
        PdfDocument.Page page = doc.startPage(new PdfDocument.PageInfo.Builder(595, 842, 1).create());
        android.graphics.Canvas c = page.getCanvas();
        android.graphics.Paint ink = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        ink.setColor(0xFF2A1A04); ink.setTextSize(12);
        float y = 56;
        String t = title == null ? "SourceBots" : title;
        c.drawText(t, 48, y, ink);
        y += 24;
        String text = body == null ? "" : body;
        for (String line : wrap(text, 86)) { c.drawText(line, 48, y, ink); y += 16; if (y > 800) break; }
        doc.finishPage(page);
        java.io.File tmp = new java.io.File(ctx.getCacheDir(), "print-page.pdf");
        try (FileOutputStream fo = new FileOutputStream(tmp)) { doc.writeTo(fo); }
        doc.close();
        pdf(ctx, Uri.fromFile(tmp), ExtrasLogic.printLabel("page", t));
    }

    private static java.util.List<String> wrap(String s, int w) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String para : s.replace("\r", "").split("\n")) {
            String line = para;
            while (line.length() > w) { out.add(line.substring(0, w)); line = line.substring(w); }
            out.add(line);
        }
        return out;
    }
}
