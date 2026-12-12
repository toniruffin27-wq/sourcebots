package com.sourcebots.app;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
/**
 * v0.8.7: proves the adult/explicit picture and clip filter (ClipMaker) and strict safe search (kp=1) are byte-for-byte what v0.8.6 shipped.
 * ClipMaker uses Android classes, so this reads its source instead of loading it.
 * Run: javac -d /tmp/ut tests/FilterIntegrityTest.java && java -cp /tmp/ut com.sourcebots.app.FilterIntegrityTest
 */
public class FilterIntegrityTest {
    static int n = 0;
    static void has(String text, String part, String m) { n++; if (!text.contains(part)) throw new AssertionError(m + ": missing " + part); }
    public static void main(String[] x) throws Exception {
        String clip = new String(Files.readAllBytes(Paths.get("app/src/main/java/com/sourcebots/app/ClipMaker.java")), StandardCharsets.UTF_8);
        has(clip, "            \"\\\\b(porn\\\\w*|nsfw|nude\\\\w*|naked|nudity|topless|bottomless|sex|sexual\\\\w*|sexy|erotic\\\\w*|explicit|xxx|hentai|\"\n"
                + "            + \"genital\\\\w*|penis|vagina\\\\w*|nipple\\\\w*|boob\\\\w*|breasts|lingerie|stripper|strip\\\\s?tease|orgasm\\\\w*|fetish\\\\w*|onlyfans|undress\\\\w*)\\\\b\",\n"
                + "            Pattern.CASE_INSENSITIVE);", "ClipMaker ADULT pattern unchanged");
        has(clip, "static final String ADULT_REFUSAL = \"I can't make explicit or sexual pictures or clips. Try a different idea.\";", "ClipMaker refusal unchanged");
        has(clip, "static boolean adult(String prompt) { return prompt != null && ADULT.matcher(prompt).find(); }", "ClipMaker.adult unchanged");
        String main = new String(Files.readAllBytes(Paths.get("app/src/main/java/com/sourcebots/app/MainActivity.java")), StandardCharsets.UTF_8);
        has(main, "\"https://duckduckgo.com/?q=\" + e + \"&iax=images&ia=images&kp=1\" : \"https://html.duckduckgo.com/html/?q=\" + e + \"&kp=1\"", "strict safe search kp=1 on web and picture search");
        has(main, "\"https://duckduckgo.com/?kp=1\"", "browser home keeps kp=1");
        String policy = new String(Files.readAllBytes(Paths.get("app/src/main/java/com/sourcebots/app/BuildPolicy.java")), StandardCharsets.UTF_8);
        has(policy, "if (minorSexual(request)) return MINOR_REFUSAL;", "build requests: minor-safety refusal first");
        has(policy, "if (explicitSexual(request)) return ADULT_REFUSAL;", "build requests: explicit-sexual refusal");
        String ui = new String(Files.readAllBytes(Paths.get("app/src/main/java/com/sourcebots/app/BuildUi.java")), StandardCharsets.UTF_8);
        has(ui, "final String block = BuildPolicy.screen(request);", "every change/create request is screened before the AI sees it");
        has(ui, "if (why == null) why = BuildPolicy.screen(n + \"\\n\" + w);", "new apps are screened before a repo is made");
        System.out.println("FilterIntegrityTest PASS " + n + " checks");
    }
}
