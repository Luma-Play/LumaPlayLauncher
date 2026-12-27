#!/usr/bin/env python3
"""LumaPlay Android emulator smoke test.

Runs on an Ubuntu GitHub Actions runner while an Android emulator is booted.
It installs the x86_64 Debug APK, verifies the APK metadata / package id,
launches the app, walks through the first-run onboarding (optional Welcome
screen -> Install runtimes -> MainActivity) and saves screenshots, UI dumps,
logcat and app file listings as artifacts for inspection.

Only the Python standard library and `adb` are required.
"""

from __future__ import annotations

import glob
import os
import re
import shutil
import struct
import subprocess
import sys
import time
import traceback
import xml.etree.ElementTree as ET
from pathlib import Path

PACKAGE = "com.lumaplay.launcher"
SPLASH_ACTIVITY = "com.movtery.zalithlauncher.ui.activities.SplashActivity"
MAIN_ACTIVITY = "com.movtery.zalithlauncher.ui.activities.MainActivity"
SPLASH_COMPONENT = f"{PACKAGE}/{SPLASH_ACTIVITY}"
MAIN_COMPONENT = f"{PACKAGE}/{MAIN_ACTIVITY}"
EXPECTED_LABEL = "LumaPlay"
EXPECTED_RUNTIMES = ("Internal-8", "Internal-17", "Internal-21", "Internal-25")

OUT_DIR = Path(os.environ.get("SMOKE_OUT_DIR", "emulator-smoke-output"))
ONBOARD_TIMEOUT = int(os.environ.get("SMOKE_ONBOARD_TIMEOUT", "900"))
COMP_RE = re.compile(r"([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]+)")
BOUNDS_RE = re.compile(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]")

_ui_seq = 0


class SmokeFailure(RuntimeError):
    pass


def log(message: str) -> None:
    print(f"[smoke] {message}", flush=True)


def fail(message: str) -> None:
    raise SmokeFailure(message)


def save_text(name: str, text: str) -> Path:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    path = OUT_DIR / name
    path.write_text(text, encoding="utf-8", errors="replace")
    return path


def save_bytes(name: str, data: bytes) -> Path:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    path = OUT_DIR / name
    path.write_bytes(data)
    return path


def adb(*args: str, timeout: int = 120, binary: bool = False):
    cmd = ["adb", *args]
    try:
        proc = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=timeout)
    except subprocess.TimeoutExpired:
        log(f"adb command timed out after {timeout}s: {' '.join(args[:4])}")
        return (124, b"" if binary else "", "timeout")
    except OSError as exc:
        log(f"could not execute adb: {exc}")
        return (127, b"" if binary else "", str(exc))
    if binary:
        return proc.returncode, proc.stdout, proc.stderr.decode("utf-8", "replace")
    return proc.returncode, proc.stdout.decode("utf-8", "replace"), proc.stderr.decode("utf-8", "replace")


def adb_out(*args: str, timeout: int = 120) -> str:
    return adb(*args, timeout=timeout)[1].strip()


# ---------------------------------------------------------------------------
# Host-side APK verification
# ---------------------------------------------------------------------------


def find_aapt2() -> str | None:
    candidates: list[str] = []
    for root in (
        os.environ.get("ANDROID_HOME"),
        os.environ.get("ANDROID_SDK_ROOT"),
        "/usr/local/lib/android/sdk",
    ):
        if root:
            candidates.extend(glob.glob(os.path.join(root, "build-tools", "*", "aapt2")))
            candidates.extend(glob.glob(os.path.join(root, "build-tools", "*", "aapt")))
    found = shutil.which("aapt2") or shutil.which("aapt")
    if found:
        candidates.append(found)
    if not candidates:
        return None
    candidates.sort(key=lambda path: os.path.basename(os.path.dirname(path)))
    return candidates[-1]


