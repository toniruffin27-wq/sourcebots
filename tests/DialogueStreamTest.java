package com.sourcebots.app;
/** Needs org.json on the classpath (json-20240303.jar). */
public class DialogueStreamTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    public static void main(String[] x) {
        eq(DialogueStream.piece("data: {\"choices\":[{\"delta\":{\"content\":\"Hi\"}}]}"), "Hi", "delta text");
        eq(DialogueStream.piece("data: {\"choices\":[{\"delta\":{\"role\":\"assistant\"}}]}"), "null", "role-only delta");
        eq(DialogueStream.piece("data: {\"choices\":[{\"delta\":{\"content\":null}}]}"), "null", "null content");
        eq(DialogueStream.piece("data: {\"choices\":[]}"), "null", "no choices");
        eq(DialogueStream.piece("data: [DONE]"), DialogueStream.DONE, "done");
        eq(DialogueStream.piece(": OPENROUTER PROCESSING"), "null", "keep-alive comment");
        eq(DialogueStream.piece("data: {broken"), "null", "broken json ignored");
        System.out.println("DialogueStreamTest PASS (" + n + " checks)");
    }
}
