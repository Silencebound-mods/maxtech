package dev.silencebound.maxtech.storage.terminal;

import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.Util;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * Ids, tags and names of keys of kinds other than items and fluids (Mekanism's chemicals, say), for terminal search
 * ({@code @mod}, {@code #tag}), locating and filters, with no per-kind code: a key that is a registry holder (a
 * datapack registry's entry) answers through the holder; any other key is looked up in the game's registries, and the
 * registry that holds the kind's keys (or that none does) is remembered per kind from its first key. A kind whose keys
 * are in no registry has no id or tags. Uses no client-only types; any thread.
 */
public final class KindDescriptions {
    private static final Map<ResourceKind<?>, Optional<Registry<?>>> REGISTRIES = new ConcurrentHashMap<>();

    private KindDescriptions() {
    }

    /** The registry id of {@code key}'s own key ({@code mekanism:hydrogen}); null when it has none. */
    public static @Nullable ResourceLocation id(KindKey<?> key) {
        if (key.key() instanceof Holder<?> holder) {
            return holder.unwrapKey().map(resourceKey -> resourceKey.location()).orElse(null);
        }
        Registry<Object> registry = registry(key);
        return registry == null ? null : registry.getKey(key.key());
    }

    /** The namespace of {@code key}'s id, else of its kind's id. */
    public static String namespace(KindKey<?> key) {
        ResourceLocation id = id(key);
        return id != null ? id.getNamespace() : key.kindId().getNamespace();
    }

    /** {@code key}'s tags as ids; empty when its kind's keys have none. Allocates; for search and settings. */
    public static List<ResourceLocation> tags(KindKey<?> key) {
        List<ResourceLocation> tags = new ArrayList<>();
        Holder<?> holder = holder(key);
        if (holder != null) {
            holder.tags().forEach(tag -> tags.add(tag.location()));
        }
        return tags;
    }

    /**
     * A name the server can send: the translation {@code <registry>.<namespace>.<path>} (as Mekanism names its
     * chemicals), falling back to the id, or the kind's id for a key without one. Screens use the kind's look instead.
     */
    public static Component name(KindKey<?> key) {
        ResourceLocation id = id(key);
        if (id == null) {
            return Component.literal(key.kindId().toString());
        }
        ResourceLocation registry = registryId(key);
        return registry == null
                ? Component.literal(id.toString())
                : Component.translatableWithFallback(Util.makeDescriptionId(registry.getPath(), id), id.toString());
    }

    private static @Nullable Holder<?> holder(KindKey<?> key) {
        if (key.key() instanceof Holder<?> holder) {
            return holder;
        }
        Registry<Object> registry = registry(key);
        return registry == null ? null : registry.wrapAsHolder(key.key());
    }

    private static @Nullable ResourceLocation registryId(KindKey<?> key) {
        if (key.key() instanceof Holder<?> holder) {
            return holder.unwrapKey().map(resourceKey -> resourceKey.registry()).orElse(null);
        }
        Registry<Object> registry = registry(key);
        return registry == null ? null : registry.key().location();
    }

    /** The registry holding {@code key}'s own key, found once per kind from its first key in one. */
    // getKey of a registry of another type answers null (or its default) for the key; registries hold singletons.
    @SuppressWarnings({"unchecked", "ReferenceEquality"})
    private static @Nullable Registry<Object> registry(KindKey<?> key) {
        Optional<Registry<?>> known = REGISTRIES.get(key.kind());
        if (known != null) {
            return (Registry<Object>) known.orElse(null);
        }
        Object own = key.key();
        for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
            // A defaulted registry (items, blocks) names every object it does not hold by its default.
            ResourceLocation id = ((Registry<Object>) registry).getKey(own);
            if (id != null && registry.get(id) == own) {
                REGISTRIES.put(key.kind(), Optional.of(registry));
                return (Registry<Object>) registry;
            }
        }
        // A kind whose keys are in no registry is looked for once.
        REGISTRIES.put(key.kind(), Optional.empty());
        return null;
    }
}
