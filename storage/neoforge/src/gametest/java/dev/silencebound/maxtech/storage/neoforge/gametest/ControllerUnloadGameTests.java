package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.controller.ControllerBlock;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.controller.ControllerStatus;
import dev.silencebound.maxtech.storage.controller.module.ExpansionBlock;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.creative.CreativeEnergyContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ChunkTicketLevelUpdatedEvent;
import org.jspecify.annotations.Nullable;

/**
 * A network whose power source and controller sit in two neighbouring chunks that unload together: the source leaving
 * turns the controller off, which must not load the controller's chunk again while it unloads. That reload made the
 * dedicated server spin forever on stop (soak, 20 networks; ChunkMap.processUnloads kept rescheduling the revived
 * chunk's unload).
 *
 * <p>
 * Two networks on the same two chunks, one with the source in the west chunk and one with it in the east chunk, so one
 * of them always has the source's chunk unload first. Far from the test area, in chunks only this test loads.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class ControllerUnloadGameTests {
    private static final String NO_RELOAD = "controller_unload_does_not_reload_chunk";
    private static final String DEVICE_NO_RELOAD = "service_device_unload_does_not_reload_chunk";
    private static final int CHUNK_X = 3_040;
    private static final int CHUNK_Z = 3_040;
    private static final int Y = 100;
    /** Ticks the chunks stay watched after both unloaded. */
    private static final int SETTLE = 40;

    /** The chunks the running test watches; null while none runs. */
    private static @Nullable Watch watch;

    private static final class Watch {
        final long west;
        final long east;
        boolean unforced;
        /** Set once a watched chunk unloaded; from then on neither may load again. */
        boolean unloading;
        @Nullable
        String reloaded;

        Watch(int x) {
            west = ChunkPos.asLong(x, CHUNK_Z);
            east = ChunkPos.asLong(x + 1, CHUNK_Z);
        }

        boolean watches(long pos) {
            return pos == west || pos == east;
        }
    }

    static {
        StorageTests.function(NO_RELOAD, ControllerUnloadGameTests::noReload);
        StorageTests.function(DEVICE_NO_RELOAD, ControllerUnloadGameTests::deviceNoReload);
    }

    private ControllerUnloadGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("controller_unload"));
        StorageTests.test(event, environment, NO_RELOAD, StorageTests.SMALL, 600);
        StorageTests.test(event, environment, DEVICE_NO_RELOAD, StorageTests.SMALL, 600);
    }

    @SubscribeEvent
    static void chunkUnloaded(ChunkEvent.Unload event) {
        Watch current = watch;
        if (current != null && current.unforced && !event.getLevel().isClientSide()
                && current.watches(event.getChunk().getPos().toLong())) {
            current.unloading = true;
        }
    }

    /**
     * A watched chunk going back to full while they unload. Reads in the tick the chunks are released only keep them a
     * tick longer (every chunk read adds a one-tick ticket), so those count from the first unload on only.
     */
    @SubscribeEvent
    static void ticketChanged(ChunkTicketLevelUpdatedEvent event) {
        Watch current = watch;
        long pos = event.getChunkPos();
        if (current != null && current.unloading && current.reloaded == null && current.watches(pos)
                && !loaded(event.getOldTicketLevel()) && loaded(event.getNewTicketLevel())) {
            current.reloaded = new ChunkPos(pos) + " went back to ticket level " + event.getNewTicketLevel();
        }
    }

    private static boolean loaded(int ticketLevel) {
        return ChunkLevel.fullStatus(ticketLevel).isOrAfter(FullChunkStatus.FULL);
    }

    /** One network placed across the border: where its source, controller and (optional) service device go. */
    private record Layout(BlockPos source, BlockPos controller, @Nullable BlockPos device) {
    }

    private static void noReload(GameTestHelper helper) {
        int border = (CHUNK_X + 1) * 16;
        int z = CHUNK_Z * 16 + 4;
        // West network: source in the west chunk, controller in the east one; east network the other way round.
        run(helper, CHUNK_X, new Layout(new BlockPos(border - 1, Y, z), new BlockPos(border, Y, z), null),
                new Layout(new BlockPos(border, Y, z + 6), new BlockPos(border - 1, Y, z + 6), null));
    }

    /**
     * The controller and its source in one chunk, a service device next to them in the other: the controller leaving
     * (its chunk unloading first, in one of the two networks) must not load the device's chunk again either.
     */
    private static void deviceNoReload(GameTestHelper helper) {
        int border = (CHUNK_X + 3) * 16;
        int z = CHUNK_Z * 16 + 4;
        run(helper, CHUNK_X + 2,
                new Layout(new BlockPos(border - 2, Y, z), new BlockPos(border - 1, Y, z), new BlockPos(border, Y, z)),
                new Layout(new BlockPos(border + 1, Y, z + 6), new BlockPos(border, Y, z + 6),
                        new BlockPos(border - 1, Y, z + 6)));
    }

    private static boolean shown(ServerLevel level, Layout layout) {
        BlockPos device = layout.device();
        if (device != null && level.getBlockState(device).getValue(ExpansionBlock.LOAD) != 1) {
            return false;
        }
        return level.getBlockState(layout.controller()).getValue(ControllerBlock.STATUS) == ControllerStatus.ONLINE;
    }

    private static void run(GameTestHelper helper, int chunkX, Layout... layouts) {
        ServerLevel level = helper.getLevel();
        Watch current = new Watch(chunkX);
        watch = current;
        level.setChunkForced(chunkX, CHUNK_Z, true);
        level.setChunkForced(chunkX + 1, CHUNK_Z, true);
        for (Layout layout : layouts) {
            place(level, layout.source(), CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get());
            place(level, layout.controller(), ControllerContent.CONTROLLER.get());
            BlockPos device = layout.device();
            if (device != null) {
                place(level, device, ExpansionContent.WIRELESS_ACCESS_MOUNT.get());
            }
        }
        int[] settled = {-1};
        boolean[] reforced = {false};
        helper.onEachTick(() -> {
            if (!current.unforced) {
                for (Layout layout : layouts) {
                    if (!shown(level, layout)) {
                        return;
                    }
                }
                // All online on their source: unloading the source's chunk turns them off.
                current.unforced = true;
                level.setChunkForced(chunkX, CHUNK_Z, false);
                level.setChunkForced(chunkX + 1, CHUNK_Z, false);
                return;
            }
            String reloaded = current.reloaded;
            if (reloaded != null) {
                watch = null;
                helper.fail("a chunk loaded again while it unloaded: " + reloaded);
                return;
            }
            if (reforced[0]) {
                // Back in memory: what the unloaded chunk could not show must have been worked out again.
                for (Layout layout : layouts) {
                    if (!shown(level, layout)) {
                        return;
                    }
                }
                helper.succeed();
                return;
            }
            boolean gone = !level.hasChunk(chunkX, CHUNK_Z) && !level.hasChunk(chunkX + 1, CHUNK_Z);
            if (gone && settled[0] < 0) {
                settled[0] = 0;
            } else if (settled[0] >= 0 && ++settled[0] >= SETTLE) {
                watch = null;
                reforced[0] = true;
                level.setChunkForced(chunkX, CHUNK_Z, true);
                level.setChunkForced(chunkX + 1, CHUNK_Z, true);
            }
        });
    }

    private static void place(ServerLevel level, BlockPos pos, Block block) {
        level.setBlockAndUpdate(pos, block.defaultBlockState());
    }
}
