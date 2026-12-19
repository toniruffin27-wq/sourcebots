package com.sourcebots.app;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Inflater;

/**
 * v0.8.12 Priority 5: reads the text inside an attached PDF instead of listing it by name. Pure Java (tests/PdfTextTest).
 * Walks every stream object, inflates FlateDecode streams (zlib, raw deflate fallback) and reads plain ones, then decodes the
 * text-showing operators inside BT ... ET blocks: Tj, TJ (big negative kerning becomes a space), ' and ", with literal strings
 * (all escapes, octal, nesting) and hex strings (UTF-16BE when it starts with FE FF or is 2-byte text). Td / TD / T* / ET start
 * new lines. Image streams (DCTDecode, JPX, /Subtype /Image) are counted, so a scanned, image-only PDF is reported plainly as
 * needing OCR. Encrypted PDFs are reported as such. Fonts that use custom glyph codes without readable text are flagged too.
 */
public final class PdfText {
    private PdfText() {}
    public static final int MAX_CHARS = 200_000;

    public static final class Result {
        public String text = ""; public int pages, streams, textStreams, images; public boolean pdf, encrypted, imageOnly, unreadableFonts;
        /** What a bot is given for this attachment. */
        public String describe(String name, long bytes) {
            StringBuilder s = new StringBuilder("PDF ").append(name).append(", ").append(bytes).append(" bytes");
            if (pages > 0) s.append(", ").append(pages).append(pages == 1 ? " page" : " pages");
            s.append(".\n");
            if (!pdf) return s.append("This file does not start like a PDF, so no text was read.").toString();
            if (encrypted) return s.append("This PDF is encrypted (password protected), so its text can't be read without the password.").toString();
            if (!text.isEmpty()) {
                s.append("Text extracted from the PDF:\n").append(text);
                if (images > 0) s.append("\n(").append(images).append(images == 1 ? " picture" : " pictures").append(" in the PDF are not read; text inside pictures needs OCR.)");
                return s.toString();
            }
            if (imageOnly) return s.append("This looks like a scanned or image-only PDF (").append(images).append(images == 1 ? " picture" : " pictures").append(", no text layer). Reading it needs OCR, which SourceBots does not do on the tablet.").toString();
            if (unreadableFonts) return s.append("This PDF draws its text with custom font codes that don't map to readable letters, so no text could be read.").toString();
            return s.append("No readable text was found in this PDF.").toString();
        }
    }

