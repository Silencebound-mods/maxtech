package dev.silencebound.maxtech.storage.network;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.platform.ResourceLookup;
import dev.silencebound.maxtech.lib.platform.ResourceStorage;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.terminal.ResourceDescriptions;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;

/**
 * How settings name a resource of a type other than items and fluids (Mekanism's chemicals, say) with no per-type code:
 * by its registry id ({@code mekanism:hydrogen}), by the container item holding it (a filled chemical tank) or by a
 * search of the type's registry. Only {@link StorageKeys#storable} keys come out: never energy or an unknown resource.
 * Allocates; for settings, parsing and search, never per tick. Any thread.
 */
public final class ResourcePicks {
    /**
     * The fields a type's key codec may read its id from: a {@code MapCodec} type's {@code id}, a plain codec's value.
     */
    private static final String[] ID_FIELDS = {"id", StoredKey.VALUE_FIELD};
    private static final Map<ResourceType<?>, List<StoredKey<?>>> KEYS = new ConcurrentHashMap<>();

    private ResourcePicks() {
    }

    /** Whether {@code kind} is one of the types this class names: neither items, fluids nor energy. */
    public static boolean other(ResourceType<?> kind) {
        return kind != ResourceTypes.ITEM && kind != ResourceTypes.FLUID && kind != ResourceTypes.ENERGY;
    }

    /**
     * The key of {@code kind} whose registry id is {@code id}; empty when the type has none or its keys have no ids.
     */
    public static Optional<StoredKey<?>> byId(ResourceType<?> kind, ResourceLocation id) {
        if (!other(kind)) {
            return Optional.empty();
        }
        for (String field : ID_FIELDS) {
            JsonObject json = new JsonObject();
            json.addProperty(StoredKey.TYPE_FIELD, kind.id().toString());
            json.addProperty(field, id.toString());
            Optional<StoredKey<?>> key = StoredKey.CODEC.parse(JsonOps.INSTANCE, json).result();
            if (key.isPresent() && key.get().type() == kind && StorageKeys.storable(key.get())
                    && id.equals(ResourceDescriptions.id(key.get()))) {
                return key;
            }
        }
        return Optional.empty();
    }

    /** The key with registry id {@code id} of the first type other than items and fluids that has one. */
    public static Optional<StoredKey<?>> otherById(ResourceLocation id) {
        for (int i = 0; i < ResourceTypes.count(); i++) {
            Optional<StoredKey<?>> key = byId(ResourceTypes.byIndex(i), id);
            if (key.isPresent()) {
                return key;
            }
        }
        return Optional.empty();
    }

    /**
     * What a container stack holds, as a key: a filled bucket's fluid when {@code fluids}, else the first stored
     * resource of another type in the item (a chemical tank's chemical, through the type's bridge). Empty for anything
     * else. Changes nothing: the bridge sees a copy of one.
     */
    public static Optional<StoredKey<?>> contained(ItemStack stack, boolean fluids) {
        if (stack.isEmpty()) {
            return Optional.empty();
        }
        if (stack.getItem() instanceof BucketItem bucket) {
            return fluids && !bucket.content.isSame(Fluids.EMPTY)
                    ? Optional.of(StorageKeys.of(FluidKey.of(bucket.content)))
                    : Optional.empty();
        }
        for (int i = 0; i < ResourceTypes.count(); i++) {
            ResourceType<?> kind = ResourceTypes.byIndex(i);
            if (other(kind)) {
                Optional<StoredKey<?>> key = first(kind, stack);
                if (key.isPresent()) {
                    return key;
                }
            }
        }
        return Optional.empty();
    }

    private static <K> Optional<StoredKey<?>> first(ResourceType<K> kind, ItemStack stack) {
        Optional<ResourceLookup<K>> lookup = Platform.get().transfer().kind(kind);
        Optional<ResourceStorage<K>> storage = lookup.isEmpty()
                ? Optional.empty()
                : lookup.get().item(stack.copyWithCount(1));
        if (storage.isEmpty()) {
            return Optional.empty();
        }
        for (int index = 0; index < storage.get().size(); index++) {
            K resource = storage.get().resourceAt(index);
            if (resource != null && storage.get().amountAt(index) > 0) {
                StoredKey<K> key = new StoredKey<>(kind, resource);
                if (StorageKeys.storable(key)) {
                    return Optional.of(key);
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Adds the keys of types other than items and fluids whose id contains {@code query} (lower case) or that
     * {@code named} accepts (a client tests the shown name), until {@code into} holds {@code max}.
     */
    public static void search(String query, Predicate<StoredKey<?>> named, int max, List<StoredKey<?>> into) {
        for (int i = 0; i < ResourceTypes.count() && into.size() < max; i++) {
            ResourceType<?> kind = ResourceTypes.byIndex(i);
            if (!other(kind)) {
                continue;
            }
            for (StoredKey<?> key : keys(kind)) {
                ResourceLocation id = ResourceDescriptions.id(key);
                if ((id != null && id.toString().toLowerCase(Locale.ROOT).contains(query)) || named.test(key)) {
                    into.add(key);
                    if (into.size() >= max) {
                        return;
                    }
                }
            }
        }
    }

    /**
     * Every key of {@code kind} its registry holds, found and decoded once per type. An empty result is not kept: a
     * search before the registry is filled (a client before its registries synced) looks again next time.
     */
    static List<StoredKey<?>> keys(ResourceType<?> kind) {
        List<StoredKey<?>> known = KEYS.get(kind);
        if (known != null) {
            return known;
        }
        List<StoredKey<?>> found = findKeys(kind);
        if (!found.isEmpty()) {
            KEYS.put(kind, found);
        }
        return found;
    }

    private static List<StoredKey<?>> findKeys(ResourceType<?> kind) {
        List<StoredKey<?>> keys = new ArrayList<>();
        Registry<?> registry = registry(kind);
        if (registry != null) {
            for (ResourceLocation id : registry.keySet()) {
                byId(kind, id).ifPresent(keys::add);
            }
        }
        return List.copyOf(keys);
    }

    /** The game registry holding {@code kind}'s keys: the first whose entries (a few tried) decode as its keys. */
    // Registries hold singletons: the decoded key is the registry's own object.
    @SuppressWarnings("ReferenceEquality")
    private static @Nullable Registry<?> registry(ResourceType<?> kind) {
        for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
            int tried = 0;
            for (ResourceLocation id : registry.keySet()) {
                Optional<StoredKey<?>> key = byId(kind, id);
                if (key.isPresent() && registry.get(id) == key.get().key()) {
                    return registry;
                }
                if (++tried == 4) {
                    break;
                }
            }
        }
        return null;
    }
}
