"""26.1 -> 1.21.1 api moves that every area of Storage needs (port/storage-errors.md, "Top missing symbols").

Written for step 1 (saving and transfer), but each holds Storage-wide, so they apply to all of Storage; the other
areas' counts change with them. Each fact is checked against NeoForge 21.1.268's sources (port/README.md, "Versions").
"""

import re

from framework import ImportMove, Regex, Rename, Transform, split_java

STORAGE = ("storage/**/*.java",)
STORAGE_MAIN = ("storage/*/src/main/java/**/*.java",)
_MISC = "dev.silencebound.maxtech.lib.shim.misc"


def _mask(text: str) -> list[bool]:
    mask: list[bool] = []
    for kind, part in split_java(text):
        mask.extend([kind == "code"] * len(part))
    return mask


def _close(text: str, mask: list[bool], open_: int, pair: str = "()") -> int:
    """Index of the bracket that closes the one at `open_`."""
    depth = 0
    for i in range(open_, len(text)):
        if mask[i] and text[i] == pair[0]:
            depth += 1
        elif mask[i] and text[i] == pair[1]:
            depth -= 1
            if depth == 0:
                return i
    raise SystemExit("storage_api.py: unbalanced brackets")


def _drop_unused_import(text: str, cls: str) -> str:
    imp = f"import {cls};\n"
    simple = cls.rsplit(".", 1)[-1]
    if imp in text and not re.search(rf"\b{simple}\b", text.replace(imp, "")):
        text = text.replace(imp, "")
    return text


def _add_import(text: str, cls: str) -> str:
    if f"import {cls};" in text:
        return text
    m = re.search(r"^import .*;\n", text, re.MULTILINE)
    at = m.start() if m else text.index("\n", text.index("package ")) + 1
    return f"{text[:at]}import {cls};\n{text[at:]}"


# --- Tooltips: 26.1's appendHoverText(stack, context, TooltipDisplay, Consumer, flag) is 1.21.1's (stack, context,
# List<Component>, flag); the Consumer stays as a local, so the body is unchanged.
_HOVER = re.compile(r"(public void appendHoverText\(\s*ItemStack (\w+),\s*(?:Item\.)?TooltipContext (\w+),\s*)"
                    r"TooltipDisplay (\w+),\s*Consumer<Component> (\w+),\s*TooltipFlag (\w+)\)\s*\{")


def hover_text(text: str, rel: str) -> str:
    if "TooltipDisplay" not in text:
        return text
    mask = _mask(text)
    out, pos = [], 0
    for m in _HOVER.finditer(text):
        if not mask[m.start()]:
            continue
        display, lines = m.group(4), m.group(5)
        body_end = _close(text, mask, m.end() - 1, "{}")
        body = text[m.end():body_end]
        body = re.sub(rf"super\.appendHoverText\(\s*(\w+),\s*(\w+),\s*{display},\s*{lines},\s*(\w+)\)",
                      r"super.appendHoverText(\1, \2, portLines, \3)", body)
        out.append(text[pos:m.start()])
        out.append(f"{m.group(1)}java.util.List<Component> portLines, TooltipFlag {m.group(6)}) {{\n"
                   f"        Consumer<Component> {lines} = portLines::add;")
        out.append(body)
        pos = body_end
    out.append(text[pos:])
    return _drop_unused_import("".join(out), "net.minecraft.world.item.component.TooltipDisplay")


# --- Components: 26.1's DataComponentGetter is 1.21.1's DataComponentHolder (ItemStack is one); a block entity's
# applyImplicitComponents gets a DataComponentInput, read through ComponentInputs.holder so reads still mark
# components as taken.
_IMPLICIT = re.compile(r"(protected void applyImplicitComponents\()DataComponentHolder (\w+)\)\s*\{")


def implicit_components(text: str, rel: str) -> str:
    def one(m: re.Match[str]) -> str:
        return (f"{m.group(1)}net.minecraft.world.level.block.entity.BlockEntity.DataComponentInput portInput) {{\n"
                f"        DataComponentHolder {m.group(2)} = {_MISC}.ComponentInputs.holder(portInput::get);")

    text, n = _IMPLICIT.subn(one, text)
    if n:
        text = re.sub(r"super\.applyImplicitComponents\(\s*\w+\s*\)", "super.applyImplicitComponents(portInput)", text)
    return text