def verify_apk_badging(apk: Path) -> None:
    aapt2 = find_aapt2()
    if not aapt2:
        log("aapt2 not found; skipping host-side APK badging check")
        return
    try:
        proc = subprocess.run(
            [aapt2, "dump", "badging", str(apk)],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            timeout=120,
        )
    except Exception as exc:  # noqa: BLE001 - diagnostics only
        log(f"aapt2 badging failed to run ({exc}); skipping host-side badging check")
        return
    out = proc.stdout.decode("utf-8", "replace")
    err = proc.stderr.decode("utf-8", "replace")
    save_text("apk-badging.txt", out + ("\n--stderr--\n" + err if err.strip() else ""))
    if proc.returncode != 0:
        fail(f"aapt2 dump badging failed: {err.strip()[:300]}")
    for line in out.splitlines():
        if line.startswith(
            (
                "package:",
                "sdkVersion:",
                "targetSdkVersion:",
                "application-label:",
                "native-code:",
                "application-debuggable",
            )
        ):
            log("badging: " + line)
    if f"package: name='{PACKAGE}'" not in out:
        fail(f"APK package name is not {PACKAGE}")
    if f"application-label:'{EXPECTED_LABEL}'" not in out:
        fail(f"APK application label is not {EXPECTED_LABEL}")
    native = next((line for line in out.splitlines() if line.startswith("native-code:")), "")
    if "'x86_64'" not in native:
        fail(f"APK does not contain x86_64 native code: {native}")


# ---------------------------------------------------------------------------
# Device helpers
# ---------------------------------------------------------------------------


def wait_for_boot() -> None:
    adb("wait-for-device", timeout=300)
    deadline = time.monotonic() + 300
    while time.monotonic() < deadline:
        if adb_out("shell", "getprop", "sys.boot_completed", timeout=30) == "1":
            log("emulator boot completed")
            time.sleep(2)
            return
        time.sleep(3)
    fail("emulator did not finish booting")


def app_pid() -> str:
    return adb_out("shell", "pidof", PACKAGE, timeout=30)


def crash_for_app() -> str:
    crash = adb("logcat", "-d", "-b", "crash", "-v", "threadtime", timeout=60)[1]
    if PACKAGE in crash or "com.movtery.zalithlauncher" in crash:
        return crash
    return ""


def is_main_component(component: str | None) -> bool:
    return bool(component) and component.startswith(f"{PACKAGE}/") and component.endswith("MainActivity")


def resumed_component() -> str | None:
    for args in (
        ("shell", "dumpsys", "activity", "activities"),
        ("shell", "dumpsys", "window", "windows"),
    ):
        out = adb(*args, timeout=60)[1]
        for line in out.splitlines():
            if any(
                marker in line
                for marker in (
                    "topResumedActivity",
                    "ResumedActivity",
                    "mResumedActivity",
                    "mCurrentFocus",
                    "mFocusedApp",
                )
            ):
                match = COMP_RE.search(line)
                if match:
                    return match.group(0)
    return None


def install_apk(apk: Path) -> None:
    log("installing APK")
    rc, out, err = adb("install", "-r", "-t", "-g", str(apk), timeout=300)
    save_text("adb-install.txt", f"rc={rc}\nstdout:\n{out}\nstderr:\n{err}")
    log("adb install: " + " ".join((out + " " + err).split())[:300])
    if rc != 0 or "Success" not in out:
        fail(f"adb install failed: {out.strip()} {err.strip()}")


