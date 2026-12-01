package dev.silencebound.maxtech.lib.neoforge.gametest.perf;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.research.Gate;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchData;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.research.ResearchTrees;
import dev.silencebound.maxtech.lib.api.research.Waiters;
import dev.silencebound.maxtech.lib.api.security.Owned;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.neoforge.api.perf.PerfBudget;
import dev.silencebound.maxtech.lib.neoforge.gametest.LibGameTests;
import dev.silencebound.maxtech.lib.neoforge.gametest.ResearchGameTests;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryHelper;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.slf4j.Logger;

/**
 * Research gates at server scale on the test tree of {@link ResearchGameTests}: {@value #CHECKS} gate checks for the
 * machines of {@value #TEAMS} teams, half of which have the unlock, and one completion that wakes the right
 * {@value #WAITERS_PER_TEAM} of {@value #WAITERS} waiting machines. Each reports the median of {@value #ROUNDS} rounds.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class ResearchPerfGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String GATE = "perf_research_gate";
    private static final String WAKE = GATE + "_wake";
    private static final int TEAMS = 50;
    private static final int CHECKS = 10_000;
    private static final int WAITERS = 1_000;
    private static final int WAITERS_PER_TEAM = WAITERS / TEAMS;
    private static final int ROUNDS = 5;
    /** Median of 10,000 owner checks: per check one owner-to-team map read and a bit test, no allocation. */
    private static final long GATE_BUDGET_NANOS = 2_000_000;
    /** Median completion that wakes 20 of 1,000 waiting machines: one team lookup per waiting machine. */
    private static final long WAKE_BUDGET_NANOS = 2_000_000;

    private static final RegistryHelper.Registrar<Consumer<GameTestHelper>> FUNCTIONS = Platform.get().registry()
            .registrar(MaxtechLib.MOD_ID, GameTestRegistries.TEST_FUNCTION);

    static {
        PerfEnvironment.init();
        FUNCTIONS.register(GATE, () -> ResearchPerfGameTests::gate);
    }

    private ResearchPerfGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        ResourceLocation id = MaxtechLib.id(GATE);
        event.registerTest(id,
                new FunctionGameTestInstance(ResourceKey.create(GameTestRegistries.TEST_FUNCTION, id),
                        new TestData<>(event.registerEnvironment(id, new PerfEnvironment()),
                                LibGameTests.EMPTY_STRUCTURE, 100, 0, true)));
    }

    private static void gate(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ResearchData data = Research.data(level.getServer(), ResearchGameTests.TREE);
        Gate alpha = ResearchTrees.gate(ResearchGameTests.TREE, ResearchGameTests.ALPHA);
        Gate beta = ResearchTrees.gate(ResearchGameTests.TREE, ResearchGameTests.BETA);
        OwnerRecord[] owners = new OwnerRecord[TEAMS];
        for (int i = 0; i < TEAMS; i++) {
            owners[i] = new OwnerRecord(UUID.randomUUID(), "", List.of(), true);
            if (i % 2 == 0) {
                Research.grant(data.stateOf(owners[i].owner()), ResearchGameTests.ALPHA_ENTRY);
            }
            alpha.test(level, owners[i]);
        }

        PerfBudget.measureUnder(helper, GATE, GATE_BUDGET_NANOS, () -> {
            long[] rounds = new long[ROUNDS];
            int open = 0;
            for (int r = 0; r < ROUNDS; r++) {
                open = 0;
                long start = System.nanoTime();
                for (int i = 0; i < CHECKS; i++) {
                    if (alpha.test(level, owners[i % TEAMS])) {
                        open++;
                    }
                }
                rounds[r] = System.nanoTime() - start;
            }
            helper.assertValueEqual(open, CHECKS / 2, "half the teams have the unlock");
            long median = median(rounds);
            LOGGER.info("{}: {} checks over {} teams, median {} ms (budget {} ms)", GATE, CHECKS, TEAMS, millis(median),
                    millis(GATE_BUDGET_NANOS));
            return median;
        }, median -> CHECKS + " gate checks take " + millis(median) + " ms, over the " + millis(GATE_BUDGET_NANOS)
                + " ms budget");

        Owned[] machines = new Owned[WAITERS];
        for (int i = 0; i < WAITERS; i++) {
            OwnerRecord owner = owners[i % TEAMS];
            machines[i] = () -> owner;
        }
        ResearchState team = data.stateOf(owners[0].owner());
        int[] woken = new int[1];
        Runnable wake = () -> woken[0]++;
        try {
            PerfBudget.measureUnder(helper, WAKE, WAKE_BUDGET_NANOS, () -> {
                long[] rounds = new long[ROUNDS];
                for (int r = 0; r < ROUNDS; r++) {
                    Research.revoke(team, ResearchGameTests.BETA_ENTRY);
                    for (Owned machine : machines) {
                        Waiters.add(beta, machine, wake);
                    }
                    woken[0] = 0;
                    long start = System.nanoTime();
                    Research.grant(team, ResearchGameTests.BETA_ENTRY);
                    rounds[r] = System.nanoTime() - start;
                    helper.assertValueEqual(woken[0], WAITERS_PER_TEAM, "only the team's machines wake");
                    helper.assertValueEqual(Waiters.count(), WAITERS - WAITERS_PER_TEAM, "the others wait on");
                    for (Owned machine : machines) {
                        Waiters.remove(beta, machine);
                    }
                }
                long median = median(rounds);
                LOGGER.info("{}: completion with {} waiters, median {} ms (budget {} ms)", WAKE, WAITERS,
                        millis(median), millis(WAKE_BUDGET_NANOS));
                return median;
            }, median -> "A completion with " + WAITERS + " waiters takes " + millis(median) + " ms, over the "
                    + millis(WAKE_BUDGET_NANOS) + " ms budget");
        } finally {
            for (Owned machine : machines) {
                Waiters.remove(beta, machine);
            }
        }
        helper.succeed();
    }

    private static long median(long[] rounds) {
        long[] sorted = rounds.clone();
        Arrays.sort(sorted);
        return sorted[sorted.length / 2];
    }

    private static String millis(long nanos) {
        return String.format(Locale.ROOT, "%.3f", nanos / 1_000_000.0);
    }
}
