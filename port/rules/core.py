"""Core rules, applied before every package's rules: mechanical 26.1.2 -> 1.21.1 renames that hold everywhere.

Owner: the port skeleton (phase 1). Work packages add their rules to their own module (port/errors.md, "Ownership"),
not here; a rename every package needs goes here through one small, separate commit.
"""

import re

from framework import ImportMove, Regex, Rename, Transform, map_parts, split_java

# The vendored transfer api lives in Lib's shim layer (port/shim, NOTICE-transfer.md), relocated so it can never clash
# with another mod's copy or a later NeoForge.
TRANSFER = ImportMove("net.neoforged.neoforge.transfer", "dev.silencebound.maxtech.lib.shim.transfer",
                      note="vendored NeoForge transfer api")

# 26.1 renamed ResourceLocation to Identifier (and everything named after it).
NAMING = [
    Rename("IdentifierArgument", "ResourceLocationArgument"),
    Rename("IdentifierException", "ResourceLocationException"),
    Rename("Identifier", "ResourceLocation"),
    Rename("writeIdentifier", "writeResourceLocation"),
    Rename("readIdentifier", "readResourceLocation"),
    # ResourceKey.identifier() is location() on 1.21.1. Lib declares no identifier() method of its own.
    Regex(r"\.identifier\(\)", ".location()"),
]

# Packages that moved between 1.21.1 and 26.1.2 with the same classes inside.
MOVES = [
    ImportMove("net.minecraft.util.Util", "net.minecraft.Util"),
    ImportMove("net.minecraft.advancements.criterion", "net.minecraft.advancements.critereon"),
    # NeoForge's model data is a client package on 1.21.1.
    ImportMove("net.neoforged.neoforge.model.data", "net.neoforged.neoforge.client.model.data"),
    # 26.1 renamed ClickType to ContainerInput (same constants).
    ImportMove("net.minecraft.world.inventory.ContainerInput", "net.minecraft.world.inventory.ClickType"),
    Rename("ContainerInput", "ClickType"),
    # 26.1's Level.recipeAccess() is getRecipeManager() on 1.21.1.
    Regex(r"\.recipeAccess\(\)", ".getRecipeManager()"),
    # 1.21.1 has one GatherDataEvent for client and server data.
    Regex(r"GatherDataEvent\.Client\b", "GatherDataEvent"),
    # FML 4 (1.21.1) exposes the production flag as a field.
    Regex(r"FMLEnvironment\.isProduction\(\)", "FMLEnvironment.production"),
]

# Contract moves: 26.1 types that 1.21.1 lacks point at a Lib shim of the same name and shape, which the named work
# package writes under port/shim (port/errors.md). They live here, not in the package's rules, because they touch files
# of every package; until the shim class exists the error just names the shim type instead of the vanilla one.
_SHIM = "dev.silencebound.maxtech.lib.shim"
CONTRACTS = [
    # transfer: 26.1's Capabilities.Item/Fluid/Energy (ResourceHandler/EnergyHandler capabilities) as Lib's own
    # capabilities bridged to 1.21.1's IItemHandler/IFluidHandler/IEnergyStorage.
    ImportMove("net.neoforged.neoforge.capabilities.Capabilities", f"{_SHIM}.transfer.bridge.Capabilities"),
    # saving
    *[ImportMove(f"net.minecraft.world.level.storage.{n}", f"{_SHIM}.saving.{n}")
      for n in ("ValueInput", "ValueOutput", "TagValueInput", "TagValueOutput")],
    ImportMove("net.neoforged.neoforge.common.util.ValueIOSerializable", f"{_SHIM}.saving.ValueIOSerializable"),
    # saving (GameTests)
    *[ImportMove(f"net.minecraft.gametest.framework.{n}", f"{_SHIM}.gametest.{n}")
      for n in ("TestData", "FunctionGameTestInstance", "TestEnvironmentDefinition", "GameTestException")],
    # gui
    ImportMove("net.minecraft.client.gui.GuiGraphicsExtractor", f"{_SHIM}.client.gui.GuiGraphicsExtractor"),
    *[ImportMove(f"net.minecraft.client.input.{n}", f"{_SHIM}.client.gui.input.{n}")
      for n in ("MouseButtonEvent", "MouseButtonInfo", "InputWithModifiers", "KeyEvent", "CharacterEvent")],
    # other
    ImportMove("net.minecraft.util.ARGB", f"{_SHIM}.misc.ARGB"),
]

_UNNAMED =re.compile(r"(?<![\w$])_(?![\w$])")


# `case A _, B _ -> expr;` (Java 22): Java 21 allows one pattern per case label, so each gets its own case.
_MULTI_CASE = re.compile(r"^( *)case ((?:[\w.]+ _\s*,\s*)+[\w.]+ _)\s*->([^;{}\n]*;)$", re.MULTILINE)


