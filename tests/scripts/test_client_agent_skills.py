"""A fresh checkout must give both agents the same skills and exact supplier files."""

import hashlib
import json
from pathlib import Path
import unittest


ROOT = Path(__file__).resolve().parents[2]
CANONICAL = ROOT / ".agents/skills"
MIRROR = ROOT / ".claude/skills"
MANIFEST = json.loads((CANONICAL / "client-sources.json").read_text(encoding="utf-8"))


def file_hashes(directory, relative_to):
    return {file.relative_to(relative_to).as_posix(): hashlib.sha256(file.read_bytes()).digest()
            for file in directory.rglob("*") if file.is_file()}


class ClientSkillTests(unittest.TestCase):
    def test_both_agents_get_the_complete_skill(self):
        for name in sorted(set(MANIFEST["projectSkills"]) | MANIFEST["upstreams"].keys()):
            with self.subTest(skill=name):
                source, mirror = CANONICAL / name, MIRROR / name
                files = file_hashes(source, source)
                self.assertIn("SKILL.md", files)
                self.assertEqual(files, file_hashes(mirror, mirror))

    def test_vendored_instructions_references_and_licenses_match_reviewed_bytes(self):
        for name, vendor in MANIFEST["upstreams"].items():
            with self.subTest(skill=name):
                root = CANONICAL / name
                files = file_hashes(root / vendor["vendoredDirectory"], root)
                digest = hashlib.sha256()
                for path, content_hash in sorted(files.items()):
                    digest.update(path.encode("utf-8") + b"\0" + content_hash)
                self.assertEqual(vendor["sha256"], digest.hexdigest())


if __name__ == "__main__":
    unittest.main()
