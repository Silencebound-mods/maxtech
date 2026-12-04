package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.controller.ControllerBlock;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.controller.ControllerStatus;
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
    private static final int CHUNK_X = 3_040;
    private static final int CHUNK_Z = 3_040;
    private static final int Y = 100;
    /** Ticks the chunks stay watched after both unloaded. */
    private static final int SETTLE = 40;

    /** The chunks the running test watches; null while none runs. */
    private static @Nullable Watch watch;

    private static final class Watch {
        final long west = ChunkPos.asLong(CHUNK_X, CHUNK_Z);
        final long east = ChunkPos.asLong(CHUNK_X + 1, CHUNK_Z);
        boolean unforced;
        /** Set once a watched chunk unloaded; from then on neither may load again. */
        boolean unloading;
        @Nullable
        String reloaded;

        boolean watches(long pos) {
            return pos == west || pos == east;
        }
    }

    static {
        StorageTests.function(NO_RELOAD, ControllerUnloadGameTests::noReload);
    }

    private ControllerUnloadGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("controller_unload"));
        StorageTests.test(event, environment, NO_RELOAD, StorageTests.SMALL, 600);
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

    private static void noReload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Watch current = new Watch();
        watch = current;
        level.setChunkForced(CHUNK_X, CHUNK_Z, true);
        level.setChunkForced(CHUNK_X + 1, CHUNK_Z, true);
        int border = (CHUNK_X + 1) * 16;
        int z = CHUNK_Z * 16 + 4;
        // West network: source in the west chunk, controller in the east one; east network the other way round.
        BlockPos[] controllers = {new BlockPos(border, Y, z), new BlockPos(border - 1, Y, z + 6)};
        place(level, new BlockPos(border - 1, Y, z), CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get());
        place(level, controllers[0], ControllerContent.CONTROLLER.get());
        place(level, new BlockPos(border, Y, z + 6), CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get());
        place(level, controllers[1], ControllerContent.CONTROLLER.get());
        int[] settled = {-1};
        helper.onEachTick(() -> {
            if (!current.unforced) {
                for (BlockPos controller : controllers) {
                    if (level.getBlockState(controller).getValue(ControllerBlock.STATUS) != ControllerStatus.ONLINE) {
                        return;
                    }
                }
                // Both online on their source: unloading the source's chunk turns them off.
                current.unforced = true;
                level.setChunkForced(CHUNK_X, CHUNK_Z, false);
                level.setChunkForced(CHUNK_X + 1, CHUNK_Z, false);
                return;
            }
            String reloaded = current.reloaded;
            if (reloaded != null) {
                watch = null;
                helper.fail("a chunk loaded again while it unloaded: " + reloaded);
                return;
            }
            boolean gone = !level.hasChunk(CHUNK_X, CHUNK_Z) && !level.hasChunk(CHUNK_X + 1, CHUNK_Z);
            if (gone && settled[0] < 0) {
                settled[0] = 0;
            } else if (settled[0] >= 0 && ++settled[0] >= SETTLE) {
                watch = null;
                helper.succeed();
            }
        });
    }

    private static void place(ServerLevel level, BlockPos pos, Block block) {
        level.setBlockAndUpdate(pos, block.defaultBlockState());
    }
}
