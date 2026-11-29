"""Storage's other areas on 1.21.1 (port/storage-errors.md, step 2): machines, research, world gen, smart labels, the
dev showcase and the NeoForge glue.

Each fact is checked against Minecraft 1.21.1's and NeoForge 21.1.268's sources.
"""

import re

from framework import ImportMove, Regex, Transform

S = "storage/common/src/main/java/dev/silencebound/maxtech/storage/"
N = "storage/neoforge/src/main/java/dev/silencebound/maxtech/storage/neoforge/"
STORAGE = ("storage/**/*.java",)
_HOLDER = "net.minecraft.core.HolderLookup.Provider"
_MISC = "dev.silencebound.maxtech.lib.shim.misc"
_RECIPE = (S + "machine/StorageMachineRecipe.java",)
_CONTENT = (S + "machine/MachineContent.java",)


def _drop_imports(*classes: str):
    return [Regex(rf"^import {re.escape(c)};\n", "", scope="all", flags=re.MULTILINE, files=STORAGE) for c in classes]


def machine_recipe(text: str, rel: str) -> str:
    """As Lib's MachineRecipe (rules/other.py): assemble takes the registries, no grid, no recipe book placement."""
    text = text.replace(
        """    @Override
    public ItemStack assemble(Input input) {
        return outputs.getFirst().item().create();
    }
""",
        f"""    @Override
    public ItemStack assemble(Input input, {_HOLDER} registries) {{
        return getResultItem(registries);
    }}

    @Override
    public ItemStack getResultItem({_HOLDER} registries) {{
        return outputs.getFirst().item().create();
    }}

    /** A machine recipe has no grid. */
    @Override
    public boolean canCraftInDimensions(int width, int height) {{
        return false;
    }}
""")
    text = text.replace("    public String group() {", "    public String getGroup() {")
    return re.sub(r"\s*@Override\s*public PlacementInfo placementInfo\(\) \{[^}]*\}\s*"
                  r"@Override\s*public RecipeBookCategory recipeBookCategory\(\) \{[^}]*\}\n", "\n", text)


# 26.1's loot modifiers have a priority; NeoForge 21.1's do not
_LOOT = (N + "ResearchNotesLootModifier.java", N + "SkipTokenLootModifier.java")
_RELOAD = (N + "SensorReaderSetup.java", N + "LogicTemplateSetup.java")
_TRISTATE = (N + "UplinkEvents.java", N + "WorldDeviceEvents.java")

# updateShape: 26.1's (state, level, ticks, pos, direction, neighbourPos, neighbourState, random) is 1.21.1's
# (state, direction, neighbourState, level, pos, neighbourPos), with the level scheduling ticks itself
_UPDATE_SHAPE = re.compile(r"protected BlockState updateShape\(BlockState (\w+), LevelReader (\w+), "
                           r"ScheduledTickAccess (\w+), BlockPos (\w+),\s*Direction (\w+), BlockPos (\w+), "
                           r"BlockState (\w+), RandomSource (\w+)\)")


def update_shape(text: str, rel: str) -> str:
    m = _UPDATE_SHAPE.search(text)
    if m is None:
        return text
    state, level, ticks, pos, direction, npos, nstate, random = m.groups()
    text = text.replace(m.group(0), f"protected BlockState updateShape(BlockState {state}, Direction {direction}, "
                                    f"BlockState {nstate},\n            net.minecraft.world.level.LevelAccessor {level}, "
                                    f"BlockPos {pos}, BlockPos {npos})")
    text = text.replace(f"super.updateShape({state}, {level}, {ticks}, {pos}, {direction}, {npos}, {nstate}, {random})",
                        f"super.updateShape({state}, {direction}, {nstate}, {level}, {pos}, {npos})")
    text = re.sub(rf"\b{ticks}\.scheduleTick\(", f"{level}.scheduleTick(", text)
    return text.replace("import net.minecraft.world.level.ScheduledTickAccess;\n", "")


D = N + "datagen/"
# 1.21.1's tag and codec providers take an ExistingFileHelper; a disabled one, as Lib's (rules/other.py): 26.1 checks
# no references
_NO_FILE_CHECKS = ("new net.neoforged.neoforge.common.data.ExistingFileHelper(java.util.List.of(), java.util.Set.of(), "
                   "false, null, null)")

_MACHINE_RECIPES = """final class StorageMachineRecipeProvider extends RecipeProvider {
    StorageMachineRecipeProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries);
    }

    @Override
    protected void buildRecipes(RecipeOutput output, HolderLookup.Provider registries) {
        MachineRecipes.build(registries.lookupOrThrow(net.minecraft.core.registries.Registries.ITEM), output);
    }
}
"""

