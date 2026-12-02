package dev.silencebound.maxtech.storage.cell;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTags;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.UnknownResource;
import dev.silencebound.maxtech.lib.platform.ResourceLookup;
import dev.silencebound.maxtech.lib.platform.ResourceStorage;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.terminal.ResourceDescriptions;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;

/**
 * What filter slots name, for every stored kind with no per-kind code: a carried stack names itself, a filled bucket
 * its fluid, a {@link ResourceGhostItem} its key, and a container item of another kind (a filled Mekanism chemical
 * tank, found through the kind's bridge, {@code ResourceLookup#item}) what it holds. Items and fluids keep the rules
 * they had. Tags and mods of any kind's key, for match modes. Allocates; for clicks and settings, never for matching.
 */
public final class FilterKeys {
    private FilterKeys() {
    }

    /** What {@code stack} names in a filter; see the class comment. */
    public static StoredKey<?> keyOf(ItemStack stack) {
        StoredKey<?> ghost = ResourceGhostItem.key(stack);
        if (ghost != null) {
            return ghost;
        }
        if (stack.getItem() instanceof BucketItem bucket && !bucket.content.isSame(Fluids.EMPTY)) {
            return StorageKeys.of(FluidKey.of(bucket.content));
        }
        StoredKey<?> held = contents(stack);
        return held != null ? held : StorageKeys.of(ItemKey.of(stack.copyWithCount(1)));
    }

    /**
     * What a port filter slot holds for a carried (or recipe viewer's) stack: a container of another kind becomes a
     * ghost of what it holds, a ghost of a kind that cannot be stored (energy, unknown) nothing, anything else one of
     * itself. A filled bucket stays a bucket, as before.
     */
    public static ItemStack slotStack(ItemStack carried) {
        if (carried.isEmpty()) {
            return ItemStack.EMPTY;
        }
        StoredKey<?> ghost = ResourceGhostItem.key(carried);
        if (ghost != null) {
            return StorageKeys.storable(ghost) ? slotStack(ghost) : ItemStack.EMPTY;
        }
        if (carried.getItem() instanceof ResourceGhostItem) {
            return ItemStack.EMPTY;
        }
        if (carried.getItem() instanceof BucketItem) {
            return carried.copyWithCount(1);
        }
        StoredKey<?> held = contents(carried);
        return held != null ? ResourceGhostItem.of(held) : carried.copyWithCount(1);
    }

    /**
     * What a port filter slot holds for {@code key}: an item itself, a fluid its filled bucket (nothing for a fluid
     * without one), any other storable key a ghost; nothing for energy and unknown resources.
     */
    public static ItemStack slotStack(StoredKey<?> key) {
        return switch (key.key()) {
            case ItemKey item -> item.toStack(1);
            case FluidKey fluid -> new ItemStack(fluid.fluid().getBucket());
            default -> StorageKeys.storable(key) ? ResourceGhostItem.of(key) : ItemStack.EMPTY;
        };
    }

    /**
     * The first stored key of a kind other than items, fluids and energy inside the container item {@code stack}, read
     * through the kind's bridge on a stack of one (a copy of one of a larger stack); moves nothing. Null when it holds
     * none.
     */
    public static @Nullable StoredKey<?> contents(ItemStack stack) {
        if (stack.isEmpty() || stack.getItem() instanceof ResourceGhostItem) {
            return null;
        }
        ItemStack one = null;
        for (int i = 0; i < ResourceTypes.count(); i++) {
            ResourceType<?> kind = ResourceTypes.byIndex(i);
            if (kind == ResourceTypes.ITEM || kind == ResourceTypes.FLUID || kind == ResourceTypes.ENERGY
                    || kind == UnknownResource.TYPE) {
                continue;
            }
            if (one == null) {
                // Read only: a stack of one is read as it is (an item side may hold its contents by stack identity).
                one = stack.getCount() == 1 ? stack : stack.copyWithCount(1);
            }
            StoredKey<?> found = contents(kind, one);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static <K> @Nullable StoredKey<K> contents(ResourceType<K> kind, ItemStack one) {
        Optional<ResourceLookup<K>> lookup = Platform.get().transfer().kind(kind);
        ResourceStorage<K> storage = lookup.isEmpty() ? null : lookup.get().item(one).orElse(null);
        if (storage == null) {
            return null;
        }
        for (int index = 0; index < storage.size(); index++) {
            K resource = storage.resourceAt(index);
            if (resource != null && storage.amountAt(index) > 0) {
                StoredKey<K> key = new StoredKey<>(kind, resource);
                if (StorageKeys.storable(key)) {
                    return key;
                }
            }
        }
        return null;
    }

    /**
     * The tags {@code key} can be matched by, ordered by id: an item's or fluid's tags, or for another kind its
     * registry tags when the kind has tag support ({@link ResourceTags}); empty otherwise.
     */
    public static List<ResourceLocation> tags(StoredKey<?> key) {
        List<ResourceLocation> out = new ArrayList<>();
        switch (key.key()) {
            case ItemKey item -> {
                for (TagKey<?> tag : KeyMatch.tags(item.item())) {
                    out.add(tag.location());
                }
            }
            case FluidKey fluid -> {
                for (TagKey<?> tag : KeyMatch.fluidTags(fluid.fluid())) {
                    out.add(tag.location());
                }
            }
            default -> {
                if (StorageKeys.storable(key) && ResourceTags.supports(key.type())) {
                    out.addAll(ResourceDescriptions.tags(key));
                    out.sort(Comparator.comparing(ResourceLocation::toString));
                }
            }
        }
        return out;
    }

    /** The namespace a mod match of {@code key} compares: its item's, fluid's or registry id's, else its kind's. */
    public static String mod(StoredKey<?> key) {
        return switch (key.key()) {
            case ItemKey item -> KeyMatch.mod(item.item());
            case FluidKey fluid -> KeyMatch.mod(fluid.fluid());
            default -> ResourceDescriptions.namespace(key);
        };
    }

    /**
     * The test of whether a key of {@code key}'s kind is in {@code tag}, for kinds other than items and fluids; null
     * when the kind has no tag support.
     */
    @SuppressWarnings("unchecked") // the test takes keys of the kind it was made for; callers check the kind first
    public static @Nullable Predicate<Object> tagTest(StoredKey<?> key, ResourceLocation tag) {
        Optional<? extends Predicate<?>> test = ResourceTags.test(key.type(), tag);
        return test.isPresent() ? (Predicate<Object>) test.get() : null;
    }
}
