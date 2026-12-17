"""Contract with the reserved Store family and the tag job's GitHub protection check."""
import os
from pathlib import Path
import subprocess
import unittest
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[2]


class StoreSubmissionTests(unittest.TestCase):
    def test_reserved_family_and_publisher_survive_packaging_edits(self):
        app = ROOT / "src/Wintodo.App"
        manifest = ET.parse(app / "Package.appxmanifest")
        identity = manifest.find("{*}Identity")
        self.assertEqual("47371DermenzhyStudio.Wintodo", identity.get("Name"))
        self.assertEqual("CN=03D194EC-2260-464A-80F9-EF22C07F62D0", identity.get("Publisher"))
        display = manifest.findtext("{*}Properties/{*}PublisherDisplayName")
        label = ET.parse(app / "Strings/en-US/Resources.resw").findtext("data[@name='PublisherDisplayName']/value")
        self.assertEqual(("Univera LLC", "Univera LLC"), (display, label))

    def test_only_protected_tag_and_confirmed_main_proceed(self):
        # Exercise the actual tag guard without a token, remote mutation or tag.
        result = subprocess.run(["pwsh", "-NoProfile", "-NonInteractive", "-Command", """
function gh {
    if (($args -join ' ') -cne 'api repos/{owner}/{repo}/branches/main --jq .protected') { throw 'Unexpected query' }
    $global:LASTEXITCODE = $global:apiCode
    $global:apiValue
}
foreach ($row in @(
    @('push','refs/tags/v1.0.0','true','true',0,$true),
    @('push','refs/tags/v1.0.0','false','true',0,$false),
    @('push','refs/tags/v1.0.0','true','false',0,$false),
    @('push','refs/tags/v1.0.0','true','true',1,$false),
    @('push','refs/tags/v1.0.0','true','',0,$false),
    @('pull_request','refs/pull/1/merge','true','true',0,$false),
    @('push','refs/heads/main','true','true',0,$false))) {
    $env:GITHUB_EVENT_NAME,$env:GITHUB_REF,$env:GITHUB_REF_PROTECTED,$global:apiValue,$global:apiCode,$expected = $row
    try { & ./scripts/Assert-StoreRefProtection.ps1; $allowed = $true } catch { $allowed = $false; $reason = $_.Exception.Message }
    if ($allowed -ne $expected) { throw "Incorrect decision for [$row]: $reason" }
}
exit 0
"""], cwd=ROOT, capture_output=True, text=True, timeout=30)
        self.assertEqual(0, result.returncode, result.stderr)

    def test_msbuild_imports_the_store_release_environment_for_both_targets(self):
        # Evaluate the same properties as the release job, without acquiring a
        # registration, restoring packages, or starting a Store operation.
        for platform in ("x64", "ARM64"):
            for cloud in (False, True):
                with self.subTest(platform=platform, cloud=cloud):
                    env = os.environ.copy()
                    for name in ("WintodoStoreRelease", "WintodoStoreQualification", "WintodoCloudRegistrationFile", "DefineConstants"):
                        env.pop(name, None)
                    if cloud:
                        env.update(WintodoStoreRelease="true", WintodoCloudRegistrationFile=str(ROOT / "WintodoCloud.json"))
                    result = subprocess.run(["dotnet", "msbuild", "src/Wintodo.App/Wintodo.csproj",
                                             "-p:Configuration=Release", f"-p:Platform={platform}",
                                             "-getProperty:DefineConstants"], cwd=ROOT, env=env,
                                            capture_output=True, text=True, timeout=60)
                    self.assertEqual(0, result.returncode, result.stderr)
                    flags = {flag for flag in result.stdout.strip().split(";") if flag.startswith("WINTODO_")}
                    expected = {"WINTODO_STORE_RELEASE", "WINTODO_STORE_BILLING", "WINTODO_CLOUD_REGISTRATION"}
                    self.assertEqual(expected if cloud else set(), flags)
