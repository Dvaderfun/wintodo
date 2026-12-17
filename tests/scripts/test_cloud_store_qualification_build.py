"""Exercise the Windows flight builder's preflight without a network or a distributable."""
from pathlib import Path
import os
import shutil
import subprocess
import sys
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[2]


@unittest.skipUnless(sys.platform == "win32" and shutil.which("pwsh"), "Windows package builder")
class QualificationPreflightTests(unittest.TestCase):
    def test_failed_production_preflight_stops_before_build_and_preserves_public_manifest(self):
        with tempfile.TemporaryDirectory() as temporary:
            repo = Path(temporary)
            for path in ("src/Wintodo.App/Package.appxmanifest", "scripts/Build-CloudStoreQualification.ps1",
                         "scripts/Test-ReleasePackage.py", "scripts/Test-ReleasePrivacy.py", ".editorconfig",
                         "scripts/windowsappsdk-2.7.0-vendor-profile.json",
                         "Directory.Build.props", "Directory.Build.targets", "Directory.Packages.props",
                         "global.json", "NuGet.Config"):
                (repo / path).parent.mkdir(parents=True, exist_ok=True)
                shutil.copyfile(ROOT / path, repo / path)
            manifest = repo / "src/Wintodo.App/Package.appxmanifest"
            original = manifest.read_bytes()
            # This deliberately failing stand-in never returns a registration. The
            # helper must request the fixed Windows production path and stop here.
            (repo / "scripts/Prepare-CloudRegistration.py").write_text(
                "import pathlib, runpy, sys, xml.etree.ElementTree as ET\n"
                "assert runpy.run_path('scripts/Test-ReleasePrivacy.py')['reviewed_vendor_entries']()\n"
                "assert sys.argv[1:4] == ['--production-dev', 'windows', '--output']\n"
                "assert not pathlib.Path(sys.argv[4]).exists()\n"
                "node = ET.parse('src/Wintodo.App/Package.appxmanifest').getroot().find('{*}Identity')\n"
                "assert node.get('Name') == '47371DermenzhyStudio.Wintodo'\n"
                "assert node.get('Publisher') == 'CN=03D194EC-2260-464A-80F9-EF22C07F62D0'\n"
                "assert node.get('Version') == '59999.0.0.0'\n"
                "sys.exit('expected production preflight failure')\n", encoding="utf-8")
            for args in (["init", "-q"], ["add", "."],
                         ["-c", "user.email=fixture@invalid", "-c", "user.name=Fixture", "commit", "-qm", "fixture"]):
                subprocess.run(["git", *args], cwd=repo, capture_output=True, check=True)
            cmd = "& ./scripts/Build-CloudStoreQualification.ps1 -PackageVersion 59999.0.0.0 -Python $env:QUALIFICATION_TEST_PYTHON -PythonArgs @()"
            env = dict(os.environ, QUALIFICATION_TEST_PYTHON=sys.executable)
            for name in ("WintodoStoreQualification", "WintodoStoreRelease", "WintodoCloudRegistrationFile", "DefineConstants"):
                env.pop(name, None)
            run = subprocess.run(["pwsh", "-NoProfile", "-Command", cmd], cwd=repo, env=env,
                                 capture_output=True, text=True, timeout=45)
            self.assertNotEqual(0, run.returncode)
            self.assertIn("expected production preflight failure", run.stdout + run.stderr)
            self.assertEqual(original, manifest.read_bytes())
            self.assertFalse(list((repo / "artifacts/store-qualification").glob("*-*/build.json")))
            self.assertFalse(list(repo.rglob("*.msix")))
