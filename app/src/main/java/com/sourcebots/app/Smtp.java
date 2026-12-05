package com.sourcebots.app;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Base64;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;

import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/** Minimal SMTP sender: implicit TLS (465) or STARTTLS (587), AUTH PLAIN then LOGIN, plain-text UTF-8 mail. Pure Java. */
final class Smtp {
    private Smtp() {}

    static String send(String host, int port, boolean ssl, String user, String pass, String from, String to, String subject, String text) throws Exception {
        for (String v : new String[]{host, user, from, to, subject}) if (v != null && (v.indexOf('\r') >= 0 || v.indexOf('\n') >= 0)) throw new Exception("Line breaks aren't allowed in addresses or subject.");
        if (to == null || !to.contains("@")) throw new Exception("No valid \"to\" address.");
        if (from == null || from.isEmpty()) from = user;
        SSLSocketFactory f = (SSLSocketFactory) SSLSocketFactory.getDefault();
        Socket s;
        if (ssl) { s = f.createSocket(); s.connect(new InetSocketAddress(host, port), 15000); s = verify((SSLSocket) s, host); }
        else { s = new Socket(); s.connect(new InetSocketAddress(host, port), 15000); }
        s.setSoTimeout(30000);
        try {
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            OutputStream out = s.getOutputStream();
            expect(in, 220);
            cmd(out, "EHLO sourcebots.local"); String ehlo = expect(in, 250);
            if (!ssl) {
                if (!ehlo.toUpperCase(Locale.US).contains("STARTTLS")) throw new Exception("The server doesn't offer STARTTLS; refusing to send the password unencrypted.");
                cmd(out, "STARTTLS"); expect(in, 220);
                SSLSocket t = (SSLSocket) f.createSocket(s, host, port, true);
                s = verify(t, host);
                s.setSoTimeout(30000);
                in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                out = s.getOutputStream();
                cmd(out, "EHLO sourcebots.local"); expect(in, 250);
            }
            String b64 = Base64.getEncoder().encodeToString(("\0" + user + "\0" + pass).getBytes(StandardCharsets.UTF_8));
            cmd(out, "AUTH PLAIN " + b64);
            String r = read(in);
            if (!r.startsWith("235")) {
                cmd(out, "AUTH LOGIN"); expect(in, 334);
                cmd(out, Base64.getEncoder().encodeToString(user.getBytes(StandardCharsets.UTF_8))); expect(in, 334);
                cmd(out, Base64.getEncoder().encodeToString(pass.getBytes(StandardCharsets.UTF_8)));
                String r2 = read(in);
                if (!r2.startsWith("235")) throw new Exception("Login refused (" + first(r2) + "). For Gmail use an app password, not your normal password.");
            }
            cmd(out, "MAIL FROM:<" + from + ">"); expect(in, 250);
            for (String rc : to.split("[,;]")) if (!rc.trim().isEmpty()) { cmd(out, "RCPT TO:<" + rc.trim() + ">"); expect(in, 250, 251); }
            cmd(out, "DATA"); expect(in, 354);
            StringBuilder m = new StringBuilder();
            m.append("From: <").append(from).append(">\r\n").append("To: ").append(to).append("\r\n")
             .append("Subject: =?UTF-8?B?").append(Base64.getEncoder().encodeToString((subject == null ? "" : subject).getBytes(StandardCharsets.UTF_8))).append("?=\r\n")
             .append("Date: ").append(new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US).format(new Date())).append("\r\n")
             .append("Message-ID: <").append(UUID.randomUUID()).append("@sourcebots.local>\r\n")
             .append("MIME-Version: 1.0\r\nContent-Type: text/plain; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n");
            String body = Base64.getMimeEncoder(76, "\r\n".getBytes()).encodeToString((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
            m.append(body).append("\r\n.\r\n");
            out.write(m.toString().getBytes(StandardCharsets.UTF_8)); out.flush();
            String done = expect(in, 250);
            try { cmd(out, "QUIT"); } catch (Exception ignored) {}
            return "Sent (" + first(done) + ")";
        } finally { try { s.close(); } catch (Exception ignored) {} }
    }

    private static SSLSocket verify(SSLSocket t, String host) throws Exception {
        SSLParameters p = t.getSSLParameters();
        p.setEndpointIdentificationAlgorithm("HTTPS");
        t.setSSLParameters(p);
        t.startHandshake();
        return t;
    }

    private static void cmd(OutputStream out, String c) throws Exception { out.write((c + "\r\n").getBytes(StandardCharsets.UTF_8)); out.flush(); }

    private static String read(BufferedReader in) throws Exception {
        StringBuilder b = new StringBuilder();
        String line;
        while ((line = in.readLine()) != null) { b.append(line).append('\n'); if (line.length() < 4 || line.charAt(3) != '-') break; }
        if (b.length() == 0) throw new Exception("The mail server closed the connection.");
        return b.toString();
    }

    private static String expect(BufferedReader in, int... codes) throws Exception {
        String r = read(in);
        for (int c : codes) if (r.startsWith(String.valueOf(c))) return r;
        throw new Exception("Mail server said: " + first(r));
    }

    private static String first(String r) { String l = r.split("\n")[0].trim(); return l.length() > 160 ? l.substring(0, 160) : l; }
}
