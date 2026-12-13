# Research notes / 研究紀錄

## English

These notes describe the OEM NFC interface that the app uses. They do not prove support on other phones or firmware. Raw captures and real card records are not in this repository.

### UID interface

- The phone framework exposes `NfcAdapter.getNfcOemExtension()`.
- Its `emulateNfcTechnologyATag` method takes an enable flag, two SENS_RES bytes, a SAK byte, a UID byte array, a RATS configuration byte, and historical bytes.
- The app calls this interface after ADB grants `WRITE_SECURE_SETTINGS` one time.
- The app keeps the phone baseline parameters: SENS_RES `04 00`, SAK `20`, RATS configuration `70`, and empty historical bytes.
- The app does not replay the saved card SAK or ATQA.
- These constants and this interface depend on the phone and the firmware. A phone can lack the interface, or can refuse the call after the grant.
- The app calls the OEM methods by reflection. The repository needs no extracted framework file and no vendor binary.

**Caution:** An API return value of success does not prove that the controller accepted the configuration. Test with a real reader. A reader detection does not prove Classic authentication.

### Restoration

- The app serializes NFC operations. It records a pending session before it applies the UID.
- On stop or pause, the app sets NFC to off, then sets NFC to on.
- On return to the foreground, the app applies the enabled card again.
- A saved session marker starts recovery after an interrupted run.
- Android can kill an app with no lifecycle callback. If clean-up cannot run, set NFC to off and on by hand.
- A change of NFC state can interrupt other NFC work.

### Full MIFARE Classic limits

- Imported JSON is an archive in private app storage.
- The app does not send sectors or keys to an emulator back end.
- The app does not do Crypto1 authentication, Classic memory read or write, or value operations.
- Android `HostApduService` handles ISO-DEP APDUs. It does not give a raw Classic authentication and memory state machine. An HCE service alone does not close this gap.

### Evidence

- The app is known to work on a Pixel 9 Pro XL with Android 17.
- Synthetic parser tests cover block preservation, hashing, name changes, backup export and import, and bad-data rejection.
- Full Classic authentication, sector emulation, and broad device and UID-length support are not verified.

The helper `tools/decode_nfc_control.py` decodes one compressed `dumpsys nfc` NFCSNOOP format and extracts the latest successful NFC-A configuration response. Other firmware can use a different format. Captures can contain identifiers and unrelated NFC traffic. Treat captures as private.

## 繁體中文

本紀錄說明 App 使用的 OEM NFC 介面。不證明其他手機或韌體可支援。原始擷取紀錄與真實卡片資料不在本庫。

### UID 介面

- 手機 framework 提供 `NfcAdapter.getNfcOemExtension()`。
- 其 `emulateNfcTechnologyATag` 方法接受啟用旗標、兩個 SENS_RES 位元組、SAK、UID 陣列、RATS 設定與歷史位元組。
- App 經一次 ADB 授予 `WRITE_SECURE_SETTINGS` 後呼叫此介面。
- App 保留手機基準參數：SENS_RES `04 00`、SAK `20`、RATS 設定 `70`、空白歷史位元組。
- App 不照搬來源卡片的 SAK 與 ATQA。
- 這組常數與介面取決於手機與韌體。手機可能沒有介面，或授權後仍拒絕呼叫。
- App 以反射呼叫 OEM 方法。本庫不需手機 framework 檔案，也不需廠商二進位檔。

**注意：** API 回傳成功，不證明控制器已接受設定。請用真實讀卡機測試。讀卡機感應到，不等於完成 Classic 驗證。

### 復原機制

- App 依序執行 NFC 操作。套用 UID 前，先保存工作階段標記。
- 停止或離開畫面時，App 關閉 NFC，再開啟 NFC。
- 回到前景時，App 重新套用已啟用的卡片。
- 異常中斷後再次進入 App，會依標記嘗試復原。
- 系統可能直接終止程序，不執行生命週期回呼。清理無法執行時，手動關閉再開啟 NFC。
- 切換 NFC 狀態會中斷其他 NFC 工作。

### 完整 MIFARE Classic 的缺口

- 匯入 JSON 只存於 App 私有空間。
- App 不將區塊或金鑰送入模擬後端。
- App 不做 Crypto1 驗證、Classic 記憶體讀寫與 value operation。
- Android `HostApduService` 處理 ISO-DEP APDU。不提供原始 Classic 驗證與記憶體狀態機。只加 HCE Service 補不上這個缺口。

### 驗證範圍

- 已知可在 Pixel 9 Pro XL／Android 17 上運作。
- 合成資料測試涵蓋區塊保存、雜湊、改名、備份匯出與匯入、錯誤資料拒絕。
- 完整 Classic 驗證、扇區模擬、廣泛機型與 UID 長度支援，尚未驗證。

`tools/decode_nfc_control.py` 可解析一種壓縮 `dumpsys nfc` NFCSNOOP 格式，取出最新成功的 NFC-A 設定回應。其他韌體格式可能不同。擷取紀錄可能含卡號與其他 NFC 流量，請視為私人資料。
