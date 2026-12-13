# NFCGenie

NFCGenie is an Android app. It stores card profiles. It applies a saved UID to the phone NFC controller.

**Caution:** The app does UID emulation only. It does not do full MIFARE Classic emulation. It does not send sector data or keys to the NFC controller.

[English](#english) · [繁體中文](#繁體中文) · [Research notes / 研究紀錄](docs/RESEARCH.md) · [Changelog](CHANGELOG.md)

## English

### Scope

- This app is for Android phones.
- The app uses an OEM NFC interface. Not all phones have this interface.
- The app is not made for all phone models. It can fail on your phone.
- Use at your own risk.
- The app is known to work on a Pixel 9 Pro XL with Android 17. No other model is verified.
- The minimum SDK is 33. This does not mean that all Android 13+ phones can use the app.

### Functions

- Scan an NFC-A card. The app reads the UID only. It does not read Classic sectors.
- Type a UID by hand. Use 4, 7, or 10 bytes in hex. Spaces, colons, and hyphens are permitted.
- Import a card JSON file. The app keeps the file as it is, with block data and extra fields.
- Set a name for each card. Set the name at scan, at import, or at a later time.
- Export all cards to one JSON backup file. The backup keeps each card name.
- Import a JSON backup file. Bad cards in the backup are skipped. The app shows the count.
- Select a card and apply its UID. Stop the emulation to restore normal NFC.
- Leave the screen to restore normal NFC. Return to the screen and tap Enable to apply a card again.
- Import and save do not apply a card. The prior selection stays. Tap Enable for the new card.
- Card data stays in private app storage. The app has no Internet permission. Android backup is off.

**Note:** A saved dump is not a programmed card. Emulation applies the UID only, with the phone NFC-A and ISO-DEP parameters, for example SAK `0x20`. A reader that needs Classic SAK `0x08`, Crypto1 authentication, or sector data will not work.

### Build

You need JDK 17 or later, Python 3, Android SDK Platform 37.0, and Build Tools 37.0.0. Put `java`, `javac`, `jar`, and `keytool` on `PATH`.

```sh
python tools/build_app.py --sdk /path/to/Android/Sdk
```

Or set `ANDROID_SDK_ROOT` and run `python tools/build_app.py`. The output file is `output/app/nfcgenie.apk`.

- The script uses local SDK tools. It does not use Gradle. It does not download files.
- If Platform 37.0 or Build Tools 37.0.0 is not installed, the script uses the newest installed version.
- The script makes a dev signing key in `app/signing/`. Keep the key. A new key cannot update an old install.
- To sign with your own key, set `NFCGENIE_KEYSTORE`, `NFCGENIE_KEYSTORE_PASSWORD`, `NFCGENIE_KEY_ALIAS`, and `NFCGENIE_KEY_PASSWORD`.
- The build is not debuggable. For a local debug build, add `--debuggable`. Do not publish a debuggable build.
- The screen text is in English and Traditional Chinese. The phone language selects the text.
- App storage is private. The app does not encrypt card files.

### Install and use

```sh
adb install -r output/app/nfcgenie.apk
adb shell pm grant local.nfc.cards android.permission.WRITE_SECURE_SETTINGS
```

Do the grant one time for each install. Normal use does not need a cable or an ADB session.

1. Set NFC to on. Open **NFCGenie**.
2. Scan a card, type a UID, or import a JSON file. Set the card name.
3. Select the card. Tap **Enable selected card** (啟用所選卡片).
4. Keep the phone unlocked. Keep this screen in front. Put the phone near the reader.
5. Tap **Stop emulation and restore NFC** (停止模擬並復原 NFC) to stop.


**Caution:** A crash or a force-stop can stop the clean-up. If NFC stays in a bad state, set NFC to off, then set it to on. Use only card data that you have the right to use.

### Backup file

Use **匯出全部卡片（JSON 備份）** to export. Use **匯入 JSON 備份** to import. The same import button also accepts a single card JSON file.

```json
{
  "format": "nfcgenie-backup",
  "version": 1,
  "app": "NFCGenie",
  "exported_at": "2026-01-01T00:00:00Z",
  "cards": [
    { "name": "Front door", "uid": "DE AD BE EF", "sak": 32, "atqa": [0, 4], "ats": [], "data": [] }
  ]
}
```

See [examples/backup.json](examples/backup.json) and [examples/uid-only.json](examples/uid-only.json). The examples use synthetic data only.

**Caution:** A backup file can contain card data and keys. Keep the file in a safe place. Do not put a real backup in a public issue.

### Card JSON format

- `uid` is necessary. Use a hex string of 4, 7, or 10 bytes. Spaces and colons are permitted.
- `name`, `sak`, `atqa`, `ats`, `data`, and extra fields are optional. The app keeps them.
- `data` is an array of 256 blocks maximum. Each block has 16 integer bytes, `0` to `255`.
- For a 4-byte UID with block data, block 0 must hold the same UID and a correct XOR BCC.
- A card file must be 1 MiB maximum. A backup file must be 16 MiB maximum and hold 256 cards maximum.
- A valid import does not prove that a dump is complete or that a reader will accept it.

### CI and release

- `.github/workflows/build.yml` builds the APK on each push to `main` and on each pull request. It uses `ubuntu-latest` and JDK 25 LTS. Each action is pinned to a commit SHA. Dependabot proposes updates.
- `.github/workflows/release.yml` runs on a `v*` tag. The tag core version must match the `versionName` core in the manifest: `v1.1.0` and `v1.1.0-beta.1` both match `1.1.0`. Run `git config core.hooksPath .githooks` once per clone to check the tag before the push. A tag with `dev`, `beta`, `rc`, or `alpha` makes a pre-release. The job builds the APK, makes CycloneDX and SPDX SBOMs, and attests the build provenance and both SBOMs. It uploads the APK, the SBOMs, and a SHA-256 file to the GitHub release. It does not replace assets of a published release.
- To verify a release APK, run:

```sh
gh attestation verify NFCGenie-<version>.apk --repo petercpg/NFCGenie
```

- Attestation proves the source and the build. It does not prove that the app is safe or that it works on your phone.
- If the release secrets are not set, CI signs with a new dev key each time. That APK cannot update an old install. Set `NFCGENIE_KEYSTORE_BASE64`, `NFCGENIE_KEYSTORE_PASSWORD`, `NFCGENIE_KEY_ALIAS`, and `NFCGENIE_KEY_PASSWORD` to sign with a stable key.

### Parser check

Build the test APK with synthetic data:

```sh
python tools/build_app.py --sdk /path/to/Android/Sdk --include-tests
adb push output/app/nfcgenie-tests.apk /data/local/tmp/nfcgenie-tests.apk
adb shell 'CLASSPATH=/data/local/tmp/nfcgenie-tests.apk app_process /system/bin local.nfc.cards.ParserSelfTest'
```

The check covers parsing, name changes, backup export and import, and bad-data rejection. It does not test radio behavior.

## 繁體中文

### 範圍

- 本工具供 Android 手機使用。
- 工具使用手機廠商的 OEM NFC 介面。不是每支手機都有這個介面。
- 工具沒有針對所有機型開發。在你的手機上可能無法運作。
- 使用風險自負（use at your own risk）。
- 已知可在 Pixel 9 Pro XL／Android 17 上運作。其他機型未驗證。
- 最低 SDK 為 33。不代表所有 Android 13 以上手機都能用。

### 功能

- 感應 NFC-A 卡片，只讀 UID，不讀 Classic 扇區。
- 手動輸入 UID。接受 4、7、10 bytes 十六進位值，可用空格、冒號、連字號分隔。
- 匯入卡片 JSON，原樣保存，保留區塊資料與額外欄位。
- 每張卡片可設定名稱。感應或匯入時可設定，之後也可改名。
- 將全部卡片匯出成一份 JSON 備份，備份保留卡片名稱。
- 匯入 JSON 備份。格式錯誤的卡片會略過，畫面會顯示數量。
- 選擇卡片後套用 UID。停止模擬即復原 NFC。
- 離開畫面會復原 NFC。回到畫面後，按啟用重新套用卡片。
- 匯入與保存不會自動套用卡片。先前選取保持不變。新卡要按啟用才套用。
- 資料存在 App 私有空間。App 不要求網路權限，Android 備份已停用。

**注意：** 保存完整卡片檔案，不等於把扇區和金鑰寫入 NFC 晶片。目前只套用 UID，使用手機的 NFC-A／ISO-DEP 參數，例如 SAK `0x20`。需要 Classic SAK `0x08`、Crypto1 驗證或扇區內容的讀卡機無法使用。

### 建置

需要 JDK 17 以上、Python 3、Android SDK Platform 37.0、Build Tools 37.0.0。將 `java`、`javac`、`jar`、`keytool` 加入 `PATH`。

```sh
python tools/build_app.py --sdk /你的/Android/Sdk
adb install -r output/app/nfcgenie.apk
adb shell pm grant local.nfc.cards android.permission.WRITE_SECURE_SETTINGS
```

- 也可設定 `ANDROID_SDK_ROOT` 後直接執行建置。產物在 `output/app/nfcgenie.apk`。
- 腳本使用本機 SDK，不用 Gradle，不會自動下載檔案。
- 若未安裝 Platform 37.0 或 Build Tools 37.0.0，腳本改用已安裝的最新版本。
- 開發用簽章私鑰在 `app/signing/`。請保留。換一把鑰匙就無法覆蓋更新舊安裝。
- 要用自己的鑰匙簽章，設定 `NFCGENIE_KEYSTORE`、`NFCGENIE_KEYSTORE_PASSWORD`、`NFCGENIE_KEY_ALIAS`、`NFCGENIE_KEY_PASSWORD`。
- 建置預設不可偵錯。本機偵錯加 `--debuggable`。不要發布可偵錯的版本。卡片檔案未另外加密。
- 畫面文字有英文與繁體中文，依手機語言顯示。

### 使用

安裝後只需一次 ADB 授權。平常使用不必連接電腦。

1. 開啟手機 NFC，啟動 **NFCGenie**。
2. 感應卡片、手動輸入 UID，或匯入 JSON。設定卡片名稱。
3. 選擇卡片，按 **啟用所選卡片**。
4. 保持手機解鎖，停留在此畫面，靠近讀卡機。
5. 按 **停止模擬並復原 NFC** 停止。

若 App 當機或被強制停止，清理可能無法完成。NFC 狀態異常時，手動關閉再開啟 NFC。只使用你有權使用的卡片資料。

### 備份

用 **匯出全部卡片（JSON 備份）** 匯出，用 **匯入 JSON 備份** 匯入。同一個匯入入口也接受單張卡片 JSON。格式範例見上方英文段與 [examples/backup.json](examples/backup.json)。範例為合成資料。

備份檔可能含卡片資料與金鑰。請放在安全的位置。不要把真實備份附在公開 issue。

### 匯入格式

- `uid` 為必要欄位。接受 4、7、10 bytes 十六進位值，可用空格或冒號分隔。
- `name`、`sak`、`atqa`、`ats`、`data` 與額外欄位為選填，App 會保留。
- `data` 最多 256 個區塊，每塊 16 個 `0` 到 `255` 的整數。
- 四位元組 UID 且有區塊資料時，block 0 的 UID 與 XOR BCC 必須正確。
- 單張卡片檔上限 1 MiB。備份檔上限 16 MiB、最多 256 張卡片。
- 通過匯入檢查，不代表卡片內容完整，也不代表讀卡機會接受。

### CI 與發布

- `.github/workflows/build.yml` 在 push 到 `main` 與每個 pull request 時建置 APK。使用 `ubuntu-latest` 與 JDK 25 LTS。Action 釘 commit SHA，Dependabot 提出更新。
- `.github/workflows/release.yml` 在推送 `v*` tag 時執行。Tag 的核心版本必須跟 manifest 的 `versionName` 核心一致：`v1.1.0` 與 `v1.1.0-beta.1` 都符合 `1.1.0`。每個 clone 跑一次 `git config core.hooksPath .githooks`，push 前先在本機檢查。Tag 含 `dev`、`beta`、`rc`、`alpha` 時標記 pre-release。建置 APK，產生 CycloneDX 與 SPDX SBOM，對 build provenance 與兩個 SBOM 做 attestation，並將 APK、SBOM 與 SHA-256 檔上傳到 GitHub release。不覆蓋已發布 release 的資產。
- 驗證 release APK：`gh attestation verify NFCGenie-<version>.apk --repo petercpg/NFCGenie`
- Attestation 證明來源與建置過程。不證明 App 安全，也不證明可在你的手機運作。
- 未設定 release secrets 時，CI 每次用新的開發鑰匙簽章，該 APK 無法覆蓋更新舊安裝。要用固定鑰匙，設定 `NFCGENIE_KEYSTORE_BASE64`、`NFCGENIE_KEYSTORE_PASSWORD`、`NFCGENIE_KEY_ALIAS`、`NFCGENIE_KEY_PASSWORD`。

上方 **Parser check** 提供合成資料測試指令。檢查解析、改名、備份匯出與匯入、錯誤資料拒絕。不驗證無線感應。更多說明見[研究紀錄](docs/RESEARCH.md)。

## License / 授權

[MIT](LICENSE). MIFARE is a trademark of its owner. This is an independent project.
