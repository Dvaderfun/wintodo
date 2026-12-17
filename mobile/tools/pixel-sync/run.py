"""Exercise an isolated .syncgate install on a paired Pixel or the project's test emulator."""
import argparse
import base64
from contextlib import ExitStack
from datetime import datetime, timezone
import importlib.metadata
import ipaddress
import json
from pathlib import Path
import re
import secrets
import socket
import ssl
import subprocess
import sys
import tempfile
import time

REPO = Path(__file__).resolve().parents[3]
APP = "com.univera.wintodo.syncgate"
TEST = APP + ".test"
NS = "com.univera.wintodo."
NO_WINDOW = getattr(subprocess, "CREATE_NO_WINDOW", 0)


def run(cmd, *, timeout=60):
    try:
        result = subprocess.run(cmd, capture_output=True, timeout=timeout, creationflags=NO_WINDOW)
    except subprocess.TimeoutExpired:
        raise RuntimeError("Timed out waiting for a fixture operation") from None
    return result.returncode, result.stdout.decode("utf-8", "replace") + result.stderr.decode("utf-8", "replace")


def checked(cmd, label, timeout=60):
    code, output = run(cmd, timeout=timeout)
    if code:
        raise RuntimeError(label + " failed")
    return output.strip()


TLS_TYPE = "_adb-tls-connect._tcp"


def pixel_transport(service, endpoint, services, devices):
    """Resolve only the operator's previously paired service; never operate over a bare IP serial."""
    if not re.fullmatch(r"adb-[A-Za-z0-9_-]+\." + re.escape(TLS_TYPE), service):
        raise ValueError("Select the previously paired Pixel TLS service name, not USB or an IP serial.")
    if endpoint is not None:
        host, separator, port = endpoint.rpartition(":")
        if not separator or not port.isascii() or not port.isdecimal() or not 0 < int(port) < 65536:
            raise ValueError("Use the IP:port on the Pixel's main Wireless debugging screen.")
        # The current SDK's 'mdns services' output uses IPv4.
        endpoint = f"{ipaddress.IPv4Address(host)}:{int(port)}"
    advertised = [(f"{fields[0]}.{TLS_TYPE}", fields[2]) for line in services.splitlines()
                  if len(fields := line.split()) == 3 and fields[1].rstrip(".") == TLS_TYPE]
    if endpoint is not None and (sum(name == service for name, _ in advertised) != 1 or
                                 [name for name, addr in advertised if addr == endpoint] != [service]):
        raise ValueError("The paired TLS service is not uniquely advertised at the selected address; restore mDNS discovery.")
    rows = [line.split() for line in devices.splitlines() if line.split()[:1] == [service]]
    if len(rows) != 1 or rows[0][1:2] != ["device"] or any(f.startswith("usb:") for f in rows[0]):
        raise ValueError("The paired TLS service must be online by name in 'adb devices -l'; an IP-only connection cannot be verified.")
    ids = [f for f in rows[0] if re.fullmatch(r"transport_id:[1-9][0-9]*", f)]
    if len(ids) != 1:
        raise ValueError("Cannot pin an ADB transport ID for the paired Pixel.")
    return ids[0].split(":")[1]


