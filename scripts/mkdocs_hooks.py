# Copyright 2026 DataMesh
# SPDX-License-Identifier: Apache-2.0

"""MkDocs hooks for the documentation site (mkdocs.yml: hooks).

The Markdown under docs/ is written to be read on GitHub too, so its relative links may leave docs/ (to the README,
the conformance fixtures, the Godot add-on, the starter template). On the site:

- a few files outside docs/ are added as pages (EXTRA_PAGES), read from where they live in the repository;
- every relative link is resolved against the page's place in the repository: a link to a Markdown file that is a
  page of the site becomes a link to that page, and a link to anything else outside docs/ becomes a link to the file
  on GitHub (main). Links inside docs/ are left for MkDocs to check (`mkdocs build --strict`).

scripts/check-links.py checks the same links in the source files, so both views stay correct.
"""

import os
import posixpath
import re

from mkdocs.structure.files import File

REPO_BLOB = "https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/"
REPO_TREE = "https://github.com/DataMeshAI/datamesh-xr-toolkit/tree/main/"

# Site page (under docs/) -> source file (repository root relative).
EXTRA_PAGES = {
    "conformance.md": "conformance/README.md",
    "contributing.md": "CONTRIBUTING.md",
}

FENCE = re.compile(r"^\s*(```|~~~)")
LINK = re.compile(r"(!?\[(?:[^\[\]]|\[[^\]]*\])*\]\(\s*<?)([^)\s>]+)(>?(?:\s+\"[^\"]*\")?\s*\))")

_repo_root = None
_docs_dir = None


def on_config(config):
    global _repo_root, _docs_dir
    _docs_dir = os.path.abspath(config["docs_dir"])
    _repo_root = os.path.dirname(_docs_dir)
    return config


def on_files(files, config):
    for page, source in EXTRA_PAGES.items():
        with open(os.path.join(_repo_root, source), encoding="utf-8") as f:
            files.append(File.generated(config, page, content=f.read()))
    return files


def _source_path(page_src):
    """The page's file relative to the repository root."""
    return EXTRA_PAGES.get(page_src, "docs/" + page_src)


def _site_page_for(repo_path):
    """The site page (docs/-relative) that shows repo_path, or None."""
    for page, source in EXTRA_PAGES.items():
        if source == repo_path:
            return page
    if repo_path.startswith("docs/"):
        return repo_path[len("docs/"):]
    return None


def _rewrite(target, page_src):
    if re.match(r"^[a-z][a-z0-9+.-]*:", target, re.I) or target.startswith(("#", "/")):
        return target
    path, _, anchor = target.partition("#")
    if not path:
        return target
    source = _source_path(page_src)
    repo_path = posixpath.normpath(posixpath.join(posixpath.dirname(source), path))
    if repo_path.startswith(".."):
        return target
    page_dir = posixpath.dirname(page_src)
    site_page = _site_page_for(repo_path)
    if site_page is not None and source.startswith("docs/") and repo_path.startswith("docs/"):
        return target  # inside docs/: MkDocs resolves and checks it
    if site_page is not None and (site_page.endswith(".md") or os.path.isfile(os.path.join(_docs_dir, site_page))):
        rel = posixpath.relpath(site_page, page_dir or ".")
        return rel + ("#" + anchor if anchor else "")
    is_dir = os.path.isdir(os.path.join(_repo_root, repo_path))
    return (REPO_TREE if is_dir else REPO_BLOB) + repo_path + ("#" + anchor if anchor else "")


def on_page_markdown(markdown, page, config, files):
    out, fenced = [], False
    for line in markdown.split("\n"):
        if FENCE.match(line):
            fenced = not fenced
        elif not fenced:
            line = LINK.sub(lambda m: m.group(1) + _rewrite(m.group(2), page.file.src_uri) + m.group(3), line)
        out.append(line)
    return "\n".join(out)
