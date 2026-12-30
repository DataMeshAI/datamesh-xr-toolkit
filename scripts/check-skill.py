#!/usr/bin/env python3
# Copyright 2026 DataMesh
# SPDX-License-Identifier: Apache-2.0

"""Checks that the agent skill names only API that exists, so a rename cannot leave it behind.

Scanned: skills/datamesh-xr-toolkit/SKILL.md and every Markdown file under its references/. Names are taken from
inline code spans, from Kotlin, C# and GDScript code blocks (after removing comments and string literals) and from the
single-word keywords in the front matter. `import com.datamesh.xr...` lines must name a class or top-level function of
the dumps. Shell and text blocks, and Kotlin blocks that are Gradle scripts (`plugins {`, `dependencies {`, ...), are
only scanned for coordinates and versions.

A name is known when it is in the public API: the Kotlin modules' binary-compatibility dumps (`*/api/*.api`: classes,
nested classes, functions, fields and properties through their getters, with Compose's `-hash` and `$default`
suffixes removed), or the public C# types and members under godot/addons/datamesh_xr_toolkit/. `Type.member` is checked
against that type (and its companion), `Modifier.name` against the top-level functions. Classes and functions of the
starter template (templates/starter), and names a code block declares itself, are known too. Anything else must be on
the short ALLOWED list below (Kotlin, Compose, Android, Gradle and test names, the adb grammar words). Not checked:
named arguments (`clock = ...`), which the dumps do not record, and local values.

Versions: SKILL.md states the current toolkit version as `val xrToolkit = "<version>"`, and every such statement,
every `xrToolkitVersion=` and every literal version in a coordinate `com.datamesh.xr:<artifact>:<version>` must equal
VERSION_NAME in gradle.properties (so a release that bumps it must update the skill). `<version>` placeholders and
`$xrToolkit` are accepted. Artifacts must be library modules of settings.gradle.kts (with an api/ dump). The
[versions] in a toml block must equal the starter template's gradle/libs.versions.toml. No network.

Usage: python3 scripts/check-skill.py [repo root]. Exits with 1 and lists each problem with its file and line.
python3 scripts/check-skill.py --self-test copies the inputs into a new temporary directory, breaks a type, a member,
an import, a version and an artifact there, and checks that each is reported (the directory is left in place).
"""

import os
import re
import shutil
import sys
import tempfile

SKILL = os.path.join("skills", "datamesh-xr-toolkit")
GODOT = os.path.join("godot", "addons", "datamesh_xr_toolkit")
SKIP_DIRS = {"build", ".gradle", ".kotlin", ".git", ".idea", ".godot", "bin", "obj"}
CODE_LANGUAGES = {"kotlin", "kt", "kts", "csharp", "cs", "c#", "gdscript", "gd"}

# Names that are not the toolkit's. Keep this list short and explicit: never add a toolkit-looking name to get a
# green run; fix the skill instead.
ALLOWED = {
    # Kotlin and its standard library
    "Int", "Long", "Unit", "apply", "emptyList", "get", "getOrNull", "invoke", "let", "listOf", "mutableListOf",
    "repeat", "run", "size", "use", "also",
    # Compose, coroutines and Material icons
    "Composable", "Dispatchers", "Icons", "LaunchedEffect", "Modifier", "Row", "SubspaceModifier", "collect",
    "current", "dp", "mutableStateOf", "remember", "rememberUpdatedState", "setContent", "value",
    # Android, Robolectric and JUnit
    "Bitmap", "Canvas", "ComponentActivity", "Config", "File", "GraphicsMode", "Looper", "NATIVE", "RECORD_AUDIO",
    "Robolectric", "RobolectricTestRunner", "RunWith", "SpatialPanel", "Test", "View", "android", "assertEquals",
    "assertTrue", "clickable", "compress", "draw", "findViewById", "height", "idle", "mkdirs", "outputStream", "setup",
    "shadowOf", "width", "SystemClock", "idleFor", "Duration",
    # Jetpack XR SceneCore (a glTF entity parented to ActivitySpace, with a hit area for the system's pointer)
    "InteractableComponent", "addComponent", "GltfModelEntity", "scene", "activitySpace",
    # Gradle
    "ANDROID_HOME", "debugImplementation", "gradlew", "isIncludeAndroidResources", "testImplementation", "unitTests",
    # Words of the adb text grammar (documented in docs/sim.md and docs/recording.md)
    "nudge", "point", "poke", "poke_button", "record_stop", "replay_stop",
}
# Receivers whose next name must be one of the toolkit's top-level (extension) functions.
RECEIVERS = {"Modifier", "SubspaceModifier"}
KEYWORDS = {
    "as", "by", "class", "const", "else", "false", "finally", "for", "fun", "if", "import", "in", "internal", "is",
    "it", "null", "object", "override", "package", "private", "public", "return", "this", "true", "try", "val", "var",
    "when", "while",
}
DECLARING = {"class", "fun", "object", "val", "var", "import", "package", "interface"}

