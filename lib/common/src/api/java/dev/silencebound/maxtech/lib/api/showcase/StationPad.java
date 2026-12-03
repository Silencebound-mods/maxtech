package dev.silencebound.maxtech.lib.api.showcase;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.ApiStatus;

/**
 * A station's pad in the showroom, handed to its {@link StationBuild} and its {@link StepCheck}s. Builds go through the
 * zone helpers, which refuse positions outside their zone, so a station keeps to the template ({@link PadTemplate}) and
 * the hall's layout check passes. Server thread only; valid while the build or check runs.
 */
@ApiStatus.Experimental
public interface StationPad {
    /** The showroom level the pad is in. */
    ServerLevel level();

    /** The pad's north-west corner on top of the floor: pad-local (0, 0, 0). */
    BlockPos origin();

    /** The station being built or checked. */
    ShowcaseStation station();

    /** The player the station is built for, or empty for the smoke test and resets. */
    Optional<ServerPlayer> player();

    /**
     * The level position of zone-relative ({@code dx}, {@code dy}, {@code dz}) in {@code zone}.
     *
     * @throws IllegalArgumentException
     *             if the position lies outside the zone
     */
    BlockPos pos(PadZone zone, int dx, int dy, int dz);

    /**
     * The level position of pad-local ({@code x}, {@code y}, {@code z}), for checks that read the build; builds use
     * {@link #pos(PadZone, int, int, int)}.
     */
    BlockPos at(int x, int y, int z);

    /**
     * Places {@code state} at zone-relative ({@code dx}, {@code dy}, {@code dz}) in {@code zone}, with block updates.
     * Returns the level position.
     *
     * @throws IllegalArgumentException
     *             if the position lies outside the zone
     */
    BlockPos place(PadZone zone, int dx, int dy, int dz, BlockState state);

    /** The block entity of type {@code type} at {@code pos}, or empty if there is none of that type. */
    <T extends BlockEntity> Optional<T> blockEntity(BlockPos pos, Class<T> type);

    /**
     * Puts the numbered floor marker of checklist step {@code step} (from 1) on top of zone-relative ({@code dx},
     * {@code dz}) in {@code zone}, at the zone's bottom layer, next to the blocks the step is about. Not for
     * {@link PadZone#FLOOR} or {@link PadZone#PLATFORM}.
     *
     * @throws IllegalArgumentException
     *             if the step is not one of the station's, the position lies outside the zone or the zone is the floor
     *             or the platform
     */
    void marker(int step, PadZone zone, int dx, int dz);

    /**
     * Hangs a fixed item frame showing {@code item} at zone-relative ({@code dx}, {@code dy}, {@code dz}) in
     * {@code zone}, facing {@code facing} and hanging on the block behind it; for showing a station's inputs instead of
     * loose chests.
     *
     * @throws IllegalArgumentException
     *             if the position lies outside the zone
     */
    void itemFrame(PadZone zone, int dx, int dy, int dz, Direction facing, ItemStack item);

    /** Notes a problem with the build, such as a missing block entity; the player who built it sees it in chat. */
    void warn(String message);
}
