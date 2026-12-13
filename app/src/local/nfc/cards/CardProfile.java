package local.nfc.cards;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.json.JSONArray;
import org.json.JSONObject;

public final class CardProfile {
    public final byte[] original, uid;
    public final String name, uidHex, sha256;
    public final int dataBytes, blockCount, sak;
    public String fileName;

    public CardProfile(byte[] raw) throws Exception {
        if (raw.length == 0 || raw.length > 1024 * 1024) throw new Exception("JSON 檔案大小不正確");
        String text = new String(raw, StandardCharsets.UTF_8);
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        checkJsonDepth(text);
        JSONObject json = new JSONObject(text);
        uid = parseUid(json.getString("uid"));
        uidHex = hex(uid);
        String rawName = json.optString("name", "").trim();
        checkName(rawName);
        name = rawName.isEmpty() ? uidHex : rawName;
        sak = json.optInt("sak", 0x20);
        if (sak < 0 || sak > 255) throw new Exception("SAK 不在位元組範圍內");
        JSONArray blocks = json.optJSONArray("data");
        int count = blocks == null ? 0 : blocks.length();
        if (count > 256) throw new Exception("區塊數超過支援的保存範圍");
        for (int i = 0; i < count; i++) {
            JSONArray row = blocks.getJSONArray(i);
            if (row.length() != 16) throw new Exception("第 " + i + " 個區塊不是 16 bytes");
            for (int j = 0; j < 16; j++) {
                Object value = row.get(j);
                if (!(value instanceof Number)) throw new Exception("區塊資料必須是整數");
                Number number = (Number) value;
                int n = number.intValue();
                if (n < 0 || n > 255 || number.doubleValue() != n) throw new Exception("區塊資料超出 byte 範圍");
            }
        }
        if (count > 0 && uid.length == 4) {
            JSONArray first = blocks.getJSONArray(0);
            int bcc = 0;
            for (int i = 0; i < 4; i++) {
                if (first.getInt(i) != (uid[i] & 255)) throw new Exception("JSON UID 與 block 0 不一致");
                bcc ^= uid[i] & 255;
            }
            if (first.getInt(4) != bcc) throw new Exception("block 0 的 UID 校驗值不正確");
        }
        blockCount = count;
        dataBytes = count * 16;
        original = raw.clone();
        sha256 = hexCompact(MessageDigest.getInstance("SHA-256").digest(raw));
    }

    public static CardProfile uidOnly(String name, byte[] uid, int sak, byte[] atqa) throws Exception {
        JSONObject json = new JSONObject();
        json.put("name", name);
        json.put("uid", hex(uid));
        json.put("sak", sak);
        JSONArray q = new JSONArray();
        for (byte b : atqa) q.put(b & 255);
        json.put("atqa", q);
        json.put("ats", new JSONArray());
        json.put("data", new JSONArray());
        json.put("source", "uid_only_scan_or_manual");
        return new CardProfile(json.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** Return new JSON bytes with a new name. Keep all other fields. */
    public byte[] withName(String newName) throws Exception {
        String trimmed = newName == null ? "" : newName.trim();
        if (trimmed.isEmpty()) throw new Exception("名稱不可空白");
        checkName(trimmed);
        JSONObject json = new JSONObject(new String(original, StandardCharsets.UTF_8));
        json.put("name", trimmed);
        return json.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Reject control and bidi characters in a card name. They can fake status text. */
    static void checkName(String name) throws Exception {
        if (name.length() > 120) throw new Exception("卡片名稱太長");
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 0x20 || c == 0x7F || (c >= 0x202A && c <= 0x202E)
                    || (c >= 0x2066 && c <= 0x2069))
                throw new Exception("卡片名稱含不允許的控制字元");
        }
    }

    /**
     * Reject JSON nested too deep. The org.json reader recurses per level.
     * A deep file can overflow the stack instead of a clean error.
     */
    static void checkJsonDepth(String text) throws Exception {
        int depth = 0;
        boolean inString = false, escaped = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') inString = false;
            } else if (c == '"') inString = true;
            else if (c == '{' || c == '[') {
                if (++depth > 64) throw new Exception("JSON 巢狀層級太深");
            } else if (c == '}' || c == ']') depth--;
        }
    }

    public static byte[] parseUid(String input) throws Exception {
        String s = input.trim().replaceAll("[\\s:_-]", "").toUpperCase(java.util.Locale.ROOT);
        if (s.startsWith("0X")) s = s.substring(2);
        if (!s.matches("[0-9A-F]+") || !(s.length() == 8 || s.length() == 14 || s.length() == 20))
            throw new Exception("UID 必須是 4、7 或 10 bytes 的十六進位卡號");
        byte[] uid = new byte[s.length() / 2];
        for (int i = 0; i < uid.length; i++) uid[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return uid;
    }

    public static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        for (byte b : bytes) { if (out.length() > 0) out.append(' '); out.append(String.format(java.util.Locale.ROOT, "%02X", b & 255)); }
        return out.toString();
    }
    private static String hexCompact(byte[] bytes) { return hex(bytes).replace(" ", "").toLowerCase(java.util.Locale.ROOT); }
    public String label() { return (name.isEmpty() ? uidHex : name) + " · " + uidHex; }
}
