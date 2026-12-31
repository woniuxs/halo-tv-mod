"""Verify the final signed APKs against the public certificate used for HaloTV updates."""
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys


HALOTV_CERTIFICATE = "ed28a19770dac5f926e7adf27224f05dd07d1a6dd54af89fc663bbcf102c41dd"


def main():
    if len(sys.argv) < 2:
        sys.exit("Usage: python3 tools/verify-halo-signature.py APK [APK ...]")
    signer = shutil.which("apksigner")
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if not signer and sdk:
        name = "apksigner.bat" if os.name == "nt" else "apksigner"
        versions = [p for p in (Path(sdk) / "build-tools").glob("*") if re.fullmatch(r"[0-9.]+", p.name)]
        for version in sorted(versions, key=lambda p: tuple(map(int, p.name.split("."))), reverse=True):
            if (version / name).is_file():
                signer = str(version / name)
                break
    if not signer:
        sys.exit("Set ANDROID_HOME or put Android SDK apksigner on PATH.")
    for apk in sys.argv[1:]:
        output = subprocess.check_output([signer, "verify", "--verbose", "--print-certs", apk], text=True)
        signers = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]+)$", output, re.MULTILINE)
        if signers != [HALOTV_CERTIFICATE]:
            sys.exit(f"HaloTV signing certificate mismatch: {apk}")
        print(f"Verified HaloTV signature: {Path(apk).name}")


if __name__ == "__main__":
    main()
