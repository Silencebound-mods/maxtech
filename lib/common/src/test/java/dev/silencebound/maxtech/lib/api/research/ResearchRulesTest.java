package dev.silencebound.maxtech.lib.api.research;

import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.A;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.ACTION;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.B;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.LOCKED;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.OFF;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.RUNS;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.START;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** Completion and availability rules: requires, any_of, counters, points, tokens, disabled entries and the off mode. */
class ResearchRulesTest {
    private static final UUID ALICE = UUID.fromString("a0a0a0a0-0000-4000-8000-00000000000a");

    private final ResearchTestTree tree = new ResearchTestTree();
    private final ResearchState team = tree.data.stateOf(ALICE);

    @Test
    void startEntriesAreCompleteAndOthersWaitForTheirRequirements() {
        assertTrue(tree.complete(team, START));
        assertFalse(tree.complete(team, A));
        assertTrue(Research.isAvailable(team, tree.entry(A)));
        assertFalse(Research.isAvailable(team, tree.entry(B)), "b requires a");
    }

    @Test
    void aCounterCompletesOnlyAvailableEntriesAndCompletionCascades() {
        Research.count(team, "stored", 9);
        assertFalse(tree.complete(team, A), "below the target");
        // 25 meets b's 20 too, but b is not available until a completes; completing a then checks b.
        Research.count(team, "stored", 16);
        assertTrue(tree.complete(team, A));
        assertTrue(tree.complete(team, B), "a's completion checks its dependants");
    }

    @Test
    void aRequirementBlocksAnEntryWhoseCounterIsMet() {
        Research.count(team, "runs", 5);
        assertTrue(tree.complete(team, RUNS));
        assertFalse(tree.complete(team, LOCKED), "locked requires action");
        Research.addToken(team);
        assertEquals(Research.Result.REQUIRES_OTHERS, Research.useToken(team, ACTION), "action requires a");
        assertEquals(1, team.tokens(), "a refused action spends nothing");
        team.points = 5;
        Research.spendPoints(team, A);
        Research.complete(team, ACTION, new ResearchTestTree.Puzzle("x"));
        assertTrue(tree.complete(team, LOCKED), "completing action checks locked's met counter");
    }

    @Test
    void anyOneOptionCompletes() {
        assertEquals(Research.Result.NOT_ENOUGH, Research.spendPoints(team, A));
        team.points = 7;
        assertEquals(Research.Result.DONE, Research.spendPoints(team, A), "the points option of a");
        assertTrue(tree.complete(team, A));
        assertEquals(2, team.points());
        assertEquals(Research.Result.ALREADY_COMPLETE, Research.spendPoints(team, A));
        assertEquals(Research.Result.NO_SUCH_OPTION, Research.spendPoints(team, B), "b has no points option");
        assertEquals(Research.Result.NO_SUCH_OPTION, Research.complete(team, ACTION, new ResearchTestTree.Puzzle("y")));
        assertEquals(Research.Result.DONE, Research.complete(team, ACTION, new ResearchTestTree.Puzzle("x")));
        assertTrue(tree.complete(team, ACTION));
    }

    @Test
    void aDisabledEntryIsDroppedAndItsRequirementIgnored() {
        assertTrue(tree.index.entry(OFF).isEmpty());
        Research.addToken(team);
        assertEquals(Research.Result.UNKNOWN_ENTRY, Research.useToken(team, OFF));
        team.points = 5;
        Research.spendPoints(team, A);
        assertTrue(Research.isAvailable(team, tree.entry(ACTION)), "action requires a and the disabled off");
    }

    @Test
    void aHighestCounterKeepsTheHighestValue() {
        Research.count(team, "runs", 2);
        Research.count(team, "runs", 1);
        assertEquals(2, team.counter("runs"));
        assertFalse(tree.complete(team, RUNS));
        Research.count(team, "runs", 3);
        assertTrue(tree.complete(team, RUNS));
    }

