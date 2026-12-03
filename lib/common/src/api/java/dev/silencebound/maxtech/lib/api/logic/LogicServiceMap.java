package dev.silencebound.maxtech.lib.api.logic;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.jetbrains.annotations.ApiStatus;

/**
 * A host's {@link LogicServices} kept in a map: one {@link Optional} per service, made when it is put, so a lookup
 * allocates nothing and a hit returns the same instance every time. Fill it before the host's first run; reads from any
 * thread are safe once filling is over, filling is not thread-safe.
 */
@ApiStatus.Experimental
public final class LogicServiceMap implements LogicServices {
    private final Map<Class<?>, Optional<?>> services = new HashMap<>();

    /** Offers {@code service} as {@code type}, replacing an earlier one; returns this map. */
    public <T> LogicServiceMap put(Class<T> type, T service) {
        services.put(type, Optional.of(type.cast(service)));
        return this;
    }

    // put stores an Optional of the class it is keyed by, so the cast holds.
    @SuppressWarnings("unchecked")
    @Override
    public <T> Optional<T> service(Class<T> type) {
        Optional<?> found = services.get(type);
        return found != null ? (Optional<T>) found : Optional.empty();
    }
}
