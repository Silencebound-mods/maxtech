package dev.silencebound.maxtech.lib.api.research;

import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.A;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.B;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.id;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.save.SaveFormat;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** Saving a tree's progress and loading it back, with the tree's renames and gated entries. */
class ResearchDataTest {
    private static final UUID ALICE = UUID.fromString("a0a0a0a0-0000-4000-8000-00000000000a");
    private static final UUID BOB = UUID.fromString("b0b0b0b0-0000-4000-8000-00000000000b");

    @Test
    void progressSurvivesASaveRoundTrip() {
        ResearchTestTree tree = new ResearchTestTree();
        ResearchState alice = tree.data.stateOf(ALICE);
        Research.count(alice, "stored", 12);
        Research.count(alice, "runs", 2);
        Research.addPoints(alice, 23);
        Research.see(alice, "items", ResourceLocation.withDefaultNamespace("iron_ingot"));
        tree.data.stateOf(BOB);
        assertTrue(tree.data.isDirty());

        Tag saved = save(tree.spec, tree.data);
        assertTrue(saved instanceof CompoundTag tag && tag.contains(SaveFormat.VERSION_KEY), "carries a version");
        ResearchData loaded = load(tree.spec, saved);
        assertEquals(1, loaded.teams().size(), "a team without progress is not saved");
        ResearchState back = loaded.existing(alice.team()).orElseThrow();
        assertEquals(Set.of(A), back.completed());
        assertEquals(12, back.counter("stored"));
        assertEquals(2, back.counter("runs"));
        assertEquals(23, back.points());
        assertEquals(3, back.tokenProgress());
        assertEquals(2, back.tokens());
        assertEquals(Set.of(ResourceLocation.withDefaultNamespace("iron_ingot")), back.seen("items"));
        loaded.index(tree.index);
        assertTrue(Research.isComplete(back, tree.entry(A)));
        assertFalse(Research.isComplete(back, tree.entry(B)));
    }

    @Test
    void aDeclaredCounterSurvivesASaveRoundTrip() {
        ResearchTestTree tree = ResearchTestTree.declaring("cycles");
        ResearchState alice = tree.data.stateOf(ALICE);
        Research.count(alice, "cycles", 9);
        ResearchData loaded = load(tree.spec, save(tree.spec, tree.data));
        assertEquals(9, loaded.existing(alice.team()).orElseThrow().counter("cycles"));
    }

    @Test
    void renamedAndGatedEntriesApplyOnLoad() {
        ResourceLocation old = id("old_a");
        ResearchTestTree tree = new ResearchTestTree(TreeSpec
                .builder(ResourceLocation.fromNamespaceAndPath("test", "renames")).rename(old, A).gated(B, id("x")));
        ResearchState team = tree.data.team(UUID.randomUUID());
        team.completed.add(old);
        team.completed.add(B);
        ResearchData loaded = load(tree.spec, save(tree.spec, tree.data));
        ResearchState back = loaded.existing(team.team()).orElseThrow();
        assertTrue(back.completed(A), "old_a counts as a");
        assertTrue(back.completed(old), "the old id stays");
        assertFalse(back.completed(B), "b without its new prerequisite x");
        assertEquals(1, back.tokens(), "b came back as a token");
    }

    @Test
    void aCompletedIdTheTreeLacksSurvivesASaveRoundTrip() {
        ResearchTestTree tree = new ResearchTestTree();
        ResourceLocation removed = id("removed_by_a_pack");
        ResearchState team = tree.data.stateOf(ALICE);
        team.completed.add(removed);
        Research.count(team, "stored", 10);
        assertTrue(tree.index.entry(removed).isEmpty(), "the loaded tree has no such entry");
        ResearchData loaded = load(tree.spec, save(tree.spec, tree.data));
        loaded.index(tree.index);
        ResearchState back = loaded.existing(team.team()).orElseThrow();
        assertEquals(Set.of(removed, A), back.completed(), "kept, so it counts again when the entry comes back");
        ResearchData again = load(tree.spec, save(tree.spec, loaded));
        assertTrue(again.existing(team.team()).orElseThrow().completed(removed), "and kept on the next save");
    }

    @Test
    void dataFromANewerVersionLoadsAndKeepsItsVersion() {
        ResearchTestTree tree = new ResearchTestTree();
        Research.count(tree.data.stateOf(ALICE), "stored", 12);
        CompoundTag saved = (CompoundTag) save(tree.spec, tree.data);
        int newer = TreeSpec.SAVE_FORMAT.currentVersion() + 3;
        saved.putInt(SaveFormat.VERSION_KEY, newer);
        saved.putString("field_of_a_later_release", "kept or not, never a failure");

        ResearchData loaded = load(tree.spec, saved);
        ResearchState back = loaded.existing(tree.data.stateOf(ALICE).team()).orElseThrow();
        assertEquals(Set.of(A), back.completed(), "progress loads unchanged");
        assertEquals(12, back.counter("stored"));
        CompoundTag resaved = (CompoundTag) save(tree.spec, loaded);
        assertEquals(newer, resaved.getInt(SaveFormat.VERSION_KEY), "the newer stamp is not lowered");
    }

    private static Tag save(TreeSpec spec, ResearchData data) {
        return spec.savedDataType().codec().encodeStart(NbtOps.INSTANCE, data).getOrThrow();
    }

    private static ResearchData load(TreeSpec spec, Tag tag) {
        return spec.savedDataType().codec().parse(NbtOps.INSTANCE, tag).getOrThrow();
    }
}
