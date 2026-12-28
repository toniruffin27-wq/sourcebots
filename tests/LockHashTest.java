import java.nio.file.*; import java.security.MessageDigest; import java.util.regex.*;
/** Proves the shipped default hash in AppLock.java verifies 0110 and no other 4-digit code. Run: java tests/LockHashTest.java */
public class LockHashTest {
    static String sha(String s) throws Exception { StringBuilder b = new StringBuilder(); for (byte x : MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8"))) b.append(String.format("%02x", x)); return b.toString(); }
    public static void main(String[] a) throws Exception {
        String src = new String(Files.readAllBytes(Paths.get("app/src/main/java/com/sourcebots/app/AppLock.java")), "UTF-8");
        Matcher s = Pattern.compile("DEFAULT_SALT = \"([^\"]+)\"").matcher(src), h = Pattern.compile("DEFAULT_HASH = \"([0-9a-f]{64})\"").matcher(src);
        s.find(); h.find();
        String salt = s.group(1), hash = h.group(1);
        int matches = 0; String which = null;
        for (int i = 0; i < 10000; i++) { String c = String.format("%04d", i); if (sha(salt + c).equals(hash)) { matches++; which = c; } }
        for (String c : new String[]{"01100", "110", "1100", "011", "00110"}) if (sha(salt + c).equals(hash)) { matches++; which = c; }
        if (matches != 1 || !"0110".equals(which)) throw new AssertionError("default lock hash must match only 0110, got matches=" + matches + " code=" + which);
        System.out.println("LockHashTest PASS matches=" + matches + " code=" + which);
    }
}