FENCE = re.compile(r"^\s*(```+|~~~+)\s*([^\s`]*)")
INLINE_CODE = re.compile(r"(`+)(.+?)\1")
NAME = re.compile(r"[A-Za-z_]\w*")
COORDINATE = re.compile(r"com\.datamesh\.xr:([A-Za-z0-9_<>-]+)(?::([A-Za-z0-9_<>.+-]+))?")
API_CLASS = re.compile(r"^public .*?\bclass ([\w/$]+)")
API_MEMBER = re.compile(r"^\s+public .*?\b(fun|field) ([^\s(]+)")
CS_TYPE = re.compile(r"\b(?:class|struct|enum|interface|record)\s+([A-Za-z_]\w*)")
CS_MEMBER = re.compile(r"^\s*public\s+(?:[\w<>\[\],.?]+\s+)*?([A-Za-z_]\w*)\s*(?:\(|\{|=>|=|;|$)", re.M)
CS_ENUM = re.compile(r"\benum\s+\w+\s*(?::\s*\w+\s*)?\{([^}]*)\}")
DECLARED = re.compile(r"\b(?:val|var|fun|class|object)\s+([A-Za-z_]\w*)")
PACKAGE = re.compile(r"(?:com|org|android|androidx|java|kotlin|kotlinx)(?:\.[a-z][a-z0-9]*)+")
GRADLE_SCRIPT = re.compile(r"^(?:plugins|dependencies|android|pluginManagement|dependencyResolutionManagement)\s*\{",
                           re.M)
VERSION_STATEMENT = re.compile(r"\bval\s+xrToolkit\s*=\s*\"([^\"]+)\"|\bxrToolkitVersion\s*=\s*(\S+)")
TOOLKIT_IMPORT = re.compile(r"^\s*import\s+(com\.datamesh\.xr\.[\w.]+)", re.M)
TOML_ENTRY = re.compile(r"^\s*([\w-]+)\s*=\s*\"([^\"]*)\"\s*$")
STARTER_CATALOG = os.path.join("templates", "starter", "gradle", "libs.versions.toml")
MODULE_NAME = re.compile(r"toolkit(?:-[a-z0-9]+)+")
FILE_NAME = re.compile(r"[\w.-]+\.(?:kt|kts|cs|gd|md|json|jsonl|xml|png|properties|toml)")
STARTER = os.path.join("templates", "starter")
STARTER_DECLARATION = re.compile(r"\b(?:class|object|fun)\s+([A-Za-z_]\w*)")
INCLUDE = re.compile(r"include\(\"?:([\w-]+)\"?\)")


class Api:
    """The toolkit's public names: types (dotted, nested with '.') with their members, and every name anywhere."""

    def __init__(self):
        self.members = {}        # "HandMenuEngine.HandMenuState" -> {"shown", ...}
        self.simple = set()      # last segment of every type: "HandMenuState"
        self.top_level = set()   # functions and properties of Kotlin file classes (`XrThemeKt`)
        self.anywhere = set()    # every member name of every type, Kotlin and C#
        self.qualified = set()   # importable Kotlin names: "com.datamesh.xr.toolkit.commands.HandMenuEngine"

    def add(self, owner, name):
        self.members.setdefault(owner, set()).add(name)
        self.anywhere.add(name)

    def is_type(self, dotted):
        return dotted in self.members

    def known(self, name):
        return name in self.simple or name in self.top_level or name in self.anywhere


def member_names(kind, raw):
    """The names a dump line stands for: the function or field, and the property behind a getter or setter."""
    name = raw.split("$")[0].split("-")[0]
    if kind == "field" or not name or name in ("<init>", "<clinit>") or re.fullmatch(r"component\d+", name):
        return [name] if kind == "field" and name else []
    names = [name]
    m = re.fullmatch(r"(get|set)([A-Z]\w*)", name)
    if m:
        prop = m.group(2)
        names += [prop, prop[0].lower() + prop[1:]]
    return names


