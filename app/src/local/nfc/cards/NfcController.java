package local.nfc.cards;

import android.content.Context;
import android.content.pm.PackageManager;
import android.nfc.NfcAdapter;

public final class NfcController {
    private final Context context;
    private final NfcAdapter adapter;
    public NfcController(Context context) {
        this.context = context;
        adapter = NfcAdapter.getDefaultAdapter(context);
    }
    public boolean permitted() {
        return context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED;
    }
    public NfcAdapter adapter() { return adapter; }
    public void applyUid(byte[] uid) throws Exception {
        if (!permitted()) throw new Exception("需要一次性 ADB 授權 WRITE_SECURE_SETTINGS");
        if (adapter == null || !adapter.isEnabled()) throw new Exception("請先開啟 NFC");
        // Keep the phone's validated ATQA, SAK and ISO-DEP parameters.
        Object extension = NfcAdapter.class.getMethod("getNfcOemExtension").invoke(adapter);
        int result = (Integer) extension.getClass().getMethod("emulateNfcTechnologyATag",
                boolean.class, byte.class, byte.class, byte.class, byte[].class, byte.class, byte[].class)
                .invoke(extension, true, (byte) 0x04, (byte) 0x00, (byte) 0x20, uid, (byte) 0x70, new byte[0]);
        if (result != 0) throw new Exception("NFC 系統介面回傳 " + result);
    }
    private int adapterState() throws Exception {
        return (Integer) NfcAdapter.class.getMethod("getAdapterState").invoke(adapter);
    }
    /**
     * Cycle NFC off and on to clear the applied UID.
     * Return false if NFC is off. The OEM config may still hold the UID.
     * The caller must keep the session marker in that case.
     */
    public boolean restore() throws Exception {
        if (adapter == null) return true;
        if (adapterState() == NfcAdapter.STATE_OFF) return false;
        if (!permitted()) throw new Exception("沒有 NFC 復原所需權限");
        if (!(Boolean) NfcAdapter.class.getMethod("disable", boolean.class).invoke(adapter, false)) throw new Exception("系統拒絕停止 NFC；請手動關閉再開啟 NFC");
        long until = android.os.SystemClock.elapsedRealtime() + 6000;
        while (adapterState() != NfcAdapter.STATE_OFF && android.os.SystemClock.elapsedRealtime() < until)
            Thread.sleep(80);
        if (adapterState() != NfcAdapter.STATE_OFF) throw new Exception("NFC 尚未停止；請手動關閉再開啟 NFC");
        if (!(Boolean) NfcAdapter.class.getMethod("enable").invoke(adapter)) throw new Exception("請在系統設定重新開啟 NFC");
        until = android.os.SystemClock.elapsedRealtime() + 6000;
        while (!adapter.isEnabled() && android.os.SystemClock.elapsedRealtime() < until) Thread.sleep(80);
        if (!adapter.isEnabled()) throw new Exception("請在系統設定重新開啟 NFC");
        return true;
    }
}
