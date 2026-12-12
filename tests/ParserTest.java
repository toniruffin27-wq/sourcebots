package com.sourcebots.app;
import java.util.List;
/** Run: javac -d /tmp/pt app/src/main/java/com/sourcebots/app/Actions.java tests/ParserTest.java && java -cp /tmp/pt com.sourcebots.app.ParserTest */
public class ParserTest {
    static void eq(Object a, Object b, String n) { if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(n + ": got " + a + " want " + b); }
    public static void main(String[] a){
        String text = "Sure.\nACTION: MESSAGE | sms | Ana | Hi Ana, your order is ready\n- ACTION: INVOICE | 1001\n"
            + "ACTION: EMAIL | a@b.com | Hi | Hello there\nACTION: POST | Hello world\n"
            + "ACTION: BUY | Widget | Amazon | 12.00 | https://example.com/w\n"
            + "ACTION: DELETE | the Helper bot\nACTION: DO | Gmail | to=a@b.com; subject=Hi; text=Hello\nTASK: call Bob";
        List<String> lines = Actions.lines(text);
        eq(lines.size(), 7, "count");
        eq(Actions.title(Actions.fields(lines.get(2), 7)[0]), "Send email", "email title");
        eq(Actions.title(Actions.fields(lines.get(3), 7)[0]), "Post", "post title");
        eq(Actions.title(Actions.fields(lines.get(4), 7)[0]), "Buy", "buy title");
        eq(Actions.title(Actions.fields(lines.get(5), 7)[0]), "Delete", "delete title");
        eq(Actions.title(Actions.fields(lines.get(6), 7)[0]), "Do", "do title");
        String[] buy = Actions.fields(lines.get(4), 7);
        eq(buy[1], "Widget", "buy item");
        eq(buy[4], "https://example.com/w", "buy url");
        String[] email = Actions.fields(lines.get(2), 7);
        eq(email[1], "a@b.com", "to");
        eq(email[3], "Hello there", "body");
        // v0.8.5: an ACTION glued onto the end of a sentence still becomes a card; prose that only mentions ACTION does not
        List<String> g = Actions.lines("Sure, building your music app now. ACTION: APP_CREATE | Free Music | plays free songs\nAll done.ACTION: APP_CREATE | Two | second app\nI will use ACTION: BUY lines later.\nACTION: APP_BUILD | Sevz");
        eq(g.size(), 3, "glued count");
        eq(Actions.fields(g.get(0), 3)[0], "APP_CREATE", "glued type"); eq(Actions.fields(g.get(0), 3)[1], "Free Music", "glued name"); eq(Actions.fields(g.get(0), 3)[2], "plays free songs", "glued what");
        eq(Actions.fields(g.get(1), 3)[1], "Two", "glued no space");
        eq(g.get(2), "APP_BUILD | Sevz", "plain line still works");
        eq(Actions.lines("Use ACTION: lines to propose things.").size(), 0, "plain prose ignored");
        System.out.println("parser PASS " + lines);
    }
}
