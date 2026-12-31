"""Inspect packaged DEX/resources and the binary manifest, without installing the APK."""
from pathlib import Path
import os
import subprocess
import zipfile

sdk = Path(os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT") or Path.home()/"Android/Sdk")
aapt = sorted(sdk.glob("build-tools/*/aapt2"))[-1]
apk, = Path("app/build/outputs/apk/release").glob("*.apk")
manifest = subprocess.check_output([aapt, "dump", "xmltree", str(apk), "--file", "AndroidManifest.xml"], text=True)
flags = [line.strip().lower() for line in manifest.splitlines() if "usesCleartextTraffic" in line]
if len(flags) != 1 or not flags[0].endswith(("=false", "=0x0", ")0x0")):
    raise SystemExit(f"Cleartext policy failed: {flags}")
markers = ["MockScheduleData", "student.demo", "teacher.demo", "admin.demo", "DemoStudent26!",
           "DemoTeacher26!", "DemoAdmin26!", "demo_mode_banner", "btn_continue_guest",
           "loginAsGuest", "authenticateMock", "tab_register", "username_1c", "password_1c"]
with zipfile.ZipFile(apk) as package:
    for name in package.namelist():
        data = package.read(name)
        for marker in markers:
            if any(marker.encode(codec) in data for codec in ("utf-8", "utf-16le")):
                raise SystemExit(f"Forbidden release marker {marker} in {name}")
print("Release isolation OK", apk)
