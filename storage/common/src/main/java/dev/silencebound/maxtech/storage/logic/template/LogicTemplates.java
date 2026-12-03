package dev.silencebound.maxtech.storage.logic.template;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.storage.logic.LogicGraph;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * The rule templates the server loaded from data packs, ordered by file id (namespace, then path). The mod that hosts
 * the logic blocks makes one with its graph codec and loads the files into it; a reload replaces them all at once, and
 * the controller's Templates list asks for them each time it opens. Safe to read from any thread (the list is swapped
 * whole); written on the server thread.
 *
 * @param <K>
 *            what items are in the templates' graphs
 */
public final class LogicTemplates<K> {
    /** One loaded template file. */
    public record Entry<K>(ResourceLocation id, LogicTemplate<K> template) {
    }

    private final Codec<LogicTemplate<K>> codec;
    private volatile List<Entry<K>> templates = List.of();

    /** Templates whose graphs read and write with {@code graphCodec}. */
    public LogicTemplates(Codec<LogicGraph<K>> graphCodec) {
        this.codec = LogicTemplate.codec(graphCodec);
    }

    /** The codec of a template file. */
    public Codec<LogicTemplate<K>> codec() {
        return codec;
    }

    /** Takes the templates of a (re)load, replacing all earlier ones. */
    public void apply(Map<ResourceLocation, LogicTemplate<K>> loaded) {
        List<Entry<K>> sorted = new ArrayList<>(loaded.size());
        for (Map.Entry<ResourceLocation, LogicTemplate<K>> entry : loaded.entrySet()) {
            sorted.add(new Entry<>(entry.getKey(), entry.getValue()));
        }
        // By the id as text: ResourceLocation#compareTo compares the path first.
        sorted.sort(Comparator.comparing(entry -> entry.id().toString()));
        templates = List.copyOf(sorted);
    }

    /** Every loaded template, by file id. */
    public List<Entry<K>> all() {
        return templates;
    }

    /** The template in file {@code id}; empty when no pack has it (any more). */
    public Optional<LogicTemplate<K>> get(ResourceLocation id) {
        for (Entry<K> entry : templates) {
            if (entry.id().equals(id)) {
                return Optional.of(entry.template());
            }
        }
        return Optional.empty();
    }
}
