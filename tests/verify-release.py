#!/usr/bin/env python3
"""Verify local APKs without installing them or reading any signing secrets."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]
SDK = os.getenv("ANDROID_SDK_ROOT") or os.getenv("ANDROID_HOME")
TOOLS = os.getenv("BUILD_TOOLS") or (str(Path(SDK) / "build-tools/35.0.0") if SDK else "")
ANDROID = "{http://schemas.android.com/apk/res/android}"


def run(tool, *args):
    command = str(Path(TOOLS) / tool) if TOOLS else tool
    return subprocess.check_output([command, *args], text=True)


def require(ok, message):
    if not ok:
        raise ValueError(message)


def identity(apk):
    verification = run("apksigner", "verify", "--print-certs", apk)
    certificates = sorted(re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([a-f0-9]{64})$",
                                     verification, re.MULTILINE))
    require(certificates, "Missing signer certificate")
    package = run("aapt", "dump", "badging", apk).splitlines()[0]
    info = dict(re.findall(r"(\w+)='([^']*)'", package))
    permissions = set(run("aapt", "dump", "permissions", apk).splitlines())
    return info["name"], int(info["versionCode"]), info["versionName"], certificates, permissions


def payload(path):
    with zipfile.ZipFile(path) as z:
        names = z.namelist()
        require(len(names) == len(set(names)), "Duplicate ZIP paths")
        require("classes.dex" in names, "Missing classes.dex")
        require("AndroidManifest.xml" in names, "Missing AndroidManifest.xml")
        for name in names:
            if name.endswith((".jks", ".p12", ".keystore", ".db", ".key", ".pem")):
                raise ValueError("Unexpected private file in APK")
            if re.fullmatch(r"classes\d*\.dex", name):
                dex = z.read(name)
                for cls in ("ConsoleUi", "WireChecks", "DeviceChecks", "DayDialogs", "BackupChecks", "BackupFlow", "TestDocument", "UpgradeSeed"):
                    require(("Lio/qyh/wxbook/" + cls + ";").encode() not in dex,
                            "Found instrumentation code in the application")
        return {n: hashlib.sha256(z.read(n)).digest() for n in names
                if not re.fullmatch(r"META-INF/(?:MANIFEST\.MF|[^/]+\.(?:SF|RSA|EC|DSA))", n)}


def main():
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument("apk", type=Path)
    args.add_argument("--previous", type=Path, help="Signed APK from a previous release")
    args.add_argument("--rebuilt", type=Path, help="Clean build using identical parameters, signature optional")
    opts = args.parse_args()
    name, code, version, signers, permissions = identity(opts.apk)
    manifest = ET.parse(ROOT / "app/src/main/AndroidManifest.xml").getroot()
    require(name == manifest.attrib["package"] == "io.qyh.wxbook", "Unexpected package")
    require(code == int(manifest.attrib[ANDROID + "versionCode"]), "Manifest versionCode mismatch")
    require(version == manifest.attrib[ANDROID + "versionName"], "Manifest versionName mismatch")
    terminal = (ROOT / "app/src/main/java/io/qyh/wxbook/Terminal.java").read_text(encoding="utf-8")
    require(re.search(r'\bVERSION\s*=\s*"' + re.escape(version) + '"', terminal),
            "Terminal version does not match the package")
    contents = payload(opts.apk)
    print(f"APK PASS {name} {version} ({code}), signature and payload verified")
    if opts.previous:
        old_name, old_code, old_version, old_signers, old_permissions = identity(opts.previous)
        require(old_name == name and old_code < code, "Not an upgrade from that APK")
        require(old_signers == signers, "Signing certificate changed")
        require(old_permissions == permissions, "Permissions changed; review before publishing")
        print(f"Upgrade metadata PASS {old_version} -> {version}, same permissions and signing certificate")
    if opts.rebuilt:
        require(contents == payload(opts.rebuilt), "Clean build payload mismatch")
        print(f"Clean rebuild PASS {len(contents)} files, excluding signing metadata")
    print("SHA-256", hashlib.sha256(opts.apk.read_bytes()).hexdigest())


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, KeyError, subprocess.CalledProcessError, zipfile.BadZipFile) as exc:
        sys.exit(f"Verification failed: {exc}")
