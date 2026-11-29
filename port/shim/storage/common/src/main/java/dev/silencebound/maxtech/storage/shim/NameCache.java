package dev.silencebound.maxtech.storage.shim;

import com.mojang.authlib.GameProfile;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.GameProfileCache;
import org.jspecify.annotations.Nullable;

/**
 * Port only: 26.1's {@code server.services().nameToIdCache()}. 1.21.1's profile cache is {@code null} on servers
 * without services (the GameTest server), where every lookup finds nothing. A name lookup asks Mojang's profile
 * service for a name the cache does not know and blocks, as 26.1's does: never on the server thread.
 */
public final class NameCache {
    private final @Nullable GameProfileCache cache;

    private NameCache(@Nullable GameProfileCache cache) {
        this.cache = cache;
    }

    /** {@code server}'s cache. Any thread. */
    public static NameCache of(MinecraftServer server) {
        return new NameCache(server.getProfileCache());
    }

    /** The cached profile of {@code id}, if any; never a remote lookup. */
    public Optional<GameProfile> get(UUID id) {
        return cache == null ? Optional.empty() : cache.get(id);
    }

    /** The profile named {@code name}, from the cache or Mojang's profile service; blocks for the latter. */
    public Optional<GameProfile> get(String name) {
        return cache == null ? Optional.empty() : cache.get(name);
    }
}
