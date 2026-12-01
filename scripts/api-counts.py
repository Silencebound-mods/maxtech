#!/usr/bin/env python3
"""Counts Lib's public api types per package and stability label; the table in docs/api/lib-1.0.md comes from here.

Usage: python3 scripts/api-counts.py            prints the Markdown table
       python3 scripts/api-counts.py --update   rewrites the block between the api-counts markers in docs/api/lib-1.0.md

A type is a public top-level type of a file under lib/common/src/api or lib/neoforge/src/api (nested types count with
their outer type). Label: internal when the type has @ApiStatus.Internal, else experimental when the type or its
package-info has @ApiStatus.Experimental (in code, not in comments), else stable. The shim packages (lib.shim.*) are internal and not counted.
"""
import collections
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
SETS = [ROOT / "lib/common/src/api/java", ROOT / "lib/neoforge/src/api/java"]
DOC = ROOT / "docs/api/lib-1.0.md"
BEGIN, END = "<!-- api-counts:begin -->", "<!-- api-counts:end -->"
TYPE = re.compile(r"^public\s+(?:(?:sealed|non-sealed|abstract|final|static|strictfp)\s+)*"
                  r"(?:class|interface|enum|record|@interface)\s+\w+", re.M)


COMMENT = re.compile(r"/\*.*?\*/|//[^\n]*", re.S)


def code(text):
    """The text without comments, so a Javadoc that mentions an annotation does not count as one."""
    return COMMENT.sub("", text)


def package_of(path, base):
    return ".".join(path.relative_to(base).parent.parts)


def collect():
    rows = collections.defaultdict(lambda: collections.Counter())
    for base in SETS:
        if not base.is_dir():
            continue
        pkg_experimental = {}
        for info in base.rglob("package-info.java"):
            pkg_experimental[package_of(info, base)] = "@ApiStatus.Experimental" in code(info.read_text())
        for file in sorted(base.rglob("*.java")):
            if file.name == "package-info.java":
                continue
            text = code(file.read_text())
            if not TYPE.search(text):
                continue
            pkg = package_of(file, base)
            if ".shim" in "." + pkg:
                continue
            head = text[:TYPE.search(text).start()]
            if "@ApiStatus.Internal" in head:
                label = "internal"
            elif "@ApiStatus.Experimental" in head or pkg_experimental.get(pkg, False):
                label = "experimental"
            else:
                label = "stable"
            rows[pkg][label] += 1
    return rows


def table(rows):
    short = lambda p: p.replace("dev.silencebound.maxtech.", "")
    lines = ["| Package | Types | Stable | Experimental | Internal |", "|---|---|---|---|---|"]
    total = collections.Counter()
    for pkg in sorted(rows, key=short):
        c = rows[pkg]
        n = sum(c.values())
        total.update(c)
        lines.append(f"| `{short(pkg)}` | {n} | {c['stable']} | {c['experimental']} | {c['internal']} |")
    lines.append(f"| **{len(rows)} packages** | **{sum(total.values())}** | **{total['stable']}** | "
                 f"**{total['experimental']}** | **{total['internal']}** |")
    return "\n".join(lines)


def imports():
    """Import lines per internal Lib package (first segment after lib, or lib.neoforge.x) in storage/ and farms/."""
    count = collections.Counter()
    pattern = re.compile(r"^import (?:static )?dev\.silencebound\.maxtech\.lib\.((?:neoforge\.)?\w+)", re.M)
    for mod in ("storage", "farms"):
        for file in (ROOT / mod).rglob("*.java"):
            if "build" in file.relative_to(ROOT).parts:
                continue
            for name in pattern.findall(file.read_text()):
                if name not in ("api", "neoforge") and not name.startswith("neoforge.api"):
                    count["lib." + name] += 1
    lines = ["| Internal package | Imports in `storage/` and `farms/` |", "|---|---|"]
    for pkg, n in sorted(count.items(), key=lambda kv: (-kv[1], kv[0])):
        lines.append(f"| `{pkg}` | {n} |")
    return "\n".join(lines)


def main():
    out = table(collect()) + "\n\n" + imports()
    if "--update" not in sys.argv:
        print(out)
        return
    text = DOC.read_text()
    start, end = text.index(BEGIN) + len(BEGIN), text.index(END)
    DOC.write_text(text[:start] + "\n\n" + out + "\n\n" + text[end:])


main()