def load_api(root):
    api = Api()
    for module in sorted(os.listdir(root)):
        folder = os.path.join(root, module, "api")
        if not os.path.isdir(folder):
            continue
        for dump in sorted(f for f in os.listdir(folder) if f.endswith(".api")):
            owner = None
            with open(os.path.join(folder, dump), encoding="utf-8") as f:
                for line in f:
                    m = API_CLASS.match(line)
                    if m:
                        package = ".".join(m.group(1).split("/")[:-1])
                        parts = m.group(1).split("/")[-1].split("$")
                        if parts[-1] in ("Companion", "DefaultImpls"):
                            parts = parts[:-1]
                        owner = ".".join(parts)
                        top = len(parts) == 1 and parts[0].endswith("Kt")
                        owner = None if top else owner
                        if owner:
                            api.qualified.add(package + "." + owner)
                            api.members.setdefault(owner, set())
                            api.simple.add(parts[-1])
                            for i in range(1, len(parts)):
                                api.add(".".join(parts[:i]), parts[i])
                        continue
                    m = API_MEMBER.match(line)
                    if m:
                        for name in member_names(*m.groups()):
                            if owner:
                                api.add(owner, name)
                            else:
                                api.top_level.add(name)
                                api.qualified.add(package + "." + name)
                    elif line.startswith("}"):
                        owner = None
    for d, ds, fs in os.walk(os.path.join(root, GODOT)):
        ds[:] = sorted(x for x in ds if x not in SKIP_DIRS)
        for name in sorted(f for f in fs if f.endswith(".cs")):
            with open(os.path.join(d, name), encoding="utf-8") as f:
                text = f.read()
            for t in CS_TYPE.findall(text):
                api.members.setdefault(t, set())
                api.simple.add(t)
            api.anywhere.update(CS_MEMBER.findall(text))
            for body in CS_ENUM.findall(text):
                api.anywhere.update(NAME.findall(re.sub(r"=\s*[^,]*", "", body)))
    # The starter template is the app the skill points at: its classes and functions may be named too.
    for d, ds, fs in os.walk(os.path.join(root, STARTER)):
        ds[:] = sorted(x for x in ds if x not in SKIP_DIRS)
        for name in sorted(f for f in fs if f.endswith(".kt")):
            with open(os.path.join(d, name), encoding="utf-8") as f:
                api.top_level.update(STARTER_DECLARATION.findall(strip_code(f.read())))
    return api


def strip_code(text):
    """Kotlin or C# code without comments, string and char literals and `::class.java`."""
    text = re.sub(r"/\*.*?\*/", " ", text, flags=re.S)
    text = re.sub(r"//[^\n]*", " ", text)
    text = re.sub(r"#[^\n]*", " ", text) if text.lstrip().startswith("extends") else text
    text = re.sub(r"\"(?:\\.|[^\"\\])*\"", "\"\"", text)
    text = re.sub(r"'(?:\\.|[^'\\])'", "''", text)
    return re.sub(r"::class(\.java)?", "", text)


def chains(text):
    """(name segments, preceded by a dot, followed by a call or assignment) for every dotted name in [text]."""
    out, i = [], 0
    pattern = re.compile(r"[A-Za-z_]\w*(?:\s*\??\.\s*[A-Za-z_]\w*)*")
    for m in pattern.finditer(text):
        before = text[:m.start()].rstrip()
        after = text[m.end():].lstrip()
        segments = re.split(r"\s*\??\.\s*", m.group(0))
        prev_word = re.search(r"([A-Za-z_]\w*)\s*$", before)
        declared = bool(prev_word) and prev_word.group(1) in DECLARING
        dotted = before.endswith(".") or before.endswith("?.")
        call = after[:1] in ("(", "{") or text[m.end():m.end() + 1] == "<"
        assigned = after[:1] == "=" and after[:2] != "=="
        if text[m.start() - 1:m.start()].isdigit():
            continue
        out.append((segments, dotted, call, assigned, declared))
    return out


def check_text(api, text, inline=False, local=()):
    """The unknown names in one code block or inline span; [local] are names the block declares itself."""
    unknown = []
    for segments, dotted, call, assigned, declared in chains(text):
        if declared:
            continue
        head = segments[0]
        if head in KEYWORDS or (head in local and len(segments) == 1):
            continue
        if assigned and len(segments) == 1:
            continue
        lone = inline and NAME.fullmatch(text.strip().rstrip("()")) is not None
        if dotted:
            if not api.known(head) and head not in ALLOWED:
                unknown.append(head)
            owner = None
        elif head in ALLOWED:
            if head in RECEIVERS and len(segments) > 1 and segments[1] not in api.top_level:
                unknown.append(".".join(segments[:2]))
            continue
        elif head[0].isupper() or (head[0].islower() and (call or lone) and len(segments) == 1):
            if not api.known(head):
                unknown.append(head)
                continue
            owner = head if api.is_type(head) else None
        else:
            owner = None  # a local value: its members are checked below
        for seg in segments[1:]:
            if owner is not None:
                nested = owner + "." + seg
                if api.is_type(nested):
                    owner = nested
                    continue
                if seg not in api.members.get(owner, ()):
                    unknown.append(owner + "." + seg)
                    break
                owner = None
            elif not api.known(seg) and seg not in ALLOWED:
                unknown.append(seg)
                break
    return unknown


