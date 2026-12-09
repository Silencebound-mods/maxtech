package dev.silencebound.maxtech.farms.harvest;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.shim.saving.CodecSavedData;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

/**
 * The trees saplings grew ({@link TreeShape}), by sapling, saved with the world in the overworld's data
 * ({@code data/maxtech_farms_tree_harvests.dat}), so a sapling's tree is grown once per world and not again after a
 * restart. A world's own datapacks decide its trees, so the cache is per world, not a config file. An entry whose
 * feature no longer is the sapling's is grown again. Server thread only.
 */
public final class TreeCache extends CodecSavedData {
    public static final Codec<TreeCache> CODEC = Codec.unboundedMap(ResourceLocation.CODEC, TreeShape.CODEC)
            .xmap(TreeCache::new, cache -> cache.shapes);
    public static final SavedDataType<TreeCache> TYPE = new SavedDataType<>(MaxtechFarms.id("tree_harvests"),
            TreeCache::new, CODEC);

    private final Map<ResourceLocation, TreeShape> shapes;

    public TreeCache() {
        this(Map.of());
    }

    private TreeCache(Map<ResourceLocation, TreeShape> shapes) {
        this.shapes = new HashMap<>(shapes);
    }

    /** The server's cache, loaded or new. */
    public static TreeCache of(MinecraftServer server) {
        return SavedDataType.computeIfAbsent(server.overworld().getDataStorage(), TYPE);
    }

    /** The tree {@code sapling} grew, or null before it grew one. */
    public @Nullable TreeShape get(ResourceLocation sapling) {
        return shapes.get(sapling);
    }

    /** Keeps the tree {@code sapling} grew and marks the data for saving. */
    public void put(ResourceLocation sapling, TreeShape shape) {
        shapes.put(sapling, shape);
        setDirty();
    }

    /** Every kept tree, by sapling; a copy. */
    public Map<ResourceLocation, TreeShape> all() {
        return Map.copyOf(shapes);
    }
}
