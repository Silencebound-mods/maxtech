package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Bioplastic and lab glass (FM4 item 4): one bioplastic sheet and four plain glass craft four lab glass, nothing else
 * does; lab glass drops nothing without silk touch and itself with it, as glass does; the {@code c:} tags are set.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class LabGlassGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private static final Map<String, Consumer<GameTestHelper>> TESTS = new LinkedHashMap<>();
    static {
        TESTS.put("lab_glass_recipe", LabGlassGameTests::recipe);
        TESTS.put("lab_glass_drops", LabGlassGameTests::drops);
        TESTS.put("lab_glass_tags", LabGlassGameTests::tags);
    }

    private LabGlassGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Consumer<GameTestHelper>> test : TESTS.entrySet()) {
            event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), test::getValue);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("lab_glass"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 100, 0, true)));
        }
    }

    /** A sheet and four glass make four lab glass; no sheet, three glass or tinted glass do not. */
    private static void recipe(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ItemStack sheet = new ItemStack(BioForgeContent.BIOPLASTIC.get());
        CraftingInput full = CraftingInput.of(3, 2, List.of(new ItemStack(Items.GLASS), new ItemStack(Items.GLASS),
                sheet, new ItemStack(Items.GLASS), ItemStack.EMPTY, new ItemStack(Items.GLASS)));
        var found = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, full, level);
        helper.assertTrue(found.isPresent(), "no recipe for a sheet and four glass");
        ItemStack made = found.get().value().assemble(full, level.registryAccess());
        helper.assertTrue(made.is(BioForgeContent.LAB_GLASS_ITEM.get()) && made.getCount() == 4, "made " + made);
        helper.assertTrue(level.getRecipeManager()
                .getRecipeFor(RecipeType.CRAFTING,
                        CraftingInput.of(2, 2,
                                List.of(new ItemStack(Items.GLASS), new ItemStack(Items.GLASS),
                                        new ItemStack(Items.GLASS), new ItemStack(Items.GLASS))),
                        level)
                .isEmpty(), "four glass alone make lab glass");
        helper.assertTrue(
                level.getRecipeManager()
                        .getRecipeFor(RecipeType.CRAFTING,
                                CraftingInput.of(2, 2,
                                        List.of(sheet, new ItemStack(Items.GLASS), new ItemStack(Items.GLASS),
                                                new ItemStack(Items.GLASS))),
                                level)
                        .isEmpty(),
                "three glass make lab glass");
        helper.assertTrue(
                level.getRecipeManager()
                        .getRecipeFor(RecipeType.CRAFTING,
                                CraftingInput.of(2, 2,
                                        List.of(sheet, new ItemStack(Items.TINTED_GLASS), new ItemStack(Items.GLASS),
                                                new ItemStack(Items.GLASS))),
                                level)
                        .isEmpty(),
                "tinted glass makes lab glass");
        helper.succeed();
    }

    /** Nothing by hand or with a plain pickaxe, the block itself with silk touch. */
    private static void drops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockState state = BioForgeContent.LAB_GLASS.get().defaultBlockState();
        for (ItemStack tool : List.of(ItemStack.EMPTY, new ItemStack(Items.NETHERITE_PICKAXE))) {
            List<ItemStack> plain = Block.getDrops(state, level, pos, null, null, tool);
            helper.assertTrue(plain.isEmpty(), "lab glass dropped " + plain + " for " + tool);
        }
        ItemStack silk = new ItemStack(Items.NETHERITE_PICKAXE);
        silk.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH),
                1);
        List<ItemStack> drops = Block.getDrops(state, level, pos, null, null, silk);
        helper.assertTrue(drops.size() == 1 && drops.get(0).is(BioForgeContent.LAB_GLASS_ITEM.get())
                && drops.get(0).getCount() == 1, "with silk touch: " + drops);
        helper.succeed();
    }

    /** Bioplastic is in c:plastics/bio and c:plastics, lab glass in c:glass_blocks but not the colorless tag. */
    private static void tags(GameTestHelper helper) {
        ItemStack sheet = new ItemStack(BioForgeContent.BIOPLASTIC.get());
        ItemStack glass = new ItemStack(BioForgeContent.LAB_GLASS_ITEM.get());
        helper.assertTrue(sheet.is(BioForgeContent.PLASTICS_BIO), "bioplastic is not c:plastics/bio");
        helper.assertTrue(sheet.is(BioForgeContent.PLASTICS), "bioplastic is not c:plastics");
        helper.assertTrue(glass.is(Tags.Items.GLASS_BLOCKS), "lab glass item is not c:glass_blocks");
        helper.assertTrue(BioForgeContent.LAB_GLASS.get().defaultBlockState().is(Tags.Blocks.GLASS_BLOCKS),
                "lab glass block is not c:glass_blocks");
        helper.assertFalse(glass.is(Tags.Items.GLASS_BLOCKS_COLORLESS), "lab glass counts as plain glass");
        helper.succeed();
    }
}
