package dev.silencebound.maxtech.storage.api.crafting;

import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongMaps;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.List;
import org.jetbrains.annotations.ApiStatus;

/**
 * Something on a storage network that runs patterns: Storage's pattern provider, and from M7b routed crafting pipes.
 * The network collects the patterns of every provider; a crafting job sends each step to a provider that has the step's
 * pattern and is free.
 *
 * <p>
 * Outputs need no callback: whatever the provider pulls from the machine, or a machine pushes into an interface, enters
 * the network, and running jobs count it against what they expect.
 *
 * <p>
 * Server thread only, never per tick.
 * <p>
 * Experimental (Storage 0.5.0): may change in any Storage minor version, also after 1.0.
 */
@ApiStatus.Experimental
public interface PatternProvider {
    /** The patterns this provider runs; empty when it has none. */
    List<CraftingPattern> patterns();

    /**
     * Whether the provider can take a batch of {@code pattern} now: it has the pattern, its target accepts input and,
     * in blocking mode, its target is empty.
     */
    boolean canAccept(CraftingPattern pattern);

    /**
     * Hands over the inputs for {@code crafts} crafts of {@code pattern}. All or nothing: either the provider takes
     * every input and returns true, or takes nothing and returns false, so the caller keeps the inputs. The network
     * calls this method (since Storage 0.10.0).
     *
     * <p>
     * The default hands the inputs to {@link #push(CraftingPattern, int, Object2LongMap)} as stack keys, for providers
     * written before 0.10.0; it allocates one map per call. A key that is not an item or a fluid is refused (false)
     * without calling it. The network passes items and fluids only, never energy or unknown resources.
     *
     * @param inputs
     *            the resolved key for each input with its total amount for all crafts; the caller owns the map
     */
    default boolean pushKinds(CraftingPattern pattern, int crafts, Object2LongMap<KindKey<?>> inputs) {
        Object2LongOpenHashMap<StackKey> stacks = new Object2LongOpenHashMap<>(inputs.size());
        for (Object2LongMap.Entry<KindKey<?>> entry : Object2LongMaps.fastIterable(inputs)) {
            if (!(entry.getKey().key() instanceof StackKey stack)) {
                return false;
            }
            stacks.addTo(stack, entry.getLongValue());
        }
        return push(pattern, crafts, stacks);
    }

    /**
     * {@link #pushKinds} with the inputs as stack keys: how providers took inputs before Storage 0.10.0. The network no
     * longer calls it; the default {@code pushKinds} does. Refuses everything (false) by default, so a provider
     * overrides one of the two.
     *
     * @param inputs
     *            the resolved item or fluid key for each input with its total amount for all crafts; the caller owns
     *            the map
     * @deprecated since Storage 0.10.0; override {@link #pushKinds} instead
     */
    @Deprecated(since = "0.10.0")
    default boolean push(CraftingPattern pattern, int crafts, Object2LongMap<StackKey> inputs) {
        return false;
    }
}
