package dev.silencebound.maxtech.storage.shim.models;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.world.level.block.Block;

/**
 * 26.1's {@code MultiVariantGenerator}: a {@code variants} block state file. A dispatch of {@link MultiVariant}s picks
 * the models (once), a dispatch of {@link VariantMutator}s turns them; each further dispatch multiplies the selectors.
 */
public final class MultiVariantGenerator implements BlockStateGenerator {
    private final Block block;
    /** Selector (empty for every state) to its variants. */
    private List<Map.Entry<String, MultiVariant>> entries;

    private MultiVariantGenerator(Block block, List<Map.Entry<String, MultiVariant>> entries) {
        this.block = block;
        this.entries = entries;
    }

    /** A block whose models a {@link MultiVariant} dispatch picks next. */
    public static MultiVariantGenerator dispatch(Block block) {
        return new MultiVariantGenerator(block, List.of());
    }

    public static MultiVariantGenerator dispatch(Block block, MultiVariant variant) {
        return new MultiVariantGenerator(block, List.of(Map.entry("", variant)));
    }

    public MultiVariantGenerator with(PropertyDispatch<?> dispatch) {
        List<Map.Entry<String, MultiVariant>> next = new ArrayList<>();
        if (entries.isEmpty()) {
            for (Map.Entry<String, ?> entry : dispatch.entries) {
                if (!(entry.getValue() instanceof MultiVariant variant)) {
                    throw new IllegalStateException("The first dispatch of " + block + " must pick models");
                }
                next.add(Map.entry(entry.getKey(), variant));
            }
        } else {
            for (Map.Entry<String, MultiVariant> mine : entries) {
                for (Map.Entry<String, ?> entry : dispatch.entries) {
                    String selector = selector(mine.getKey(), entry.getKey());
                    if (!(entry.getValue() instanceof VariantMutator mutator)) {
                        throw new IllegalStateException("A later dispatch of " + block + " must change variants");
                    }
                    next.add(Map.entry(selector, mine.getValue().with(mutator)));
                }
            }
        }
        entries = List.copyOf(next);
        return this;
    }

    /** Both selectors' terms, sorted by property name as 26.1 writes them ({@code facing=north,mode=import}). */
    private static String selector(String first, String second) {
        if (first.isEmpty()) {
            return second;
        }
        List<String> terms = new ArrayList<>(List.of(first.split(",")));
        terms.addAll(List.of(second.split(",")));
        terms.sort(null);
        return String.join(",", terms);
    }

    @Override
    public Block block() {
        return block;
    }

    @Override
    public JsonObject toJson() {
        if (entries.isEmpty()) {
            throw new IllegalStateException("No models picked for " + block);
        }
        JsonObject variants = new JsonObject();
        for (Map.Entry<String, MultiVariant> entry : entries) {
            variants.add(entry.getKey(), entry.getValue().toJson());
        }
        JsonObject json = new JsonObject();
        json.add("variants", variants);
        return json;
    }
}
