package dev.silencebound.maxtech.lib.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.save.SaveViews;
import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.machine.PulseOverflow;
import dev.silencebound.maxtech.lib.api.machine.RedstoneControl;
import dev.silencebound.maxtech.lib.api.machine.RedstoneMode;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.ProblemReporter;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.jspecify.annotations.Nullable;

/**
 * {@link RedstoneControl} through the api against real redstone: a test machine block whose {@code neighborChanged}
 * calls the control, with a lever on its side. Modes follow the lever, pulse mode counts one run per rising edge and
 * nothing for a signal that stays on, drops or queues edges during a run, and a save keeps the mode, the reading and
 * the waiting pulses; old saves load under the new names.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class RedstoneControlGameTests {
    private static final String[] NAMES = {"redstone_control_modes", "redstone_control_pulse", "redstone_control_save",
            "redstone_control_wakes", "redstone_control_build_limit", "redstone_control_unloaded",
            "redstone_control_queue", "redstone_control_old_saves"};
    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechLib.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);
    private static final Registrar<Block> BLOCKS = Registrars.create(MaxtechLib.MOD_ID, Registries.BLOCK);
    static final RegistryEntry<Block, MachineBlock> BLOCK = BLOCKS.register("test_redstone_machine",
            id -> new MachineBlock(BlockBehaviour.Properties.of().strength(1.5F)));
    private static final Registrar<BlockEntityType<?>> ENTITIES = Registrars.create(MaxtechLib.MOD_ID,
            Registries.BLOCK_ENTITY_TYPE);
    static final RegistryEntry<BlockEntityType<?>, BlockEntityType<MachineEntity>> ENTITY = ENTITIES.register(
            "test_redstone_machine", () -> new BlockEntityType<>(MachineEntity::new, Set.of(BLOCK.get()), null));

    private static final ResourceLocation STRUCTURE = MaxtechLib.id("empty_7x2x3");
    private static final BlockPos MACHINE = new BlockPos(1, 0, 1);
    /** On the machine's east side, attached to it. */
    private static final BlockPos LEVER = MACHINE.east();

    static {
        FUNCTIONS.register(NAMES[0], () -> RedstoneControlGameTests::modes);
        FUNCTIONS.register(NAMES[1], () -> RedstoneControlGameTests::pulse);
        FUNCTIONS.register(NAMES[2], () -> RedstoneControlGameTests::save);
        FUNCTIONS.register(NAMES[3], () -> RedstoneControlGameTests::wakes);
        FUNCTIONS.register(NAMES[4], () -> RedstoneControlGameTests::buildLimit);
        FUNCTIONS.register(NAMES[5], () -> RedstoneControlGameTests::unloaded);
        FUNCTIONS.register(NAMES[6], () -> RedstoneControlGameTests::queue);
        FUNCTIONS.register(NAMES[7], () -> RedstoneControlGameTests::oldSaves);
    }

    private RedstoneControlGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechLib.id("redstone_control"));
        for (String name : NAMES) {
            ResourceLocation id = MaxtechLib.id(name);
            event.registerTest(id,
                    new FunctionGameTestInstance(ResourceKey.create(GameTestRegistries.TEST_FUNCTION, id),
                            new TestData<>(environment, STRUCTURE, 20, 0, true)));
        }
    }

    /** Places the machine with an unpulled lever on its side. */
    private static MachineEntity place(GameTestHelper helper) {
        helper.setBlock(MACHINE, BLOCK.get().defaultBlockState());
        helper.setBlock(LEVER, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.WALL)
                .setValue(LeverBlock.FACING, Direction.EAST));
        if (!(helper.getLevel().getBlockEntity(helper.absolutePos(MACHINE)) instanceof MachineEntity machine)) {
            throw new GameTestAssertException("No machine block entity");
        }
        helper.assertFalse(machine.redstone.powered(), "powered before the lever");
        return machine;
    }

    /** Each mode allows a run by the lever's signal, read on the neighbour update the lever sends. */
    private static void modes(GameTestHelper helper) {
        MachineEntity machine = place(helper);
        RedstoneControl control = machine.redstone;
        helper.assertTrue(control.allowsRun(), "ignore, unpowered");
        control.setMode(RedstoneMode.WITH_SIGNAL);
        helper.assertFalse(control.allowsRun(), "with signal, unpowered");
        control.setMode(RedstoneMode.WITHOUT_SIGNAL);
        helper.assertTrue(control.allowsRun(), "without signal, unpowered");
        helper.assertTrue(control.tryStartRun(), "without signal starts a run, unpowered");
        helper.pullLever(LEVER);
        helper.assertTrue(control.powered(), "powered by the lever");
        helper.assertFalse(control.allowsRun(), "without signal, powered");
        helper.assertFalse(control.tryStartRun(), "without signal starts no run, powered");
        control.setMode(RedstoneMode.WITH_SIGNAL);
        helper.assertTrue(control.allowsRun(), "with signal, powered");
        control.setMode(RedstoneMode.IGNORE);
        helper.assertTrue(control.allowsRun(), "ignore, powered");
        control.setMode(RedstoneMode.WITH_SIGNAL);
        helper.pullLever(LEVER);
        helper.assertFalse(control.powered(), "lever off");
        helper.assertFalse(control.allowsRun(), "with signal after the lever went off");
        helper.assertValueEqual(control.pendingPulses(), 0, "no pulse outside pulse mode");

        RedstoneControl plain = new RedstoneControl(() -> {
        }, () -> {
        });
        helper.assertFalse(plain.setMode(RedstoneMode.PULSE), "pulse on a control without it");
        helper.assertValueEqual(plain.mode(), RedstoneMode.IGNORE, "mode after a refused pulse");
        helper.assertFalse(plain.setOverflow(PulseOverflow.QUEUE), "overflow on a control without pulse");
        helper.succeed();
    }

    /**
     * Drop (the default): a rising edge counts one run; falling edges, a signal that stays on and other neighbour
     * updates count none, and an edge while a run goes on or another edge waits is dropped.
     */
    private static void pulse(GameTestHelper helper) {
        MachineEntity machine = place(helper);
        RedstoneControl control = machine.redstone;
        control.setMode(RedstoneMode.PULSE);
        helper.assertValueEqual(control.overflow(), PulseOverflow.DROP, "default overflow");
        helper.assertFalse(control.allowsRun(), "pulse mode before any edge");
        helper.assertFalse(control.tryStartRun(), "no run before any edge");
        helper.pullLever(LEVER);
        helper.assertValueEqual(control.pendingPulses(), 1, "pulses after one rising edge");
        // Another neighbour update while the signal stays on.
        helper.setBlock(MACHINE.north(), Blocks.STONE);
        helper.assertValueEqual(control.pendingPulses(), 1, "pulses after an update with the signal on");
        helper.pullLever(LEVER);
        helper.assertValueEqual(control.pendingPulses(), 1, "pulses after the falling edge");
        helper.pullLever(LEVER);
        helper.assertValueEqual(control.pendingPulses(), 1, "a second edge while one waits is dropped");
        helper.assertTrue(control.tryStartRun(), "the run starts");
        helper.assertTrue(control.pulseRunning(), "the run goes on");
        helper.assertFalse(control.tryStartRun(), "one run per edge");
        helper.pullLever(LEVER);
        helper.pullLever(LEVER);
        helper.assertValueEqual(control.pendingPulses(), 0, "an edge during the run is dropped");
        control.runEnded();
        helper.assertFalse(control.tryStartRun(), "no run for the dropped edge");
        helper.pullLever(LEVER);
        helper.pullLever(LEVER);
        helper.assertValueEqual(control.pendingPulses(), 1, "an edge after the run counts");
        control.setMode(RedstoneMode.IGNORE);
        helper.assertValueEqual(control.pendingPulses(), 0, "pulses dropped by a mode change");
        helper.succeed();
    }

    /** Queue: every edge counts one run, also during a run, up to {@link RedstoneControl#MAX_QUEUED}. */
    private static void queue(GameTestHelper helper) {
        MachineEntity machine = place(helper);
        RedstoneControl control = machine.redstone;
        control.setMode(RedstoneMode.PULSE);
        helper.assertTrue(control.setOverflow(PulseOverflow.QUEUE), "overflow set");
        helper.pullLever(LEVER);
        helper.assertTrue(control.tryStartRun(), "first run");
        helper.pullLever(LEVER);
        helper.pullLever(LEVER);
        helper.pullLever(LEVER);
        helper.pullLever(LEVER);
        helper.assertValueEqual(control.pendingPulses(), 2, "edges during the run are queued");
        control.runEnded();
        helper.assertTrue(control.tryStartRun(), "second run");
        control.runEnded();
        helper.assertTrue(control.tryStartRun(), "third run");
        control.runEnded();
        helper.assertFalse(control.tryStartRun(), "no fourth run");
        for (int i = 0; i < 2 * RedstoneControl.MAX_QUEUED + 2; i++) {
            helper.pullLever(LEVER);
        }
        helper.assertValueEqual(control.pendingPulses(), RedstoneControl.MAX_QUEUED, "queue capped");
        int runs = 0;
        while (control.tryStartRun()) {
            runs++;
            control.runEnded();
        }
        helper.assertValueEqual(runs, RedstoneControl.MAX_QUEUED, "queued runs");
        helper.pullLever(LEVER);
        helper.pullLever(LEVER);
        helper.pullLever(LEVER);
        helper.pullLever(LEVER);
        helper.assertTrue(control.tryStartRun(), "a run after more edges");
        helper.assertTrue(control.setOverflow(PulseOverflow.DROP), "back to drop");
        helper.assertValueEqual(control.pendingPulses(), 0, "drop clears the queue during a run");
        helper.succeed();
    }

    /**
     * The mode, the overflow, the reading, the waiting pulses and the running flag survive a save; a machine that loads
     * with the lever still on counts no new edge, and the next rising edge counts one more.
     */
    private static void save(GameTestHelper helper) {
        MachineEntity machine = place(helper);
        machine.redstone.setMode(RedstoneMode.PULSE);
        machine.redstone.setOverflow(PulseOverflow.QUEUE);
        helper.pullLever(LEVER);
        helper.pullLever(LEVER);
        helper.pullLever(LEVER);
        helper.assertValueEqual(machine.redstone.pendingPulses(), 2, "pulses before saving");
        CompoundTag saved = save(helper, machine.redstone);
        RedstoneControl loaded = load(helper, saved, true);
        helper.assertValueEqual(loaded.mode(), RedstoneMode.PULSE, "mode after loading");
        helper.assertValueEqual(loaded.overflow(), PulseOverflow.QUEUE, "overflow after loading");
        helper.assertValueEqual(loaded.pendingPulses(), 2, "pulses after loading");
        helper.assertTrue(loaded.powered(), "reading after loading");
        loaded.start(helper.getLevel(), helper.absolutePos(MACHINE));
        helper.assertValueEqual(loaded.pendingPulses(), 2, "pulses after starting with the lever on");
        loaded.neighbourChanged(helper.getLevel(), helper.absolutePos(MACHINE));
        helper.assertValueEqual(loaded.pendingPulses(), 2, "pulses after an update with the lever on");
        helper.pullLever(LEVER);
        loaded.neighbourChanged(helper.getLevel(), helper.absolutePos(MACHINE));
        helper.assertFalse(loaded.powered(), "reading after the lever went off");
        helper.pullLever(LEVER);
        loaded.neighbourChanged(helper.getLevel(), helper.absolutePos(MACHINE));
        helper.assertValueEqual(loaded.pendingPulses(), 3, "pulses after the next rising edge");

        helper.assertTrue(loaded.tryStartRun(), "a run before saving");
        loaded.setOverflow(PulseOverflow.DROP);
        RedstoneControl running = load(helper, save(helper, loaded), true);
        helper.assertTrue(running.pulseRunning(), "running flag after loading");
        helper.pullLever(LEVER);
        running.neighbourChanged(helper.getLevel(), helper.absolutePos(MACHINE));
        helper.pullLever(LEVER);
        running.neighbourChanged(helper.getLevel(), helper.absolutePos(MACHINE));
        helper.assertValueEqual(running.pendingPulses(), 0, "an edge during a loaded run is dropped");

        RedstoneControl plain = load(helper, saved, false);
        helper.assertValueEqual(plain.mode(), RedstoneMode.IGNORE, "pulse loads as ignore without pulse");
        helper.assertValueEqual(plain.pendingPulses(), 0, "no pulses without pulse");

        CompoundTag defaults = save(helper, new RedstoneControl(() -> {
        }, () -> {
        }));
        helper.assertTrue(defaults.isEmpty(), "defaults saved: " + defaults);
        helper.succeed();
    }

    /** Saves of Lib 0.58 and earlier load their modes under the new names; {@code never} loads as Ignore. */
    private static void oldSaves(GameTestHelper helper) {
        String[][] cases = {{"always", "IGNORE"}, {"high", "WITH_SIGNAL"}, {"low", "WITHOUT_SIGNAL"},
                {"pulse", "PULSE"}, {"never", "IGNORE"}, {"with_signal", "WITH_SIGNAL"}, {"bogus", "IGNORE"}};
        for (String[] each : cases) {
            CompoundTag tag = new CompoundTag();
            tag.putString("mode", each[0]);
            tag.putBoolean("powered", true);
            RedstoneControl loaded = load(helper, tag, true);
            helper.assertValueEqual(loaded.mode(), RedstoneMode.valueOf(each[1]), "mode saved as " + each[0]);
            helper.assertTrue(loaded.powered(), "reading saved with " + each[0]);
        }
        CompoundTag oldPulse = new CompoundTag();
        oldPulse.putString("mode", "pulse");
        oldPulse.putInt("pulses", 8);
        helper.assertValueEqual(load(helper, oldPulse, true).pendingPulses(), 1,
                "an old save's waiting pulses under drop");
        helper.succeed();
    }

    private static CompoundTag save(GameTestHelper helper, RedstoneControl control) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING,
                helper.getLevel().registryAccess());
        control.save(SaveViews.output(out));
        return out.buildResult();
    }

    private static RedstoneControl load(GameTestHelper helper, CompoundTag tag, boolean pulses) {
        RedstoneControl loaded = new RedstoneControl(() -> {
        }, () -> {
        }, pulses);
        loaded.load(SaveViews
                .input(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), tag)));
        return loaded;
    }

    /** The control wakes the machine when a run becomes allowed or a pulse is counted, and marks it for saving. */
    private static void wakes(GameTestHelper helper) {
        MachineEntity machine = place(helper);
        RedstoneControl control = machine.redstone;
        control.setMode(RedstoneMode.WITH_SIGNAL);
        int woken = machine.wakes;
        helper.pullLever(LEVER);
        helper.assertValueEqual(machine.wakes, woken + 1, "wakes when high mode gets its signal");
        control.setMode(RedstoneMode.PULSE);
        helper.pullLever(LEVER);
        woken = machine.wakes;
        int saved = machine.saves;
        helper.pullLever(LEVER);
        helper.assertValueEqual(machine.wakes, woken + 1, "wakes for a pulse");
        helper.assertTrue(machine.saves > saved, "saves for a pulse");
        helper.succeed();
    }

    /**
     * A machine on the top layer of the world, whose upward neighbour is outside the build height (where vanilla's
     * {@code isLoaded} is false): the signal falling is still read, so high mode stops and pulse mode counts the next
     * rising edge.
     */
    private static void buildLimit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int top = (level.getMaxBuildHeight() - 1) - helper.absolutePos(BlockPos.ZERO).getY();
        BlockPos machineRelative = new BlockPos(MACHINE.getX(), top, MACHINE.getZ());
        BlockPos leverRelative = machineRelative.east();
        helper.setBlock(machineRelative, BLOCK.get().defaultBlockState());
        helper.setBlock(leverRelative, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.WALL)
                .setValue(LeverBlock.FACING, Direction.EAST));
        try {
            if (!(level.getBlockEntity(helper.absolutePos(machineRelative)) instanceof MachineEntity machine)) {
                throw new GameTestAssertException("No machine block entity at the build limit");
            }
            helper.assertValueEqual(helper.absolutePos(machineRelative).getY(), (level.getMaxBuildHeight() - 1),
                    "machine height");
            RedstoneControl control = machine.redstone;
            control.setMode(RedstoneMode.WITH_SIGNAL);
            helper.pullLever(leverRelative);
            helper.assertTrue(control.powered(), "powered at the build limit");
            helper.assertTrue(control.allowsRun(), "high, powered at the build limit");
            helper.pullLever(leverRelative);
            helper.assertFalse(control.powered(), "lever off at the build limit");
            helper.assertFalse(control.allowsRun(), "high stops at the build limit");
            control.setMode(RedstoneMode.PULSE);
            helper.pullLever(leverRelative);
            helper.assertValueEqual(control.pendingPulses(), 1, "pulses after a rising edge at the build limit");
            helper.pullLever(leverRelative);
            helper.pullLever(leverRelative);
            helper.assertValueEqual(control.pendingPulses(), 1, "drop keeps one waiting edge at the build limit");
            helper.assertTrue(control.tryStartRun(), "a run at the build limit");
            control.runEnded();
            helper.pullLever(leverRelative);
            helper.pullLever(leverRelative);
            helper.assertValueEqual(control.pendingPulses(), 1, "pulses re-armed at the build limit");
        } finally {
            helper.setBlock(leverRelative, Blocks.AIR);
            helper.setBlock(machineRelative, Blocks.AIR);
        }
        helper.succeed();
    }

    /** A neighbour in a chunk that is not loaded gives no new reading: the last one stays, and no edge is counted. */
    private static void unloaded(GameTestHelper helper) {
        MachineEntity machine = place(helper);
        ServerLevel level = helper.getLevel();
        BlockPos far = new BlockPos(1_000_000, 64, 1_000_000);
        helper.assertFalse(level.isLoaded(far), "the far position is loaded");
        RedstoneControl control = new RedstoneControl(() -> {
        }, () -> {
        }, true);
        control.setMode(RedstoneMode.PULSE);
        control.neighbourChanged(level, far);
        helper.assertFalse(control.powered(), "unpowered stays with unloaded neighbours");
        helper.assertValueEqual(control.pendingPulses(), 0, "no pulse from unloaded neighbours");
        control.start(level, far);
        helper.assertFalse(control.powered(), "unpowered stays at the start");
        // Powered: read once beside the lever, then update at the unloaded position.
        helper.pullLever(LEVER);
        control.neighbourChanged(level, helper.absolutePos(MACHINE));
        helper.assertTrue(control.powered(), "powered by the lever");
        helper.assertValueEqual(control.pendingPulses(), 1, "pulse for the lever");
        control.neighbourChanged(level, far);
        helper.assertTrue(control.powered(), "powered stays with unloaded neighbours");
        helper.assertValueEqual(control.pendingPulses(), 1, "no new pulse from unloaded neighbours");
        helper.assertTrue(machine.redstone.powered(), "the machine itself read the lever");
        helper.succeed();
    }

    /** Calls the control on neighbour updates. */
    static final class MachineBlock extends Block implements EntityBlock {
        static final MapCodec<MachineBlock> CODEC = simpleCodec(MachineBlock::new);

        MachineBlock(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return CODEC;
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new MachineEntity(pos, state);
        }

        @Override
        protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos orientation,
                boolean movedByPiston) {
            if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof MachineEntity machine) {
                machine.redstone.neighbourChanged(level, pos);
            }
        }
    }

    /** Holds the control and counts its wakes and saves. */
    static final class MachineEntity extends BlockEntity {
        int wakes;
        int saves;
        final RedstoneControl redstone = new RedstoneControl(this::changed, () -> wakes++, true);

        MachineEntity(BlockPos pos, BlockState state) {
            super(ENTITY.get(), pos, state);
        }

        private void changed() {
            saves++;
            setChanged();
        }

        @Override
        public void onLoad() {
            super.onLoad();
            if (level instanceof ServerLevel server) {
                redstone.start(server, worldPosition);
            }
        }

        @Override
        protected void saveAdditional(CompoundTag portTag, HolderLookup.Provider portRegistries) {
            ValueOutput out = TagValueOutput.wrap(PortSaving.reporter(this), portRegistries, portTag);
            super.saveAdditional(portTag, portRegistries);
            redstone.save(SaveViews.output(out.child("redstone")));
        }

        @Override
        protected void loadAdditional(CompoundTag portTag, HolderLookup.Provider portRegistries) {
            ValueInput in = TagValueInput.create(PortSaving.reporter(this), portRegistries, portTag);
            super.loadAdditional(portTag, portRegistries);
            in.child("redstone").map(SaveViews::input).ifPresent(redstone::load);
        }
    }
}
