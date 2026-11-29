"""Storage's GameTests on 1.21.1 (port/storage-errors.md, step 2): the 26.1 game and NeoForge apis the tests use, in
their 1.21.1 shape. Lib's GameTest rules reach Storage's tests through storage_shared.py; these are the rest.

Each fact is checked against Minecraft 1.21.1's and NeoForge 21.1.268's sources.
"""

import re

from framework import ImportMove, Regex, Transform

GT = ("storage/neoforge/src/gametest/java/**/*.java",)
G = "storage/neoforge/src/gametest/java/dev/silencebound/maxtech/storage/neoforge/gametest/"
_SAVING = "dev.silencebound.maxtech.lib.shim.saving"
_MISC = "dev.silencebound.maxtech.lib.shim.misc"
_REGISTRIES = "net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().registryAccess()"


def _drop_import(cls: str) -> Regex:
    return Regex(rf"^import {re.escape(cls)};\n", "", scope="all", flags=re.MULTILINE, files=GT)


def load_custom_only(text: str, rel: str) -> str:
    """BlockEntity.loadCustomOnly/loadWithComponents(ValueInput) (26.1) are (CompoundTag, Provider)."""
    rx = re.compile(r"\.(loadCustomOnly|loadWithComponents)\(\s*(?:[\w.]+\.)?TagValueInput\s*\.create\(\s*"
                    r"(?:[\w.]+\.)?ProblemReporter\.DISCARDING,")
    while True:
        m = rx.search(text)
        if m is None:
            return text
        i, depth, args, at = m.end(), 2, [], m.end()
        while depth:
            c = text[i]
            if c in "([{":
                depth += 1
            elif c in ")]}":
                depth -= 1
            elif c == "," and depth == 2:
                args.append(text[at:i].strip())
                at = i + 1
            i += 1
        args.append(text[at:i - 2].strip())
        if len(args) != 2:
            raise SystemExit(f"storage_gametest.py: {m.group(1)} with {len(args)} arguments in {rel}")
        text = f"{text[:m.start()]}.{m.group(1)}({args[1]}, {args[0]}){text[i:]}"


def drop_method(name: str):
    """Removes the method `name` (its Javadoc too) from a class."""
    rx = re.compile(r"\n(?:    /\*\*(?:(?!\*/).)*\*/\n)?    (?:private |public |protected )?static [\w<>?, ]+ " + name
                    + r"\([^)]*\) \{\n.*?\n    \}\n", re.S)

    def fn(text: str, rel: str) -> str:
        return rx.sub("\n", text, count=1)

    return fn


_ANCHOR_TICKETS = """    private static boolean blockTicket(ServerLevel level, long chunk) {
        net.minecraft.world.level.storage.DimensionDataStorage storage = level.getDataStorage();
        net.minecraft.world.level.ForcedChunksSavedData data = storage.get(net.minecraft.world.level.ForcedChunksSavedData.factory(),
                        net.minecraft.world.level.ForcedChunksSavedData.FILE_ID);
        if (data == null) {
            return false;
        }
        var tracker = data.getBlockForcedChunks();
        for (it.unimi.dsi.fastutil.longs.LongSet chunks : tracker.getChunks().values()) {
            if (chunks.contains(chunk)) {
                return true;
            }
        }
        for (it.unimi.dsi.fastutil.longs.LongSet chunks : tracker.getTickingChunks().values()) {
            if (chunks.contains(chunk)) {
                return true;
            }
        }
        return false;
    }
"""

_TRADE = """    private static void trade(GameTestHelper helper) {
        java.util.List<net.minecraft.world.entity.npc.VillagerTrades.ItemListing> trades = java.util.List.of(
                net.minecraft.world.entity.npc.VillagerTrades.TRADES
                        .get(net.minecraft.world.entity.npc.VillagerProfession.LIBRARIAN)
                        .get(dev.silencebound.maxtech.storage.neoforge.shim.ResearchTrades.LEVEL));
        helper.assertTrue(trades.contains(dev.silencebound.maxtech.storage.neoforge.shim.ResearchTrades.NOTES),
                "notes trade in the librarian's level-3 set");
        helper.assertTrue(trades.size() > 1, "vanilla's level-3 trades kept");
        net.minecraft.world.entity.npc.Villager villager = helper.spawn(EntityType.VILLAGER, MACHINE);
        try {
            MerchantOffer offer = dev.silencebound.maxtech.storage.neoforge.shim.ResearchTrades.NOTES.getOffer(villager,
                    villager.getRandom());
            if (offer == null) {
                throw new net.minecraft.gametest.framework.GameTestAssertException("the notes trade made no offer");
            }
            helper.assertTrue(offer.getResult().is(SourceContent.RESEARCH_NOTES.get()), "sells notes");
            helper.assertTrue(offer.getCostA().is(Items.EMERALD), "for emeralds");
            helper.assertValueEqual(offer.getCostA().getCount(), 5, "5 emeralds");
            helper.assertTrue(offer.getCostB().isEmpty(), "no second cost");
            helper.assertValueEqual(offer.getResult().getCount(), 1, "one note");
            helper.assertValueEqual(offer.getMaxUses(), 4, "4 uses");
            helper.assertValueEqual(offer.getXp(), 10, "10 XP");
            helper.assertValueEqual(offer.getPriceMultiplier(), 0.05F, "the reputation discount");
        } finally {
            villager.discard();
        }
        helper.succeed();
    }
"""

