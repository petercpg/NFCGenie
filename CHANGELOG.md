# Changelog

## Unreleased

- The release tag sets `versionName`. `versionCode` is the commit count. No manifest edit is needed for a release.

## 1.2.0

- Security audit fixes: pin each GitHub Action to a commit SHA. Stop checkout token persistence. The release tag core version must match the `versionName` core, so `v1.1.0-beta.1` matches `1.1.0`. A pre-push hook in `.githooks/` runs the same check locally. A `dev`, `beta`, `rc`, or `alpha` tag makes a pre-release. Published release assets are not replaced.
- Builds are not debuggable. Add `--debuggable` for a local debug build only.
- Import and save do not apply a new card. A return from the background needs a new Enable tap.
- Reject card names with control or bidi characters. Reject JSON nested more than 64 levels.
- Document import and export run apart from NFC restore. The screen blocks screenshots and recents thumbnails.
- Signing passwords pass through the environment, not the command line.
- If NFC is off at stop time, the session marker stays. The next launch with NFC on completes the restore.
- Screen text is in English and Traditional Chinese. The phone language selects the text.
- Add `THREAT-MODEL.md`.

- Rename the app to NFCGenie. Remove brand-specific text. State the Android scope and the risk.
- Adjust the screen for the Pixel 9 Pro XL and Android 17. Content stays clear of the status bar, the navigation bar, and the camera cutout.
- Add a dark theme, a card panel, and an app icon.
- Set a card name at scan and at import. Rename a saved card at a later time.
- Export all cards to one JSON backup file, with names. Import a backup file.
- Manual UID input accepts spaces, colons, hyphens, underscores, and a `0x` prefix. Bad input keeps the dialog open and shows the error.
- Add Dependabot, `.editorconfig`, and a fuller `.gitignore`.
- Add GitHub Actions build and release workflows on `ubuntu-latest` with current action versions and JDK 25 LTS.
- Release workflow makes CycloneDX and SPDX SBOMs and attests build provenance and both SBOMs.
- Build script defaults to Android SDK Platform 37.0 and Build Tools 37.0.0, uses `aapt2`, and accepts a signing key from the environment.
- Rewrite the English documentation in short, direct sentences in the style of ASD-STE100.

## 1.0

- First release. UID emulation, JSON import, scan, and manual UID input.
