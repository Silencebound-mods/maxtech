package dev.silencebound.maxtech.storage.tool.canister;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import org.jspecify.annotations.Nullable;

/**
 * What a network canister holds: its slots, the active one and how many slot upgrades it carries. A slot holds one
 * resource of any kind with an amount; once something went in, the slot keeps that resource as its own while empty, so
 * it refills with the same thing, until the player clears it. A resource of a kind no loaded mod registers loads as an
 * unknown resource and stays in its slot, never moved, until the mod returns. Immutable.
 *
 * @param slots
 *            the slots, at least {@link #slotCount(int)} for {@code upgrades}
 * @param active
 *            the slot the canister uses, an index into {@code slots}
 * @param upgrades
 *            slot upgrades applied, 0 to {@link #MAX_UPGRADES}
 */
public record CanisterContents(List<Slot> slots, int active, int upgrades) {
    /** Slot upgrades a canister takes: 1 slot, then 2, then 4. */
    public static final int MAX_UPGRADES = 2;
    public static final CanisterContents EMPTY = new CanisterContents(List.of(), 0, 0);

    public static final Codec<CanisterContents> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Slot.CODEC.sizeLimitedListOf(slotCount(MAX_UPGRADES)).fieldOf("slots").forGetter(CanisterContents::slots),
            Codec.INT.optionalFieldOf("active", 0).forGetter(CanisterContents::active),
            Codec.intRange(0, MAX_UPGRADES).optionalFieldOf("upgrades", 0).forGetter(CanisterContents::upgrades))
            .apply(instance, CanisterContents::new));
    /** Through the save codec, so unknown resources reach the client and come back unchanged. */
    public static final StreamCodec<RegistryFriendlyByteBuf, CanisterContents> STREAM_CODEC = ByteBufCodecs
            .fromCodecWithRegistries(CODEC);

    /** Pads {@code slots} to the upgrades' slot count and clamps {@code active}; never drops a slot. */
    public CanisterContents {
        upgrades = Math.clamp(upgrades, 0, MAX_UPGRADES);
        int count = Math.max(slotCount(upgrades), slots.size());
        List<Slot> padded = new ArrayList<>(count);
        padded.addAll(slots);
        while (padded.size() < count) {
            padded.add(Slot.EMPTY);
        }
        slots = List.copyOf(padded);
        active = active < 0 || active >= count ? 0 : active;
    }

    /** Slots a canister with {@code upgrades} slot upgrades has: 1, 2, 4. */
    public static int slotCount(int upgrades) {
        return 1 << Math.clamp(upgrades, 0, MAX_UPGRADES);
    }

    /** The active slot. */
    public Slot activeSlot() {
        return slots.get(active);
    }

    /** These contents with {@code slot} at {@code index}. */
    public CanisterContents with(int index, Slot slot) {
        List<Slot> changed = new ArrayList<>(slots);
        changed.set(index, slot);
        return new CanisterContents(changed, active, upgrades);
    }

    /** These contents with the active slot moved by {@code step}, wrapping round. */
    public CanisterContents cycled(int step) {
        return new CanisterContents(slots, Math.floorMod(active + step, slots.size()), upgrades);
    }

    /** These contents with one more slot upgrade; the new slots are free. Unchanged at {@link #MAX_UPGRADES}. */
    public CanisterContents upgraded() {
        return new CanisterContents(slots, active, Math.min(upgrades + 1, MAX_UPGRADES));
    }

    /**
     * One slot.
     *
     * @param key
     *            the resource the slot holds or is kept for; null for a free slot
     * @param amount
     *            how much it holds, in the kind's units; 0 for a free slot
     */
    public record Slot(@Nullable StoredKey<?> key, long amount) {
        public static final Slot EMPTY = new Slot(null, 0);
        public static final Codec<Slot> CODEC = RecordCodecBuilder.create(instance -> instance
                .group(StoredKey.CODEC.optionalFieldOf("resource").forGetter(slot -> Optional.ofNullable(slot.key())),
                        Codec.LONG.optionalFieldOf("amount", 0L).forGetter(Slot::amount))
                .apply(instance, (key, amount) -> new Slot(key.orElse(null), amount)));

        /** A slot without a resource holds nothing; amounts are never negative. */
        public Slot {
            amount = key == null ? 0 : Math.max(0, amount);
        }

        /** This slot holding {@code changed} of its resource; kept for the resource at 0. */
        public Slot withAmount(long changed) {
            return new Slot(key, changed);
        }
    }
}
