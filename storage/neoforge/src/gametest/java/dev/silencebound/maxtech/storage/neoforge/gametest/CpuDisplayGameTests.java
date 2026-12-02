package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.display.RowFeed;
import dev.silencebound.maxtech.storage.display.ScreenRows;
import dev.silencebound.maxtech.storage.display.ScreenWorker;
import dev.silencebound.maxtech.storage.display.crafting.CpuFeed;
import dev.silencebound.maxtech.storage.display.crafting.CraftingTexts;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The crafting CPUs display source on a real network: an idle CPU reads "idle", the same CPU with a job shows the item
 * and its crafts, and the list mode names no step while nothing is in a machine. A powered controller at x = 1, a test
 * storage device at x = 2, a pattern host at x = 3 and a tier-1 CPU core at x = 4.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class CpuDisplayGameTests {
    private static final String NAME = "cpu_display_rows";
    private static final StoredKey<ItemKey> PLANKS = StorageKeys.of(ItemKey.of(Items.OAK_PLANKS));
    private static final StoredKey<ItemKey> STICK = StorageKeys.of(ItemKey.of(Items.STICK));
    private static final CraftingPattern STICKS = new CraftingPattern(CraftingPattern.Kind.CRAFTING,
            List.of(in(Items.OAK_PLANKS, 2)), List.of(new PatternOutput(STICK, 4, 1f)), Optional.empty(),
            Optional.empty());

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        CraftingTestContent.init();
        StorageTests.function(NAME, StorageTestEnvironment.clearing(CpuDisplayGameTests::rows));
    }

    private CpuDisplayGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("cpu_display"),
                StorageTestEnvironment.plain());
        StorageTests.test(event, environment, NAME, MaxtechStorage.id("empty_16x12x16"), 300);
    }

    private static PatternInput in(Item item, long amount) {
        return new PatternInput(new PatternIngredient.Exact(StorageKeys.of(ItemKey.of(item))), amount, Optional.empty(),
                false);
    }

    private static final RowFeed.Screen NO_SCREEN = new RowFeed.Screen() {
        @Override
        public ScreenWorker.Host host() {
            throw new UnsupportedOperationException("the CPU feed reads no settings");
        }

        @Override
        public void rowsChanged() {
        }

        @Override
        public void workDue() {
        }
    };

    private static String key(ScreenRows.Row row, boolean note) {
        var component = note ? row.note() : row.text();
        return component.getContents() instanceof TranslatableContents translatable ? translatable.getKey() : "";
    }

    private static void rows(GameTestHelper helper) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        BlockPos hostPos = NetworkGameTests.at(3);
        helper.setBlock(hostPos, CraftingTestContent.HOST.get());
        CraftingTestContent.Host host = GameTestHelpers.getBlockEntity(helper, hostPos, CraftingTestContent.Host.class);
        host.setPatterns(List.of(STICKS));
        BlockPos cpu = NetworkGameTests.at(4);
        helper.setBlock(cpu, CpuContent.CORE_1.get());
        helper.startSequence().thenWaitUntil(() -> {
            if (GameTestHelpers.getBlockEntity(helper, cpu, CpuCoreBlockEntity.class).network() == null
                    || host.network() == null) {
                throw new GameTestAssertException("not in a network yet");
            }
        }).thenExecute(() -> {
            NetworkState network = host.network();
            if (network == null) {
                throw new GameTestAssertException("the pattern host is in no network");
            }
            long now = helper.getLevel().getGameTime();
            CpuFeed lines = new CpuFeed(NO_SCREEN, false);
            CpuFeed list = new CpuFeed(NO_SCREEN, true);
            ScreenRows idle = lines.rows(network, now);
            helper.assertValueEqual(idle.rows().size(), 1, "one CPU row");
            helper.assertValueEqual(key(idle.rows().getFirst(), true), CraftingTexts.CPU_IDLE, "idle note");
            helper.assertValueEqual(key(list.rows(network, now).rows().getFirst(), false), CraftingTexts.CPU_LIST_NONE,
                    "no step running");
            NetworkGameTests.insert(network, PLANKS, 8);
            CraftingPlanner.Result plan = CraftingPlanner.planNow(network, STICK, 16);
            JobQueue.Submission sent = JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                    JobQueue.Request.player(UUID.randomUUID()));
            CraftingJob job = sent.job().orElseThrow(() -> new GameTestAssertException("refused: " + sent.refusal()));
            ScreenRows busy = lines.rows(network, helper.getLevel().getGameTime());
            ScreenRows.Row row = busy.rows().getFirst();
            helper.assertValueEqual(row.text().getString(), "Stick x16", "the item the CPU makes");
            helper.assertTrue(key(row, true).startsWith(CraftingTexts.CPU_COUNT), "crafts note: " + key(row, true));
            helper.assertTrue(row.icon().isPresent(), "item icon");
            helper.assertTrue(JobQueue.cancel(helper.getLevel(), job.id()), "cleaned up");
        }).thenSucceed();
    }
}
