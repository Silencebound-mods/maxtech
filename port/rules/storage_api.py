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


# --- The compile gate (port/storage-errors.md, step 2): moves every area of Storage needs ----------------------------

# Item.use: 26.1 returns an InteractionResult, 1.21.1 an InteractionResultHolder of the hand's stack. The body moves to
# portUse unchanged; the holder carries the stack in the hand afterwards (Storage's items never transform it).
_ITEM_USE = re.compile(r"public InteractionResult use\(Level (\w+), Player (\w+), InteractionHand (\w+)\)\s*\{")
_HOLDER = "net.minecraft.world.InteractionResultHolder"


def item_use(text: str, rel: str) -> str:
    mask = _mask(text)
    for m in reversed([m for m in _ITEM_USE.finditer(text) if mask[m.start()]]):
        end = _close(text, mask, m.end() - 1, "{}")
        level, player, hand = m.groups()
        body = re.sub(rf"super\.use\(\s*{level},\s*{player},\s*{hand}\s*\)",
                      f"super.use({level}, {player}, {hand}).getResult()", text[m.end():end])
        text = (f"{text[:m.start()]}public {_HOLDER}<net.minecraft.world.item.ItemStack> use(Level {level}, "
                f"Player {player}, InteractionHand {hand}) {{\n"
                f"        return new {_HOLDER}<>(portUse({level}, {player}, {hand}), {player}.getItemInHand({hand}));\n"
                f"    }}\n\n"
                f"    private InteractionResult portUse(Level {level}, Player {player}, InteractionHand {hand}) {{"
                f"{body}}}{text[end + 1:]}")
    return text


# ServerPlayer.level() is a ServerLevel in 26.1; 1.21.1's is a Level and serverLevel() the ServerLevel. Names declared
# only as ServerPlayer in a file get serverLevel(); elsewhere a `ServerLevel x = p.level();` gets a cast.
def server_level(text: str, rel: str) -> str:
    server = set(re.findall(r"\bServerPlayer\s+(\w+)\s*[=;:,)]", text))
    other = set(re.findall(r"(?<![\w.])(?!ServerPlayer\b)[A-Z][\w.<>?]*\s+(\w+)\s*[=;:,)]", text))
    # lambda parameters have no declared type
    other |= set(re.findall(r"(\w+)\s*->", text)) | set(re.findall(r"[(,]\s*(\w+)\s*\)\s*->", text))
    for name in server - other:
        text = re.sub(rf"(?<![\w.]){name}\.level\(\)", f"{name}.serverLevel()", text)
    return re.sub(r"(ServerLevel \w+ = )(\w+\.level\(\));", r"\1(ServerLevel) \2;", text)


def cooldowns(text: str, rel: str) -> str:
    """26.1's cooldowns take the stack (its cooldown group, the item unless set), 1.21.1's the item."""
    return re.sub(r"getCooldowns\(\)\.(isOnCooldown|addCooldown)\(\s*([\w.]+(?:\(\))?)\s*([,)])",
                  r"getCooldowns().\1(\2.getItem()\3", text)


def without_be_side_effects(text: str, rel: str) -> str:
    """26.1's UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS flag is Lib's PortSaving.withoutSideEffects around the change; the
    position is taken first, since a lambda cannot capture a loop's counters."""
    rx = re.compile(r"([\w.()]+)\.setBlock\(([^;]*?)\s*\|\s*Block\.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS\);")
    while True:
        mask = _mask(text)
        m = next((m for m in rx.finditer(text) if mask[m.start()]), None)
        if m is None:
            return text
        args = _split_args(text, mask, m.start(2), m.end(2))
        text = (f"{text[:m.start()]}{{\n            net.minecraft.core.BlockPos portPos = {args[0]};\n"
                f"            dev.silencebound.maxtech.lib.shim.saving.PortSaving.withoutSideEffects(() -> "
                f"{m.group(1)}.setBlock(portPos, {', '.join(args[1:])}));\n        }}{text[m.end():]}")


def wrap_args(pattern: str, fmt: str):
    """Each call matching `pattern` (ending at its `(`): the balanced argument text `a` becomes fmt.format(a=a)."""
    rx = re.compile(pattern)

    def fn(text: str, rel: str) -> str:
        mask = _mask(text)
        for m in reversed([m for m in rx.finditer(text) if mask[m.start()]]):
            close = _close(text, mask, m.end() - 1)
            text = f"{text[:m.end()]}{fmt.format(a=text[m.end():close])}{text[close:]}"
        return text

    return fn


