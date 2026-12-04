"""Flat icons for items and blocks: the item model's texture, or a block model's front or side texture.

No 3D rendering: a block shows one face. Only our mods' textures are copied (vanilla and other mods' textures are not
ours to publish); everything else gets no icon and the pages show its name instead. Animated textures are vertical
strips; the page CSS shows their top frame (object-fit).
"""

from __future__ import annotations

import os
import shutil

from .repo import Repo

# Texture variables to show, best first. layer0 is a flat item; the others are block faces.
PREFERRED = ["layer0", "front", "side", "all", "north", "texture", "core", "body", "top", "end", "cross", "flat"]
ICON_DIR = "assets/icons"


class Icons:
    """Finds icons and remembers which ones pages used, so only those are copied."""

    def __init__(self, repo: Repo):
        self.repo = repo
        self.used: dict[str, str] = {}  # site path (assets/icons/ns/x.png) -> source PNG
        self._cache: dict[str, str | None] = {}

    def texture_of(self, item_id: str) -> str | None:
        """The source PNG of an item's icon, or None."""
        if item_id in self._cache:
            return self._cache[item_id]
        namespace, _, path = item_id.partition(":")
        found = None
        for model_id in (f"{namespace}:item/{path}", f"{namespace}:block/{path}"):
            texture = self._model_texture(model_id)
            if texture:
                found = texture
                break
        self._cache[item_id] = found
        return found

    def _model_texture(self, model_id: str) -> str | None:
        textures: dict[str, str] = {}
        current = model_id
        for _ in range(16):  # parent chains are short; a cycle must not hang
            model = self.repo.model(current)
            if model is None:
                break
            # neoforge:separate_transforms: the inventory look is the gui perspective's model.
            model = model.get("perspectives", {}).get("gui", model)
            for key, value in model.get("textures", {}).items():
                textures.setdefault(key, value)
            parent = model.get("parent")
            if not parent:
                break
            current = parent
        if not textures:
            return None

        def resolve(value: str) -> str | None:
            for _ in range(8):
                if not value.startswith("#"):
                    return value
                value = textures.get(value[1:], "")
            return None

        keys = [k for k in PREFERRED if k in textures] + sorted(k for k in textures if k not in PREFERRED and k != "particle")
        keys.append("particle")
        for key in keys:
            if key not in textures:
                continue
            texture_id = resolve(textures[key])
            if not texture_id:
                continue
            if ":" not in texture_id:
                texture_id = "minecraft:" + texture_id
            mod = self.repo.mod_of(texture_id)
            source = mod.texture_file(texture_id) if mod else None
            if source:
                return source
        return None

    def icon_path(self, item_id: str) -> str | None:
        """The icon's path under the site root (assets/icons/ns/name.png), marked as used, or None."""
        source = self.texture_of(item_id)
        if source is None:
            return None
        namespace, _, path = item_id.partition(":")
        site_path = f"{ICON_DIR}/{namespace}/{path.replace('/', '_')}.png"
        self.used[site_path] = source
        return site_path

    def copy_used(self, docs_dir: str):
        for site_path, source in sorted(self.used.items()):
            target = os.path.join(docs_dir, site_path)
            os.makedirs(os.path.dirname(target), exist_ok=True)
            shutil.copyfile(source, target)
