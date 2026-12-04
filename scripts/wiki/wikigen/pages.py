"""Renders the generated reference pages (recipes, blocks and items, config) as Markdown with md_in_html blocks.

Links and images are Markdown, not raw HTML, so MkDocs resolves them and `mkdocs build --strict` fails on a broken one.
Each page lives at <mod folder>/<page>.md; icons at assets/icons/.
"""

from __future__ import annotations

import html
import re

from . import recipes as rec
from .icons import Icons
from .repo import Mod, Repo

LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"


def md_text(text: str) -> str:
    """Lang text as Markdown text: no HTML, no stray emphasis or link syntax, Minecraft formatting codes dropped."""
    text = re.sub(r"§.", "", text)
    text = html.escape(text, quote=False)
    return re.sub(r"([\\`*_\[\]#|<>])", r"\\\1", text)


def attr(text: str) -> str:
    """Text for a Markdown image title, inside double quotes."""
    return text.replace('"', "'")


class Page:
    """Link helpers for one page at <folder>/<name>.md."""

    def __init__(self, repo: Repo, icons: Icons, mod: Mod, anchors: dict[str, str]):
        self.repo = repo
        self.icons = icons
        self.mod = mod
        # Item id -> link target of its entry on its mod's items page ("" when it has none).
        self.anchors = anchors

    def item_link(self, item_id: str) -> str | None:
        anchor = self.anchors.get(item_id)
        if not anchor:
            return None
        target = self.repo.mod_of(item_id)
        page = "items.md" if target is self.mod else f"../{target.folder}/items.md"
        return f"{page}#{anchor}"

    def icon(self, item_id: str) -> str | None:
        path = self.icons.icon_path(item_id)
        return f"../{path}" if path else None

    def slot_target(self, slot: rec.Slot) -> str | None:
        """The item a slot stands for on our pages: the item, or a tag's first item from our mods."""
        if slot.kind == "item":
            return slot.id
        if slot.kind == "tag":
            for item in self.repo.tag_items(slot.id):
                if self.repo.mod_of(item):
                    return item
        if slot.kind in ("fluid", "fluid_tag"):
            if self.repo.mod_of(slot.id):
                return slot.id + "_bucket"
        return None

    def slot_label(self, slot: rec.Slot) -> str:
        if slot.kind == "item":
            return self.repo.item_name(slot.id)
        if slot.kind == "tag":
            target = self.slot_target(slot)
            if target and self.repo.mod_of(slot.id):
                return f"{self.repo.item_name(target)} (#{slot.id})"
            return "#" + slot.id
        if slot.kind == "fluid_tag":
            return f"{slot.amount:,} mB #{slot.id}"
        if slot.kind == "fluid":
            return f"{slot.amount:,} mB {self.repo.item_name(slot.id)}"
        return slot.id

    def slot_html(self, slot: rec.Slot | None, letter: str = "") -> str:
        """One square slot: the icon (linked) or a letter, with the count in the corner."""
        if slot is None:
            return '<span class="mt-slot mt-empty"></span>'
        target = self.slot_target(slot)
        icon = self.icon(target) if target else None
        label = self.slot_label(slot)
        inner = f'![{md_text(label)}]({icon} "{attr(label)}")' if icon else f'<span title="{html.escape(label)}">{letter or label.lstrip("#")[:1].upper()}</span>'
        link = self.item_link(target) if target else None
        if link:
            inner = f"[{inner}]({link})"
        extra = ""
        if slot.count > 1:
            extra += f'<span class="mt-count">{slot.count}</span>'
        if slot.chance < rec.ALWAYS:
            extra += f'<span class="mt-chance">{slot.chance / 100:g}%</span>'
        classes = "mt-slot" + ("" if slot.consumed else " mt-kept")
        return f'<span class="{classes}">{inner}{extra}</span>'

    def name_link(self, slot: rec.Slot) -> str:
        """The slot's name as text, linked to its entry where it has one; tags as `#tag`."""
        target = self.slot_target(slot)
        link = self.item_link(target) if target else None
        if slot.kind == "tag" and target and self.repo.mod_of(slot.id):
            # Our own tags (maxtech_storage:silicon_wafer) name an item of ours: its name says more than the tag.
            name = md_text(self.repo.item_name(target))
            return (f"[{name}]({link})" if link else name) + f' <small>`#{slot.id}`</small>'
        if slot.kind in ("tag", "fluid_tag"):
            text = f"`{self.slot_label(slot)}`"
        else:
            text = md_text(self.slot_label(slot))
        return f"[{text}]({link})" if link else text


def item_anchors(repo: Repo, entries: dict) -> dict[str, str]:
    return {item_id: item_id.split(":", 1)[1] for mod_entries in entries.values() for item_id in mod_entries}


# ---- recipes ----