RULES = [
    # --- datagen (models are left out until the rendering step) ---------------------------------------------------
    # 1.21.1's recipe provider is the DataProvider itself and gets the registries in buildRecipes
    Regex(r"final class StorageMachineRecipeProvider extends RecipeProvider \{.*\n\}\n", _MACHINE_RECIPES, flags=re.S,
          scope="all", files=(D + "StorageMachineRecipeProvider.java",)),
    # ... under a name of its own: 1.21.1's RecipeProvider.getName() is a final "Recipes", and a data run refuses two
    # providers of one name (the declared content's recipes are the other)
    Regex(r"StorageMachineRecipeProvider\.Runner::new",
          "(output, registries) -> new dev.silencebound.maxtech.storage.shim.data.NamedProvider("
          "\"Storage machine recipes\", new StorageMachineRecipeProvider(output, registries))",
          files=(D + "StorageDataGenerators.java",)),
    *_drop_imports("net.minecraft.tags.VillagerTradeTags", "net.minecraft.world.item.trading.TradeCost",
                   "net.minecraft.world.item.trading.VillagerTrade"),
    # 26.1's KeyTagProvider is 1.21.1's TagsProvider
    ImportMove("net.minecraft.data.tags.KeyTagProvider", "net.minecraft.data.tags.TagsProvider", files=STORAGE),
    Regex(r"\bextends KeyTagProvider<", "extends TagsProvider<", files=STORAGE),
    Regex(r"(super\(output, Registries\.\w+, registries, MaxtechStorage\.MOD_ID)\);", rf"\1, {_NO_FILE_CHECKS});",
          files=(D + "StorageWorldgenTags.java", D + "ResearchSourceDatagen.java")),
    # JsonCodecProvider(output, target, directory, packType, codec, registries, modId, files)
    Regex(r"super\(output, PackOutput\.Target\.DATA_PACK, ([\w.]+), ([\w.]+),\s*registries,\s*MaxtechStorage\.MOD_ID\);",
          rf"super(output, PackOutput.Target.DATA_PACK, \1, net.minecraft.server.packs.PackType.SERVER_DATA, \2, "
          rf"registries,\n                MaxtechStorage.MOD_ID, {_NO_FILE_CHECKS});",
          files=(D + "SensorReaderDatagen.java", D + "LogicTemplateDatagen.java")),
    # item predicates take the item or tag alone
    Regex(r"ItemPredicate\.Builder\.item\(\)\.of\(items, ", "ItemPredicate.Builder.item().of(", files=STORAGE),
    # 26.1's villager trade registry has no 1.21.1 form; the research notes trade is left out (owner decision,
    # port/storage-errors.md), the loot modifier stays
    Regex(r"\n    /\*\* The librarian's trade.*?\n    static RegistrySetBuilder add", "\n    static RegistrySetBuilder add",
          flags=re.S, scope="all", files=(D + "ResearchSourceDatagen.java",)),
    Regex(r"return builder\.add\(Registries\.VILLAGER_TRADE, ResearchSourceDatagen::trades\);.*?\n    /\*\* \{@code data/maxtech_storage/loot_modifiers",
          "return builder;\n    }\n\n    /** {@code data/maxtech_storage/loot_modifiers", flags=re.S, scope="all",
          files=(D + "ResearchSourceDatagen.java",)),
    Regex(r"\s*event\.createProvider\(ResearchSourceDatagen\.TradeTags::new\);", "",
          files=(D + "StorageDataGenerators.java",)),
    # --- machine recipes -----------------------------------------------------------------------------------------
    Transform(machine_recipe, "StorageMachineRecipe", files=_RECIPE),
    *_drop_imports("net.minecraft.world.item.crafting.PlacementInfo",
                   "net.minecraft.world.item.crafting.RecipeBookCategory"),
    # 1.21.1 has no recipe book category registry; Storage's machine recipes report none (as Lib's)
    Regex(r"\s*/\*\*[^/]*\*/\s*public static final RegistryEntry<RecipeBookCategory, RecipeBookCategory> BOOK_CATEGORY"
          r"[^;]*;\n", "\n", scope="all", files=_CONTENT),
    # RecipeSerializer is an interface on 1.21.1 (Lib's RecipeSerializers.of)
    Regex(r"new RecipeSerializer<>\(", f"{_MISC}.RecipeSerializers.of(", files=_CONTENT),
    # datagen: ingredients from tag keys, recipe ids
    Regex(r"Ingredient\.of\(items\.getOrThrow\((\w+)\)\)", r"Ingredient.of(\1)",
          files=(S + "machine/StorageMachineRecipeBuilder.java",)),
    Regex(r"output\.accept\(ResourceKey\.create\(Registries\.RECIPE, id\), build\(\), null\)",
          "output.accept(id, build(), null)", files=(S + "machine/StorageMachineRecipeBuilder.java",)),
    # MachineExport: an ingredient's first item and the tag of a one-tag ingredient (1.21.1's Ingredient.TagValue)
    # (an empty tag's getItems() is one barrier named "Empty Tag: ..." on 1.21.1; 26.1's items() is empty)
    Regex(r"input\.ingredient\(\)\.items\(\)\.findFirst\(\)",
          "(input.ingredient().hasNoItems() ? Optional.<net.minecraft.world.item.ItemStack>empty()\n"
          "                : java.util.Arrays.stream(input.ingredient().getItems()).findFirst())"
          ".map(net.minecraft.world.item.ItemStack::getItemHolder)", files=(S + "machine/MachineExport.java",)),
    Regex(r"input\.ingredient\(\)\.display\(\) instanceof SlotDisplay\.TagSlotDisplay\(TagKey<Item> key\)",
          "input.ingredient().getValues().length == 1\n"
          "                && input.ingredient().getValues()[0] instanceof net.minecraft.world.item.crafting.Ingredient.TagValue(TagKey<Item> key)",
          files=(S + "machine/MachineExport.java",)),
    *_drop_imports("net.minecraft.world.item.crafting.display.SlotDisplay"),
    # --- blocks and the world --------------------------------------------------------------------------------------
    Transform(update_shape, "updateShape(LevelReader, ScheduledTickAccess, ...) -> 1.21.1's", files=STORAGE),
    Regex(r"\.noCollision\(\)", ".noCollission()", files=STORAGE),
    # AmethystClusterBlock(height, inset, ...) on 1.21.1; 26.1's second argument is the width (vanilla: 3 vs 10)
    Regex(r"new AmethystClusterBlock\((\w+), (\w+), ", r"new AmethystClusterBlock(\1, (16.0F - \2) / 2.0F, ", files=STORAGE),
    # RegistryAccess.registry(key) is 26.1's lookup(key) where a Registry is wanted
    Regex(r"(Registry<[\w<>?, ]+>\s+\w+\s*=\s*[\w.()]*?)\.lookup\(", r"\1.registry(", files=STORAGE),
    # --- the dev showcase ------------------------------------------------------------------------------------------
    # StructureTemplate.fillFromWorld ignores one block on 1.21.1, a list on 26.1: the scene's own filler is kept
    Regex(r"false, List\.of\(Blocks\.STRUCTURE_VOID\)\)", "false, Blocks.STRUCTURE_VOID)",
          files=(S + "dev/ShowcaseScenes.java",)),
    Regex(r"false, List\.of\(Blocks\.AIR, Blocks\.STRUCTURE_VOID\)\)", "false, Blocks.AIR)",
          files=(S + "dev/GuideScenes.java",)),
    # ServerPlayer.teleportTo(level, x, y, z, relative, yaw, pitch); 26.1 adds a camera flag
    Regex(r"(player\.teleportTo\(source\.getLevel\(\), [^;]*?pose\.pitch\(\)), true\)", r"\1)",
          files=(S + "dev/ShowcaseCommand.java",)),
    # --- NeoForge glue -----------------------------------------------------------------------------------------------
    Regex(r"(\w+LootModifier\(LootItemCondition\[\] conditions), int priority\) \{\s*super\(conditions, priority\);",
          r"\1) {\n        super(conditions);", files=_LOOT),
    Regex(r"new LootItemCondition\[0\], DEFAULT_PRIORITY\)", "new LootItemCondition[0])", files=_LOOT),
    ImportMove("net.minecraft.util.TriState", "net.neoforged.neoforge.common.util.TriState", files=_TRISTATE),
    ImportMove("net.neoforged.neoforge.event.AddServerReloadListenersEvent",
               "net.neoforged.neoforge.event.AddReloadListenerEvent", files=_RELOAD),
    Regex(r"\bAddServerReloadListenersEvent\b", "AddReloadListenerEvent", files=_RELOAD),
    Regex(r"event\.addListener\(\w+\.ID, ", "event.addListener(", files=_RELOAD),
    # 1.21.1's tag event has no subclasses; the update cause tells a datapack load from a client sync
    Regex(r"static void tagsUpdated\(TagsUpdatedEvent\.ServerDataLoad event\) \{",
          "static void tagsUpdated(TagsUpdatedEvent event) {\n"
          "        if (event.getUpdateCause() != TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {\n"
          "            return;\n"
          "        }", files=_RELOAD),
    # CellContent's starter recipes: the shaped builder takes the result stack
    Regex(r"ShapedRecipeBuilder\.shaped\(RecipeCategory\.MISC, result\)", "ShapedRecipeBuilder.shaped(RecipeCategory.MISC, result.create())",
          files=(S + "cell/CellContent.java",)),
    # 1.21.1's StackedContents is 26.1's StackedItemContents
    ImportMove("net.minecraft.world.entity.player.StackedItemContents", "net.minecraft.world.entity.player.StackedContents",
               files=STORAGE),
    Regex(r"\bStackedItemContents\b", "StackedContents", files=STORAGE),
    # NeoForge 21.1's TicketSet(nonTicking, ticking); Storage's anchors ask for the non-ticking kind on both
    Regex(r"entry\.getValue\(\)\.normal\(\)", "entry.getValue().nonTicking()", files=(N + "AnchorTickets.java",)),
]


