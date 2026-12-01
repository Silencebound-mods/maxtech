package dev.silencebound.maxtech.lib.api.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * One entry of a research tree, a value of the tree's datapack registry ({@link TreeSpec#registryKey}, files at
 * {@code data/<namespace>/<tree namespace>/<tree path>/<name>.json}; loaded with the world and synced to clients).
 * JSON:
 *
 * <pre>
 * {"branch": "memory", "order": 1, "tier": 2, "icon": "maxtech_storage:memory_module_1",
 *  "requires": ["maxtech_storage:logic_mask"],
 *  "any_of": [{"type": "task", "task": "store_items", "count": 4096}, {"type": "points", "cost": 150}],
 *  "unlocks": ["maxtech_storage:memory_module_2"]}
 * </pre>
 *
 * An entry without options is complete from the start (a tree's start entries). An entry with {@code "enabled": false}
 * is dropped from the tree: entries that require it ignore the requirement, and its own id and its unlocks are open for
 * everyone. Immutable; any thread.
 *
 * @param tab
 *            the screen tab it is listed on; empty for a tree without tabs
 * @param branch
 *            the branch it is listed under
 * @param order
 *            its row within the branch, lowest first (ties by id)
 * @param tier
 *            its step on the tree's tier ladder, within {@link TreeSpec#minTier} and {@link TreeSpec#maxTier}
 * @param icon
 *            an item id drawn beside its name; empty draws a blank
 * @param requires
 *            entries that must be complete before this one can complete; unknown and disabled ones are ignored
 * @param anyOf
 *            the options, any one of which completes it
 * @param unlocks
 *            the unlock ids it grants ({@link Gate}); its own id is always granted too
 * @param enabled
 *            false drops the entry and opens what it grants
 */
@ApiStatus.Experimental
public record ResearchEntry(String tab, String branch, int order, int tier, Optional<ResourceLocation> icon,
        List<ResourceLocation> requires, List<ResearchOption> anyOf, List<ResourceLocation> unlocks, boolean enabled) {
    /** The most requirements and options an entry may list, so a broken data pack cannot build huge entries. */
    public static final int MAX_LIST = 16;
    /** The most unlock ids an entry may list. */
    public static final int MAX_UNLOCKS = 64;

    /** Copies the lists, so the entry stays immutable. */
    public ResearchEntry {
        requires = List.copyOf(requires);
        anyOf = List.copyOf(anyOf);
        unlocks = List.copyOf(unlocks);
    }

    /**
     * The codec of entries whose options {@code options} reads and whose tier lies in {@code minTier..maxTier}; a tree
     * builds its own ({@link TreeSpec#entryCodec}).
     */
    public static Codec<ResearchEntry> codec(Codec<ResearchOption> options, int minTier, int maxTier) {
        return RecordCodecBuilder.create(instance -> instance
                .group(Codec.STRING.optionalFieldOf("tab", "").forGetter(ResearchEntry::tab),
                        Codec.STRING.fieldOf("branch").forGetter(ResearchEntry::branch),
                        Codec.INT.optionalFieldOf("order", 0).forGetter(ResearchEntry::order),
                        Codec.intRange(minTier, maxTier).optionalFieldOf("tier", minTier)
                                .forGetter(ResearchEntry::tier),
                        ResourceLocation.CODEC.optionalFieldOf("icon").forGetter(ResearchEntry::icon),
                        ResourceLocation.CODEC.sizeLimitedListOf(MAX_LIST).optionalFieldOf("requires", List.of())
                                .forGetter(ResearchEntry::requires),
                        options.sizeLimitedListOf(MAX_LIST).optionalFieldOf("any_of", List.of())
                                .forGetter(ResearchEntry::anyOf),
                        ResourceLocation.CODEC.sizeLimitedListOf(MAX_UNLOCKS).optionalFieldOf("unlocks", List.of())
                                .forGetter(ResearchEntry::unlocks),
                        Codec.BOOL.optionalFieldOf("enabled", true).forGetter(ResearchEntry::enabled))
                .apply(instance, ResearchEntry::new));
    }

    /** The lang key of the name of entry {@code id}: {@code research.<namespace>.<path>}. */
    public static String nameKey(ResourceLocation id) {
        return "research." + id.getNamespace() + "." + id.getPath();
    }
}
