package dev.silencebound.maxtech.storage.showcase;

import dev.silencebound.maxtech.lib.api.conduit.ConduitType;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.api.showcase.PadTemplate;
import dev.silencebound.maxtech.lib.api.showcase.PadZone;
import dev.silencebound.maxtech.lib.api.showcase.StationPad;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.creative.CreativeEnergyContent;
import dev.silencebound.maxtech.storage.drive.DriveBlockEntity;
import dev.silencebound.maxtech.storage.part.PartType;
import dev.silencebound.maxtech.storage.port.PortContent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Builds a Storage station on its pad by zone ({@link PadZone}): every position goes through {@link StationPad#pos},
 * which refuses one outside its zone, and then through {@link Site}, which does the work. Cables in the floor and the
 * platform replace the block there. Devices are unowned, so research never gates them; the build's problems reach the
 * player through {@link StationPad#warn}.
 *
 * <p>
 * Most stations share one network ({@link #network}): a tier-4 spine in the floor from the front to the platform, a
 * cross bar in the floor under the device row (pad z {@link #ROW_Z}) through outputs, controls and inputs, a row of
 * cable in the platform under the machinery (machinery dz {@link #MACHINE_DZ}), and the controller with a creative
 * source behind it in the middle of that row. Devices in the zones' row ({@link #ROW}) and on the platform row sit on
 * those cables. Server thread.
 */
final class Kit {
    /**
     * Zone dz of the device row in the outputs, controls and inputs zones: pad z 3, over the cross bar, the back row of
     * the two-deep controls zone.
     */
    static final int ROW = 1;
    /** Pad z of the device row. */
    static final int ROW_Z = 3;
    /** Machinery dz of the platform's cable row and the devices on it: pad z 11. */
    static final int MACHINE_DZ = 2;
    /** Machinery dx of the controller, the middle of the platform row: pad x 7. */
    static final int HUB_DX = 5;

    final StationPad pad;
    final ServerLevel level;
    final Site site;

    Kit(StationPad pad) {
        this.pad = pad;
        this.level = pad.level();
        BlockPos origin = pad.origin();
        // Work queued by an earlier build of this pad would act on the new blocks.
        Later.drop(level, new AABB(origin.getX(), origin.getY() - 1, origin.getZ(), origin.getX() + PadTemplate.SIZE,
                origin.getY() + PadTemplate.HEIGHT, origin.getZ() + PadTemplate.SIZE));
        this.site = new Site(level, origin, OwnerRecord.UNOWNED, new Warnings(pad));
        pad.player().ifPresent(player -> {
            if (StorageShowcase.devBuild()) {
                // Dev runs keep the old showcase command's habit: the builder's team has every research.
                Site.completeResearch(player);
            }
        });
    }

    /** Hands each warning to the pad, which shows it to the player who built the station. */
    private static final class Warnings extends ArrayList<String> {
        private static final long serialVersionUID = 1L;
        private final transient StationPad pad;

        Warnings(StationPad pad) {
            this.pad = pad;
        }

        @Override
        public boolean add(String warning) {
            pad.warn(warning);
            return super.add(warning);
        }
    }

    /** The pad-local offset of a zone position. */
    BlockPos local(PadZone zone, int dx, int dy, int dz) {
        return pad.pos(zone, dx, dy, dz).subtract(pad.origin());
    }

    BlockPos pos(PadZone zone, int dx, int dy, int dz) {
        return pad.pos(zone, dx, dy, dz);
    }

    /** The standard network's controller on {@code pad}. */
    static BlockPos hub(StationPad pad) {
        return pad.pos(PadZone.MACHINERY, HUB_DX, 0, MACHINE_DZ);
    }

    /** The controller at machinery dx {@code hubDx} of the platform row on {@code pad}. */
    static Checks.At hubAt(int hubDx) {
        return new Checks.At(PadZone.MACHINERY, hubDx, 0, MACHINE_DZ);
    }

    /** A zone position of the outputs, controls or inputs row ({@link #ROW}) or the platform row. */
    BlockPos row(PadZone zone, int dx) {
        return pos(zone, dx, 0, zone == PadZone.MACHINERY ? MACHINE_DZ : ROW);
    }

    /**
     * Lays the standard network ({@link Kit}) and returns its controller. With {@code source} false the network has no
     * creative source, for a station that brings its own energy.
     */
    BlockPos network(boolean source) {
        return network(HUB_DX, source);
    }

    /** {@link #network(boolean)} with the controller at machinery dx {@code hubDx} of the platform row. */
    BlockPos network(int hubDx, boolean source) {
        for (int dz = 1; dz <= 10; dz++) {
            cable(PadZone.FLOOR, 6, 0, dz, 4);
        }
        for (int dx = 0; dx <= 12; dx++) {
            if (dx != 6) {
                cable(PadZone.FLOOR, dx, 0, ROW_Z - PadZone.FLOOR.z(), 4);
            }
        }
        platformRow(0, 10);
        BlockPos controller = place(PadZone.MACHINERY, hubDx, 0, MACHINE_DZ, ControllerContent.CONTROLLER.get(), null);
        if (source) {
            place(PadZone.MACHINERY, hubDx, 0, MACHINE_DZ + 1, CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get(),
                    null);
        }
        return controller;
    }

    BlockPos network() {
        return network(true);
    }

    /** Tier-4 cable in the platform's cable row from machinery dx {@code from} to {@code to}, both included. */
    void platformRow(int from, int to) {
        for (int dx = from; dx <= to; dx++) {
            cable(PadZone.PLATFORM, dx, 0, MACHINE_DZ, 4);
        }
    }

    BlockPos place(PadZone zone, int dx, int dy, int dz, Block block, @Nullable Direction facing) {
        BlockPos at = local(zone, dx, dy, dz);
        return site.place(at.getX(), at.getY(), at.getZ(), block, facing);
    }

    BlockPos set(PadZone zone, int dx, int dy, int dz, BlockState state) {
        return pad.place(zone, dx, dy, dz, state);
    }

    /** A cable of {@code tier} (1 to 4); in the floor or the platform it replaces the block there. */
    BlockPos cable(PadZone zone, int dx, int dy, int dz, int tier) {
        return cable(zone, dx, dy, dz, type(tier), null);
    }

    BlockPos cable(PadZone zone, int dx, int dy, int dz, ConduitType type, @Nullable DyeColor colour) {
        BlockPos at = local(zone, dx, dy, dz);
        if (zone == PadZone.FLOOR || zone == PadZone.PLATFORM) {
            site.set(at.getX(), at.getY(), at.getZ(), Blocks.AIR.defaultBlockState());
        }
        site.cable(at.getX(), at.getY(), at.getZ(), type, colour);
        return site.pos(at.getX(), at.getY(), at.getZ());
    }

    static ConduitType type(int tier) {
        return switch (tier) {
            case 1 -> CableContent.STORAGE_CABLE_TIER_1.type().get();
            case 2 -> CableContent.STORAGE_CABLE_TIER_2.type().get();
            case 3 -> CableContent.STORAGE_CABLE_TIER_3.type().get();
            default -> CableContent.STORAGE_CABLE_TIER_4.type().get();
        };
    }

    /**
     * A port block in the zone's device row at {@code dx}, facing north into whatever stands in front of it. A port
     * links to the network through its back only, so a cable goes behind it, joined to the cross bar through the floor.
     */
    BlockPos port(PadZone zone, int dx) {
        BlockPos port = place(zone, dx, 0, ROW, PortContent.PORT.get(), Direction.NORTH);
        cable(zone, dx, 0, ROW + 1, 4);
        cable(PadZone.FLOOR, zone.x() + dx - PadZone.FLOOR.x(), 0, ROW_Z + 1 - PadZone.FLOOR.z(), 4);
        return port;
    }

    void part(PadZone zone, int dx, int dy, int dz, Direction side, PartType type, ItemStack stack) {
        BlockPos at = local(zone, dx, dy, dz);
        site.part(at.getX(), at.getY(), at.getZ(), side, type, stack);
    }

    @Nullable
    DriveBlockEntity drive(PadZone zone, int dx, int dy, int dz, Direction facing, ItemStack... cells) {
        BlockPos at = local(zone, dx, dy, dz);
        return site.drive(at.getX(), at.getY(), at.getZ(), facing, cells);
    }

    /** A drive facing north in the zone's device row. */
    @Nullable
    DriveBlockEntity drive(PadZone zone, int dx, ItemStack... cells) {
        int dz = zone == PadZone.MACHINERY ? MACHINE_DZ : ROW;
        return drive(zone, dx, 0, dz, Direction.NORTH, cells);
    }

    BlockPos chest(PadZone zone, int dx, int dy, int dz, ItemStack... stacks) {
        BlockPos at = local(zone, dx, dy, dz);
        site.chest(at.getX(), at.getY(), at.getZ(), stacks);
        return site.pos(at.getX(), at.getY(), at.getZ());
    }

    BlockPos machine(PadZone zone, int dx, int dy, int dz, Direction facing, Block block, ItemStack... inputs) {
        BlockPos at = local(zone, dx, dy, dz);
        return site.machine(at.getX(), at.getY(), at.getZ(), facing, block, inputs);
    }

    void attached(PadZone zone, int dx, int dy, int dz, Block block, AttachFace face) {
        BlockPos at = local(zone, dx, dy, dz);
        site.attached(at.getX(), at.getY(), at.getZ(), block, face);
    }

    void logicSwitch(PadZone zone, int dx, int dy, int dz, String label, DyeColor colour) {
        BlockPos at = local(zone, dx, dy, dz);
        // The lamp goes on top: check that it is inside the zone too.
        local(zone, dx, dy + 1, dz);
        site.logicSwitch(at.getX(), at.getY(), at.getZ(), label, colour);
    }

    /** A tier-1 CPU core at the zone position, its storage north of it and a lane east of it. */
    void cpu(PadZone zone, int dx, int dy, int dz) {
        local(zone, dx, dy, dz - 1);
        local(zone, dx + 1, dy, dz);
        BlockPos at = local(zone, dx, dy, dz);
        site.cpu(at.getX(), at.getY(), at.getZ());
    }

    /** A Recipe Library core at the zone position with a shelf on {@code shelfSide}, filled with {@code recipes}. */
    void library(PadZone zone, int dx, int dy, int dz, Direction shelfSide, Supplier<List<Recipe>> recipes) {
        local(zone, dx + shelfSide.getStepX(), dy + shelfSide.getStepY(), dz + shelfSide.getStepZ());
        BlockPos at = local(zone, dx, dy, dz);
        site.library(at.getX(), at.getY(), at.getZ(), shelfSide, recipes);
    }

    /** An interface block at the zone position: it works the machines beside it for the Recipe Book. */
    BlockPos worker(PadZone zone, int dx, int dy, int dz) {
        BlockPos at = local(zone, dx, dy, dz);
        site.worker(at.getX(), at.getY(), at.getZ());
        return site.pos(at.getX(), at.getY(), at.getZ());
    }

    <T> @Nullable T entity(BlockPos pos, Class<T> type) {
        return site.entity(pos, type);
    }

    void stock(BlockPos node, StoredKey<?> key, long amount) {
        site.stock(node, key, amount);
    }

    /** A fixed item frame lying on top of the block at the zone position, showing {@code item}. */
    void frameOn(PadZone zone, int dx, int dy, int dz, ItemStack item) {
        pad.itemFrame(zone, dx, dy + 1, dz, Direction.UP, item);
    }

    void marker(int step, PadZone zone, int dx, int dz) {
        pad.marker(step, zone, dx, dz);
    }

    void warn(String message) {
        site.warnings.add(message);
    }
}
