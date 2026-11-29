#!/usr/bin/env python3
"""Generates the 1.21.1 sources of MaxTech Lib (and Storage, Farms) from main's 26.1.2 sources (port/README.md).

    python3 -I port/convert.py [--main <checkout>] [--check] [--mod lib|storage|farms|all]

1. Copies <main>/<mod>/{common,neoforge}/src/** to port/out/<mod>/... Incremental: port/out/.port/manifest.json
   records each file's source hash, rule hits and warnings; a file is converted again only when its source changed (or
   an override or shim touched it last run). Any change to convert.py, framework.py, core.py, exclude.txt, ownership.txt,
   --main or --mod wipes port/out and converts everything, as does --full. A change to another rules module (or one it
   loads, e.g. storage_shared loads gui) converts only the files whose rule globs match it. Outputs without a source are deleted.
   --mod storage adds Storage to Lib (port/storage-errors.md; the default lib keeps Lib's loop at seconds), --mod farms
   adds Farms (port/farms-errors.md), --mod all both.
2. Applies the rules: port/rules/core.py first, then every other port/rules/<package>.py in name order.
3. Overlays port/shim/** (new, Lib-owned files; a shim may not replace a generated file).
   Files matching a pattern in port/exclude.txt are not copied (code left out of the 1.21.1 build, e.g. Storage's
   compat with mods that have no 1.21.1 build here).
4. Overlays port/override/** (whole-file replacements of generated files). An override's first line is
   `// port-override: base=<sha256 prefix>` of the main file it replaces; when main's file changes, convert warns so
   the override is re-checked. A file `<name>.port-remove` removes the generated <name>.
5. Writes port/out/.port/report.txt: rule hit counts, overrides, warnings.

--check exits 1 on any warning (stale override, override without a main file, shim shadowing a generated file,
an exclude pattern that matches nothing).
"""

from __future__ import annotations

import argparse
import fnmatch
import hashlib
import importlib.util
import json
import re
import shutil
import sys
from pathlib import Path

PORT = Path(__file__).resolve().parent
OUT = PORT / "out"
MODS = {"lib": ("lib/common/src", "lib/neoforge/src"), "storage": ("storage/common/src", "storage/neoforge/src"),
        "farms": ("farms/common/src", "farms/neoforge/src")}
# --mod: which mods join Lib (each builds on Lib only, so any set of them converts on its own)
WITH = {"lib": (), "storage": ("storage",), "farms": ("farms",), "all": ("storage", "farms")}
REMOVE = ".port-remove"
EXCLUDE = PORT / "exclude.txt"
HEADER = "// port-override: base="
MANIFEST = "manifest.json"
MANIFEST_VERSION = 1

sys.path.insert(0, str(PORT / "rules"))
import framework  # noqa: E402  (our own module, loaded from port/rules explicitly)


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()[:16]


