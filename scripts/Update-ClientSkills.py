"""Check a pinned client skill or emit a Git patch for review; never install or run its contents."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile


ROOT = Path(__file__).resolve().parents[1]
MANIFEST = ".agents/skills/client-sources.json"
MIRRORS = (".agents/skills", ".claude/skills")


def require(value, message):
    if not value:
        raise ValueError(message)


def git(repo, *args, data=None):
    # A parent git hook may export GIT_DIR or GIT_INDEX_FILE; the scratch index must stay private.
    env = {k: v for k, v in os.environ.items() if k not in {
        "GIT_DIR", "GIT_COMMON_DIR", "GIT_WORK_TREE", "GIT_INDEX_FILE", "GIT_OBJECT_DIRECTORY",
        "GIT_ALTERNATE_OBJECT_DIRECTORIES"}}
    return subprocess.run(["git", "-C", str(repo), *args], input=data, capture_output=True,
                          timeout=120, check=True, env=env).stdout


def safe_path(path):
    parts = path.split("/")
    require(all(re.fullmatch(r"[A-Za-z0-9_-][A-Za-z0-9_.-]*", part) and not part.endswith(".")
                and not re.fullmatch(r"(?:CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])", part.split(".")[0], re.I)
                for part in parts),
            f"Unsupported package path: {path}")
    return path


def add_remote(repo, url):
    require(re.fullmatch(r"https://github\.com/[A-Za-z0-9_-]+/[A-Za-z0-9_.-]+", url),
            "Expected an HTTPS GitHub publisher URL")
    git(repo, "remote", "add", "origin", url)


def fetch(repo, ref):
    require(re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9./_-]*", ref) and ".." not in ref,
            "Expected a Git branch, tag or full commit")
    git(repo, "fetch", "--quiet", "--no-tags", "--depth=1", "--filter=blob:none", "origin", ref)
    return git(repo, "rev-parse", "FETCH_HEAD^{commit}").decode().strip()


def selection(repo, ref, spec):
    """Map only nominated Git blobs. Never check out upstream links, filters or hooks."""
    result = {}
    for source, dest in spec["paths"].items():
        subtree = source.endswith("/")
        base = safe_path(source.rstrip("/"))
        if dest != ".":
            safe_path(dest)
        raw = git(repo, "ls-tree", "-rz", ref, "--", base)
        require(raw, f"Missing selection or license at {ref}: {base}")
        for entry in raw.rstrip(b"\0").split(b"\0"):
            meta, upstream = entry.decode().split("\t")
            mode, kind, oid = meta.split()
            require(kind == "blob" and mode in ("100644", "100755"), f"Not a regular file: {upstream}")
            if subtree:
                require(upstream.startswith(base + "/"), f"Expected a directory: {base}")
                name = ("" if dest == "." else dest + "/") + upstream[len(base) + 1:]
            else:
                require(upstream == base, f"Expected a file: {base}")
                name = dest
            safe_path(name)
            scope = spec["vendoredDirectory"]
            require(scope == "." or name.startswith(safe_path(scope) + "/"), f"Outside vendor scope: {name}")
            require(name.casefold() not in result, f"Duplicate/case-colliding selection: {name}")
            result[name.casefold()] = (name, mode, oid)
    require(0 < len(result) <= 512, "Unexpected number of selected files")
    files = {name: (mode, oid) for name, mode, oid in result.values()}
    require(spec["vendoredDirectory"] != "." or "SKILL.md" in files,
            f"Full skill is missing SKILL.md at {ref}; review the publisher mapping")
    return files


def unmapped_notices(repo, ref, spec):
    mapped = {name.rstrip("/") for name in spec["paths"]}
    notices = {}
    for entry in git(repo, "ls-tree", "-z", ref).split(b"\0"):
        if entry:
            meta, path = entry.decode("utf-8", errors="replace").split("\t", 1)
            if path not in mapped and re.fullmatch(r"(?:NOTICE|LICEN[CS]ES?|COPYING)(?:[._-].*)?", path, re.I):
                notices[path] = meta
    return notices


def fingerprint(repo, files):
    digest = hashlib.sha256()
    for name, (_, oid) in sorted(files.items()):
        require(int(git(repo, "cat-file", "-s", oid)) <= 2 * 1024 * 1024, f"Oversize supplier file: {name}")
        digest.update(name.encode() + b"\0" + hashlib.sha256(git(repo, "cat-file", "blob", oid)).digest())
    return digest.hexdigest()


def verify_mirrors(root, name, scope, supplier, files):
    for prefix in MIRRORS:
        folder = root / prefix / name
        base = folder / scope
        actual = {p.relative_to(folder).as_posix() for p in base.rglob("*") if p.is_file()}
        require(actual == set(files), f"Missing or extra files in {base}")
        entries = git(root, "ls-files", "--stage", "-z", "--", f"{prefix}/{name}/{scope}".removesuffix("/."))
        indexed = {}
        for entry in entries.rstrip(b"\0").split(b"\0") if entries else ():
            meta, path = entry.decode().split("\t")
            mode, oid, stage = meta.split()
            require(stage == "0", f"Unmerged file: {path}")
            indexed[path.removeprefix(f"{prefix}/{name}/")] = (mode, oid)
        require(indexed == files, f"Git index bytes/modes differ from the publisher pin in {base}")
        for path, (mode, oid) in files.items():
            file = folder / path
            require(file.resolve() == file.absolute() and file.read_bytes() == git(supplier, "cat-file", "blob", oid),
                    f"Checkout differs from publisher pin: {file}")
            if os.name != "nt":
                require(bool(file.stat().st_mode & 0o100) == (mode == "100755"), f"Checkout mode differs: {file}")


def manifest_update(raw, name, old, new, checksum):
    # Keep unrelated, possibly community-maintained adapter metadata byte-for-byte.
    match = re.search(re.escape(json.dumps(name)) + r"\s*:\s*(?=\{)", raw)
    require(match, "Missing upstream record")
    spec, length = json.JSONDecoder().raw_decode(raw[match.end():])
    require(spec == old, "Ambiguous upstream record")
    body = raw[match.end():match.end() + length]
    for key, value in (("commit", new), ("sha256", checksum)):
        body, n = re.subn(r'("' + key + r'"\s*:\s*")' + old[key] + '"', r"\g<1>" + value + '"', body)
        require(n == 1, f"Missing or ambiguous {key}")
    return raw[:match.end()] + body + raw[match.end() + length:]


def tree(repo, name, files, manifest):
    oid = git(repo, "hash-object", "-w", "--stdin", data=manifest.encode()).decode().strip()
    entries = {MANIFEST: ("100644", oid)}
    entries.update({f"{prefix}/{name}/{path}": blob for prefix in MIRRORS for path, blob in files.items()})
    git(repo, "read-tree", "--empty")
    git(repo, "update-index", "-z", "--index-info",
        data=b"".join(f"{mode} {oid}\t{path}\0".encode() for path, (mode, oid) in entries.items()))
    return git(repo, "write-tree").decode().strip()


def prepare(root, name, ref="HEAD", output=None, review_code=False):
    root = root.resolve()
    raw = (root / MANIFEST).read_text(encoding="utf-8")
    require(re.fullmatch(r"[a-z0-9-]+", name), "Invalid skill name")
    sources = json.loads(raw)["upstreams"]
    require(name in sources, f"Unknown publisher skill: {name}")
    spec = sources[name]
    pin = spec["commit"]
    require(re.fullmatch("[0-9a-f]{40}", pin), "Expected full publisher commit")
    if output:
        require(output.suffix == ".patch" and not output.exists(), "Use a new .patch file")
    with tempfile.TemporaryDirectory() as tmp:
        repo = Path(tmp)
        git(repo, "init", "--bare", "--quiet")
        add_remote(repo, spec["repository"])
        candidate = fetch(repo, ref)
        if candidate != pin:
            require(fetch(repo, pin) == pin, "Could not resolve pinned publisher commit")
        old = selection(repo, pin, spec)
        require(fingerprint(repo, old) == spec["sha256"], "Upstream bytes do not match the manifest digest")
        verify_mirrors(root, name, spec["vendoredDirectory"], repo, old)
        print(f"{name}: {pin} -> {candidate}")
        new = old if candidate == pin else selection(repo, candidate, spec)
        if candidate != pin:
            prior, now = (unmapped_notices(repo, rev, spec) for rev in (pin, candidate))
            changed = [p for p in sorted(prior.keys() | now.keys()) if prior.get(p) != now.get(p)]
            require(not changed, "Unmapped publisher license/notice changed; review source mapping: " + ", ".join(changed))
        paths = old.keys() | new.keys()
        require(len(paths) == len({p.casefold() for p in paths}), "Case-only rename needs manual review")
        if old == new:
            print("Selected files unchanged; no patch.")
            return
        code = []
        for path in sorted(paths):
            if old.get(path) == new.get(path):
                continue
            status = "A" if path not in old else "D" if path not in new else "M"
            is_code = (any(mode == "100755" for mode, _ in (old.get(path, ("", "")), new.get(path, ("", ""))))
                       or not (path.lower().endswith((".md", ".txt")) or Path(path).name in ("NOTICE", "LICENSE")))
            print(f"  {status} {path}" + (" [code/mode review]" if is_code else ""))
            if is_code:
                code.append(path)
        if not output:
            return
        require(not code or review_code, "Inspect publisher code changes before requesting a patch with --review-code")
        updated = manifest_update(raw, name, spec, candidate, fingerprint(repo, new))
        before, after = tree(repo, name, old, raw), tree(repo, name, new, updated)
        patch = git(repo, "diff-tree", "-p", "--binary", "--full-index", "--no-renames", "--no-ext-diff", before, after)
        with output.open("xb") as stream:
            stream.write(patch)
        print(f"Review {output}; no checkout files were updated.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("skill")
    parser.add_argument("--ref", default="HEAD", help="publisher branch, tag or full commit (default: remote HEAD)")
    parser.add_argument("--patch", type=Path, help="write a reviewable Git diff to a new .patch file")
    parser.add_argument("--review-code", action="store_true", help="include code changes for manual review, never execute them")
    args = parser.parse_args()
    try:
        prepare(ROOT, args.skill, args.ref, args.patch, args.review_code)
    except (KeyError, ValueError, OSError, subprocess.SubprocessError) as exc:
        sys.exit(f"Client skill check failed: {exc}")
