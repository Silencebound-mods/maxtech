package dev.silencebound.maxtech.storage.crafting;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.network.NetworkState;

/**
 * What a network can craft: a provider pattern or generator makes it ({@code NetworkPatterns}), or an enabled Recipe
 * Book recipe with a reachable worker has it as main output ({@code RecipeIndex}), linked networks' included. Server
 * thread.
 */
public final class Craftables {
    private Craftables() {
    }

    /** Whether some pattern, generator or Recipe Book recipe makes {@code key}; allocation-free without links. */
    public static boolean isCraftable(NetworkState network, StoredKey<?> key) {
        return network.patterns().isCraftable(key) || !network.recipes().snapshot().recipesFor(key).isEmpty();
    }
}
