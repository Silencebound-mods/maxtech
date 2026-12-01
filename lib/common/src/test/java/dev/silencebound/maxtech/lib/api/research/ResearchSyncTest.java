package dev.silencebound.maxtech.lib.api.research;

import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.A;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.ACTION;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.ALPHA;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.B;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.BETA;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.OPEN;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.RUNS;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.START;
import static dev.silencebound.maxtech.lib.api.research.ResearchTestTree.id;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.Lifecycle;
import dev.silencebound.maxtech.lib.api.security.Owned;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import io.netty.buffer.Unpooled;
import java.lang.ref.WeakReference;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** What research sends to clients, the admin actions, and the index and waiter fixes of PR 2. */
class ResearchSyncTest {
    private static final UUID ALICE = UUID.fromString("a0a0a0a0-0000-4000-8000-00000000000a");

    private final ResearchTestTree tree = new ResearchTestTree();

    @AfterEach
    void cleanUp() {
        Waiters.clear();
        UnlockSnapshots.clear();
    }

    @Test
    void actionsSurviveTheButtonId() {
        for (ResearchAction.Kind kind : ResearchAction.Kind.values()) {
            for (int option : new int[]{0, 7, ResearchAction.MAX_OPTIONS - 1}) {
                for (int entry : new int[]{0, 1, 513, ResearchAction.MAX_ENTRY}) {
                    ResearchAction action = new ResearchAction(kind, entry, option);
                    int id = action.encode();
                    assertTrue(id >= 0, "never negative");
                    assertEquals(action, ResearchAction.decode(id));
                }
            }
        }
        assertEquals(0, new ResearchAction(ResearchAction.Kind.REFRESH, 0, 0).encode(), "refresh is button 0");
        assertThrows(IllegalArgumentException.class,
                () -> new ResearchAction(ResearchAction.Kind.OPTION, 0, ResearchAction.MAX_OPTIONS));
        assertThrows(IllegalArgumentException.class, () -> ResearchAction.decode(-1));
    }

    @Test
    void aViewShowsStatesAndProgress() {
        ResearchState alice = tree.data.stateOf(ALICE);
        Research.count(alice, "stored", 4);
        Research.addPoints(alice, 3);
        ResearchView view = ResearchView.of(alice, 7);
        assertEquals(7, view.containerId());
        assertEquals(tree.spec.id(), view.tree());
        assertEquals(3, view.points());
        assertFalse(view.off());
        assertEquals(tree.index.entries().size(), view.entries().size());
        ResearchView.Entry a = entryOf(view, A);
        assertEquals(ResearchView.State.AVAILABLE, a.state());
        assertEquals(new ResearchView.Option(true, 4, 10), a.options().get(0), "the task's counter and target");
        assertEquals(new ResearchView.Option(true, 3, 5), a.options().get(1), "the team's points and the cost");
        assertEquals(ResearchView.State.LOCKED, entryOf(view, B).state());
        assertEquals(ResearchView.State.COMPLETE, entryOf(view, START).state());
        assertEquals(new ResearchView.Option(true, 0, 1), entryOf(view, ACTION).options().get(0), "a player action");

        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        ResearchView.STREAM_CODEC.encode(buffer, view);
        assertEquals(view, ResearchView.STREAM_CODEC.decode(buffer));
    }

