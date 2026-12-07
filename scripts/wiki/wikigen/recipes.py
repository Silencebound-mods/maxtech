"""Reads the generated recipe JSON into one shape per recipe and renders the recipe pages.

Every recipe type the mods ship is handled here by name; an unknown type fails the build, so a new type gets a reader
before its recipes reach the site. Field names follow the recipe codecs (MachineRecipe in lib.api.recipe,
ComponentCopyingRecipe, FacadeRecipe, VialRecipe, SamplerUpgradeRecipe, UniversalTerminalRecipe).
"""

from __future__ import annotations

import glob
import os
from dataclasses import dataclass, field

from .repo import Mod, Repo, read_json, title_case

# Chance outputs are out of this (ItemOutput.ALWAYS).
ALWAYS = 10_000

CRAFTING = "crafting"
# Types drawn as a crafting table recipe.
CRAFTING_TYPES = {"minecraft:crafting_shaped", "minecraft:crafting_shapeless", "maxtech_storage:component_copying",
                  "maxtech_storage:universal_terminal", "maxtech_farms:vial", "maxtech_farms:sampler_upgrade",
                  "maxtech_lib:facade"}
COOKING_TYPES = {"minecraft:smelting": "Furnace", "minecraft:blasting": "Blast Furnace"}
# Lib's MachineRecipe JSON; the machine is the block of the same id.
MACHINE_TYPES = {"maxtech_storage:lithograph", "maxtech_storage:assembler", "maxtech_storage:fabricator",
                 "maxtech_farms:mixer", "maxtech_farms:bio_forge"}
# Machine types that burn biomass instead of energy: only the time is shown.
FUELLED_TYPES = {"maxtech_farms:bio_forge"}

MOD_NAMES = {"ae2": "Applied Energistics 2", "ars_nouveau": "Ars Nouveau", "create": "Create",
             "mekanism": "Mekanism", "thaumaturge": "Thaumaturge", "refinedstorage": "Refined Storage"}

# Lines for the special crafting recipes whose JSON says little (the code decides).
SPECIAL_NOTES = {
    "maxtech_storage:component_copying": "The result keeps the first ingredient's settings and contents.",
    "maxtech_storage:universal_terminal": "Keeps the three parts' settings, their network link and their charge;"
                                          " parts bound to different networks do not combine.",
    "maxtech_farms:vial": "Makes as many vials as the server config's `sampler.vialsPerCraft` says.",
    "maxtech_farms:sampler_upgrade": "A sampler and one sampler upgrade, anywhere in the grid: the sampler takes the"
                                     " upgrade's tier when it is higher than the one it has, keeping its charge.",
    "maxtech_lib:facade": "Any block a facade can copy, plus the binder: facades that look like that block.",
}


@dataclass
class Slot:
    """One ingredient or result: an item, an item tag, a fluid or a fluid tag."""
    kind: str  # item, tag, fluid, fluid_tag, text
    id: str
    count: int = 1
    chance: int = ALWAYS
    consumed: bool = True
    amount: int = 0  # mB, for fluids


@dataclass
class Recipe:
    id: str
    type: str
    machine: str  # crafting, furnace types, or the machine's block id
    inputs: list = field(default_factory=list)
    outputs: list = field(default_factory=list)
    # Shaped recipes: rows of Slot or None.
    grid: list | None = None
    shapeless: bool = False
    details: list = field(default_factory=list)  # short facts: time, energy, mode, research
    conditions: list = field(default_factory=list)
    note: str | None = None

    @property
    def anchor(self) -> str:
        return self.id.split(":", 1)[1].replace("/", "-")


def ingredient(data) -> Slot:
    """A vanilla ingredient: {"item": id}, {"tag": id}, or a list of alternatives (the first is shown). Farms'
    material ingredient ({"type": "maxtech_farms:material", "tag": id}) shows its tag."""
    if isinstance(data, list):
        slot = ingredient(data[0])
        return slot
    if "tag" in data:
        return Slot("tag", data["tag"])
    if "item" in data:
        return Slot("item", data["item"])
    raise ValueError(f"unknown ingredient {data}")


def result(data) -> Slot:
    return Slot("item", data["id"], count=data.get("count", 1))


def condition_text(cond: dict, repo: Repo) -> str:
    kind = cond.get("type")
    if kind == "neoforge:mod_loaded":
        mod = cond["modid"]
        return f"Needs {MOD_NAMES.get(mod, title_case(mod))} (`{mod}`)"
    if kind == "maxtech_lib:content_enabled":
        toggle = cond["toggle"]
        return f"Only while the `{toggle.split(':')[1]}` module is on"
    if kind == "maxtech_farms:material_mode":
        return "Only in Farms' material modes " + ", ".join(f"`{mode}`" for mode in cond["modes"])
    if kind == "neoforge:tag_empty":
        return f"Only when no mod fills `#{cond['tag']}`"
    if kind == "neoforge:not" and cond["value"].get("type") == "neoforge:tag_empty":
        return f"Only when a mod fills `#{cond['value']['tag']}`"
    raise ValueError(f"unknown recipe condition {cond}")


