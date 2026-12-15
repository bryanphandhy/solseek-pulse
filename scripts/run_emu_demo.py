#!/usr/bin/env python3
"""Automated UI & FakeWallet MWA walkthrough inside GitHub Actions Android Emulator."""
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET


def dump_nodes():
    subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/ui.xml"], check=False)
    xml_str = subprocess.check_output(["adb", "shell", "cat", "/sdcard/ui.xml"], text=True, errors="replace")
    root = ET.fromstring(xml_str)
    out = []
    for node in root.iter("node"):
        txt = ((node.attrib.get("text") or "") + " " + (node.attrib.get("content-desc") or "")).strip()
        pkg = node.attrib.get("package", "")
        clickable = node.attrib.get("clickable", "false") == "true"
        bounds = node.attrib.get("bounds", "")
        if txt or clickable:
            out.append((txt, pkg, clickable, bounds))
    return out


def tap_text(substr: str, exact: bool = False, prefer_pkg_not: str = "") -> bool:
    nodes = dump_nodes()
    matches = []
    for txt, pkg, clickable, bounds in nodes:
        if not txt:
            continue
        ok = (txt.lower() == substr.lower()) if exact else (substr.lower() in txt.lower())
        if ok:
            m = re.findall(r"\d+", bounds)
            if len(m) == 4:
                x = (int(m[0]) + int(m[2])) // 2
                y = (int(m[1]) + int(m[3])) // 2
                score = (2 if clickable else 0) + (2 if (prefer_pkg_not and pkg != prefer_pkg_not) else 0) + (1 if txt.lower() == substr.lower() else 0)
                matches.append((score, x, y, txt, pkg, clickable))
    if not matches:
        print(f"NOT FOUND: {substr}", flush=True)
        return False
    matches.sort(key=lambda item: item[0], reverse=True)
    _, x, y, txt, pkg, clickable = matches[0]
    print(f"TAPPING '{substr}' -> '{txt}' pkg={pkg} clickable={clickable} at ({x},{y})", flush=True)
    subprocess.run(["adb", "shell", "input", "tap", str(x), str(y)], check=True)
    return True


def dump_summary(label: str) -> None:
    nodes = dump_nodes()
    texts = [f"{t}[{p}{'*' if c else ''}]" for t, p, c, _ in nodes if t]
    print(f"UI_TREE[{label}]: " + " | ".join(texts[:25]), flush=True)


def snap(path: str) -> None:
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f, check=True)


def tap_any_wallet_action() -> bool:
    for candidate in ("Authorize", "Approve", "Sign Transaction", "Sign", "Simulate", "Confirm", "Allow", "FakeWallet", "Fake", "Connect", "OK"):
        if tap_text(candidate, exact=(candidate == "OK"), prefer_pkg_not="com.solseek_probe"):
            return True
    return False


def main() -> None:
    os.makedirs("artifacts/emu_media", exist_ok=True)
    rec = subprocess.Popen(
        ["adb", "shell", "screenrecord", "--size", "720x1280", "--bit-rate", "2500000", "--time-limit", "105", "/sdcard/solseek_demo.mp4"]
    )
    time.sleep(2)

    subprocess.run(["adb", "logcat", "-c"], check=False)
    subprocess.run(["adb", "shell", "am", "start", "-n", "com.solseek_probe/.MainActivity"], check=True)
    time.sleep(8)
    snap("artifacts/emu_media/01_wallet_market_pulse.png")
    dump_summary("home")
    home_nodes = dump_nodes()
    if not any("SolSeek Pulse" in t for t, _, _, _ in home_nodes):
        crash_log = subprocess.run(["adb", "logcat", "-d", "AndroidRuntime:E", "*:S"], capture_output=True, text=True).stdout
        print("CRASH_LOGCAT:\n" + crash_log[-3000:], flush=True)
        raise RuntimeError("SolSeek Pulse did not render on launch! See CRASH_LOGCAT above.")

    # 1. Connect Wallet via exact 'Connect with Seeker' button -> FakeWallet MWA flow
    if tap_text("Connect with Seeker", exact=True):
        time.sleep(3)
        for i in range(5):
            snap(f"artifacts/emu_media/02_mwa_connect_{i}.png")
            dump_summary(f"mwa_connect_{i}")
            nodes = dump_nodes()
            if any("Sign Solana Tx" in t for t, _, _, _ in nodes):
                break
            if tap_any_wallet_action():
                time.sleep(2.5)
            else:
                break
        time.sleep(2.5)

    snap("artifacts/emu_media/03_connected_state.png")
    dump_summary("connected")

    # 2. Sign Solana Tx via MWA / Seeker Connect if connected
    if tap_text("Sign Solana Tx", exact=True):
        time.sleep(3)
        for i in range(4):
            snap(f"artifacts/emu_media/03b_mwa_sign_dialog_{i}.png")
            dump_summary(f"mwa_sign_{i}")
            nodes = dump_nodes()
            if any("Signed Solana Tx" in t for t, _, _, _ in nodes):
                break
            if tap_any_wallet_action():
                time.sleep(2.5)
            else:
                break
        time.sleep(2.5)
        snap("artifacts/emu_media/03c_after_sign_tx.png")
        dump_summary("after_sign")

    # 3. Scan Safety tab + SKR token check + Live Jupiter v1 Swap Quote + Real MWA Swap Tx Signing
    tap_text("Scan Safety", exact=True)
    time.sleep(3)
    snap("artifacts/emu_media/04_scan_safety.png")
    tap_text("SKR", exact=True)
    time.sleep(4)
    snap("artifacts/emu_media/05_scan_skr.png")
    subprocess.run(["adb", "shell", "input", "swipe", "500", "1600", "500", "700", "350"], check=False)
    time.sleep(2)
    snap("artifacts/emu_media/05b_jupiter_quote.png")
    dump_summary("scan_jupiter_quote")
    if tap_text("Sign Swap Tx (MWA)", exact=True):
        time.sleep(3)
        for i in range(4):
            nodes = dump_nodes()
            if any("Signed Jupiter Swap Tx" in t for t, _, _, _ in nodes):
                break
            if tap_any_wallet_action():
                time.sleep(2.5)
            else:
                break
        time.sleep(2.5)
        snap("artifacts/emu_media/05c_signed_jupiter_swap.png")
        dump_summary("after_jupiter_swap_sign")

    # 4. Push Alerts tab + real Android WorkManager Background Pulse + Notification
    tap_text("Push Alerts", exact=True)
    time.sleep(3)
    if not tap_text("Run Worker Now", exact=True):
        tap_text("Send Push Alert", exact=True)
    time.sleep(5)
    snap("artifacts/emu_media/06_push_alerts.png")
    dump_summary("workmanager_alerts")
    subprocess.run(["adb", "shell", "cmd", "statusbar", "expand-notifications"], check=False)
    time.sleep(3.5)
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
