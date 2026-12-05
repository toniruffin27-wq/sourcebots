package com.sourcebots.app;

import android.content.Intent;
import android.net.Uri;

import org.json.JSONObject;

/** Builds "open this app with the message already typed" intents. Nothing is sent; she presses send in that app. */
final class Compose {
    private Compose() {}

    /** to = a customer name from Customers, or a phone number / email address. Returns null if there is nowhere to send. */
    static Intent intentFor(Biz biz, String channel, String to, String text) {
        if (channel == null || channel.isEmpty()) return null;
        String phone = null, email = null;
        JSONObject c = Biz.findByName(biz.customers, to);
        if (c != null) { phone = c.optString("phone"); email = c.optString("email"); }
        else if (to != null && to.contains("@")) email = to.trim();
        else if (to != null && to.replaceAll("[^0-9]", "").length() >= 7) phone = to.trim();
        String t = text == null ? "" : text;
        switch (channel.toLowerCase()) {
            case "sms":
            case "text":
                if (phone == null || phone.isEmpty()) return null;
                return new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(phone))).putExtra("sms_body", t);
            case "email":
                if (email == null || email.isEmpty()) return null;
                return new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + email + "?body=" + Uri.encode(t)));
            case "whatsapp":
                if (phone == null || phone.isEmpty()) return null;
                return new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + phone.replaceAll("[^0-9]", "") + "?text=" + Uri.encode(t)));
            default:
                return null;
        }
    }
}
