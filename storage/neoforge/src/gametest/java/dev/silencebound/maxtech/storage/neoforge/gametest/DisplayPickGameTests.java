package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.display.DisplayContent;
import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlock;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlockEntity;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayTopUpdate;
import dev.silencebound.maxtech.storage.display.DisplayViewers;
import dev.silencebound.maxtech.storage.energy.EnergyContent;
import dev.silencebound.maxtech.storage.tool.copier.CopierContent;
import dev.silencebound.maxtech.storage.tool.copier.DisplayCopierItem;
import dev.silencebound.maxtech.storage.tool.copier.DisplayPickState;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;

/**
 * The display copier's pick mode: the target saves and travels, the click flow picks the fitting source for a chest, a
 * drive and an energy cell, the server re-checks the display's owner and the range, and the mode ends on its own.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class DisplayPickGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_16x12x16");
    private static final List<String> NAMES = new ArrayList<>();

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register("display_pick_target_round_trip", DisplayPickGameTests::targetRoundTrip);
        register("display_pick_click_flow", DisplayPickGameTests::clickFlow);
        register("display_pick_chest_shows_items", DisplayPickGameTests::chestShowsItems);
        register("display_pick_stranger_and_range", DisplayPickGameTests::strangerAndRange);
    }

    private DisplayPickGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("display_pick"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, STRUCTURE, 400);
        }
    }

    private static DisplayPanelBlockEntity panel(GameTestHelper helper, BlockPos pos, Player owner) {
        helper.setBlock(pos,
                DisplayContent.PANEL.get().defaultBlockState().setValue(DisplayPanelBlock.FACING, Direction.SOUTH));
        DisplayPanelBlockEntity panel = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .getBlockEntity(helper, pos, DisplayPanelBlockEntity.class);
        panel.setOwner(OwnerRecord.of(owner));
        return panel;
    }

    private static void click(GameTestHelper helper, Player player, ItemStack tool, BlockPos pos) {
        BlockPos absolute = helper.absolutePos(pos);
        ((DisplayCopierItem) tool.getItem()).onItemUseFirst(tool,
                new UseOnContext(helper.getLevel(), player, InteractionHand.MAIN_HAND, tool,
                        new BlockHitResult(absolute.getCenter(), Direction.UP, absolute, false)));
    }

    private static void toggle(GameTestHelper helper, Player player, ItemStack tool) {
        player.setShiftKeyDown(true);
        tool.getItem().use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        player.setShiftKeyDown(false);
    }

    /** A picked target survives the save codec and the packet codec; no target stays no target. */
    private static void targetRoundTrip(GameTestHelper helper) {
        BlockPos target = helper.absolutePos(new BlockPos(5, 2, 4));
        DisplaySettings with = DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ATTACHED_ITEMS)
                .withMode(DisplayMode.GRID).withTarget(target);
        var registries = helper.getLevel().registryAccess();
        for (DisplaySettings settings : new DisplaySettings[]{with, DisplaySettings.DEFAULT}) {
            var encoded = DisplaySettings.CODEC
                    .encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), settings).getOrThrow();
            DisplaySettings saved = DisplaySettings.CODEC
                    .parse(registries.createSerializationContext(NbtOps.INSTANCE), encoded).getOrThrow();
            helper.assertValueEqual(saved, settings, "saved settings");
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
            DisplaySettings.STREAM_CODEC.encode(buffer, settings);
            helper.assertValueEqual(DisplaySettings.STREAM_CODEC.decode(buffer), settings, "networked settings");
        }
        helper.assertValueEqual(with.target(), Optional.of(target), "target");
        helper.assertValueEqual(with.withAccent(2).target(), Optional.of(target), "target after another change");
        helper.assertTrue(DisplaySettings.DEFAULT.target().isEmpty(), "the default has a target");
        helper.succeed();
    }

    /** Mode on, display chosen, then a chest: the display shows its items from where the chest stands. */
    private static void clickFlow(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos chestPos = new BlockPos(8, 1, 3);
        helper.setBlock(chestPos, Blocks.CHEST);
        DisplayPanelBlockEntity display = panel(helper, new BlockPos(3, 1, 3), player);
        ItemStack tool = new ItemStack(CopierContent.COPIER.get());
        click(helper, player, tool, chestPos);
        helper.assertTrue(display.settings().equals(DisplaySettings.DEFAULT), "a click without the mode changed it");
        toggle(helper, player, tool);
        click(helper, player, tool, chestPos);
        helper.assertTrue(display.settings().target().isEmpty(), "a chest was picked before a display");
        click(helper, player, tool, new BlockPos(3, 1, 3));
        click(helper, player, tool, chestPos);
        helper.assertValueEqual(display.settings().source(), DisplaySourceKind.ATTACHED_ITEMS, "source");
        helper.assertValueEqual(display.settings().mode(), DisplayMode.GRID, "mode");
        helper.assertValueEqual(display.settings().target(), Optional.of(helper.absolutePos(chestPos)), "target");
        helper.assertFalse(DisplayPickState.active(player, helper.getLevel().getGameTime()), "the mode kept running");
        // A drive and an energy cell need no target: the network's own values.
        toggle(helper, player, tool);
        click(helper, player, tool, new BlockPos(3, 1, 3));
        BlockPos drive = new BlockPos(9, 1, 3);
        CellGameTests.drive(helper, drive);
        click(helper, player, tool, drive);
        helper.assertValueEqual(display.settings().source(), DisplaySourceKind.STORAGE_KINDS, "drive source");
        helper.assertTrue(display.settings().target().isEmpty(), "a drive set a target");
        toggle(helper, player, tool);
        click(helper, player, tool, new BlockPos(3, 1, 3));
        BlockPos cell = new BlockPos(10, 1, 3);
        helper.setBlock(cell, EnergyContent.TIER_1.get());
        click(helper, player, tool, cell);
        helper.assertValueEqual(display.settings().source(), DisplaySourceKind.POWER_STORED, "energy cell source");
        // Plain stone gives nothing to show and keeps the mode.
        toggle(helper, player, tool);
        click(helper, player, tool, new BlockPos(3, 1, 3));
        helper.setBlock(new BlockPos(11, 1, 3), Blocks.STONE);
        click(helper, player, tool, new BlockPos(11, 1, 3));
        helper.assertValueEqual(display.settings().source(), DisplaySourceKind.POWER_STORED,
                "stone changed the source");
        helper.assertTrue(DisplayPickState.active(player, helper.getLevel().getGameTime()), "stone ended the mode");
        DisplayPickState.forget(player.getUUID());
        helper.assertFalse(DisplayPickState.active(player, helper.getLevel().getGameTime()), "logout kept the mode");
        helper.succeed();
    }

    /** A display picked on a chest 5 blocks away lists the chest's items, and follows its changes. */
    private static void chestShowsItems(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos chestPos = new BlockPos(9, 1, 3);
        helper.setBlock(chestPos, Blocks.CHEST);
        ChestBlockEntity chest = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper,
                chestPos, ChestBlockEntity.class);
        chest.setItem(0, new ItemStack(Items.IRON_INGOT, 12));
        DisplayPanelBlockEntity display = panel(helper, new BlockPos(3, 1, 3), player);
        display.applyToWall(DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ATTACHED_ITEMS)
                .withMode(DisplayMode.GRID).withTarget(helper.absolutePos(chestPos)));
        ServerPlayer viewer = NetworkGameTests.player(helper.getLevel(), "pick_viewer");
        List<DisplayGameTests.Sent> sent = DisplayGameTests.collect(helper, viewer);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(display.worker().isStarted(), "not started"))
                .thenExecute(() -> DisplayViewers.watch(helper.getLevel(), viewer,
                        DisplayGameTests.chunk(helper, new BlockPos(3, 1, 3))))
                .thenWaitUntil(() -> assertIron(helper, sent, display, 12)).thenExecute(() -> {
                    chest.setItem(1, new ItemStack(Items.IRON_INGOT, 8));
                    chest.setChanged();
                }).thenWaitUntil(() -> assertIron(helper, sent, display, 20)).thenSucceed();
    }

    private static void assertIron(GameTestHelper helper, List<DisplayGameTests.Sent> sent,
            DisplayPanelBlockEntity display, long count) {
        DisplayTopUpdate last = null;
        for (DisplayGameTests.Sent each : sent) {
            if (each.payload() instanceof DisplayTopUpdate update && update.pos().equals(display.getBlockPos())) {
                last = update;
            }
        }
        if (last == null) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("no item list sent");
        }
        helper.assertTrue(!last.top().entries().isEmpty(), "empty list");
        helper.assertValueEqual(last.top().entries().get(0).item(), Items.IRON_INGOT, "item");
        helper.assertValueEqual(last.top().entries().get(0).count(), count, "count");
    }

    /** The display's owner is checked, and a block beyond the range is neither picked nor read. */
    private static void strangerAndRange(GameTestHelper helper) {
        Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
        Player stranger = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos chestPos = new BlockPos(8, 1, 3);
        helper.setBlock(chestPos, Blocks.CHEST);
        DisplayPanelBlockEntity display = panel(helper, new BlockPos(3, 1, 3), owner);
        ItemStack tool = new ItemStack(CopierContent.COPIER.get());
        toggle(helper, stranger, tool);
        click(helper, stranger, tool, new BlockPos(3, 1, 3));
        click(helper, stranger, tool, chestPos);
        helper.assertTrue(display.settings().equals(DisplaySettings.DEFAULT), "a stranger picked for the display");
        DisplayPickState.forget(stranger.getUUID());
        // A target forged past the range (a saved or edited value) reads as nothing.
        display.applyToWall(DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ATTACHED_ITEMS)
                .withMode(DisplayMode.GRID).withTarget(display.getBlockPos().offset(500, 0, 0)));
        helper.assertTrue(display.attachedPos() == null, "a far target was read");
        display.applyToWall(DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ATTACHED_ITEMS)
                .withMode(DisplayMode.GRID).withTarget(helper.absolutePos(chestPos)));
        helper.assertTrue(display.attachedPos() != null, "a near target was refused");
        helper.succeed();
    }
}
