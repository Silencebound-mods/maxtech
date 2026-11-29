package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import dev.silencebound.maxtech.lib.neoforge.api.perf.PerfBudget;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryHelper;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.creative.CreativeEnergyContent;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate;
import dev.silencebound.maxtech.storage.display.template.TemplateReader;
import dev.silencebound.maxtech.storage.display.template.Templates;
import dev.silencebound.maxtech.storage.network.NetworkState;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.core.registries.Registries;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import org.slf4j.Logger;

/**
 * A custom display's template with the most placeholders (32: counts, tags, rates, the top items, bytes, power, time
 * left, jobs, alarms) read on a network holding 20,000 kinds (PRD 8.1). A read happens on the display's cadence only
 * while someone sees it; its cost is the counts index, the shared top pass and a few stats, never a walk of its own.
 * That unseen custom displays do nothing is checked in {@link DisplayPerfGameTests} next to the other unseen screens.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class DisplayTemplatePerfGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String NAME = "perf_display_template_placeholders";
    /** The test device holds 100,000 items, so each kind is one item. */
    private static final int KINDS = 20_000;
    private static final int ROUNDS = 21;
    /** The median read, including the top list's pass over 20,000 kinds (itself budgeted at 1 ms). */
    private static final long BUDGET_NANOS = 1_000_000;
    private static final StackKey COBBLE = ItemKey.of(Items.COBBLESTONE);
    /** 32 placeholders, the default limit. */
    static final String TEMPLATE = """
            {cyan}Stock{/}{right}{bytes percent}%
            Cobble{right}{count cobblestone} {rate cobblestone 5m}
            Stone{right}{count stone} {rate stone 1m} {count glass} {count #c:ingots}
            Dirt{right}{count dirt} {rate #logs 30s}
            Iron{right}{count iron_ingot} {count gold_ingot} {count diamond} {count oak_log} {count sand}
            Planks{right}{count #planks} {count #logs} {count #wool} {rate #planks 10m}
            {top 1} {top 2} {top 3} {top 4}
            {bytes used} {bytes free} {power stored} {power in} {power out}
            {eta full} {eta empty} {jobs running} {job cobblestone progress} {alarms count}""";

    private static final RegistryHelper.Registrar<Consumer<GameTestHelper>> FUNCTIONS = Platform.get().registry()
            .registrar(MaxtechStorage.MOD_ID,
                    dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        FUNCTIONS.register(NAME, () -> StorageTestEnvironment.clearing(DisplayTemplatePerfGameTests::placeholders));
    }

    private DisplayTemplatePerfGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        ResourceLocation id = MaxtechStorage.id(NAME);
        event.registerTest(id,
                new FunctionGameTestInstance(
                        ResourceKey.create(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                                id),
                        new TestData<>(event.registerEnvironment(id, StorageTestEnvironment.plain()),
                                StorageTests.SMALL, 600, 0, true)));
    }

    private static void placeholders(GameTestHelper helper) {
        helper.setBlock(NetworkGameTests.at(1), CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get());
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        helper.startSequence().thenWaitUntil(() -> NetworkGameTests.state(helper, NetworkGameTests.at(2)))
                .thenExecute(() -> {
                    NetworkState network = NetworkGameTests.state(helper, NetworkGameTests.at(2));
                    for (int i = 0; i < KINDS; i++) {
                        NetworkGameTests.insert(network, CellGameTests.named("perf " + i), 1);
                    }
                    DisplayTemplate template = Templates.parse(TEMPLATE);
                    helper.assertTrue(template.ok(), "the template: " + template.problems());
                    helper.assertValueEqual(template.slots().size(), 32, "placeholders");
                    List<TagKey<Item>> tags = new ArrayList<>();
                    TemplateReader reader = new TemplateReader(template, new TemplateReader.Wiring() {
                        @Override
                        public void listen(StackKey key) {
                        }

                        @Override
                        public int tag(TagKey<Item> tag) {
                            if (!tags.contains(tag)) {
                                tags.add(tag);
                            }
                            return tags.indexOf(tag);
                        }
                    });
                    long[] totals = new long[tags.size()];
                    PerfBudget.measureUnder(helper, NAME, BUDGET_NANOS, () -> {
                        long[] times = new long[ROUNDS];
                        long now = 100_000;
                        for (int round = 0; round < ROUNDS; round++) {
                            // A change and a refresh interval each round, so every read makes the top list's pass.
                            NetworkGameTests.insert(network, COBBLE, 1 + round);
                            now += 40;
                            long start = System.nanoTime();
                            reader.read(network, totals, now, 40);
                            times[round] = System.nanoTime() - start;
                        }
                        Arrays.sort(times);
                        long median = times[ROUNDS / 2];
                        LOGGER.info("{}: 32 placeholders on {} kinds, a read takes {} ms (median of {}, budget {} ms).",
                                NAME, KINDS, millis(median), ROUNDS, millis(BUDGET_NANOS));
                        return median;
                    }, median -> "A template read on " + KINDS + " kinds takes " + millis(median) + " ms, over the "
                            + millis(BUDGET_NANOS) + " ms budget");
                    helper.assertValueEqual(reader.values()[1], network.contents().amount(COBBLE),
                            "the cobblestone count");
                }).thenSucceed();
    }

    private static String millis(long nanos) {
        return String.format(Locale.ROOT, "%.4f", nanos / 1_000_000.0);
    }
}