def _split_args(text: str, mask: list[bool], start: int, end: int) -> list[str]:
    args, depth, at = [], 0, start
    for i in range(start, end):
        if mask[i] and text[i] in "([{":
            depth += 1
        elif mask[i] and text[i] in ")]}":
            depth -= 1
        elif mask[i] and text[i] == "," and depth == 0:
            args.append(text[at:i].strip())
            at = i + 1
    args.append(text[at:end].strip())
    return args


def compound_store(text: str, rel: str) -> str:
    """26.1's CompoundTag.store(key, codec, value) encodes with NbtOps; 1.21.1 puts the encoded tag."""
    names = set(re.findall(r"\bCompoundTag\s+(\w+)\s*[=;:)]", text))
    if not names:
        return text
    rx = re.compile(rf"(?<![\w.])({'|'.join(sorted(names))})\.store\(")
    while True:
        mask = _mask(text)
        m = next((m for m in rx.finditer(text) if mask[m.start()]), None)
        if m is None:
            return text
        close = _close(text, mask, m.end() - 1)
        args = _split_args(text, mask, m.end(), close)
        if len(args) != 3:
            raise SystemExit(f"storage_api.py: CompoundTag.store with {len(args)} arguments in {rel}")
        text = (f"{text[:m.start()]}{m.group(1)}.put({args[0]}, {args[1]}.encodeStart("
                f"net.minecraft.nbt.NbtOps.INSTANCE, {args[2]}).getOrThrow()){text[close + 1:]}")


_COMPONENTS = "dev.silencebound.maxtech.storage.shim.ComponentPatches"
_REMAINDERS = "dev.silencebound.maxtech.storage.shim.Remainders"

# Block.affectNeighborsAfterRemoval (26.1) runs on the server after a block was replaced by another block; 1.21.1's
# onRemove runs for every state change and removes the block entity in super, so the body runs after it, guarded.
_AFTER_REMOVAL = re.compile(r"protected void affectNeighborsAfterRemoval\(BlockState (\w+), ServerLevel (\w+), "
                            r"BlockPos (\w+),\s*boolean (\w+)\)\s*\{\s*"
                            r"super\.affectNeighborsAfterRemoval\(\1, \2, \3, \4\);")


def after_removal(text: str, rel: str) -> str:
    def one(m: re.Match[str]) -> str:
        state, level, pos, piston = m.groups()
        return (f"protected void onRemove(BlockState {state}, net.minecraft.world.level.Level portLevel, BlockPos {pos},"
                f"\n            BlockState portNewState, boolean {piston}) {{\n"
                f"        super.onRemove({state}, portLevel, {pos}, portNewState, {piston});\n"
                f"        if ({state}.is(portNewState.getBlock()) || !(portLevel instanceof ServerLevel {level})) {{\n"
                f"            return;\n"
                f"        }}")

    return _AFTER_REMOVAL.sub(one, text)


def recipe_save_ids(text: str, rel: str) -> str:
    """RecipeBuilder.save(output, ResourceKey) (26.1) is save(output, ResourceLocation)."""
    rx = re.compile(r"(?<!ComponentCopyingRecipe)\.save\(recipes\.output\(\),")
    mask = _mask(text)
    for m in reversed([m for m in rx.finditer(text) if mask[m.start()]]):
        close = _close(text, mask, m.start() + len(".save"))
        arg = text[m.end():close]
        depth = 0
        for i, c in enumerate(arg):
            depth += {"(": 1, ")": -1}.get(c, 0) if mask[m.end() + i] else 0
            if depth == 0 and c == "," and mask[m.end() + i]:
                raise SystemExit(f"storage_api.py: save(recipes.output(), ...) with more arguments in {rel}")
        inner = re.fullmatch(r"\s*ResourceKey\.create\(Registries\.RECIPE,\s*(.*)\)\s*", arg, re.S)
        new = f" {inner.group(1)}" if inner else f" ({arg.strip()}).location()"
        text = f"{text[:m.end()]}{new}{text[close:]}"
    return text

_CHAT = [
    # 26.1's click and hover events are records per action; 1.21.1's are one class with an action
    *[Regex(rf"\bnew ClickEvent\.{kind}\(", f"new net.minecraft.network.chat.ClickEvent("
            f"net.minecraft.network.chat.ClickEvent.Action.{action}, ", files=STORAGE)
      for kind, action in (("RunCommand", "RUN_COMMAND"), ("SuggestCommand", "SUGGEST_COMMAND"),
                           ("CopyToClipboard", "COPY_TO_CLIPBOARD"))],
    Regex(r"\bnew HoverEvent\.ShowText\(", "new net.minecraft.network.chat.HoverEvent("
          "net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT, ", files=STORAGE),
]