RULES = [
    # GuideME 21.1 has no website export (README, "Differences from 26.1"): the web test goes
    Transform(drop_method("web"), name="GuideMeGameTests: no web test", files=(G + "GuideMeGameTests.java",)),
    Transform(drop_method("webTags"), name="GuideMeGameTests: no web tags", files=(G + "GuideMeGameTests.java",)),
    Regex(r'"guide_guideme_tags", "guide_guideme_web"', '"guide_guideme_tags"', scope="all",
          files=(G + "GuideMeGameTests.java",)),
    Regex(r"\s*FUNCTIONS\.register\(NAMES\[1\], \(\) -> GuideMeGameTests::web\);", "",
          files=(G + "GuideMeGameTests.java",)),
    _drop_import("dev.silencebound.maxtech.lib.neoforge.guide.GuideWebExport"),
    # NeoForge 21.1 keeps forced chunks in ForcedChunksSavedData, by owner kind
    Regex(r"    private static boolean blockTicket\(ServerLevel level, long chunk\) \{\n.*?\n    \}\n", _ANCHOR_TICKETS,
          flags=re.S, scope="all", files=(G + "ControllerAnchorGameTests.java",)),
    _drop_import("net.minecraft.world.level.TicketStorage"),
    # The research notes trade is code on 1.21.1 (shim ResearchTrades, owner 2026-11-29): the test checks its listing in
    # the librarian's level-3 trades, its offer and main's numbers (ResearchSourceDatagen)
    Regex(r"    private static void trade\(GameTestHelper helper\) \{\n.*?\n    \}\n", _TRADE, flags=re.S, scope="all",
          files=(G + "ResearchSourceGameTests.java",)),
    *[_drop_import(c) for c in ("net.minecraft.world.entity.npc.villager.Villager",
                                "net.minecraft.world.item.trading.TradeSets",
                                "net.minecraft.world.item.trading.VillagerTrade")],
    # 1.21.1's netherite sword recipe takes the ingot itself, and vanilla has no netherite_tool_materials tag yet: the
    # smithing pattern tests name NeoForge's c:ingots/netherite instead, which holds the ingot (PatternTableGameTests)
    Regex(r'ResourceLocation\.withDefaultNamespace\("netherite_tool_materials"\)',
          'ResourceLocation.fromNamespaceAndPath("c", "ingots/netherite")', scope="all",
          files=(G + "PatternTableGameTests.java",)),
    # the guide scenes are 1.21.1 structures (README, "Differences from 26.1"): write mode writes the port's copy
    Regex(r'GUIDE_FOLDER = "storage/common/src/main/resources/',
          'GUIDE_FOLDER = "port/shim/storage/common/src/main/resources/', scope="all",
          files=(G + "GuideSceneGameTests.java",)),
    Transform(load_custom_only, name="loadCustomOnly(TagValueInput) -> (tag, registries)", files=GT),
    # tooltips: 1.21.1's appendHoverText takes the list itself
    Regex(r"TooltipDisplay\.DEFAULT,\s*(\w+)::add,", r"\1,", files=GT),
    _drop_import("net.minecraft.world.item.component.TooltipDisplay"),
    # cooldowns are per item on 1.21.1
    Regex(r"removeCooldown\(\s*\w+\.getCooldowns\(\)\.getCooldownGroup\((\w+)\)\)", r"removeCooldown(\1.getItem())",
          files=GT),
    # RecipeManager: 26.1's recipeMap() is the manager itself on 1.21.1
    Regex(r"\.getRecipeManager\(\)\.recipeMap\(\)\s*\.byType\(", ".getRecipeManager().getAllRecipesFor(", files=GT),
    Regex(r"\.getRecipeManager\(\)\.recipeMap\(\)\.values\(\)", ".getRecipeManager().getRecipes()", files=GT),
    # Recipe.assemble takes the registries (the server's, as the tests run on it)
    Regex(r"\.assemble\(((?:[^()]|\((?:[^()]|\([^()]*\))*\))+)\)", rf".assemble(\1, {_REGISTRIES})", files=GT),
    # 1.21.1's assertion exception takes a String
    Regex(r"\bassertionException\(\s*net\.minecraft\.network\.chat\.Component\s*\.literal\(", "assertionException((",
          files=GT),
    # entities: ItemEntity.hurt(source, amount) is 26.1's hurtServer(level, source, amount)
    Regex(r"\.hurtServer\(helper\.getLevel\(\), ", ".hurt(", files=GT),
    # registries: RegistryAccess.registryOrThrow gives the Registry, getHolderOrThrow its holders
    Regex(r"(Registry<[\w<>?, ]+>\s+\w+\s*=\s*[\w.()]*?)\.lookupOrThrow\(", r"\1.registryOrThrow(", files=GT),
    Regex(r"(PlacedFeature \w+ = helper\.getLevel\(\)\.registryAccess\(\))\.lookupOrThrow\((Registries\.PLACED_FEATURE\))",
          r"\1.registryOrThrow(\2", files=GT),
    Regex(r"\btypes\.getOrThrow\((BuiltinDimensionTypes\.\w+)\)\.is\(", r"types.getHolderOrThrow(\1).is(", files=GT),
    # property values are a Collection on 1.21.1 (declared order)
    Regex(r"(\w+(?:\.\w+)*)\.getPossibleValues\(\)\.indexOf\(", r"java.util.List.copyOf(\1.getPossibleValues()).indexOf(",
          files=GT),
    # 1.21.1's pack.mcmeta has one pack_format
    Regex(r'\\"min_format\\": "\s*\+ SharedConstants\.DATA_PACK_FORMAT_MAJOR \+ ", \\"max_format\\": "\s*'
          r'\+ SharedConstants\.DATA_PACK_FORMAT_MAJOR \+ "',
          r'\\"pack_format\\": " + SharedConstants.DATA_PACK_FORMAT + "', scope="all", files=GT),
    # CompoundTag.getCompound returns the tag (empty when missing) on 1.21.1
    Regex(r"\.getCompound\((\"\w+\")\)\.orElseThrow\(\)", r".getCompound(\1)", scope="all", files=GT),
    Regex(r"(\S+)\.getCompound\(\"nbt\"\)\.ifPresent\(nbt -> ",
          r'java.util.Optional.of(\1).filter(portTag -> portTag.contains("nbt")).map(portTag -> '
          r'portTag.getCompound("nbt")).ifPresent(nbt -> ', scope="all", files=(G + "GuideSceneGameTests.java",)),
    # TypedEntityData (Lib's shim): the tag without the id
    Regex(r"java\.util\.Objects\.requireNonNull\((\w+)\)\.copyTagWithoutId\(\)",
          rf"{_MISC}.TypedEntityData.copyTagWithoutId(java.util.Objects.requireNonNull(\1))", files=GT),
    # useItemOn results (1.21.1's ItemInteractionResult)
    Regex(r"InteractionResult (\w+) = (state|helper\.getLevel\(\)\.getBlockState\(\w+\))\.useItemOn\(",
          r"net.minecraft.world.ItemInteractionResult \1 = \2.useItemOn(", files=GT),
    Regex(r"private static InteractionResult use\(GameTestHelper helper, ServerPlayer player\)",
          "private static net.minecraft.world.ItemInteractionResult use(GameTestHelper helper, ServerPlayer player)",
          files=(G + "DisplayTerminalGameTests.java",)),
    Regex(r"instanceof InteractionResult\.TryEmptyHandInteraction",
          "== net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION", files=GT),
    # Item.use returns a holder on 1.21.1; the tests compare its result
    Regex(r"(\.use\((?:helper\.getLevel\(\)|level), \w+, InteractionHand\.\w+\))(\s*,\s*InteractionResult\.)", r"\1.getResult()\2",
          files=GT),
    # 26.1's PASS from useItemOn is 1.21.1's SKIP_DEFAULT_BLOCK_INTERACTION (storage_api.py)
    Regex(r"helper\.assertValueEqual\(passed, InteractionResult\.PASS,",
          "helper.assertValueEqual(passed, net.minecraft.world.ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION,",
          files=(G + "SmartLabelGameTests.java",)),
    # Item.use returns a holder on 1.21.1
    Regex(r"(\.use\(level, player, InteractionHand\.MAIN_HAND\))\.consumesAction\(\)", r"\1.getResult().consumesAction()",
          files=GT),
    # ContainerSynchronizer: 1.21.1 sends a NonNullList and has no remote slots
    Regex(r"sendInitialData\(AbstractContainerMenu container, List<ItemStack> slotItems,",
          "sendInitialData(AbstractContainerMenu container, net.minecraft.core.NonNullList<ItemStack> slotItems,",
          files=GT),
    Regex(r"\s*@Override\s*public RemoteSlot createSlot\(\) \{\s*return RemoteSlot\.PLACEHOLDER;\s*\}", "", scope="all",
          files=GT),
    _drop_import("net.minecraft.world.inventory.RemoteSlot"),
    # NeoForge 21.1's TriState and block break event
    ImportMove("net.minecraft.util.TriState", "net.neoforged.neoforge.common.util.TriState", files=GT),
    ImportMove("net.neoforged.neoforge.event.level.block.BreakBlockEvent",
               "net.neoforged.neoforge.event.level.BlockEvent", files=GT),
    Regex(r"\bBreakBlockEvent\b", "BlockEvent.BreakEvent", files=GT),
    # the deep-material and config tests' tag checks
    Regex(r"BuiltInRegistries\.BLOCK\.get\((\w+\.\w+)\)", r"BuiltInRegistries.BLOCK.getTag(\1)", files=GT),
    # RecipeHolder ids are ResourceLocations
    Regex(r"new RecipeHolder<>\(\s*ResourceKey\.create\(Registries\.RECIPE, ([^;]*?\))\), ", r"new RecipeHolder<>(\1, ",
          scope="all", files=GT),
    # MachineExportGameTests: the first item and the one tag of an ingredient, an empty bound item tag
    Regex(r"input\.ingredient\(\)\.items\(\)\.findFirst\(\)\.orElseThrow\(\)\.value\(\)",
          "input.ingredient().getItems()[0].getItem()", files=GT),
    Regex(r"input\.ingredient\(\)\.display\(\) instanceof SlotDisplay\.TagSlotDisplay\(TagKey<Item> key\)",
          "input.ingredient().getValues().length == 1 && input.ingredient().getValues()[0] instanceof "
          "net.minecraft.world.item.crafting.Ingredient.TagValue(TagKey<Item> key)", files=GT),
    _drop_import("net.minecraft.world.item.crafting.display.SlotDisplay"),
    Regex(r"\(Iterable<HolderSet\.Named<Item>>\) BuiltInRegistries\.ITEM\.getTags\(\)\s*\.map\(named -> named\)::iterator",
          "(Iterable<HolderSet.Named<Item>>) BuiltInRegistries.ITEM.getTags().map(pair -> pair.getSecond())::iterator",
          files=GT),
    Regex(r"Ingredient\.of\(emptyTag\)", "Ingredient.of(emptyTag.key())", files=GT),
    # the snapshot of a device's settings as a holder
    Regex(r"WorldSettings\.read\(held\.components\(\)\)", "WorldSettings.read(() -> held.components())", files=GT),
    Regex(r"PortItems\.cards\(port\.collectComponents\(\)\)", "PortItems.cards(() -> port.collectComponents())",
          files=GT),
    Regex(r"\.snapTo\(", ".moveTo(", files=GT),
    Regex(r"helper\.getBlockEntity\(NetworkGameTests\.at\(4\), type\)",
          "dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(4), type)",
          files=(G + "ProviderGameTests.java",)),
    Regex(r"CellStorage\.TYPE\.codecFactory\(\)\.create\(helper\.getLevel\(\)\)", "CellStorage.TYPE.codec()", files=GT),
    # recipe ids and item use
    Regex(r"\.getRecipeManager\(\)\.byKey\(key\)", ".getRecipeManager().byKey(key.location())",
          files=(G + "GuideGameTests.java",)),
    Regex(r"(InteractionResult \w+ = \w+\.use\(helper\.getLevel\(\), player, InteractionHand\.MAIN_HAND\));",
          r"\1.getResult();", files=GT),
    # parts: the player-aware pick block takes a hit; onDestroyedByPlayer has no tool
    Regex(r"state\.getCloneItemStack\((\w+), helper\.getLevel\(\), false, player\)",
          r"state.getCloneItemStack(new net.minecraft.world.phys.BlockHitResult(\1.getCenter(), "
          r"net.minecraft.core.Direction.UP, \1, false), helper.getLevel(), \1, player)", files=GT),
    Regex(r"state\.onDestroyedByPlayer\(helper\.getLevel\(\), (\w+), player, ItemStack\.EMPTY, ",
          r"state.onDestroyedByPlayer(helper.getLevel(), \1, player, ", files=GT),
    # chunk-level set: 1.21.1's LevelChunk.setBlockState takes isMoving; onPlace runs there
    Regex(r"helper\.getLevel\(\)\.getChunkAt\(abs\)\.setBlockState\(abs, state,\s*Block\.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS\);",
          f"{_SAVING}.PortSaving.withoutSideEffects(() -> helper.getLevel().getChunkAt(abs).setBlockState(abs, state, false));",
          files=(G + "ServiceDeviceGameTests.java",)),
    # mock players: 1.21.1 asks isSpectator/isCreative where 26.1 asks gameMode(); Player takes a spawn position
    Regex(r"public GameType gameMode\(\) \{\s*return GameType\.SPECTATOR;\s*\}",
          "public boolean isSpectator() {\n                return true;\n            }", files=GT),
    Regex(r"new Player\(helper\.getLevel\(\), (new GameProfile\([^;]*?\))\) \{\s*@Override\s*"
          r"public GameType gameMode\(\) \{\s*return GameType\.SURVIVAL;\s*\}\s*@Override\s*"
          r"public boolean isClientAuthoritative\(\) \{\s*return false;\s*\}",
          "new Player(helper.getLevel(), net.minecraft.core.BlockPos.ZERO, 0.0F, \\1) {\n"
          "            @Override\n            public boolean isSpectator() {\n                return false;\n            }\n\n"
          "            @Override\n            public boolean isCreative() {\n                return false;\n            }",
          scope="all", files=(G + "ResearchSourceGameTests.java",)),
    # the goggles are Equipable on 1.21.1 (storage_tools.py)
    Regex(r"Equippable equippable = goggles\.get\(DataComponents\.EQUIPPABLE\);\s*"
          r"helper\.assertTrue\(equippable != null && equippable\.slot\(\) == EquipmentSlot\.HEAD,",
          "helper.assertTrue(goggles.getItem() instanceof net.minecraft.world.item.Equipable equipable\n"
          "                            && equipable.getEquipmentSlot() == EquipmentSlot.HEAD,", files=GT),
    _drop_import("net.minecraft.world.item.equipment.Equippable"),
    # the worn tool: NeoForge 21.1's stack-aware remainder hooks
    Regex(r"\.setNoCombineRepair\(\)", ".setNoRepair()", files=GT),
    Regex(r"public @Nullable ItemStackTemplate getCraftingRemainder\(ItemInstance instance\) \{"
          r"((?:(?!\n        \}).)*)\n        \}",
          lambda m: ("public boolean hasCraftingRemainingItem(ItemStack instance) {\n            return true;\n        }\n\n"
                     "        @Override\n        public ItemStack getCraftingRemainingItem(ItemStack instance) {"
                     + m.group(1).replace("return null;", "return ItemStack.EMPTY;")
                     .replace("? null : ItemStackTemplate.fromNonEmptyStack(worn)", "? ItemStack.EMPTY : worn")
                     + "\n        }"), flags=re.S, files=GT),
    _drop_import("net.minecraft.world.item.ItemInstance"),
    # GameTestHelper on 1.21.1 has no despawnItem; the item entities at the block go
    Regex(r"helper\.despawnItem\((\w+), 1\.0\);",
          r"helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, "
          r"new net.minecraft.world.phys.AABB(helper.absolutePos(\1)).inflate(1.0)).forEach("
          r"net.minecraft.world.entity.Entity::discard);", files=GT),
]

# the furnace reader has no burn_total on 1.21.1 (storage_datagen.py)
RULES += [
    Regex(r'assertValue\(helper, sensor, "data\.burn_total", 1_600\);',
          'helper.assertFalse(sensor.found("data.burn_total"), "burn total read");', scope="all",
          files=(G + "SensorReaderGameTests.java",)),
]

# The batch teardown clears its tests' areas with 26.1's UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS, which also keeps vanilla
# containers from dropping their contents. Lib's withoutSideEffects (storage_api.py) only reaches Storage's own blocks,
# so a test's barrels and chests spilled thousands of item entities next to later tests (a collector's drift margin);
# their contents are cleared first, as main's showcase clears its stations.
RULES += [
    Regex(r"(\n\s*)(dev\.silencebound\.maxtech\.lib\.shim\.saving\.PortSaving\.withoutSideEffects\(\(\) -> "
          r"level\.setBlock\(portPos, Blocks\.AIR\.defaultBlockState\(\))",
          r"\1net.minecraft.world.Clearable.tryClear(level.getBlockEntity(portPos));\1\2",
          files=(G + "StorageTestEnvironment.java",)),
]