def split_pattern_cases(text: str) -> str:
    def one(m: re.Match[str]) -> str:
        labels = [label.strip() for label in m.group(2).split(",")]
        return "\n".join(f"{m.group(1)}case {label} ->{m.group(3)}" for label in labels)

    return _MULTI_CASE.sub(one, text)


def unnamed_variables(text: str, rel: str) -> str:
    """Java 21 has no unnamed variables (`_`, final in 22); each becomes unused<N>, numbered per file so no two clash.

    `_` is a keyword since Java 9, so a lone `_` token in code is always an unnamed variable or pattern.
    """
    text = split_pattern_cases(text)
    counter = iter(range(1_000_000))
    return map_parts(text, ("code",), lambda t: _UNNAMED.sub(lambda m: f"unused{next(counter)}", t))


JAVA21 = [Transform(unnamed_variables, name="unnamed variables -> unused<N>")]


def _code_calls(text: str, rx: re.Pattern[str]):
    """(match, index of the closing parenthesis) of each match of `rx` (ending at a call's `(`) in code."""
    mask: list[bool] = []
    for kind, part in split_java(text):
        mask.extend([kind == "code"] * len(part))
    for m in rx.finditer(text):
        if not mask[m.start()]:
            continue
        depth, i = 1, m.end()
        while i < len(text) and depth:
            if mask[i]:
                depth += {"(": 1, ")": -1}.get(text[i], 0)
            i += 1
        yield m, i - 1


def append_argument(pattern: str, arg: str):
    """`<pattern>(args)` -> `<pattern>(args, arg)`, for a call 1.21.1 gives one more trailing parameter."""
    rx = re.compile(pattern + r"\s*\(")

    def fn(text: str, rel: str) -> str:
        for m, close in reversed(list(_code_calls(text, rx))):
            text = f"{text[:close]}, {arg}{text[close:]}"
        return text

    return fn


def overlay_messages(text: str, rel: str) -> str:
    """26.1's Player.sendOverlayMessage(c) is 1.21.1's displayClientMessage(c, true) (the action bar)."""
    rx = re.compile(r"\.sendOverlayMessage\s*\(")
    for m, close in reversed(list(_code_calls(text, rx))):
        text = f"{text[:m.start()]}.displayClientMessage({text[m.end():close]}, true){text[close + 1:]}"
    return text


def orientation_parameters(text: str, rel: str) -> str:
    """Block.neighborChanged's 26.1 `@Nullable Orientation` is 1.21.1's `BlockPos fromPos`; the import goes when
    nothing else names Orientation."""
    text = map_parts(text, ("code",), lambda t: re.sub(r"@Nullable\s+Orientation\s+(\w+)", r"BlockPos \1", t))
    imp = "import net.minecraft.world.level.redstone.Orientation;\n"
    if imp in text and not re.search(r"\bOrientation\b", text.replace(imp, "")):
        text = text.replace(imp, "")
    return text


# Small api renames between 26.1.2 and 1.21.1 that hold in every file (port/storage-errors.md, "Candidates for
# core.py"); each checked against NeoForge 21.1.268's sources or authlib 6.0.54.
API = [
    # authlib 6 (1.21.1): GameProfile.getName()/getId(); authlib 7 (26.1) made it a record
    Regex(r"\.getGameProfile\(\)\.name\(\)", ".getGameProfile().getName()"),
    Regex(r"\.getGameProfile\(\)\.id\(\)", ".getGameProfile().getId()"),
    Transform(overlay_messages, name="sendOverlayMessage -> displayClientMessage(c, true)"),
    # Player.canInteractWithBlock(BlockPos, double)
    Regex(r"\.isWithinBlockInteractionRange\(", ".canInteractWithBlock("),
    # record RecipeHolder(ResourceLocation id, T value): 26.1's id is a ResourceKey
    Regex(r"\.id\(\)\.location\(\)", ".id()"),
    # Registry.get(ResourceLocation) / get(ResourceKey) are 26.1's getValue
    Regex(r"\b(BuiltInRegistries\.[A-Z_]+)(\s*)\.getValue\(", r"\1\2.get("),
    # ChunkPos.asLong(int, int) / asLong(BlockPos) are 26.1's pack
    Regex(r"\bChunkPos\.pack\(", "ChunkPos.asLong("),
    # BlockEntityType(supplier, Set<Block>, @Nullable Type<?> dataFixerType)
    Transform(append_argument(r"new BlockEntityType<>", "null"), name="BlockEntityType data fixer type"),
    Transform(orientation_parameters, name="neighborChanged Orientation -> BlockPos"),
]

RULES = [TRANSFER, *NAMING, *MOVES, *CONTRACTS, *JAVA21, *API]