def _access_transformer(text: str, rel: str) -> str:
    if "[[accessTransformers]]" in text:
        return text
    return text.rstrip("\n") + '\n\n[[accessTransformers]]\nfile = "META-INF/accesstransformer.cfg"\n'


# Storage's access transformer (shim/storage/neoforge/.../META-INF/accesstransformer.cfg, for shim/FurnaceData)
RULES += [
    Transform(_access_transformer, "mods.toml access transformer",
              files=("storage/neoforge/src/main/resources/META-INF/neoforge.mods.toml",)),
]

# --- the full-block display (#120) and the template editor's tag list (#133) ----------------------------------------
_DISPLAY = S + "display/"
_TRANSMUTE = """.recipe((recipes, item) -> TransmuteRecipeBuilder
                    .transmute(RecipeCategory.REDSTONE, recipes.ingredient(PANEL_TAG),
                            recipes.ingredient(CellContent.casingTag(CellCasing.SMALL)), item)
                    .unlockedBy("has_display_panel", recipes.has(PANEL_TAG)).save(recipes.output()))"""
_COMPONENT_COPY = """.recipe((recipes, item) -> ComponentCopyingRecipe.save(recipes.output(),
                    ResourceKey.create(Registries.RECIPE, MaxtechStorage.id("full_display")), RecipeCategory.REDSTONE,
                    new ItemStackTemplate(item), recipes.ingredient(PANEL_TAG),
                    recipes.ingredient(CellContent.casingTag(CellCasing.SMALL))))"""