def sha_full(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load_rules() -> list[tuple[str, list[framework.Rule]]]:
    names = ["core"] + sorted(p.stem for p in (PORT / "rules").glob("*.py") if p.stem not in ("core", "framework"))
    loaded = []
    for name in names:
        spec = importlib.util.spec_from_file_location(f"port_rules_{name}", PORT / "rules" / f"{name}.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        loaded.append((name, list(getattr(module, "RULES", []))))
    return loaded


def load_excludes() -> list[str]:
    """fnmatch patterns of main's files (paths like storage/neoforge/src/...) that are not converted."""
    if not EXCLUDE.is_file():
        return []
    lines = (line.strip() for line in EXCLUDE.read_text(encoding="utf-8").splitlines())
    return [line for line in lines if line and not line.startswith("#")]


def list_main(main: Path, pieces: tuple[str, ...], excludes: dict[str, int]) -> list[tuple[str, Path]]:
    """Main's files to convert as (path relative to port/out, source), in a stable order; counts exclude hits."""
    found = []
    for piece in pieces:
        src = main / piece
        if not src.is_dir():
            sys.exit(f"convert: {src} not found (is --main a MaxTech checkout?)")
        for f in sorted(src.rglob("*")):
            if f.is_file() and "build" not in f.relative_to(src).parts and ".cache" not in f.parts:
                rel = f"{piece}/{f.relative_to(src).as_posix()}"
                hit = next((p for p in excludes if fnmatch.fnmatch(rel, p)), None)
                if hit is not None:
                    excludes[hit] += 1
                    continue
                found.append((rel, f))
    return found


def load_ownership() -> dict[str, str]:
    path = PORT / "ownership.txt"
    if not path.is_file():
        return {}
    owners = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.strip() and not line.startswith("#"):
            pkg, rel = line.split(None, 1)
            owners[rel.strip()] = pkg
    return owners


def convert_file(rel: str, src: Path, dest: Path, flat: list[tuple[str, int, framework.Rule]],
                 owners: dict[str, str]) -> tuple[dict[str, int], list[str], list[str]]:
    """Copies one file and applies the rules matching it; returns the hits per "module:index", the warnings and the modules with a rule matching."""
    dest.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(src, dest)
    hits: dict[str, int] = {}
    warnings: list[str] = []
    todo = [(f"{name}:{j}", name, r) for name, j, r in flat if r.matches(rel)]
    mods = sorted({name for _, name, _ in todo})
    if not todo:
        return hits, warnings, mods
    text = original = dest.read_text(encoding="utf-8")
    for i, name, rule in todo:
        before, before_hits = text, rule.hits
        text = rule.apply(text, rel)
        if rule.hits != before_hits:
            hits[i] = rule.hits - before_hits
        owner = owners.get(rel)
        if text != before and name != "core" and owner is not None and owner != name:
            warnings.append(f"rules/{name}.py ({rule.describe()}) changed {rel}, owned by {owner}; "
                            f"scope the rule with files=")
    if text != original:
        dest.write_text(text, encoding="utf-8")
    return hits, warnings, mods


def overlay(main: Path, generated: set[str], warnings: list[str], report: list[str]) -> tuple[set[str], set[str]]:
    """Copies shims and overrides over the generated tree. Returns (paths overwritten or removed, paths added)."""
    touched: set[str] = set()
    added: set[str] = set()
    shim = PORT / "shim"
    for f in sorted(shim.rglob("*")) if shim.is_dir() else []:
        if not f.is_file() or f.name == ".gitkeep":
            continue
        rel = f.relative_to(shim)
        dest = OUT / rel
        if rel.as_posix() in generated:
            warnings.append(f"shim {rel} shadows a generated file; move it to port/override")
            touched.add(rel.as_posix())
        added.add(rel.as_posix())
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(f, dest)
        report.append(f"shim      {rel}")

    override = PORT / "override"
    for f in sorted(override.rglob("*")) if override.is_dir() else []:
        if not f.is_file() or f.name == ".gitkeep":
            continue
        rel = f.relative_to(override)
        remove = f.name.endswith(REMOVE)
        if remove:
            rel = rel.with_name(f.name[: -len(REMOVE)])
        base = main / rel
        if not base.is_file():
            warnings.append(f"override {rel}: main has no such file any more")
        else:
            first = f.read_text(encoding="utf-8").split("\n", 1)[0].strip()
            recorded = first[len(HEADER):].strip() if first.startswith(HEADER) else None
            if recorded is None:
                warnings.append(f"override {rel}: first line must be '{HEADER}{sha(base)}'")
            elif recorded != sha(base):
                warnings.append(f"override {rel}: main's file changed since the override was written "
                                f"(base {recorded}, now {sha(base)}); re-check it, then update the header")
        dest = OUT / rel
        touched.add(rel.as_posix())
        if remove:
            dest.unlink(missing_ok=True)
            added.discard(rel.as_posix())
            report.append(f"removed   {rel}")
        else:
            added.add(rel.as_posix())
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(f, dest)
            report.append(f"override  {rel}")
    return touched, added


def tool_key(main: Path, pieces: tuple[str, ...]) -> str:
    """Hash of everything that is not a single source file: this script, the rules, their data files, the target."""
    h = hashlib.sha256()
    inputs = [Path(__file__).resolve(), Path(framework.__file__).resolve(), EXCLUDE, PORT / "ownership.txt"]
    inputs.append(PORT / "rules" / "core.py")
    for f in inputs:
        h.update(f.name.encode() + b"\0" + (f.read_bytes() if f.is_file() else b"-") + b"\0")
    h.update(f"{MANIFEST_VERSION}|{main}|{','.join(pieces)}".encode())
    return h.hexdigest()


def module_hashes() -> dict[str, str]:
    """Hash per rules module (not core): its file plus the modules it loads by name (storage_shared reads gui)."""
    texts = {p.stem: p.read_bytes() for p in (PORT / "rules").glob("*.py") if p.stem not in ("core", "framework")}
    uses = {n: {m for m in texts if m != n and re.search(rb"[\"']" + m.encode() + rb"(\.py)?[\"']", t)}
            for n, t in texts.items()}
    result = {}
    for n in texts:
        seen, todo = {n}, [n]
        while todo:
            for m in uses[todo.pop()]:
                if m not in seen:
                    seen.add(m)
                    todo.append(m)
        result[n] = hashlib.sha256(b"\0".join(m.encode() + b"=" + texts[m] for m in sorted(seen))).hexdigest()
    return result


def load_manifest(key: str) -> tuple[dict[str, dict], dict[str, str]]:
    try:
        data = json.loads((OUT / ".port" / MANIFEST).read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return {}, {}
    return (data.get("files", {}), data.get("modules", {})) if data.get("key") == key else ({}, {})


def prune(expected: set[str]) -> int:
    """Deletes files of port/out that no source, shim or override produces; returns how many."""
    removed = 0
    for f in sorted(OUT.rglob("*")):
        if f.is_file() and ".port" not in f.relative_to(OUT).parts and f.relative_to(OUT).as_posix() not in expected:
            f.unlink()
            removed += 1
    for d in sorted((d for d in OUT.rglob("*") if d.is_dir()), key=lambda d: len(d.parts), reverse=True):
        if not any(d.iterdir()):
            d.rmdir()
    return removed


def run(main_dir: Path, mod: str = "lib", full: bool = False, check: bool = False) -> int:
    pieces = MODS["lib"] + tuple(p for m in WITH[mod] for p in MODS[m])
    key = tool_key(main_dir, pieces)
    previous, old_modules = ({}, {}) if full else load_manifest(key)
    modules = module_hashes()
    changed = {n for n in set(modules) | set(old_modules) if modules.get(n) != old_modules.get(n)}
    if not previous and OUT.exists():
        shutil.rmtree(OUT)
    excludes = {p: 0 for p in load_excludes()}
    sources = list_main(main_dir, pieces, excludes)
    rules = load_rules()
    flat = [(name, j, r) for name, rs in rules for j, r in enumerate(rs)]
    changed_rules = [r for name, _, r in flat if name in changed]
    owners = load_ownership()
    warnings: list[str] = []
    for pattern, hits in excludes.items():
        if hits == 0 and any(pattern.startswith(piece.split("/")[0] + "/") for piece in pieces):
            warnings.append(f"exclude.txt: {pattern} matches no file of main any more")

    entries: dict[str, dict] = {}
    converted = 0
    for rel, src in sources:
        digest = sha_full(src)
        dest = OUT / rel
        old = previous.get(rel)
        if (old is not None and old["src"] == digest and not old["overlaid"] and dest.is_file()
                and not changed.intersection(old["mods"]) and not any(r.matches(rel) for r in changed_rules)):
            entries[rel] = old
        else:
            hits, warns, mods = convert_file(rel, src, dest, flat, owners)
            entries[rel] = {"src": digest, "hits": hits, "warnings": warns, "overlaid": False, "mods": mods}
            converted += 1
    generated = set(entries)
    by_key = {f"{name}:{j}": r for name, j, r in flat}
    for r in by_key.values():
        r.hits = 0
    for rel in sorted(entries):
        warnings += entries[rel]["warnings"]
        for i, n in entries[rel]["hits"].items():
            by_key[i].hits += n

    report = [f"main: {main_dir}", f"files: {len(sources)}", "", "excluded (files):"]
    report += [f"  {hits:6d}  {pattern}" for pattern, hits in excludes.items()]
    report += ["", "rules (hits):"]
    for name, rs in rules:
        for r in rs:
            report.append(f"  {name:10s} {r.hits:6d}  {r.describe()}")
    report.append("")
    touched, added = overlay(main_dir, generated, warnings, report)
    for rel in touched & generated:
        entries[rel]["overlaid"] = True
    removed = prune(generated | added)
    report += ["", "warnings:"] + [f"  {w}" for w in warnings]

    (OUT / ".port").mkdir(parents=True, exist_ok=True)
    (OUT / ".port" / "report.txt").write_text("\n".join(report) + "\n", encoding="utf-8")
    (OUT / ".port" / MANIFEST).write_text(json.dumps({"key": key, "modules": modules, "files": entries}, sort_keys=True), encoding="utf-8")
    for w in warnings:
        print("convert: warning:", w, file=sys.stderr)
    print(f"convert: {len(sources)} files ({converted} converted, {len(sources) - converted} unchanged, "
          f"{removed} stale removed) -> {OUT.relative_to(PORT.parent)}, {len(warnings)} warnings "
          f"(report: port/out/.port/report.txt)")
    return 1 if check and warnings else 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--main", type=Path, default=PORT.parent, help="main checkout to convert (default: this one)")
    parser.add_argument("--check", action="store_true", help="exit 1 on warnings")
    parser.add_argument("--full", action="store_true", help="ignore the manifest and convert everything")
    parser.add_argument("--mod", choices=tuple(WITH), default="lib",
                        help="lib; storage or farms for Lib and that mod (both need Lib); all for all three")
    args = parser.parse_args()
    return run(args.main.resolve(), args.mod, args.full, args.check)


if __name__ == "__main__":
    sys.exit(main())
