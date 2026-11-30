package dev.silencebound.maxtech.farms.vat;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import org.jspecify.annotations.Nullable;

/**
 * The loaded gel vats of each owner on each mob, in placement order, for the diminishing returns server limit
 * ({@code limits.diminishingPercent}, Farms PRD 9): a vat's rank is the number of the owner's vats on the same mob
 * placed before it, across all the owner's labs and dimensions. Vats join when they load or get a specimen and leave
 * when they are removed, unloaded or emptied; each change renumbers its group, so a lab's pass only reads
 * {@link GelVatBlockEntity#sameMobRank()}. Unowned vats (placed without a player) share the nil owner's groups. Teams
 * are not grouped: Lib's api answers whether a player is on an owner's team but names no team to count by. Server
 * thread only.
 */
final class SameMobVats {
    /** Placement time, then position, so the order is the same after a reload. */
    private static final Comparator<GelVatBlockEntity> ORDER = Comparator.comparingLong(GelVatBlockEntity::placedAt)
            .thenComparingLong(vat -> vat.getBlockPos().asLong());
    private static final Map<Key, ObjectArrayList<GelVatBlockEntity>> GROUPS = new HashMap<>();
    private static @Nullable MinecraftServer server;

    private SameMobVats() {
    }

    /** The group a vat is in: its owner and its specimen's mob. */
    record Key(UUID owner, EntityType<?> mob) {
    }

    /** Puts {@code vat} into the group of {@code key} and renumbers it. */
    static void add(MinecraftServer current, GelVatBlockEntity vat, Key key) {
        if (!Objects.equals(server, current)) {
            // Another world: the vats of the last one are gone.
            GROUPS.clear();
            server = current;
        }
        ObjectArrayList<GelVatBlockEntity> group = GROUPS.computeIfAbsent(key, k -> new ObjectArrayList<>());
        if (!group.contains(vat)) {
            group.add(vat);
            group.sort(ORDER);
        }
        renumber(group);
    }

    /** Takes {@code vat} out of the group of {@code key} and renumbers the rest. */
    static void remove(GelVatBlockEntity vat, Key key) {
        ObjectArrayList<GelVatBlockEntity> group = GROUPS.get(key);
        if (group == null) {
            return;
        }
        group.remove(vat);
        if (group.isEmpty()) {
            GROUPS.remove(key);
        } else {
            renumber(group);
        }
    }

    private static void renumber(ObjectArrayList<GelVatBlockEntity> group) {
        for (int i = 0; i < group.size(); i++) {
            group.get(i).setSameMobRank(i);
        }
    }
}
