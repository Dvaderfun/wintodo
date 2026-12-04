"""Exercise the publisher update path with real Git objects; no network or global installation."""

from contextlib import redirect_stdout
import hashlib
import importlib.util
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

SCRIPT = Path(__file__).resolve().parents[2] / "scripts/Update-ClientSkills.py"
SPEC = importlib.util.spec_from_file_location("update_client_skills", SCRIPT)
U = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(U)


def put(root, name, data):
    path = root / name
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)


def commit(repo):
    U.git(repo, "add", "-A")
    U.git(repo, "-c", "commit.gpgSign=false", "-c", "user.name=test", "-c", "user.email=t@example.invalid",
          "commit", "-qm", "fixture")
    return U.git(repo, "rev-parse", "HEAD").decode().strip()


class ClientSkillUpdates(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.src = Path(tmp.name) / "publisher"
        self.root = Path(tmp.name) / "checkout"
        for repo in (self.src, self.root):
            repo.mkdir()
            U.git(repo, "init", "--quiet")
            U.git(repo, "config", "core.autocrlf", "false")
        self.output = Path(tmp.name) / "update.patch"
        before = {"references/old.md": b"old\n", "references/LICENSE": b"terms\n"}
        put(self.src, "docs/old.md", before["references/old.md"])
        put(self.src, "LICENSE", before["references/LICENSE"])
        pin = commit(self.src)
        digest = hashlib.sha256()
        for path, contents in sorted(before.items()):
            digest.update(path.encode() + b"\0" + hashlib.sha256(contents).digest())
        self.name = "test-adapter"
        vendor = {"repository": "https://github.com/example/publisher", "commit": pin,
                  "vendoredDirectory": "references", "sha256": digest.hexdigest(),
                  "paths": {"docs/": "references", "LICENSE": "references/LICENSE"}}
        put(self.root, U.MANIFEST, (json.dumps({"upstreams": {self.name: vendor}}, indent=2) + "\n").encode())
        for mirror in U.MIRRORS:
            put(self.root, f"{mirror}/{self.name}/SKILL.md", b"project-owned instructions\n")
            for path, contents in before.items():
                put(self.root, f"{mirror}/{self.name}/{path}", contents)
        commit(self.root)
        remote = patch.object(U, "add_remote", side_effect=lambda repo, _: U.git(repo, "remote", "add",
                                                                                 "origin", self.src.as_uri()))
        remote.start()
        self.addCleanup(remote.stop)

    def test_update_applies_exact_supplier_bytes_to_both_mirrors_without_touching_adapter(self):
        (self.src / "docs/old.md").unlink()
        put(self.src, "docs/new.md", b"new bytes with no terminating newline")
        put(self.src, "LICENSE", b"terms v2\n")
        latest = commit(self.src)
        with redirect_stdout(io.StringIO()) as status:
            U.prepare(self.root, self.name, output=self.output)
        self.assertIn("A references/new.md", status.getvalue())
        self.assertIn("D references/old.md", status.getvalue())
        self.assertEqual(b"", U.git(self.root, "status", "--porcelain"))
        U.git(self.root, "apply", "--check", "--index", str(self.output))
        U.git(self.root, "apply", "--index", str(self.output))
        for mirror in U.MIRRORS:
            folder = self.root / mirror / self.name
            self.assertEqual(b"project-owned instructions\n", (folder / "SKILL.md").read_bytes())
            self.assertEqual(b"terms v2\n", (folder / "references/LICENSE").read_bytes())
            self.assertEqual(b"new bytes with no terminating newline", (folder / "references/new.md").read_bytes())
            self.assertFalse((folder / "references/old.md").exists())
        self.assertEqual(latest, json.loads((self.root / U.MANIFEST).read_bytes())["upstreams"][self.name]["commit"])
        self.output.unlink()
        U.prepare(self.root, self.name, output=self.output)
        self.assertFalse(self.output.exists())

    def test_noop_when_publisher_changes_elsewhere_and_divergent_mirror_blocks_even_noop(self):
        put(self.src, "unselected.md", b"unrelated\n")
        commit(self.src)
        U.prepare(self.root, self.name, output=self.output)
        self.assertFalse(self.output.exists())
        put(self.root, f"{U.MIRRORS[1]}/{self.name}/references/old.md", b"modified locally\n")
        with self.assertRaisesRegex(ValueError, "Checkout differs"):
            U.prepare(self.root, self.name, output=self.output)
        self.assertFalse(self.output.exists())

    def test_new_helper_needs_explicit_review_and_retains_executable_mode(self):
        put(self.src, "docs/example.sh", b"#!/bin/sh\nexit 0\n")
        (self.src / "docs/example.sh").chmod(0o755)
        U.git(self.src, "add", "--chmod=+x", "docs/example.sh")
        commit(self.src)
        with self.assertRaisesRegex(ValueError, "review-code"):
            U.prepare(self.root, self.name, output=self.output)
        self.assertFalse(self.output.exists())
        U.prepare(self.root, self.name, output=self.output, review_code=True)
        U.git(self.root, "apply", "--index", str(self.output))
        for mirror in U.MIRRORS:
            stage = U.git(self.root, "ls-files", "--stage", f"{mirror}/{self.name}/references/example.sh")
            self.assertTrue(stage.startswith(b"100755 "))

    def test_new_unmapped_apache_notice_blocks_proposal_even_if_selected_files_unchanged(self):
        put(self.src, "NOTICE", b"New redistribution notice\n")
        commit(self.src)
        with self.assertRaisesRegex(ValueError, "review source mapping: NOTICE"):
            U.prepare(self.root, self.name, output=self.output)
        self.assertFalse(self.output.exists())

    def test_full_package_must_retain_its_skill_entrypoint(self):
        spec = {"paths": {"docs/": "."}, "vendoredDirectory": "."}
        put(self.src, "docs/SKILL.md", b"skill instructions\n")
        old = commit(self.src)
        (self.src / "docs/SKILL.md").unlink()
        new = commit(self.src)
        self.assertIn("SKILL.md", U.selection(self.src, old, spec))
        with self.assertRaisesRegex(ValueError, "missing SKILL.md"):
            U.selection(self.src, new, spec)
