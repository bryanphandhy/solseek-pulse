#!/usr/bin/env python3
"""Automated UI & FakeWallet walkthrough inside GitHub Actions Android Emulator."""
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET


def tap_text(substr: str) -> bool:
    subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/ui.xml"], check=False)
    xml_str = subprocess.check_output(["adb", "shell", "cat", "/sdcard/ui.xml"], text=True, errors="replace")
    root = ET.fromstring(xml_str)
    for node in root.iter("node"):
        txt = (node.attrib.get("text") or "") + " " + (node.attrib.get("content-desc") or "")
        if substr.lower() in txt.lower():
            m = re.findall(r"\d+", node.attrib.get("bounds", ""))
            if len(m) == 4:
                x = (int(m[0]) + int(m[2])) // 2
                y = (int(m[1]) + int(m[3])) // 2
                print(f"TAPPING '{substr}' at ({x},{y}) [{txt.strip()}]", flush=True)
                subprocess.run(["adb", "shell", "input", "tap", str(x), str(y)], check=True)
                return True
    print(f"NOT FOUND: {substr}", flush=True)
    return False


def snap(path: str) -> None:
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f, check=True)


def main() -> None:
    os.makedirs("artifacts/emu_media", exist_ok=True)
    rec = subprocess.Popen(
        ["adb", "shell", "screenrecord", "--size", "720x1280", "--bit-rate", "2500000", "--time-limit", "95", "/sdcard/solseek_demo.mp4"]
    )
    time.sleep(2)

    subprocess.run(["adb", "shell", "am", "start", "-n", "com.solseek_probe/.MainActivity"], check=True)
    time.sleep(6)
    snap("artifacts/emu_media/01_wallet_market_pulse.png")

    # 1. Connect Wallet via Seeker Connect -> FakeWallet MWA flow
    if tap_text("Connect"):
        time.sleep(3)
        for i in range(4):
            snap(f"artifacts/emu_media/02_mwa_connect_{i}.png")
            if tap_text("Authorize") or tap_text("Approve") or tap_text("Connect") or tap_text("Fake") or tap_text("Allow"):
                time.sleep(2.5)
            else:
                break
        time.sleep(2)

    snap("artifacts/emu_media/03_connected_state.png")

    # 2. Sign Solana Tx via MWA / Seeker Connect if connected
    if tap_text("Sign Solana Tx"):
        time.sleep(3)
        snap("artifacts/emu_media/03b_mwa_sign_dialog.png")
        tap_text("Approve") or tap_text("Sign") or tap_text("Authorize") or tap_text("Simulate")
        time.sleep(3)
        snap("artifacts/emu_media/03c_after_sign_tx.png")

    # 3. Scan Safety tab + JUP token check
    tap_text("Scan Safety")
    time.sleep(3)
    snap("artifacts/emu_media/04_scan_safety.png")
    tap_text("JUP")
    time.sleep(4)
    snap("artifacts/emu_media/05_scan_jup.png")

    # 4. Push Alerts tab + real Android Notification
    tap_text("Push Alerts")
    time.sleep(3)
    tap_text("Send Live Push Alert")
    time.sleep(3)
    snap("artifacts/emu_media/06_push_alerts.png")
    subprocess.run(["adb", "shell", "cmd", "statusbar", "expand-notifications"], check=False)
    time.sleep(4)
    snap("artifacts/emu_media/07_android_notification.png")
    subprocess.run(["adb", "shell", "cmd", "statusbar", "collapse"], check=False)
    time.sleep(2)

    subprocess.run(["adb", "shell", "pkill", "-2", "screenrecord"], check=False)
    time.sleep(4)
    rec.terminate()
    try:
        rec.wait(timeout=5)
    except Exception:
        rec.kill()
    subprocess.run(["adb", "pull", "/sdcard/solseek_demo.mp4", "artifacts/SolSeekPulse-v1.0.0-emulator-demo.mp4"], check=False)


if __name__ == "__main__":
    main()