    @Test
    void pointsPayOutTokens() {
        List<ResearchState> earned = new ArrayList<>();
        Research.addListener(tree.spec, new ResearchListener() {
            @Override
            public void completed(ResearchState state, ResearchTree.Entry entry) {
            }

            @Override
            public void tokenEarned(ResearchState state) {
                earned.add(state);
            }
        });
        Research.addPoints(team, 25);
        assertEquals(25, team.points());
        assertEquals(2, team.tokens());
        assertEquals(5, team.tokenProgress());
        assertEquals(2, earned.size());
        assertEquals(Research.Result.DONE, Research.useToken(team, A));
        assertEquals(1, team.tokens());
    }

    @Test
    void listenersHearEveryCompletion() {
        List<ResourceLocation> heard = new ArrayList<>();
        Research.addListener(tree.spec, (state, entry) -> heard.add(entry.id()));
        Research.count(team, "stored", 30);
        assertEquals(List.of(A, B), heard);
    }

    @Test
    void aDeclaredCounterNoOptionReadsIsKept() {
        ResearchTestTree declared = ResearchTestTree.declaring("cycles");
        ResearchState state = declared.data.stateOf(ALICE);
        Research.count(state, "cycles", 4);
        Research.count(state, "cycles", 3);
        assertEquals(7, state.counter("cycles"), "a declared counter adds up");
        Research.count(state, "mobs", 2);
        assertEquals(0, state.counter("mobs"), "undeclared and unread");
        Research.count(team, "cycles", 4);
        assertEquals(0, team.counter("cycles"), "the tree without the declaration ignores it");
    }

    @Test
    void aDeclaredCounterAnOptionReadsBehavesAsBefore() {
        ResearchTestTree declared = ResearchTestTree.declaring("runs");
        ResearchState state = declared.data.stateOf(ALICE);
        Research.count(state, "runs", 2);
        Research.count(state, "runs", 1);
        assertEquals(2, state.counter("runs"), "the option's highest wins over the declaration's sum");
    }

    @Test
    void anEmptyCounterNameIsRejected() {
        TreeSpec.Builder builder = TreeSpec.builder(ResourceLocation.fromNamespaceAndPath("test", "empty_counter"));
        assertThrows(IllegalArgumentException.class, () -> builder.counter(""));
    }

    @Test
    void aCounterDeclaredTwiceIsListedOnce() {
        ResearchTestTree declared = ResearchTestTree.declaring("cycles", "cycles");
        assertEquals(List.of("cycles"), declared.spec.counters());
    }

    @Test
    void offCountsNothingForDeclaredCounters() {
        ResearchTestTree declared = ResearchTestTree.declaring("cycles");
        declared.mode = ResearchMode.OFF;
        ResearchState state = declared.data.stateOf(ALICE);
        Research.count(state, "cycles", 5);
        assertEquals(0, state.counter("cycles"));
    }

    @Test
    void offCountsNothingAndRefusesActions() {
        tree.mode = ResearchMode.OFF;
        Research.count(team, "stored", 30);
        Research.addPoints(team, 30);
        assertEquals(0, team.counter("stored"));
        assertEquals(0, team.points());
        assertEquals(Research.Result.OFF, Research.useToken(team, A));
    }

    @Test
    void seenSetsRecordFirstSightings() {
        ResourceLocation iron = ResourceLocation.withDefaultNamespace("iron_ingot");
        assertTrue(Research.see(team, "items", iron));
        assertFalse(Research.see(team, "items", iron));
        assertEquals(1, team.seen("items").size());
        assertTrue(team.seen("fluids").isEmpty());
    }

    @Test
    void entriesReadFromJsonWithTheTreesOptionTypes() {
        String json = """
                {"branch": "memory", "tier": 2, "requires": ["test:a"],
                 "any_of": [{"type": "task", "counter": "stored", "count": 4}, {"type": "points", "cost": 3}],
                 "unlocks": ["test:alpha"], "enabled": false}
                """;
        ResearchEntry entry = tree.spec.entryCodec().parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
        assertEquals(List.of(new ResearchTestTree.Task("stored", 4, false), new PointsOption(3)), entry.anyOf());
        assertFalse(entry.enabled());
        assertEquals("", entry.tab());
        String unknown = """
                {"branch": "memory", "any_of": [{"type": "experiment"}]}
                """;
        assertTrue(tree.spec.entryCodec().parse(JsonOps.INSTANCE, JsonParser.parseString(unknown)).isError());
    }
}
