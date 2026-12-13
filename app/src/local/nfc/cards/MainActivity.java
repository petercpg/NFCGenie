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
    // Document I/O runs apart. A slow provider must not block NFC restore.
    private final ExecutorService ioWorker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final AtomicInteger revision = new AtomicInteger();
    private volatile boolean foreground, destroyed, scanning, wanted, busy, pickerOpen, stopped;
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
        // Keep the card name and UID out of recents thumbnails and screenshots.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_SECURE);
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
        TextView sub = text(getString(R.string.subtitle), 14, MUTED, false);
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
        cardTitle = text(getString(R.string.no_card_saved), 20, TEXT, true);
        cardBox.addView(cardTitle);
        detail = text("", 14, MUTED, false);
        detail.setTypeface(Typeface.MONOSPACE);
        detail.setPadding(0, dp(6), 0, dp(6));
        cardBox.addView(detail);
        picker = new Spinner(this);
        picker.setBackground(panel(BG, PANEL_EDGE, 12));
        picker.setPadding(dp(12), dp(10), dp(12), dp(10));
        cardBox.addView(picker, new LinearLayout.LayoutParams(-1, -2));
        status = text(getString(R.string.status_choose_card), 15, ACCENT, false);
        status.setPadding(dp(4), dp(14), dp(4), 0);
        root.addView(status);

        LinearLayout use = section(root, getString(R.string.section_use));
        start = button(getString(R.string.btn_enable), 103, use, true, false);
        start.setOnClickListener(v -> {
            if (selected == null) { showStatus(getString(R.string.status_select_first)); return; }
            wanted = true; scanning = false; disableReader();
            prefs.edit().putBoolean("wanted", true).apply(); reconcile();
        });
        stop = button(getString(R.string.btn_stop), 104, use, false, false);
        stop.setOnClickListener(v -> {
            wanted = false; scanning = false; disableReader();
            prefs.edit().putBoolean("wanted", false).apply(); reconcile();
        });

        LinearLayout add = section(root, getString(R.string.section_add));
        scan = button(getString(R.string.btn_scan), 101, add, false, false);
        scan.setOnClickListener(v -> startScan());
        Button manual = button(getString(R.string.btn_manual), 102, add, false, false);
        manual.setOnClickListener(v -> manualInput());
        Button importer = button(getString(R.string.btn_import_card), 100, add, false, false);
        importer.setOnClickListener(v -> openJson());

        LinearLayout manage = section(root, getString(R.string.section_manage));
        Button rename = button(getString(R.string.btn_rename), 106, manage, false, false);
        rename.setOnClickListener(v -> renameSelected());
        Button export = button(getString(R.string.btn_export), 107, manage, false, false);
        export.setOnClickListener(v -> exportBackup());
        Button importBackup = button(getString(R.string.btn_import_backup), 108, manage, false, false);
        importBackup.setOnClickListener(v -> openJson());
        Button delete = button(getString(R.string.btn_delete), 105, manage, false, true);
        delete.setOnClickListener(v -> {
            CardProfile card = selected;
            if (card == null) return;
            new AlertDialog.Builder(this).setMessage(getString(R.string.delete_confirm, card.name))
                .setNegativeButton(R.string.btn_cancel, null).setPositiveButton(R.string.btn_delete_confirm, (dialog, which) -> {
                    wanted = false; prefs.edit().putBoolean("wanted", false).apply();
                    store.remove(card); reload(""); reconcile();
                }).show();
        });

        TextView note = text(getString(R.string.note_main), 13, MUTED, false);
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
            cardTitle.setText(R.string.no_card_saved);
            detail.setText(R.string.no_card_hint);
            return;
        }
        CardProfile c = selected;
        cardTitle.setText(c.name);
        String bytes = c.blockCount == 0 ? getString(R.string.card_uid_only)
                : getString(R.string.card_blocks, c.blockCount, c.dataBytes);
        detail.setText(getString(R.string.card_detail, c.uidHex, bytes, c.sha256.substring(0, 16)));
    }

    private void reload(String preferred) {
        cards = store.load();
        List<String> labels = new ArrayList<>();
        for (CardProfile card : cards) labels.add(card.label());
        if (labels.isEmpty()) labels.add(getString(R.string.no_card_recorded));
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
        super.onResume(); foreground = true; stopped = false;
        reconcile();
    }
    @Override public void onStop() {
        // A return from the background needs a new Enable tap. Another app
        // must not reapply the UID by a launch of this screen. The document
        // picker is a part of this screen flow. It keeps the state.
        if (!pickerOpen && wanted) {
            wanted = false;
            prefs.edit().putBoolean("wanted", false).apply();
        }
        stopped = true;
        super.onStop();
    }
    @Override public void onPause() {
        foreground = false;
        if (scanning) { scanning = false; disableReader(); }
        reconcile();
        super.onPause();
    }
    @Override public void onDestroy() {
        destroyed = true; worker.shutdown(); ioWorker.shutdown(); super.onDestroy();
    }

    private void reconcile() {
        if (controller == null || destroyed) return;
        final int token = revision.incrementAndGet();
        final CardProfile card = selected;
        final boolean enable = foreground && wanted && !scanning && card != null;
        if (enable && !controller.permitted()) {
            busy = false; updateButtons();
            showStatus(getString(R.string.status_need_grant));
            return;
        }
        busy = true; updateButtons();
        worker.execute(() -> {
            if (token != revision.get()) return;
            String message;
            boolean restored = false, restorePending = false;
            try {
                if (needsRecovery && !enable) {
                    // NFC off: restore() returns false. Keep the marker.
                    // The next launch with NFC on completes the cycle.
                    if (controller.restore()) {
                        needsRecovery = false; appliedUid = null; restored = true;
                        prefs.edit().putBoolean("sessionActive", false).commit();
                    } else restorePending = true;
                }
                if (enable) {
                    if (!card.uidHex.equals(appliedUid)) {
                        // Persist before the hardware call so an interrupted process can recover.
                        prefs.edit().putBoolean("sessionActive", true).commit();
                        needsRecovery = true;
                        controller.applyUid(card.uid);
                        appliedUid = card.uidHex; needsRecovery = false;
                    }
                    message = getString(R.string.status_emulating, card.name, card.uidHex);
                } else {
                    if (!restorePending && (appliedUid != null || prefs.getBoolean("sessionActive", false))) {
                        if (controller.restore()) {
                            appliedUid = null; needsRecovery = false; restored = true;
                            prefs.edit().putBoolean("sessionActive", false).commit();
                        } else restorePending = true;
                    }
                    message = scanning ? getString(R.string.status_tap_card)
                            : restorePending ? getString(R.string.status_nfc_off_pending)
                            : restored ? getString(R.string.status_stopped)
                            : getString(R.string.status_not_enabled);
                }
            } catch (Throwable error) {
                message = getString(R.string.status_failed, readable(error));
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

    /**
     * Reload after a save. Keep the prior selection and wanted state.
     * A new card must not apply its UID with no Enable tap.
     * With no prior selection, select the new card. wanted stays false.
     */
    private void reloadAfterSave(String savedFileName) {
        String prior = selected == null ? "" : selected.fileName;
        if (prior.isEmpty()) {
            wanted = false;
            prefs.edit().putBoolean("wanted", false).apply();
            reload(savedFileName);
        } else reload(prior);
    }

    /** Ask for a name, then save. The name goes into the card JSON. */
    private void askNameAndSave(CardProfile card, String title) {
        EditText name = field(getString(R.string.hint_card_name), card.name, false);
        name.setSelection(name.getText().length());
        new AlertDialog.Builder(this).setTitle(title)
            .setMessage(getString(R.string.dialog_uid, card.uidHex))
            .setView(name)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_save, (dialog, which) -> {
                try {
                    String value = name.getText().toString().trim();
                    byte[] bytes = value.isEmpty() || value.equals(card.name)
                            ? card.original : card.withName(value);
                    CardProfile saved = store.save(bytes);
                    reloadAfterSave(saved.fileName);
                    showStatus(getString(R.string.status_saved, saved.name, saved.uidHex));
                    reconcile();
                } catch (Exception error) { showStatus(getString(R.string.status_save_failed, readable(error))); }
            }).show();
    }

    private void renameSelected() {
        CardProfile card = selected;
        if (card == null) { showStatus(getString(R.string.status_select_card)); return; }
        EditText name = field(getString(R.string.hint_card_name), card.name, false);
        name.setSelection(name.getText().length());
        new AlertDialog.Builder(this).setTitle(R.string.title_rename)
            .setMessage(getString(R.string.dialog_uid, card.uidHex))
            .setView(name)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_save, (dialog, which) -> {
                try {
                    CardProfile saved = store.save(card.withName(name.getText().toString()));
                    if (!saved.fileName.equals(card.fileName)) store.remove(card);
                    reload(saved.fileName);
                    showStatus(getString(R.string.status_renamed, saved.name));
                    reconcile();
                } catch (Exception error) { showStatus(getString(R.string.status_save_failed, readable(error))); }
            }).show();
    }

    private void manualInput() {
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(20), dp(8), dp(20), 0);
        EditText name = field(getString(R.string.hint_name_optional), "", false);
        EditText uid = field(getString(R.string.hint_uid), "", true);
        fields.addView(name);
        fields.addView(uid);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.title_manual)
            .setMessage(R.string.manual_message)
            .setView(fields)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_save, null)
            .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            .setOnClickListener(v -> {
                try {
                    byte[] value = CardProfile.parseUid(uid.getText().toString());
                    String label = name.getText().toString().trim();
                    if (label.isEmpty()) label = getString(R.string.default_card_name, CardProfile.hex(value));
                    CardProfile card = CardProfile.uidOnly(label, value, 0x20, new byte[]{0, 4});
                    CardProfile saved = store.save(card.original);
                    dialog.dismiss();
                    reloadAfterSave(saved.fileName);
                    showStatus(getString(R.string.status_saved, saved.name, saved.uidHex));
                    reconcile();
                } catch (Exception error) {
                    uid.setError(readable(error));
                }
            }));
        dialog.show();
    }

    private void openJson() {
        pickerOpen = true;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, OPEN_JSON);
    }

    private void exportBackup() {
        if (cards.isEmpty()) { showStatus(getString(R.string.status_no_export)); return; }
        pickerOpen = true;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.setType("application/json");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.putExtra(Intent.EXTRA_TITLE, "nfcgenie-backup.json");
        startActivityForResult(intent, CREATE_BACKUP);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        pickerOpen = false;
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        if (request == CREATE_BACKUP) {
            final List<CardProfile> snapshot = new ArrayList<>(cards);
            showStatus(getString(R.string.status_exporting));
            ioWorker.execute(() -> {
                try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    if (out == null) throw new IOException(getString(R.string.error_open_file));
                    out.write(CardBackup.exportBytes(snapshot));
ui.post(() -> showStatus(getString(R.string.status_exported, snapshot.size())));
                } catch (Exception error) {
                    ui.post(() -> showStatus(getString(R.string.status_export_failed, readable(error))));
                }
            });
            return;
        }
        if (request != OPEN_JSON) return;
        showStatus(getString(R.string.status_importing));
        ioWorker.execute(() -> {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new IOException(getString(R.string.error_open_file));
                byte[] raw = CardStore.readLimited(in, CardBackup.MAX_BYTES);
                if (CardBackup.isBackup(raw)) {
                    int[] skipped = {0};
                    List<CardProfile> imported = CardBackup.parse(raw, skipped);
                    CardProfile last = null;
                    for (CardProfile card : imported) last = store.save(card.original);
                    final String lastFile = last == null ? "" : last.fileName;
                    final int count = imported.size();
                    final int bad = skipped[0];
                    ui.post(() -> {
                        if (destroyed) return;
                        reloadAfterSave(lastFile);
                        showStatus(bad > 0 ? getString(R.string.status_imported_skipped, count, bad)
                                : getString(R.string.status_imported, count));
                        reconcile();
                    });
                } else {
                    CardProfile card = new CardProfile(raw);
                    ui.post(() -> { if (!destroyed) askNameAndSave(card, getString(R.string.title_import_card)); });
                }
            } catch (Exception error) {
                ui.post(() -> showStatus(getString(R.string.status_import_failed, readable(error))));
            }
        });
    }

    private void disableReader() {
        try { if (controller.adapter() != null) controller.adapter().disableReaderMode(this); }
        catch (Exception error) { android.util.Log.w("NFCGenie", "Cannot disable reader mode", error); }
    }

    private void startScan() {
        if (controller.adapter() == null || !controller.adapter().isEnabled()) {
            showStatus(getString(R.string.status_nfc_on_first)); return;
        }
        scanning = true; reconcile();
        final int token = revision.get();
        worker.execute(() -> ui.post(() -> {
            if (!foreground || destroyed || !scanning || revision.get() != token) return;
            try {
                controller.adapter().enableReaderMode(this, this,
                    NfcAdapter.FLAG_READER_NFC_A | NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
                            | NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS, null);
                showStatus(getString(R.string.status_scan_hint));
            } catch (Exception error) { scanning = false; showStatus(readable(error)); updateButtons(); }
        }));
    }

    @Override public void onTagDiscovered(Tag tag) {
        if (!foreground || !scanning) return;
        try {
            NfcA a = NfcA.get(tag);
            byte[] uid = tag.getId().clone();
            CardProfile card = CardProfile.uidOnly(getString(R.string.default_card_name, CardProfile.hex(uid)), uid,
                    a == null ? 0x20 : a.getSak(), a == null ? new byte[]{0, 4} : a.getAtqa());
            ui.post(() -> {
                if (destroyed) return;
                scanning = false; disableReader(); updateButtons();
                askNameAndSave(card, getString(R.string.title_record_card));
            });
        } catch (Exception error) { ui.post(() -> showStatus(getString(R.string.status_record_failed, readable(error)))); }
    }
}
