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

    private static Tag save(TreeSpec spec, ResearchData data) {
        return spec.savedDataType().codec().encodeStart(NbtOps.INSTANCE, data).getOrThrow();
    }

    private static ResearchData load(TreeSpec spec, Tag tag) {
        return spec.savedDataType().codec().parse(NbtOps.INSTANCE, tag).getOrThrow();
    }
}
