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
- The example agent tool export, docs/spec/agent-tools.example.json (docs/spec/agent-tools.md): the input and output
  schemas of its validate_ui tool must be valid, the spec's examples must validate as its `view`, and so must every
  accepted fixture, with the fixture's own action IDs registered; a fixture with a kit node without a fallback must be
  refused (no kit is installed in the export). Every refused fixture and a view naming an unregistered action must be
  refused too.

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

    tools = check_tools(root, problems)

    for p in problems:
        print(p)
    if not problems:
        print(f"ui schema: {examples} spec examples and {valid} accepted fixtures validate; "
              f"{refused} refused fixtures are refused by the schema too")
        print(f"agent tools: {tools}")
    return 1 if problems else 0


def walk(v):
    """Every object in a JSON value, depth first."""
    if isinstance(v, dict):
        yield v
        for x in v.values():
            yield from walk(x)
    elif isinstance(v, list):
        for x in v:
            yield from walk(x)


def check_tools(root: Path, problems: list) -> str:
    export = json.loads((root / "docs/spec/agent-tools.example.json").read_text(encoding="utf-8"))
    tool = next((t for t in export["tools"] if t["name"] == "validate_ui"), None)
    if tool is None:
        problems.append("agent-tools.example.json: no validate_ui tool")
        return ""
    Draft202012Validator.check_schema(tool["inputSchema"])
    Draft202012Validator.check_schema(tool["outputSchema"])
    registered = tool["inputSchema"]["$defs"]["action"]["enum"]

    def validator(actions):
        schema = json.loads(json.dumps(tool["inputSchema"]))
        schema["$defs"]["action"]["enum"] = actions
        return Draft202012Validator(schema)

    exported = validator(registered)
    examples = 0
    for line, lang, text in blocks((root / "docs/spec/ui.md").read_text(encoding="utf-8")):
        if lang != "json" or '"datamesh-xr-ui/1.0"' not in text:
            continue
        examples += 1
        for e in list(exported.iter_errors({"view": json.loads(text)}))[:3]:
            problems.append(f"agent-tools.example.json: docs/spec/ui.md:{line} is not a valid view: {e.message}")
        bad = json.loads(text)
        next(o for o in walk(bad) if isinstance(o.get("action"), str))["action"] = "not.registered"
        if exported.is_valid({"view": bad}):
            problems.append(f"agent-tools.example.json: docs/spec/ui.md:{line} with an unregistered action is accepted")

    valid = refused = 0
    for expected in sorted((root / "conformance/ui").glob("*.expected.jsonl")):
        lines = [json.loads(l) for l in expected.read_text(encoding="utf-8").splitlines() if l.strip()]
        scenario, result, issues = lines[0], lines[1], lines[2:]
        if scenario.get("subject") != "ui-parse" or "input" not in scenario:
            continue
        try:
            doc = json.loads((expected.parent / scenario["input"]).read_text(encoding="utf-8"))
        except (json.JSONDecodeError, UnicodeDecodeError):
            continue
        actions = sorted({o["action"] for o in walk(doc) if isinstance(o.get("action"), str)})
        ok = validator(actions or ["none.registered"]).is_valid({"view": doc})
        codes = {i["code"] for i in issues if i["severity"] == "error"}
        if result["ok"] and not issues:
            kit_without_fallback = any(isinstance(o.get("type"), str) and "." in o["type"] and "fallback" not in o
                                       for o in walk(doc))
            if kit_without_fallback and ok:
                problems.append(f"agent-tools.example.json: {expected.name} has a kit node without a fallback "
                                "but is accepted")
            elif not kit_without_fallback and not ok:
                problems.append(f"agent-tools.example.json: the parser accepts {expected.name} but the view schema does not")
            valid += 1
        elif not result["ok"] and codes - SCHEMA_BLIND:
            refused += 1
            if ok:
                problems.append(f"agent-tools.example.json: the parser refuses {expected.name} but the view schema accepts it")
    return f"{examples} spec examples, {valid} accepted and {refused} refused fixtures checked against validate_ui"


if __name__ == "__main__":
    sys.exit(main(Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).resolve().parent.parent))