def skill_files(root):
    base = os.path.join(root, SKILL)
    out = [os.path.join(base, "SKILL.md")]
    for d, ds, fs in os.walk(os.path.join(base, "references")):
        ds.sort()
        out += [os.path.join(d, f) for f in sorted(fs) if f.endswith(".md")]
    return [p for p in out if os.path.isfile(p)]


def library_modules(root):
    with open(os.path.join(root, "settings.gradle.kts"), encoding="utf-8") as f:
        included = INCLUDE.findall(f.read())
    return {m for m in included if os.path.isdir(os.path.join(root, m, "api"))}


def version_name(root):
    with open(os.path.join(root, "gradle.properties"), encoding="utf-8") as f:
        m = re.search(r"^VERSION_NAME=(\S+)", f.read(), re.M)
    return m.group(1) if m else None


def catalog_versions(root):
    """The [versions] table of the starter template's version catalog."""
    out, section = {}, None
    path = os.path.join(root, STARTER_CATALOG)
    if os.path.isfile(path):
        with open(path, encoding="utf-8") as f:
            for line in f:
                if line.strip().startswith("["):
                    section = line.strip()
                m = TOML_ENTRY.match(line)
                if m and section == "[versions]":
                    out[m.group(1)] = m.group(2)
    return out


def check_block(api, catalog, language, block, start, report, problem):
    """Checks one fenced block; returns the number of names checked."""
    if language == "toml":
        section = None
        for offset, line in enumerate(block, 1):
            if line.strip().startswith("["):
                section = line.strip()
            m = TOML_ENTRY.match(line)
            if m and section == "[versions]" and catalog.get(m.group(1)) != m.group(2):
                problem(start + offset, f"version {m.group(1)} = \"{m.group(2)}\" is not the starter template's "
                                        f"({catalog.get(m.group(1))})")
        return 0
    if language not in CODE_LANGUAGES:
        return 0
    text = "\n".join(block)
    if GRADLE_SCRIPT.search(text):
        return 0  # a Gradle script: its coordinates and versions are checked line by line
    checked = 0
    for offset, line in enumerate(block, 1):
        m = TOOLKIT_IMPORT.match(line)
        if m:
            checked += 1
            if m.group(1) not in api.qualified:
                problem(start + offset, f"unknown API name `{m.group(1)}` (import)")
    code = strip_code(text)
    local = set(DECLARED.findall(code))
    for offset, code_line in enumerate(code.split("\n"), 1):
        if code_line.lstrip().startswith("import "):
            continue
        checked += len(chains(code_line))
        report(start + offset, check_text(api, code_line, local=local))
    return checked


def check(root):
    """(problems, files, names checked) for the repository at [root]."""
    api, modules, version = load_api(root), library_modules(root), version_name(root)
    catalog = catalog_versions(root)
    problems, checked = [], 0
    files = skill_files(root)
    for path in files:
        name = os.path.relpath(path, root)
        with open(path, encoding="utf-8") as f:
            lines = f.read().splitlines()
        fence, language, block, block_start, front = None, "", [], 0, lines[:1] == ["---"]

        def report(number, names):
            for n in dict.fromkeys(names):
                problems.append(f"{name}:{number}: unknown API name `{n}`")

        def problem(number, text):
            problems.append(f"{name}:{number}: {text}")

        stated = False
        for number, line in enumerate(lines, 1):
            for artifact, ver in COORDINATE.findall(line):
                if not artifact.startswith("<") and artifact not in modules:
                    problems.append(f"{name}:{number}: no library module `{artifact}` (com.datamesh.xr:{artifact})")
                if ver and not ver.startswith("<") and ver != version:
                    problems.append(f"{name}:{number}: version {ver} of com.datamesh.xr:{artifact} is not "
                                    f"VERSION_NAME {version}")
                stated = stated or bool(ver) and not ver.startswith("<")
            for m in VERSION_STATEMENT.finditer(line):
                ver = m.group(1) or m.group(2)
                stated = True
                if ver != version:
                    problem(number, f"toolkit version {ver} is not VERSION_NAME {version}")
            if front:
                if number > 1 and line.strip() == "---":
                    front = False
                else:
                    m = re.fullmatch(r"\s*-\s+([A-Za-z_]\w*)\s*", line)
                    if m and re.search(r"[a-z][A-Z]", m.group(1)):
                        checked += 1
                        report(number, check_text(api, m.group(1), inline=True))
                continue
            m = FENCE.match(line)
            if fence is None and m:
                fence, language, block, block_start = m.group(1), m.group(2).lower(), [], number
                continue
            if fence is not None:
                if line.strip().startswith(fence[:3]):
                    checked += check_block(api, catalog, language, block, block_start, report, problem)
                    fence = None
                else:
                    block.append(line)
                continue
            for _, span in INLINE_CODE.findall(line):
                if MODULE_NAME.fullmatch(span):
                    checked += 1
                    if span not in modules:
                        problems.append(f"{name}:{number}: no library module `{span}`")
                    continue
                if re.search(r"[/:]", span.replace("::", "")) or span.strip().startswith(("-", "<", ".")) \
                        or FILE_NAME.fullmatch(span) or PACKAGE.fullmatch(span):
                    continue  # paths, file names, URLs, adb grammar, coordinates, flags
                checked += 1
                report(number, check_text(api, strip_code(span), inline=True))
        if os.path.basename(path) == "SKILL.md" and not stated:
            problems.append(f"{name}: states no toolkit version (val xrToolkit = \"{version}\")")
    return problems, files, checked


