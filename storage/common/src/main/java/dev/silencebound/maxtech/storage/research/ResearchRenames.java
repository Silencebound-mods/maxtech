package dev.silencebound.maxtech.storage.research;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * Research node ids of the shipped tree that were renamed or gated since an earlier release, given to the tree's spec
 * ({@link StorageResearch#TREE}). Lib applies them on every load of the tree's progress and on the import of a save
 * from before the move ({@link LegacyResearchImport}): a team that completed an old node has the new one completed as
 * well, so renaming a node never costs a save its progress, and the old id stays for a data pack that still ships it.
 */
final class ResearchRenames {
    /** M7R item 8: the controller cluster's three nodes became the multiblock controller's size steps. */
    static final Map<ResourceLocation, ResourceLocation> RENAMED = Map.of(MaxtechStorage.id("cluster_expansion_1"),
            MaxtechStorage.id("controller_size_1"), MaxtechStorage.id("cluster_expansion_2"),
            MaxtechStorage.id("controller_size_2"), MaxtechStorage.id("cluster_expansion_3"),
            MaxtechStorage.id("controller_size_3"));

    /**
     * Nodes of the shipped tree that gained a prerequisite which gates what they unlock, node to prerequisite. M7R item
     * 8: Efficient Power (the efficiency core and surge regulator cards) follows Upgrade Cards (the card slots). A team
     * that completed such a node without the prerequisite gets the node back as a skip token instead: it keeps the
     * progress but holds no card unlock without the slot unlock, and it can spend the token once it has the
     * prerequisite. Never more than the old tree gave, and nothing lost.
     */
    static final Map<ResourceLocation, ResourceLocation> GATED = Map.of(MaxtechStorage.id("efficient_power"),
            MaxtechStorage.id("controller_cards"));

    private ResearchRenames() {
    }
}