def verify_package() -> None:
    packages = [line.strip() for line in adb_out("shell", "pm", "list", "packages", PACKAGE, timeout=60).splitlines()]
    if f"package:{PACKAGE}" not in packages:
        fail(f"{PACKAGE} is not installed; pm output: {packages}")
    dump = adb("shell", "dumpsys", "package", PACKAGE, timeout=60)[1]
    save_text("package-dumpsys.txt", dump)
    version_name = re.search(r"versionName=(\S+)", dump)
    version_code = re.search(r"versionCode=(\d+)", dump)
    log(
        f"installed package: {PACKAGE} "
        f"versionName={version_name.group(1) if version_name else '?'} "
        f"versionCode={version_code.group(1) if version_code else '?'}"
    )
    if version_name and "-debug" not in version_name.group(1):
        log("WARNING: installed versionName has no -debug suffix")
    rc, out, err = adb(
        "shell",
        "cmd",
        "package",
        "resolve-activity",
        "--brief",
        "-a",
        "android.intent.action.MAIN",
        "-c",
        "android.intent.category.LAUNCHER",
        PACKAGE,
        timeout=60,
    )
    save_text("resolve-activity.txt", out + ("\n--stderr--\n" + err if err.strip() else ""))
    if SPLASH_COMPONENT in out or out.strip().endswith(f"{PACKAGE}/.ui.activities.SplashActivity"):
        log(f"launcher activity resolves to {SPLASH_COMPONENT}")
    else:
        log(f"WARNING: resolve-activity output did not mention {SPLASH_COMPONENT}: {out.strip()[:200]} {err.strip()[:200]}")


# ---------------------------------------------------------------------------
# Screenshot / UI hierarchy helpers
# ---------------------------------------------------------------------------


def png_size(data: bytes) -> tuple[int, int] | None:
    if len(data) >= 24 and data[:8] == b"\x89PNG\r\n\x1a\n":
        return struct.unpack(">II", data[16:24])
    return None


def screenshot(name: str) -> bytes | None:
    rc, data, err = adb("exec-out", "screencap", "-p", timeout=90, binary=True)
    if rc != 0 or not data.startswith(b"\x89PNG"):
        log(f"could not capture screenshot {name}: rc={rc} {err.strip()[:200]}")
        return None
    save_bytes(name, data)
    log(f"saved screenshot {name} ({len(data)} bytes, {png_size(data)})")
    return data


def parse_ui(xml_text: str):
    start = xml_text.find("<?xml")
    if start < 0:
        start = xml_text.find("<hierarchy")
    end = xml_text.rfind("</hierarchy>")
    if start < 0 or end < 0:
        return None
    clean = xml_text[start : end + len("</hierarchy>")]
    try:
        root = ET.fromstring(clean)
    except ET.ParseError:
        return None
    nodes = []
    for element in root.iter("node"):
        attrs = element.attrib
        bounds = None
        match = BOUNDS_RE.search(attrs.get("bounds", ""))
        if match:
            x1, y1, x2, y2 = map(int, match.groups())
            bounds = (x1, y1, x2, y2)
        nodes.append(
            {
                "text": attrs.get("text", ""),
                "desc": attrs.get("content-desc", ""),
                "cls": attrs.get("class", ""),
                "resource_id": attrs.get("resource-id", ""),
                "package": attrs.get("package", ""),
                "bounds": bounds,
                "clickable": attrs.get("clickable", "false") == "true",
                "enabled": attrs.get("enabled", "true") != "false",
                "checkable": attrs.get("checkable", "false") == "true",
                "checked": attrs.get("checked", "false") == "true",
            }
        )
    return nodes, clean


def dump_ui(name: str | None = None):
    global _ui_seq
    _ui_seq += 1
    remote = f"/sdcard/lumaplay_ui_{_ui_seq}.xml"
    for attempt in range(2):
        rc, out, err = adb("shell", "uiautomator", "dump", remote, timeout=60)
        combined = (out + err).strip()
        if "ERROR" in combined and "dumped to" not in combined:
            log(f"uiautomator dump attempt {attempt + 1} failed: {combined[-200:]}")
            time.sleep(1)
            continue
        rc2, data, _ = adb("exec-out", "cat", remote, timeout=60, binary=True)
        parsed = parse_ui(data.decode("utf-8", "replace")) if rc2 == 0 else None
        if parsed:
            nodes, clean = parsed
            if name:
                save_text(f"{name}.xml", clean)
            return nodes
    return None


def norm(value: str) -> str:
    return " ".join((value or "").strip().lower().split())