def render_recipe(recipe: rec.Recipe, page: Page) -> list[str]:
    title = md_text(page.repo.item_name(recipe.outputs[0].id)) if recipe.outputs else recipe.id
    lines = [f"### {title} {{#{recipe.anchor}}}", ""]
    # Letters for the legend: a shaped recipe's ingredients in key order, anything else in input order.
    letters: dict[int, str] = {}
    for i, slot in enumerate(recipe.inputs):
        letters[id(slot)] = LETTERS[i % len(LETTERS)]
    parts = ['<div class="mt-recipe" markdown="span">']
    if recipe.grid is not None:
        width = max(len(row) for row in recipe.grid)
        cells = "".join(page.slot_html(s, letters.get(id(s), "") if s else "") for row in recipe.grid
                        for s in row + [None] * (width - len(row)))
        parts.append(f'<span class="mt-grid mt-w{width}">{cells}</span>')
    else:
        cells = "".join(page.slot_html(s, letters[id(s)]) for s in recipe.inputs)
        parts.append(f'<span class="mt-row">{cells}</span>')
    details = " · ".join(md_text(d) for d in recipe.details)
    parts.append(f'<span class="mt-arrow">&rarr;<span class="mt-details">{details}</span></span>')
    outputs = "".join(page.slot_html(s) for s in recipe.outputs)
    parts.append(f'<span class="mt-row">{outputs}</span>')
    parts.append("</div>")
    lines.append("".join(parts))
    lines.append("")
    legend = []
    for slot in recipe.inputs:
        entry = f"**{letters[id(slot)]}** {page.name_link(slot)}"
        if slot.kind in ("item", "tag") and slot.count > 1:
            entry += f" ×{slot.count}"
        if not slot.consumed:
            entry += " (not used up)"
        legend.append(entry)
    out_text = ", ".join(
        page.name_link(s) + (f" ×{s.count}" if s.count > 1 else "") +
        (f" ({s.chance / 100:g}% chance)" if s.chance < rec.ALWAYS else "") for s in recipe.outputs)
    kind = "Shapeless. " if recipe.shapeless else ""
    lines.append(f'<p class="mt-legend" markdown="span">{kind}{" · ".join(legend)} &rarr; {out_text}</p>')
    lines.append("")
    if recipe.note:
        lines += [f'<p class="mt-note" markdown="span">{recipe.note}</p>', ""]
    for condition in recipe.conditions:
        lines += [f'<p class="mt-condition" markdown="span">{condition}</p>', ""]
    lines += [f'<p class="mt-id"><code>{recipe.id}</code></p>', ""]
    return lines


def recipes_page(mod: Mod, recipes: list[rec.Recipe], page: Page) -> str:
    lines = [f"# {mod.name} recipes", "",
             f"Every recipe {mod.name} ships, from its generated data. Ingredients written `#c:...` are item tags: any "
             "item in the tag works. Hover a slot for its name.", ""]
    machines = sorted({r.machine for r in recipes}, key=rec.machine_order)
    for machine in machines:
        group = [r for r in recipes if r.machine == machine]
        title = rec.machine_title(machine, page.repo)
        anchor = "machine-" + machine.split(":")[-1]
        lines += [f"## {md_text(title)} {{#{anchor}}}", ""]
        if machine not in (rec.CRAFTING, *rec.COOKING_TYPES):
            link = page.item_link(machine)
            name = f"[{md_text(title)}]({link})" if link else md_text(title)
            lines += [f"Made in the {name}.", ""]
        group.sort(key=lambda r: (page.repo.item_name(r.outputs[0].id) if r.outputs else "", r.id))
        for recipe in group:
            lines += render_recipe(recipe, page)
    return "\n".join(lines)


# ---- blocks and items ----


def entries_of(mod: Mod) -> dict[str, str]:
    """Every block and item of a mod: id -> "block" or "item", from lang names and item models."""
    entries: dict[str, str] = {}
    for key in mod.lang:
        parts = key.split(".")
        if len(parts) == 3 and parts[0] in ("block", "item") and parts[1] == mod.modid:
            item_id = f"{mod.modid}:{parts[2]}"
            if parts[0] == "block" or item_id not in entries:
                entries[item_id] = parts[0]
    # Item models other models build on (a sampler's in-hand model) are not items.
    parents = set()
    for model in mod.models.values():
        for part in (model, model.get("base", {}), *model.get("perspectives", {}).values()):
            if "parent" in part:
                parents.add(part["parent"])
    for model_id in mod.models:
        namespace, _, path = model_id.partition(":")
        if path.startswith("item/") and "/" not in path[5:] and model_id not in parents:
            entries.setdefault(f"{namespace}:{path[5:]}", "item")
    return entries


def descriptions(mod: Mod, name: str) -> list[str]:
    """Lang lines that describe an item: its tooltip, and whole-sentence tooltip and info lines (no placeholders)."""
    lines = []
    exact = [f"tooltip.{mod.modid}.{name}", f"jei.{mod.modid}.{name}.info", f"item.{mod.modid}.{name}.desc",
             f"block.{mod.modid}.{name}.desc"]
    for key in exact:
        if key in mod.lang:
            lines.append(mod.lang[key])
    prefix = f"tooltip.{mod.modid}.{name}."
    for key in sorted(mod.lang):
        if key.startswith(prefix) and "%" not in mod.lang[key] and len(mod.lang[key].split()) >= 5:
            lines.append(mod.lang[key])
    return lines


