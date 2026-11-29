package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.machine.MachineStatus;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.display.DisplayTopUpdate;
import dev.silencebound.maxtech.storage.display.top.TopItems;
import net.minecraft.world.item.Item;
import dev.silencebound.maxtech.storage.display.AttachedBlock;
import dev.silencebound.maxtech.storage.display.DisplayContent;
import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlock;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlockEntity;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayUpdate;
import dev.silencebound.maxtech.storage.display.DisplayViewers;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;

/**
 * Smart defaults of displays: a fresh panel placed against a chest, a machine or a plain block takes the face that fits
 * it (or keeps the defaults), reads it only while watched and still lets the settings override.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class DisplayAttachedGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_16x12x16");
    private static final List<String> NAMES = new ArrayList<>();

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register("display_attached_chest_items", DisplayAttachedGameTests::chestItems);
        register("display_attached_chest_fill", DisplayAttachedGameTests::chestFill);
        register("display_attached_machine_status", DisplayAttachedGameTests::machineStatus);
        register("display_attached_plain_block_keeps_defaults", DisplayAttachedGameTests::plainBlock);
    }

    private DisplayAttachedGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("display_attached"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, STRUCTURE, 400);
        }
    }

    /** A panel at {@code pos} facing south (its back is the block to the north), placed as a player would. */
    private static DisplayPanelBlockEntity place(GameTestHelper helper, BlockPos pos) {
        BlockState state = DisplayContent.PANEL.get().defaultBlockState().setValue(DisplayPanelBlock.FACING,
                Direction.SOUTH);
        helper.setBlock(pos, state);
        state.getBlock().setPlacedBy(helper.getLevel(), helper.absolutePos(pos), state, null, ItemStack.EMPTY);
        return dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper, pos,
                DisplayPanelBlockEntity.class);
    }

    private static List<DisplayUpdate> updates(List<DisplayGameTests.Sent> sent, DisplayPanelBlockEntity panel) {
        List<DisplayUpdate> out = new ArrayList<>();
        for (DisplayGameTests.Sent each : sent) {
            if (each.payload() instanceof DisplayUpdate update && update.pos().equals(panel.getBlockPos())) {
                out.add(update);
            }
        }
        return out;
    }

    private static void assertLast(GameTestHelper helper, List<DisplayGameTests.Sent> sent,
            DisplayPanelBlockEntity panel, long value) {
        List<DisplayUpdate> all = updates(sent, panel);
        helper.assertTrue(!all.isEmpty(), "nothing sent");
        DisplayUpdate last = all.get(all.size() - 1);
        helper.assertValueEqual(last.value(), value, "value");
        helper.assertValueEqual(last.max(), AttachedBlock.PERCENT, "max");
    }

    private static List<DisplayTopUpdate> tops(List<DisplayGameTests.Sent> sent, DisplayPanelBlockEntity panel) {
        List<DisplayTopUpdate> out = new ArrayList<>();
        for (DisplayGameTests.Sent each : sent) {
            if (each.payload() instanceof DisplayTopUpdate update && update.pos().equals(panel.getBlockPos())) {
                out.add(update);
            }
        }
        return out;
    }

    private static void assertTop(GameTestHelper helper, List<DisplayGameTests.Sent> sent,
            DisplayPanelBlockEntity panel, Item first, long count, int size) {
        List<DisplayTopUpdate> all = tops(sent, panel);
        helper.assertTrue(!all.isEmpty(), "no item list sent");
        TopItems top = all.get(all.size() - 1).top();
        helper.assertValueEqual(top.entries().size(), size, "listed items " + top);
        helper.assertValueEqual(top.entries().get(0).item(), first, "first item in " + top);
        helper.assertValueEqual(top.entries().get(0).count(), count, "first count");
    }

    /** A chest behind a panel shows its items, most first, as the icon grid; nothing is sent before a viewer. */
    private static void chestItems(GameTestHelper helper) {
        BlockPos chestPos = new BlockPos(3, 1, 3);
        helper.setBlock(chestPos, Blocks.CHEST);
        ChestBlockEntity chest = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper,
                chestPos, ChestBlockEntity.class);
        chest.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        chest.setItem(1, new ItemStack(Items.COBBLESTONE, 10));
        chest.setItem(2, new ItemStack(Items.IRON_INGOT, 5));
        chest.setItem(3, new ItemStack(Items.DIAMOND, 64));
        chest.setItem(4, new ItemStack(Items.DIAMOND, 64));
        DisplayPanelBlockEntity panel = place(helper, chestPos.south());
        ServerPlayer viewer = NetworkGameTests.player(helper.getLevel(), "attached_viewer");
        List<DisplayGameTests.Sent> sent = DisplayGameTests.collect(helper, viewer);
        helper.assertValueEqual(panel.settings().source(), DisplaySourceKind.ATTACHED_ITEMS, "source");
        helper.assertValueEqual(panel.settings().mode(), DisplayMode.GRID, "mode");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(panel.worker().isStarted(), "not started"))
                .thenExecute(() -> {
                    helper.assertValueEqual(tops(sent, panel).size(), 0, "sent without a viewer");
                    DisplayViewers.watch(helper.getLevel(), viewer, DisplayGameTests.chunk(helper, chestPos.south()));
                }).thenWaitUntil(() -> assertTop(helper, sent, panel, Items.DIAMOND, 128, 3)).thenExecute(() -> {
                    chest.setItem(3, ItemStack.EMPTY);
                    chest.setItem(4, ItemStack.EMPTY);
                    chest.setChanged();
                }).thenWaitUntil(() -> assertTop(helper, sent, panel, Items.COBBLESTONE, 74, 2)).thenSucceed();
    }

    /** A chest behind a panel set to the percentage source shows its fill: 100 when full, 0 once emptied. */
    private static void chestFill(GameTestHelper helper) {
        BlockPos chestPos = new BlockPos(3, 1, 3);
        helper.setBlock(chestPos, Blocks.CHEST);
        ChestBlockEntity chest = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper,
                chestPos, ChestBlockEntity.class);
        for (int i = 0; i < chest.getContainerSize(); i++) {
            chest.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        }
        DisplayPanelBlockEntity panel = place(helper, chestPos.south());
        panel.applyToWall(DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ATTACHED).withMode(DisplayMode.RING));
        ServerPlayer viewer = NetworkGameTests.player(helper.getLevel(), "attached_fill_viewer");
        List<DisplayGameTests.Sent> sent = DisplayGameTests.collect(helper, viewer);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(panel.worker().isStarted(), "not started"))
                .thenExecute(() -> DisplayViewers.watch(helper.getLevel(), viewer,
                        DisplayGameTests.chunk(helper, chestPos.south())))
                .thenWaitUntil(() -> assertLast(helper, sent, panel, 100)).thenExecute(() -> {
                    chest.clearContent();
                    chest.setChanged();
                }).thenWaitUntil(() -> assertLast(helper, sent, panel, 0)).thenSucceed();
    }

    private static void assertStatus(GameTestHelper helper, List<DisplayGameTests.Sent> sent,
            DisplayPanelBlockEntity panel, MachineStatus status) {
        List<DisplayUpdate> all = updates(sent, panel);
        helper.assertTrue(!all.isEmpty(), "nothing sent");
        helper.assertValueEqual(all.get(all.size() - 1).value(), AttachedBlock.statusId(status), "status");
    }

    /** A lit furnace behind a panel reads as running, and as idle when it goes out. */
    private static void machineStatus(GameTestHelper helper) {
        BlockPos furnace = new BlockPos(3, 1, 3);
        helper.setBlock(furnace, Blocks.FURNACE.defaultBlockState().setValue(BlockStateProperties.LIT, true));
        DisplayPanelBlockEntity panel = place(helper, furnace.south());
        ServerPlayer viewer = NetworkGameTests.player(helper.getLevel(), "attached_machine_viewer");
        List<DisplayGameTests.Sent> sent = DisplayGameTests.collect(helper, viewer);
        helper.assertValueEqual(panel.settings().source(), DisplaySourceKind.ATTACHED_STATUS, "source");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(panel.worker().isStarted(), "not started"))
                .thenExecute(() -> DisplayViewers.watch(helper.getLevel(), viewer,
                        DisplayGameTests.chunk(helper, furnace.south())))
                .thenWaitUntil(() -> assertStatus(helper, sent, panel, MachineStatus.RUNNING))
                .thenExecute(() -> helper.setBlock(furnace,
                        Blocks.FURNACE.defaultBlockState().setValue(BlockStateProperties.LIT, false)))
                .thenWaitUntil(() -> assertStatus(helper, sent, panel, MachineStatus.IDLE)).thenSucceed();
    }

    /** Against stone the panel keeps the defaults, and a later choice in the settings sticks. */
    private static void plainBlock(GameTestHelper helper) {
        BlockPos stone = new BlockPos(3, 1, 3);
        helper.setBlock(stone, Blocks.STONE);
        DisplayPanelBlockEntity panel = place(helper, stone.south());
        helper.assertValueEqual(panel.settings(), DisplaySettings.DEFAULT, "settings against stone");
        panel.applyToWall(DisplaySettings.DEFAULT.withSource(DisplaySourceKind.POWER_IN));
        helper.assertValueEqual(panel.settings().source(), DisplaySourceKind.POWER_IN, "chosen source");
        helper.succeed();
    }
}
