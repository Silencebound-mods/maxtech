package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.api.resource.AmountUnit;
import dev.silencebound.maxtech.lib.api.resource.ResourceKind;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.KindBridge;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.KindBridges;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.KindHandler;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.SimulatingKindBridge;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.SimulatingKindHandler;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import org.jspecify.annotations.Nullable;

/**
 * GameTest-only resource kinds and a block for the ports' kind tests ({@link PortKindGameTests}): a one-key store with
 * {@code int} amounts and only simulate-flag calls, reached through Lib's {@link SimulatingKindBridge} as one of two
 * kinds, one that simulates and one that only executes. A store can be set to lie: its executes then move half of what
 * they are asked while its simulations promise all of it.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
final class KindTestContent {
    static final int CAPACITY = 10_000;
    /** The store as the simulating kind's handler, offered while the store is not {@link Store#executeOnly}. */
    static final BlockCapability<Store, @Nullable Direction> SIMULATING_STORE = BlockCapability
            .createSided(MaxtechStorage.id("test_kind_store_simulating"), Store.class);
    /** The store as the execute-only kind's handler, offered while it is {@link Store#executeOnly}. */
    static final BlockCapability<Store, @Nullable Direction> EXECUTE_ONLY_STORE = BlockCapability
            .createSided(MaxtechStorage.id("test_kind_store_execute_only"), Store.class);
    /** A kind whose handler simulates ({@link KindHandler.Mode#SIMULATE_EXECUTE}). */
    static final ResourceKind<Integer> SIMULATING = kind("test_port_simulating", SIMULATING_STORE,
            KindHandler.Mode.SIMULATE_EXECUTE);
    /** A kind over the same store whose handler only executes ({@link KindHandler.Mode#EXECUTE_ONLY}). */
    static final ResourceKind<Integer> EXECUTE_ONLY = kind("test_port_execute_only", EXECUTE_ONLY_STORE,
            KindHandler.Mode.EXECUTE_ONLY);

    private static final Registrar<Block> BLOCKS = Registrars.create(MaxtechStorage.MOD_ID, Registries.BLOCK);
    private static final Registrar<BlockEntityType<?>> BLOCK_ENTITIES = Registrars.create(MaxtechStorage.MOD_ID,
            Registries.BLOCK_ENTITY_TYPE);
    static final RegistryEntry<Block, StoreBlock> STORE = BLOCKS.register("test_kind_store",
            id -> new StoreBlock(BlockBehaviour.Properties.of()));
    static final RegistryEntry<BlockEntityType<?>, BlockEntityType<StoreEntity>> STORE_TYPE = BLOCK_ENTITIES
            .register("test_kind_store", () -> new BlockEntityType<>(StoreEntity::new, Set.of(STORE.get()), null));

    private KindTestContent() {
    }

    /** Loads the class during mod construction, before Lib freezes the kinds, so everything above is in time. */
    static void init() {
    }

    private static ResourceKind<Integer> kind(String name, BlockCapability<Store, @Nullable Direction> capability,
            KindHandler.Mode mode) {
        ResourceKind<Integer> kind = ResourceKinds.register(MaxtechStorage.id(name), Codec.INT,
                ByteBufCodecs.VAR_INT.cast(), key -> key, AmountUnit.MILLIBUCKETS);
        KindBridges.register(kind, SimulatingKindBridge.of(capability, new StoreAccess(), mode,
                SimulatingKindHandler.INT_LIMIT, KindTestContent::faces));
        return kind;
    }

    /** The store's configured faces ({@link Store#facesIn}, {@link Store#facesOut}) as the bridge's face hint. */
    private static int faces(ServerLevel level, BlockPos pos, boolean insert) {
        if (level.getBlockEntity(pos) instanceof StoreEntity entity) {
            return insert ? entity.store.facesIn : entity.store.facesOut;
        }
        return KindBridge.UNKNOWN_FACES;
    }

    @SubscribeEvent
    static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(SIMULATING_STORE, STORE_TYPE.get(),
                (entity, side) -> entity.store.executeOnly ? null : entity.store);
        event.registerBlockEntity(EXECUTE_ONLY_STORE, STORE_TYPE.get(),
                (entity, side) -> entity.store.executeOnly ? entity.store : null);
    }

    /** One key with an amount, up to {@link #CAPACITY}; changes at once, never in a transaction. */
    static final class Store {
        int key;
        int amount;
        /** Which kind the store is offered as; set before anything looks it up. */
        boolean executeOnly;
        /** Whether executes move half of what they are asked (rounded up) while simulations promise all of it. */
        boolean lies;
        /** How many executing calls ran; a refused move must leave it at 0. */
        int executes;
        /** Whether nothing can be extracted, simulated or not (a one-way input). */
        boolean oneWay;
        /** Whether nothing can be inserted, simulated or not (its configuration changed to output only). */
        boolean noInserts;
        /**
         * The faces its configuration lets the kind in and out by, as the bridge's face hint; unknown (-1) unless a
         * test sets them.
         */
        int facesIn = KindBridge.UNKNOWN_FACES;
        int facesOut = KindBridge.UNKNOWN_FACES;
        /** How many more executing inserts throw instead of moving. */
        int throwingInserts;

        int insert(int what, int asked, boolean simulate) {
            if (noInserts || asked <= 0 || (amount > 0 && what != key)) {
                return 0;
            }
            int room = Math.min(asked, CAPACITY - amount);
            if (simulate) {
                return room;
            }
            executes++;
            if (throwingInserts > 0) {
                throwingInserts--;
                throw new IllegalStateException("test store: insert refused by throwing");
            }
            int moved = lies ? (room + 1) / 2 : room;
            key = what;
            amount += moved;
            return moved;
        }

        int extract(int what, int asked, boolean simulate) {
            if (oneWay || asked <= 0 || amount <= 0 || what != key) {
                return 0;
            }
            int out = Math.min(asked, amount);
            if (simulate) {
                return out;
            }
            executes++;
            int moved = lies ? (out + 1) / 2 : out;
            amount -= moved;
            return moved;
        }
    }

    private static final class StoreAccess implements SimulatingKindHandler.Access<Integer, Store> {
        @Override
        public int size(Store handler) {
            return 1;
        }

        @Override
        public @Nullable Integer resourceAt(Store handler, int index) {
            return handler.amount > 0 ? handler.key : null;
        }

        @Override
        public long amountAt(Store handler, int index) {
            return handler.amount;
        }

        @Override
        public long insert(Store handler, Integer key, long amount, boolean simulate) {
            return handler.insert(key, (int) amount, simulate);
        }

        @Override
        public long extract(Store handler, Integer key, long amount, boolean simulate) {
            return handler.extract(key, (int) amount, simulate);
        }
    }

    static final class StoreBlock extends Block implements EntityBlock {
        StoreBlock(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return simpleCodec(StoreBlock::new);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new StoreEntity(pos, state);
        }
    }

    static final class StoreEntity extends BlockEntity {
        final Store store = new Store();

        StoreEntity(BlockPos pos, BlockState state) {
            super(STORE_TYPE.get(), pos, state);
        }
    }
}
