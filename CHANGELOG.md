# Changelog

## Unreleased

- Rename the app to NFCGenie. Remove brand-specific text. State the Android scope and the risk.
- Adjust the screen for the Pixel 9 Pro XL and Android 17. Content stays clear of the status bar, the navigation bar, and the camera cutout.
- Add a dark theme, a card panel, and an app icon.
- Set a card name at scan and at import. Rename a saved card at a later time.
- Export all cards to one JSON backup file, with names. Import a backup file.
- Manual UID input accepts spaces, colons, hyphens, underscores, and a `0x` prefix. Bad input keeps the dialog open and shows the error.
- Add Dependabot, `.editorconfig`, and a fuller `.gitignore`.
- Add GitHub Actions build and release workflows on `ubuntu-latest` with current action versions and JDK 25 LTS.
- Release workflow makes a CycloneDX SBOM and attests build provenance and the SBOM.
- Build script defaults to Android SDK Platform 37.0 and Build Tools 37.0.0, uses `aapt2`, and accepts a signing key from the environment.
- Rewrite the English documentation in short, direct sentences in the style of ASD-STE100.

## 1.0

- First release. UID emulation, JSON import, scan, and manual UID input.
