"""Build NFCGenie with a local Android SDK, JDK 17+ and Python 3. No Gradle, no downloads."""
import argparse
import os
import re
from pathlib import Path
import subprocess
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]


def run(*args):
    subprocess.run([str(arg) for arg in args], cwd=ROOT, check=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sdk", type=Path, default=os.environ.get("ANDROID_SDK_ROOT") or os.environ.get("ANDROID_HOME"))
    parser.add_argument("--platform", default="37.0", help="Installed SDK platform (default: 37.0)")
    parser.add_argument("--build-tools", type=Path, help="Defaults to SDK build-tools/37.0.0")
    parser.add_argument("--android-jar", type=Path, help="Override compilation jar")
    parser.add_argument("--resource-apk", type=Path, help="Override resource definitions")
    parser.add_argument("--extra-api", type=Path, action="append", default=[], help="Extra compile-only jars")
    parser.add_argument("--include-tests", action="store_true", help="Build a separate APK with synthetic tests")
    parser.add_argument("--debuggable", action="store_true",
                        help="Local debug build only. Release builds stay not debuggable.")
    parser.add_argument("--version-name",
                        help="Override versionName. The release workflow passes the tag.")
    parser.add_argument("--version-code", type=int,
                        help="Override versionCode. The release workflow passes the commit count.")
    args = parser.parse_args()
    if not args.sdk and (not args.android_jar or not args.build_tools):
        parser.error("Set ANDROID_SDK_ROOT or provide --sdk (or --android-jar and --build-tools)")
    sdk = args.sdk.resolve() if args.sdk else None
    api = args.android_jar or sdk / "platforms" / ("android-" + args.platform) / "android.jar"
    if sdk and not args.android_jar and not api.is_file():
        # Accept android-37 for 37.0, else use the newest installed platform.
        plain = sdk / "platforms" / ("android-" + args.platform.split(".")[0]) / "android.jar"
        installed = sorted((sdk / "platforms").glob("android-*/android.jar")) if sdk else []
        api = plain if plain.is_file() else (installed[-1] if installed else api)
    bt = args.build_tools or (sdk / "build-tools" / "37.0.0" if sdk else Path("build-tools/37.0.0"))
    if not args.build_tools and not bt.is_dir() and sdk:
        installed = sorted(p for p in (sdk / "build-tools").glob("*") if p.is_dir())
        if installed:
            bt = installed[-1]
    resources = args.resource_apk or api
    suffix = ".exe" if os.name == "nt" else ""
    for path in [api, resources, bt / ("zipalign" + suffix),
                 bt / "lib/d8.jar", bt / "lib/apksigner.jar", *args.extra_api]:
        if not path.is_file():
            parser.error("Required SDK file not found: " + str(path))
    build = ROOT / "app/build"
    output_dir = ROOT / "output/app"
    build.mkdir(parents=True, exist_ok=True)
    output_dir.mkdir(parents=True, exist_ok=True)
    # A release key can come from the environment. If not, make a local dev key.
    # Keep the same key to install new builds as updates.
    key = Path(os.environ["NFCGENIE_KEYSTORE"]) if os.environ.get("NFCGENIE_KEYSTORE") \
        else ROOT / "app/signing/nfc-cards-dev.p12"
    store_pass = os.environ.get("NFCGENIE_KEYSTORE_PASSWORD", "android")
    key_pass = os.environ.get("NFCGENIE_KEY_PASSWORD", store_pass)
    # Passwords go through the environment, not the command line.
    os.environ["NFCGENIE_KEYSTORE_PASSWORD"] = store_pass
    os.environ["NFCGENIE_KEY_PASSWORD"] = key_pass
    key_alias = os.environ.get("NFCGENIE_KEY_ALIAS", "nfccards")
    key.parent.mkdir(parents=True, exist_ok=True)
    if not key.exists():
        if os.environ.get("NFCGENIE_KEYSTORE"):
            parser.error("Keystore not found: " + str(key))
        run("keytool", "-genkeypair", "-keystore", key, "-storetype", "PKCS12",
            "-storepass:env", "NFCGENIE_KEYSTORE_PASSWORD",
            "-keypass:env", "NFCGENIE_KEY_PASSWORD", "-alias", key_alias,
            "-keyalg", "RSA", "-keysize", "2048", "-validity", "3650",
            "-dname", "CN=NFCGenie Local Development", "-noprompt")
    # Fresh directories prevent stale classes or local fixtures entering an APK.
    with tempfile.TemporaryDirectory(prefix="public-build-", dir=build) as temp:
        work = Path(temp)
        classes, dex = work / "classes", work / "dex"
        classes.mkdir()
        dex.mkdir()
        manifest = ROOT / "app/AndroidManifest.xml"
        if args.debuggable or args.version_name or args.version_code:
            # Write a temporary manifest. The checked-in manifest keeps the
            # local defaults and stays not debuggable.
            text = manifest.read_text(encoding="utf-8")
            if args.debuggable:
                text = text.replace('android:debuggable="false"', 'android:debuggable="true"')
            if args.version_name:
                text = re.sub(r'android:versionName="[^"]*"',
                              f'android:versionName="{args.version_name}"', text, count=1)
            if args.version_code:
                text = re.sub(r'android:versionCode="[^"]*"',
                              f'android:versionCode="{args.version_code}"', text, count=1)
            manifest = work / "AndroidManifest.xml"
            manifest.write_text(text, encoding="utf-8")
        aapt2 = bt / ("aapt2" + suffix)
        gen = work / "gen"
        gen.mkdir()
        if aapt2.is_file():
            run(aapt2, "compile", "--dir", ROOT / "app/res", "-o", work / "res.zip")
            run(aapt2, "link", "-o", work / "unsigned.apk", "-I", resources,
                "--manifest", manifest, "--java", gen, work / "res.zip")
        else:
            run(bt / ("aapt" + suffix), "package", "-f", "-M", manifest,
                "-S", ROOT / "app/res", "-I", resources, "-J", gen,
                "-F", work / "unsigned.apk")
        sources = sorted((ROOT / "app/src").rglob("*.java"))
        sources += sorted(gen.rglob("*.java"))
        if args.include_tests:
            sources += sorted((ROOT / "app/tests").rglob("*.java"))
        cp = os.pathsep.join(str(p) for p in [api, *args.extra_api])
        run("javac", "--release", "8", "-Xlint:-options", "-encoding", "UTF-8",
            "-d", classes, "-classpath", cp, *sources)
        run("jar", "--create", "--file", work / "classes.jar", "-C", classes, ".")
        d8_args = ["java", "-cp", bt / "lib/d8.jar", "com.android.tools.r8.D8",
                   "--min-api", "33", "--lib", api]
        for extra in args.extra_api:
            d8_args += ["--classpath", extra]
        run(*d8_args, "--output", dex, work / "classes.jar")
        with zipfile.ZipFile(work / "unsigned.apk", "a", compression=zipfile.ZIP_DEFLATED) as archive:
            archive.write(dex / "classes.dex", "classes.dex")
        run(bt / ("zipalign" + suffix), "-f", "-p", "4", work / "unsigned.apk", work / "aligned.apk")
        output = output_dir / ("nfcgenie-tests.apk" if args.include_tests else "nfcgenie.apk")
        signer = ["java", "-jar", bt / "lib/apksigner.jar"]
        run(*signer, "sign", "--ks", key, "--ks-pass", "env:NFCGENIE_KEYSTORE_PASSWORD",
            "--key-pass", "env:NFCGENIE_KEY_PASSWORD", "--ks-key-alias", key_alias,
            "--out", output, work / "aligned.apk")
        run(*signer, "verify", "--verbose", output)
        print(output)


if __name__ == "__main__":
    main()