def find_text(nodes, targets, allow_disabled: bool = False):
    wanted = [norm(target) for target in targets]

    def usable(node):
        return node["bounds"] is not None and (allow_disabled or node["enabled"])

    # Exact text/content-desc match only, so prose containing the word cannot win.
    for target in wanted:
        for node in nodes:
            if usable(node) and (norm(node["text"]) == target or norm(node["desc"]) == target):
                return node
    return None


def find_checkbox(nodes):
    for node in nodes:
        if node["checkable"] and node["bounds"]:
            return node
    for node in nodes:
        combined = norm(node["text"]) + " " + norm(node["desc"])
        if "i have read and agree" in combined and node["bounds"]:
            return node
    return None


def visible_labels(nodes) -> list[str]:
    labels: list[str] = []
    for node in nodes:
        for value in (node["text"], node["desc"]):
            cleaned = " ".join((value or "").split())
            if cleaned and cleaned not in labels:
                labels.append(cleaned)
    return labels


def tap_node(node, description: str) -> None:
    if not node or not node["bounds"]:
        fail(f"cannot tap {description}: no bounds")
    x1, y1, x2, y2 = node["bounds"]
    x, y = (x1 + x2) // 2, (y1 + y2) // 2
    log(f"tapping {description} at ({x}, {y}) bounds={node['bounds']}")
    adb("shell", "input", "tap", str(x), str(y), timeout=30)


def dismiss_system_dialog(nodes) -> bool:
    """Dismiss an Android-owned dialog that covers the app (immersive prompt, background ANR...)."""
    node_packages = {node["package"] for node in nodes if node.get("package")}
    if node_packages != {"android"}:
        return False
    dialog_text = " ".join(norm(node["text"]) for node in nodes)
    if "responding" in dialog_text:
        if "lumaplay" in dialog_text:
            fail(f"LumaPlay is not responding: {dialog_text.strip()}")
        close = find_text(nodes, ["close app"])
        if close:
            tap_node(close, "system ANR dialog 'Close app' button")
            time.sleep(1.5)
            return True
    for confirm_label in ("got it", "ok", "close", "wait"):
        confirm = find_text(nodes, [confirm_label])
        if confirm:
            tap_node(confirm, f"system dialog '{confirm_label}' button")
            time.sleep(1.5)
            return True
    return False


# ---------------------------------------------------------------------------
# App flow
# ---------------------------------------------------------------------------


def launch_splash() -> None:
    rc, out, err = adb("shell", "am", "start", "-W", "-S", "-n", SPLASH_COMPONENT, timeout=120)
    save_text("am_start.txt", f"rc={rc}\nstdout:\n{out}\nstderr:\n{err}\n")
    log("am start: " + " | ".join(line.strip() for line in out.splitlines() if line.strip()))
    if rc != 0 or "Error" in out or "Exception" in out:
        fail(f"could not launch {SPLASH_COMPONENT}: {out.strip()} {err.strip()}")


