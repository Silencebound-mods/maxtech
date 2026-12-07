"""Tests for the docs site generator, against the repository's real generated data.

Run: python3 -m unittest discover -s scripts/wiki -p 'test_*.py'
The strict-build test needs MkDocs (wiki/requirements.txt) and is skipped without it.
"""

from __future__ import annotations

import importlib.util
import os
import shutil
import subprocess
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from wikigen import pages, recipes, site  # noqa: E402
from wikigen.icons import Icons  # noqa: E402
from wikigen.repo import Repo, read_json  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
REPO = Repo(ROOT)


def recipe(recipe_id: str) -> recipes.Recipe:
    namespace, _, path = recipe_id.partition(":")
    mod = REPO.by_id[namespace]
    return recipes.parse(recipe_id, read_json(os.path.join(mod.recipe_dir(), path + ".json")), REPO)


class RecipeTypes(unittest.TestCase):
    """One real recipe of every type the mods ship."""

    def test_every_shipped_type_is_covered_here(self):
        types = {r.type for mod in REPO.mods for r in recipes.load(mod, REPO)}
        covered = {"minecraft:crafting_shaped", "minecraft:crafting_shapeless", "minecraft:smelting",
                   "minecraft:blasting", "maxtech_storage:lithograph", "maxtech_storage:assembler",
                   "maxtech_storage:fabricator", "maxtech_storage:component_copying",
                   "maxtech_storage:universal_terminal", "maxtech_farms:mixer", "maxtech_farms:vial",
                   "maxtech_farms:sampler_upgrade", "maxtech_lib:facade",
                   "maxtech_farms:bio_forge"}
        self.assertEqual(covered, types, "a new recipe type needs a test here")

    def test_crafting_shaped(self):
        r = recipe("maxtech_lib:conduit_layer")
        self.assertEqual(r.machine, recipes.CRAFTING)
        self.assertEqual(len(r.grid), 3)
        self.assertIsNone(r.grid[2][0])
        self.assertEqual(r.grid[0][1].id, "minecraft:piston")
        self.assertEqual(r.grid[0][0].kind, "tag")
        self.assertEqual(r.grid[0][0].id, "c:ingots/iron")
        self.assertEqual(r.outputs[0].id, "maxtech_lib:conduit_layer")

    def test_crafting_shapeless(self):
        r = recipe("maxtech_storage:insulated_copper_wire")
        self.assertTrue(r.shapeless)
        self.assertEqual([s.id for s in r.inputs], ["c:wires/copper", "c:wires/copper", "minecraft:dried_kelp"])
        self.assertEqual(r.outputs[0].count, 2)

    def test_smelting(self):
        r = recipe("maxtech_storage:silicon_smelting")
        self.assertEqual(r.machine, "minecraft:smelting")
        self.assertEqual(r.inputs[0].id, "maxtech_storage:silicon_blend")
        self.assertIn("10 s", r.details)

    def test_blasting(self):
        r = recipe("maxtech_storage:signal_alloy_ingot_blasting")
        self.assertEqual(r.machine, "minecraft:blasting")
        self.assertIn("5 s", r.details)
        self.assertEqual(r.outputs[0].id, "maxtech_storage:signal_alloy_ingot")

    def test_lithograph(self):
        r = recipe("maxtech_storage:lithograph/silicon_wafer")
        self.assertEqual(r.machine, "maxtech_storage:lithograph")
        self.assertEqual([(s.id, s.chance) for s in r.outputs][1], ("maxtech_storage:silicon_kerf", 2500))
        self.assertIn("Mode: slice", r.details)
        kept = recipe("maxtech_storage:lithograph/logic_die")
        self.assertFalse(kept.inputs[1].consumed)
        researched = recipe("maxtech_storage:lithograph/advanced_doped_wafer")
        self.assertIn("Research: " + REPO.lang("research.maxtech_storage.unlock.advanced_processors"), researched.details)

    def test_assembler(self):
        r = recipe("maxtech_storage:assembler/advanced_io_processor")
        self.assertEqual(r.inputs[1].id, "maxtech_storage:insulated_copper_wire")
        self.assertEqual(r.inputs[1].count, 2)
        self.assertIn("10 s", r.details)
        self.assertIn("16 MU/t", r.details)

    def test_fabricator(self):
        r = recipe("maxtech_storage:fabricator/casing_plate")
        self.assertEqual(r.inputs[0].id, "c:ingots/signal_alloy")
        self.assertIn("Mode: press", r.details)

    def test_component_copying(self):
        r = recipe("maxtech_storage:full_display")
        self.assertEqual([s.id for s in r.inputs],
                         ["maxtech_storage:display_panel", "maxtech_storage:small_cell_casing"])
        gated = recipe("maxtech_storage:p2p_energy_link_part")
        self.assertEqual(gated.conditions, ["Only while the `p2p_energy` module is on"])

    def test_universal_terminal(self):
        r = recipe("maxtech_storage:universal_terminal")
        self.assertEqual(len(r.inputs), 3)
        self.assertEqual(r.outputs[0].id, "maxtech_storage:universal_terminal")

    def test_mixer(self):
        r = recipe("maxtech_farms:mixer/advanced_medium")
        self.assertEqual((r.inputs[1].kind, r.inputs[1].id, r.inputs[1].amount), ("fluid_tag", "c:water", 1000))
        self.assertEqual((r.outputs[0].kind, r.outputs[0].id), ("fluid", "maxtech_farms:advanced_medium"))

    def test_bio_forge(self):
        r = recipe("maxtech_farms:bio_forge/cinderite_ingot_and_nitrate")
        self.assertEqual(r.machine, "maxtech_farms:bio_forge")
        self.assertEqual([s.id for s in r.outputs], ["maxtech_farms:cinderite_ingot", "maxtech_farms:nitrate_dust"])
        self.assertEqual(r.details, ["10 s"])
        self.assertEqual(r.conditions, ["Only in Farms' material modes `full`, `light`"])

    def test_vial(self):
        r = recipe("maxtech_farms:vial_from_iron_nugget")
        self.assertEqual(r.inputs[1].id, "c:nuggets/iron")
        self.assertIn("sampler.vialsPerCraft", r.note)

    def test_sampler_upgrade(self):
        r = recipe("maxtech_farms:sampler_upgrade")
        self.assertEqual(r.outputs[0].id, "maxtech_farms:sampler")

    def test_facade(self):
        r = recipe("maxtech_lib:facade")
        self.assertEqual(r.inputs[1].id, "c:plates/iron")
        self.assertEqual(r.outputs[0].count, 4)
        self.assertEqual(r.conditions, ["Only when a mod fills `#c:plates/iron`"])
        self.assertEqual(recipe("maxtech_lib:facade_from_ingot").conditions,
                         ["Only when no mod fills `#c:plates/iron`"])

    def test_mod_condition_names_the_mod(self):
        r = recipe("maxtech_storage:small_chemical_storage_cell")
        self.assertEqual(r.conditions, ["Needs Mekanism (`mekanism`)"])

    def test_unknown_type_fails(self):
        with self.assertRaises(ValueError):
            recipes.parse("x:y", {"type": "x:unknown"}, REPO)


