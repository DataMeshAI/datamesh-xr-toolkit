#!/usr/bin/env python3
# Copyright 2026 DataMesh
# SPDX-License-Identifier: Apache-2.0

"""Checks that the links in the repository's Markdown files resolve.

Checked: relative links and their #anchors, the src, poster and href paths of inline HTML (the docs site's video
gallery), and links to this repository on GitHub
(https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/...), which are mapped to the local file. Those absolute
links are used by files that are read outside the repository (the skill, the starter template). Other external URLs
are not fetched. Anchors follow GitHub's heading slugs.

Usage: python3 scripts/check-links.py [repo root]. Exits with 1 and lists the broken links when there are any.
"""

import os
import re
import sys

REPO_URLS = (
    "https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/",
    "https://github.com/DataMeshAI/datamesh-xr-toolkit/tree/main/",
)
SCANNED = ("docs", "examples", "skills", "templates")
SKIP_DIRS = {"build", ".gradle", ".kotlin", ".git", ".idea", "node_modules"}
# Git-ignored copies filled by a setup script (the godot-arcade example's add-ons), not sources.
SKIP_PATHS = {os.path.join("examples", "godot-arcade", "addons")}

FENCE = re.compile(r"^\s*(```|~~~)")
INLINE_CODE = re.compile(r"`+[^`]*`+")
INLINE_LINK = re.compile(r"!?\[(?:[^\[\]]|\[[^\]]*\])*\]\(\s*<?([^)\s>]*)>?(?:\s+\"[^\"]*\")?\s*\)")
REF_DEF = re.compile(r"^\s{0,3}\[[^\]]+\]:\s*<?(\S+?)>?(?:\s+\"[^\"]*\")?\s*$")
HEADING = re.compile(r"^\s{0,3}(#{1,6})\s+(.*?)\s*#*\s*$")
HTML_ID = re.compile(r"<a\s+(?:id|name)=\"([^\"]+)\"", re.I)


def markdown_files(root):
    """The Markdown files to check: those in the root directory and under SCANNED."""
    out = [os.path.join(root, f) for f in sorted(os.listdir(root)) if f.endswith(".md")]
    for top in SCANNED:
        for d, ds, fs in os.walk(os.path.join(root, top)):
            ds[:] = sorted(x for x in ds if x not in SKIP_DIRS and os.path.relpath(os.path.join(d, x), root) not in SKIP_PATHS)
            out += [os.path.join(d, f) for f in sorted(fs) if f.endswith(".md")]
    return out


def lines_outside_code(text):
    """(line number, line) for every line outside fenced code blocks, with inline code removed."""
    fenced = False
    for i, line in enumerate(text.splitlines(), 1):
        if FENCE.match(line):
            fenced = not fenced
            continue
        if not fenced:
            yield i, INLINE_CODE.sub("", line)


def slug(heading):
    """GitHub's anchor for a heading: the rendered text, lower case, punctuation dropped, spaces to hyphens."""
    text = re.sub(r"!?\[([^\]]*)\]\([^)]*\)", r"\1", heading)  # links and images: their text
    text = re.sub(r"<[^>]+>", "", text)  # inline HTML
    text = text.replace("`", "").replace("*", "")
    text = re.sub(r"(?<!\w)_+|_+(?!\w)", "", text)  # emphasis underscores, not those inside words
    text = text.strip().lower()
    text = re.sub(r"[^\w\- ]", "", text)
    return text.replace(" ", "-")


_anchor_cache = {}


def anchors(path):
    """Every anchor a Markdown file defines: heading slugs (with GitHub's -1, -2 suffixes) and HTML ids."""
    if path not in _anchor_cache:
        found, seen = set(), {}
        fenced = False
        with open(path, encoding="utf-8") as f:
            for line in f.read().splitlines():
                if FENCE.match(line):
                    fenced = not fenced
                    continue
                if fenced:
                    continue
                found.update(HTML_ID.findall(line))
                m = HEADING.match(line)
                if m:
                    s = slug(m.group(2))
                    n = seen.get(s, 0)
                    seen[s] = n + 1
                    found.add(s if n == 0 else f"{s}-{n}")
        _anchor_cache[path] = found
    return _anchor_cache[path]


def check_link(root, source, target):
    """An error message for [target] linked from [source], or None when it resolves (or is not checked)."""
    for prefix in REPO_URLS:
        if target.startswith(prefix):
            local = target[len(prefix):]
            path_part, _, anchor = local.partition("#")
            path = os.path.join(root, path_part.split("?")[0])
            break
    else:
        if re.match(r"^[a-z][a-z0-9+.-]*:", target, re.I) or target.startswith("//"):
            return None  # another scheme (https, mailto, ...): not checked
        path_part, _, anchor = target.partition("#")
        path_part = path_part.split("?")[0]
        if path_part.startswith("/"):
            path = os.path.join(root, path_part.lstrip("/"))
        elif path_part:
            path = os.path.join(os.path.dirname(source), path_part)
        else:
            path = source
    path = os.path.normpath(path)
    if not os.path.exists(path):
        return f"missing file {os.path.relpath(path, root)}"
    if anchor and path.endswith(".md") and os.path.isfile(path) and anchor not in anchors(path):
        return f"missing anchor #{anchor} in {os.path.relpath(path, root)}"
    return None


def main():
    root = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), ".."))
    files = markdown_files(root)
    errors, links = [], 0
    for source in files:
        with open(source, encoding="utf-8") as f:
            text = f.read()
        for number, line in lines_outside_code(text):
            targets = INLINE_LINK.findall(line)
            for tag in re.findall(r"<(?:video|source|img|a|audio)\b[^>]*>", line, re.I):
                targets += re.findall(r"\s(?:src|poster|href)=\"([^\"]+)\"", tag, re.I)
            m = REF_DEF.match(line)
            if m:
                targets.append(m.group(1))
            for target in targets:
                if not target:
                    continue
                links += 1
                error = check_link(root, source, target)
                if error:
                    errors.append(f"{os.path.relpath(source, root)}:{number}: {target}: {error}")
    for e in errors:
        print(e)
    print(f"{len(files)} files, {links} links, {len(errors)} broken")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
