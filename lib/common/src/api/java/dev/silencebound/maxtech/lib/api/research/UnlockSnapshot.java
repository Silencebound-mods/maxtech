package dev.silencebound.maxtech.lib.api.research;

import java.util.BitSet;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * Which entries of one tree a player's team has completed, sent by Lib (server to client) when the player logs in or
 * changes team, when the team completes an entry or loses one (a command), and when the tree's mode changes. The client
 * keeps the last one per tree in {@link UnlockSnapshots} for tooltips and recipe viewers. Display only: the server
 * checks every action with its own {@link Gate}s.
 * <p>
 * Bits are entry indices ({@link ResearchTree.Entry#index}) of the tree as both sides load it from the same synced
 * registry, start entries included. Immutable; any thread.
 *
 * @param tree
 *            the tree's id
 * @param active
 *            whether research is on in the tree; when off every gate is open
 * @param entries
 *            how many entries the server's tree has, so a client with a different tree ignores the bits
 * @param completed
 *            the completed entries by index; a copy is kept and returned
 */
@ApiStatus.Experimental
public record UnlockSnapshot(ResourceLocation tree, boolean active, int entries,
        BitSet completed) implements CustomPacketPayload {
    /** The most bytes of bits a snapshot carries: 65536 entries. */
    public static final int MAX_BYTES = 8192;
    /** The payload's type, {@code maxtech_lib:research_unlocks}. */
    public static final Type<UnlockSnapshot> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("maxtech_lib", "research_unlocks"));
    /** Writes the bits as bytes, about one byte per eight entries. */
    public static final StreamCodec<RegistryFriendlyByteBuf, UnlockSnapshot> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, UnlockSnapshot::tree, ByteBufCodecs.BOOL, UnlockSnapshot::active,
            ByteBufCodecs.VAR_INT, UnlockSnapshot::entries,
            ByteBufCodecs.byteArray(MAX_BYTES).map(BitSet::valueOf, BitSet::toByteArray), UnlockSnapshot::completed,
            UnlockSnapshot::new);

    /** Copies {@code completed}, so the snapshot stays immutable. */
    public UnlockSnapshot {
        completed = (BitSet) completed.clone();
    }

    /** The completed entries by index; a copy. */
    @Override
    public BitSet completed() {
        return (BitSet) completed.clone();
    }

    /** Whether the entry at {@code index} is completed; no copy. */
    public boolean completed(int index) {
        return index >= 0 && completed.get(index);
    }

    /** The snapshot of {@code team}'s progress in its tree as loaded on the server. Server thread. */
    public static UnlockSnapshot of(ResearchState team) {
        ResearchTree index = team.data().index();
        return new UnlockSnapshot(team.tree().id(), team.tree().active(), index.entries().size(), team.bits(index));
    }

    @Override
    public Type<UnlockSnapshot> type() {
        return TYPE;
    }
}