    private static RegistryFriendlyByteBuf buffer() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
    }

    @Test
    void aSnapshotWithTooManyBytesIsRefused() {
        RegistryFriendlyByteBuf buffer = buffer();
        ResourceLocation.STREAM_CODEC.encode(buffer, tree.spec.id());
        buffer.writeBoolean(true);
        buffer.writeVarInt(3);
        buffer.writeVarInt(UnlockSnapshot.MAX_BYTES + 1);
        buffer.writeBytes(new byte[UnlockSnapshot.MAX_BYTES + 1]);
        assertThrows(RuntimeException.class, () -> UnlockSnapshot.STREAM_CODEC.decode(buffer));

        RegistryFriendlyByteBuf fits = buffer();
        ResourceLocation.STREAM_CODEC.encode(fits, tree.spec.id());
        fits.writeBoolean(true);
        fits.writeVarInt(3);
        fits.writeVarInt(UnlockSnapshot.MAX_BYTES);
        fits.writeBytes(new byte[UnlockSnapshot.MAX_BYTES]);
        assertEquals(3, UnlockSnapshot.STREAM_CODEC.decode(fits).entries(), "the limit itself is fine");
    }

    private RegistryFriendlyByteBuf viewHeader() {
        RegistryFriendlyByteBuf buffer = buffer();
        buffer.writeVarInt(1);
        ResourceLocation.STREAM_CODEC.encode(buffer, tree.spec.id());
        buffer.writeVarLong(0);
        buffer.writeVarInt(0);
        buffer.writeVarLong(0);
        buffer.writeVarLong(0);
        buffer.writeBoolean(false);
        return buffer;
    }

    @Test
    void aViewWithTooManyEntriesIsRefused() {
        RegistryFriendlyByteBuf buffer = viewHeader();
        buffer.writeVarInt(ResearchView.MAX_ENTRIES + 1);
        for (int i = 0; i <= ResearchView.MAX_ENTRIES; i++) {
            ResourceLocation.STREAM_CODEC.encode(buffer, A);
            buffer.writeVarInt(0);
            buffer.writeVarInt(0);
        }
        assertThrows(RuntimeException.class, () -> ResearchView.STREAM_CODEC.decode(buffer));
    }

    @Test
    void anEntryWithTooManyOptionsIsRefused() {
        RegistryFriendlyByteBuf buffer = viewHeader();
        buffer.writeVarInt(1);
        ResourceLocation.STREAM_CODEC.encode(buffer, A);
        buffer.writeVarInt(0);
        buffer.writeVarInt(ResearchEntry.MAX_LIST + 1);
        for (int i = 0; i <= ResearchEntry.MAX_LIST; i++) {
            buffer.writeBoolean(true);
            buffer.writeVarLong(0);
            buffer.writeVarLong(1);
        }
        assertThrows(RuntimeException.class, () -> ResearchView.STREAM_CODEC.decode(buffer));
    }

    @Test
    void aSnapshotCarriesTheCompletedBits() {
        ResearchState alice = tree.data.stateOf(ALICE);
        Research.count(alice, "stored", 10);
        UnlockSnapshot snapshot = UnlockSnapshot.of(alice);
        assertTrue(snapshot.active());
        assertEquals(tree.index.entries().size(), snapshot.entries());
        assertTrue(snapshot.completed(tree.entry(A).index()));
        assertTrue(snapshot.completed(tree.entry(START).index()), "start entries are complete");
        assertFalse(snapshot.completed(tree.entry(B).index()));

        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        UnlockSnapshot.STREAM_CODEC.encode(buffer, snapshot);
        assertEquals(snapshot, UnlockSnapshot.STREAM_CODEC.decode(buffer));
    }

    @Test
    void theClientAnswersFromItsSnapshot() {
        Registry<ResearchEntry> registry = registry(tree.spec);
        RegistryAccess access = new RegistryAccess.ImmutableRegistryAccess(List.of(registry));
        ResearchTree clientIndex = tree.spec.index(access);
        Gate alpha = ResearchTrees.gate(tree.spec, ALPHA);
        Gate beta = ResearchTrees.gate(tree.spec, BETA);
        Gate open = ResearchTrees.gate(tree.spec, OPEN);
        assertTrue(UnlockSnapshots.isUnlocked(beta), "nothing known yet: shown as unlocked");

        ResearchData data = new ResearchData(tree.spec, List.of());
        data.index(clientIndex);
        ResearchState alice = data.team(ALICE);
        Research.grant(alice, A);
        UnlockSnapshots.accept(UnlockSnapshot.of(alice), access);
        assertTrue(UnlockSnapshots.isUnlocked(alpha));
        assertFalse(UnlockSnapshots.isUnlocked(beta));
        assertTrue(UnlockSnapshots.isUnlocked(open), "a disabled entry opens it for all");
        assertTrue(UnlockSnapshots.isComplete(tree.spec, A));
        assertFalse(UnlockSnapshots.isComplete(tree.spec, B));

        UnlockSnapshots.accept(new UnlockSnapshot(tree.spec.id(), true, 2, new BitSet()), access);
        assertTrue(UnlockSnapshots.get(tree.spec).isEmpty(), "a snapshot of another tree shape is dropped");
        UnlockSnapshots.accept(new UnlockSnapshot(tree.spec.id(), false, clientIndex.entries().size(), new BitSet()),
                access);
        assertTrue(UnlockSnapshots.isUnlocked(beta), "research off opens every gate");
    }

    @Test
    void grantRevokeAndReset() {
        ResearchState alice = tree.data.stateOf(ALICE);
        Gate beta = ResearchTrees.gate(tree.spec, BETA);
        assertEquals(Research.Result.DONE, Research.grant(alice, B), "whatever b requires");
        assertTrue(beta.test(alice));
        assertEquals(Research.Result.ALREADY_COMPLETE, Research.grant(alice, B));
        assertEquals(Research.Result.UNKNOWN_ENTRY, Research.grant(alice, id("nope")));

        int revision = alice.revision();
        assertTrue(Research.revoke(alice, B));
        assertFalse(beta.test(alice), "the bit is cleared too");
        assertTrue(alice.revision() > revision, "caches see the change");
        assertFalse(Research.revoke(alice, B));
        assertFalse(Research.revoke(alice, START), "start entries are never listed");

        Research.count(alice, "runs", 3);
        Research.addPoints(alice, 25);
        Research.see(alice, "items", id("thing"));
        assertTrue(alice.completed(RUNS));
        Research.reset(alice);
        assertTrue(alice.completed().isEmpty());
        assertEquals(0, alice.counter("runs"));
        assertEquals(0, alice.points());
        assertEquals(0, alice.tokens());
        assertTrue(alice.seen("items").isEmpty());
        assertFalse(ResearchTrees.gate(tree.spec, RUNS).test(alice), "the bits are rebuilt");
    }

    @Test
    void researchTurnedOffWakesEveryWaiter() {
        int[] woken = new int[1];
        Owned machine = () -> new OwnerRecord(ALICE, "", List.of(), true);
        Waiters.add(ResearchTrees.gate(tree.spec, ALPHA), machine, () -> woken[0]++);
        Waiters.add(ResearchTrees.gate(tree.spec, BETA), machine, () -> woken[0]++);
        ResearchTestTree other = new ResearchTestTree();
        Waiters.add(ResearchTrees.gate(other.spec, ALPHA), machine, () -> woken[0] += 100);

        ResearchTrees.modeChanged(tree.spec);
        assertEquals(0, woken[0], "still on: nothing wakes");
        tree.mode = ResearchMode.OFF;
        ResearchTrees.modeChanged(tree.spec);
        assertEquals(2, woken[0], "both of this tree's waiters, not the other tree's");
        assertEquals(1, Waiters.count());
    }

    @Test
    void anIndexDoesNotKeepItsRegistryAlive() throws InterruptedException {
        WeakReference<Registry<ResearchEntry>> collected = indexOnce(tree.spec);
        for (int i = 0; i < 50 && collected.get() != null; i++) {
            System.gc();
            Thread.sleep(10);
        }
        assertNull(collected.get(), "the registry was collected");
    }

    @Test
    void theSameRegistryKeepsItsIndex() {
        Registry<ResearchEntry> registry = registry(tree.spec);
        RegistryAccess access = new RegistryAccess.ImmutableRegistryAccess(List.of(registry));
        ResearchTree first = tree.spec.index(access);
        tree.spec.index(new RegistryAccess.ImmutableRegistryAccess(List.of(registry(tree.spec))));
        assertSame(first, tree.spec.index(access), "found again after another registry was indexed");
    }

    private static WeakReference<Registry<ResearchEntry>> indexOnce(TreeSpec spec) {
        Registry<ResearchEntry> registry = registry(spec);
        ResearchTree index = spec.index(new RegistryAccess.ImmutableRegistryAccess(List.of(registry)));
        assertEquals(6, index.entries().size());
        // Another registry's index replaces the last one remembered, as a client and its server alternate.
        spec.index(new RegistryAccess.ImmutableRegistryAccess(List.of(registry(spec))));
        return new WeakReference<>(registry);
    }

    private static Registry<ResearchEntry> registry(TreeSpec spec) {
        MappedRegistry<ResearchEntry> registry = new MappedRegistry<>(spec.registryKey(), Lifecycle.stable());
        for (Map.Entry<ResourceLocation, ResearchEntry> e : ResearchTestTree.entries().entrySet()) {
            registry.register(ResourceKey.create(spec.registryKey(), e.getKey()), e.getValue(),
                    RegistrationInfo.BUILT_IN);
        }
        return registry.freeze();
    }

    private static ResearchView.Entry entryOf(ResearchView view, ResourceLocation id) {
        for (ResearchView.Entry entry : view.entries()) {
            if (entry.id().equals(id)) {
                return entry;
            }
        }
        throw new AssertionError("No entry " + id);
    }
}
