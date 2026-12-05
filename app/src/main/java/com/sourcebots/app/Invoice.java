package com.sourcebots.app;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;

import org.json.JSONObject;

import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** One-page PDF invoice from an order, saved to Downloads/SourceBots. */
final class Invoice {
    private Invoice() {}

    static Uri make(Context ctx, Biz biz, JSONObject order) throws Exception {
        int num = order.optInt("number");
        PdfDocument doc = new PdfDocument();
        PdfDocument.Page page = doc.startPage(new PdfDocument.PageInfo.Builder(595, 842, 1).create());
        Canvas c = page.getCanvas();
        Paint gold = new Paint(Paint.ANTI_ALIAS_FLAG); gold.setColor(0xFF9A741E);
        Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG); ink.setColor(0xFF2A1A04); ink.setTextSize(12);
        Paint big = new Paint(ink); big.setTextSize(28); big.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD)); big.setColor(0xFF9A741E);
        Paint bold = new Paint(ink); bold.setTypeface(Typeface.DEFAULT_BOLD);
        float y = 70;
        c.drawText(biz.businessName.isEmpty() ? "Invoice" : biz.businessName, 50, y, big);
        y += 30;
        c.drawText("INVOICE  INV-" + num, 50, y, bold);
        c.drawText("Date: " + new SimpleDateFormat("d MMMM yyyy", Locale.US).format(new Date()), 380, y, ink);
        y += 10; c.drawRect(50, y, 545, y + 1.5f, gold); y += 30;
        c.drawText("Bill to:", 50, y, bold); y += 18;
        c.drawText(order.optString("customer"), 50, y, ink);
        JSONObject cust = Biz.findByName(biz.customers, order.optString("customer"));
        if (cust != null) {
            if (!cust.optString("email").isEmpty()) { y += 16; c.drawText(cust.optString("email"), 50, y, ink); }
            if (!cust.optString("phone").isEmpty()) { y += 16; c.drawText(cust.optString("phone"), 50, y, ink); }
        }
        y += 34; c.drawText("Items", 50, y, bold); y += 8; c.drawRect(50, y, 545, y + 0.8f, gold); y += 20;
        for (String line : order.optString("items").split("[\\n;]")) {
            if (line.trim().isEmpty()) continue;
            for (String part : wrap(line.trim(), 80)) { c.drawText(part, 50, y, ink); y += 18; if (y > 720) break; }
        }
        y += 6; c.drawRect(50, y, 545, y + 1.5f, gold); y += 26;
        Paint tot = new Paint(bold); tot.setTextSize(16);
        c.drawText("Total: " + Biz.money(order.optDouble("total")), 380, y, tot);
        y += 22; c.drawText("Status: " + order.optString("status"), 380, y, ink);
        c.drawText("Thank you for your business.", 50, 790, ink);
        doc.finishPage(page);
        String name = "Invoice-INV-" + num + "-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".pdf";
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf");
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/SourceBots");
        Uri uri = ctx.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        if (uri == null) { doc.close(); throw new Exception("Couldn't create the file in Downloads"); }
        try (OutputStream out = ctx.getContentResolver().openOutputStream(uri)) { doc.writeTo(out); }
        doc.close();
        return uri;
    }

    private static java.util.List<String> wrap(String s, int n) {
        java.util.List<String> out = new java.util.ArrayList<>();
        while (s.length() > n) { int k = s.lastIndexOf(' ', n); if (k <= 0) k = n; out.add(s.substring(0, k)); s = s.substring(k).trim(); }
        out.add(s);
        return out;
    }
}
