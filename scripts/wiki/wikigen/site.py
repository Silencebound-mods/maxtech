"""Assembles the MkDocs docs folder: the repository's docs at their repository paths (so their relative links keep
working), the hand-written pages and nav from wiki/, the generated reference pages, icons and the api Javadoc."""

from __future__ import annotations

import glob
import os
import shutil

from . import pages
from . import recipes as rec
from .icons import Icons
from .repo import Repo

# Repository docs on the public site, as globs relative to the repository root. Process docs (workflow, checklists,
# CLAUDE.md files, docs/context, docs/release) stay out.
REPO_DOCS = ["PRD.md", "storage/PRD.md", "docs/design-principles.md", "docs/adr/[0-9]*.md", "docs/api/*.md",
             "docs/api/lib/*.md", "docs/compat/*.md"]
REPO_DOCS_EXCLUDE = {"docs/adr/0000-template.md"}
NAV_FILE = "nav.md"


def repo_docs(root: str) -> list[str]:
    found = []
    for pattern in REPO_DOCS:
        for path in sorted(glob.glob(os.path.join(root, pattern))):
            rel = os.path.relpath(path, root).replace(os.sep, "/")
            if rel not in REPO_DOCS_EXCLUDE:
                found.append(rel)
    return found


def write(path: str, text: str):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text if text.endswith("\n") else text + "\n")


def build(root: str, out: str, javadoc: str | None, extras: list[tuple[str, str]]) -> dict:
    """Writes the docs folder to `out` (emptied first). Returns counts for the log."""
    if os.path.isdir(out):
        shutil.rmtree(out)
    os.makedirs(out)
    stats = {}

    # Hand-written pages, styles and the nav.
    shutil.copytree(os.path.join(root, "wiki", "pages"), out, dirs_exist_ok=True)
    for rel in repo_docs(root):
        target = os.path.join(out, rel)
        os.makedirs(os.path.dirname(target), exist_ok=True)
        shutil.copyfile(os.path.join(root, rel), target)
    stats["repo docs"] = len(repo_docs(root))
    shutil.copyfile(os.path.join(root, "docs", "branding", "maxtech_storage_icon_256.png"),
                    os.path.join(out, "assets", "logo.png"))

    # Reference pages.
    repo = Repo(root)
    icons = Icons(repo)
    entries = {mod.modid: pages.entries_of(mod) for mod in repo.mods}
    anchors = pages.item_anchors(repo, entries)
    all_recipes = {mod.modid: rec.load(mod, repo) for mod in repo.mods}
    by_output: dict[str, list] = {}
    for mod in repo.mods:
        for recipe in all_recipes[mod.modid]:
            for slot in recipe.outputs[:1]:
                by_output.setdefault(slot.id, []).append((recipe, mod))
    for mod in repo.mods:
        page = pages.Page(repo, icons, mod, anchors)
        base = os.path.join(out, mod.folder)
        write(os.path.join(base, "recipes.md"), pages.recipes_page(mod, all_recipes[mod.modid], page))
        write(os.path.join(base, "items.md"), pages.items_page(mod, entries[mod.modid], by_output, page))
        write(os.path.join(base, "config.md"), pages.config_page(mod))
        stats[f"{mod.modid} recipes"] = len(all_recipes[mod.modid])
        stats[f"{mod.modid} blocks and items"] = len(entries[mod.modid])
    icons.copy_used(out)
    stats["icons"] = len(icons.used)

    # Lib's api Javadoc (./gradlew :lib:neoforge:apiJavadoc), static files under api/lib/.
    target = os.path.join(out, "api", "lib")
    if javadoc:
        shutil.copytree(javadoc, target)
        stats["javadoc files"] = sum(len(f) for _, _, f in os.walk(target))
    else:
        write(os.path.join(target, "index.html"),
              "<!doctype html><title>Lib api</title><p>The Javadoc was not built for this preview. Run "
              "<code>./gradlew :lib:neoforge:apiJavadoc</code> and build again with <code>--javadoc</code>.</p>")

    # A second docs folder (the private build adds the notes): copied under its prefix and added to the nav's end.
    nav_path = os.path.join(out, NAV_FILE)
    with open(nav_path, encoding="utf-8") as f:
        nav = f.read().rstrip("\n") + "\n"
    for prefix, source in extras:
        shutil.copytree(source, os.path.join(out, prefix), dirs_exist_ok=True)
        nav += f"* [{prefix.replace('-', ' ').title()}]({prefix}/)\n"
    write(nav_path, nav)
    return stats
