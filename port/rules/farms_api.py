"""Farms' own 26.1 -> 1.21.1 moves (port/farms-errors.md) that Storage's tree-wide rules (farms_shared.py) do not
cover: content properties, fuels, the sampler, the client layer and the data providers. Applied before farms_shared.

Each fact is checked against Minecraft 1.21.1's and NeoForge 21.1.268's sources (neoforge-21.1.268-sources.jar).
"""

import re

from framework import ImportMove, Regex, Rename, Transform

MAIN = ("farms/*/src/main/java/**/*.java",)
_C = "farms/common/src/main/java/dev/silencebound/maxtech/farms/"
_N = "farms/neoforge/src/main/java/dev/silencebound/maxtech/farms/neoforge/"
_D = _N + "datagen/"
_SHIM = "dev.silencebound.maxtech.farms.shim"

# 26.1's DataComponentType.ignoreSwapAnimation(): a change of the sampler's charge alone does not replay the equip
# animation. 1.21.1 asks the item (NeoForge's IItemExtension.shouldCauseReequipAnimation, default: any other stack).
_REEQUIP = """
    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        // Port: 26.1's ignoreSwapAnimation on the charge component; any other change re-equips as vanilla's.
        if (slotChanged) {
            return true;
        }
        ItemStack before = oldStack.copy();
        ItemStack after = newStack.copy();
        before.remove(FarmsContent.SAMPLER_CHARGE.get());
        after.remove(FarmsContent.SAMPLER_CHARGE.get());
        return !ItemStack.matches(before, after);
    }

    @Override
    public UseAnim getUseAnimation("""


def _reequip(text: str, rel: str) -> str:
    marker = "\n    @Override\n    public UseAnim getUseAnimation("
    if marker not in text:
        raise SystemExit(f"farms_api.py: getUseAnimation not found in {rel}")
    return text.replace(marker, _REEQUIP, 1)


# 1.21.1's recipe provider is the DataProvider itself (no Runner); buildRecipes gets the output, and the builders are
# ShapedRecipeBuilder's. 1.21.1 names every recipe provider "Recipes"; Farms' data run has only this one.
_RECIPE_CTOR = re.compile(r"private FarmsRecipeProvider\(HolderLookup\.Provider registries, RecipeOutput output\) \{\n"
                          r"\s*super\(registries, output\);\n")
_RUNNER = re.compile(r"\n    /\*\* Runs the provider in \{@code runData\}\. \*/\n    static final class Runner .*?\n    \}\n",
                     re.S)


def _recipes(text: str, rel: str) -> str:
    out, n = _RECIPE_CTOR.subn("FarmsRecipeProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> "
                               "registries) {\n        super(output, registries);\n", text)
    out, m = _RUNNER.subn("", out)
    if n != 1 or m != 1:
        raise SystemExit(f"farms_api.py: recipe provider shape changed in {rel}")
    out = out.replace("protected void buildRecipes() {",
                      "protected void buildRecipes(RecipeOutput output, HolderLookup.Provider registries) {")
    # 26.1's provider holds the output; 1.21.1's helpers get it passed
    out = re.sub(r"private void (canister|vial|upgrade)\(", r"private void \1(RecipeOutput output, ", out)
    out = re.sub(r"(?m)^(\s+)(canister|vial|upgrade)\(", r"\1\2(output, ", out)
    out = re.sub(r"(?<![\w.])shaped\(", "ShapedRecipeBuilder.shaped(", out)
    out = re.sub(r"(?<![\w.])shapeless\(", "ShapelessRecipeBuilder.shapeless(", out)
    return out.replace("import net.minecraft.data.recipes.RecipeProvider;\n",
                       "import net.minecraft.data.recipes.RecipeProvider;\n"
                       "import net.minecraft.data.recipes.ShapedRecipeBuilder;\n"
                       "import net.minecraft.data.recipes.ShapelessRecipeBuilder;\n")


