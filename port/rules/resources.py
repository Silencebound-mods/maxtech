"""Rules for the hand-written JSON that main keeps outside datagen (the GameTest data and assets).

Lib's datagen output does not go through rules: the port's own runData writes it in 1.21.1's formats
(port/generated, port/README.md "Resources"). These rules cover only what main writes by hand, which no 1.21.1
provider can produce.
"""

from __future__ import annotations

import json
from typing import Any

from framework import Transform

GAMETEST = "lib/neoforge/src/gametest/resources/"
STORAGE_GAMETEST = "storage/neoforge/src/gametest/resources/"
_FLAT_TEXT = ("minecraft:custom_name", "minecraft:item_name")


def _ingredient(value: Any) -> Any:
    """26.1 writes an item ingredient as "#tag" or "id" (or a list of them); 1.21.1's Ingredient.CODEC wants objects."""
    if isinstance(value, str):
        return {"tag": value[1:]} if value.startswith("#") else {"item": value}
    if isinstance(value, list):
        return [_ingredient(v) for v in value]
    return value


def _recipe(text: str, rel: str) -> str:
    recipe = json.loads(text)

    def walk(node: Any) -> None:
        if isinstance(node, dict):
            for key, value in node.items():
                if key in ("ingredient", "binder"):
                    node[key] = _ingredient(value)
                elif key == "ingredients" and isinstance(value, list):
                    node[key] = [_ingredient(v) for v in value]
                elif key == "key" and isinstance(value, dict):
                    node[key] = {k: _ingredient(v) for k, v in value.items()}
                elif key in _FLAT_TEXT and not (isinstance(value, str) and value.startswith(('"', "{", "["))):
                    # 1.21.1 saves these components as text JSON inside a string (ComponentSerialization.FLAT_CODEC)
                    node[key] = json.dumps(value)
                else:
                    walk(value)
        elif isinstance(node, list):
            for value in node:
                walk(value)

    walk(recipe)
    return json.dumps(recipe, indent=2) + "\n"


def _glass_item_model(text: str, rel: str) -> str:
    # 26.1 draws item models translucent; 1.21.1 takes a block item's render type from the block's chunk layer unless
    # the model names one, so a glass shell would draw opaque.
    model = json.loads(text)
    textures = model.get("textures", {})
    if "render_type" in model or not any("glass" in str(t) for t in textures.values()):
        return text
    model["render_type"] = "minecraft:translucent"
    return json.dumps(model, indent=2) + "\n"


# 1.21.1's pack.mcmeta has one pack_format (48 for data packs, 34 for resource packs); 26.1's min_format and
# max_format are unknown to it, so it would not load the pack.
_PACK_FORMATS = {"data": 48, "resource": 34}


def _pack_meta(kind: str):
    def transform(text: str, rel: str) -> str:
        meta = json.loads(text)
        pack = meta["pack"]
        pack.pop("min_format", None)
        pack.pop("max_format", None)
        pack["pack_format"] = _PACK_FORMATS[kind]
        return json.dumps(meta, indent=2) + "\n"
    return transform


RULES = [
    Transform(_pack_meta("data"), "1.21.1 data pack format",
              files=("farms/neoforge/src/gametest/resources/gametest_pack/pack.mcmeta",)),
    Transform(_pack_meta("resource"), "1.21.1 resource pack format",
              files=("storage/common/src/main/resources/resourcepacks/*/pack.mcmeta",)),
    Transform(_recipe, "26.1 ingredient strings -> 1.21.1 ingredient objects",
              files=(GAMETEST + "data/*/recipe/**.json", STORAGE_GAMETEST + "data/*/recipe/**.json")),
    Transform(_glass_item_model, "translucent render type for glass item models",
              files=(GAMETEST + "assets/*/models/item/*.json",)),
]