def items_page(mod: Mod, entries: dict[str, str], recipes_by_output: dict, page: Page) -> str:
    lines = [f"# {mod.name} blocks and items", "",
             "Every block and item the mod registers, with the recipes that make it. Icons show the item's texture, or "
             "one face of a block.", ""]
    for kind, title in (("block", "Blocks"), ("item", "Items")):
        ids = sorted((i for i, k in entries.items() if k == kind), key=lambda i: page.repo.item_name(i).lower())
        if not ids:
            continue
        lines += [f"## {title}", ""]
        for item_id in ids:
            name = item_id.split(":", 1)[1]
            lines += [f"### {md_text(page.repo.item_name(item_id))} {{#{name}}}", ""]
            icon = page.icon(item_id)
            head = f"![]({icon}){{.mt-icon}} " if icon else ""
            lines += [f'<p class="mt-itemhead" markdown="span">{head}<code>{item_id}</code></p>', ""]
            for text in descriptions(mod, name):
                lines += [md_text(text), ""]
            made = recipes_by_output.get(item_id, [])
            if made:
                links = []
                for recipe, recipe_mod in made:
                    target = "recipes.md" if recipe_mod is mod else f"../{recipe_mod.folder}/recipes.md"
                    machine = rec.machine_title(recipe.machine, page.repo)
                    links.append(f"[{md_text(machine)}]({target}#{recipe.anchor})")
                lines += ["Made by: " + ", ".join(links), ""]
    return "\n".join(lines)


# ---- config ----


def config_value(value) -> str:
    if isinstance(value, bool):
        return "`true`" if value else "`false`"
    if isinstance(value, (int, float)):
        return f"`{value}`"
    if isinstance(value, list):
        return "`[" + ", ".join(str(v) for v in value) + "]`" if value else "`[]`"
    return f"`{value}`"


def config_rows(mod: Mod) -> tuple[list[dict], list[dict]]:
    """Preset keys (server config, defaults from both presets) and the other configurable keys (from lang)."""
    standalone = mod.preset("standalone")
    pack = mod.preset("pack")
    prefix = f"{mod.modid}.configuration."
    preset_rows = []
    for key in sorted(standalone):
        preset_rows.append({
            "key": key,
            "name": mod.lang.get(prefix + key, ""),
            "standalone": standalone[key],
            # A preset other than standalone is layered over it (lib.config.Presets): a key it lacks keeps standalone's.
            "pack": pack.get(key, standalone[key]),
            "description": mod.lang.get(prefix + key + ".tooltip", ""),
        })
    other_rows = []
    named = {k[len(prefix):] for k in mod.lang if k.startswith(prefix) and not k.endswith(".tooltip")}
    sections = {".".join(k.split(".")[:i]) for k in named for i in range(1, k.count(".") + 1)}
    for full in sorted(mod.lang):
        if full.startswith(prefix) and full.endswith(".tooltip"):
            key = full[len(prefix):-len(".tooltip")]
            if key not in standalone and key != "preset" and key not in sections:
                other_rows.append({"key": key, "name": mod.lang.get(prefix + key, ""), "description": mod.lang[full]})
    return preset_rows, other_rows


def cell(text: str) -> str:
    return md_text(text).replace("\n", " ")


def described(row: dict) -> str:
    """The value's short name (it names the unit) in bold, then its tooltip."""
    name = f"**{cell(row['name'])}.** " if row["name"] else ""
    return name + cell(row["description"])


def config_page(mod: Mod) -> str:
    preset_rows, other_rows = config_rows(mod)
    lines = [f"# {mod.name} config", "",
             f"The server config's values take their defaults from the preset the `preset` key names: `standalone` "
             f"(the default) or `pack`, both built into the mod as `{mod.modid}/presets/standalone.json` and "
             f"`pack.json`. Where `pack` differs, its value is bold. Server owners can add their own presets in "
             f"`config/{mod.modid}/presets/`.", ""]
    sections: dict[str, list] = {}
    for row in preset_rows:
        sections.setdefault(row["key"].split(".")[0], []).append(row)
    for section, rows in sections.items():
        title = mod.lang.get(f"{mod.modid}.configuration.{section}", section)
        lines += [f"## {cell(title)} {{#{section.lower()}}}", "",
                  "| Key | Standalone | Pack | Description |", "|---|---|---|---|"]
        for row in rows:
            pack = config_value(row["pack"])
            if row["pack"] != row["standalone"]:
                pack = f"**{pack}**"
            lines.append(f"| `{row['key']}` | {config_value(row['standalone'])} | {pack} | {described(row)} |")
        lines.append("")
    if other_rows:
        lines += ["## Other settings {#other}", "",
                  "Values outside the presets: the client config, and content switches in the common config. Their "
                  "defaults are in the mod's code.", "", "| Key | Description |", "|---|---|"]
        for row in other_rows:
            lines.append(f"| `{row['key']}` | {described(row)} |")
        lines.append("")
    return "\n".join(lines)
