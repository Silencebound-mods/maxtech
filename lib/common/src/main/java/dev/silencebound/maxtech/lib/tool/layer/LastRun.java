package dev.silencebound.maxtech.lib.tool.layer;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What the layer's last run changed, kept on the layer so it can be taken back: the conduit laid and, per cell that got
 * a conduit, what the layer did there and what was there before. Immutable; any thread.
 *
 * @param dimension
 *            the level the run is in
 * @param conduit
 *            the conduit item laid
 * @param cells
 *            the cells that got a conduit, in laying order
 */
public record LastRun(ResourceKey<Level> dimension, Item conduit, List<Cell> cells) {
    private static final Codec<LayerPlan.Step> STEP_CODEC = Codec.STRING.xmap(
            name -> LayerPlan.Step.valueOf(name.toUpperCase(Locale.ROOT)),
            step -> step.name().toLowerCase(Locale.ROOT));

    /** One cell that got a conduit: {@link LayerPlan.Step#PLACE}, {@code DIG} or {@code COVER}. */
    public record Cell(BlockPos pos, LayerPlan.Step step, BlockState before) {
        static final Codec<Cell> CODEC = RecordCodecBuilder
                .create(instance -> instance.group(BlockPos.CODEC.fieldOf("pos").forGetter(Cell::pos),
                        STEP_CODEC.fieldOf("step").forGetter(Cell::step),
                        BlockState.CODEC.fieldOf("before").forGetter(Cell::before)).apply(instance, Cell::new));
    }

    public static final Codec<LastRun> CODEC = RecordCodecBuilder
            .create(instance -> instance
                    .group(Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(LastRun::dimension),
                            BuiltInRegistries.ITEM.byNameCodec().fieldOf("conduit").forGetter(LastRun::conduit),
                            Cell.CODEC.listOf().fieldOf("cells").forGetter(LastRun::cells))
                    .apply(instance, LastRun::new));

    public LastRun {
        cells = List.copyOf(cells);
    }
}
