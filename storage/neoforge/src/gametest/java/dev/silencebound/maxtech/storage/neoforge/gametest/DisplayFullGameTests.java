package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.conduit.ConduitBlock;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryHelper;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.display.DisplayContent;
import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlock;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlockEntity;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import dev.silencebound.maxtech.lib.shim.saving.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrafterBlock;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;

/**
 * The full-block display and the panel's back-only cable link: which blocks merge into a wall, which sides link to a
 * cable, a world saved with side links, placing on a wall's edge and the recipes between panel and full block.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class DisplayFullGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final RegistryHelper.Registrar<Consumer<GameTestHelper>> FUNCTIONS = Platform.get().registry()
            .registrar(MaxtechStorage.MOD_ID,
                    dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION);
    private static final List<String> TESTS = new ArrayList<>();
    private static final DisplaySettings CONFIGURED = new DisplaySettings(DisplayMode.BIG,
            DisplaySourceKind.POWER_STORED, Optional.empty(), Optional.empty(), 60, 3);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register("display_full_wall_merge_rules", DisplayFullGameTests::wallMergeRules);
        register("display_full_cable_sides", DisplayFullGameTests::cableSides);
        register("display_full_old_side_links", DisplayFullGameTests::oldSideLinks);
        register("display_full_place_on_edge", DisplayFullGameTests::placeOnEdge);
        register("display_full_recipe_round_trip", DisplayFullGameTests::recipeRoundTrip);
    }

    private DisplayFullGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        TESTS.add(name);
        FUNCTIONS.register(name, () -> StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("display_full"),
                StorageTestEnvironment.plain());
        for (String name : TESTS) {
            event.registerTest(MaxtechStorage.id(name),
                    new FunctionGameTestInstance(ResourceKey.create(
                            dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                            MaxtechStorage.id(name)), new TestData<>(environment, STRUCTURE, 400, 0, true)));
        }
    }

    private static DisplayPanelBlockEntity full(GameTestHelper helper, BlockPos pos, Direction facing) {
        helper.setBlock(pos, DisplayContent.FULL.get().defaultBlockState().setValue(DisplayPanelBlock.FACING, facing));
        return dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper, pos,
                DisplayPanelBlockEntity.class);
    }

    private static DisplayPanelBlockEntity at(GameTestHelper helper, BlockPos pos) {
        return dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper, pos,
                DisplayPanelBlockEntity.class);
    }

    /**
     * Two full-block displays and two panels in one row, all facing north: the full blocks form one wall, the panels
     * another, and neither merges across kinds. Breaking a panel re-forms only its own kind.
     */
    private static void wallMergeRules(GameTestHelper helper) {
        // Facing north, the viewer's left is east: the anchor is the easternmost block of a row.
        full(helper, new BlockPos(2, 1, 1), Direction.NORTH);
        full(helper, new BlockPos(3, 1, 1), Direction.NORTH);
        DisplayGameTests.panel(helper, new BlockPos(4, 1, 1), Direction.NORTH);
        DisplayGameTests.panel(helper, new BlockPos(5, 1, 1), Direction.NORTH);
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertValueEqual(at(helper, new BlockPos(2, 1, 1)).anchor(),
                    helper.absolutePos(new BlockPos(3, 1, 1)), "anchor of the full-block wall");
            helper.assertValueEqual(at(helper, new BlockPos(3, 1, 1)).wallWidth(), 2, "full-block wall width");
            helper.assertValueEqual(at(helper, new BlockPos(4, 1, 1)).anchor(),
                    helper.absolutePos(new BlockPos(5, 1, 1)), "anchor of the panel wall");
            helper.assertValueEqual(at(helper, new BlockPos(5, 1, 1)).wallWidth(), 2, "panel wall width");
        }).thenExecute(() -> helper.setBlock(new BlockPos(5, 1, 1), Blocks.AIR)).thenWaitUntil(() -> {
            helper.assertValueEqual(at(helper, new BlockPos(4, 1, 1)).wallWidth(), 1, "the lone panel's wall");
            helper.assertValueEqual(at(helper, new BlockPos(3, 1, 1)).wallWidth(), 2, "full-block wall after it");
        }).thenSucceed();
    }

    /**
     * Beside a cable row: a panel linking through its side stays apart, a panel with its back to the cable and a
     * full-block display on its side join, a full block showing its screen to the cable stays apart. A panel that gets
     * a cable behind it later joins with its settings.
     */
    private static void cableSides(GameTestHelper helper) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.cables(helper, 2, 9, CableContent.STORAGE_CABLE_TIER_1.type().get());
        // The cable row lies at z 1; the devices at z 2 touch it on their north side.
        DisplayPanelBlockEntity panelSide = DisplayGameTests.panel(helper, new BlockPos(2, 1, 2), Direction.EAST);
        DisplayPanelBlockEntity panelBack = DisplayGameTests.panel(helper, new BlockPos(4, 1, 2), Direction.SOUTH);
        DisplayPanelBlockEntity fullSide = full(helper, new BlockPos(6, 1, 2), Direction.EAST);
        DisplayPanelBlockEntity fullScreen = full(helper, new BlockPos(8, 1, 2), Direction.NORTH);
        panelSide.applySettings(CONFIGURED);
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(panelBack.network() == NetworkGameTests.state(helper, controller),
                    "a panel's back did not link");
            helper.assertTrue(fullSide.network() == NetworkGameTests.state(helper, controller),
                    "a full-block display's side did not link");
        }).thenIdle(5).thenExecute(() -> {
            helper.assertTrue(panelSide.network() != NetworkGameTests.state(helper, controller),
                    "a panel linked through its side");
            helper.assertTrue(fullScreen.network() != NetworkGameTests.state(helper, controller),
                    "a full-block display linked through its screen");
            // A cable behind the side panel (its back is west) joins it.
            ConduitBlock.placeConduit(helper.getLevel(), helper.absolutePos(new BlockPos(1, 1, 2)),
                    CableContent.STORAGE_CABLE_TIER_1.type().get(), null);
        }).thenWaitUntil(() -> {
            helper.assertTrue(panelSide.network() == NetworkGameTests.state(helper, controller),
                    "a panel's back cable did not join it");
            helper.assertValueEqual(panelSide.settings(), CONFIGURED, "the panel's settings after joining");
        }).thenSucceed();
    }

    /**
     * A panel saved when it linked on every side (a stale link mask) beside a cable: loading it and re-scanning drops
     * the side link without a crash and keeps its settings; the mask saved afterwards no longer has the side bits.
     */
    private static void oldSideLinks(GameTestHelper helper) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.cables(helper, 2, 3, CableContent.STORAGE_CABLE_TIER_1.type().get());
        // Facing north, its back is south: the cable at x 3 touches its west side.
        DisplayPanelBlockEntity panel = DisplayGameTests.panel(helper, new BlockPos(4, 1, 1), Direction.NORTH);
        panel.applySettings(CONFIGURED);
        CompoundTag saved = panel.saveWithoutMetadata(helper.getLevel().registryAccess());
        saved.putByte("links", (byte) 0x3F);
        panel.loadWithComponents(saved, helper.getLevel().registryAccess());
        helper.startSequence().thenIdle(10).thenExecute(() -> {
            helper.assertTrue(panel.network() != NetworkGameTests.state(helper, controller),
                    "a stale side link kept the panel in the network");
            helper.assertValueEqual(panel.settings(), CONFIGURED, "the panel's settings");
            helper.assertValueEqual(
                    dev.silencebound.maxtech.lib.shim.saving.Nbt.getByteOr(
                            panel.saveWithoutMetadata(helper.getLevel().registryAccess()), "links", (byte) -1),
                    (byte) 0, "the saved link mask");
        }).thenSucceed();
    }

    /** Clicking the edge of a full-block wall places a full block with the wall's facing; another face turns it. */
    private static void placeOnEdge(GameTestHelper helper) {
        for (Direction facing : new Direction[]{Direction.NORTH, Direction.UP, Direction.WEST}) {
            BlockPos base = new BlockPos(10, 1, 10);
            full(helper, base, facing);
            Direction side = facing.getAxis() == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
            BlockPos target = base.relative(side);
            placeAgainst(helper, base, side);
            helper.assertValueEqual(helper.getBlockState(target).getValue(DisplayPanelBlock.FACING), facing,
                    "facing of a full block placed on the " + side + " edge, wall facing " + facing);
            helper.assertTrue(helper.getBlockState(target).is(DisplayContent.FULL.get()), "a full block was placed");
            helper.setBlock(target, Blocks.AIR);
            placeAgainst(helper, base, facing.getOpposite());
            helper.assertValueEqual(
                    helper.getBlockState(base.relative(facing.getOpposite())).getValue(DisplayPanelBlock.FACING),
                    facing.getOpposite(), "a full block placed on the back, wall facing " + facing);
            helper.setBlock(base.relative(facing.getOpposite()), Blocks.AIR);
            helper.setBlock(base, Blocks.AIR);
        }
        helper.succeed();
    }

    private static void placeAgainst(GameTestHelper helper, BlockPos clicked, Direction face) {
        BlockPos target = helper.absolutePos(clicked);
        ItemStack stack = new ItemStack(DisplayContent.FULL.item().get());
        Player placer = helper.makeMockPlayer(GameType.SURVIVAL);
        placer.setShiftKeyDown(true);
        placer.setItemInHand(InteractionHand.MAIN_HAND, stack);
        helper.assertTrue(stack
                .useOn(new UseOnContext(helper.getLevel(), placer, InteractionHand.MAIN_HAND, stack,
                        new BlockHitResult(target.getCenter().relative(face, 0.5), face, target, false)))
                .consumesAction(), "placing a full block against " + face);
    }

    /**
     * A panel and a small cell casing craft a full-block display; it crafts back into the panel with the settings it
     * carries and leaves the casing in the grid.
     */
    private static void recipeRoundTrip(GameTestHelper helper) {
        ItemStack panel = new ItemStack(DisplayContent.PANEL.item().get());
        panel.set(ModDataComponents.DISPLAY_SETTINGS.get(), CONFIGURED);
        ItemStack casing = new ItemStack(CellContent.SMALL_CELL_CASING.get());
        CraftingInput forward = CraftingInput.of(3, 3, grid(panel, casing));
        RecipeHolder<CraftingRecipe> toFull = recipe(helper, forward);
        ItemStack made = toFull.value().assemble(forward,
                java.util.Objects.requireNonNull(net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer())
                        .registryAccess());
        helper.assertTrue(made.is(DisplayContent.FULL.item().get()), "the full-block display is crafted");
        helper.assertValueEqual(made.getOrDefault(ModDataComponents.DISPLAY_SETTINGS.get(), DisplaySettings.DEFAULT),
                CONFIGURED, "the settings on the full-block display");

        CraftingInput back = CraftingInput.of(3, 3, grid(made, ItemStack.EMPTY));
        RecipeHolder<CraftingRecipe> toPanel = recipe(helper, back);
        ItemStack result = toPanel.value().assemble(back,
                java.util.Objects.requireNonNull(net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer())
                        .registryAccess());
        helper.assertTrue(result.is(DisplayContent.PANEL.item().get()), "the panel is crafted back");
        helper.assertValueEqual(result.getOrDefault(ModDataComponents.DISPLAY_SETTINGS.get(), DisplaySettings.DEFAULT),
                CONFIGURED, "the settings on the panel");
        helper.assertTrue(toPanel.value().getRemainingItems(back).get(0).is(CellContent.SMALL_CELL_CASING.get()),
                "the casing stays in the grid");
        helper.succeed();
    }

    private static List<ItemStack> grid(ItemStack first, ItemStack second) {
        List<ItemStack> grid = new ArrayList<>();
        grid.add(first.copy());
        grid.add(second.copy());
        for (int i = 2; i < 9; i++) {
            grid.add(ItemStack.EMPTY);
        }
        return grid;
    }

    private static RecipeHolder<CraftingRecipe> recipe(GameTestHelper helper, CraftingInput input) {
        return CrafterBlock.getPotentialResults(helper.getLevel(), input).orElseThrow(
                () -> new net.minecraft.gametest.framework.GameTestAssertException("No crafting recipe for the grid"));
    }
}
