#!/usr/bin/env python3
# Copyright 2026 DataMesh
# SPDX-License-Identifier: Apache-2.0

"""Checks that the code in the tutorials is the code in the repository.

A tutorial takes a snippet from a marked region of a source file. In the source, the region sits between two comment
lines (any comment syntax):

    // tutorial:k1-commands begin
    ...
    // tutorial:k1-commands end

In the tutorial, the fenced code block comes right after a comment naming the file (relative to the repository root)
and the region:

    <!-- snippet: templates/starter/app/src/main/kotlin/com/example/xrstarter/AppCommands.kt#k1-commands -->
    ```kotlin
    ...
    ```

The block must equal the region with its common indentation removed; marker lines of other regions inside it are
left out. Also checked: every Kotlin, C#, XML or Gradle block in a tutorial has a snippet comment, every region is
closed, and every region in the scanned sources is used by a tutorial. No network.

Usage: python3 scripts/check-snippets.py [repo root]. Exits with 1 and lists the problems when there are any.
"""

import os
import re
import sys

TUTORIALS = os.path.join("docs", "tutorials")
SOURCES = ("templates", "sample", "godot")
SKIP_DIRS = {"build", ".gradle", ".kotlin", ".git", ".idea", ".godot", "bin", "obj", "node_modules"}
SOURCE_EXTENSIONS = (".kt", ".kts", ".cs", ".xml", ".gd", ".java")
# Code blocks in these languages must come from a region; shell commands and plain text need not.
CHECKED_LANGUAGES = {"kotlin", "kt", "kts", "csharp", "cs", "c#", "xml", "gdscript", "java"}

MARKER = re.compile(r"tutorial:([a-z0-9][a-z0-9-]*) (begin|end)\b")
SNIPPET = re.compile(r"^\s*<!--\s*snippet:\s*([^#\s]+)#([a-z0-9][a-z0-9-]*)\s*-->\s*$")
FENCE = re.compile(r"^(\s*)(```+|~~~+)\s*([^\s`]*)")


def dedent(lines):
    """[lines] without their common leading whitespace (blank lines ignored) and without trailing whitespace."""
    indents = [len(l) - len(l.lstrip()) for l in lines if l.strip()]
    cut = min(indents) if indents else 0
    return [l[cut:].rstrip() if l.strip() else "" for l in lines]


def regions(path):
    """({region id: dedented lines}, [errors]) for one source file."""
    found, errors, open_at, body = {}, [], {}, {}
    with open(path, encoding="utf-8") as f:
        lines = f.read().splitlines()
    for number, line in enumerate(lines, 1):
        m = MARKER.search(line)
        if not m:
            for rid in open_at:
                body[rid].append(line)
            continue
        rid, kind = m.groups()
        if kind == "begin":
            if rid in open_at or rid in found:
                errors.append(f"{number}: region {rid} begins twice")
            open_at[rid], body[rid] = number, []
        elif rid not in open_at:
            errors.append(f"{number}: region {rid} ends without a begin")
        else:
            del open_at[rid]
            found[rid] = dedent(body.pop(rid))
    for rid, number in open_at.items():
        errors.append(f"{number}: region {rid} never ends")
    return found, errors


def source_files(root):
    """Every source file under SOURCES that has a region marker."""
    out = []
    for top in SOURCES:
        for d, ds, fs in os.walk(os.path.join(root, top)):
            ds[:] = sorted(x for x in ds if x not in SKIP_DIRS)
            for name in sorted(fs):
                if not name.endswith(SOURCE_EXTENSIONS):
                    continue
                path = os.path.join(d, name)
                with open(path, encoding="utf-8", errors="replace") as f:
                    if MARKER.search(f.read()):
                        out.append(path)
    return out


def snippets(path):
    """(line number, source path, region id or None, language, block lines) for every fenced block in a tutorial."""
    with open(path, encoding="utf-8") as f:
        lines = f.read().splitlines()
    i = 0
    while i < len(lines):
        m = FENCE.match(lines[i])
        if not m:
            i += 1
            continue
        indent, fence, language = m.group(1), m.group(2), m.group(3).lower()
        previous = next((lines[j] for j in range(i - 1, -1, -1) if lines[j].strip()), "")
        ref = SNIPPET.match(previous)
        start, i = i, i + 1
        block = []
        while i < len(lines) and not lines[i].strip().startswith(fence[:3]):
            line = lines[i]
            block.append(line[len(indent):] if line.startswith(indent) else line.lstrip())
            i += 1
        i += 1
        yield start + 1, (ref.group(1) if ref else None), (ref.group(2) if ref else None), language, block


def main():
    root = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), ".."))
    errors, cache, used, checked = [], {}, set(), 0

    def regions_of(rel):
        if rel not in cache:
            path = os.path.join(root, rel)
            if not os.path.isfile(path):
                cache[rel] = None
            else:
                found, problems = regions(path)
                errors.extend(f"{rel}:{p}" for p in problems)
                cache[rel] = found
        return cache[rel]

    tutorial_dir = os.path.join(root, TUTORIALS)
    tutorials = sorted(os.path.join(tutorial_dir, f) for f in os.listdir(tutorial_dir) if f.endswith(".md")) \
        if os.path.isdir(tutorial_dir) else []
    for tutorial in tutorials:
        name = os.path.relpath(tutorial, root)
        for number, rel, rid, language, block in snippets(tutorial):
            if rel is None:
                if language in CHECKED_LANGUAGES:
                    errors.append(f"{name}:{number}: {language} block without a <!-- snippet: path#region --> comment")
                continue
            checked += 1
            found = regions_of(rel)
            if found is None:
                errors.append(f"{name}:{number}: missing file {rel}")
                continue
            if rid not in found:
                errors.append(f"{name}:{number}: no region {rid} in {rel}")
                continue
            used.add((rel, rid))
            want = found[rid]
            got = [l.rstrip() for l in block]
            if got != want:
                at = next((k for k in range(max(len(got), len(want)))
                           if k >= len(got) or k >= len(want) or got[k] != want[k]), 0)
                errors.append(f"{name}:{number}: snippet differs from {rel}#{rid} at its line {at + 1}:\n"
                              f"    tutorial: {got[at] if at < len(got) else '<end>'}\n"
                              f"    source:   {want[at] if at < len(want) else '<end>'}")

    for path in source_files(root):
        rel = os.path.relpath(path, root)
        for rid in sorted(regions_of(rel) or {}):
            if (rel, rid) not in used:
                errors.append(f"{rel}: region {rid} is not used by any tutorial")

    for e in errors:
        print(e)
    print(f"{len(tutorials)} tutorials, {checked} snippets, {len(errors)} problems")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