def walk_onboarding() -> None:
    deadline = time.monotonic() + ONBOARD_TIMEOUT
    install_used = 0
    retry_used = 0
    installing_since: float | None = None
    next_ui_check = 0.0
    progress_shots: set[str] = set()
    last_labels: str | None = None
    ui_dumps = 0
    loop = 0

    while time.monotonic() < deadline:
        loop += 1
        component = resumed_component()
        if is_main_component(component):
            log(f"MainActivity is in the foreground: {component}")
            return
        if not app_pid():
            time.sleep(2)
            if not app_pid():
                fail("LumaPlay process is not running (crashed or exited).")

        installing = install_used > 0 and installing_since is not None
        if installing:
            elapsed = time.monotonic() - installing_since
            if elapsed > 8 and "02_unpacking" not in progress_shots:
                screenshot("02_unpacking.png")
                progress_shots.add("02_unpacking")
            if elapsed > 45 and "02_unpacking_45s" not in progress_shots:
                screenshot("02_unpacking_45s.png")
                progress_shots.add("02_unpacking_45s")
            if elapsed > 120 and "02_unpacking_120s" not in progress_shots:
                screenshot("02_unpacking_120s.png")
                progress_shots.add("02_unpacking_120s")
            if time.monotonic() < next_ui_check:
                time.sleep(3)
                continue
            next_ui_check = time.monotonic() + 12
            log(f"unpacking has been running for {int(elapsed)}s; checking UI state")

        ui_dumps += 1
        nodes = dump_ui(f"ui_{ui_dumps:02d}" if ui_dumps <= 12 else None)
        if nodes is None:
            log("UI hierarchy unavailable (animation busy); retrying")
            time.sleep(2)
            continue

        labels = visible_labels(nodes)
        label_key = " | ".join(labels[:25])
        if label_key != last_labels:
            log("visible UI: " + label_key)
            last_labels = label_key

        # Android's own dialogs can cover the app (for example the "Viewing full
        # screen ... Got it" immersive-mode prompt or a background app's ANR
        # dialog). uiautomator then only exposes the system window.
        if dismiss_system_dialog(nodes):
            continue

        # System permission dialog (normally pre-granted by `adb install -g`).
        allow = find_text(nodes, ["allow", "while using the app", "only this time"])
        if allow and (not component or PACKAGE not in component):
            tap_node(allow, "system permission allow button")
            time.sleep(1.5)
            continue

        # Wrong ABI screen (should never happen for the x86_64 build on x86_64 AVD).
        if any(
            "wrong version" in norm(label) or "installed launcher is built for" in norm(label)
            for label in labels
        ):
            fail("app shows the architecture mismatch screen")

        # Optional legal-docs Welcome screen when LEGAL_DOCS_TOKEN is configured.
        get_started = find_text(nodes, ["get started"])
        if get_started:
            checkbox = find_checkbox(nodes)
            if checkbox is not None and not checkbox["checked"]:
                screenshot("01_welcome_screen.png")
                tap_node(checkbox, "agreement checkbox")
                time.sleep(1.5)
                continue
            screenshot("01_welcome_screen.png")
            tap_node(get_started, "Get Started")
            time.sleep(2)
            continue

        # First-run runtime extraction screen.
        retry = find_text(nodes, ["retry"])
        if retry and retry_used < 2:
            retry_used += 1
            screenshot(f"02_unpack_failed_retry{retry_used}.png")
            tap_node(retry, "Retry")
            installing_since = time.monotonic()
            next_ui_check = installing_since + 12
            continue

        install = find_text(nodes, ["install"])
        if install and install_used == 0:
            screenshot("02_unpack_screen.png")
            tap_node(install, "Install (extract bundled components)")
            install_used = 1
            installing_since = time.monotonic()
            next_ui_check = installing_since + 12
            time.sleep(2)
            continue

        if install_used > 0:
            # Extraction is running (button disabled) or the screen is transitioning.
            installing = True
            if next_ui_check <= 0:
                next_ui_check = time.monotonic() + 12
        time.sleep(2)

    current = resumed_component()
    fail(
        f"timed out after {ONBOARD_TIMEOUT}s waiting for MainActivity "
        f"(current component: {current}, install_used={install_used}, retry_used={retry_used})"
    )


def verify_main_screen() -> None:
    stable = 0
    for _ in range(12):
        component = resumed_component()
        if is_main_component(component):
            stable += 1
            if stable >= 2:
                break
        else:
            stable = 0
            log(f"waiting for MainActivity, current component: {component}")
        time.sleep(1.5)
    if stable < 2:
        fail(f"MainActivity did not stay in the foreground (current: {resumed_component()})")

    time.sleep(8)
    if not app_pid():
        fail("LumaPlay process died while showing the main screen")

    nodes = None
    for _ in range(5):
        nodes = dump_ui("03_main_ui")
        if not nodes or not dismiss_system_dialog(nodes):
            break
        time.sleep(2)
    if not nodes:
        log("main screen UI hierarchy could not be dumped; screenshot saved instead")
        screenshot("03_main_screen.png")
        return
    package_prefix = resumed_component().split("/")[0]
    if not any(node["package"] == package_prefix for node in nodes):
        log("main screen is still covered by a system window: " + " | ".join(visible_labels(nodes)[:10]))
    screenshot("03_main_screen.png")
    labels = visible_labels(nodes)
    save_text("03_main_labels.txt", "\n".join(labels))
    log("main screen labels: " + " | ".join(labels[:30]))


