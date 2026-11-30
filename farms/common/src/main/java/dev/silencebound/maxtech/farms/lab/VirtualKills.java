package dev.silencebound.maxtech.farms.lab;

import java.util.Collection;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The virtual-kill fallback for drops added in code (Farms PRD 9): a fresh mob that is never added to the level dies by
 * a generic damage source, and the drops its death produces (its own code drops and what other mods add to the death's
 * drops) go to the vat instead of the world. Its death fires the loader's death and drop events, which other mods see,
 * so it runs only as {@link Mode} allows ({@code drops.virtualKills}). With {@link Mode#EVERY_ROLL} the mob's loot
 * table is set to the empty one first, so its table drops (which the vat rolls itself) do not come twice; only
 * {@link Mob}s have a settable table, so other mobs get no virtual kill in that mode.
 * <p>
 * The loader module catches the drops ({@link #capture}) and installs that catch ({@link #install}); without it no
 * virtual kill runs, as the drops would land in the world. Server thread only.
 */
public final class VirtualKills {
    /** When the vat kills a mob virtually ({@code drops.virtualKills}). */
    public enum Mode {
        /** Never: only the loot table drops. */
        OFF,
        /** Only for mobs whose loot table is empty or missing. */
        EMPTY_TABLES,
        /** On every roll, besides the loot table: slow, and fires death and drop events to other mods. */
        EVERY_ROLL
    }

    private static boolean installed;
    private static @Nullable Entity dying;
    private static @Nullable Consumer<ItemStack> into;

    private VirtualKills() {
    }

    /** Called once by the loader module after it registered the listener that calls {@link #capture}. */
    public static void install() {
        installed = true;
    }

    /**
     * The loader's drop event for {@code entity}: when it is the mob this class is killing, its drops go to the vat and
     * the caller cancels the event, so nothing lands in the world. Returns whether it took them.
     */
    @SuppressWarnings("ReferenceEquality") // the very mob this class is killing, not an equal one
    public static boolean capture(Entity entity, Collection<ItemEntity> drops) {
        Consumer<ItemStack> sink = into;
        if (entity != dying || sink == null) {
            return false;
        }
        for (ItemEntity drop : drops) {
            ItemStack stack = drop.getItem();
            if (!stack.isEmpty()) {
                sink.accept(stack.copy());
            }
        }
        return true;
    }

    /**
     * Kills a fresh {@code type} at {@code pos} {@code kills} times, each death's drops into {@code collect};
     * {@code emptyTable} sets the mob's loot table to the empty one first. Nothing happens before {@link #install}.
     */
    static void kill(ServerLevel level, EntityType<?> type, Vec3 pos, int kills, boolean emptyTable,
            Consumer<ItemStack> collect) {
        if (!installed) {
            return;
        }
        for (int kill = 0; kill < kills; kill++) {
            Entity made = type.create(level);
            if (!(made instanceof LivingEntity living)) {
                return;
            }
            if (emptyTable) {
                if (!(made instanceof Mob)) {
                    return;
                }
                CompoundTag saved = made.saveWithoutId(new CompoundTag());
                saved.putString("DeathLootTable", "minecraft:empty");
                made.load(saved);
            }
            made.setPos(pos);
            dying = made;
            into = collect;
            try {
                living.die(level.damageSources().generic());
            } finally {
                dying = null;
                into = null;
            }
        }
    }
}