_REMAINDER_26 = """        @Override
        public @Nullable ItemStackTemplate getCraftingRemainder(ItemInstance instance) {
            return new ItemStackTemplate(CellContent.SMALL_CELL_CASING.get());
        }"""
_REMAINDER_21 = """        @Override
        public boolean hasCraftingRemainingItem(net.minecraft.world.item.ItemStack stack) {
            return true;
        }

        @Override
        public net.minecraft.world.item.ItemStack getCraftingRemainingItem(net.minecraft.world.item.ItemStack stack) {
            return new net.minecraft.world.item.ItemStack(CellContent.SMALL_CELL_CASING.get());
        }"""


def _exact(old: str, new: str, rel: str):
    def run(text: str, path: str) -> str:
        if text.count(old) != 1:
            raise SystemExit(f"storage_other.py: {rel} changed on main; re-check the 1.21.1 edit at:\n{old}")
        return text.replace(old, new)

    return Transform(run, name=f"exact edit in {rel.rsplit('/', 1)[-1]}", files=(rel,))


RULES += [
    # 1.21.1 has no transmute recipes: Storage's component copying recipe with a material (its override) does the same
    _exact(_TRANSMUTE, _COMPONENT_COPY, _DISPLAY + "DisplayContent.java"),
    Regex(r"^import net\.minecraft\.data\.recipes\.TransmuteRecipeBuilder;\n", "", scope="all", flags=re.MULTILINE,
          files=(_DISPLAY + "DisplayContent.java",)),
    # 26.1's Item.getCraftingRemainder(ItemInstance) is NeoForge 21.1's stack-aware remainder pair
    _exact(_REMAINDER_26, _REMAINDER_21, _DISPLAY + "DisplayItems.java"),
    Regex(r"^import net\.minecraft\.world\.item\.ItemInstance;\n", "", scope="all", flags=re.MULTILINE,
          files=(_DISPLAY + "DisplayItems.java",)),
    # 26.1's Registry.getTags() is named sets; 1.21.1's getTagNames() gives the keys
    Regex(r"BuiltInRegistries\.ITEM\.getTags\(\)\.forEach\(tag -> made\.add\(\"#\" \+ tag\.key\(\)\.location\(\)\)\)",
          'BuiltInRegistries.ITEM.getTagNames().forEach(tag -> made.add("#" + tag.location()))',
          scope="all", files=(_DISPLAY + "client/DisplayTemplateScreen.java",)),
]
