package local.nfc.cards;

import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.util.*;

public final class CardStore {
    private final File directory;
    public CardStore(Context context) throws IOException {
        directory = new File(context.getFilesDir(), "cards");
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("無法建立卡片資料夾");
    }
    public List<CardProfile> load() {
        List<CardProfile> result = new ArrayList<>();
        File[] files = directory.listFiles();
        if (files == null) return result;
        Arrays.sort(files, new Comparator<File>() { public int compare(File a, File b) { return a.getName().compareTo(b.getName()); } });
        for (File file : files) {
            if (!file.getName().endsWith(".json")) continue;
            try (FileInputStream in = new FileInputStream(file)) {
                CardProfile card = new CardProfile(readLimited(in));
                card.fileName = file.getName();
                result.add(card);
            } catch (Exception error) { android.util.Log.w("NFCCards", "Unable to load saved card " + file.getName()); }
        }
        return result;
    }
    public CardProfile save(byte[] bytes) throws Exception {
        CardProfile card = new CardProfile(bytes);
        String name = card.sha256 + ".json";
        AtomicFile atomic = new AtomicFile(new File(directory, name));
        FileOutputStream stream = null;
        try {
            stream = atomic.startWrite(); stream.write(bytes); atomic.finishWrite(stream);
        } catch (IOException e) { if (stream != null) atomic.failWrite(stream); throw e; }
        card.fileName = name;
        return card;
    }
    public void remove(CardProfile card) {
        if (card.fileName != null) new AtomicFile(new File(directory, card.fileName)).delete();
    }
    public static byte[] readLimited(InputStream in) throws IOException {
        return readLimited(in, 1024 * 1024);
    }
    public static byte[] readLimited(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192]; int n;
        while ((n = in.read(chunk)) != -1) {
            if (out.size() + n > maxBytes) throw new IOException("檔案太大");
            out.write(chunk, 0, n);
        }
        return out.toByteArray();
    }
}
