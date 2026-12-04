package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.quest.QuestProgress;
import dev.silencebound.maxtech.storage.research.StorageResearch;
import dev.silencebound.maxtech.storage.logic.controller.TeamBudget;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * What FTB Quests' tasks hear from Storage ({@link QuestProgress}), through a stand-in sink, since FTB Quests is not on
 * the test classpath: a tracked resource stored in a team's network reaches the sink with the team's total, further
 * changes within a second reach it once, an untracked resource never does; a research completion reaches it with the
 * team, tree and entry. Each test installs the sink for the whole level, so each runs in a batch of its own.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class QuestProgressGameTests {
    private static final String[] NAMES = {"quest_stock_coalesced", "quest_research_completed"};
    private static final StoredKey<ItemKey> STONE = StorageKeys.of(ItemKey.of(Items.STONE));
    private static final StoredKey<ItemKey> DIRT = StorageKeys.of(ItemKey.of(Items.DIRT));

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register(NAMES[0], QuestProgressGameTests::stockCoalesced);
        register(NAMES[1], QuestProgressGameTests::researchCompleted);
    }

    private QuestProgressGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        for (String name : NAMES) {
            StorageTests.test(event, event.registerEnvironment(MaxtechStorage.id(name), StorageTestEnvironment.plain()),
                    name, MaxtechStorage.id("empty_16x12x16"), 200);
        }
    }

    /** The stand-in for FTB Quests: records what reaches it for one team, with the game time. */
    private static final class Recorder implements QuestProgress.Sink {
        final UUID team;
        final List<String> stock = new ArrayList<>();
        final List<Long> times = new ArrayList<>();
        final List<String> research = new ArrayList<>();

        Recorder(UUID team) {
            this.team = team;
        }

        @Override
        public void stockChanged(MinecraftServer server, UUID changed, StoredKey<?> key, long total) {
            if (changed.equals(team)) {
                stock.add(key.key() + " " + total);
                times.add(server.overworld().getGameTime());
            }
        }

        @Override
        public void researchCompleted(UUID completed, ResourceLocation tree, ResourceLocation entry) {
            if (completed.equals(team)) {
                research.add(tree + " " + entry);
            }
        }
    }

    private static NetworkState network(GameTestHelper helper) {
        NetworkState network = NetworkGameTests.network(helper, NetworkGameTests.at(2));
        if (network == null) {
            throw new GameTestAssertException("no network yet");
        }
        return network;
    }

    /**
     * Stone stored in an owned network reaches the sink with the team's total at once; five more stores over the next
     * ticks reach it once, a second after the first; dirt, which no task tracks, never does.
     */
    private static void stockCoalesced(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "quest_owner");
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 1_000_000);
        NetworkGameTests.controllerEntity(helper, controller).setOwner(OwnerRecord.of(owner));
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        UUID team = TeamBudget.teamOf(owner.getUUID());
        Recorder sink = new Recorder(team);
        QuestProgress.setSink(sink);
        QuestProgress.track(STONE);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(network(helper).capTeam(), team, "the owner's team"))
                .thenExecute(() -> NetworkGameTests.insert(network(helper), STONE, 10))
                .thenWaitUntil(() -> helper.assertValueEqual(sink.stock, List.of(STONE.key() + " 10"), "first change"))
                .thenExecute(() -> NetworkGameTests.insert(network(helper), STONE, 1)).thenIdle(1)
                .thenExecute(() -> NetworkGameTests.insert(network(helper), STONE, 1)).thenIdle(1)
                .thenExecute(() -> NetworkGameTests.insert(network(helper), STONE, 1)).thenIdle(1).thenExecute(() -> {
                    NetworkGameTests.insert(network(helper), STONE, 2);
                    NetworkGameTests.insert(network(helper), DIRT, 64);
                }).thenIdle(30).thenExecute(() -> {
                    helper.assertValueEqual(sink.stock, List.of(STONE.key() + " 10", STONE.key() + " 15"),
                            "the later changes once, with the new total");
                    long gap = sink.times.get(1) - sink.times.get(0);
                    helper.assertTrue(gap >= QuestProgress.INTERVAL, "a second apart, was " + gap + " ticks");
                    helper.assertValueEqual(QuestProgress.count(helper.getLevel().getServer(), team, STONE), 15L,
                            "the team's count");
                }).thenSucceed();
    }

    /** Granting research to the owner's team reaches the sink once with the tree and the entry. */
    private static void researchCompleted(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "quest_researcher");
        UUID team = TeamBudget.teamOf(owner.getUUID());
        Recorder sink = new Recorder(team);
        QuestProgress.setSink(sink);
        ResourceLocation entry = MaxtechStorage.id("holo_displays");
        helper.assertValueEqual(Research.grant(StorageResearch.team(owner), entry), Research.Result.DONE, "granted");
        Research.grant(StorageResearch.team(owner), entry);
        helper.assertValueEqual(sink.research, List.of(StorageResearch.TREE.id() + " " + entry), "heard once");
        helper.assertTrue(Objects.equals(sink.stock, List.of()), "no stock marks");
        helper.succeed();
    }
}