    public static boolean isPdf(byte[] b) { return b != null && b.length >= 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-'; }

    private static final Pattern STREAM = Pattern.compile("stream\\r?\\n");
    private static final Pattern PAGE = Pattern.compile("/Type\\s*/Page(?![a-zA-Z])");

    public static Result extract(byte[] b) {
        Result r = new Result();
        r.pdf = isPdf(b); if (!r.pdf) return r;
        String all = new String(b, StandardCharsets.ISO_8859_1);   // 1 char per byte, so indexes match the bytes
        r.encrypted = all.contains("/Encrypt");
        Matcher pm = PAGE.matcher(all); while (pm.find()) r.pages++;
        StringBuilder out = new StringBuilder(); int garbled = 0;
        Matcher m = STREAM.matcher(all); int from = 0;
        while (m.find(from)) {
            int dataStart = m.end();
            int dictEnd = all.lastIndexOf(">>", m.start()); int objStart = all.lastIndexOf(" obj", m.start());
            String dict = dictEnd >= 0 && objStart >= 0 && objStart < dictEnd ? all.substring(objStart, dictEnd + 2) : (dictEnd >= 0 ? all.substring(Math.max(0, dictEnd - 400), dictEnd + 2) : "");
            int end = all.indexOf("endstream", dataStart); if (end < 0) break;
            int dataEnd = end; while (dataEnd > dataStart && (all.charAt(dataEnd - 1) == '\n' || all.charAt(dataEnd - 1) == '\r')) dataEnd--;
            from = end + 9; r.streams++;
            if (dict.contains("/Image") || dict.contains("/DCTDecode") || dict.contains("/JPXDecode") || dict.contains("/CCITTFax") || dict.contains("/JBIG2")) { r.images++; continue; }
            if (dict.contains("/XRef") || dict.contains("/ObjStm") || dict.contains("/FontFile") || dict.contains("/Length1") || dict.contains("/Metadata") || dict.contains("/ICCBased") || dict.contains("/N 3") || dict.contains("/N 4")) continue;
            byte[] data = new byte[dataEnd - dataStart]; System.arraycopy(b, dataStart, data, 0, data.length);
            if (dict.contains("/FlateDecode") || dict.contains("/Fl ") || dict.contains("/Fl]")) { data = inflate(data); if (data == null) continue; }
            else if (dict.contains("/Filter")) continue;   // LZW, ASCII85 and other filters are not decoded
            String content = new String(data, StandardCharsets.ISO_8859_1);
            if (!content.contains("BT")) continue;
            String t = showText(content);
            if (t.trim().isEmpty()) continue;
            if (!readable(t)) { garbled++; continue; }
            r.textStreams++; if (out.length() > 0) out.append('\n'); out.append(t.trim());
            if (out.length() > MAX_CHARS) break;
        }
        String text = out.toString().replaceAll("[ \\t]+\\n", "\n").replaceAll("\\n{3,}", "\n\n").trim();
        r.text = text.length() > MAX_CHARS ? text.substring(0, MAX_CHARS) + "\n[... PDF text cut at " + MAX_CHARS + " characters]" : text;
        r.unreadableFonts = r.text.isEmpty() && garbled > 0;
        r.imageOnly = r.text.isEmpty() && r.images > 0 && !r.encrypted;
        return r;
    }

    static byte[] inflate(byte[] d) {
        for (boolean nowrap : new boolean[]{false, true}) {
            Inflater inf = new Inflater(nowrap);
            try {
                inf.setInput(d); ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int guard = 0;
                while (!inf.finished() && guard++ < 100000) { int n = inf.inflate(buf); if (n == 0) { if (inf.needsInput() || inf.needsDictionary()) break; } o.write(buf, 0, n); if (o.size() > 50_000_000) break; }
                if (o.size() > 0) return o.toByteArray();
            } catch (Exception ignored) {} finally { inf.end(); }
        }
        return null;
    }

    /** True when most characters are letters, digits, punctuation or spaces (not glyph-code noise). */
    static boolean readable(String t) {
        int good = 0, all = 0;
        for (int i = 0; i < t.length(); i++) { char c = t.charAt(i); if (Character.isWhitespace(c)) continue; all++;
            if (Character.isLetterOrDigit(c) || ".,;:!?'\"()[]-_/&%$#@*+=<>\u2019\u2018\u201C\u201D\u2013\u2014\u2022\u20AC\u00A3".indexOf(c) >= 0) good++; }
        return all > 0 && good * 100 >= all * 80;
    }

    /** Text shown by the operators of one content stream. */
    static String showText(String c) {
        StringBuilder out = new StringBuilder(); StringBuilder pending = new StringBuilder();
        java.util.List<Object> ops = new java.util.ArrayList<>();   // operands since the last operator
        boolean inText = false; int i = 0, n = c.length();
        while (i < n) {
            char ch = c.charAt(i);
            if (ch == '%') { while (i < n && c.charAt(i) != '\n' && c.charAt(i) != '\r') i++; continue; }
            if (Character.isWhitespace(ch)) { i++; continue; }
            if (ch == '(') { int[] e = new int[1]; ops.add(literal(c, i, e)); i = e[0]; continue; }
            if (ch == '<' && i + 1 < n && c.charAt(i + 1) == '<') { int d = 1; i += 2; while (i < n && d > 0) { if (c.startsWith("<<", i)) { d++; i += 2; } else if (c.startsWith(">>", i)) { d--; i += 2; } else i++; } continue; }
            if (ch == '<') { int e = c.indexOf('>', i); if (e < 0) break; ops.add(hex(c.substring(i + 1, e))); i = e + 1; continue; }
            if (ch == '[') { java.util.List<Object> arr = new java.util.ArrayList<>(); i++;
                while (i < n && c.charAt(i) != ']') { char a = c.charAt(i);
                    if (a == '(') { int[] e = new int[1]; arr.add(literal(c, i, e)); i = e[0]; }
                    else if (a == '<') { int e = c.indexOf('>', i); if (e < 0) { i = n; break; } arr.add(hex(c.substring(i + 1, e))); i = e + 1; }
                    else if (a == '-' || a == '+' || a == '.' || Character.isDigit(a)) { int s = i; i++; while (i < n && (Character.isDigit(c.charAt(i)) || c.charAt(i) == '.')) i++; try { arr.add(Double.parseDouble(c.substring(s, i))); } catch (Exception ignored) {} }
                    else i++; }
                i++; ops.add(arr); continue; }
            if (ch == '/') { int s = i++; while (i < n && !Character.isWhitespace(c.charAt(i)) && "/[]()<>{}%".indexOf(c.charAt(i)) < 0) i++; ops.add(c.substring(s, i)); continue; }
            if (ch == '-' || ch == '+' || ch == '.' || Character.isDigit(ch)) { int s = i; i++; while (i < n && (Character.isDigit(c.charAt(i)) || c.charAt(i) == '.')) i++; try { ops.add(Double.parseDouble(c.substring(s, i))); } catch (Exception e) { ops.add(0d); } continue; }
            int s = i; while (i < n && !Character.isWhitespace(c.charAt(i)) && "/[]()<>{}%".indexOf(c.charAt(i)) < 0) i++;
            if (i == s) { i++; continue; }
            String op = c.substring(s, i);
            switch (op) {
                case "BT": inText = true; break;
                case "ET": inText = false; newline(out); break;
                case "Tj": if (inText && !ops.isEmpty() && ops.get(ops.size() - 1) instanceof String && !((String) ops.get(ops.size() - 1)).startsWith("/")) out.append((String) ops.get(ops.size() - 1)); break;
                case "'": case "\"": newline(out); if (!ops.isEmpty() && ops.get(ops.size() - 1) instanceof String) out.append((String) ops.get(ops.size() - 1)); break;
                case "TJ": if (!ops.isEmpty() && ops.get(ops.size() - 1) instanceof java.util.List) for (Object o : (java.util.List<?>) ops.get(ops.size() - 1)) {
                        if (o instanceof String) out.append((String) o); else if (o instanceof Double && (Double) o < -200 && out.length() > 0 && out.charAt(out.length() - 1) != ' ') out.append(' '); } break;
                case "Td": case "TD": if (ops.size() >= 2 && ops.get(ops.size() - 1) instanceof Double && Math.abs((Double) ops.get(ops.size() - 1)) > 0.01) newline(out);
                        else if (out.length() > 0 && out.charAt(out.length() - 1) != ' ' && out.charAt(out.length() - 1) != '\n') out.append(' '); break;
                case "T*": newline(out); break;
                case "Tm": newline(out); break;
                default: break;
            }
            ops.clear();
        }
        return out.toString();
    }
    private static void newline(StringBuilder o) { if (o.length() > 0 && o.charAt(o.length() - 1) != '\n') o.append('\n'); }

    /** A literal (string) starting at c[i] == '('. e[0] = index after the closing ')'. */
    static String literal(String c, int i, int[] e) {
        StringBuilder s = new StringBuilder(); int depth = 0, n = c.length(); i++;
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        while (i < n) {
            char ch = c.charAt(i);
            if (ch == '\\' && i + 1 < n) {
                char x = c.charAt(++i);
                switch (x) {
                    case 'n': raw.write('\n'); break; case 'r': raw.write('\r'); break; case 't': raw.write('\t'); break;
                    case 'b': raw.write('\b'); break; case 'f': raw.write('\f'); break;
                    case '\r': if (i + 1 < n && c.charAt(i + 1) == '\n') i++; break;
                    case '\n': break;
                    default:
                        if (x >= '0' && x <= '7') { int v = x - '0', k = 0; while (k < 2 && i + 1 < n && c.charAt(i + 1) >= '0' && c.charAt(i + 1) <= '7') { v = v * 8 + (c.charAt(++i) - '0'); k++; } raw.write(v & 0xFF); }
                        else raw.write(x & 0xFF);
                }
                i++; continue;
            }
            if (ch == '(') depth++;
            if (ch == ')') { if (depth == 0) { i++; break; } depth--; }
            raw.write(ch & 0xFF); i++;
        }
        e[0] = i;
        return decodeBytes(raw.toByteArray());
    }
    static String hex(String h) {
        String x = h.replaceAll("[^0-9A-Fa-f]", ""); if (x.length() % 2 == 1) x += "0";
        byte[] b = new byte[x.length() / 2]; for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(x.substring(2 * i, 2 * i + 2), 16);
        return decodeBytes(b);
    }
    /** UTF-16BE when marked (FE FF) or when every other byte is 0; otherwise PDFDocEncoding ~ Latin-1. */
    static String decodeBytes(byte[] b) {
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF) return new String(b, 2, b.length - 2, StandardCharsets.UTF_16BE);
        if (b.length >= 2 && b.length % 2 == 0) { boolean wide = true; for (int i = 0; i < b.length; i += 2) if (b[i] != 0) { wide = false; break; } if (wide) return new String(b, StandardCharsets.UTF_16BE); }
        return new String(b, StandardCharsets.ISO_8859_1);
    }
}
