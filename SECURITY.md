# Security and privacy / 安全與隱私

Imported JSON is saved as it is in Android private app storage. It can contain credentials. The app does not encrypt these files. Builds are not debuggable. A local `--debuggable` build is for debug only. Do not publish it. Android backup is off. The screen blocks screenshots and recents thumbnails. Do not attach real dumps, keys, backups, logs, or screenshots with identifiers to public issues.

A backup export contains all saved cards, with names. Keep the backup file in a safe place. The app shows a warning at export. The file itself is plain JSON.

The repository uses a source allowlist in `.gitignore`. Local `output/`, `dist/`, card files, generated binaries, and signing keys are excluded. Check the staged files before you publish.

Release builds get CycloneDX and SPDX SBOMs and GitHub artifact attestations for build provenance and for both SBOMs. Verify a release APK with `gh attestation verify <apk> --repo petercpg/NFCGenie`. Attestation proves the source and the build. It does not prove that the app is safe.

Only UID emulation is implemented. Use card data that you have the right to use. If NFC stays in a bad state after a crash or a force-stop, set NFC to off, then set it to on.

本工具將匯入 JSON 原樣保存於 Android App 私有空間。檔案可能含有憑證。App 未另外加密檔案。建置預設不可偵錯。本機 `--debuggable` 版本只供偵錯，不要發布。Android 備份已停用。畫面阻擋截圖與最近使用縮圖。請勿在公開 issue 附上真實卡片、金鑰、備份、紀錄，或含識別資訊的截圖。

備份匯出包含全部已保存卡片與名稱。請將備份檔放在安全的位置。匯出時畫面會提醒。備份檔本身是明文 JSON。

`.gitignore` 僅允許指定原始碼與文件。本機 `output/`、`dist/`、卡片檔案、產物與簽章私鑰均排除。發布前請檢查暫存區檔案。

Release 建置會產生 CycloneDX 與 SPDX SBOM，並對 build provenance 與兩個 SBOM 做 GitHub artifact attestation。用 `gh attestation verify <apk> --repo petercpg/NFCGenie` 驗證。Attestation 證明來源與建置過程，不證明 App 安全。

目前僅實作 UID 模擬。只使用你有權使用的卡片資料。若當機或強制停止後 NFC 狀態異常，關閉再開啟 NFC。
