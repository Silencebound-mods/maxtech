package dev.silencebound.maxtech.storage.terminal;

import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKind;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * Which resource kinds a terminal grid lists, ticked in the kinds panel (owner 2026-11-30): any mix of the kinds the
 * network stores ({@link #listedKinds}: items, fluids, Mekanism's chemicals..., never energy). Either the ticked kinds
 * are named ({@link #only}, after "None" or the old items view) and a kind that comes later stays unticked, or the
 * unticked ones are ({@link #hiding}, after "All") and a later kind is ticked. Kept per terminal type in
 * {@link TerminalPrefs}; immutable, so the index rebuilds only when the choice changes. Kinds are named by id, so the
 * choice needs no registries. Any thread.
 */
public final class KindChoice implements Predicate<KindKey<?>> {
    /** Every kind listed. */
    public static final KindChoice ALL = new KindChoice(false, Set.of());
    /** No kind listed. */
    public static final KindChoice NONE = new KindChoice(true, Set.of());
    /** The item kind's id ({@code ResourceKinds.ITEM}), without loading the kinds. */
    public static final ResourceLocation ITEM = ResourceLocation.fromNamespaceAndPath("maxtech_lib", "item");

    private final boolean only;
    private final Set<ResourceLocation> named;

    private KindChoice(boolean only, Set<ResourceLocation> named) {
        this.only = only;
        this.named = named;
    }

    /** Only the kinds {@code shown}. */
    public static KindChoice only(Set<ResourceLocation> shown) {
        return shown.isEmpty() ? NONE : new KindChoice(true, copy(shown));
    }

    /** Every kind but {@code hidden}. */
    public static KindChoice hiding(Set<ResourceLocation> hidden) {
        return hidden.isEmpty() ? ALL : new KindChoice(false, copy(hidden));
    }

    private static Set<ResourceLocation> copy(Set<ResourceLocation> ids) {
        return Collections.unmodifiableSet(new LinkedHashSet<>(ids));
    }

    /**
     * The ticks an old saved view stands for: {@code items} only items, {@code fluids} every kind but items (the old
     * fluids view held fluids and the kinds grouped with them), {@code all} everything.
     */
    public static KindChoice of(TerminalView view) {
        return switch (view) {
            case ALL -> ALL;
            case ITEMS -> only(Set.of(ITEM));
            case FLUIDS -> hiding(Set.of(ITEM));
        };
    }

    /** The kinds a player can tick, in registration order: every registered kind but energy. */
    public static List<ResourceKind<?>> listedKinds() {
        List<ResourceKind<?>> kinds = new ArrayList<>(ResourceKinds.count());
        for (int i = 0; i < ResourceKinds.count(); i++) {
            ResourceKind<?> kind = ResourceKinds.byIndex(i);
            if (kind != ResourceKinds.ENERGY) {
                kinds.add(kind);
            }
        }
        return kinds;
    }

    /** Whether the grid lists keys of the kind {@code id}. */
    public boolean shows(ResourceLocation id) {
        return named.contains(id) == only;
    }

    /** This choice with the kind {@code id} ticked ({@code shown}) or unticked. */
    public KindChoice with(ResourceLocation id, boolean shown) {
        if (shows(id) == shown) {
            return this;
        }
        Set<ResourceLocation> next = new LinkedHashSet<>(named);
        if (shown == only) {
            next.add(id);
        } else {
            next.remove(id);
        }
        return only ? only(next) : hiding(next);
    }

    /** Whether the ticked kinds are named ({@link #only}) rather than the unticked ones. */
    public boolean isOnly() {
        return only;
    }

    /** The named kinds' ids: the ticked ones for {@link #isOnly}, else the unticked ones; read-only. */
    public Set<ResourceLocation> named() {
        return named;
    }

    /** Whether {@code key} is listed: a kind the network stores that is ticked. */
    @Override
    public boolean test(KindKey<?> key) {
        return StorageKeys.storable(key) && named.contains(key.kindId()) == only;
    }

    /**
     * The index filter: null for {@link #ALL}, which needs none because the server lists only kinds the network stores
     * ({@code TerminalMenu}); else this choice.
     */
    public @Nullable Predicate<KindKey<?>> filter() {
        return equals(ALL) ? null : this;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof KindChoice choice && choice.only == only && choice.named.equals(named);
    }

    @Override
    public int hashCode() {
        return named.hashCode() * 31 + (only ? 1 : 0);
    }

    @Override
    public String toString() {
        return "KindChoice[" + (only ? "only=" : "hiding=") + named + "]";
    }
}
