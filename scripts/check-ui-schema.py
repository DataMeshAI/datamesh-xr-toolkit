#!/usr/bin/env python3
# Copyright 2026 DataMesh
# SPDX-License-Identifier: Apache-2.0

"""Checks the UI description examples against the JSON Schema, so the schema, the spec and the parser agree.

- docs/spec/ui.schema.json must be a valid draft 2020-12 schema.
- Every ```json block in docs/spec/ui.md that declares `"schema": "datamesh-xr-ui/1.0"` must validate. Examples of
  invalid descriptions in the spec use ```text blocks.
- Every ui-parse fixture (other subjects are skipped) in conformance/ui that the Kotlin parser accepts without warnings must validate.
- Every fixture the parser refuses must be refused by the schema too, unless all its errors are ones a schema cannot
  express (SCHEMA_BLIND below: JSON syntax and encoding, size, depth and node count, references and duplicates).

Needs the `jsonschema` package (requirements-docs.txt pins it; CI installs it). No network.

Usage: python3 scripts/check-ui-schema.py [repo root]. Exits with 1 and lists each problem.
"""

import json
import re
import sys
from pathlib import Path

try:
    from jsonschema import Draft202012Validator
except ImportError:
    raise SystemExit("check-ui-schema.py needs jsonschema: pip install -r requirements-docs.txt")

# Error codes (docs/spec/ui.md, "Issue codes") that a JSON Schema cannot check.
SCHEMA_BLIND = {
    "json.encoding", "json.syntax", "json.duplicate-key",
    "limit.size", "limit.depth", "limit.nodes",
    "value.duplicate", "kit.undeclared", "ref.anchor",
}

FENCE = re.compile(r"^```(\S*)\s*$")


def blocks(markdown: str):
    """(line, language, text) of every fenced block."""
    out, lang, start, buf = [], None, 0, []
    for n, line in enumerate(markdown.splitlines(), 1):
        m = FENCE.match(line.strip())
        if lang is None and m:
            lang, start, buf = m.group(1), n, []
        elif lang is not None and line.strip() == "```":
            out.append((start, lang, "\n".join(buf)))
            lang = None
        elif lang is not None:
            buf.append(line)
    return out


def main(root: Path) -> int:
    problems = []
    schema = json.loads((root / "docs/spec/ui.schema.json").read_text(encoding="utf-8"))
    Draft202012Validator.check_schema(schema)
    validator = Draft202012Validator(schema)

    def errors(doc):
        return sorted(validator.iter_errors(doc), key=lambda e: list(e.absolute_path))

    spec = root / "docs/spec/ui.md"
    examples = 0
    for line, lang, text in blocks(spec.read_text(encoding="utf-8")):
        if lang != "json" or '"datamesh-xr-ui/1.0"' not in text:
            continue
        examples += 1
        try:
            doc = json.loads(text)
        except json.JSONDecodeError as e:
            problems.append(f"docs/spec/ui.md:{line}: not JSON: {e}")
            continue
        for e in errors(doc)[:3]:
            problems.append(f"docs/spec/ui.md:{line}: {'/'.join(map(str, e.absolute_path)) or '(document)'}: {e.message}")
    if examples == 0:
        problems.append("docs/spec/ui.md: no ```json examples of datamesh-xr-ui/1.0 found")

    cases = sorted((root / "conformance/ui").glob("*.expected.jsonl"))
    valid = refused = 0
    for expected in cases:
        lines = [json.loads(l) for l in expected.read_text(encoding="utf-8").splitlines() if l.strip()]
        scenario, result, issues = lines[0], lines[1], lines[2:]
        if scenario.get("subject") != "ui-parse" or "input" not in scenario:
            continue
        name = expected.name
        try:
            doc = json.loads((expected.parent / scenario["input"]).read_text(encoding="utf-8"))
        except (json.JSONDecodeError, UnicodeDecodeError):
            continue
        found = errors(doc)
        codes = {i["code"] for i in issues if i["severity"] == "error"}
        if result["ok"] and not issues:
            valid += 1
            for e in found[:3]:
                problems.append(f"{name}: the parser accepts it but the schema does not: "
                                f"{'/'.join(map(str, e.absolute_path)) or '(document)'}: {e.message}")
        elif not result["ok"] and codes - SCHEMA_BLIND:
            refused += 1
            if not found:
                problems.append(f"{name}: the parser refuses it ({', '.join(sorted(codes))}) but the schema accepts it")

    for p in problems:
        print(p)
    if not problems:
        print(f"ui schema: {examples} spec examples and {valid} accepted fixtures validate; "
              f"{refused} refused fixtures are refused by the schema too")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).resolve().parent.parent))
