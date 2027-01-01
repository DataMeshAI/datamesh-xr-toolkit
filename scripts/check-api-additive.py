#!/usr/bin/env python3
# Copyright 2026 DataMesh
# SPDX-License-Identifier: Apache-2.0

"""Checks that the public API only grew since the last release: no signature in a released `*/api/*.api` dump is gone.

`apiCheck` compares the code with the dumps, and the dumps are regenerated with `apiDump`, so a change that removes or
changes a released signature passes it once the dump is regenerated. This check compares the dumps with those of the
last release tag instead (the highest `x.y.z` tag that is an ancestor of HEAD). It catches, among others:
- a property added to a released data class (its constructor, `copy` and `componentN` change);
- a default parameter added to a released function (its signature and `$default` change);
- a removed or renamed class or member.

A removal that is meant (and is in CHANGELOG.md) is listed in scripts/api-removals-allowed.txt, one line each, as the
check prints it (`<dump>: <class> :: <member>`); lines starting with # are comments.

Usage: python3 scripts/check-api-additive.py [repo root]. Exits with 1 and lists each removed signature. Needs the
release tags (CI checks out with fetch-depth 0); with no release tag it says so and passes.
python3 scripts/check-api-additive.py --self-test checks that a removed member, a changed data class constructor and a
removed class are each reported, and an allowed one is not, on in-memory dumps.
"""

import re
import subprocess
import sys
from pathlib import Path

ALLOWED = Path("scripts/api-removals-allowed.txt")


def git(root: Path, *args: str) -> str:
    return subprocess.run(["git", *args], cwd=root, check=True, capture_output=True, text=True).stdout


def last_release(root: Path):
    tags = [t for t in git(root, "tag", "--merged", "HEAD").split() if re.fullmatch(r"\d+\.\d+\.\d+", t)]
    if not tags:
        return None
    return max(tags, key=lambda t: tuple(int(p) for p in t.split(".")))


def members(dump: str) -> dict:
    """The dump's classes, each with the set of its member lines (the class line itself included, as a member)."""
    out = {}
    current = None
    depth = 0
    for raw in dump.splitlines():
        line = raw.strip()
        if not line:
            continue
        if depth == 0 and line.endswith("{"):
            current = line[:-1].strip()
            out.setdefault(current, set()).add("<class>")
            depth = 1
            continue
        if line == "}":
            depth = max(0, depth - 1)
            if depth == 0:
                current = None
            continue
        if current is not None:
            out[current].add(line)
    return out


def class_name(header: str) -> str:
    """The class's name in a dump header (`public final class a/b/C : a/b/D`), without its modifiers and supertypes."""
    words = header.split(":")[0].split()
    return words[-1] if words else header


def supertypes(header: str) -> set:
    """The supertypes in a dump header (after the colon), or none."""
    return {t.strip() for t in header.split(":", 1)[1].split(",")} if ":" in header else set()


def removed(old: str, new: str, dump_name: str) -> list:
    """Each member of [old] that [new] lacks, as `<dump>: <class> :: <member>`. A class is matched by name, so a class
    that only gained a supertype is not reported; a lost supertype is."""
    a, b = members(old), members(new)
    by_name = {class_name(h): h for h in b}
    out = []
    for header, lines in a.items():
        name = class_name(header)
        other = by_name.get(name)
        if other is None:
            out.append(f"{dump_name}: {name} :: <class>")
            continue
        for t in sorted(supertypes(header) - supertypes(other)):
            out.append(f"{dump_name}: {name} :: <supertype> {t}")
        for m in sorted(lines - b[other]):
            out.append(f"{dump_name}: {name} :: {m}")
    return out


def allowed(root: Path) -> set:
    f = root / ALLOWED
    if not f.exists():
        return set()
    return {l.strip() for l in f.read_text(encoding="utf-8").splitlines() if l.strip() and not l.startswith("#")}


def check(root: Path) -> list:
    tag = last_release(root)
    if tag is None:
        print("check-api-additive: no release tag found: nothing to compare")
        return []
    problems = []
    ok = allowed(root)
    names = [n for n in git(root, "ls-tree", "-r", "--name-only", tag).splitlines() if re.fullmatch(r"[^/]+/api/[^/]+\.api", n)]
    for name in names:
        old = git(root, "show", f"{tag}:{name}")
        path = root / name
        new = path.read_text(encoding="utf-8") if path.exists() else ""
        problems += [p for p in removed(old, new, name) if p not in ok]
    print(f"check-api-additive: {len(names)} dumps against {tag}, {len(problems)} removed signatures")
    return problems


def self_test() -> int:
    old = """public final class a/B {
\tpublic fun <init> (I)V
\tpublic final fun copy (I)La/B;
\tpublic final fun component1 ()I
\tpublic final fun keep ()V
}

public final class a/Gone {
\tpublic fun <init> ()V
}

public abstract interface class a/I {
\tpublic abstract fun f ()V
}
"""
    new = """public final class a/B {
\tpublic fun <init> (IZ)V
\tpublic final fun copy (IZ)La/B;
\tpublic final fun component1 ()I
\tpublic final fun component2 ()Z
\tpublic final fun keep ()V
\tpublic final fun added ()V
}

public abstract interface class a/I : a/J {
\tpublic abstract fun f ()V
}

public final class a/New {
}
"""
    r = removed(old, new, "m/api/m.api")
    expected = {
        "m/api/m.api: a/B :: public fun <init> (I)V",
        "m/api/m.api: a/B :: public final fun copy (I)La/B;",
        "m/api/m.api: a/Gone :: <class>",
    }
    failures = []
    if set(r) != expected:
        failures.append(f"expected {sorted(expected)}, got {sorted(r)}")
    if removed(old, old, "m/api/m.api"):
        failures.append("an unchanged dump reported removals")
    if failures:
        for f in failures:
            print(f"self-test failed: {f}")
        return 1
    print("check-api-additive self-test: ok")
    return 0


def main() -> int:
    if "--self-test" in sys.argv[1:]:
        return self_test()
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    root = Path(args[0]) if args else Path(__file__).resolve().parent.parent
    problems = check(root)
    for p in problems:
        print(f"removed since the last release: {p}")
    if problems:
        print("The public API must only grow (AGENTS.md, Public API). If the removal is meant and in CHANGELOG.md, add the "
              f"line to {ALLOWED}.")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
