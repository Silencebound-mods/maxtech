"""Reads what the reference pages need from the repository: each mod's lang, models, item tags, textures and presets."""

from __future__ import annotations

import glob
import json
import os
from dataclasses import dataclass, field

# The mods the site documents, in nav order: (folder, mod id, display name).
MODS = [("lib", "maxtech_lib", "MaxTech Lib"), ("storage", "maxtech_storage", "MaxTech Storage"),
        ("farms", "maxtech_farms", "MaxTech Farms")]


def read_json(path: str):
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def title_case(resource_id: str) -> str:
    """A readable name for an id nothing translates (vanilla and other mods' items): minecraft:iron_ingot -> Iron Ingot."""
    return resource_id.split(":")[-1].split("/")[-1].replace("_", " ").title()


@dataclass
class Mod:
    folder: str
    modid: str
    name: str
    root: str
    lang: dict = field(default_factory=dict)
    # Model id (maxtech_storage:item/foo) -> model JSON, generated and hand-made ones.
    models: dict = field(default_factory=dict)
    # Tag id (c:ingots/iron) -> list of entries as written ("#tag" or "ns:item").
    item_tags: dict = field(default_factory=dict)

    @property
    def common(self) -> str:
        return os.path.join(self.root, self.folder, "common", "src")

    def resources(self):
        """The generated and the hand-made resource roots."""
        return [os.path.join(self.common, "generated", "resources"), os.path.join(self.common, "main", "resources")]

    def recipe_dir(self) -> str:
        return os.path.join(self.common, "generated", "resources", "data", self.modid, "recipe")

    def preset(self, name: str) -> dict:
        return read_json(os.path.join(self.common, "main", "resources", self.modid, "presets", name + ".json"))

    def texture_file(self, texture_id: str) -> str | None:
        """The PNG of a texture id of this mod (maxtech_storage:item/foo), or None."""
        namespace, _, path = texture_id.partition(":")
        if namespace != self.modid:
            return None
        for res in self.resources():
            candidate = os.path.join(res, "assets", namespace, "textures", path + ".png")
            if os.path.isfile(candidate):
                return candidate
        return None


class Repo:
    """Every mod's data, plus lookups across mods (a Storage recipe can use a Lib item)."""

    def __init__(self, root: str):
        self.root = root
        self.mods = [Mod(folder, modid, name, root) for folder, modid, name in MODS]
        self.by_id = {m.modid: m for m in self.mods}
        for mod in self.mods:
            self._load(mod)

    def _load(self, mod: Mod):
        for res in mod.resources():
            lang = os.path.join(res, "assets", mod.modid, "lang", "en_us.json")
            if os.path.isfile(lang):
                mod.lang.update(read_json(lang))
            for path in glob.glob(os.path.join(res, "assets", mod.modid, "models", "**", "*.json"), recursive=True):
                rel = os.path.relpath(path, os.path.join(res, "assets", mod.modid, "models"))
                mod.models[mod.modid + ":" + rel[:-5].replace(os.sep, "/")] = read_json(path)
            # Item tags of every namespace this mod's data writes (c:, maxtech_storage:, minecraft: ...).
            for path in glob.glob(os.path.join(res, "data", "*", "tags", "item", "**", "*.json"), recursive=True):
                data_root = os.path.join(res, "data")
                namespace = os.path.relpath(path, data_root).split(os.sep)[0]
                tag_root = os.path.join(data_root, namespace, "tags", "item")
                tag = namespace + ":" + os.path.relpath(path, tag_root)[:-5].replace(os.sep, "/")
                values = []
                for value in read_json(path).get("values", []):
                    values.append(value["id"] if isinstance(value, dict) else value)
                mod.item_tags.setdefault(tag, []).extend(values)

    def mod_of(self, resource_id: str) -> Mod | None:
        return self.by_id.get(resource_id.split(":")[0])

    def lang(self, key: str) -> str | None:
        for mod in self.mods:
            if key in mod.lang:
                return mod.lang[key]
        return None

    def item_name(self, item_id: str) -> str:
        namespace, _, path = item_id.partition(":")
        for kind in ("item", "block", "fluid_type"):
            name = self.lang(f"{kind}.{namespace}.{path}")
            if name:
                return name
        return title_case(item_id)

    def tag_items(self, tag: str, seen=None) -> list[str]:
        """The items a tag holds as far as this repository's data says, nested tags expanded, in file order."""
        seen = seen if seen is not None else set()
        if tag in seen:
            return []
        seen.add(tag)
        items = []
        for mod in self.mods:
            for value in mod.item_tags.get(tag, []):
                if value.startswith("#"):
                    items.extend(self.tag_items(value[1:], seen))
                elif value not in items:
                    items.append(value)
        return items

    def model(self, model_id: str) -> dict | None:
        if ":" not in model_id:
            model_id = "minecraft:" + model_id
        mod = self.mod_of(model_id)
        return mod.models.get(model_id) if mod else None