def require_pixel(model, boot_qemu, kernel_qemu, service, guid, hardware_serial):
    if model != "Pixel 10 Pro" or any(flag not in ("", "0") for flag in (boot_qemu, kernel_qemu)):
        raise ValueError("The selected paired transport is not a physical Pixel 10 Pro.")
    instance = service.removesuffix("." + TLS_TYPE)
    # A user build can restrict reading the GUID property. The Pixel's official
    # instance format also carries the hardware serial followed by a random suffix.
    matches = (guid == instance) if guid else (hardware_serial and instance.startswith(f"adb-{hardware_serial}-"))
    if not matches:
        raise ValueError("The connected phone does not match the selected paired Pixel service.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, help="paired adb-tls-connect service name, or the test emulator serial")
    parser.add_argument("--connect-endpoint", help="also verify the IP:port shown on the paired Pixel against its live TLS service")
    parser.add_argument("--test-emulator", action="store_true", help="only allow the WintodoMobileReview_API36 AVD")
    parser.add_argument("--adb", required=True, type=Path)
    parser.add_argument("--aapt2", required=True, type=Path)
    parser.add_argument("--checks", choices=["all", "publication", "regressions"], default="all")
    parser.add_argument("--apk-root", type=Path, default=REPO / "mobile/androidApp/build/outputs/apk",
                        help="isolated APK output root, or a preserved copy with the same directory layout")
    parser.add_argument("--wait-unlock", type=int, default=0, choices=range(0,301), metavar="SECONDS",
                        help="wait up to five minutes for the owner to unlock the phone; never dismiss keyguard")
    args = parser.parse_args()
    binary = str(args.adb.resolve())
    if args.test_emulator:
        if args.connect_endpoint or not re.fullmatch(r"emulator-\d+", args.serial):
            raise SystemExit("An emulator serial without a Pixel endpoint is required with --test-emulator")
        adb = [binary, "-s", args.serial]
    else:
        try:
            transport = pixel_transport(args.serial, args.connect_endpoint,
                                        checked([binary, "mdns", "services"], "ADB mDNS discovery") if args.connect_endpoint else "",
                                        checked([binary, "devices", "-l"], "ADB transport listing"))
        except ValueError as exc:
            raise SystemExit(str(exc)) from None
        adb = [binary, "-t", transport]  # A reconnect cannot silently retarget installation or cleanup.

    def device(*parts, timeout=60):
        return checked([*adb, *parts], "ADB " + parts[0], timeout)

    model = device("shell", "getprop", "ro.product.model")
    if args.test_emulator:
        if device("shell", "getprop", "ro.boot.qemu") != "1" or device("emu", "avd", "name").splitlines()[0] != "WintodoMobileReview_API36":
            raise SystemExit("Refusing to run on another emulator")
    else:
        try:
            require_pixel(model, device("shell", "getprop", "ro.boot.qemu"), device("shell", "getprop", "ro.kernel.qemu"),
                          args.serial, device("shell", "getprop", "persist.adb.wifi.guid"), device("shell", "getprop", "ro.serialno"))
        except ValueError as exc:
            raise SystemExit(str(exc)) from None
    api = device("shell", "getprop", "ro.build.version.sdk")
    deadline = time.monotonic() + args.wait_unlock
    while "inputRestricted=true" in device("shell", "dumpsys", "window", "policy"):
        if time.monotonic() < deadline:
            time.sleep(min(3,max(0,deadline-time.monotonic())))
            continue
        raise SystemExit("Unlock the authorized test phone before starting the gate.")
    if set(device("shell", "pm", "list", "packages", APP).splitlines()) & {"package:" + APP, "package:" + TEST}:
        raise SystemExit("A syncgate package already exists. No install or uninstall was performed.")
    apks = args.apk_root.resolve()
    installs = [(APP, apks / "debug/androidApp-debug.apk"), (TEST, apks / "androidTest/debug/androidApp-debug-androidTest.apk")]
    for package, apk in installs:
        badging = checked([str(args.aapt2.resolve()), "dump", "badging", str(apk)], "Inspect gate APK")
        if not badging.startswith("package: name='" + package + "'"):
            raise SystemExit("Refusing to install an APK that doesn't have the expected isolated package ID")
    root = REPO / "artifacts/pixel-sync"
    root.mkdir(parents=True, exist_ok=True)
    result = dict(model=model, test_emulator=args.test_emulator, android_api=api, radicale=importlib.metadata.version("Radicale"), runs=[])
    stamp = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%SZ")
    with tempfile.TemporaryDirectory(prefix="fixture-", dir=root) as temporary, ExitStack() as cleanup:
        work = Path(temporary)
        secret = secrets.token_hex(24)
        (work / "users").write_text("fixture:" + secret + "\n")
        cert_config = work / "openssl.cnf"
        cert_config.write_text("[req]\ndistinguished_name=dn\nx509_extensions=extensions\nprompt=no\n"
                               "[dn]\nCN=localhost\n[extensions]\nsubjectAltName=DNS:localhost,IP:127.0.0.1\n"
                               "basicConstraints=critical,CA:TRUE\nextendedKeyUsage=serverAuth\n")
        checked(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "1", "-config", str(cert_config),
                 "-keyout", str(work / "key.pem"), "-out", str(work / "cert.pem")], "Generate fixture certificate")
        with socket.socket() as reserved:
            reserved.bind(("127.0.0.1", 0))
            port = reserved.getsockname()[1]
        cfg = work / "config"
        cfg.write_text(f"[server]\nhosts=127.0.0.1:{port}\nssl=True\ncertificate={work/'cert.pem'}\nkey={work/'key.pem'}\n"
                       f"[auth]\ntype=htpasswd\nhtpasswd_filename={work/'users'}\nhtpasswd_encryption=plain\n"
                       f"[storage]\nfilesystem_folder={work/'storage'}\n[rights]\ntype=owner_only\n[logging]\nlevel=warning\n[web]\ntype=none\n")
        # The config and storage paths are absolute. Do not make the disposable directory
        # a process working directory: Windows can keep that directory locked during shutdown.
        server = subprocess.Popen([sys.executable, "-m", "radicale", "--config", str(cfg)], cwd=root,
                                  stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, creationflags=NO_WINDOW)

        def stop_server():
            server.terminate()
            try:
                server.wait(timeout=10)
            except subprocess.TimeoutExpired:
                server.kill()
                server.wait()
        cleanup.callback(stop_server)
        for _ in range(100):
            if server.poll() is not None:
                raise RuntimeError("Disposable Radicale could not start")
            try:
                with socket.create_connection(("127.0.0.1", port), timeout=.2):
                    break
            except OSError:
                time.sleep(.1)
        else:
            raise RuntimeError("Disposable Radicale was not ready")
        for package, apk in installs:
            ack = device("install", "-t", str(apk), timeout=120)
            if "Success" not in ack:
                raise RuntimeError("Gate APK installation was not acknowledged")
            cleanup.callback(device, "uninstall", package)
        device_port = device("reverse", "tcp:0", "tcp:" + str(port))
        if not device_port.isdecimal() or not 0 < int(device_port) < 65536:
            raise RuntimeError("ADB didn't reserve an isolated reverse port")
        cleanup.callback(device, "reverse", "--remove", "tcp:" + device_port)
        cert = base64.b64encode(ssl.PEM_cert_to_DER_cert((work / "cert.pem").read_text())).decode("ascii")
        for group, name, classes, extras in [
                ("publication", "publication and native return", ["PixelDavPublicationGate", "ManagedCloudListGate"],
                 ["-e", "fixturePort", device_port, "-e", "fixtureSecret", secret, "-e", "fixtureCert", cert]),
                ("regressions", "account form, conflict review, foreground and background sync",
                 ["DavAccountFormTest", "DavConflictReviewTest", "DavRefreshJobTest", "ForegroundCloudSyncTest"], [])]:
            if args.checks not in ("all", group):
                continue
            print("Running " + name + " on the isolated test package", flush=True)
            code, output = run([*adb, "shell", "am", "instrument", "-w", "-e", "class",
                                ",".join(NS + x for x in classes), *extras, TEST + "/androidx.test.runner.AndroidJUnitRunner"], timeout=270)
            clean = output.replace(secret, "[redacted]").replace(cert, "[fixture certificate]")
            match = re.search(r"OK \((\d+) tests?\)", clean)
            ok = code == 0 and match is not None and "FAILURES!!!" not in clean and "INSTRUMENTATION_FAILED" not in clean
            result["runs"].append(dict(name=name, passed=ok, tests=int(match[1]) if match else None))
            (root / (stamp + ".json")).write_text(json.dumps(result, indent=2))
            if not ok:
                (root / (stamp + "-failure.txt")).write_text(clean)
                raise RuntimeError(f"{name} did not pass; see artifacts/pixel-sync/{stamp}-failure.txt")
            captures = [("gate-account-chooser.png", "chooser"), ("gate-connected.png", "connected")] if group == "publication" else [("gate-settings.png", "settings")]
            for source, suffix in captures:
                screenshot = subprocess.run([*adb, "exec-out", "run-as", APP, "cat", "cache/" + source],
                                             capture_output=True, timeout=20, creationflags=NO_WINDOW)
                if screenshot.returncode or not screenshot.stdout.startswith(b"\x89PNG\r\n\x1a\n"):
                    raise RuntimeError("The isolated test screen did not yield its PNG")
                (root / (stamp + "-" + suffix + ".png")).write_bytes(screenshot.stdout)
            print(f"PASS {name}: {match[1]} tests", flush=True)
    if set(device("shell", "pm", "list", "packages", APP).splitlines()) & {"package:" + APP, "package:" + TEST}:
        raise RuntimeError("Isolated package cleanup incomplete")
    result["isolated_packages_removed"] = True
    (root / (stamp + ".json")).write_text(json.dumps(result, indent=2))
    print("Removed both test packages, the dedicated reverse and the per-run server.")


if __name__ == "__main__":
    main()
