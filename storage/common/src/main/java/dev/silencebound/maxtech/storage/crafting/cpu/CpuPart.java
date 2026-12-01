package dev.silencebound.maxtech.storage.crafting.cpu;

import dev.silencebound.maxtech.storage.research.ResearchGates;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/** The blocks that fill a crafting CPU's caps (M7 C3); see {@link CpuStats}. */
public enum CpuPart {
    /** Job steps. */
    STORAGE("storage"),
    /** Lanes: steps waiting on machines at once. */
    LANE("lane"),
    /** Crafts per dispatch: intermediates kept hot in the CPU go out in larger batches. */
    CACHE("cache"),
    /** Co-processor lanes past the tier's lane cap, the fewest per block; open from the start. */
    CO_PROCESSOR_BASIC("co_processor_basic"),
    /** More co-processor lanes per block; counts once the CPU owner's team has its research. */
    CO_PROCESSOR_ADVANCED("co_processor_advanced"),
    /** The most co-processor lanes per block; counts once the CPU owner's team has its research. */
    CO_PROCESSOR_ELITE("co_processor_elite");

    private final String name;

    CpuPart(String name) {
        this.name = name;
    }

    /** The registry name's suffix. */
    public String partName() {
        return name;
    }

    /** Whether this is a co-processor, whose lanes are held by the co-processor cap rather than the tier's. */
    public boolean coProcessor() {
        return this == CO_PROCESSOR_BASIC || this == CO_PROCESSOR_ADVANCED || this == CO_PROCESSOR_ELITE;
    }

    /** The research unlock this part needs to count; null when it always counts. */
    public @Nullable ResourceLocation unlock() {
        return switch (this) {
            case CO_PROCESSOR_ADVANCED -> ResearchGates.CO_PROCESSOR_ADVANCED;
            case CO_PROCESSOR_ELITE -> ResearchGates.CO_PROCESSOR_ELITE;
            default -> null;
        };
    }
}