RULES = [
    # --- content: 1.21.1 takes a block's and item's id from the registry; no description prefix to choose ----------
    Regex(r"\s*\.setId\(ResourceKey\.create\(Registries\.(?:ITEM|BLOCK), id\)\)", "", files=MAIN),
    Regex(r"\.useBlockDescriptionPrefix\(\)", "", files=(_C + "registry/*.java",)),
    Regex(r"\.ignoreSwapAnimation\(\)", "", files=(_C + "registry/FarmsContent.java",)),
    # --- fuels: 26.1's per-level FuelValues; NeoForge 21.1's burn time hook has no fuel table argument --------------
    ImportMove("net.minecraft.world.level.block.entity.FuelValues", f"{_SHIM}.FuelValues", files=MAIN),
    Regex(r"\b(\w+)\.fuelValues\(\)", r"FuelValues.of(\1)", files=MAIN),
    Regex(r"\bstack\.getBurnTime\(RecipeType\.SMELTING, fuels\)", "fuels.burnTime(stack)",
          files=(_C + "hub/HubStorage.java",)),
    Regex(r"\bimport net\.minecraft\.client\.multiplayer\.ClientLevel;",
          f"import net.minecraft.client.multiplayer.ClientLevel;\nimport {_SHIM}.FuelValues;",
          files=(_N + "client/HubClientSetup.java",)),
    # --- the sampler -------------------------------------------------------------------------------------------------
    # 26.1's ItemUseAnimation is 1.21.1's UseAnim; Entity.is(TagKey) is the entity type's
    Rename("ItemUseAnimation", "UseAnim", files=MAIN),
    Regex(r"\btarget\.is\(BOSSES\)", "target.getType().is(BOSSES)", files=(_C + "sampler/SamplerItem.java",)),
    # 26.1's isWithinEntityInteractionRange(entity, buffer) is 1.21.1's canInteractWithEntity (same reach + buffer)
    Regex(r"\.isWithinEntityInteractionRange\(", ".canInteractWithEntity(", files=MAIN),
    Transform(_reequip, name="sampler: no re-equip for a charge change", files=(_C + "sampler/SamplerItem.java",)),
    # --- client: a 1.21.1 GUI layer draws on GuiGraphics; 26.1's partial use ticks ---------------------------------
    Regex(r"SamplerProgressLayer::render\)",
          "(graphics, delta) -> render(GuiGraphicsExtractor.of(graphics), delta))",
          files=(_N + "client/SamplerProgressLayer.java",)),
    Regex(r"\bplayer\.getTicksUsingItem\(([^()]*\([^()]*\))\)",
          r"(player.isUsingItem() ? player.getTicksUsingItem() + \1 : 0.0F)",
          files=(_N + "client/SamplerProgressLayer.java",)),
    # --- the gel vat and lab rolls (#129): 1.21.1's EntityType.create(Level) has no spawn reason; only a living
    # entity has a loot table, as a key rather than 26.1's Optional
    Regex(r"\.create\(level, EntitySpawnReason\.\w+\)", ".create(level)", files=(_C + "vat/GelVatBlockEntity.java",)),
    Regex(r"^import net\.minecraft\.world\.entity\.EntitySpawnReason;\n", "", scope="all", flags=re.MULTILINE,
          files=(_C + "vat/GelVatBlockEntity.java",)),
    Regex(r"\bmob\.getLootTable\(\)\.orElse\(null\)",
          "(mob instanceof net.minecraft.world.entity.LivingEntity living ? living.getLootTable() : null)",
          files=(_C + "lab/LabRolls.java",)),
    # --- danger classes (#141): 26.1's TagsUpdatedEvent has a subclass per cause; 1.21.1's one event carries the cause
    Regex(r"\n\s*NeoForge\.EVENT_BUS\.addListener\(TagsUpdatedEvent\.ClientPacketReceived\.class, [^\n]*\);", "",
          scope="all", files=(_N + "MaxtechFarmsNeoForge.java",)),
    Regex(r"\bTagsUpdatedEvent\.ServerDataLoad\.class\b", "TagsUpdatedEvent.class", files=(_N + "MaxtechFarmsNeoForge.java",)),
    # --- client-bound payloads: NeoForge 21.1's playToClient takes the handler; the client sets it at setup ----------
    Regex(r"\.playToClient\(SamplerScan\.TYPE, SamplerScan\.STREAM_CODEC\)",
          ".playToClient(SamplerScan.TYPE, SamplerScan.STREAM_CODEC, "
          "dev.silencebound.maxtech.farms.neoforge.shim.ClientPayloads::handle)",
          files=(_N + "SamplerScanSync.java",)),
    ImportMove("net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent",
               "net.neoforged.fml.event.lifecycle.FMLClientSetupEvent", files=(_N + "client/SamplerScreenState.java",)),
    Regex(r"static void registerHandler\(RegisterClientPayloadHandlersEvent event\) \{\n"
          r"        event\.register\(SamplerScan\.TYPE, \(scan, context\) -> INSTANCE\.receive\(scan\)\);",
          "static void registerHandler(FMLClientSetupEvent event) {\n"
          "        dev.silencebound.maxtech.farms.neoforge.shim.ClientPayloads.register(SamplerScan.TYPE, "
          "INSTANCE::receive);", scope="all", files=(_N + "client/SamplerScreenState.java",)),
    # --- datagen -----------------------------------------------------------------------------------------------------
    Transform(_recipes, name="FarmsRecipeProvider: 1.21.1 provider", files=(_D + "FarmsRecipeProvider.java",)),
    Regex(r"event\.createProvider\(FarmsRecipeProvider\.Runner::new\);", "event.createProvider(FarmsRecipeProvider::new);",
          files=(_D + "FarmsDataGenerators.java",)),
    # the model provider is two 1.21.1 providers (override FarmsModelProvider)
    Regex(r"event\.createProvider\(FarmsModelProvider::new\);", "FarmsModelProvider.register(event);",
          files=(_D + "FarmsDataGenerators.java",)),
    # 1.21.1's tag providers take an ExistingFileHelper; none, so 26.1's unchecked references stay unchecked
    Regex(r"super\(output, registries, MaxtechFarms\.MOD_ID\);", "super(output, registries, MaxtechFarms.MOD_ID, null);",
          files=(_D + "FarmsBlockTagsProvider.java", _D + "FarmsFluidTagsProvider.java")),
]
