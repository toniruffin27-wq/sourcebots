package com.sourcebots.app;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** v0.9.1: plain, persistent log of every autonomous action. Never stores secrets or message bodies. */
final class AutonomyLog {
    private AutonomyLog() {}
    static final int MAX_LINES = 300;

    static String line(long t, String action, String status, String detail) {
        SimpleDateFormat f = new SimpleDateFormat("MMM d, h:mm a", Locale.US);
        String d = AutonomyPolicy.safe(detail);
        return f.format(new Date(t)) + " \u00b7 " + (status == null ? "" : status.toUpperCase(Locale.US))
                + " \u00b7 " + AutonomyPolicy.safe(action) + (d.isEmpty() ? "" : " \u2014 " + d);
    }

    static synchronized void append(File dir, String action, String status, String detail, boolean ok) {
        try {
            File file = new File(dir, "autonomy.log");
            List<String> lines = readLines(file);
            lines.add(line(System.currentTimeMillis(), action, status, detail));
            while (lines.size() > MAX_LINES) lines.remove(0);
            StringBuilder b = new StringBuilder();
            for (String s : lines) b.append(s).append('\n');
            try (FileOutputStream out = new FileOutputStream(file, false)) { out.write(b.toString().getBytes(StandardCharsets.UTF_8)); }
        } catch (Exception ignored) {}
    }

    static synchronized String read(File dir) {
        List<String> lines = readLines(new File(dir, "autonomy.log"));
        if (lines.isEmpty()) return "No autonomous actions yet.";
        StringBuilder b = new StringBuilder();
        for (int i = lines.size() - 1; i >= 0; i--) b.append(lines.get(i)).append('\n');
        return b.toString().trim();
    }

    private static List<String> readLines(File file) {
        List<String> out = new ArrayList<>();
        try {
            if (!file.exists()) return out;
            byte[] buf = new byte[(int) Math.min(file.length(), 512 * 1024)];
            try (java.io.FileInputStream in = new java.io.FileInputStream(file)) {
                int got = 0; while (got < buf.length) { int n = in.read(buf, got, buf.length - got); if (n < 0) break; got += n; }
                String text = new String(buf, 0, got, StandardCharsets.UTF_8);
                for (String s : text.split("\n")) if (!s.trim().isEmpty()) out.add(s.trim());
            }
        } catch (Exception ignored) {}
        return out;
    }
}
