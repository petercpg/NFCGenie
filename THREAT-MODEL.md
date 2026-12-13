# Threat model: NFCGenie
<!-- threat-model-format: 1 -->

Approved by the owner on 2026-12-13.

## System
NFCGenie is a single-user Android app. It stores NFC card profiles in private app storage and applies a saved UID through an OEM NFC interface. The owner installs it by APK and grants `WRITE_SECURE_SETTINGS` one time through ADB. It has no server, no account, and no Internet permission. Tests, examples, and the research notes do not ship in the APK. The build script and the GitHub workflows ship releases.

## Principals
- P1 Card and file supplier: a person or tool that gives the owner a card JSON file, a backup file, or a physical card to scan. Controls: file bytes, card name, UID, block data, extra fields, and the UID a scanned tag reports. Trusted for: nothing.
- P2 Nearby NFC reader or tag: equipment near the phone during scan or emulation. Controls: tag responses during scan, and read requests during emulation. Trusted for: nothing.
- P3 Other app on the phone: an installed app with normal Android permissions. Controls: intents it can send and files it can place in shared storage. Trusted for: nothing.
- P4 Release consumer: a person who downloads a release APK, SBOM, or checksum. Controls: nothing in the build. Trusted for: nothing.
- P5 Repository contributor and CI: a person who can open a pull request, and the GitHub Actions runners that build it. Controls: source and workflow input on a branch. Trusted for: proposing changes, not for release signing.
- P6 Phone owner: the user who holds the unlocked phone, selects cards, and grants the ADB permission. Controls: all local input. Trusted for: operating the app on their own phone.

## Assets
- A1 Saved card data: UIDs, names, block data, and any keys inside imported JSON. Disclosure can let another person clone or use a card.
- A2 Phone NFC state: normal NFC operation after emulation stops. A stuck or wrong state can break payments, transit, or access on the phone.
- A3 The `WRITE_SECURE_SETTINGS` grant: a powerful permission held by this app only. Another principal must not drive it.
- A4 Release integrity: the APK a consumer installs, its signing key, SBOM, and attestation. A false release can put hostile code on a phone with the same grant.
- A5 Owner attention and data integrity: saved cards must not be silently changed, renamed, replaced, or deleted by imported data.

## Wanted
- W1 Imported JSON or a backup reads, writes, deletes, or replaces data outside the card store, or crashes the app in a way that leaves NFC in a bad state. Where: S1. Why: P1 is not trusted.
- W2 A card name or extra field breaks out of its field: log injection, UI spoofing, file-name control, or JSON structure change on rename or backup. Where: S1, S2. Why: names come from P1 and travel into backups.
- W3 Another app or a nearby tag makes the app apply a UID, stop NFC, or keep emulation running without the owner action. Where: S2, S3. Why: the grant in A3 must stay under owner control.
- W4 Emulation or restoration leaves NFC off, stuck, or applying a UID after the owner stops, leaves the screen, or the process dies. Where: S3. Why: A2.
- W5 A pull request, a workflow input, or a compromised action changes a release APK, SBOM, attestation, or signing key use. Where: S4. Why: A4.
- W6 Card data leaks through logs, backups, exports, screenshots, Android backup, or shared storage without an owner action. Where: S1, S2. Why: A1.

## Not wanted

## Validation
- V1 A finding names the principal, the exact input, the code path, and the concrete result for A1 to A5. A best-practice gap with no result is not a finding.
- V2 Parser findings use synthetic data only. No real card dump, key, or backup in a test, issue, or report.
- V3 Radio and OEM-interface claims that source cannot settle are marked needs-validation with the phone, firmware, and reader fact that decides them.
- V4 The parser check is `ParserSelfTest` with synthetic fixtures. It does not test radio behavior.

