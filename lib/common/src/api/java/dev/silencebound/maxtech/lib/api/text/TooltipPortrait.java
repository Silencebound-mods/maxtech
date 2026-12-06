package dev.silencebound.maxtech.lib.api.text;

import java.util.Optional;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * A picture beside a tooltip's rows ({@link TooltipBuilder#portrait}): a box at the tooltip's top left, as tall as
 * {@link #height()} or the rows, whichever is taller, with the item's name and every row of the tooltip to its right.
 * It shows a mob (a fresh, unmoving one of the entity type, turned three quarters to the viewer), an item's model or a
 * block state's model. A mob that cannot be drawn (no client level, not a living entity, or its renderer failed once)
 * shows the {@link #item() item} instead. Text-only views show nothing for it.
 *
 * <p>
 * Immutable as long as nobody changes {@link #item()}; any thread. Drawn on the client only, where the mob is made once
 * per type and level and kept.
 */
@ApiStatus.Experimental
public final class TooltipPortrait {
    /** The default width in GUI pixels, frame included. */
    public static final int WIDTH = 52;
    /** The default height in GUI pixels, frame included. */
    public static final int HEIGHT = 66;
    /** The smallest width or height; smaller sizes are raised to it. */
    public static final int MIN_SIZE = 18;
    /** The largest width or height; larger sizes are lowered to it. */
    public static final int MAX_SIZE = 128;

    private final @Nullable EntityType<?> entity;
    private final @Nullable BlockState block;
    private final ItemStack item;
    private final int width;
    private final int height;

    private TooltipPortrait(@Nullable EntityType<?> entity, @Nullable BlockState block, ItemStack item, int width,
            int height) {
        this.entity = entity;
        this.block = block;
        this.item = item;
        this.width = Math.clamp(width, MIN_SIZE, MAX_SIZE);
        this.height = Math.clamp(height, MIN_SIZE, MAX_SIZE);
    }

    /** A mob of {@code type}; when it cannot be drawn, its spawn egg (or nothing, for a type without one). */
    public static TooltipPortrait entity(EntityType<?> type) {
        SpawnEggItem egg = SpawnEggItem.byId(type);
        return entity(type, egg == null ? ItemStack.EMPTY : new ItemStack(egg));
    }

    /** A mob of {@code type}; when it cannot be drawn, {@code fallback} (empty for nothing). */
    public static TooltipPortrait entity(EntityType<?> type, ItemStack fallback) {
        return new TooltipPortrait(type, null, fallback, WIDTH, HEIGHT);
    }

    /** {@code stack}'s item model, drawn as large as the box allows. */
    public static TooltipPortrait item(ItemStack stack) {
        return new TooltipPortrait(null, null, stack, WIDTH, HEIGHT);
    }

    /** {@code state}'s block model (a crop at its stage, a block), turned as a block in an inventory. */
    public static TooltipPortrait block(BlockState state) {
        return new TooltipPortrait(null, state, ItemStack.EMPTY, WIDTH, HEIGHT);
    }

    /**
     * This portrait at {@code width} by {@code height} GUI pixels, each clamped to {@link #MIN_SIZE} to
     * {@link #MAX_SIZE}.
     */
    public TooltipPortrait size(int width, int height) {
        return new TooltipPortrait(entity, block, item, width, height);
    }

    /** The mob's type; empty for an item or block portrait. */
    public Optional<EntityType<?>> entity() {
        return Optional.ofNullable(entity);
    }

    /** The block state shown; empty for a mob or item portrait. */
    public Optional<BlockState> block() {
        return Optional.ofNullable(block);
    }

    /** The item shown, or for a mob the item shown when the mob cannot be; may be empty (then nothing is shown). */
    public ItemStack item() {
        return item;
    }

    /** The width in GUI pixels, frame included. */
    public int width() {
        return width;
    }

    /** The height in GUI pixels, frame included. */
    public int height() {
        return height;
    }
}
