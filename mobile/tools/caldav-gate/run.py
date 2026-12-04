"""Run a mobile handoff command against a new loopback Radicale account and the Windows sync engine.

Use a project-local Python environment containing Radicale; see README.md. No system trust changes.
"""
import socket
import subprocess
import sys
import time
from fixture import fixture, handoff


def main():
    if len(sys.argv) < 2:
        raise SystemExit("Pass the mobile gate command after run.py")
    with fixture("handoff") as (work, env):
        radicale(work, env)


def radicale(work, env):
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    (work / "users").write_text("fixture:" + env["WINTODO_DAV_TEST_SECRET"] + "\n")
    cfg = work / "config"
    cfg.write_text(f"[server]\nhosts=127.0.0.1:{port}\nssl=True\ncertificate={work / 'cert.pem'}\n"
                   f"key={work / 'key.pem'}\n[auth]\ntype=htpasswd\nhtpasswd_filename={work / 'users'}\n"
                   f"htpasswd_encryption=plain\n[storage]\nfilesystem_folder={work / 'storage'}\n"
                   "[rights]\ntype=owner_only\n[logging]\nlevel=warning\n[web]\ntype=none\n")
    no_window = getattr(subprocess, "CREATE_NO_WINDOW", 0)
    with (work / "server.log").open("w") as log:
        server = subprocess.Popen([sys.executable, "-m", "radicale", "--config", str(cfg)], cwd=work,
                                  stdout=log, stderr=log, creationflags=no_window)
        try:
            for _ in range(100):
                if server.poll() is not None:
                    raise RuntimeError(f"Radicale startup failed; see {log.name}")
                try:
                    with socket.create_connection(("127.0.0.1", port), timeout=.3):
                        break
                except OSError:
                    time.sleep(.1)
            else:
                raise RuntimeError("Radicale did not start")
            handoff(sys.argv[1:], env, f"https://127.0.0.1:{port}/")
        finally:
            server.terminate()
            try:
                server.wait(timeout=8)
            except subprocess.TimeoutExpired:
                server.kill()
                server.wait()


if __name__ == "__main__":
    main()
