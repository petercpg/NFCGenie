package local.nfc.cards;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.nfc.*;
import android.nfc.tech.NfcA;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class MainActivity extends Activity implements NfcAdapter.ReaderCallback {
    // Colours. Dark slate base, teal accent. Text stays off the cutout and system bars.
    private static final int BG = 0xFF0B1220;
    private static final int PANEL = 0xFF16213A;
    private static final int PANEL_EDGE = 0xFF26365C;
    private static final int TEXT = 0xFFF1F5F9;
    private static final int MUTED = 0xFF94A3B8;
    private static final int ACCENT = 0xFF2DD4BF;
    private static final int ACCENT_DARK = 0xFF04211C;
    private static final int DANGER = 0xFFF87171;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final AtomicInteger revision = new AtomicInteger();
    private volatile boolean foreground, destroyed, scanning, wanted, busy;
    private volatile CardProfile selected;
    private String appliedUid;
    private boolean needsRecovery;
    private SharedPreferences prefs;
    private CardStore store;
    private NfcController controller;
    private Spinner picker;
    private TextView status, detail, cardTitle;
    private Button start, stop, scan;
    private List<CardProfile> cards = new ArrayList<>();
    private static final int OPEN_JSON = 10;
    private static final int CREATE_BACKUP = 11;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("state", MODE_PRIVATE);
        wanted = prefs.getBoolean("wanted", false);
        needsRecovery = prefs.getBoolean("sessionActive", false);
        controller = new NfcController(this);
        try { store = new CardStore(this); } catch (IOException e) { throw new RuntimeException(e); }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        // Draw edge to edge, then pad the content clear of the bars and the camera cutout.
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        buildUi();
        reload(prefs.getString("selected", ""));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable panel(int fill, int edge, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        if (edge != 0) d.setStroke(dp(1), edge);
        return d;
    }

    private TextView text(String value, int size, int colour, boolean bold) {
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(size);
        v.setTextColor(colour);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }

    private Button button(String label, int id, LinearLayout parent, boolean primary, boolean danger) {
        Button v = new Button(this);
        v.setText(label);
        v.setId(id);
        v.setAllCaps(false);
        v.setTextSize(15);
        v.setTextColor(primary ? ACCENT_DARK : danger ? DANGER : TEXT);
        v.setBackground(panel(primary ? ACCENT : PANEL, primary ? 0 : PANEL_EDGE, 14));
        v.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        parent.addView(v, lp);
        return v;
    }

    private LinearLayout section(LinearLayout root, String title) {
        TextView head = text(title, 13, ACCENT, true);
        head.setPadding(dp(4), dp(20), dp(4), dp(2));
        head.setLetterSpacing(0.12f);
        root.addView(head);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        root.addView(box);
        return box;
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        final int base = dp(20);
        root.setPadding(base, base, base, base);
        scroll.addView(root, new ScrollView.LayoutParams(-1, -2));
        // Keep all text clear of the status bar, navigation bar and display cutout.
        // This matters on the Pixel 9 Pro XL, where the camera sits in the top bar area.
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            root.setPadding(base + bars.left, base + bars.top, base + bars.right, base + bars.bottom);
            return WindowInsets.CONSUMED;
        });

        root.addView(text("NFCGenie", 30, TEXT, true));
        TextView sub = text("UID 模擬工具。只套用 UID，不模擬完整 MIFARE Classic。", 14, MUTED, false);
        sub.setPadding(0, dp(4), 0, dp(4));
        root.addView(sub);

        // Selected card panel.
        LinearLayout cardBox = new LinearLayout(this);
        cardBox.setOrientation(LinearLayout.VERTICAL);
        cardBox.setBackground(panel(PANEL, PANEL_EDGE, 18));
        cardBox.setPadding(dp(18), dp(16), dp(18), dp(16));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
        cardLp.topMargin = dp(14);
        root.addView(cardBox, cardLp);
        cardTitle = text("尚未保存卡片", 20, TEXT, true);
        cardBox.addView(cardTitle);
        detail = text("", 14, MUTED, false);
        detail.setTypeface(Typeface.MONOSPACE);
        detail.setPadding(0, dp(6), 0, dp(6));
        cardBox.addView(detail);
        picker = new Spinner(this);
        picker.setBackground(panel(BG, PANEL_EDGE, 12));
        picker.setPadding(dp(12), dp(10), dp(12), dp(10));
        cardBox.addView(picker, new LinearLayout.LayoutParams(-1, -2));
        status = text("選擇或錄入一張卡片", 15, ACCENT, false);
        status.setPadding(dp(4), dp(14), dp(4), 0);
        root.addView(status);

        LinearLayout use = section(root, "使用");
        start = button("啟用所選卡片", 103, use, true, false);
        start.setOnClickListener(v -> {
            if (selected == null) { showStatus("請先錄入或選擇卡片"); return; }
            wanted = true; scanning = false; disableReader();
            prefs.edit().putBoolean("wanted", true).apply(); reconcile();
        });
        stop = button("停止模擬並復原 NFC", 104, use, false, false);
        stop.setOnClickListener(v -> {
            wanted = false; scanning = false; disableReader();
            prefs.edit().putBoolean("wanted", false).apply(); reconcile();
        });

        LinearLayout add = section(root, "新增卡片");
        scan = button("感應錄入（只讀 UID）", 101, add, false, false);
        scan.setOnClickListener(v -> startScan());
        Button manual = button("手動輸入 UID", 102, add, false, false);
        manual.setOnClickListener(v -> manualInput());
        Button importer = button("匯入卡片 JSON", 100, add, false, false);
        importer.setOnClickListener(v -> openJson());

        LinearLayout manage = section(root, "管理");
        Button rename = button("設定卡片名稱", 106, manage, false, false);
        rename.setOnClickListener(v -> renameSelected());
        Button export = button("匯出全部卡片（JSON 備份）", 107, manage, false, false);
        export.setOnClickListener(v -> exportBackup());
        Button importBackup = button("匯入 JSON 備份", 108, manage, false, false);
        importBackup.setOnClickListener(v -> openJson());
        Button delete = button("刪除所選卡片", 105, manage, false, true);
        delete.setOnClickListener(v -> {
            CardProfile card = selected;
            if (card == null) return;
            new AlertDialog.Builder(this).setMessage("刪除「" + card.name + "」？")
                .setNegativeButton("取消", null).setPositiveButton("刪除", (dialog, which) -> {
                    wanted = false; prefs.edit().putBoolean("wanted", false).apply();
                    store.remove(card); reload(""); reconcile();
                }).show();
        });

        TextView note = text("保持此畫面開啟。離開畫面時復原 NFC。回到畫面時，重新啟用你已開啟的卡片。"
                + "\n備份檔含卡片資料。請放在安全的位置。", 13, MUTED, false);
        note.setPadding(dp(4), dp(22), dp(4), dp(8));
        root.addView(note);

        picker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onNothingSelected(AdapterView<?> parent) {}
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                selected = cards.isEmpty() ? null : cards.get(position);
                prefs.edit().putString("selected", selected == null ? "" : selected.fileName).apply();
                describeCard();
                if (foreground && !scanning) reconcile();
            }
        });
        setContentView(scroll);
        scroll.requestApplyInsets();
    }

    private void showStatus(String value) {
        if (!destroyed) status.setText(value);
    }

    private void describeCard() {
        if (selected == null) {
            cardTitle.setText("尚未保存卡片");
            detail.setText("感應、手動輸入或匯入 JSON 來新增。");
            return;
        }
        CardProfile c = selected;
        cardTitle.setText(c.name);
        String bytes = c.blockCount == 0 ? "只有識別資料，未讀取扇區"
                : c.blockCount + " blocks / " + c.dataBytes + " bytes 已保存";
        detail.setText("UID  " + c.uidHex + "\n" + bytes + "\nSHA-256  " + c.sha256.substring(0, 16)
                + "\n啟用時只套用 UID。區塊資料不會寫入 NFC 晶片。");
    }

    private void reload(String preferred) {
        cards = store.load();
        List<String> labels = new ArrayList<>();
        for (CardProfile card : cards) labels.add(card.label());
        if (labels.isEmpty()) labels.add("尚未錄入卡片");
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        picker.setAdapter(adapter);
        int index = 0;
        for (int i = 0; i < cards.size(); i++) if (cards.get(i).fileName.equals(preferred)) index = i;
        selected = cards.isEmpty() ? null : cards.get(index);
        prefs.edit().putString("selected", selected == null ? "" : selected.fileName).apply();
        picker.setSelection(index);
        describeCard();
        updateButtons();
    }

    @Override public void onResume() {
        super.onResume(); foreground = true;
        reconcile();
    }
    @Override public void onPause() {
        foreground = false;
        if (scanning) { scanning = false; disableReader(); }
        reconcile();
        super.onPause();
    }
    @Override public void onDestroy() {
        destroyed = true; worker.shutdown(); super.onDestroy();
    }

    private void reconcile() {
        if (controller == null || destroyed) return;
        final int token = revision.incrementAndGet();
        final CardProfile card = selected;
        final boolean enable = foreground && wanted && !scanning && card != null;
        if (enable && !controller.permitted()) {
            busy = false; updateButtons();
            showStatus("需要一次性 ADB 授權：\nadb shell pm grant local.nfc.cards android.permission.WRITE_SECURE_SETTINGS");
            return;
        }
        busy = true; updateButtons();
        worker.execute(() -> {
            if (token != revision.get()) return;
            String message;
            boolean restored = false;
            try {
                if (needsRecovery) {
                    controller.restore();
                    needsRecovery = false; appliedUid = null;
                    prefs.edit().putBoolean("sessionActive", false).commit();
                }
                if (enable) {
                    if (!card.uidHex.equals(appliedUid)) {
                        // Persist before the hardware call so an interrupted process can recover.
                        prefs.edit().putBoolean("sessionActive", true).commit();
                        needsRecovery = true;
                        controller.applyUid(card.uid);
                        appliedUid = card.uidHex; needsRecovery = false;
                    }
                    message = "UID 模擬中：" + card.name + "（" + card.uidHex + "）\n保持本畫面開啟，靠近讀卡機。";
                } else {
                    if (appliedUid != null || prefs.getBoolean("sessionActive", false)) {
                        controller.restore(); appliedUid = null; needsRecovery = false; restored = true;
                        prefs.edit().putBoolean("sessionActive", false).commit();
                    }
                    message = scanning ? "將卡片靠近手機背部" : restored ? "模擬已停止，NFC 已復原" : "模擬未啟用";
                }
            } catch (Throwable error) {
                message = "操作失敗：" + readable(error);
                android.util.Log.e("NFCGenie", "NFC operation failed", error);
            }
            final String finalMessage = message;
            ui.post(() -> {
                if (destroyed || token != revision.get()) return;
                busy = false; updateButtons(); showStatus(finalMessage);
            });
        });
    }

    private void updateButtons() {
        if (destroyed || start == null) return;
        start.setEnabled(!busy && selected != null);
        stop.setEnabled(!busy);
        scan.setEnabled(!busy && !scanning);
    }

    private static String readable(Throwable t) {
        if (t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null) t = t.getCause();
        return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
    }

    private EditText field(String hint, String value, boolean mono) {
        EditText v = new EditText(this);
        v.setHint(hint);
        v.setText(value);
        v.setSingleLine(true);
        if (mono) {
            v.setTypeface(Typeface.MONOSPACE);
            v.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        }
        return v;
    }

    /** Ask for a name, then save. The name goes into the card JSON. */
    private void askNameAndSave(CardProfile card, String title) {
        EditText name = field("卡片名稱", card.name, false);
        name.setSelection(name.getText().length());
        new AlertDialog.Builder(this).setTitle(title)
            .setMessage("UID " + card.uidHex)
            .setView(name)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存", (dialog, which) -> {
                try {
                    String value = name.getText().toString().trim();
                    byte[] bytes = value.isEmpty() || value.equals(card.name)
                            ? card.original : card.withName(value);
                    CardProfile saved = store.save(bytes);
                    reload(saved.fileName);
                    showStatus("已保存：" + saved.name + "（" + saved.uidHex + "）");
                    reconcile();
                } catch (Exception error) { showStatus("保存失敗：" + readable(error)); }
            }).show();
    }

    private void renameSelected() {
        CardProfile card = selected;
        if (card == null) { showStatus("請先選擇卡片"); return; }
        EditText name = field("卡片名稱", card.name, false);
        name.setSelection(name.getText().length());
        new AlertDialog.Builder(this).setTitle("設定卡片名稱")
            .setMessage("UID " + card.uidHex)
            .setView(name)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存", (dialog, which) -> {
                try {
                    CardProfile saved = store.save(card.withName(name.getText().toString()));
                    if (!saved.fileName.equals(card.fileName)) store.remove(card);
                    reload(saved.fileName);
                    showStatus("名稱已更新：" + saved.name);
                    reconcile();
                } catch (Exception error) { showStatus("保存失敗：" + readable(error)); }
            }).show();
    }

    private void manualInput() {
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(20), dp(8), dp(20), 0);
        EditText name = field("名稱（可空白）", "", false);
        EditText uid = field("UID，例如 DE AD BE EF", "", true);
        fields.addView(name);
        fields.addView(uid);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("手動輸入 UID")
            .setMessage("輸入 4、7 或 10 bytes 的十六進位 UID。可用空格、冒號或連字號分隔。")
            .setView(fields)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存", null)
            .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            .setOnClickListener(v -> {
                try {
                    byte[] value = CardProfile.parseUid(uid.getText().toString());
                    String label = name.getText().toString().trim();
                    if (label.isEmpty()) label = "卡片 " + CardProfile.hex(value);
                    CardProfile card = CardProfile.uidOnly(label, value, 0x20, new byte[]{0, 4});
                    CardProfile saved = store.save(card.original);
                    dialog.dismiss();
                    reload(saved.fileName);
                    showStatus("已保存：" + saved.name + "（" + saved.uidHex + "）");
                    reconcile();
                } catch (Exception error) {
                    uid.setError(readable(error));
                }
            }));
        dialog.show();
    }

    private void openJson() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, OPEN_JSON);
    }

    private void exportBackup() {
        if (cards.isEmpty()) { showStatus("沒有卡片可匯出"); return; }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.setType("application/json");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.putExtra(Intent.EXTRA_TITLE, "nfcgenie-backup.json");
        startActivityForResult(intent, CREATE_BACKUP);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        if (request == CREATE_BACKUP) {
            final List<CardProfile> snapshot = new ArrayList<>(cards);
            showStatus("正在匯出備份…");
            worker.execute(() -> {
                try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    if (out == null) throw new IOException("無法開啟檔案");
                    out.write(CardBackup.exportBytes(snapshot));
                    ui.post(() -> showStatus("已匯出 " + snapshot.size() + " 張卡片。"
                            + "\n備份檔含卡片資料，請放在安全的位置。"));
                } catch (Exception error) {
                    ui.post(() -> showStatus("匯出失敗：" + readable(error)));
                }
            });
            return;
        }
        if (request != OPEN_JSON) return;
        showStatus("正在匯入並檢查 JSON…");
        worker.execute(() -> {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new IOException("無法開啟檔案");
                byte[] raw = CardStore.readLimited(in, CardBackup.MAX_BYTES);
                if (CardBackup.isBackup(raw)) {
                    int[] skipped = {0};
                    List<CardProfile> imported = CardBackup.parse(raw, skipped);
                    CardProfile last = null;
                    for (CardProfile card : imported) last = store.save(card.original);
                    final CardProfile preferred = last;
                    final int count = imported.size();
                    final int bad = skipped[0];
                    ui.post(() -> {
                        if (destroyed) return;
                        reload(preferred == null ? "" : preferred.fileName);
                        showStatus("已匯入備份：" + count + " 張卡片"
                                + (bad > 0 ? "，略過 " + bad + " 張格式錯誤的卡片" : ""));
                        reconcile();
                    });
                } else {
                    CardProfile card = new CardProfile(raw);
                    ui.post(() -> { if (!destroyed) askNameAndSave(card, "匯入卡片"); });
                }
            } catch (Exception error) {
                ui.post(() -> showStatus("匯入失敗：" + readable(error)));
            }
        });
    }

    private void disableReader() {
        try { if (controller.adapter() != null) controller.adapter().disableReaderMode(this); }
        catch (Exception error) { android.util.Log.w("NFCGenie", "Cannot disable reader mode", error); }
    }

    private void startScan() {
        if (controller.adapter() == null || !controller.adapter().isEnabled()) {
            showStatus("請先開啟 NFC"); return;
        }
        scanning = true; reconcile();
        final int token = revision.get();
        worker.execute(() -> ui.post(() -> {
            if (!foreground || destroyed || !scanning || revision.get() != token) return;
            try {
                controller.adapter().enableReaderMode(this, this,
                    NfcAdapter.FLAG_READER_NFC_A | NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
                            | NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS, null);
                showStatus("將卡片靠近手機背部。\n此模式只讀 UID，不讀 Classic 扇區。");
            } catch (Exception error) { scanning = false; showStatus(readable(error)); updateButtons(); }
        }));
    }

    @Override public void onTagDiscovered(Tag tag) {
        if (!foreground || !scanning) return;
        try {
            NfcA a = NfcA.get(tag);
            byte[] uid = tag.getId().clone();
            CardProfile card = CardProfile.uidOnly("卡片 " + CardProfile.hex(uid), uid,
                    a == null ? 0x20 : a.getSak(), a == null ? new byte[]{0, 4} : a.getAtqa());
            ui.post(() -> {
                if (destroyed) return;
                scanning = false; disableReader(); updateButtons();
                askNameAndSave(card, "錄入卡片");
            });
        } catch (Exception error) { ui.post(() -> showStatus("錄入失敗：" + readable(error))); }
    }
}
