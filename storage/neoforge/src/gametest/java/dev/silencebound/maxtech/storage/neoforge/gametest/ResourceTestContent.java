package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.api.resource.AmountUnit;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.ResourceBridge;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.ResourceBridges;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.TypeHandler;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.SimulatingResourceBridge;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.SimulatingTypeHandler;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.SnapshotJournal;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.ItemCapability;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import org.jspecify.annotations.Nullable;

/**
 * GameTest-only resource types and a block for the ports' kind tests ({@link PortResourceGameTests}): a one-key store
 * with {@code int} amounts and only simulate-flag calls, reached through Lib's {@link SimulatingResourceBridge} as one
 * of two kinds, one that simulates and one that only executes. A store can be set to lie: its executes then move half
 * of what they are asked while its simulations promise all of it. A third kind journals its changes in the transaction
 * ({@link TxStore}): in a container item for the transactional container tests, and on a store block that offers it for
 * the providers' mixed batches.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
final class ResourceTestContent {
    static final int CAPACITY = 10_000;
    /** The store as the simulating kind's handler, offered while the store is not {@link Store#executeOnly}. */
    static final BlockCapability<Store, @Nullable Direction> SIMULATING_STORE = BlockCapability
            .createSided(MaxtechStorage.id("test_kind_store_simulating"), Store.class);
    /** The store as the execute-only kind's handler, offered while it is {@link Store#executeOnly}. */
    static final BlockCapability<Store, @Nullable Direction> EXECUTE_ONLY_STORE = BlockCapability
            .createSided(MaxtechStorage.id("test_kind_store_execute_only"), Store.class);
    /** A store in a {@link #CONTAINER} item stack, as the simulating kind's item side. */
    static final ItemCapability<Store, @Nullable Void> SIMULATING_ITEM = ItemCapability
            .createVoid(MaxtechStorage.id("test_kind_item_store"), Store.class);
    /** A kind whose handler simulates ({@link TypeHandler.Mode#SIMULATE_EXECUTE}), with a container item. */
    static final ResourceType<Integer> SIMULATING = kind("test_port_simulating", SIMULATING_STORE,
            TypeHandler.Mode.SIMULATE_EXECUTE, SIMULATING_ITEM);
    /** A kind over the same store whose handler only executes ({@link TypeHandler.Mode#EXECUTE_ONLY}). */
    static final ResourceType<Integer> EXECUTE_ONLY = kind("test_port_execute_only", EXECUTE_ONLY_STORE,
            TypeHandler.Mode.EXECUTE_ONLY, null);
    /** Each transactional container stack's store, by stack identity. */
    private static final Map<ItemStack, TxStore> TX_STORES = Collections.synchronizedMap(new IdentityHashMap<>());
    /** Each container stack's store, by stack identity (the stack is the container, as with Mekanism's tanks). */
    private static final Map<ItemStack, Store> ITEM_STORES = Collections.synchronizedMap(new IdentityHashMap<>());

    private static final Registrar<Block> BLOCKS = Registrars.create(MaxtechStorage.MOD_ID, Registries.BLOCK);
    private static final Registrar<BlockEntityType<?>> BLOCK_ENTITIES = Registrars.create(MaxtechStorage.MOD_ID,
            Registries.BLOCK_ENTITY_TYPE);
    private static final Registrar<Item> ITEMS = Registrars.create(MaxtechStorage.MOD_ID, Registries.ITEM);
    /**
     * A container item of the simulating kind for the terminal's container tests ({@link ResourceTerminalGameTests}).
     */
    static final RegistryEntry<Item, Item> CONTAINER = ITEMS.register("test_kind_container",
            id -> new Item(new Item.Properties()));
    /** A container item of the {@link #TRANSACTIONAL} kind, whose store rolls back with the transaction. */
    static final RegistryEntry<Item, Item> TX_CONTAINER = ITEMS.register("test_kind_tx_container",
            id -> new Item(new Item.Properties()));
    /**
     * A kind with a transactional container item side, and a block side on a {@link StoreEntity} whose
     * {@link StoreEntity#txSide} is set.
     */
    static final ResourceType<Integer> TRANSACTIONAL = transactionalKind();
    static final RegistryEntry<Block, StoreBlock> STORE = BLOCKS.register("test_kind_store",
            id -> new StoreBlock(BlockBehaviour.Properties.of()));
    static final RegistryEntry<BlockEntityType<?>, BlockEntityType<StoreEntity>> STORE_TYPE = BLOCK_ENTITIES
            .register("test_kind_store", () -> new BlockEntityType<>(StoreEntity::new, Set.of(STORE.get()), null));

    private ResourceTestContent() {
    }

    /** Loads the class during mod construction, before Lib freezes the kinds, so everything above is in time. */
    static void init() {
    }

    private static ResourceType<Integer> kind(String name, BlockCapability<Store, @Nullable Direction> capability,
            TypeHandler.Mode mode, @Nullable ItemCapability<Store, @Nullable Void> items) {
        ResourceType<Integer> kind = ResourceTypes.register(MaxtechStorage.id(name), Codec.INT,
                ByteBufCodecs.VAR_INT.cast(), key -> key, AmountUnit.MILLIBUCKETS);
        SimulatingResourceBridge<Integer, Store> bridge = SimulatingResourceBridge.of(capability, new StoreAccess(),
                mode, SimulatingTypeHandler.INT_LIMIT, ResourceTestContent::faces);
        ResourceBridges.register(kind, items == null ? bridge : bridge.withItems(items));
        return kind;
    }

    private static ResourceType<Integer> transactionalKind() {
        ResourceType<Integer> kind = ResourceTypes.register(MaxtechStorage.id("test_kind_transactional"), Codec.INT,
                ByteBufCodecs.VAR_INT.cast(), key -> key, AmountUnit.MILLIBUCKETS);
        ResourceBridges.register(kind, new ResourceBridge<Integer>() {
            @Override
            public Cache<Integer> cache(ServerLevel level, BlockPos pos, Direction side, BooleanSupplier isValid,
                    Runnable onInvalidate) {
                return () -> level.getBlockEntity(pos) instanceof StoreEntity entity && entity.txSide
                        ? Optional.of(entity.tx)
                        : Optional.empty();
            }

            @Override
            public Optional<TypeHandler<Integer>> item(ItemStack stack) {
                return stack.is(TX_CONTAINER.get()) ? Optional.of(txStore(stack)) : Optional.empty();
            }
        });
        return kind;
    }

    /** The transactional store inside the container stack {@code stack}, made empty the first time. */
    static TxStore txStore(ItemStack stack) {
        return TX_STORES.computeIfAbsent(stack, ignored -> new TxStore());
    }

    /** The store inside the container stack {@code stack}, made empty the first time it is asked for. */
    static Store store(ItemStack stack) {
        return ITEM_STORES.computeIfAbsent(stack, ignored -> new Store());
    }

    /** The store's configured faces ({@link Store#facesIn}, {@link Store#facesOut}) as the bridge's face hint. */
    private static int faces(ServerLevel level, BlockPos pos, boolean insert) {
        if (level.getBlockEntity(pos) instanceof StoreEntity entity) {
            return insert ? entity.store.facesIn : entity.store.facesOut;
        }
        return ResourceBridge.UNKNOWN_FACES;
    }

    @SubscribeEvent
    static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(SIMULATING_STORE, STORE_TYPE.get(),
                (entity, side) -> entity.store.executeOnly ? null : entity.store);
        event.registerBlockEntity(EXECUTE_ONLY_STORE, STORE_TYPE.get(),
                (entity, side) -> entity.store.executeOnly ? entity.store : null);
        event.registerItem(SIMULATING_ITEM, (stack, context) -> store(stack), CONTAINER.get());
    }

    /** One key with an amount, up to {@link #CAPACITY}; changes at once, never in a transaction. */
    static final class Store {
        int key;
        int amount;
        /** Which kind the store is offered as; set before anything looks it up. */
        boolean executeOnly;
        /** Whether executes move half of what they are asked (rounded up) while simulations promise all of it. */
        boolean lies;
        /** Whether executing inserts move half of what they are asked (rounded up); extracts stay honest. */
        boolean shortInserts;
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
        int facesIn = ResourceBridge.UNKNOWN_FACES;
        int facesOut = ResourceBridge.UNKNOWN_FACES;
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
            int moved = lies || shortInserts ? (room + 1) / 2 : room;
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

    /** One key with an amount, up to {@link #CAPACITY}, journalled in the transaction it is changed in. */
    static final class TxStore extends SnapshotJournal<int[]> implements TypeHandler<Integer> {
        int key;
        int amount;
        /** How many inserts and extracts changed it, rolled back or not. */
        int executes;

        @Override
        public int size() {
            return 1;
        }

        @Override
        public Optional<Integer> resourceAt(int index) {
            return amount > 0 ? Optional.of(key) : Optional.empty();
        }

        @Override
        public long amountAt(int index) {
            return amount;
        }

        @Override
        public long insert(Integer what, long asked, TransactionContext transaction) {
            if (asked <= 0 || (amount > 0 && what != key)) {
                return 0;
            }
            int room = (int) Math.min(asked, CAPACITY - amount);
            if (room <= 0) {
                return 0;
            }
            updateSnapshots(transaction);
            executes++;
            key = what;
            amount += room;
            return room;
        }

        @Override
        public long extract(Integer what, long asked, TransactionContext transaction) {
            if (asked <= 0 || amount <= 0 || what != key) {
                return 0;
            }
            int out = (int) Math.min(asked, amount);
            updateSnapshots(transaction);
            executes++;
            amount -= out;
            return out;
        }

        @Override
        public boolean transactional() {
            return true;
        }

        @Override
        protected int[] createSnapshot() {
            return new int[]{key, amount};
        }

        @Override
        protected void revertToSnapshot(int[] snapshot) {
            key = snapshot[0];
            amount = snapshot[1];
        }
    }

    private static final class StoreAccess implements SimulatingTypeHandler.Access<Integer, Store> {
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
        /** The {@link #TRANSACTIONAL} kind's store, offered on every face while {@link #txSide} is set. */
        final TxStore tx = new TxStore();
        boolean txSide;

        StoreEntity(BlockPos pos, BlockState state) {
            super(STORE_TYPE.get(), pos, state);
        }
    }
}
