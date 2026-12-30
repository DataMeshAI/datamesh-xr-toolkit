#!/usr/bin/env python3
# Copyright 2026 DataMesh
# SPDX-License-Identifier: Apache-2.0

"""Fails when a committed text file (or a commit message) contains a term from a term list kept outside the repository.

The toolkit is a general-purpose library: names that belong to one product, one deployment or one organisation must not
enter it. The list of such terms is private and is never committed. It is read from:
- the PRODUCT_TERMS environment variable (CI sets it from a repository secret), or
- the file named by --terms-file or the PRODUCT_TERMS_FILE environment variable.

List format: one term per line, matched case-insensitively anywhere in the text (so a name is also caught inside an
identifier). Blank lines and lines starting with # are ignored. A line starting with `re:` is a Python regular
expression instead, for example `re:\\bAbc\\b` for a short name that must match as a whole word only.

Output never contains a term or the matched text: each hit is reported as `file:line: term #N`, where N is the term's
1-based position in the list (comments and blank lines not counted), so a maintainer with the list can look it up.

With no list: a local run prints a notice and exits 0; with --require (CI on the main repository) it exits 2.

Usage:
  python3 scripts/check-terms.py [--terms-file PATH] [--require] [--commits RANGE]
  python3 scripts/check-terms.py --self-test     # synthetic terms, in memory; no list needed

--commits RANGE also scans the messages of the commits in RANGE (for example base..head of a pull request).
Scans the files `git ls-files` lists; files that are not UTF-8 text (images, videos, jars) are skipped. No network.
"""

from __future__ import annotations

import os
import re
import subprocess
import sys
from pathlib import Path


def parse_terms(text: str) -> tuple[list[re.Pattern], list[str]]:
    """The compiled terms, and a problem per line that is not a valid term (by index only)."""
    patterns, problems = [], []
    lines = [ln.strip() for ln in text.splitlines()]
    for line in (ln for ln in lines if ln and not ln.startswith("#")):
        index = len(patterns) + 1
        if line.startswith("re:"):
            source = line[3:]
        else:
            source = re.escape(line)
        try:
            patterns.append(re.compile(source, re.IGNORECASE))
        except re.error:
            problems.append(f"term #{index}: not a valid regular expression")
            patterns.append(re.compile(r"(?!x)x"))  # keeps the numbering; never matches
    return patterns, problems


def scan_text(name: str, text: str, patterns: list[re.Pattern]) -> list[str]:
    hits = []
    for index, pattern in enumerate(patterns, start=1):
        lines = sorted({text.count("\n", 0, m.start()) + 1 for m in pattern.finditer(text)})
        hits.extend(f"{name}:{line}: term #{index}" for line in lines)
    return hits


def read_text(path: Path) -> str | None:
    try:
        data = path.read_bytes()
    except OSError:
        return None
    if b"\0" in data[:8192]:
        return None
    try:
        return data.decode("utf-8")
    except UnicodeDecodeError:
        return None


def tracked_files(root: Path) -> list[str]:
    out = subprocess.run(["git", "ls-files", "-z"], cwd=root, check=True, capture_output=True).stdout
    return [p for p in out.decode("utf-8").split("\0") if p]


def commit_messages(root: Path, commits: str) -> list[tuple[str, str]] | None:
    run = subprocess.run(["git", "log", "--format=%H%x00%B%x01", commits], cwd=root, capture_output=True)
    if run.returncode != 0:
        return None
    found = []
    for record in run.stdout.decode("utf-8", "replace").split("\x01"):
        sha, _, body = record.strip("\n").partition("\0")
        if sha:
            found.append((sha[:12], body))
    return found


def load_terms(terms_file: str | None) -> str | None:
    value = os.environ.get("PRODUCT_TERMS", "")
    if value.strip():
        return value
    path = terms_file or os.environ.get("PRODUCT_TERMS_FILE")
    if path and Path(path).is_file():
        return Path(path).read_text(encoding="utf-8")
    return None


def self_test() -> int:
    terms = "\n".join([
        "# a comment, not a term",
        "",
        "Acmewidget",
        "re:\\bZQ-\\d{3,5}\\b",
        "re:\\bQrx\\b",
        "例词",
        "zeta-host.example",
        "re:([",
    ])
    patterns, problems = parse_terms(terms)
    texts = {
        "hit-case.md": "intro\nBuilt for ACMEWIDGET users\n",
        "hit-identifier.kt": "class AcmewidgetClient\n",
        "hit-word.md": "the qrx team\n",
        "hit-regex.kt": "// see zq-1234\n",
        "hit-cjk.md": "这是例词的测试\n",
        "hit-dotted.yml": "url: https://zeta-host.example/x\n",
        "miss-word.md": "qrxa and aqrx, ZQ-12, zeta-host.exampl\n",
        "clean.md": "nothing here\n",
    }
    failed = []
    if len(patterns) != 6 or problems != ["term #6: not a valid regular expression"]:
        failed.append(f"parsing: {len(patterns)} terms, problems {problems}")
    output = []
    for name, text in texts.items():
        hits = scan_text(name, text, patterns)
        output.extend(hits)
        if name.startswith("hit-") and not hits:
            failed.append(f"'{name}' was not reported")
        if not name.startswith("hit-") and hits:
            failed.append(f"'{name}' was reported: {hits}")
    if "hit-case.md:2: term #1" not in output:
        failed.append(f"wrong file, line or index: {output}")
    leaked = [t for t in ("acmewidget", "zq-", "qrx", "例词", "zeta") if any(t in h.lower() for h in output)]
    if leaked:
        failed.append(f"the output names a term: {leaked}")
    for f in failed:
        print(f"self-test: {f}")
    if not failed:
        print(f"self-test: {len(output)} synthetic hits reported by index; partial words and clean text not reported")
    return 1 if failed else 0


def main() -> int:
    argv = sys.argv[1:]
    if "--self-test" in argv:
        return self_test()

    def option(name: str) -> str | None:
        return argv[argv.index(name) + 1] if name in argv and argv.index(name) + 1 < len(argv) else None

    terms = load_terms(option("--terms-file"))
    if terms is None:
        if "--require" in argv:
            print("::error::no term list: PRODUCT_TERMS is empty and no terms file was given")
            return 2
        print("check-terms: no term list (PRODUCT_TERMS or PRODUCT_TERMS_FILE), skipped")
        return 0
    patterns, problems = parse_terms(terms)
    print(f"check-terms: {len(patterns)} terms loaded")
    root = Path(__file__).resolve().parent.parent
    hits = []
    files = tracked_files(root)
    for name in files:
        text = read_text(root / name)
        if text is not None:
            hits.extend(scan_text(name, text, patterns))
    commits = option("--commits")
    scanned = ""
    if commits:
        messages = commit_messages(root, commits)
        if messages is None:
            print(f"check-terms: could not list the commits {commits}; commit messages not scanned")
        else:
            for sha, body in messages:
                hits.extend(scan_text(f"commit {sha}", body, patterns))
            scanned = f" and {len(messages)} commit messages"
    for line in problems + hits:
        print(line)
    if hits or problems:
        print(f"check-terms: {len(hits)} hits in {len(files)} files{scanned}")
        return 1
    print(f"check-terms: no terms found in {len(files)} files{scanned}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
