"""Run the same handoff on a fresh official Nextcloud container; see README.md."""
import json
import ssl
import subprocess
import sys
import time
import urllib.error
import urllib.request
import uuid
from fixture import fixture, handoff

# Official Nextcloud 33 Apache, Linux amd64. The gate prints the installed patch version.
IMAGE = "docker.io/library/nextcloud@sha256:dac919ead1963ff3a4e1548c879ed95dd59007b273559eaacae11081a0385ed1"


def main(args):
    podman = ["podman"]
    if "--" in args:
        at = args.index("--")
        podman, args = args[:at], args[at + 1:]
    if not podman or not args:
        raise SystemExit("Pass [podman-command ... --] the mobile handoff command")

    def container(*command, **options):
        return subprocess.run([*podman, *command], check=True, **options)

    name = "wintodo-dav-" + uuid.uuid4().hex
    with fixture("nextcloud") as (work, env):
        secret = name + "-login"
        container("secret", "create", secret, "-", input=env["WINTODO_DAV_TEST_SECRET"].encode(),
                  stdout=subprocess.DEVNULL)
        try:
            container("run", "--detach", "--name", name, "--publish", "127.0.0.1::443",
                      "--secret", secret, "--env", "NEXTCLOUD_ADMIN_PASSWORD_FILE=/run/secrets/" + secret,
                      "--env", "NEXTCLOUD_ADMIN_USER=fixture", "--env", "SQLITE_DATABASE=fixture",
                      "--env", "NEXTCLOUD_TRUSTED_DOMAINS=127.0.0.1", IMAGE, stdout=subprocess.DEVNULL)
            try:
                # The stock Debian TLS site uses these paths. Pass the fixture key on stdin;
                # neither it nor a volume containing task data is mounted from the host.
                for filename, target in (("key.pem", "/etc/ssl/private/ssl-cert-snakeoil.key"),
                                         ("cert.pem", "/etc/ssl/certs/ssl-cert-snakeoil.pem")):
                    container("exec", "-i", name, "sh", "-c", 'umask 077; cat > "$1"', "sh", target,
                              input=(work / filename).read_bytes())
                container("exec", name, "sh", "-ec",
                          "a2enmod ssl; a2ensite default-ssl; "
                          "if test -s /var/run/apache2/apache2.pid; then apachectl -k graceful; fi",
                          stdout=subprocess.DEVNULL)
                address = container("port", name, "443/tcp", capture_output=True, text=True).stdout.strip()
                host, port = address.rsplit(":", 1)
                if host != "127.0.0.1" or not 0 < int(port) < 65536:
                    raise RuntimeError("Expected a private loopback port")
                base = "https://" + address
                trust = ssl.create_default_context(cafile=str(work / "cert.pem"))
                for _ in range(180):
                    try:
                        with urllib.request.urlopen(base + "/status.php", context=trust, timeout=3) as response:
                            status = json.load(response)
                        if status["installed"] and not status["maintenance"]:
                            print("Nextcloud " + status["versionstring"] + " ready on loopback", flush=True)
                            break
                    except (OSError, urllib.error.URLError, ValueError):
                        pass
                    time.sleep(1)
                else:
                    raise RuntimeError("The disposable Nextcloud server did not become ready")
                handoff(args, env, base + "/remote.php/dav/")
            finally:
                container("rm", "--force", "--volumes", name, stdout=subprocess.DEVNULL)
        finally:
            container("secret", "rm", secret, stdout=subprocess.DEVNULL)


if __name__ == "__main__":
    main(sys.argv[1:])
