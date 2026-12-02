package dev.silencebound.maxtech.lib.api.research;

import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.A;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.ALPHA;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.B;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.id;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.team.TeamSource;
import dev.silencebound.maxtech.lib.api.team.Teams;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Legacy research progress (a mod's own save before its tree moved to Lib) goes to each member's Lib team the first
 * time the member is looked up, survives a save before that, merges when two legacy teams reach one Lib team, and
 * applies the tree's renames and gated entries.
 */
class LegacyImportTest {
    private static final UUID ANCHOR = UUID.fromString("a0a0a0a0-0000-4000-8000-00000000000a");
    private static final UUID MEMBER = UUID.fromString("b0b0b0b0-0000-4000-8000-00000000000b");
    private static final UUID OTHER = UUID.fromString("c0c0c0c0-0000-4000-8000-00000000000c");
    private static final UUID SHARED = UUID.fromString("d0d0d0d0-0000-4000-8000-00000000000d");
    private static final ResourceLocation ITEMS = ResourceLocation.withDefaultNamespace("iron_ingot");

    private final Map<UUID, UUID> fakeTeams = new HashMap<>();
    private final TeamSource source = player -> Optional.ofNullable(fakeTeams.get(player));

    @BeforeEach
    void register() {
        Teams.register(source);
    }

    @AfterEach
    void unregister() {
        Teams.unregister(source);
    }

    private static LegacyImport.Team team(UUID anchor, long created, Set<UUID> members, List<ResourceLocation> done,
            long points, int tokens) {
        return new LegacyImport.Team(anchor, created, members, done, Map.of("stored", 12L), points, 4, tokens,
                Map.of("items", List.of(ITEMS)));
    }

    @Test
    void aMemberBringsTheTeamsProgressWhenLookedUp() {
        ResearchTestTree tree = new ResearchTestTree();
        tree.data.importLegacy(List.of(team(ANCHOR, 0, Set.of(ANCHOR, MEMBER), List.of(A), 30, 2)));
        assertEquals(1, tree.data.legacyWaiting());
        assertTrue(tree.data.teams().isEmpty(), "nothing goes to a team before a member is looked up");

        ResearchState anchor = tree.data.stateOf(ANCHOR);
        assertTrue(tree.complete(anchor, A), "the legacy entry");
        assertTrue(ResearchTrees.gate(tree.spec, ALPHA).test(anchor), "its unlock");
        assertEquals(30, anchor.points());
        assertEquals(2, anchor.tokens());
        assertEquals(4, anchor.tokenProgress());
        assertEquals(12, anchor.counter("stored"));
        assertEquals(Set.of(ITEMS), anchor.seen("items"));
        assertEquals(1, tree.data.legacyWaiting(), "the member was not looked up yet");

        ResearchState member = tree.data.stateOf(MEMBER);
        assertTrue(tree.complete(member, A), "a member alone now also gets the progress");
        assertEquals(30, member.points());
        assertEquals(0, tree.data.legacyWaiting(), "every member was looked up");
        assertEquals(30, anchor.points(), "the anchor's team took it once");
    }

    @Test
    void membersOnOneLibTeamShareOneCopy() {
        ResearchTestTree tree = new ResearchTestTree();
        fakeTeams.put(ANCHOR, SHARED);
        fakeTeams.put(MEMBER, SHARED);
        tree.data.importLegacy(List.of(team(ANCHOR, 0, Set.of(ANCHOR, MEMBER), List.of(A), 30, 2)));
        ResearchState first = tree.data.stateOf(MEMBER);
        ResearchState second = tree.data.stateOf(ANCHOR);
        assertSame(first, second);
        assertEquals(30, first.points(), "not taken twice");
        assertEquals(2, first.tokens());
    }

    @Test
    void twoLegacyTeamsOnOneLibTeamMerge() {
        ResearchTestTree tree = new ResearchTestTree();
        fakeTeams.put(ANCHOR, SHARED);
        fakeTeams.put(OTHER, SHARED);
        tree.data.importLegacy(List.of(team(ANCHOR, 0, Set.of(ANCHOR), List.of(A), 30, 2),
                new LegacyImport.Team(OTHER, 1, Set.of(OTHER), List.of(id("elsewhere")), Map.of("stored", 40L), 5, 1, 1,
                        Map.of("items", List.of(ResourceLocation.withDefaultNamespace("stone"))))));
        ResearchState team = tree.data.stateOf(ANCHOR);
        tree.data.stateOf(OTHER);
        assertEquals(Set.of(A, id("elsewhere")), team.completed(), "entries united");
        assertEquals(40, team.counter("stored"), "the higher counter");
        assertEquals(35, team.points(), "points added");
        assertEquals(3, team.tokens(), "tokens added");
        assertEquals(Set.of(ITEMS, ResourceLocation.withDefaultNamespace("stone")), team.seen("items"));
    }

    @Test
    void aPlayerTakesTheTeamTheOldSaveGaveThem() {
        ResearchTestTree tree = new ResearchTestTree();
        // The member anchored a team of their own once, then joined the other: the old save counted them there.
        tree.data.importLegacy(List.of(team(MEMBER, 0, Set.of(MEMBER), List.of(), 1, 0),
                team(ANCHOR, 1, Set.of(ANCHOR, MEMBER), List.of(A), 30, 0)));
        ResearchState member = tree.data.stateOf(MEMBER);
        assertEquals(30, member.points(), "the team listing them as a member");
        assertEquals(1, tree.data.legacyWaiting(), "their old own team needs no one else");
        tree.data.stateOf(ANCHOR);
        assertEquals(0, tree.data.legacyWaiting());
    }

    @Test
    void waitingTeamsSurviveASave() {
        ResearchTestTree tree = new ResearchTestTree();
        tree.data.importLegacy(List.of(team(ANCHOR, 0, Set.of(ANCHOR, MEMBER), List.of(A), 30, 2)));
        tree.data.stateOf(ANCHOR);
        assertTrue(tree.data.isDirty());
        ResearchData loaded = load(tree.spec, save(tree.spec, tree.data));
        assertEquals(1, loaded.legacyWaiting(), "the member still waits");
        loaded.index(tree.index);
        ResearchState member = loaded.stateOf(MEMBER);
        assertEquals(30, member.points());
        assertEquals(30, loaded.stateOf(ANCHOR).points(), "the anchor's team is not given it again");
        assertEquals(0, loaded.legacyWaiting());
    }

    @Test
    void aSharedTeamTakesItOnceAcrossASave() {
        ResearchTestTree tree = new ResearchTestTree();
        fakeTeams.put(ANCHOR, SHARED);
        fakeTeams.put(MEMBER, SHARED);
        tree.data.importLegacy(List.of(team(ANCHOR, 0, Set.of(ANCHOR, MEMBER), List.of(A), 30, 2)));
        assertEquals(30, tree.data.stateOf(ANCHOR).points());
        ResearchData loaded = load(tree.spec, save(tree.spec, tree.data));
        loaded.index(tree.index);
        assertEquals(1, loaded.legacyWaiting(), "the member still waits");
        ResearchState team = loaded.stateOf(MEMBER);
        assertEquals(30, team.points(), "the shared team took it before the save");
        assertEquals(2, team.tokens());
        assertEquals(0, loaded.legacyWaiting());
    }

    @Test
    void aFailedImportIsTriedAgainOnTheNextLoad() {
        ResearchTestTree tree = new ResearchTestTree();
        ResearchData fresh = ResearchData.fresh(tree.spec);
        assertTrue(fresh.takeImport());
        ResearchTrees.importLegacy(tree.spec, fresh, () -> {
            throw new IllegalStateException("broken old save");
        });
        assertEquals(0, fresh.legacyWaiting(), "nothing imported");
        assertTrue(fresh.isDirty(), "the pending import is saved");

        ResearchData second = load(tree.spec, save(tree.spec, fresh));
        assertTrue(second.takeImport(), "the next load tries again");
        ResearchTrees.importLegacy(tree.spec, second,
                () -> List.of(team(ANCHOR, 0, Set.of(ANCHOR), List.of(A), 30, 2)));
        assertEquals(1, second.legacyWaiting(), "imported this time");

        ResearchData third = load(tree.spec, save(tree.spec, second));
        assertFalse(third.takeImport(), "done once it worked");
        assertEquals(1, third.legacyWaiting());
    }

    @Test
    void renamesAndGatedEntriesApply() {
        ResourceLocation old = id("old_a");
        ResearchTestTree tree = new ResearchTestTree(
                TreeSpec.builder(ResourceLocation.fromNamespaceAndPath("test", "legacy_renames")).rename(old, A)
                        .gated(B, id("x")));
        tree.data.importLegacy(List.of(team(ANCHOR, 0, Set.of(ANCHOR), List.of(old, B), 0, 0)));
        ResearchState team = tree.data.stateOf(ANCHOR);
        assertTrue(team.completed(A), "old_a counts as a");
        assertFalse(team.completed(B), "b without its new prerequisite");
        assertEquals(1, team.tokens(), "b came back as a token");
    }

    @Test
    void onlyAFreshWorldOrAFailedImportImports() {
        ResearchTestTree tree = new ResearchTestTree();
        assertFalse(tree.data.takeImport(), "data a test made is no new world");
        ResearchData fresh = ResearchData.fresh(tree.spec);
        assertTrue(fresh.takeImport());
        assertFalse(fresh.takeImport(), "once only");
        assertFalse(load(tree.spec, save(tree.spec, fresh)).takeImport(), "loaded data is no new world");
        fresh.importFailed(true);
        assertTrue(load(tree.spec, save(tree.spec, fresh)).takeImport(), "a failed import is tried again");
    }

    private static Tag save(TreeSpec spec, ResearchData data) {
        return spec.savedDataType().codec().encodeStart(NbtOps.INSTANCE, data).getOrThrow();
    }

    private static ResearchData load(TreeSpec spec, Tag tag) {
        return spec.savedDataType().codec().parse(NbtOps.INSTANCE, tag).getOrThrow();
    }
}
