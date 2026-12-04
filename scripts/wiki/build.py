"""Writes the docs site's MkDocs folder (build/wiki/docs) from the repository; no game run needed.

Usage, from anywhere:
  python3 scripts/wiki/build.py [--javadoc DIR] [--extra PREFIX=DIR ...] [--out DIR]
  mkdocs build --strict -f wiki/mkdocs.yml        (or: mkdocs serve -f wiki/mkdocs.yml)

--javadoc copies Lib's api Javadoc (./gradlew :lib:neoforge:apiJavadoc writes lib/neoforge/build/docs/apiJavadoc) to
api/lib/; without it the page there says it was not built. --extra copies another docs folder under PREFIX/ and adds it
to the end of the nav; that folder's own nav.md, if it has one, orders its pages (mkdocs-literate-nav).
"""

from __future__ import annotations

import argparse
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from wikigen import site  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--out", default=os.path.join(ROOT, "build", "wiki", "docs"))
    parser.add_argument("--javadoc", help="Lib's api Javadoc folder")
    parser.add_argument("--extra", action="append", default=[], metavar="PREFIX=DIR",
                        help="another docs folder to add under PREFIX/")
    args = parser.parse_args()
    extras = []
    for value in args.extra:
        prefix, sep, path = value.partition("=")
        if not sep or not prefix or not os.path.isdir(path):
            parser.error(f"--extra wants PREFIX=DIR with an existing DIR: {value}")
        extras.append((prefix, path))
    if args.javadoc and not os.path.isfile(os.path.join(args.javadoc, "index.html")):
        parser.error(f"no index.html in {args.javadoc}; run ./gradlew :lib:neoforge:apiJavadoc")
    stats = site.build(ROOT, args.out, args.javadoc, extras)
    for key, value in stats.items():
        print(f"{key}: {value}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
