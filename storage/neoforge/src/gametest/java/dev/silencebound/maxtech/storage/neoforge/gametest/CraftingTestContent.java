package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternProvider;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternHost;
import dev.silencebound.maxtech.storage.network.StorageDeviceBlock;
import dev.silencebound.maxtech.storage.network.StorageDeviceBlockEntity;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/**
 * GameTest-only content for the crafting tests: a pattern host device whose provider runs whatever patterns the test
 * gives it and accepts every push, standing in for M7c's pattern provider.
 */
final class CraftingTestContent {
    private static final Registrar<Block> BLOCKS = Registrars.create(MaxtechStorage.MOD_ID, Registries.BLOCK);
    private static final Registrar<BlockEntityType<?>> BLOCK_ENTITIES = Registrars.create(MaxtechStorage.MOD_ID,
            Registries.BLOCK_ENTITY_TYPE);

    static final RegistryEntry<Block, HostBlock> HOST = BLOCKS.register("test_pattern_host",
            id -> new HostBlock(BlockBehaviour.Properties.of()));
    static final RegistryEntry<BlockEntityType<?>, BlockEntityType<Host>> HOST_TYPE = BLOCK_ENTITIES
            .register("test_pattern_host", () -> new BlockEntityType<>(Host::new, Set.of(HOST.get()), null));

    private CraftingTestContent() {
    }

    /** Loads the class during mod construction so everything above is queued in time. */
    static void init() {
    }

    static final class HostBlock extends StorageDeviceBlock {
        HostBlock(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return simpleCodec(HostBlock::new);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new Host(pos, state);
        }
    }

    /** A device running the patterns a test sets with {@link #setPatterns}. */
    static final class Host extends StorageDeviceBlockEntity implements PatternHost, PatternProvider {
        private List<CraftingPattern> patterns = List.of();
        /** Crafts pushed so far. */
        int pushed;
        /** Inputs handed over so far, per key; only while {@link #countInputs} is set. */
        final Object2LongOpenHashMap<StoredKey<?>> inputs = new Object2LongOpenHashMap<>();
        /** Whether pushes add their inputs to {@link #inputs}. */
        boolean countInputs;

        Host(BlockPos pos, BlockState state) {
            super(HOST_TYPE.get(), pos, state);
        }

        void setPatterns(List<CraftingPattern> value) {
            patterns = new ArrayList<>(value);
            deviceLink().patternsChanged();
        }

        @Override
        public Role role() {
            return Role.OTHER;
        }

        @Override
        public PatternProvider patternProvider() {
            return this;
        }

        @Override
        public List<CraftingPattern> patterns() {
            return patterns;
        }

        @Override
        public boolean canAccept(CraftingPattern pattern) {
            return patterns.contains(pattern);
        }

        @Override
        public boolean pushKinds(CraftingPattern pattern, int crafts, Object2LongMap<StoredKey<?>> inputs) {
            pushed += crafts;
            if (countInputs) {
                for (Object2LongMap.Entry<StoredKey<?>> entry : inputs.object2LongEntrySet()) {
                    this.inputs.addTo(entry.getKey(), entry.getLongValue());
                }
            }
            return true;
        }
    }
}