GUIDE_TIP_MARKERS = {
    "tap any blank area to continue to the next step",
    "tap any blank area to finish the guide",
}


def guide_is_visible(nodes) -> bool:
    for node in nodes or []:
        for value in (node["text"], node["desc"]):
            if norm(value) in GUIDE_TIP_MARKERS:
                return True
    return False


def walk_main_guide_and_capture_home() -> None:
    """Best effort: advance through the main-screen guide, then capture the clean home layout."""
    size = adb_out("shell", "wm", "size", timeout=20)
    match = re.search(r"(\d+)x(\d+)", size)
    if not match:
        log(f"could not parse display size for guide walk: {size!r}")
        return
    width, height = int(match.group(1)), int(match.group(2))
    # Horizontal center just below the quick tune panel stays clear of anchors, guide cards and the corner tip label.
    tap_x, tap_y = width // 2, int(height * 0.82)
    for step in range(1, 7):
        nodes = dump_ui(f"04_guide_step_{step}")
        if not nodes or not guide_is_visible(nodes):
            log(f"main-screen guide finished after {step - 1} blank taps")
            break
        log(f"advancing main-screen guide step {step} with a blank tap at ({tap_x}, {tap_y})")
        adb("shell", "input", "tap", str(tap_x), str(tap_y), timeout=30)
        time.sleep(2)
    time.sleep(1.5)
    nodes = dump_ui("05_home_ui")
    screenshot("05_home_screen.png")
    if nodes:
        labels = visible_labels(nodes)
        save_text("05_home_labels.txt", "\n".join(labels))
        log("home labels: " + " | ".join(labels[:40]))
    capture_accent_preview(nodes)


def capture_accent_preview(nodes) -> None:
    """Best effort: tap the Sky accent swatch and capture the re-themed home screen."""
    swatch = find_text(nodes or [], ["Sky"])
    if not swatch or not swatch.get("bounds"):
        log("Sky accent swatch not found; skipping accent preview")
        return
    x1, y1, x2, y2 = swatch["bounds"]
    x, y = (x1 + x2) // 2, (y1 + y2) // 2
    log(f"tapping Sky accent swatch at ({x}, {y}) bounds={swatch['bounds']}")
    adb("shell", "input", "tap", str(x), str(y), timeout=30)
    time.sleep(2)
    preview_nodes = dump_ui("06_accent_sky_ui")
    screenshot("06_accent_sky_screen.png")
    if preview_nodes:
        labels = visible_labels(preview_nodes)
        save_text("06_accent_sky_labels.txt", "\n".join(labels))
        log("accent preview labels: " + " | ".join(labels[:30]))


def run_as_ls(*paths: str) -> str:
    chunks: list[str] = []
    for path in paths:
        rc, out, err = adb("shell", "run-as", PACKAGE, "ls", "-la", path, timeout=60)
        chunk = f"$ ls -la {path}  (rc={rc})\n{out.rstrip()}"
        if err.strip():
            chunk += f"\n[stderr] {err.strip()}"
        chunks.append(chunk)
    return "\n\n".join(chunks) + "\n"


def collect_app_state() -> None:
    save_text(
        "app-internal-files.txt",
        run_as_ls(
            "files",
            "files/components",
            "files/games",
            "files/games/runtimes",
            "files/games/jna_dir",
        ),
    )
    save_text(
        "app-external-files.txt",
        run_as_ls(
            "/sdcard/Android/data/com.lumaplay.launcher/files",
            "/sdcard/Android/data/com.lumaplay.launcher/files/.minecraft",
            "/sdcard/Android/data/com.lumaplay.launcher/files/logs",
        ),
    )
    rc, out, err = adb("shell", "run-as", PACKAGE, "ls", "files/games/runtimes", timeout=60)
    runtimes = [line.strip() for line in out.splitlines() if line.strip()]
    log("installed internal runtimes: " + ", ".join(runtimes[:12]))
    missing = [name for name in EXPECTED_RUNTIMES if name not in runtimes]
    if missing:
        log("WARNING: expected runtime directories not found: " + ", ".join(missing))


