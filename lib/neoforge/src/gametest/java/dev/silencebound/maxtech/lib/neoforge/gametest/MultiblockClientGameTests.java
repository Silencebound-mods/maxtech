package dev.silencebound.maxtech.lib.neoforge.gametest;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.multiblock.ConnectedFaces;
import dev.silencebound.maxtech.lib.api.multiblock.CoreMode;
import dev.silencebound.maxtech.lib.api.multiblock.FreeForm;
import dev.silencebound.maxtech.lib.api.multiblock.FreeFormPreview;
import dev.silencebound.maxtech.lib.api.multiblock.MemberRole;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockConnections;
import dev.silencebound.maxtech.lib.neoforge.api.multiblock.MultiblockModelData;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockCore;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockPreviews;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockType;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import dev.silencebound.maxtech.lib.api.multiblock.Need;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.api.save.SaveViews;
import dev.silencebound.maxtech.lib.multiblock.PreviewService;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import io.netty.buffer.Unpooled;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jspecify.annotations.Nullable;

/**
 * The client side of Lib's multiblocks on a small test multiblock: members with a block entity keep their connections
 * there (the model data path), parts without one keep them in their block state with {@code formed}; only members of
 * the same formed multiblock connect. The preview payload carries the nearest multiblock's members, growth frontier,
 * whether one more block helps and its lines, and survives the wire.
 *
 * <p>
 * The same blocks are a dev-run showcase: {@code /give @s maxtech_lib:test_connected_member} (elected, limit 6), or
 * {@code test_connected_core} with {@code test_connected_part} (designated, parts grey until a core forms them).
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class MultiblockClientGameTests {
    private static final String[] NAMES = {"multiblock_connections_state", "multiblock_connections_model_data",
            "multiblock_preview_payload", "multiblock_preview_conflict"};
    /** The elected limit, small enough to see the preview's "full" and "dark" lines in a dev run. */
    static final int LIMIT = 6;
    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechLib.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);
    private static final Registrar<Block> BLOCKS = Registrars.create(MaxtechLib.MOD_ID, Registries.BLOCK);
    private static final Registrar<Item> ITEMS = Registrars.create(MaxtechLib.MOD_ID, Registries.ITEM);
    private static final Registrar<BlockEntityType<?>> ENTITIES = Registrars.create(MaxtechLib.MOD_ID,
            Registries.BLOCK_ENTITY_TYPE);

    static final RegistryEntry<Block, EntityMemberBlock> MEMBER = BLOCKS.register("test_connected_member",
            id -> new EntityMemberBlock(BlockBehaviour.Properties.of().strength(1.5F)));
    static final RegistryEntry<Block, StateMemberBlock> CORE = BLOCKS.register("test_connected_core",
            id -> new StateMemberBlock(BlockBehaviour.Properties.of().strength(1.5F), true));
    static final RegistryEntry<Block, StateMemberBlock> PART = BLOCKS.register("test_connected_part",
            id -> new StateMemberBlock(BlockBehaviour.Properties.of().strength(1.5F), false));
    static final RegistryEntry<Item, BlockItem> MEMBER_ITEM = ITEMS.register("test_connected_member",
            id -> new BlockItem(MEMBER.get(), new Item.Properties()));
    static final RegistryEntry<Item, BlockItem> CORE_ITEM = ITEMS.register("test_connected_core",
            id -> new BlockItem(CORE.get(), new Item.Properties()));
    static final RegistryEntry<Item, BlockItem> PART_ITEM = ITEMS.register("test_connected_part",
            id -> new BlockItem(PART.get(), new Item.Properties()));
    static final RegistryEntry<BlockEntityType<?>, BlockEntityType<MemberEntity>> MEMBER_ENTITY = ENTITIES.register(
            "test_connected_member",
            () -> new BlockEntityType<>((pos, state) -> new MemberEntity(pos, state), Set.of(MEMBER.get()), null));
    static final RegistryEntry<BlockEntityType<?>, BlockEntityType<CoreEntity>> CORE_ENTITY = ENTITIES.register(
            "test_connected_core",
            () -> new BlockEntityType<>((pos, state) -> new CoreEntity(pos, state), Set.of(CORE.get()), null));

    /** Elected members with block entities that keep their connections; at most {@link #LIMIT} active. */
    static final MultiblockType<MultiblockGameTests.Items> ELECTED = FreeForm.<MultiblockGameTests.Items>builder(
            MaxtechLib.id("test_connected_member"),
            state -> state.is(MEMBER.get()) ? MemberRole.MEMBER : MemberRole.NONE).limit(multiblock -> LIMIT)
            .connectedTextures().build(MultiblockGameTests.Items::new);
    /** A designated core with parts that keep their connections in their block states. */
    static final MultiblockType<MultiblockGameTests.Items> DESIGNATED = FreeForm.<MultiblockGameTests.Items>builder(
            MaxtechLib.id("test_connected_core"),
            state -> state.is(CORE.get())
                    ? MemberRole.CORE
                    : state.is(PART.get()) ? MemberRole.MEMBER : MemberRole.NONE)
            .core(CoreMode.DESIGNATED).connectedTextures().build(MultiblockGameTests.Items::new);

    private static final ResourceLocation STRUCTURE = MaxtechLib.id("empty_7x2x3");
    private static final int WEST = ConnectedFaces.connection(Direction.WEST);
    private static final int EAST = ConnectedFaces.connection(Direction.EAST);

    static {
        FUNCTIONS.register(NAMES[0], () -> MultiblockClientGameTests::connectionsInState);
        FUNCTIONS.register(NAMES[1], () -> MultiblockClientGameTests::connectionsInModelData);
        FUNCTIONS.register(NAMES[2], () -> MultiblockClientGameTests::previewPayload);
        FUNCTIONS.register(NAMES[3], () -> MultiblockClientGameTests::previewConflict);
        MultiblockPreviews.register(ELECTED, FreeFormPreview.standard());
        MultiblockPreviews.register(DESIGNATED, FreeFormPreview.standard());
    }

    private MultiblockClientGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechLib.id("multiblock_client"));
        for (String name : NAMES) {
            ResourceLocation id = MaxtechLib.id(name);
            event.registerTest(id,
                    new FunctionGameTestInstance(ResourceKey.create(GameTestRegistries.TEST_FUNCTION, id),
                            new TestData<>(environment, STRUCTURE, 40, 0, true)));
        }
    }

    /** Calls the multiblock hooks of {@code type}. */
    private static void placed(MultiblockType<?> type, Level level, BlockPos pos, BlockState state,
            BlockState oldState) {
        if (!oldState.is(state.getBlock())) {
            Multiblocks.onPlace(type, level, pos);
        }
    }

    /** A member with a block entity: an elected member that keeps its connections in its block entity. */
    public static final class EntityMemberBlock extends Block implements EntityBlock {
        EntityMemberBlock(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return MapCodec.unit(this);
        }

        @Override
        protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moved) {
            super.onPlace(state, level, pos, oldState, moved);
            placed(ELECTED, level, pos, state, oldState);
        }

        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
            Multiblocks.onRemove(ELECTED, level, pos);
            super.onRemove(state, level, pos, newState, moved);
        }

        @Override
        protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            Multiblocks.tick(ELECTED, level, pos);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new MemberEntity(pos, state);
        }
    }

    /** A designated core or part that keeps its connections and {@code formed} in its block state. */
    public static final class StateMemberBlock extends Block implements EntityBlock {
        private final boolean core;

        StateMemberBlock(Properties properties, boolean core) {
            super(properties);
            this.core = core;
            BlockState state = defaultBlockState().setValue(MultiblockConnections.formed(), false);
            registerDefaultState(MultiblockConnections.withMask(state, 0));
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return MapCodec.unit(this);
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(MultiblockConnections.properties()).add(MultiblockConnections.formed());
        }

        @Override
        protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moved) {
            super.onPlace(state, level, pos, oldState, moved);
            placed(DESIGNATED, level, pos, state, oldState);
        }

        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
            Multiblocks.onRemove(DESIGNATED, level, pos);
            super.onRemove(state, level, pos, newState, moved);
        }

        @Override
        protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            Multiblocks.tick(DESIGNATED, level, pos);
        }

        @Override
        public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return core ? new CoreEntity(pos, state) : null;
        }
    }

    /** Saves a multiblock core through {@code core}. */
    abstract static class Saving extends BlockEntity {
        final MultiblockCore<MultiblockGameTests.Items> core;

        Saving(BlockEntityType<?> type, BlockPos pos, BlockState state,
                MultiblockType<MultiblockGameTests.Items> multiblock) {
            super(type, pos, state);
            core = Multiblocks.newCore(multiblock);
        }

        @Override
        public void onLoad() {
            super.onLoad();
            if (level != null) {
                core.onLoad(level, worldPosition);
            }
        }

        @Override
        public void onChunkUnloaded() {
            core.onChunkUnloaded();
            super.onChunkUnloaded();
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            core.save(SaveViews.output(TagValueOutput.wrap(PortSaving.reporter(this), registries, tag)));
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            core.load(SaveViews.input(TagValueInput.create(PortSaving.reporter(this), registries, tag)));
        }
    }

    /** The designated core's block entity. */
    public static final class CoreEntity extends Saving {
        CoreEntity(BlockPos pos, BlockState state) {
            super(CORE_ENTITY.get(), pos, state, DESIGNATED);
        }
    }

    /**
     * An elected member's block entity: keeps its connections, syncs them in its update tag and hands them to the model
     * as model data, re-meshing on the client when they change.
     */
    public static final class MemberEntity extends Saving implements MultiblockConnections.Holder {
        private static final String CONNECTIONS = "connections";
        private int connections;

        MemberEntity(BlockPos pos, BlockState state) {
            super(MEMBER_ENTITY.get(), pos, state, ELECTED);
        }

        @Override
        public int connections() {
            return connections;
        }

        @Override
        public void setConnections(int mask) {
            connections = mask;
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putInt(CONNECTIONS, connections);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            int before = connections;
            connections = tag.getInt(CONNECTIONS);
            Level here = level;
            if (here != null && here.isClientSide() && before != connections) {
                requestModelDataUpdate();
                here.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_IMMEDIATE);
            }
        }

        @Override
        public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
            CompoundTag tag = new CompoundTag();
            tag.putInt(CONNECTIONS, connections);
            return tag;
        }

        @Override
        public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }

        @Override
        public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket packet,
                HolderLookup.Provider registries) {
            loadAdditional(packet.getTag(), registries);
        }

        @Override
        public ModelData getModelData() {
            return ModelData.of(MultiblockModelData.CONNECTIONS, connections);
        }
    }

    private static void set(GameTestHelper helper, int x, Block block) {
        helper.setBlock(new BlockPos(x, 0, 1), block.defaultBlockState());
    }

    private static BlockState state(GameTestHelper helper, int x) {
        return helper.getBlockState(new BlockPos(x, 0, 1));
    }

    private static int stateMask(GameTestHelper helper, int x) {
        return MultiblockConnections.mask(state(helper, x));
    }

    private static int entityMask(GameTestHelper helper, int x) {
        return GameTestHelpers.getBlockEntity(helper, new BlockPos(x, 0, 1), MemberEntity.class).connections();
    }

    /**
     * Parts and core keep the sides towards their formed multiblock in their states, parts with {@code formed}; a
     * second core makes a conflict that connects nothing, and breaking it connects them again.
     */
    private static void connectionsInState(GameTestHelper helper) {
        set(helper, 2, PART.get());
        set(helper, 3, PART.get());
        set(helper, 1, CORE.get());
        helper.startSequence().thenExecuteAfter(2, () -> {
            helper.assertValueEqual(stateMask(helper, 1), EAST, "core");
            helper.assertValueEqual(stateMask(helper, 2), WEST | EAST, "middle part");
            helper.assertValueEqual(stateMask(helper, 3), WEST, "end part");
            helper.assertTrue(MultiblockConnections.isFormed(state(helper, 3)), "part formed");
            set(helper, 4, CORE.get());
        }).thenExecuteAfter(2, () -> {
            for (int x = 1; x <= 4; x++) {
                helper.assertValueEqual(stateMask(helper, x), 0, "no connections in a conflict at " + x);
            }
            helper.assertFalse(MultiblockConnections.isFormed(state(helper, 2)), "part unformed in a conflict");
            set(helper, 4, Blocks.AIR);
        }).thenExecuteAfter(2, () -> {
            helper.assertValueEqual(stateMask(helper, 2), WEST | EAST, "connected again");
            helper.assertValueEqual(stateMask(helper, 3), WEST, "end part again");
            helper.assertTrue(MultiblockConnections.isFormed(state(helper, 2)), "formed again");
        }).thenSucceed();
    }

    /**
     * Members with block entities get their connections there and as model data; a break that splits the multiblock
     * leaves the parts unconnected towards each other.
     */
    private static void connectionsInModelData(GameTestHelper helper) {
        for (int x = 1; x <= 3; x++) {
            set(helper, x, MEMBER.get());
        }
        helper.startSequence().thenExecuteAfter(2, () -> {
            helper.assertValueEqual(entityMask(helper, 1), EAST, "first");
            helper.assertValueEqual(entityMask(helper, 2), WEST | EAST, "middle");
            helper.assertValueEqual(entityMask(helper, 3), WEST, "last");
            Integer data = GameTestHelpers.getBlockEntity(helper, new BlockPos(2, 0, 1), MemberEntity.class)
                    .getModelData().get(MultiblockModelData.CONNECTIONS);
            helper.assertValueEqual(data, WEST | EAST, "model data");
            set(helper, 2, Blocks.AIR);
        }).thenExecuteAfter(2, () -> {
            helper.assertValueEqual(entityMask(helper, 1), 0, "first alone");
            helper.assertValueEqual(entityMask(helper, 3), 0, "last alone");
            set(helper, 2, MEMBER.get());
        }).thenExecuteAfter(2, () -> {
            helper.assertValueEqual(entityMask(helper, 1), EAST, "merged again");
            helper.assertValueEqual(entityMask(helper, 2), WEST | EAST, "the bridge");
        }).thenSucceed();
    }

    /**
     * Holding a member near a multiblock previews its members, the free cells next to it, that one more block helps and
     * the room left; the payload reads back the same. Far away there is none.
     */
    @SuppressWarnings("removal") // the only way to a ServerPlayer with a connection
    private static void previewPayload(GameTestHelper helper) {
        for (int x = 1; x <= 3; x++) {
            set(helper, x, MEMBER.get());
        }
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        try {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MEMBER_ITEM.get()));
            Vec3 at = helper.absoluteVec(new Vec3(2.5, 1, 2.5));
            player.moveTo(at.x, at.y, at.z);
            PreviewService.Preview preview = PreviewService.compute(player);
            helper.assertValueEqual(preview.multiblockType(), ELECTED.id(), "type");
            helper.assertValueEqual(preview.core(), helper.absolutePos(new BlockPos(1, 0, 1)).asLong(), "core");
            helper.assertValueEqual(preview.members().size(), 3, "members");
            long next = helper.absolutePos(new BlockPos(4, 0, 1)).asLong();
            helper.assertTrue(preview.growth().contains(next), "the free cell beside the row");
            for (int x = 1; x <= 3; x++) {
                helper.assertFalse(preview.growth().contains(helper.absolutePos(new BlockPos(x, 0, 1)).asLong()),
                        "no growth on a member");
            }
            helper.assertTrue(preview.helps(), "one more block helps under the limit");
            helper.assertFalse(preview.conflict(), "no conflict");
            helper.assertValueEqual(preview.needs().size(), 1, "lines");
            Need room = preview.needs().get(0);
            helper.assertValueEqual(room.key(), FreeFormPreview.ROOM_KEY, "room line");
            helper.assertValueEqual(room.args().get(2).getString(), Integer.toString(LIMIT - 3), "room left");

            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                    helper.getLevel().registryAccess());
            PreviewService.Preview.STREAM_CODEC.encode(buf, preview);
            PreviewService.Preview read = PreviewService.Preview.STREAM_CODEC.decode(buf);
            helper.assertValueEqual(read, preview, "read back");

            Vec3 far = helper.absoluteVec(new Vec3(2.5, 1, 2.5 + MultiblockPreviews.NEAR + 4));
            player.moveTo(far.x, far.y, far.z);
            helper.assertTrue(PreviewService.compute(player).isNone(), "nothing near");
            player.moveTo(at.x, at.y, at.z);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Blocks.STONE));
            helper.assertTrue(PreviewService.compute(player).isNone(), "not a member block");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /** A designated conflict previews its members red: no growth, nothing helps, the conflict line. */
    @SuppressWarnings("removal") // the only way to a ServerPlayer with a connection
    private static void previewConflict(GameTestHelper helper) {
        set(helper, 1, CORE.get());
        set(helper, 2, PART.get());
        set(helper, 3, CORE.get());
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        try {
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(PART_ITEM.get()));
            Vec3 at = helper.absoluteVec(new Vec3(2.5, 1, 2.5));
            player.moveTo(at.x, at.y, at.z);
            PreviewService.Preview preview = PreviewService.compute(player);
            helper.assertValueEqual(preview.multiblockType(), DESIGNATED.id(), "type");
            helper.assertValueEqual(preview.members().size(), 3, "both cores and the part");
            helper.assertTrue(preview.conflict(), "conflict");
            helper.assertTrue(preview.growth().isEmpty(), "no growth in a conflict");
            helper.assertFalse(preview.helps(), "nothing helps");
            helper.assertValueEqual(preview.needs().get(0).key(), FreeFormPreview.CONFLICT_KEY, "conflict line");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }
}
