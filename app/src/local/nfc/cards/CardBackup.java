package local.nfc.cards;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Backup file format. One JSON file holds all saved cards.
 * Each card keeps its name and all other fields.
 */
public final class CardBackup {
    public static final String FORMAT = "nfcgenie-backup";
    public static final int VERSION = 1;
    public static final int MAX_CARDS = 256;
    public static final int MAX_BYTES = 16 * 1024 * 1024;

    private CardBackup() {}

    public static byte[] exportBytes(List<CardProfile> cards) throws Exception {
        JSONObject root = new JSONObject();
        root.put("format", FORMAT);
        root.put("version", VERSION);
        root.put("app", "NFCGenie");
        root.put("exported_at", Instant.now().toString());
        JSONArray list = new JSONArray();
        for (CardProfile card : cards) {
            list.put(new JSONObject(new String(card.original, StandardCharsets.UTF_8)));
        }
        root.put("cards", list);
        return root.toString(2).getBytes(StandardCharsets.UTF_8);
    }

    /** True if the file is a backup file and not a single card file. */
    public static boolean isBackup(byte[] raw) {
        try {
            String text = new String(raw, StandardCharsets.UTF_8);
            CardProfile.checkJsonDepth(text);
            JSONObject root = new JSONObject(text);
            return FORMAT.equals(root.optString("format")) && root.has("cards");
        } catch (Exception error) {
            return false;
        }
    }

    /** Read a backup file. Return the valid cards. Count the bad cards in skipped[0]. */
    public static List<CardProfile> parse(byte[] raw, int[] skipped) throws Exception {
        if (raw.length == 0 || raw.length > MAX_BYTES) throw new Exception("備份檔案大小不正確");
        String text = new String(raw, StandardCharsets.UTF_8);
        CardProfile.checkJsonDepth(text);
        JSONObject root = new JSONObject(text);
        if (!FORMAT.equals(root.optString("format"))) throw new Exception("這不是 NFCGenie 備份檔案");
        int version = root.optInt("version", 0);
        if (version < 1 || version > VERSION) throw new Exception("不支援的備份版本：" + version);
        JSONArray list = root.optJSONArray("cards");
        if (list == null) throw new Exception("備份檔案沒有 cards 欄位");
        if (list.length() > MAX_CARDS) throw new Exception("備份內的卡片數量超過上限");
        List<CardProfile> cards = new ArrayList<>();
        for (int i = 0; i < list.length(); i++) {
            try {
                JSONObject item = list.getJSONObject(i);
                cards.add(new CardProfile(item.toString().getBytes(StandardCharsets.UTF_8)));
            } catch (Exception error) {
                if (skipped != null && skipped.length > 0) skipped[0]++;
            }
        }
        if (cards.isEmpty()) throw new Exception("備份檔案內沒有可用的卡片");
        return cards;
    }
}
