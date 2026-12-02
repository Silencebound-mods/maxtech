package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.Capabilities;
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidStacksResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemStacksResourceHandler;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/**
 * GameTest-only content for the provider tests: a fluid machine with an input tank on top and an output tank on every
 * other side (it never ticks; a test calls {@link FluidMachine#process} to turn its water into as much lava), and a
 * {@link Sawmill} that turns logs and planks at once.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
final class ProviderTestContent {
    private static final Registrar<Block> BLOCKS = Registrars.create(MaxtechStorage.MOD_ID, Registries.BLOCK);
    private static final Registrar<BlockEntityType<?>> BLOCK_ENTITIES = Registrars.create(MaxtechStorage.MOD_ID,
            Registries.BLOCK_ENTITY_TYPE);

    static final RegistryEntry<Block, FluidMachineBlock> FLUID_MACHINE = BLOCKS.register("test_fluid_machine",
            id -> new FluidMachineBlock(BlockBehaviour.Properties.of()));
    static final RegistryEntry<BlockEntityType<?>, BlockEntityType<FluidMachine>> FLUID_MACHINE_TYPE = BLOCK_ENTITIES
            .register("test_fluid_machine",
                    () -> new BlockEntityType<>(FluidMachine::new, Set.of(FLUID_MACHINE.get()), null));

    static final RegistryEntry<Block, SawmillBlock> SAWMILL = BLOCKS.register("test_sawmill",
            id -> new SawmillBlock(BlockBehaviour.Properties.of()));
    static final RegistryEntry<BlockEntityType<?>, BlockEntityType<Sawmill>> SAWMILL_TYPE = BLOCK_ENTITIES
            .register("test_sawmill", () -> new BlockEntityType<>(Sawmill::new, Set.of(SAWMILL.get()), null));

    private ProviderTestContent() {
    }

    /** Loads the class during mod construction so everything above is queued in time. */
    static void init() {
    }

    @SubscribeEvent
    static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.Fluid.BLOCK, FLUID_MACHINE_TYPE.get(),
                (machine, side) -> side == Direction.UP ? machine.input : machine.output);
        event.registerBlockEntity(Capabilities.Item.BLOCK, SAWMILL_TYPE.get(), (machine, side) -> machine.slots);
    }

    static final class SawmillBlock extends Block implements EntityBlock {
        SawmillBlock(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return simpleCodec(SawmillBlock::new);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new Sawmill(pos, state);
        }
    }

    /**
     * A machine standing in for a crafting table behind a pattern provider, now that crafting patterns run on Crafters
     * (recipe book PR 6): what goes into its input slot is turned at once, when the insert commits, into its output
     * slots: an oak log into four oak planks, two oak planks into four sticks. Any side reaches every slot; only the
     * input slot takes items from outside.
     */
    static final class Sawmill extends BlockEntity {
        final ItemStacksResourceHandler slots = new ItemStacksResourceHandler(5) {
            @Override
            public boolean isValid(int index, ItemResource resource) {
                return index == 0 && (resource.is(Items.OAK_LOG) || resource.is(Items.OAK_PLANKS));
            }

            @Override
            protected void onContentsChanged(int index, ItemStack previousContents) {
                if (index == 0) {
                    convert();
                }
            }
        };

        Sawmill(BlockPos pos, BlockState state) {
            super(SAWMILL_TYPE.get(), pos, state);
        }

        private void convert() {
            ItemResource input = slots.getResource(0);
            int amount = slots.getAmountAsInt(0);
            int made;
            ItemResource output;
            int left;
            if (input.is(Items.OAK_LOG)) {
                output = ItemResource.of(Items.OAK_PLANKS);
                made = amount * 4;
                left = 0;
            } else if (input.is(Items.OAK_PLANKS) && amount >= 2) {
                output = ItemResource.of(Items.STICK);
                made = amount / 2 * 4;
                left = amount % 2;
            } else {
                return;
            }
            slots.set(0, left == 0 ? ItemResource.EMPTY : input, left);
            for (int i = 1; i < slots.size() && made > 0; i++) {
                ItemResource there = slots.getResource(i);
                if (there.isEmpty() || there.equals(output)) {
                    int now = slots.getAmountAsInt(i) + made;
                    slots.set(i, output, now);
                    made = 0;
                }
            }
            setChanged();
        }
    }

    static final class FluidMachineBlock extends Block implements EntityBlock {
        FluidMachineBlock(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return simpleCodec(FluidMachineBlock::new);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new FluidMachine(pos, state);
        }
    }

    static final class FluidMachine extends BlockEntity {
        final FluidStacksResourceHandler input = new FluidStacksResourceHandler(1, 16_000);
        final FluidStacksResourceHandler output = new FluidStacksResourceHandler(1, 16_000);

        FluidMachine(BlockPos pos, BlockState state) {
            super(FLUID_MACHINE_TYPE.get(), pos, state);
        }

        /** Turns the input's water into lava in the output. */
        void process() {
            int water = input.getAmountAsInt(0);
            input.set(0, FluidResource.EMPTY, 0);
            output.set(0, FluidResource.of(Fluids.LAVA), output.getAmountAsInt(0) + water);
            setChanged();
        }
    }
}