# Item.inventoryTick: 26.1 ticks on the server with the equipment slot; 1.21.1 on both sides with the inventory index
_INVENTORY_TICK = re.compile(r"public void inventoryTick\(ItemStack (\w+), ServerLevel (\w+), Entity (\w+), "
                             r"@Nullable EquipmentSlot (\w+)\)\s*\{")


def inventory_tick(text: str, rel: str) -> str:
    def one(m: re.Match[str]) -> str:
        stack, level, owner, slot = m.groups()
        return (f"public void inventoryTick(ItemStack {stack}, net.minecraft.world.level.Level portLevel, Entity {owner},"
                f" int portSlot,\n            boolean portSelected) {{\n"
                f"        if (!(portLevel instanceof ServerLevel {level})) {{\n"
                f"            return;\n"
                f"        }}\n"
                f"        @Nullable EquipmentSlot {slot} = dev.silencebound.maxtech.storage.shim.TickSlots.of(portSlot, "
                f"portSelected);")

    return _INVENTORY_TICK.sub(one, text)


def string_tag_patterns(text: str, rel: str) -> str:
    """StringTag is a record on 26.1 only: `x instanceof StringTag(String v)` binds the value through getAsString."""
    counter = iter(range(1000))

    def one(m: re.Match[str]) -> str:
        name = f"portString{next(counter)}"
        return f"{m.group(1)} instanceof StringTag {name} && {name}.getAsString() instanceof String {m.group(2)}"

    return re.sub(r"(\w+) instanceof StringTag\(String (\w+)\)", one, text)