class RecipePage(unittest.TestCase):
    def test_slots_link_to_items_and_show_icons(self):
        mod = REPO.by_id["maxtech_storage"]
        icons = Icons(REPO)
        entries = {m.modid: pages.entries_of(m) for m in REPO.mods}
        page = pages.Page(REPO, icons, mod, pages.item_anchors(REPO, entries))
        lines = "\n".join(pages.render_recipe(recipe("maxtech_storage:assembler"), page))
        self.assertIn("{#assembler}", lines)
        self.assertIn("`#c:ingots/iron`", lines)
        self.assertIn("(items.md#assembler)", lines)
        self.assertTrue(any(p.startswith("assets/icons/maxtech_storage/") for p in icons.used))


class Config(unittest.TestCase):
    def test_key_has_both_presets_and_lang(self):
        rows, _ = pages.config_rows(REPO.by_id["maxtech_storage"])
        row = next(r for r in rows if r["key"] == "bridges.pollIntervalTicks")
        self.assertEqual((row["standalone"], row["pack"]), (100, 200))
        self.assertEqual(row["name"], "Poll (ticks)")
        self.assertTrue(row["description"].startswith("Ticks between two reads"))

    def test_key_pack_lacks_keeps_standalone(self):
        mod = REPO.by_id["maxtech_storage"]
        self.assertNotIn("cells.itemsPerByte", mod.preset("pack"))
        rows, _ = pages.config_rows(mod)
        row = next(r for r in rows if r["key"] == "cells.itemsPerByte")
        self.assertEqual(row["pack"], row["standalone"])

    def test_page_marks_pack_difference(self):
        text = pages.config_page(REPO.by_id["maxtech_storage"])
        self.assertIn("| `bridges.pollIntervalTicks` | `100` | **`200`** |", text)


@unittest.skipUnless(importlib.util.find_spec("mkdocs"), "MkDocs is not installed")
class StrictBuild(unittest.TestCase):
    """`mkdocs build --strict` with the site's config fails on a broken link, and the private-build way works."""

    def build(self, extra_page: str | None) -> subprocess.CompletedProcess:
        tmp = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, tmp)
        docs = os.path.join(tmp, "docs")
        notes = os.path.join(tmp, "notes")
        os.makedirs(notes)
        with open(os.path.join(notes, "index.md"), "w", encoding="utf-8") as f:
            f.write("# Notes\n\nSee the [Storage recipes](../storage/recipes.md).\n")
        site.build(ROOT, docs, None, [("notes", notes)])
        if extra_page:
            with open(os.path.join(docs, "broken.md"), "w", encoding="utf-8") as f:
                f.write(extra_page)
        config = os.path.join(tmp, "mkdocs.yml")
        with open(config, "w", encoding="utf-8") as f:
            f.write(f"INHERIT: {os.path.relpath(os.path.join(ROOT, 'wiki', 'mkdocs.yml'), tmp)}\n"
                    f"docs_dir: docs\nsite_dir: site\n")
        env = dict(os.environ, DISABLE_MKDOCS_2_WARNING="true", NO_MKDOCS_2_WARNING="1")
        return subprocess.run([sys.executable, "-m", "mkdocs", "build", "--strict", "-f", config],
                              capture_output=True, text=True, env=env)

    def test_clean_build_passes(self):
        result = self.build(None)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_broken_link_fails(self):
        result = self.build("# Broken\n\n[Nowhere](storage/nowhere.md)\n")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("nowhere.md", result.stdout + result.stderr)

    def test_broken_anchor_fails(self):
        result = self.build("# Broken\n\n[No such recipe](storage/recipes.md#no-such-recipe)\n")
        self.assertNotEqual(result.returncode, 0)


if __name__ == "__main__":
    unittest.main()