# --- Block entity data: 26.1's TypedEntityData<BlockEntityType<?>> is 1.21.1's CustomData with an id ------------------
_TYPED = r"TypedEntityData<(?:[^<>]|<[^<>]*>)*>"


def typed_entity_data(text: str, rel: str) -> str:
    if "TypedEntityData" not in text:
        return text
    names = set(re.findall(_TYPED + r"\s+(\w+)\s*=", text))
    text = re.sub(r"\bTypedEntityData\.(?:<(?:[^<>]|<[^<>]*>)*>)?of\(", f"{_MISC}.TypedEntityData.of(", text)
    text = re.sub(r"(?<![\w.])" + _TYPED, "net.minecraft.world.item.component.CustomData", text)
    for name in names:
        text = re.sub(rf"(?<![\w.]){name}\.(type|copyTagWithoutId)\(\)", rf"{_MISC}.TypedEntityData.\1({name})", text)
    text = re.sub(r"\bstack\.get\(DataComponents\.BLOCK_ENTITY_DATA\)\.copyTagWithoutId\(\)",
                  f"{_MISC}.TypedEntityData.copyTagWithoutId(stack.get(DataComponents.BLOCK_ENTITY_DATA))", text)
    return text.replace("import net.minecraft.world.item.component.TypedEntityData;\n", "")


# --- CompoundTag.keySet() is getAllKeys(): only on variables declared as CompoundTag (Map.keySet stays) -------------


def compound_keys(text: str, rel: str) -> str:
    for name in set(re.findall(r"\bCompoundTag\s+(\w+)\s*[=;:)]", text)):
        text = re.sub(rf"(?<![\w.]){name}\.keySet\(\)", f"{name}.getAllKeys()", text)
    return text


# --- Menus: 26.1's AbstractContainerMenu.addStandardInventorySlots(container, left, top) (3 rows, then the hotbar 58
# below the top), which 1.21.1 lacks; inlined, since addSlot is protected.


def standard_inventory_slots(text: str, rel: str) -> str:
    rx = re.compile(r"(?<![\w.])addStandardInventorySlots\(")
    while True:
        mask = _mask(text)
        m = next((m for m in rx.finditer(text) if mask[m.start()]), None)
        if m is None:
            return text
        close = _close(text, mask, m.end() - 1)
        args = [a.strip() for a in text[m.end():close].split(",")]
        if len(args) != 3 or text[close + 1] != ";":
            raise SystemExit(f"storage_api.py: addStandardInventorySlots call in {rel} has an unexpected shape")
        slot = "net.minecraft.world.inventory.Slot"
        block = ("{\n"
                 f"            net.minecraft.world.Container portInventory = {args[0]};\n"
                 f"            int portLeft = {args[1]};\n"
                 f"            int portTop = {args[2]};\n"
                 "            for (int portRow = 0; portRow < 3; portRow++) {\n"
                 "                for (int portColumn = 0; portColumn < 9; portColumn++) {\n"
                 f"                    addSlot(new {slot}(portInventory, portColumn + (portRow + 1) * 9,\n"
                 "                            portLeft + portColumn * 18, portTop + portRow * 18));\n"
                 "                }\n"
                 "            }\n"
                 "            for (int portColumn = 0; portColumn < 9; portColumn++) {\n"
                 f"                addSlot(new {slot}(portInventory, portColumn, portLeft + portColumn * 18, portTop + 58));\n"
                 "            }\n"
                 "        }")
        text = text[:m.start()] + block + text[close + 2:]


# --- Item use on blocks: 26.1's useItemOn returns an InteractionResult, 1.21.1's an ItemInteractionResult. In 26.1
# TRY_WITH_EMPTY_HAND goes on to useWithoutItem and PASS skips the block; Storage's parts (CablePart.useItemOn) follow
# the block's shape, so both kinds of useItemOn are rewritten.
_ITEM_RESULTS = {
    "SUCCESS": "SUCCESS",
    "SUCCESS_SERVER": "SUCCESS",
    "CONSUME": "CONSUME",
    "FAIL": "FAIL",
    "PASS": "SKIP_DEFAULT_BLOCK_INTERACTION",
    "TRY_WITH_EMPTY_HAND": "PASS_TO_DEFAULT_BLOCK_INTERACTION",
}
_USE_ITEM_ON = re.compile(r"(?<![\w.])InteractionResult(\s+useItemOn\([^)]*\)\s*\{)")
_ITEM_RESULT = "net.minecraft.world.ItemInteractionResult"