def self_test():
    """Breaks a copy of the inputs in several ways and checks that each break is reported. Returns 0 when all are."""
    root = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
    work = tempfile.mkdtemp(prefix="check-skill-")
    shutil.copytree(os.path.join(root, SKILL), os.path.join(work, SKILL))
    shutil.copytree(os.path.join(root, GODOT), os.path.join(work, GODOT),
                    ignore=shutil.ignore_patterns(*SKIP_DIRS))
    shutil.copytree(os.path.join(root, STARTER), os.path.join(work, STARTER),
                    ignore=shutil.ignore_patterns(*SKIP_DIRS))
    for f in ("gradle.properties", "settings.gradle.kts"):
        shutil.copy(os.path.join(root, f), work)
    for module in library_modules(root):
        shutil.copytree(os.path.join(root, module, "api"), os.path.join(work, module, "api"))
    failures = []
    clean, _, _ = check(work)
    if clean:
        failures.append("the unchanged copy has problems: " + "; ".join(clean))
    skill = os.path.join(work, SKILL, "SKILL.md")
    with open(skill, encoding="utf-8") as f:
        original = f.read()
    cases = [
        ("a renamed type", "remember { HandMenuEngine() }", "remember { HandMenuEngineV2() }",
         "unknown API name `HandMenuEngineV2`"),
        ("a renamed member", "`XrThemes.Passthrough`", "`XrThemes.SeeThrough`",
         "unknown API name `XrThemes.SeeThrough`"),
        ("a renamed constant in code", "HandMenuEngine.HandMenuScale", "HandMenuEngine.MenuScale",
         "unknown API name `HandMenuEngine.MenuScale`"),
        ("a moved import", "import com.datamesh.xr.toolkit.ui.HandMenu\n", "import com.datamesh.xr.toolkit.HandMenu\n",
         "unknown API name `com.datamesh.xr.toolkit.HandMenu` (import)"),
        ("an old version", 'val xrToolkit = "', 'val xrToolkit = "0.0.1" // ', "toolkit version 0.0.1"),
        ("an unknown artifact", "toolkit-sim:$xrToolkit", "toolkit-simulator:$xrToolkit",
         "no library module `toolkit-simulator`"),
    ]
    for label, old, new, expected in cases:
        if old not in original:
            failures.append(f"{label}: `{old}` is no longer in SKILL.md; update the self-test")
            continue
        with open(skill, "w", encoding="utf-8") as f:
            f.write(original.replace(old, new, 1))
        found, _, _ = check(work)
        if not any(expected in p and p.startswith(os.path.join(SKILL, "SKILL.md") + ":") for p in found):
            failures.append(f"{label}: expected '{expected}' with a file and line, got: {found}")
    with open(skill, "w", encoding="utf-8") as f:
        f.write(original)
    for f in failures:
        print(f)
    print(f"self-test in {work}: {len(cases)} cases, {len(failures)} failures")
    return 1 if failures else 0


def main():
    if sys.argv[1:] == ["--self-test"]:
        return self_test()
    root = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), ".."))
    problems, files, checked = check(root)
    for p in problems:
        print(p)
    print(f"{len(files)} files, {checked} names, {len(problems)} problems")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
