"""Fresh task stores and a certificate trusted only by the two handoff clients."""
from contextlib import contextmanager
import hashlib
import os
from pathlib import Path
import secrets
import ssl
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[2]


@contextmanager
def fixture(provider):
    base = REPO / "artifacts/android-caldav-live"
    base.mkdir(parents=True, exist_ok=True)
    work = Path(tempfile.mkdtemp(prefix=provider + "-", dir=base))
    project = HERE / "WindowsPeer/WindowsPeer.csproj"
    subprocess.run(["dotnet", "build", str(project), "-p:Platform=x64", "--nologo"], cwd=REPO, check=True)
    dll, = (project.parent / "bin/x64/Debug").rglob("WindowsPeer.dll")
    config = work / "openssl.cnf"
    config.write_text("[req]\ndistinguished_name=dn\nx509_extensions=extensions\nprompt=no\n"
                      "[dn]\nCN=localhost\n[extensions]\nsubjectAltName=DNS:localhost,IP:127.0.0.1\n"
                      "basicConstraints=critical,CA:TRUE\nextendedKeyUsage=serverAuth\n")
    try:
        subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "1",
                        "-config", str(config), "-keyout", "key.pem", "-out", "cert.pem"], cwd=work,
                       check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        pin = hashlib.sha256(ssl.PEM_cert_to_DER_cert((work / "cert.pem").read_text())).hexdigest()
        yield work, dict(os.environ, WINTODO_DAV_TEST_DIR=str(work), WINTODO_DAV_TEST_WINDOWS=str(dll),
                         WINTODO_DAV_TEST_SECRET=secrets.token_urlsafe(32), WINTODO_DAV_TEST_CERT_SHA256=pin)
    finally:
        for name in ("key.pem", "users"):
            (work / name).unlink(missing_ok=True)


def handoff(command, env, url):
    command = list(command)
    executable = REPO / command[0]
    if executable.is_file():
        command[0] = str(executable.resolve())
    subprocess.run(command, cwd=REPO, env=dict(env, WINTODO_DAV_TEST_URL=url), check=True)
