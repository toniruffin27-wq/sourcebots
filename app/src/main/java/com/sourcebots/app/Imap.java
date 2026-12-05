package com.sourcebots.app;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/** Read-only Gmail inbox over IMAPS (imap.gmail.com:993) with an app password. Uses BODY.PEEK so nothing is marked read. */
final class Imap {
    private Imap() {}
    static final String HOST = "imap.gmail.com"; static final int PORT = 993;

    static final class Mail { int seq; String from = "", subject = "", date = ""; }

    private static final class Conn implements AutoCloseable {
        final SSLSocket s; final InputStream in; final OutputStream out; int tag = 0;
        Conn(String user, String pass) throws Exception {
            s = (SSLSocket) SSLSocketFactory.getDefault().createSocket(HOST, PORT);
            javax.net.ssl.SSLParameters sp = s.getSSLParameters(); sp.setEndpointIdentificationAlgorithm("HTTPS"); s.setSSLParameters(sp);
            s.setSoTimeout(30000); s.startHandshake();
            in = new BufferedInputStream(s.getInputStream()); out = s.getOutputStream();
            line();
            String r = cmd("LOGIN " + q(user) + " " + q(pass));
            if (!r.contains("OK")) throw new Exception("Gmail refused the login. Use an app password (myaccount.google.com/apppasswords), not your normal password.");
        }
        String line() throws Exception {
            ByteArrayOutputStream b = new ByteArrayOutputStream(); int c;
            while ((c = in.read()) != -1) { if (c == '\n') break; if (c != '\r') b.write(c); }
            if (c == -1 && b.size() == 0) throw new Exception("Gmail closed the connection.");
            return b.toString("UTF-8");
        }
        /** Sends a command; returns the whole response with literals inlined. */
        String cmd(String c) throws Exception {
            String t = "a" + (++tag);
            out.write((t + " " + c + "\r\n").getBytes(StandardCharsets.UTF_8)); out.flush();
            StringBuilder all = new StringBuilder();
            while (true) {
                String l = line();
                Matcher m = LIT.matcher(l);
                if (m.find()) {
                    int n = Integer.parseInt(m.group(1));
                    byte[] buf = new byte[n]; int got = 0;
                    while (got < n) { int k = in.read(buf, got, n - got); if (k < 0) break; got += k; }
                    all.append(l, 0, m.start()).append('\n').append(new String(buf, 0, got, StandardCharsets.ISO_8859_1));
                    continue;
                }
                all.append(l).append('\n');
                if (l.startsWith(t + " ")) { if (!l.startsWith(t + " OK")) throw new Exception("Gmail: " + l.substring(t.length() + 1)); return all.toString(); }
            }
        }
        @Override public void close() { try { cmd("LOGOUT"); } catch (Exception ignored) {} try { s.close(); } catch (Exception ignored) {} }
    }
    private static final Pattern LIT = Pattern.compile("\\{(\\d+)\\}$");

    /** Newest first, up to n messages from INBOX. */
    static List<Mail> recent(String user, String pass, int n) throws Exception {
        List<Mail> out = new ArrayList<>();
        try (Conn c = new Conn(user, pass)) {
            String sel = c.cmd("EXAMINE INBOX");
            Matcher m = Pattern.compile("\\* (\\d+) EXISTS").matcher(sel);
            int exists = m.find() ? Integer.parseInt(m.group(1)) : 0;
            if (exists == 0) return out;
            int from = Math.max(1, exists - n + 1);
            String r = c.cmd("FETCH " + from + ":" + exists + " (BODY.PEEK[HEADER.FIELDS (FROM SUBJECT DATE)])");
            for (String block : r.split("(?=\\* \\d+ FETCH)")) {
                Matcher s = Pattern.compile("^\\* (\\d+) FETCH").matcher(block);
                if (!s.find()) continue;
                Mail mail = new Mail(); mail.seq = Integer.parseInt(s.group(1));
                String h = new String(block.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8).replaceAll("\r?\n[ \t]+", " ");
                for (String l : h.split("\n")) {
                    String lo = l.toLowerCase(Locale.US);
                    if (lo.startsWith("from:")) mail.from = words(l.substring(5).trim());
                    else if (lo.startsWith("subject:")) mail.subject = words(l.substring(8).trim());
                    else if (lo.startsWith("date:")) mail.date = l.substring(5).trim();
                }
                out.add(0, mail);
            }
        }
        return out;
    }