def use_item_on(text: str, rel: str) -> str:
    out, pos, found = [], 0, False
    mask = _mask(text)
    for m in _USE_ITEM_ON.finditer(text):
        if not mask[m.start()]:
            continue
        found = True
        end = _close(text, mask, m.end() - 1, "{}")
        body = text[m.end():end]
        body = re.sub(r"\bInteractionResult\.(\w+)\b",
                      lambda r: f"ItemInteractionResult.{_ITEM_RESULTS.get(r.group(1), r.group(1))}", body)
        body = re.sub(r"instanceof ItemInteractionResult\.TryEmptyHandInteraction\b",
                      "== ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION", body)
        body = re.sub(r"!\((\w+) == ItemInteractionResult\.PASS_TO_DEFAULT_BLOCK_INTERACTION\)",
                      r"\1 != ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION", body)
        body = re.sub(r"(?<![\w.])InteractionResult(\s+\w+\s*=\s*[\w.]+\.useItemOn\()", r"ItemInteractionResult\1", body)
        out += [text[pos:m.start()], "ItemInteractionResult", m.group(1), body]
        pos = end
    out.append(text[pos:])
    text = "".join(out)
    return _add_import(text, _ITEM_RESULT) if found else text


def long_composites(text: str, rel: str) -> str:
    """26.1's StreamCodec.composite takes up to twelve fields, 1.21.1's six: longer ones go to Lib's StreamCodecs."""
    rx = re.compile(r"\bStreamCodec\s*\.\s*composite\(")
    mask = _mask(text)
    for m in reversed([m for m in rx.finditer(text) if mask[m.start()]]):
        close = _close(text, mask, m.end() - 1)
        depth, commas = 0, 0
        for i in range(m.end(), close):
            if mask[i] and text[i] in "([{":
                depth += 1
            elif mask[i] and text[i] in ")]}":
                depth -= 1
            elif mask[i] and text[i] == "," and depth == 0:
                commas += 1
        if commas + 1 > 13:
            text = f"{text[:m.start()]}{_MISC}.StreamCodecs.composite({text[m.end():]}"
    return text


RULES = [
    Transform(hover_text, name="appendHoverText(TooltipDisplay, Consumer) -> (List)", files=STORAGE_MAIN),
    ImportMove("net.minecraft.core.component.DataComponentGetter", "net.minecraft.core.component.DataComponentHolder",
               files=STORAGE),
    Rename("DataComponentGetter", "DataComponentHolder", files=STORAGE),
    Transform(implicit_components, name="applyImplicitComponents(DataComponentInput)", files=STORAGE_MAIN),
    Transform(typed_entity_data, name="TypedEntityData -> CustomData", files=STORAGE),
    Transform(compound_keys, name="CompoundTag.keySet -> getAllKeys", files=STORAGE),
    # ItemContainerContents.nonEmptyItemCopyStream() (26.1) is nonEmptyStream() of copies
    Regex(r"\.nonEmptyItemCopyStream\(\)", ".nonEmptyStream().map(net.minecraft.world.item.ItemStack::copy)",
          files=STORAGE),
    # 26.1's Player.preventsBlockDrops() returns abilities.instabuild
    Regex(r"\.preventsBlockDrops\(\)", ".getAbilities().instabuild", files=STORAGE),
    Transform(standard_inventory_slots, name="addStandardInventorySlots inlined", files=STORAGE_MAIN),
    Transform(use_item_on, name="useItemOn -> ItemInteractionResult", files=STORAGE_MAIN),
    Transform(long_composites, name="StreamCodec.composite of 7+ fields -> StreamCodecs", files=STORAGE),
    # Registry.get(ResourceLocation) is 26.1's getValue (core.py covers BuiltInRegistries; this registry is Storage's)
    Regex(r"\bregistry\(\)\.getValue\(", "registry().get(",
          files=("storage/common/src/main/java/dev/silencebound/maxtech/storage/cell/CellTypes.java",)),
]