def parse(recipe_id: str, data: dict, repo: Repo) -> Recipe:
    kind = data["type"]
    conditions = [condition_text(c, repo) for c in data.get("neoforge:conditions", [])]
    if kind in CRAFTING_TYPES:
        recipe = Recipe(recipe_id, kind, CRAFTING, conditions=conditions, note=SPECIAL_NOTES.get(kind))
        if kind == "minecraft:crafting_shaped":
            key = {k: ingredient(v) for k, v in data["key"].items()}
            recipe.grid = [[key.get(c) if c != " " else None for c in row] for row in data["pattern"]]
            recipe.inputs = list(key.values())
        elif kind == "maxtech_storage:component_copying":
            recipe.inputs = [ingredient(data["ingredient"])]
            if "material" in data:
                recipe.inputs.append(ingredient(data["material"]))
            recipe.shapeless = True
        elif kind == "maxtech_lib:facade":
            recipe.inputs = [Slot("text", "Any block"), ingredient(data["binder"])]
            recipe.shapeless = True
        elif kind == "maxtech_farms:sampler_upgrade":
            recipe.inputs = [Slot("item", "maxtech_farms:sampler"), Slot("text", "Any sampler upgrade")]
            recipe.outputs = [Slot("item", "maxtech_farms:sampler")]
            recipe.shapeless = True
        else:  # shapeless and its subtypes
            recipe.inputs = [ingredient(i) for i in data["ingredients"]]
            recipe.shapeless = True
        if "result" in data:
            recipe.outputs = [result(data["result"])]
            if "components" in data["result"]:
                recipe.details.append("Result comes with preset data")
        return recipe
    if kind in COOKING_TYPES:
        recipe = Recipe(recipe_id, kind, kind, conditions=conditions)
        recipe.inputs = [ingredient(data["ingredient"])]
        recipe.outputs = [result(data["result"])]
        recipe.details = [f"{data.get('cookingtime', 200) / 20:g} s", f"{data.get('experience', 0):g} XP"]
        return recipe
    if kind in MACHINE_TYPES:
        recipe = Recipe(recipe_id, kind, kind, conditions=conditions)
        for entry in data.get("inputs", []):
            slot = ingredient(entry["ingredient"])
            slot.count = entry.get("count", 1)
            slot.consumed = entry.get("consumed", True)
            recipe.inputs.append(slot)
        for entry in data.get("tank_inputs", []):
            if "tag" in entry:
                recipe.inputs.append(Slot("fluid_tag", entry["tag"], amount=entry["amount"]))
            else:
                recipe.inputs.append(Slot("fluid", entry["id"], amount=entry["amount"]))
        for entry in data.get("outputs", []):
            slot = result(entry["item"])
            slot.chance = entry.get("chance", ALWAYS)
            recipe.outputs.append(slot)
        for entry in data.get("tank_outputs", []):
            recipe.outputs.append(Slot("fluid", entry["resource"]["id"], amount=entry["amount"]))
        duration = data["duration"]
        energy = data.get("energy_per_tick", 0)
        recipe.details = [f"{duration / 20:g} s"]
        if kind not in FUELLED_TYPES:
            recipe.details += [f"{energy} MU/t", f"{energy * duration:,} MU"]
        if "mode" in data:
            recipe.details.insert(0, f"Mode: {data['mode']}")
        if "research" in data:
            namespace, _, path = data["research"].partition(":")
            # The id is a research unlock (ResearchTexts.unlockKey names it).
            name = repo.lang(f"research.{namespace}.unlock.{path}") or title_case(data["research"])
            recipe.details.append(f"Research: {name}")
        return recipe
    raise ValueError(f"{recipe_id}: unknown recipe type {kind}; add a reader in scripts/wiki/wikigen/recipes.py")


def load(mod: Mod, repo: Repo) -> list[Recipe]:
    recipes = []
    root = mod.recipe_dir()
    for path in sorted(glob.glob(os.path.join(root, "**", "*.json"), recursive=True)):
        rel = os.path.relpath(path, root)[:-5].replace(os.sep, "/")
        recipes.append(parse(f"{mod.modid}:{rel}", read_json(path), repo))
    return recipes


def machine_title(machine: str, repo: Repo) -> str:
    if machine == CRAFTING:
        return "Crafting Table"
    if machine in COOKING_TYPES:
        return COOKING_TYPES[machine]
    return repo.item_name(machine)


def machine_order(machine: str) -> tuple:
    if machine == CRAFTING:
        return (0, "")
    if machine in COOKING_TYPES:
        return (1, machine)
    return (2, machine)