def finish_checks() -> None:
    crash = adb("logcat", "-d", "-b", "crash", "-v", "threadtime", timeout=60)[1]
    save_text("crash.log", crash)
    full_logcat = adb("logcat", "-d", "-v", "threadtime", timeout=120)[1]
    save_text("logcat.txt", full_logcat)
    save_text("activity.txt", adb("shell", "dumpsys", "activity", "activities", timeout=60)[1])
    save_text("window-focus.txt", adb("shell", "dumpsys", "window", "windows", timeout=60)[1])
    collect_app_state()
    if crash.strip() and (PACKAGE in crash or "com.movtery.zalithlauncher" in crash):
        fail("LumaPlay produced a crash log; see crash.log")
    anr_lines = [line for line in full_logcat.splitlines() if f"ANR in {PACKAGE}" in line]
    if anr_lines:
        fail("LumaPlay ANR detected: " + anr_lines[0])
    if not app_pid():
        fail("LumaPlay process is no longer running at the end of the smoke test")


def capture_diagnostics() -> None:
    try:
        OUT_DIR.mkdir(parents=True, exist_ok=True)
        devices = adb("devices", timeout=20)[1]
        if "\tdevice" not in devices:
            save_text("diagnostics.txt", "No adb device available\n" + devices)
            return
        save_text("diagnostics.txt", f"component={resumed_component()}\npid={app_pid()}\n")
        screenshot("99_failure_screen.png")
        nodes = dump_ui("99_failure_ui")
        if nodes:
            save_text("99_failure_labels.txt", "\n".join(visible_labels(nodes)))
        save_text("crash.log", adb("logcat", "-d", "-b", "crash", "-v", "threadtime", timeout=30)[1])
        save_text("logcat.txt", adb("logcat", "-d", "-v", "threadtime", timeout=60)[1])
        save_text("activity.txt", adb("shell", "dumpsys", "activity", "activities", timeout=30)[1])
    except Exception as exc:  # noqa: BLE001 - best effort diagnostics
        log(f"diagnostics capture failed: {exc}")


def main() -> int:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    artifact_dir = Path(sys.argv[1] if len(sys.argv) > 1 else "artifacts")
    try:
        apks = sorted(artifact_dir.rglob("*.apk"))
        if not apks:
            fail(f"no APK found under {artifact_dir}")
        apk = apks[0]
        log(f"APK: {apk} ({apk.stat().st_size} bytes)")
        save_text("apk-info.txt", f"path={apk}\nsize={apk.stat().st_size}\n")
        verify_apk_badging(apk)
        wait_for_boot()
        log(
            "device: "
            f"{adb_out('shell', 'getprop', 'ro.product.cpu.abi', timeout=30)} / "
            f"Android {adb_out('shell', 'getprop', 'ro.build.version.release', timeout=30)} / "
            f"SDK {adb_out('shell', 'getprop', 'ro.build.version.sdk', timeout=30)}"
        )
        install_apk(apk)
        verify_package()
        adb("logcat", "-c", timeout=30)
        adb("logcat", "-b", "crash", "-c", timeout=30)
        launch_splash()
        walk_onboarding()
        verify_main_screen()
        walk_main_guide_and_capture_home()
        finish_checks()
        log("SMOKE TEST PASSED")
        return 0
    except SmokeFailure as exc:
        log(f"SMOKE TEST FAILED: {exc}")
        print(f"::error::{exc}", flush=True)
        capture_diagnostics()
        return 1
    except Exception as exc:  # noqa: BLE001 - surface unexpected errors as annotation
        traceback.print_exc()
        print(f"::error::Unexpected smoke test error: {exc}", flush=True)
        capture_diagnostics()
        return 1


if __name__ == "__main__":
    sys.exit(main())
