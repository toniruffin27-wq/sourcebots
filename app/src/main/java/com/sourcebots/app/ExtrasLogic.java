package com.sourcebots.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v0.8.18: the former "doable later" items, as pure rules (no Android classes) so they are unit-tested.
 * Chat attach, photo/PDF tools, weather, dial, maps, translation, clipboard, research notes, picture/video cards,
 * task notifications, and the local runtime wake (jobs started from this tablet's loopback API).
 */
final class ExtrasLogic {
    private ExtrasLogic() {}

    static final String ATTACH_HINT = "Attach a file or photo to this chat. Pictures can be described or read; PDFs use their text layer.";
    static final String STREAM_HINT = "Typed chat streams the reply as it arrives, the same way Open dialogue does.";
    static final String TASK_NOTIFY_TITLE = "Task";
    static final String WIDGET_EMPTY = "No bot yet. Open SourceBots to create one.";
    static final String WAKE_NOTE = "A job on this tablet can be started through the bot runtime API on 127.0.0.1:8097 with a Bearer token. Cloud push is not used.";
    static final String PHOTO_DESCRIBE = "Look at this photo the owner picked and describe it in a few plain sentences. You cannot see Helper or Hands screenshots.";
    static final String PHOTO_OCR = "Read all the text you can see in this photo the owner picked. Quote the text. If there is none, say so.";
    static final String TAKE_PHOTO = "Take a photo for this bot. The camera opens; nothing is sent until the owner picks it.";
    static final String CLIPBOARD_ASK = "The owner asked what is on the clipboard.";
    static final String RESEARCH_KIND = "research";

    static final class Attach {
        String name = "", mime = "", kind = "file";
        Attach(String name, String mime) {
            this.name = name == null ? "" : name;
            this.mime = mime == null ? "" : mime.toLowerCase(Locale.US);
            this.kind = kindOf(this.mime, this.name);
        }
    }

    static String kindOf(String mime, String name) {
        String m = mime == null ? "" : mime.toLowerCase(Locale.US);
        String n = name == null ? "" : name.toLowerCase(Locale.US);
        if (m.startsWith("image/") || n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".webp") || n.endsWith(".gif")) return "image";
        if (m.equals("application/pdf") || n.endsWith(".pdf")) return "pdf";
        if (m.startsWith("text/") || n.endsWith(".txt") || n.endsWith(".md") || n.endsWith(".csv")) return "text";
        return "file";
    }

    static String attachPrompt(Attach a, String ownerNote) {
        String n = a == null || a.name.isEmpty() ? "a file" : a.name;
        String extra = ownerNote == null || ownerNote.trim().isEmpty() ? "" : "\nThe owner wrote: " + ownerNote.trim();
        if (a != null && "image".equals(a.kind)) return PHOTO_DESCRIBE + " The file is " + n + "." + extra;
        if (a != null && "pdf".equals(a.kind)) return "The owner attached a PDF (" + n + "). Use the extracted text. Scanned or encrypted PDFs have no text layer." + extra;
        return "The owner attached " + n + "." + extra;
    }

    static String ocrPrompt(String name) {
        return PHOTO_OCR + (name == null || name.isEmpty() ? "" : " The file is " + name + ".");
    }

    static String weatherUrl(String place) {
        String p = place == null ? "" : place.trim();
        if (p.isEmpty()) p = "current";
        return "https://wttr.in/" + encodePath(p) + "?format=3";
    }

    static String encodePath(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-' || c == '_' || c == '.' || c == '~') b.append(c);
            else if (c == ' ') b.append('+');
            else b.append('%').append(String.format(Locale.US, "%02X", (int) c & 0xff));
        }
        return b.toString();
    }

    static String geoUri(String place) {
        String p = place == null ? "" : place.trim();
        if (p.isEmpty()) return "geo:0,0?q=";
        if (p.matches("^-?\\d+(\\.\\d+)?,\\s*-?\\d+(\\.\\d+)?$")) return "geo:" + p.replace(" ", "") + "?q=" + p.replace(" ", "");
        return "geo:0,0?q=" + encodePath(p);
    }

    static String dialNumber(String raw) {
        if (raw == null) return "";
        String d = raw.replaceAll("[^+0-9]", "");
        if (d.startsWith("00")) d = "+" + d.substring(2);
        return d;
    }

    static String refuseDial(String number) {
        String d = dialNumber(number);
        if (d.length() < 3) return "That doesn't look like a phone number.";
        return null;
    }

    static String translatePrompt(String text, String language) {
        String lang = language == null || language.trim().isEmpty() ? "English" : language.trim();
        String t = text == null ? "" : text.trim();
        return "Translate the following into " + lang + ". Return only the translation, in plain sentences.\n\n" + t;
    }

    static String clipboardPrompt(String clip) {
        String t = clip == null ? "" : clip.trim();
        if (t.isEmpty()) return "The clipboard is empty.";
        if (SafetyPolicy.otpOrSecretNotice("", t) || HelperLogic.blockedScreen(t))
            return "The clipboard looks like a secret, a code or a payment. It was not sent to a brain.";
        return CLIPBOARD_ASK + "\n\n" + HelperLogic.scrub(t);
    }

    static boolean clipboardSafe(String clip) {
        if (clip == null || clip.trim().isEmpty()) return false;
        return !SafetyPolicy.otpOrSecretNotice("", clip) && !HelperLogic.blockedScreen(clip);
    }

    static String widgetLine(String botName, boolean locked) {
        if (locked) return "SourceBots is locked. Open the app and enter your code.";
        if (botName == null || botName.trim().isEmpty()) return WIDGET_EMPTY;
        return "Chat with " + botName.trim();
    }

    static String taskNotifyBody(String title, String botName, String status) {
        String t = title == null || title.trim().isEmpty() ? "A task" : title.trim();
        String b = botName == null || botName.trim().isEmpty() ? "a bot" : botName.trim();
        String st = status == null || status.trim().isEmpty() ? "To do" : status.trim();
        return t + " · " + b + " · " + st;
    }

    static String researchLine(String note, String source) {
        String n = note == null ? "" : note.replace('\n', ' ').trim();
        String s = source == null ? "" : source.replace('\n', ' ').trim();
        if (n.isEmpty()) return "";
        return s.isEmpty() ? n : n + " [" + s + "]";
    }

    static String pictureCard(String prompt) {
        String p = prompt == null ? "" : prompt.trim();
        if (p.isEmpty()) return "A picture prompt is empty.";
        return "Ask a Picture connection you added to make: " + p + " Hidden until you confirm. Helper and Hands never see generated pictures.";
    }

    static String videoCard(String prompt) {
        String p = prompt == null ? "" : prompt.trim();
        if (p.isEmpty()) return "A video prompt is empty.";
        return "Ask a Video connection you added to make: " + p + " The on-tablet clip tool still only zooms still photos.";
    }

    static String printLabel(String kind, String name) {
        String k = kind == null || kind.isEmpty() ? "page" : kind;
        String n = name == null || name.isEmpty() ? "SourceBots" : name;
        return "Print " + k + ": " + n;
    }

    static String assistantUtterance(String spoken) {
        String t = spoken == null ? "" : spoken.trim();
        return t.isEmpty() ? "The assistant button opened SourceBots." : t;
    }

    private static final Pattern PHONE = Pattern.compile("(?:\\+?\\d[\\d .()-]{6,}\\d)");

    static String firstPhone(String text) {
        if (text == null) return "";
        Matcher m = PHONE.matcher(text);
        return m.find() ? dialNumber(m.group()) : "";
    }

    static List<String> extraActionTypes() {
        List<String> t = new ArrayList<>();
        t.add("DIAL"); t.add("CONTACT"); t.add("MAP"); t.add("WEATHER"); t.add("TRANSLATE");
        t.add("CLIPBOARD"); t.add("PHOTO"); t.add("PRINT"); t.add("RESEARCH"); t.add("PICTURE"); t.add("VIDEO");
        return t;
    }
}
