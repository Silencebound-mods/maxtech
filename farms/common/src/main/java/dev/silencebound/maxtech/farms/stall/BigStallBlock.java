package dev.silencebound.maxtech.farms.stall;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.jspecify.annotations.Nullable;

/**
 * The big stall (FM6 item 3e): a {@link StallBlock} two blocks wide (two positions in its row), three long and three
 * tall, for the animals whose vanilla model does not fit the normal stall (the horse, the camel, the llama:
 * {@link StallContent#BIG_ANIMALS}). It joins a stall row like a normal stall, in a mixed row too. Placed, broken and
 * dropped as one unit like a stall.
 */
public final class BigStallBlock extends StallBlock {
    private static final MapCodec<BigStallBlock> CODEC = simpleCodec(BigStallBlock::new);

    public BigStallBlock(Properties properties) {
        super(properties);
    }

    @Override
    public StallSize size() {
        return StallSize.BIG;
    }

    @Override
    protected @Nullable IntegerProperty sideProperty() {
        return SIDE;
    }

    @Override
    protected IntegerProperty depthProperty() {
        return BIG_DEPTH;
    }

    @Override
    protected IntegerProperty levelProperty() {
        return BIG_LEVEL;
    }

    @Override
    protected MapCodec<? extends StallBlock> codec() {
        return CODEC;
    }
}
