"""MkDocs hook: puts the exported player guides into the built site (the Pages workflow, .github/workflows/pages.yml).

When MAXTECH_GUIDE_SITE names a folder with guide/<mod>/ inside (the createGuideWebsite output), each guide replaces
the placeholder page at guide/<mod>/ in the site, so it is published under the same mike version as the docs. Every
guide page gets a link back to the docs home and the legal links from extra.legal. Without the variable (local
builds, the docs site check in build.yml) the placeholder pages stay.
"""

from __future__ import annotations

import html
import os
import shutil

ENV = "MAXTECH_GUIDE_SITE"

# The guide's own layout.html (storage/neoforge); a change there that drops these fails the build instead of quietly
# losing the links.
LOGO_BAR = '<div class="topLogoBar">'
FOOTER = '<div class="version-picker">'


def on_post_build(config, **kwargs):
    source = os.environ.get(ENV)
    if not source:
        return
    guides = os.path.join(source, "guide")
    if not os.path.isdir(guides):
        raise RuntimeError(f"{ENV}={source} has no guide/ folder")
    legal = config["extra"].get("legal") or []
    for mod in sorted(os.listdir(guides)):
        src = os.path.join(guides, mod)
        if not os.path.isdir(src):
            continue
        dest = os.path.join(config["site_dir"], "guide", mod)
        shutil.rmtree(dest, ignore_errors=True)
        shutil.copytree(src, dest)
        for dirpath, _, names in os.walk(dest):
            for name in names:
                if name.endswith(".html"):
                    path = os.path.join(dirpath, name)
                    root = os.path.relpath(config["site_dir"], dirpath).replace(os.sep, "/") + "/"
                    _add_links(path, root, legal)


def _add_links(path: str, root: str, legal: list) -> None:
    with open(path, encoding="utf-8") as f:
        page = f.read()
    if LOGO_BAR not in page or FOOTER not in page:
        raise RuntimeError(f"{path}: the guide layout has no {LOGO_BAR} or {FOOTER}")
    docs = (f'<a href="{root}" class="logo" style="flex:0 0 auto;font-weight:400" '
            f'title="MaxTech docs and reference">&larr; MaxTech docs</a>')
    page = page.replace(LOGO_BAR, LOGO_BAR + docs, 1)
    if legal:
        links = " &middot; ".join(
            f'<a href="{html.escape(str(item["link"]))}">{html.escape(str(item["name"]))}</a>' for item in legal)
        page = page.replace(FOOTER, f"{FOOTER}{links}<br>", 1)
    with open(path, "w", encoding="utf-8") as f:
        f.write(page)
