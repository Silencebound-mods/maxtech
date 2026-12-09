package dev.silencebound.maxtech.farms.harvest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The blocks of one tree a sapling grew in a scratch level ({@link TreeGrowth}): each block state above the ground with
 * how often the tree has it, the configured feature that grew it and a hash of the feature's configuration
 * ({@link TreeGrowth#fingerprint}), so a pack that changes the sapling's tree, or the feature under the same id, grows
 * it again. Saved in {@link TreeCache}. Immutable; any thread.
 *
 * @param feature
 *            the configured feature's id
 * @param fingerprint
 *            the hash of the feature's encoded configuration, 0 when it does not encode
 * @param blocks
 *            the tree's blocks by state, at least one
 */
public record TreeShape(ResourceLocation feature, int fingerprint, List<Blocks> blocks) {
    /** {@code count} blocks of {@code state}. */
    public record Blocks(BlockState state, int count) {
        public static final Codec<Blocks> CODEC = RecordCodecBuilder.create(instance -> instance
                .group(BlockState.CODEC.fieldOf("state").forGetter(Blocks::state),
                        Codec.intRange(1, ScratchLevel.MAX_BLOCKS).fieldOf("count").forGetter(Blocks::count))
                .apply(instance, Blocks::new));
    }

    public static final Codec<TreeShape> CODEC = RecordCodecBuilder.create(instance -> instance
            .group(ResourceLocation.CODEC.fieldOf("feature").forGetter(TreeShape::feature),
                    Codec.INT.fieldOf("fingerprint").forGetter(TreeShape::fingerprint),
                    Blocks.CODEC.listOf().fieldOf("blocks").forGetter(TreeShape::blocks))
            .apply(instance, TreeShape::new));

    public TreeShape {
        blocks = List.copyOf(blocks);
    }

    /** How many blocks of {@code block} the tree has, in any state. */
    public int count(Block block) {
        int count = 0;
        for (Blocks entry : blocks) {
            if (entry.state().is(block)) {
                count += entry.count();
            }
        }
        return count;
    }
}