GATE = [
    Transform(string_tag_patterns, name="StringTag(String) patterns", files=STORAGE),
    Transform(inventory_tick, name="inventoryTick(ServerLevel, EquipmentSlot) -> (Level, int, boolean)",
              files=STORAGE_MAIN),
    Transform(item_use, name="Item.use -> InteractionResultHolder", files=STORAGE_MAIN),
    # outside useItemOn (rewritten above) 26.1's server-side success is plain SUCCESS
    Regex(r"\bInteractionResult\.SUCCESS_SERVER\b", "InteractionResult.SUCCESS", files=STORAGE),
    Transform(server_level, name="ServerPlayer.level() -> serverLevel()", files=STORAGE),
    Transform(cooldowns, name="cooldowns by item", files=STORAGE),
    # 26.1's permission sets are 1.21.1's levels (gamemaster = 2)
    Regex(r"\.permissions\(\)\.hasPermission\(Permissions\.COMMANDS_GAMEMASTER\)", ".hasPermissions(2)",
          files=STORAGE),
    Regex(r"^import net\.minecraft\.server\.permissions\.\w+;\n", "", scope="all", flags=re.MULTILINE,
          files=STORAGE),
    Regex(r"\bCommands\.hasPermission\(([^()]*)\)", r"source -> source.hasPermission(\1)", files=STORAGE),
    *_CHAT,
    # Inventory's selected slot is a field on 1.21.1; getNonEquipmentItems() is the 36 main slots (items)
    Regex(r"(\w+(?:\(\))?)\.setSelectedSlot\(([^;]*)\);", r"\1.selected = \2;", files=STORAGE),
    Regex(r"\.getSelectedSlot\(\)", ".selected", files=STORAGE),
    Regex(r"\.getSelectedItem\(\)", ".getSelected()", files=STORAGE),
    Regex(r"\.getNonEquipmentItems\(\)", ".items", files=STORAGE),
    # Registry.get(TagKey) is getTag on 1.21.1 (an Optional of the named set in both)
    Regex(r"\b(BuiltInRegistries\.(?:ITEM|FLUID|BLOCK))\.get\(((?:\w+\.)?tag(?:\(\)(?:\.get\(\))?)?)\)",
          r"\1.getTag(\2)", files=STORAGE),
    # LevelHeightAccessor: getMinY() is getMinBuildHeight(), getMaxY() the highest buildable y
    Regex(r"\.getMinY\(\)", ".getMinBuildHeight()", files=STORAGE),
    Regex(r"\b(\w+(?:\.getLevel\(\))?)\.getMaxY\(\)", r"(\1.getMaxBuildHeight() - 1)", files=STORAGE),
    # UPDATE_SKIP_ALL_SIDEEFFECTS (816) without its 26.1-only bits; a state change of the same block keeps its block
    # entity on 1.21.1 anyway, and Storage's onPlace/onRemove skip same-block changes
    Regex(r"\bBlock\.UPDATE_SKIP_ALL_SIDEEFFECTS\b", "(Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS)",
          files=STORAGE),
    # 26.1's UPDATE_SKIP_ON_PLACE has no 1.21.1 counterpart: onPlace runs (only GameTests set it)
    Regex(r"\s*\|\s*Block\.UPDATE_SKIP_ON_PLACE\b", "", files=STORAGE),
    Regex(r"\bBlock\.UPDATE_SKIP_ON_PLACE\s*\|\s*", "", files=STORAGE),
    Transform(without_be_side_effects, name="UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS -> withoutSideEffects",
              files=STORAGE),
    # 26.1's fixed-width ByteBufCodecs.LONG; a var long carries the same values (both ends run this code)
    Regex(r"\bByteBufCodecs\.LONG\b", "ByteBufCodecs.VAR_LONG", files=STORAGE),
    Regex(r"\bChunkPos\.unpack\(", "new ChunkPos(", files=STORAGE),
    Regex(r"\.getPos\(\)\.pack\(\)", ".getPos().toLong()", files=STORAGE),
    Regex(r"\bCollisionContext\.placementContext\(", "CollisionContext.of(", files=STORAGE),
    Regex(r"\bVec3i\.STREAM_CODEC\b", "net.minecraft.network.codec.StreamCodec.composite("
          "ByteBufCodecs.VAR_INT, Vec3i::getX, ByteBufCodecs.VAR_INT, Vec3i::getY, ByteBufCodecs.VAR_INT, Vec3i::getZ, "
          "Vec3i::new)", files=STORAGE),
    Regex(r"\bRotation\.STREAM_CODEC\b",
          "net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs.enumCodec(Rotation.class)", files=STORAGE),
    # DeviceSettings: 26.1's component map is a DataComponentGetter, 1.21.1's no DataComponentHolder; a patch builder
    # takes a whole map only on 26.1
    Transform(wrap_args(r"\.paste\(\)\.accept\(", "() -> {a}"), name="paste(map) -> holder", files=STORAGE),
    Regex(r"(\w+|DataComponentPatch\.builder\(\))\.set\(([\w.]+(?:\(\))?\.copy\(\)\.get\(\))\)",
          rf"{_COMPONENTS}.set(\1, \2)", files=STORAGE),
    # recipes: ids are ResourceLocations on 1.21.1; remainders and burn time are NeoForge's stack hooks
    Regex(r"\.byKey\(\s*ResourceKey\.(?:<Recipe<\?>>)?create\(\s*Registries\.RECIPE,\s*([^;]*?)\)\)", r".byKey(\1)",
          files=STORAGE),
    Regex(r"\b\w+\.item\(\)\.getCraftingRemainder\(", f"{_REMAINDERS}.of(", files=STORAGE),
    Regex(r"\b(\w+)\.getCraftingRemainder\(\)", rf"{_REMAINDERS}.of(\1)", files=STORAGE),
    Regex(r"\.getBurnTime\(RecipeType\.SMELTING, \w+\.fuelValues\(\)\)", ".getBurnTime(RecipeType.SMELTING)",
          files=STORAGE),
    Transform(after_removal, name="affectNeighborsAfterRemoval -> onRemove", files=STORAGE),
    # datagen recipe builders (content's recipe hooks): no cooking book category argument, ids, no item lookup
    Regex(r"\.(smelting|blasting)\((.*?),\s*(RecipeCategory\.\w+),\s*CookingBookCategory\.\w+,", r".\1(\2, \3,",
          flags=re.S, files=STORAGE),
    Transform(recipe_save_ids, name="RecipeBuilder.save(output, ResourceKey) -> ResourceLocation", files=STORAGE),
    Regex(r"\b(Shaped|Shapeless)RecipeBuilder\.(shaped|shapeless)\(BuiltInRegistries\.ITEM, ", r"\1RecipeBuilder.\2(",
          files=STORAGE),
    Transform(compound_store, name="CompoundTag.store -> put(encoded)", files=STORAGE),
    # Direction.getNormal() is 26.1's getUnitVec3i()
    Regex(r"\.getUnitVec3i\(\)", ".getNormal()", files=STORAGE),
    # client: shift and toasts
    Regex(r"\b(?:Minecraft\.getInstance\(\)|minecraft)\.hasShiftDown\(\)",
          "net.minecraft.client.gui.screens.Screen.hasShiftDown()", files=STORAGE),
    Regex(r"\.getToastManager\(\)", ".getToasts()", files=STORAGE),
]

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
    *GATE,
]
