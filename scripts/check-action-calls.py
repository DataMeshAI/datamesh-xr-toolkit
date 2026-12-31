#!/usr/bin/env python3
# Copyright 2026 DataMesh
# SPDX-License-Identifier: Apache-2.0

"""Checks that app code in this repository runs registered actions only through the toolkit.

An action registered in an `XrActionRegistry` runs only from a view the host shows, after the confirmation it needs,
or from `XrActionRegistry.toCommand` / `ToCommand` for an action that needs none (docs/render.md, "Actions"). Code that
calls what an action does itself skips that confirmation. In Kotlin the compiler refuses it (the members are
internal). In a Godot game it does not: the add-on is copied into the game and compiled into the game's own assembly,
where `internal` does not stop app code. This check is what refuses it in the examples, the docs, the skill and the
templates.

Reported, in Kotlin, Java, C# and GDScript files and in Markdown (code blocks and prose alike):
  - reading what an action does: `.onInvoke` or `?.onInvoke` (Kotlin), `.OnInvoke` (C#);
  - making a call: `XrActionCall(...)` or `new XrActionCall(...)`;
  - the registry's internal entry point: `actions.invoke(...)`, `Actions.Invoke(...)`, `registry.Invoke(...)` (a
    receiver named `actions` or `registry`, any case of the first letter);
  - completing a confirmation or running a control without the host's controls: `.Held(`, `.Tap(`, `.SetToggle(`,
    `.ConfirmPending(` and `.AccessibilityActions(` in C# and Markdown.
A named argument or parameter called `onInvoke` (`onInvoke = { ... }`) is not a call and is not reported.

Scanned: examples/, sample/, templates/, docs/, skills/ and godot/demo/ (app code in the add-on's own project), without build output and without examples' copies of the
add-on (examples/*/addons/). The add-on and the toolkit's own modules and tests are not scanned: they are the toolkit.

Usage: python3 scripts/check-action-calls.py [repo root]. Exits with 1 and lists each problem with its file and line.
python3 scripts/check-action-calls.py --self-test writes each reported form and each allowed one into a new temporary
directory and checks that exactly the reported forms are reported (the directory is left in place).
"""

import os
import re
import sys
import tempfile

SCANNED = ("examples", "sample", "templates", "docs", "skills", os.path.join("godot", "demo"))
SKIP_DIRS = {"build", ".gradle", ".kotlin", ".git", ".idea", ".godot", "bin", "obj", "addons", ".cache", "site"}
EXTENSIONS = {".kt", ".kts", ".java", ".cs", ".gd", ".md"}

RULES = [
    ("reads what an action does; run it through the registry (a view, or toCommand for a NONE action)",
     re.compile(r"(?:\?\.|\.)\s*onInvoke\b|\.\s*OnInvoke\b"), EXTENSIONS),
    ("makes an XrActionCall; only the registry makes one",
     re.compile(r"\bXrActionCall\s*\("), EXTENSIONS),
    ("calls the registry's internal invoke; run it from a view, or toCommand for a NONE action",
     re.compile(r"\b(?:[Aa]ctions|[Rr]egistry)\s*\??\.\s*[Ii]nvoke\s*\("), EXTENSIONS),
    ("drives the host's controls directly; only the host's own controls complete a hold or a tap",
     re.compile(r"\.\s*(?:Held|Tap|SetToggle|ConfirmPending|AccessibilityActions)\s*\("), {".cs", ".md"}),
]


def files(root):
    for top in SCANNED:
        base = os.path.join(root, top)
        if not os.path.isdir(base):
            continue
        for d, dirs, names in os.walk(base):
            dirs[:] = sorted(x for x in dirs if x not in SKIP_DIRS)
            for n in sorted(names):
                if os.path.splitext(n)[1] in EXTENSIONS:
                    yield os.path.join(d, n)


def check(root):
    problems = []
    for path in files(root):
        ext = os.path.splitext(path)[1]
        with open(path, encoding="utf-8", errors="replace") as f:
            for number, line in enumerate(f, 1):
                for message, pattern, exts in RULES:
                    if ext in exts and pattern.search(line):
                        problems.append(f"{os.path.relpath(path, root)}:{number}: {message}: {line.strip()}")
    return problems


BAD = {
    "a.kt": "registry[\"record.submit\"]!!.onInvoke(call)",
    "b.kt": "actions[id]?.onInvoke?.invoke(call)",
    "c.cs": "registry.Get(id)!.OnInvoke(call);",
    "d.cs": "var call = new XrActionCall(\"record.submit\", null, null, XrUiConfirm.Hold, fields, null);",
    "e.cs": "Actions.Invoke(\"record.submit\", null, null, XrUiConfirm.Hold);",
    "f.kt": "host.actions.invoke(\"record.submit\", null, null, XrUiConfirm.HOLD)",
    "g.cs": "host.State!.Held(button);",
    "h.cs": "state.ConfirmPending(XrConfirmInput.Voice, state.ArmedToken!.Value);",
    "i.md": "```csharp\nhost.AccessibilityActions(button)[0].Run();\n```",
}

GOOD = {
    "ok.kt": "PumpActions.registry(onInvoke = { calls += it })\nXrAction(id, XrUiConfirm.NONE) { call -> onInvoke(call) }\n"
             "onAction.invoke()\nlistener?.invoke(e)",
    "ok.cs": "Changed?.Invoke();\nLanded?.Invoke(kind, ring, points);\nregistry.ToCommand(\"view.next\", \"Next\").Run();",
    "ok.md": "`XrAction(id, consequence, onInvoke)` registers it; `XrUiHostState.Held` is internal.",
}


def self_test():
    work = tempfile.mkdtemp(prefix="check-action-calls-")
    os.makedirs(os.path.join(work, "examples", "app"))
    os.makedirs(os.path.join(work, "examples", "game", "addons", "datamesh_xr_toolkit"))
    for name, text in {**BAD, **GOOD}.items():
        with open(os.path.join(work, "examples", "app", name), "w", encoding="utf-8") as f:
            f.write(text + "\n")
    with open(os.path.join(work, "examples", "game", "addons", "datamesh_xr_toolkit", "XrActions.cs"), "w") as f:
        f.write("action.OnInvoke(new XrActionCall(id, viewId, on, confirmedBy, NoFields, with));\n")
    found = check(work)
    failures = []
    for name in BAD:
        if not any(p.startswith(os.path.join("examples", "app", name) + ":") for p in found):
            failures.append(f"not reported: {name}: {BAD[name]!r}")
    for p in found:
        if not any(p.startswith(os.path.join("examples", "app", name) + ":") for name in BAD):
            failures.append(f"reported but allowed: {p}")
    for f in failures:
        print(f"check-action-calls self-test: {f}", file=sys.stderr)
    print(f"check-action-calls self-test: {'FAILED' if failures else 'ok'} ({work})")
    return 1 if failures else 0


def main(argv):
    if argv[1:] == ["--self-test"]:
        return self_test()
    root = os.path.abspath(argv[1] if len(argv) > 1 else os.path.join(os.path.dirname(__file__), ".."))
    problems = check(root)
    for p in problems:
        print(p, file=sys.stderr)
    if problems:
        print(f"check-action-calls: {len(problems)} direct action call(s); see docs/render.md, \"Actions\"", file=sys.stderr)
        return 1
    print("check-action-calls: ok")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
