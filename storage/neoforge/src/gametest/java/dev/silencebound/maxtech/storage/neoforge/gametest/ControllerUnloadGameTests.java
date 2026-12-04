package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.condition.ConditionContent;
import dev.silencebound.maxtech.storage.condition.ConditionSettings;
import dev.silencebound.maxtech.storage.condition.ConditionSwitchBlock;
import dev.silencebound.maxtech.storage.condition.ConditionSwitchBlockEntity;
import dev.silencebound.maxtech.storage.condition.ConditionType;
import dev.silencebound.maxtech.storage.controller.ControllerBlock;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.controller.ControllerStatus;
import dev.silencebound.maxtech.storage.controller.module.ExpansionBlock;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.creative.CreativeEnergyContent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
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
    private static final String SWITCH_OUTPUT = "condition_switch_output_while_unloading";
    private static final String SWITCH_EDGE = "condition_switch_at_loaded_edge_tells_neighbours";
    private static final int CHUNK_X = 3_040;
    private static final int CHUNK_Z = 3_040;
    private static final int Y = 100;
    /** Ticks the chunks stay watched after both unloaded. */
    private static final int SETTLE = 40;
    /**
     * Chunks between the two tests, which run at the same time: a forced chunk loads its neighbours two chunks out, and
     * the first test loads one of its chunks without its neighbours.
     */
    private static final int DEVICE_OFFSET = 8;
    /** Loads one chunk at the lowest full level, so none of its neighbours loads with it. */
    private static final TicketType<ChunkPos> ALONE = TicketType.create("maxtech_storage_unload_test",
            Comparator.comparingLong(ChunkPos::toLong));

    /** The chunks the running test watches; null while none runs. */
    private static @Nullable Watch watch;
    /** Runs as the chunk {@link #unloadingChunk} unloads, before its block entities are removed; then cleared. */
    private static @Nullable Runnable whileUnloading;
    private static long unloadingChunk;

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
        StorageTests.function(SWITCH_OUTPUT, ControllerUnloadGameTests::switchOutput);
        StorageTests.function(SWITCH_EDGE, ControllerUnloadGameTests::switchAtEdge);
    }

    private ControllerUnloadGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("controller_unload"));
        StorageTests.test(event, environment, NO_RELOAD, StorageTests.SMALL, 600);
        StorageTests.test(event, environment, DEVICE_NO_RELOAD, StorageTests.SMALL, 600);
        StorageTests.test(event, environment, SWITCH_OUTPUT, StorageTests.SMALL, 600);
        StorageTests.test(event, environment, SWITCH_EDGE, StorageTests.SMALL, 300);
    }

    @SubscribeEvent
    static void chunkUnloaded(ChunkEvent.Unload event) {
        Runnable action = whileUnloading;
        if (action != null && !event.getLevel().isClientSide()
                && event.getChunk().getPos().toLong() == unloadingChunk) {
            whileUnloading = null;
            action.run();
        }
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
        // West network: source in the west chunk, controller in the east one; east network the other way round. While
        // both are unloaded, the west network loses its source.
        run(helper, CHUNK_X, true, new Layout(new BlockPos(border - 1, Y, z), new BlockPos(border, Y, z), null),
                new Layout(new BlockPos(border, Y, z + 6), new BlockPos(border - 1, Y, z + 6), null));
    }

    /**
     * The controller and its source in one chunk, a service device next to them in the other: the controller leaving
     * (its chunk unloading first, in one of the two networks) must not load the device's chunk again either.
     */
    private static void deviceNoReload(GameTestHelper helper) {
        int border = (CHUNK_X + DEVICE_OFFSET + 1) * 16;
        int z = CHUNK_Z * 16 + 4;
        run(helper, CHUNK_X + DEVICE_OFFSET, false,
                new Layout(new BlockPos(border - 2, Y, z), new BlockPos(border - 1, Y, z), new BlockPos(border, Y, z)),
                new Layout(new BlockPos(border + 1, Y, z + 6), new BlockPos(border, Y, z + 6),
                        new BlockPos(border - 1, Y, z + 6)));
    }

    /**
     * A condition switch whose output changes while its chunk unloads (a logic rule's redstone-out action as the
     * network leaves, say) must not load its chunk again to show it. Its block, saved showing another output than the
     * switch holds, shows the switch's output once the chunk loads again: loaded by a plain ticket (as by a player),
     * not forced.
     */
    private static void switchOutput(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int chunkX = CHUNK_X + 2 * DEVICE_OFFSET;
        ChunkPos chunk = new ChunkPos(chunkX, CHUNK_Z);
        BlockPos pos = new BlockPos(chunkX * 16 + 8, Y, CHUNK_Z * 16 + 8);
        level.setChunkForced(chunkX, CHUNK_Z, true);
        place(level, pos, ConditionContent.SWITCH.get());
        if (!(level.getBlockEntity(pos) instanceof ConditionSwitchBlockEntity entity)) {
            throw new GameTestAssertException("no condition switch");
        }
        entity.worker().setSettings(ConditionSettings.DEFAULT.withType(ConditionType.LOGIC));
        entity.worker().setLogicStrength(15);
        // 0 on, 1 unforced, 2 changed while unloading, 3 forced again.
        int[] step = {0};
        boolean[] reloaded = {false};
        int[] ticks = {0};
        helper.onEachTick(() -> {
            if (++ticks[0] > 550) {
                helper.fail("stuck at step " + step[0] + " (0 on, 1 unforced, 2 changed, 3 forced again)");
                return;
            }
            // Reading a block adds a one-tick ticket, so only while the chunk is meant to be loaded.
            boolean powered = (step[0] == 0 || step[0] == 3) && level.hasChunk(chunkX, CHUNK_Z)
                    && level.getBlockState(pos).getValue(ConditionSwitchBlock.POWERED);
            if (step[0] == 0 && powered) {
                unloadingChunk = ChunkPos.asLong(chunkX, CHUNK_Z);
                whileUnloading = () -> {
                    // Off and on again: what the save holds does not depend on whether the chunk was saved before.
                    entity.worker().setLogicStrength(0);
                    entity.worker().setLogicStrength(15);
                    reloaded[0] = level.hasChunk(chunkX, CHUNK_Z);
                    step[0] = 2;
                };
                // The block shows off while the switch is on, as when an output change could not be shown.
                level.setBlock(pos, level.getBlockState(pos).setValue(ConditionSwitchBlock.POWERED, false),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                level.setChunkForced(chunkX, CHUNK_Z, false);
                step[0] = 1;
            } else if (step[0] == 2) {
                helper.assertFalse(reloaded[0], "the switch loaded its chunk again");
                if (entity.isRemoved() && !level.hasChunk(chunkX, CHUNK_Z)) {
                    level.getChunkSource().addRegionTicket(ALONE, chunk, 0, chunk);
                    step[0] = 3;
                }
            } else if (step[0] == 3 && powered) {
                level.getChunkSource().removeRegionTicket(ALONE, chunk, 0, chunk);
                helper.succeed();
            }
        });
    }

    /**
     * In normal play a switch at the edge of the loaded chunks still tells its loaded neighbours (a lamp beside it)
     * when its output changes. (The lamp then reads through the switch, a full block, into the next chunk and loads it
     * for a tick, as vanilla redstone does; only the switch's own update skips that chunk.)
     */
    private static void switchAtEdge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int chunkX = CHUNK_X + 2 * DEVICE_OFFSET;
        // Far from the other tests' chunks: this one's ticket keeps chunks around it in memory, which would keep theirs
        // from unloading.
        int chunkZ = CHUNK_Z + 4 * DEVICE_OFFSET;
        ChunkPos chunk = new ChunkPos(chunkX, chunkZ);
        // The chunk's last column: the east neighbour is in the next chunk, which stays unloaded.
        BlockPos pos = new BlockPos(chunkX * 16 + 15, Y, chunkZ * 16 + 8);
        BlockPos lamp = pos.west();
        level.getChunkSource().addRegionTicket(ALONE, chunk, 0, chunk);
        int[] ticks = {0};
        List<ConditionSwitchBlockEntity> placed = new ArrayList<>();
        helper.onEachTick(() -> {
            if (++ticks[0] > 200) {
                level.getChunkSource().removeRegionTicket(ALONE, chunk, 0, chunk);
                helper.fail("the chunk never loaded alone");
                return;
            }
            if (!level.hasChunk(chunkX, chunkZ) || level.hasChunk(chunkX + 1, chunkZ)) {
                return;
            }
            if (placed.isEmpty()) {
                // Placed without neighbour updates: those would read the unloaded chunk next door.
                level.setBlock(lamp, Blocks.REDSTONE_LAMP.defaultBlockState(),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                level.setBlock(pos, ConditionContent.SWITCH.get().defaultBlockState(),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                if (!(level.getBlockEntity(pos) instanceof ConditionSwitchBlockEntity made)) {
                    throw new GameTestAssertException("no condition switch");
                }
                placed.add(made);
                return;
            }
            ConditionSwitchBlockEntity entity = placed.get(0);
            entity.worker().setSettings(ConditionSettings.DEFAULT.withType(ConditionType.LOGIC));
            entity.worker().setLogicStrength(15);
            boolean on = level.getBlockState(pos).getValue(ConditionSwitchBlock.POWERED);
            boolean lit = level.getBlockState(lamp).getValue(RedstoneLampBlock.LIT);
            level.getChunkSource().removeRegionTicket(ALONE, chunk, 0, chunk);
            helper.assertTrue(on, "the switch is on");
            helper.assertTrue(lit, "the lamp beside the switch heard its output");
            helper.succeed();
        });
    }

    private static ControllerStatus status(ServerLevel level, Layout layout) {
        return level.getBlockState(layout.controller()).getValue(ControllerBlock.STATUS);
    }

    private static boolean shown(ServerLevel level, Layout layout) {
        BlockPos device = layout.device();
        if (device != null && level.getBlockState(device).getValue(ExpansionBlock.LOAD) != 1) {
            return false;
        }
        return level.getBlockState(layout.controller()).getValue(ControllerBlock.STATUS) == ControllerStatus.ONLINE;
    }

    /**
     * Builds the layouts on two forced chunks, unloads both once all are online and watches that neither loads again
     * while they unload, then loads them again. With {@code removeSource}, the first layout's source (in the west
     * chunk) is taken away while its controller's chunk stays unloaded: loading the west chunk alone, without its
     * neighbours, then letting it unload again. That controller, saved as online, must show off after the reload, while
     * the other network shows online.
     */
    private static void run(GameTestHelper helper, int chunkX, boolean removeSource, Layout... layouts) {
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
        // -1 not yet, 0 the west chunk is loading alone, 1 the source is gone, 2 nothing to change.
        int[] change = {removeSource ? -1 : 2};
        ChunkPos west = new ChunkPos(chunkX, CHUNK_Z);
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
                // Back in memory: what changed while the chunks were unloaded must show.
                for (int i = 0; i < layouts.length; i++) {
                    boolean changed = removeSource && i == 0;
                    if (changed ? status(level, layouts[i]) != ControllerStatus.OFF : !shown(level, layouts[i])) {
                        return;
                    }
                }
                helper.succeed();
                return;
            }
            if (change[0] == 0) {
                if (!level.hasChunk(chunkX, CHUNK_Z)) {
                    return;
                }
                helper.assertFalse(level.hasChunk(chunkX + 1, CHUNK_Z), "the controller's chunk stays unloaded");
                // No neighbour updates: they would load the controller's chunk.
                level.setBlock(layouts[0].source(), Blocks.AIR.defaultBlockState(),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                helper.assertFalse(level.hasChunk(chunkX + 1, CHUNK_Z), "removing the source loads no neighbour");
                level.getChunkSource().removeRegionTicket(ALONE, west, 0, west);
                change[0] = 1;
                settled[0] = -1;
                return;
            }
            boolean gone = !level.hasChunk(chunkX, CHUNK_Z) && !level.hasChunk(chunkX + 1, CHUNK_Z);
            if (gone && settled[0] < 0) {
                settled[0] = 0;
            } else if (settled[0] >= 0 && ++settled[0] >= SETTLE) {
                watch = null;
                if (change[0] < 0) {
                    // The west chunk alone, at the lowest full level: its neighbours stay unloaded.
                    level.getChunkSource().addRegionTicket(ALONE, west, 0, west);
                    change[0] = 0;
                    return;
                }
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
