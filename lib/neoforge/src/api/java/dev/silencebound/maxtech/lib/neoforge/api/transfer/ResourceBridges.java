package dev.silencebound.maxtech.lib.neoforge.api.transfer;

import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.ApiStatus;

/**
 * The {@link ResourceBridge} of each resource type. Register during mod construction; lookups are safe from any thread
 * and meant for when a port builds its caches, not per operation.
 */
@ApiStatus.Experimental
public final class ResourceBridges {
    private static final Map<ResourceType<?>, ResourceBridge<?>> BRIDGES = new ConcurrentHashMap<>();

    private ResourceBridges() {
    }

    /** Sets {@code kind}'s bridge; throws {@link IllegalArgumentException} if it has one. */
    public static <K> void register(ResourceType<K> kind, ResourceBridge<K> bridge) {
        if (BRIDGES.putIfAbsent(kind, bridge) != null) {
            throw new IllegalArgumentException(kind + " already has a transfer bridge");
        }
    }

    /** {@code kind}'s bridge, or empty if none is registered (energy, or a type nothing bridges). */
    @SuppressWarnings("unchecked") // register pairs each type with a bridge of its own key type
    public static <K> Optional<ResourceBridge<K>> get(ResourceType<K> kind) {
        return Optional.ofNullable((ResourceBridge<K>) BRIDGES.get(kind));
    }
}