    /** Readable text of one message: first text part, decoded (quoted-printable/base64), HTML tags stripped. */
    static String body(String user, String pass, int seq) throws Exception {
        try (Conn c = new Conn(user, pass)) {
            c.cmd("EXAMINE INBOX");
            String raw = c.cmd("FETCH " + seq + " (BODY.PEEK[]<0.200000>)");
            return readable(raw);
        }
    }

    static String readable(String raw) {
        String all = raw.replace("\r\n", "\n");
        String text = null;
        // find first text/plain part, else text/html
        for (String want : new String[]{"text/plain", "text/html"}) {
            Matcher m = Pattern.compile("(?is)content-type:\\s*" + Pattern.quote(want) + "[^\\n]*(?:\\n[ \\t][^\\n]*)*").matcher(all);
            if (!m.find()) continue;
            int start = m.start();
            int hdrEnd = all.indexOf("\n\n", start);
            if (hdrEnd < 0) continue;
            String hdr = all.substring(start, hdrEnd);
            int lineStart = all.lastIndexOf("\n--", start);
            String bnd = null;
            if (lineStart >= 0) { int e = all.indexOf('\n', lineStart + 1); bnd = all.substring(lineStart + 1, e).trim(); }
            int end = bnd != null && bnd.startsWith("--") ? all.indexOf("\n" + bnd, hdrEnd) : -1;
            String part = end > 0 ? all.substring(hdrEnd + 2, end) : all.substring(hdrEnd + 2);
            Matcher cs = Pattern.compile("(?i)charset=\"?([A-Za-z0-9_\\-]+)").matcher(hdr);
            String charset = cs.find() ? cs.group(1) : "UTF-8";
            String lo = hdr.toLowerCase(Locale.US);
            byte[] bytes = part.getBytes(StandardCharsets.ISO_8859_1);
            if (lo.contains("base64")) { try { bytes = android.util.Base64.decode(part.replaceAll("\\s", ""), android.util.Base64.DEFAULT); } catch (Exception ignored) {} }
            else if (lo.contains("quoted-printable")) bytes = qp(part);
            try { text = new String(bytes, Charset.forName(charset)); } catch (Exception e) { text = new String(bytes, StandardCharsets.UTF_8); }
            if (want.equals("text/html")) text = text.replaceAll("(?is)<(style|script)[^>]*>.*?</\\1>", "").replaceAll("(?i)<br\\s*/?>|</p>|</div>", "\n").replaceAll("<[^>]+>", "").replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&#39;", "'").replace("&quot;", "\"");
            break;
        }
        if (text == null) text = "(This message has no plain text part.)";
        text = text.replaceAll("[ \\t]+\\n", "\n").replaceAll("\\n{3,}", "\n\n").trim();
        return text.length() > 20000 ? text.substring(0, 20000) + "\n\u2026" : text;
    }

    static byte[] qp(String s) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = s.getBytes(StandardCharsets.ISO_8859_1);
        for (int i = 0; i < b.length; i++) {
            if (b[i] == '=' && i + 1 < b.length && b[i + 1] == '\n') { i++; continue; }
            if (b[i] == '=' && i + 2 < b.length) { try { o.write(Integer.parseInt(new String(b, i + 1, 2, StandardCharsets.US_ASCII), 16)); i += 2; continue; } catch (Exception ignored) {} }
            o.write(b[i]);
        }
        return o.toByteArray();
    }

    /** RFC 2047 encoded words in headers. */
    static String words(String s) {
        Matcher m = Pattern.compile("=\\?([^?]+)\\?([bBqQ])\\?([^?]*)\\?=").matcher(s);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String dec;
            try {
                byte[] b = m.group(2).equalsIgnoreCase("b") ? android.util.Base64.decode(m.group(3), android.util.Base64.DEFAULT) : qp(m.group(3).replace('_', ' '));
                dec = new String(b, Charset.forName(m.group(1)));
            } catch (Exception e) { dec = m.group(0); }
            m.appendReplacement(out, Matcher.quoteReplacement(dec));
        }
        m.appendTail(out);
        return out.toString().replaceAll("\\?=\\s+=\\?", "");
    }

    private static String q(String s) { return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""; }
}