## Surfaces
### S1 Card JSON and backup import
- paths: `app/src/local/nfc/cards/CardProfile.java`, `app/src/local/nfc/cards/CardBackup.java`, `app/src/local/nfc/cards/CardStore.java`
- reached by: P1, P6
- input: card JSON bytes, backup JSON bytes, card names, UIDs, block arrays, extra fields
- invariants:
  - I1 A card file is at most 1 MiB and a backup at most 16 MiB and 256 cards. Enforced: `CardProfile.java` constructor, `CardBackup.java` `parse`, `CardStore.java` `readLimited`.
  - I2 A UID is 4, 7, or 10 hex bytes. Enforced: `CardProfile.java` `parseUid`.
  - I3 Block data is at most 256 blocks of 16 bytes, and block 0 matches a 4-byte UID and its BCC. Enforced: `CardProfile.java` constructor.
  - I4 Saved files live in the private `cards` directory under a SHA-256 file name, not a name from the file. Enforced: `CardStore.java` `save`.
  - I5 A card name is at most 120 characters and is stored as a JSON string field. Enforced: `CardProfile.java` constructor and `withName`.
- sinks: private file write, JSON parse, card selection, backup export

### S2 App screen, intents, and export
- paths: `app/src/local/nfc/cards/MainActivity.java`, `app/AndroidManifest.xml`
- reached by: P1, P3, P6
- input: document-picker results, typed UID and name, scanned tag UID, button actions
- invariants:
  - I6 The app has no Internet permission and Android backup is off. Enforced: `app/AndroidManifest.xml`.
  - I7 Only `MainActivity` is exported, as the launcher activity. Enforced: `app/AndroidManifest.xml`.
  - I8 Export writes only after the owner picks a destination in the system document UI. Enforced: `MainActivity.java` `exportBackup`.
  - I9 Import of a single card asks the owner to confirm the name before save. Enforced: `MainActivity.java` `askNameAndSave`.
- sinks: file export, card save and delete, NFC apply and restore

### S3 NFC controller control
- paths: `app/src/local/nfc/cards/NfcController.java`, `app/src/local/nfc/cards/MainActivity.java`
- reached by: P2, P6
- input: selected card UID, scan results, lifecycle events, OEM interface return values
- invariants:
  - I10 UID apply requires the `WRITE_SECURE_SETTINGS` grant and NFC on. Enforced: `NfcController.java` `applyUid`.
  - I11 A session marker is saved before the hardware call so a later run can recover. Enforced: `MainActivity.java` `reconcile`.
  - I12 Leaving the foreground or stopping restores NFC by cycling it off and on. Enforced: `MainActivity.java` `onPause`, `NfcController.java` `restore`.
  - I13 Scan reads the tag UID and NFC-A parameters only; it does not read Classic sectors. Enforced: `MainActivity.java` `onTagDiscovered`.
- sinks: OEM `emulateNfcTechnologyATag` call, NFC enable and disable

### S4 Build and release pipeline
- paths: `.github/workflows/build.yml`, `.github/workflows/release.yml`, `.github/dependabot.yml`, `tools/build_app.py`
- reached by: P5, P4
- input: branch and tag names, workflow files, action versions, signing secrets, SDK packages
- invariants:
  - I14 The build workflow has read-only repository permission. Enforced: `.github/workflows/build.yml`.
  - I15 The release workflow runs only on a `v*` tag push. Enforced: `.github/workflows/release.yml`.
  - I16 Release attestation covers the APK provenance and the SBOM, and the workflow verifies the attestation. Enforced: `.github/workflows/release.yml`.
  - I17 Signing secrets enter the build only through environment variables, and an absent secret falls back to a local dev key. Enforced: `tools/build_app.py`, `.github/workflows/release.yml`.
- sinks: APK signing, release upload, attestation, SBOM generation

## Global invariants
- G1 Emulation applies the UID only. Sector data and keys are never sent to the NFC controller. Enforced: `NfcController.java` `applyUid`.
- G2 Card data stays in private app storage unless the owner exports it. Enforced: `CardStore.java`, `app/AndroidManifest.xml`.
- G3 No network access in the app. Enforced: `app/AndroidManifest.xml`.
