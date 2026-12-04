"""Prepare the Windows sign-in asset from the publisher's public broker and Cloud endpoints."""
import argparse
import json
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, build_opener


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def fetch(url, read_body):
    # No ambient browser cookies, bearer tokens or DAV credentials.
    try:
        response = build_opener(NoRedirect()).open(url, timeout=12)
    except HTTPError as error:
        response = error
    with response:
        body = response.read(65537) if read_body and response.status == 200 else b""
        if len(body) > 65536:
            raise ValueError("The broker discovery document is too large.")
        return response.status, response.headers, body


def https_url(value):
    if not isinstance(value, str) or len(value) > 2048 or not value.isascii() or any(
            not 33 <= ord(char) <= 126 or char in '\\?#' for char in value):
        raise ValueError("A public HTTPS URL without a query or fragment is required.")
    url = urlsplit(value)
    if url.scheme != "https" or not url.hostname or url.username is not None or url.password is not None or url.port == 0:
        raise ValueError("Use an HTTPS URL without embedded credentials.")
    return url


def prepare(issuer, api_origin, client_id, scope, get=fetch):
    broker, api = https_url(issuer), https_url(api_origin)
    if api.path not in ("", "/"):
        raise ValueError("The Cloud API origin must not include a path.")
    if (not all(s and s.isascii() and all(33 <= ord(c) <= 126 for c in s) for s in (client_id, scope))
            or len(client_id) > 255 or any(c in client_id for c in "*,?")
            or len(scope) > 512 or scope.split("/")[-1] != "CloudSync.Access"):
        raise ValueError("Supply the native public client ID and delegated CloudSync.Access scope.")
    direct = issuer == api_origin.rstrip("/") and scope == "CloudSync.Access"
    discovery = "oauth-authorization-server" if direct else "openid-configuration"
    status, _, body = get(issuer.rstrip("/") + "/.well-known/" + discovery, True)
    if status != 200:
        raise ValueError("The broker did not return its discovery document directly.")
    metadata = json.loads(body)
    if not isinstance(metadata, dict) or metadata.get("issuer") != issuer:
        raise ValueError("The published issuer does not exactly match the configured broker.")
    capabilities = {"code_challenge_methods_supported": "S256", "response_types_supported": "code"}
    if direct:
        capabilities.update(scopes_supported=scope, grant_types_supported="authorization_code",
                            token_endpoint_auth_methods_supported="none")
        if (metadata.get("authorization_endpoint") != issuer + "/authorize" or
                metadata.get("token_endpoint") != issuer + "/token"):
            raise ValueError("Unexpected Wintodo Cloud authorization or token endpoint.")
    for key, required in capabilities.items():
        if (direct or key in metadata) and (not isinstance(metadata.get(key), list) or required not in metadata[key]):
            raise ValueError("The broker does not advertise a compatible public-client authorization code flow.")
    # A Wintodo session is an opaque bearer, not an ID token. A legacy OIDC issuer still needs keys.
    for key in (("authorization_endpoint", "token_endpoint") if direct else
                ("authorization_endpoint", "token_endpoint", "jwks_uri")):
        endpoint = https_url(metadata.get(key))
        if (endpoint.hostname, endpoint.port or 443) != (broker.hostname, broker.port or 443):
            raise ValueError("The native clients and managed service require same-origin broker endpoints.")
    origin = api_origin.rstrip("/") + "/"
    status, headers, _ = get(origin + "v1/account/status", False)
    if status != 401 or headers.get("WWW-Authenticate", "").lower() != 'bearer realm="wintodo cloud"':
        raise ValueError("This is not a Wintodo Cloud account endpoint. A DAV-only pilot cannot accept sign-in.")
    return {"ApiOrigin": origin, "AuthorizationEndpoint": metadata["authorization_endpoint"],
            "TokenEndpoint": metadata["token_endpoint"], "ClientId": client_id, "Scope": scope}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("issuer", "api-origin", "windows-client-id", "scope"):
        parser.add_argument("--" + name, required=True)
    parser.add_argument("--output", type=Path, required=True, help="New file for WintodoCloudRegistrationFile.")
    args = parser.parse_args()
    try:
        config = prepare(args.issuer, args.api_origin, args.windows_client_id, args.scope)
        # Do not silently replace an existing publisher registration.
        with args.output.open("x", encoding="utf-8") as output:
            json.dump(config, output, indent=2)
            output.write("\n")
    except FileExistsError:
        parser.exit(1, "The output file already exists. Choose a new output path.\n")
    except (URLError, TimeoutError, OSError, ValueError) as error:
        # Never print provider response bodies.
        parser.exit(1, f"Could not prepare the sign-in registration: {error}\n")
    print("Prepared the public Windows registration. Native redirects and provider sign-in still need a test account.")


if __name__ == "__main__":
    main()
