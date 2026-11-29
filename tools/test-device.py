#!/usr/bin/env python3
"""Run HotCorners device checks on one explicitly selected disposable emulator."""

from __future__ import annotations

import argparse
import json
import pathlib
import subprocess
import sys


def main() -> int:
    root = pathlib.Path(__file__).resolve().parents[1]
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, help="Explicit emulator serial, such as emulator-5586")
    parser.add_argument("--apk", type=pathlib.Path, default=root / "app/build/outputs/apk/debug/app-debug.apk")
    parser.add_argument("--test-apk", type=pathlib.Path,
                        default=root / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk")
    parser.add_argument("--output", type=pathlib.Path, default=root / "artifacts/device-tests")
    parser.add_argument("--no-runtime", action="store_true",
                        help="Only preferences, native UI and dwell tests; no system-wide input claim")
    parser.add_argument("--adb", default="adb")
    args = parser.parse_args()
    args.apk = args.apk.resolve()
    args.test_apk = args.test_apk.resolve()
    args.output = args.output.resolve()
    if not args.serial.startswith("emulator-"):
        parser.error("This helper only modifies an explicitly selected disposable emulator")

    def adb(*command: str, timeout: int = 60, check: bool = True) -> subprocess.CompletedProcess[bytes]:
        return subprocess.run([args.adb, "-s", args.serial, *command], check=check,
                              stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=timeout)

    def shell(*command: str) -> str:
        return adb("shell", *command).stdout.decode().strip()

    if shell("getprop", "ro.kernel.qemu") != "1":
        parser.error("Selected device does not identify as an Android emulator")
    for apk in (args.apk, args.test_apk):
        if not apk.is_file():
            parser.error(f"Build the APK first: {apk}")
    args.output.mkdir(parents=True, exist_ok=True)
    device = {
        "serial": args.serial,
        "manufacturer": shell("getprop", "ro.product.manufacturer"),
        "model": shell("getprop", "ro.product.model"),
        "android": shell("getprop", "ro.build.version.release"),
        "sdk": shell("getprop", "ro.build.version.sdk"),
        "runtime_requested": not args.no_runtime,
        "physical_hyperos_tested": False,
    }
    print(adb("install", "-r", str(args.apk), timeout=120).stdout.decode(), end="")
    print(adb("install", "-r", str(args.test_apk), timeout=120).stdout.decode(), end="")
    old_services = shell("settings", "get", "secure", "enabled_accessibility_services")
    old_enabled = shell("settings", "get", "secure", "accessibility_enabled")
    component = "app.hotcorners/.HotCornersService"
    output = ""
    try:
        adb("shell", "am", "start", "-W", "-n", "app.hotcorners/.MainActivity")
        if not args.no_runtime:
            services = [] if old_services in ("null", "") else old_services.split(":")
            if component not in services:
                services.append(component)
            shell("settings", "put", "secure", "enabled_accessibility_services", ":".join(services))
            shell("settings", "put", "secure", "accessibility_enabled", "1")
        result = adb("shell", "am", "instrument", "-w", "-r", "-e", "runtime",
                     "false" if args.no_runtime else "true",
                     "app.hotcorners.test/app.hotcorners.HotCornersInstrumentation", timeout=180, check=False)
        output = result.stdout.decode(errors="replace")
        print(output, end="")
        (args.output / "instrumentation.txt").write_text(output)
        adb("pull", "/sdcard/Android/data/app.hotcorners/files/test-evidence", str(args.output), check=False)
        device["passed"] = "HOTCORNERS_TESTS_PASSED=true" in output
        device["has_skipped_checks"] = "SKIP:" in output
        device["exit_code"] = result.returncode
    finally:
        if not args.no_runtime:
            for key, value in (("enabled_accessibility_services", old_services),
                               ("accessibility_enabled", old_enabled)):
                if value == "null":
                    shell("settings", "delete", "secure", key)
                else:
                    shell("settings", "put", "secure", key, value)
        (args.output / "result.json").write_text(json.dumps(device, indent=2) + "\n")
    if not device.get("passed"):
        return 1
    if device.get("has_skipped_checks") and not args.no_runtime:
        print("Runtime verification is partial: see skipped checks in instrumentation.txt", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (subprocess.CalledProcessError, subprocess.TimeoutExpired) as error:
        print(str(error), file=sys.stderr)
        if getattr(error, "stdout", None):
            print(error.stdout.decode(errors="replace"), file=sys.stderr)
        raise SystemExit(1)
