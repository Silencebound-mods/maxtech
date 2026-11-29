package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternItem;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.crafting.provider.PatternProviderBlock;
import dev.silencebound.maxtech.storage.crafting.provider.PatternProviderBlockEntity;
import dev.silencebound.maxtech.storage.crafting.provider.ProviderContent;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlockEntity;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayViewers;
import dev.silencebound.maxtech.storage.display.ScreenRows;
import dev.silencebound.maxtech.storage.display.crafting.CraftingFeed;
import dev.silencebound.maxtech.storage.display.crafting.CraftingTexts;
import dev.silencebound.maxtech.storage.network.NetworkState;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;

/**
 * The crafting status display source: a job held up by a full machine shows as a stuck row with its item, and the rows
 * clear once it is done; a click on a row is not taken; an unwatched screen sends nothing and a watched one sends when
 * a job is submitted.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class CraftingStatusGameTests {
    private static final StackKey RAW_IRON = ItemKey.of(Items.RAW_IRON);
    private static final StackKey IRON = ItemKey.of(Items.IRON_INGOT);
    private static final DisplaySettings PANEL = DisplaySettings.DEFAULT.withSource(DisplaySourceKind.CRAFTING_STATUS);
    private static final String[] NAMES = {"crafting_status_rows", "crafting_status_unwatched"};

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        StorageTests.function(NAMES[0], StorageTestEnvironment.clearing(CraftingStatusGameTests::rows));
        StorageTests.function(NAMES[1], StorageTestEnvironment.clearing(CraftingStatusGameTests::unwatched));
    }

    private CraftingStatusGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("crafting_status"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 400);
        }
    }

    /**
     * A controller, a device, a panel at x 3 on the crafting status source, a provider at x 3 (above) facing a chest at
     * x 4, and a CPU; returns the chest.
     */
    private static ChestBlockEntity setUp(GameTestHelper helper, boolean full) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        helper.setBlock(NetworkGameTests.at(4), Blocks.CHEST);
        ChestBlockEntity chest = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper,
                NetworkGameTests.at(4), ChestBlockEntity.class);
        if (full) {
            for (int i = 0; i < chest.getContainerSize(); i++) {
                chest.setItem(i, new ItemStack(Items.STONE, 64));
            }
        }
        helper.setBlock(NetworkGameTests.at(3), ProviderContent.PROVIDER.get().defaultBlockState()
                .setValue(PatternProviderBlock.FACING, Direction.EAST));
        PatternProviderBlockEntity provider = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .getBlockEntity(helper, NetworkGameTests.at(3), PatternProviderBlockEntity.class);
        provider.logic().slots().setItem(0,
                PatternItem.encode(new CraftingPattern(CraftingPattern.Kind.PROCESSING,
                        List.of(new PatternInput(new PatternIngredient.Exact(RAW_IRON), 1, Optional.empty(), false)),
                        List.of(new PatternOutput(IRON, 1, 1f)), Optional.empty(), Optional.empty())));
        helper.setBlock(NetworkGameTests.at(2).above(), CpuContent.CORE_1.get());
        return chest;
    }

    private static NetworkState network(GameTestHelper helper) {
        NetworkState network = NetworkGameTests.state(helper, NetworkGameTests.controller(helper, 1));
        return network;
    }

    private static CraftingFeed feed(DisplayPanelBlockEntity panel) {
        if (!(panel.worker().feed() instanceof CraftingFeed feed)) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("the panel has no crafting status feed");
        }
        return feed;
    }

    private static UUID submit(GameTestHelper helper) {
        NetworkState network = network(helper);
        NetworkGameTests.insert(network, RAW_IRON, 1);
        CraftingPlanner.Result plan = CraftingPlanner.planNow(network, IRON, 1);
        return JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                JobQueue.Request.player(UUID.randomUUID())).job().orElseThrow().id();
    }

    /**
     * With no job the screen says so; a job whose machine is full shows its item with the stuck state and an item icon;
     * a click on the row is not taken; a cancelled job ends and the rows are empty again.
     */
    private static void rows(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "crafting_status_owner");
        setUp(helper, true);
        DisplayPanelBlockEntity panel = DisplayGameTests.panel(helper, NetworkGameTests.at(1).above(), Direction.UP);
        panel.applyToWall(PANEL);
        panel.setOwner(OwnerRecord.of(owner));
        UUID[] id = new UUID[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        panel.network() != null && panel.network().patterns().providerCount() > 0, "set up"))
                .thenExecute(() -> {
                    ScreenRows empty = feed(panel).rows(network(helper), 0);
                    helper.assertValueEqual(empty.rows().size(), 1, "one line");
                    helper.assertTrue(key(empty.rows().getFirst().text()).equals(CraftingTexts.EMPTY),
                            "no jobs says so");
                    id[0] = submit(helper);
                }).thenWaitUntil(() -> {
                    ScreenRows shown = feed(panel).rows(network(helper), 0);
                    helper.assertValueEqual(shown.rows().size(), 1, "the job's row");
                    ScreenRows.Row row = shown.rows().getFirst();
                    helper.assertValueEqual(row.tone(), ScreenRows.BAD, "stuck is red");
                    helper.assertTrue(row.icon().isPresent() && row.icon().get().equals(Items.IRON_INGOT), "its icon");
                    helper.assertTrue(key(row.note()).equals(CraftingTexts.STUCK), "stuck note");
                }).thenExecute(() -> {
                    helper.assertTrue(!panel.clickRow(owner), "a click on a row is not taken");
                    helper.assertTrue(JobQueue.cancel(helper.getLevel(), id[0]), "cancelled");
                }).thenWaitUntil(() -> {
                    ScreenRows shown = feed(panel).rows(network(helper), 0);
                    helper.assertTrue(key(shown.rows().getFirst().text()).equals(CraftingTexts.EMPTY),
                            "the finished job is gone");
                }).thenSucceed();
    }

    /**
     * A job submitted while nobody sees the screen sends nothing; once a viewer watches, the next job change sends the
     * rows.
     */
    private static void unwatched(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "crafting_status_viewer");
        setUp(helper, true);
        DisplayPanelBlockEntity panel = DisplayGameTests.panel(helper, NetworkGameTests.at(1).above(), Direction.UP);
        panel.applyToWall(PANEL);
        panel.setOwner(OwnerRecord.of(owner));
        UUID[] id = new UUID[1];
        int[] sends = new int[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        panel.network() != null && panel.network().patterns().providerCount() > 0, "set up"))
                .thenExecute(() -> id[0] = submit(helper)).thenIdle(100).thenExecute(() -> {
                    helper.assertValueEqual(panel.worker().rowSends(), 0, "nobody sees it, nothing sent");
                    DisplayViewers.watch(helper.getLevel(), owner, ChunkPos.asLong(panel.getBlockPos()));
                }).thenIdle(15).thenExecute(() -> {
                    sends[0] = panel.worker().rowSends();
                    helper.assertTrue(sends[0] > 0, "a viewer gets the rows");
                    JobQueue.cancel(helper.getLevel(), id[0]);
                }).thenIdle(15)
                .thenExecute(() -> helper.assertTrue(panel.worker().rowSends() > sends[0],
                        "the viewer gets the rows within the refresh interval when the job ends"))
                .thenExecute(
                        () -> DisplayViewers.unwatch(helper.getLevel(), owner, ChunkPos.asLong(panel.getBlockPos())))
                .thenSucceed();
    }

    private static String key(Component component) {
        return component.getContents() instanceof TranslatableContents contents ? contents.getKey() : "";
    }
}
