package dev.silencebound.maxtech.storage.terminal;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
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
 * Which resource types a terminal grid lists, ticked in the types panel (owner 2026-11-30): any mix of the types the
 * network stores ({@link #listedKinds}: items, fluids, Mekanism's chemicals..., never energy). Either the ticked types
 * are named ({@link #only}, after "None" or the old items view) and a type that comes later stays unticked, or the
 * unticked ones are ({@link #hiding}, after "All") and a later type is ticked. Kept per terminal type in
 * {@link TerminalPrefs}; immutable, so the index rebuilds only when the choice changes. Types are named by id, so the
 * choice needs no registries. Any thread.
 */
public final class ResourceTypeChoice implements Predicate<StoredKey<?>> {
    /** Every type listed. */
    public static final ResourceTypeChoice ALL = new ResourceTypeChoice(false, Set.of());
    /** No type listed. */
    public static final ResourceTypeChoice NONE = new ResourceTypeChoice(true, Set.of());
    /** The item type's id ({@code ResourceTypes.ITEM}), without loading the types. */
    public static final ResourceLocation ITEM = ResourceLocation.fromNamespaceAndPath("maxtech_lib", "item");

    private final boolean only;
    private final Set<ResourceLocation> named;

    private ResourceTypeChoice(boolean only, Set<ResourceLocation> named) {
        this.only = only;
        this.named = named;
    }

    /** Only the types {@code shown}. */
    public static ResourceTypeChoice only(Set<ResourceLocation> shown) {
        return shown.isEmpty() ? NONE : new ResourceTypeChoice(true, copy(shown));
    }

    /** Every type but {@code hidden}. */
    public static ResourceTypeChoice hiding(Set<ResourceLocation> hidden) {
        return hidden.isEmpty() ? ALL : new ResourceTypeChoice(false, copy(hidden));
    }

    private static Set<ResourceLocation> copy(Set<ResourceLocation> ids) {
        return Collections.unmodifiableSet(new LinkedHashSet<>(ids));
    }

    /**
     * The ticks an old saved view stands for: {@code items} only items, {@code fluids} every type but items (the old
     * fluids view held fluids and the types grouped with them), {@code all} everything.
     */
    public static ResourceTypeChoice of(TerminalView view) {
        return switch (view) {
            case ALL -> ALL;
            case ITEMS -> only(Set.of(ITEM));
            case FLUIDS -> hiding(Set.of(ITEM));
        };
    }

    /** The types a player can tick, in registration order: every registered type but energy. */
    public static List<ResourceType<?>> listedKinds() {
        List<ResourceType<?>> kinds = new ArrayList<>(ResourceTypes.count());
        for (int i = 0; i < ResourceTypes.count(); i++) {
            ResourceType<?> kind = ResourceTypes.byIndex(i);
            if (kind != ResourceTypes.ENERGY) {
                kinds.add(kind);
            }
        }
        return kinds;
    }

    /** Whether the grid lists keys of the type {@code id}. */
    public boolean shows(ResourceLocation id) {
        return named.contains(id) == only;
    }

    /** This choice with the type {@code id} ticked ({@code shown}) or unticked. */
    public ResourceTypeChoice with(ResourceLocation id, boolean shown) {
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

    /** Whether the ticked types are named ({@link #only}) rather than the unticked ones. */
    public boolean isOnly() {
        return only;
    }

    /** The named types' ids: the ticked ones for {@link #isOnly}, else the unticked ones; read-only. */
    public Set<ResourceLocation> named() {
        return named;
    }

    /** Whether {@code key} is listed: a type the network stores that is ticked. */
    @Override
    public boolean test(StoredKey<?> key) {
        return StorageKeys.storable(key) && named.contains(key.typeId()) == only;
    }

    /**
     * The index filter: null for {@link #ALL}, which needs none because the server lists only types the network stores
     * ({@code TerminalMenu}); else this choice.
     */
    public @Nullable Predicate<StoredKey<?>> filter() {
        return equals(ALL) ? null : this;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof ResourceTypeChoice choice && choice.only == only && choice.named.equals(named);
    }

    @Override
    public int hashCode() {
        return named.hashCode() * 31 + (only ? 1 : 0);
    }

    @Override
    public String toString() {
        return "ResourceTypeChoice[" + (only ? "only=" : "hiding=") + named + "]";
    }
}
