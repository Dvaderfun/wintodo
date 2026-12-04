"""Publisher registration must select the account service, never the two-user DAV pilot."""
import importlib.util
import json
from pathlib import Path
import unittest


script = Path(__file__).resolve().parents[2] / "scripts" / "Prepare-CloudRegistration.py"
spec = importlib.util.spec_from_file_location("cloud_registration", script)
registration = importlib.util.module_from_spec(spec)
spec.loader.exec_module(registration)


class CloudRegistrationTests(unittest.TestCase):
    issuer = "https://identity.example.invalid/tenant"
    origin = "https://tasks.example.invalid"

    def prepare(self, claims=None, status=401, challenge='Bearer realm="Wintodo Cloud"'):
        expected = [self.issuer + "/.well-known/openid-configuration", self.origin + "/v1/account/status"]
        metadata = {"issuer": self.issuer, "authorization_endpoint": self.issuer + "/authorize",
                    "token_endpoint": self.issuer + "/token", "jwks_uri": self.issuer + "/keys",
                    "code_challenge_methods_supported": ["S256"], "response_types_supported": ["code"]}
        metadata.update(claims or {})

        def get(url, read_body):
            self.assertEqual(expected.pop(0), url)
            return ((200, {}, json.dumps(metadata).encode()) if read_body
                    else (status, {"WWW-Authenticate": challenge}, b""))
        return registration.prepare(self.issuer, self.origin, "win-native", "api://tasks/CloudSync.Access", get)

    def test_build_asset_uses_verified_metadata_and_contains_only_public_inputs(self):
        self.assertEqual(self.prepare(), {"ApiOrigin": self.origin + "/", "ClientId": "win-native",
                         "Scope": "api://tasks/CloudSync.Access", "AuthorizationEndpoint": self.issuer + "/authorize",
                         "TokenEndpoint": self.issuer + "/token"})

    def direct(self, changes=None, discovery_status=200):
        metadata = {
            "issuer": self.origin, "authorization_endpoint": self.origin + "/authorize",
            "token_endpoint": self.origin + "/token", "scopes_supported": ["CloudSync.Access"],
            "code_challenge_methods_supported": ["S256"], "response_types_supported": ["code"],
            "token_endpoint_auth_methods_supported": ["none"], "grant_types_supported": ["authorization_code"],
        }
        metadata.update(changes or {})
        def get(url, read_body):
            if read_body:
                self.assertEqual(url, self.origin + "/.well-known/oauth-authorization-server")
                return discovery_status, {}, json.dumps(metadata).encode()
            self.assertEqual(url, self.origin + "/v1/account/status")
            return 401, {"WWW-Authenticate": 'Bearer realm="Wintodo Cloud"'}, b""
        return registration.prepare(self.origin, self.origin + "/", "win-native", "CloudSync.Access", get)

    def test_direct_account_service_does_not_issue_id_tokens_or_need_signing_keys(self):
        asset = self.direct()
        self.assertEqual(asset["AuthorizationEndpoint"], self.origin + "/authorize")
        self.assertEqual(asset["TokenEndpoint"], self.origin + "/token")
        self.assertEqual(asset["Scope"], "CloudSync.Access")

    def test_direct_registration_fails_closed_on_missing_metadata_or_wrong_endpoint_or_flow(self):
        for changes, status in (({}, 404), ({}, 302), ({"token_endpoint": self.origin + "/other"}, 200),
                                ({"scopes_supported": ["openid"]}, 200),
                                ({"code_challenge_methods_supported": ["plain"]}, 200)):
            with self.subTest(changes=changes, status=status), self.assertRaises(ValueError):
                self.direct(changes, status)

    def test_dav_only_pilot_public_status_and_redirect_are_not_account_registration(self):
        for status, challenge in ((401, 'Basic realm="Univera CalDAV fixture"'), (200, ""), (302, "")):
            with self.subTest(status=status), self.assertRaises(ValueError):
                self.prepare(status=status, challenge=challenge)

    def test_refuses_invalid_client_or_resource_scope_before_any_request(self):
        for client, scope in (("android,windows", "CloudSync.Access"), ("x" * 256, "CloudSync.Access"),
                              ("public-native", "User.Read")):
            with self.subTest(client=client, scope=scope), self.assertRaises(ValueError):
                registration.prepare(self.issuer, self.origin, client, scope, lambda *_: self.fail("Unexpected HTTP request"))

    def test_mismatched_issuer_and_incompatible_authorization_endpoints_rejected(self):
        for claims in ({"issuer": self.issuer + "/other"}, {"token_endpoint": "https://other.example.invalid/token"},
                       {"jwks_uri": "http://identity.example.invalid/keys"}, {"code_challenge_methods_supported": ["plain"]}):
            with self.subTest(claims=claims), self.assertRaises(ValueError):
                self.prepare(claims)
