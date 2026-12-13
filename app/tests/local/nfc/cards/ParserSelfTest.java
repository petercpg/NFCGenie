package local.nfc.cards;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONObject;

/** Synthetic fixtures only; run with Android's org.json implementation. */
public final class ParserSelfTest {
    private static int checks;
    private static void check(boolean condition, String message) throws Exception {
        if (!condition) throw new Exception(message);
        checks++;
    }
    private static void rejects(byte[] raw) throws Exception {
        try { new CardProfile(raw); } catch (Exception expected) { checks++; return; }
        throw new Exception("Invalid card was accepted");
    }
    private static byte[] bytes(JSONObject root) { return root.toString().getBytes(StandardCharsets.UTF_8); }
    public static void main(String[] args) throws Exception {
        JSONObject root = new JSONObject();
        root.put("name", "Synthetic test card");
        root.put("uid", "DE AD BE EF");
        root.put("sak", 8);
        root.put("extra", new JSONObject().put("synthetic", true));
        JSONArray blocks = new JSONArray();
        for (int i = 0; i < 64; i++) {
            JSONArray block = new JSONArray();
            for (int j = 0; j < 16; j++) block.put(0);
            blocks.put(block);
        }
        JSONArray first = blocks.getJSONArray(0);
        first.put(0, 0xDE); first.put(1, 0xAD); first.put(2, 0xBE); first.put(3, 0xEF); first.put(4, 0x22);
        root.put("data", blocks);
        byte[] raw = (" \n" + root.toString() + "\n").getBytes(StandardCharsets.UTF_8);
        CardProfile p = new CardProfile(raw);
        check(p.blockCount == 64 && p.dataBytes == 1024, "Expected all 64 blocks");
        check(p.uidHex.equals("DE AD BE EF"), "Wrong synthetic UID");
        check(Arrays.equals(raw, p.original), "Original JSON bytes changed");
        check(p.sha256.equals(CardProfile.hex(MessageDigest.getInstance("SHA-256").digest(raw))
                .replace(" ", "").toLowerCase(java.util.Locale.ROOT)), "Incorrect source hash");
        check(new JSONObject(new String(p.original, StandardCharsets.UTF_8))
                .getJSONObject("extra").getBoolean("synthetic"), "Extra metadata lost");
        rejects(new byte[0]);
        rejects("{\"uid\":\"AABBCC\",\"data\":[]}".getBytes(StandardCharsets.UTF_8));
        JSONObject broken = new JSONObject(root.toString());
        broken.getJSONArray("data").getJSONArray(0).put(0, 256); rejects(bytes(broken));
        broken = new JSONObject(root.toString());
        broken.getJSONArray("data").getJSONArray(1).put(0, 0.5); rejects(bytes(broken));
        broken = new JSONObject(root.toString()); broken.put("uid", "11223344"); rejects(bytes(broken));
        broken = new JSONObject(root.toString());
        broken.getJSONArray("data").put(1, new JSONArray("[0]")); rejects(bytes(broken));
        CardProfile manual = CardProfile.uidOnly("synthetic", CardProfile.parseUid("DE:AD:BE:EF"), 32, new byte[]{0,4});
        check(manual.uidHex.equals("DE AD BE EF") && manual.dataBytes == 0, "Manual UID recording failed");
        check(CardProfile.hex(CardProfile.parseUid("0xde-ad_be ef")).equals("DE AD BE EF"),
                "Manual UID separators failed");
        check(CardProfile.parseUid("01020304050607").length == 7, "7-byte UID failed");
        // Rename keeps the UID, the blocks and the extra fields.
        CardProfile renamed = new CardProfile(p.withName("Renamed card"));
        check(renamed.name.equals("Renamed card") && renamed.uidHex.equals(p.uidHex)
                && renamed.blockCount == 64, "Rename lost card data");
        check(new JSONObject(new String(renamed.original, StandardCharsets.UTF_8))
                .getJSONObject("extra").getBoolean("synthetic"), "Rename lost extra metadata");
        // Backup export and import keep names.
        java.util.List<CardProfile> all = java.util.Arrays.asList(renamed, manual);
        byte[] backup = CardBackup.exportBytes(all);
        check(CardBackup.isBackup(backup), "Backup not detected");
        check(!CardBackup.isBackup(raw), "Single card read as backup");
        int[] skipped = {0};
        java.util.List<CardProfile> restored = CardBackup.parse(backup, skipped);
        check(restored.size() == 2 && skipped[0] == 0, "Backup round trip count failed");
        check(restored.get(0).name.equals("Renamed card") && restored.get(1).name.equals("synthetic"),
                "Backup lost card names");
        check(restored.get(0).blockCount == 64, "Backup lost block data");
        // A bad card in a backup is skipped, not fatal.
        JSONObject mixed = new JSONObject(new String(backup, StandardCharsets.UTF_8));
        mixed.getJSONArray("cards").put(new JSONObject().put("uid", "ZZZZ"));
        skipped[0] = 0;
        check(CardBackup.parse(bytes(mixed), skipped).size() == 2 && skipped[0] == 1,
                "Bad backup card was not skipped");
        // Names with control or bidi characters are rejected, at parse and at rename.
        JSONObject badName = new JSONObject(root.toString());
        badName.put("name", "Door\nEmulation is stopped"); rejects(bytes(badName));
        badName.put("name", "Door\u202Etxt"); rejects(bytes(badName));
        badName.put("name", "Door\u2066x"); rejects(bytes(badName));
        try { p.withName("Bad\u0007name"); throw new Exception("Rename accepted a control character"); }
        catch (Exception expected) { checks++; }
        // Deeply nested JSON is rejected before the recursive parser runs.
        StringBuilder deep = new StringBuilder("{\"uid\":\"DEADBEEF\",\"extra\":");
        for (int i = 0; i < 100; i++) deep.append("{\"a\":");
        deep.append("1");
        for (int i = 0; i < 100; i++) deep.append("}");
        deep.append("}");
        rejects(deep.toString().getBytes(StandardCharsets.UTF_8));
        // Brackets inside strings do not count as nesting.
        JSONObject bracketName = new JSONObject(root.toString());
        bracketName.put("name", "{{{{[[[[");
        check(new CardProfile(bytes(bracketName)).name.equals("{{{{[[[["), "String brackets rejected");
        // A deep backup is rejected, not a stack overflow.
        StringBuilder deepBackup = new StringBuilder("{\"format\":\"nfcgenie-backup\",\"version\":1,\"cards\":[],\"extra\":");
        for (int i = 0; i < 100; i++) deepBackup.append("[");
        for (int i = 0; i < 100; i++) deepBackup.append("]");
        deepBackup.append("}");
        try {
            CardBackup.parse(deepBackup.toString().getBytes(StandardCharsets.UTF_8), new int[]{0});
            throw new Exception("Deep backup was accepted");
        } catch (Exception expected) { checks++; }
        System.out.println("PASS " + checks + " synthetic import/preservation/rejection checks");
    }
}
