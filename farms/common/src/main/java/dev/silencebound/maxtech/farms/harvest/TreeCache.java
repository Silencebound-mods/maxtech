package dev.silencebound.maxtech.farms.harvest;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.shim.saving.CodecSavedData;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

/**
 * The trees saplings grew ({@link TreeShape}, {@link TreeGrowth#TREES} per sapling, one per seed), by sapling, saved
 * with the world in the overworld's data ({@code data/maxtech_farms_tree_harvests.dat}), so a sapling's trees are grown
 * once per world and not again after a restart. A world's own datapacks decide its trees, so the cache is per world,
 * not a config file. A tree whose feature or feature configuration changed is grown again. A sapling of a removed mod
 * fails to load with the rest kept, and the file is copied aside once (Lib's saved data rules). Server thread only.
 */
public final class TreeCache extends CodecSavedData {
    public static final Codec<TreeCache> CODEC = Codec.unboundedMap(ResourceLocation.CODEC, TreeShape.CODEC.listOf())
            .xmap(TreeCache::new, cache -> cache.shapes);
    public static final SavedDataType<TreeCache> TYPE = new SavedDataType<>(MaxtechFarms.id("tree_harvests"),
            TreeCache::new, CODEC);

    private final Map<ResourceLocation, List<TreeShape>> shapes;

    public TreeCache() {
        this(Map.of());
    }

    private TreeCache(Map<ResourceLocation, List<TreeShape>> shapes) {
        this.shapes = new HashMap<>(shapes);
    }

    /** The server's cache, loaded or new. */
    public static TreeCache of(MinecraftServer server) {
        return SavedDataType.computeIfAbsent(server.overworld().getDataStorage(), TYPE);
    }

    /** The trees {@code sapling} grew, or null before it grew them. */
    public @Nullable List<TreeShape> get(ResourceLocation sapling) {
        return shapes.get(sapling);
    }

    /** Keeps the trees {@code sapling} grew and marks the data for saving. */
    public void put(ResourceLocation sapling, List<TreeShape> trees) {
        shapes.put(sapling, List.copyOf(trees));
        setDirty();
    }

    /** Every kept sapling's trees; a copy. */
    public Map<ResourceLocation, List<TreeShape>> all() {
        return Map.copyOf(shapes);
    }
}
