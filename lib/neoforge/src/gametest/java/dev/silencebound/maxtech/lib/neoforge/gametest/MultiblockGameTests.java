package dev.silencebound.maxtech.lib.neoforge.gametest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.multiblock.CoreMode;
import dev.silencebound.maxtech.lib.api.multiblock.FreeForm;
import dev.silencebound.maxtech.lib.api.multiblock.MemberRole;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockCore;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockLogic;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockType;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.api.save.SaveViews;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.jspecify.annotations.Nullable;

/**
 * Lib's multiblocks in a real level through the api: test member blocks call the hooks and their block entities hold a
 * {@link MultiblockCore}. Placing joins, a bridge merges into the oldest (moving the state's items), a break splits on
 * the core's next tick, a broken core hands its state over, and a core's unload and reload keeps the membership without
 * a fill, dropping a member broken meanwhile. A designated core and parts without block entities conflict with a second
 * core.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class MultiblockGameTests {
    private static final String[] NAMES = {"multiblock_place", "multiblock_merge", "multiblock_split",
            "multiblock_reload", "multiblock_hand_over", "multiblock_designated", "multiblock_merge_reload",
            "multiblock_designated_reload", "multiblock_no_member_save"};
    /** Block ticks run per position, to see that two breaks in one tick cost one refill. */
    private static final Long2IntOpenHashMap TICKS = new Long2IntOpenHashMap();
    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechLib.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);
    private static final Registrar<Block> BLOCKS = Registrars.create(MaxtechLib.MOD_ID, Registries.BLOCK);
    private static final Registrar<BlockEntityType<?>> ENTITIES = Registrars.create(MaxtechLib.MOD_ID,
            Registries.BLOCK_ENTITY_TYPE);

    public static final RegistryEntry<Block, MemberBlock> MEMBER = BLOCKS.register("test_multiblock_member",
            id -> new MemberBlock(BlockBehaviour.Properties.of().strength(1.5F), () -> MultiblockGameTests.ELECTED,
                    true));
    static final RegistryEntry<Block, MemberBlock> CORE = BLOCKS.register("test_multiblock_core",
            id -> new MemberBlock(BlockBehaviour.Properties.of().strength(1.5F), () -> MultiblockGameTests.DESIGNATED,
                    true));
    static final RegistryEntry<Block, MemberBlock> PART = BLOCKS.register("test_multiblock_part",
            id -> new MemberBlock(BlockBehaviour.Properties.of().strength(1.5F), () -> MultiblockGameTests.DESIGNATED,
                    false));
    static final RegistryEntry<Block, MemberBlock> UNLISTED = BLOCKS.register("test_multiblock_unlisted",
            id -> new MemberBlock(BlockBehaviour.Properties.of().strength(1.5F), () -> MultiblockGameTests.NO_MEMBERS,
                    true));
    static final RegistryEntry<BlockEntityType<?>, BlockEntityType<CoreEntity>> MEMBER_ENTITY = ENTITIES.register(
            "test_multiblock_member",
            () -> new BlockEntityType<>((pos, state) -> new CoreEntity(pos, state), Set.of(MEMBER.get()), null));
    static final RegistryEntry<BlockEntityType<?>, BlockEntityType<CoreEntity>> CORE_ENTITY = ENTITIES.register(
            "test_multiblock_core",
            () -> new BlockEntityType<>((pos, state) -> new CoreEntity(pos, state), Set.of(CORE.get()), null));
    static final RegistryEntry<BlockEntityType<?>, BlockEntityType<CoreEntity>> UNLISTED_ENTITY = ENTITIES.register(
            "test_multiblock_unlisted",
            () -> new BlockEntityType<>((pos, state) -> new CoreEntity(pos, state), Set.of(UNLISTED.get()), null));

    /** Elected members; merged states add their items up, the absorbed one is left empty. */
    public static final MultiblockType<Items> ELECTED = FreeForm
            .<Items>builder(MaxtechLib.id("test_multiblock_member"),
                    state -> state.is(MEMBER.get()) ? MemberRole.MEMBER : MemberRole.NONE)
            .saveState(Items.CODEC).logic(new MultiblockLogic<>() {
                @Override
                public void merged(Multiblock<Items> survivor, Multiblock<Items> absorbed) {
                    survivor.state().count += absorbed.state().count;
                    absorbed.state().count = 0;
                }
            }).build(Items::new);
    /** A designated core with parts that have no block entity. */
    static final MultiblockType<Items> DESIGNATED = FreeForm
            .<Items>builder(MaxtechLib.id("test_multiblock_core"),
                    state -> state.is(CORE.get())
                            ? MemberRole.CORE
                            : state.is(PART.get()) ? MemberRole.MEMBER : MemberRole.NONE)
            .core(CoreMode.DESIGNATED).saveState(Items.CODEC).build(Items::new);

    /** Elected members whose core saves no member list: the fill finds them again on load. */
    static final MultiblockType<Items> NO_MEMBERS = FreeForm
            .<Items>builder(MaxtechLib.id("test_multiblock_unlisted"),
                    state -> state.is(UNLISTED.get()) ? MemberRole.MEMBER : MemberRole.NONE)
            .saveMembers(false).saveState(Items.CODEC).build(Items::new);

    private static final ResourceLocation STRUCTURE = MaxtechLib.id("empty_7x2x3");

    static {
        FUNCTIONS.register(NAMES[0], () -> MultiblockGameTests::place);
        FUNCTIONS.register(NAMES[1], () -> MultiblockGameTests::merge);
        FUNCTIONS.register(NAMES[2], () -> MultiblockGameTests::split);
        FUNCTIONS.register(NAMES[3], () -> MultiblockGameTests::reload);
        FUNCTIONS.register(NAMES[4], () -> MultiblockGameTests::handOver);
        FUNCTIONS.register(NAMES[5], () -> MultiblockGameTests::designated);
        FUNCTIONS.register(NAMES[6], () -> MultiblockGameTests::mergeReload);
        FUNCTIONS.register(NAMES[7], () -> MultiblockGameTests::designatedReload);
        FUNCTIONS.register(NAMES[8], () -> MultiblockGameTests::noMemberSave);
    }

    private MultiblockGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechLib.id("multiblock"));
        for (String name : NAMES) {
            ResourceLocation id = MaxtechLib.id(name);
            event.registerTest(id,
                    new FunctionGameTestInstance(ResourceKey.create(GameTestRegistries.TEST_FUNCTION, id),
                            new TestData<>(environment, STRUCTURE, 40, 0, true)));
        }
    }

    /** A state holding a count, saved with the core. */
    public static final class Items {
        static final Codec<Items> CODEC = Codec.INT.xmap(Items::new, items -> items.count);
        public int count;

        Items() {
        }

        Items(int count) {
            this.count = count;
        }
    }

    /** A member or core block that calls the multiblock hooks. */
    public static final class MemberBlock extends Block implements EntityBlock {
        private final Supplier<MultiblockType<Items>> type;
        private final boolean hasEntity;

        MemberBlock(Properties properties, Supplier<MultiblockType<Items>> type, boolean hasEntity) {
            super(properties);
            this.type = type;
            this.hasEntity = hasEntity;
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return MapCodec.unit(this);
        }

        @Override
        protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moved) {
            super.onPlace(state, level, pos, oldState, moved);
            Multiblocks.onPlace(type.get(), level, pos);
        }

        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
            Multiblocks.onRemove(type.get(), level, pos);
            super.onRemove(state, level, pos, newState, moved);
        }

        @Override
        protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            TICKS.addTo(pos.asLong(), 1);
            Multiblocks.tick(type.get(), level, pos);
        }

        @Override
        public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return hasEntity ? new CoreEntity(pos, state) : null;
        }
    }

    /** A block entity holding a multiblock core. */
    public static final class CoreEntity extends BlockEntity {
        public final MultiblockCore<Items> core;

        CoreEntity(BlockPos pos, BlockState state) {
            super(state.is(CORE.get())
                    ? CORE_ENTITY.get()
                    : state.is(UNLISTED.get()) ? UNLISTED_ENTITY.get() : MEMBER_ENTITY.get(), pos, state);
            core = Multiblocks
                    .newCore(state.is(CORE.get()) ? DESIGNATED : state.is(UNLISTED.get()) ? NO_MEMBERS : ELECTED);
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

    private static BlockPos row(GameTestHelper helper, int x) {
        return helper.absolutePos(new BlockPos(x, 0, 1));
    }

    private static void set(GameTestHelper helper, int x, Block block) {
        helper.setBlock(new BlockPos(x, 0, 1), block.defaultBlockState());
    }

    private static Multiblock<Items> find(GameTestHelper helper, MultiblockType<Items> type, int x) {
        Optional<Multiblock<Items>> found = Multiblocks.find(type, helper.getLevel(), row(helper, x));
        if (found.isEmpty()) {
            throw new GameTestAssertException("No multiblock at " + x);
        }
        return found.get();
    }

    private static CoreEntity entity(GameTestHelper helper, int x) {
        if (helper.getLevel().getBlockEntity(row(helper, x)) instanceof CoreEntity entity) {
            return entity;
        }
        throw new GameTestAssertException("No multiblock block entity at " + x);
    }

    /** Neighbours join one multiblock; the first block is its core and only its block entity has it. */
    private static void place(GameTestHelper helper) {
        for (int x = 1; x <= 3; x++) {
            set(helper, x, MEMBER.get());
        }
        Multiblock<Items> multiblock = find(helper, ELECTED, 3);
        helper.assertValueEqual(multiblock.size(), 3, "members");
        helper.assertValueEqual(multiblock.core(), row(helper, 1).asLong(), "core");
        helper.assertTrue(find(helper, ELECTED, 1).equals(multiblock), "one multiblock");
        helper.assertTrue(Multiblocks.find(ELECTED, helper.getLevel(), row(helper, 5)).isEmpty(), "no member at 5");
        helper.startSequence().thenExecuteAfter(1, () -> {
            helper.assertTrue(entity(helper, 1).core.multiblock().isPresent(), "the core's block entity");
            helper.assertTrue(entity(helper, 2).core.multiblock().isEmpty(), "a member's block entity");
        }).thenSucceed();
    }

    /**
     * A bridge merges two multiblocks into the one placed first; the logic moves the absorbed state's items, and the
     * absorbed core saves nothing any more.
     */
    private static void merge(GameTestHelper helper) {
        set(helper, 1, MEMBER.get());
        find(helper, ELECTED, 1).state().count = 5;
        helper.startSequence().thenExecuteAfter(1, () -> {
            set(helper, 3, MEMBER.get());
            find(helper, ELECTED, 3).state().count = 7;
        }).thenExecuteAfter(1, () -> {
            // Both cores' block entities are loaded now, so the absorbed one knew it was a core.
            set(helper, 2, MEMBER.get());
            Multiblock<Items> merged = find(helper, ELECTED, 3);
            helper.assertValueEqual(merged.core(), row(helper, 1).asLong(), "the older core survives");
            helper.assertValueEqual(merged.size(), 3, "members");
            helper.assertValueEqual(merged.state().count, 12, "items moved into the survivor");
        }).thenExecuteAfter(1, () -> {
            HolderLookup.Provider registries = helper.getLevel().registryAccess();
            helper.assertFalse(entity(helper, 3).saveWithoutMetadata(registries).contains("multiblock"),
                    "the absorbed core saves no multiblock");
            CompoundTag saved = entity(helper, 1).saveWithoutMetadata(registries).getCompound("multiblock");
            helper.assertValueEqual(saved.getInt("state"), 12, "saved state");
            helper.assertValueEqual(saved.getLongArray("members").length, 3, "saved members");
            helper.assertTrue(saved.contains("data_version"), "format version saved");
        }).thenSucceed();
    }

    /** A break leaves at once and splits on the core's next tick, once for two breaks in the same tick. */
    private static void split(GameTestHelper helper) {
        for (int x = 0; x <= 6; x++) {
            set(helper, x, MEMBER.get());
        }
        set(helper, 2, Blocks.AIR);
        set(helper, 4, Blocks.AIR);
        Multiblock<Items> before = find(helper, ELECTED, 0);
        helper.assertValueEqual(before.size(), 5, "members leave at once");
        helper.assertTrue(find(helper, ELECTED, 6).equals(before), "the split waits for the core's tick");
        helper.assertTrue(helper.getLevel().getBlockTicks().hasScheduledTick(row(helper, 0), MEMBER.get()),
                "a refill tick at the core");
        helper.startSequence().thenExecuteAfter(2, () -> {
            int refills = 0;
            for (int x = 0; x <= 6; x++) {
                refills += TICKS.get(row(helper, x).asLong());
            }
            helper.assertValueEqual(refills, 1, "refills for two breaks");
            Multiblock<Items> left = find(helper, ELECTED, 0);
            Multiblock<Items> middle = find(helper, ELECTED, 3);
            Multiblock<Items> right = find(helper, ELECTED, 6);
            helper.assertValueEqual(left.size(), 2, "left part");
            helper.assertValueEqual(middle.size(), 1, "middle part");
            helper.assertValueEqual(right.size(), 2, "right part");
            helper.assertTrue(!left.equals(middle) && !middle.equals(right) && !left.equals(right),
                    "three multiblocks");
            helper.assertTrue(left.state().equals(before.state()), "the core keeps its state");
            helper.assertTrue(right.formed(), "a split part works");
        }).thenSucceed();
    }

    /**
     * The core saves, unloads and loads again: while unloaded its members find no multiblock; loaded, it is back with
     * its state and members without a fill, less the member broken while it was away.
     */
    private static void reload(GameTestHelper helper) {
        for (int x = 1; x <= 4; x++) {
            set(helper, x, MEMBER.get());
        }
        find(helper, ELECTED, 1).state().count = 9;
        helper.startSequence().thenExecuteAfter(1, () -> reloadCore(helper, 1, () -> {
            helper.assertTrue(Multiblocks.find(ELECTED, helper.getLevel(), row(helper, 3)).isEmpty(),
                    "inactive while unloaded");
            // Broken while the core is away: the hook finds no multiblock to tell.
            set(helper, 4, Blocks.AIR);
        })).thenExecuteAfter(1, () -> {
            Multiblock<Items> multiblock = find(helper, ELECTED, 3);
            helper.assertValueEqual(multiblock.core(), row(helper, 1).asLong(), "core");
            helper.assertValueEqual(multiblock.size(), 3, "members without the broken one");
            helper.assertFalse(multiblock.contains(row(helper, 4).asLong()), "the broken member left");
            helper.assertValueEqual(multiblock.state().count, 9, "saved state");
        }).thenSucceed();
    }

    /** Saves the core at {@code x}, unloads it, runs {@code whileAway} and loads the saved block entity again. */
    private static void reloadCore(GameTestHelper helper, int x, Runnable whileAway) {
        ServerLevel level = helper.getLevel();
        BlockPos corePos = row(helper, x);
        CoreEntity core = entity(helper, x);
        CompoundTag saved = core.saveWithFullMetadata(level.registryAccess());
        core.onChunkUnloaded();
        level.getChunkAt(corePos).removeBlockEntity(corePos);
        whileAway.run();
        BlockEntity loaded = BlockEntity.loadStatic(corePos, level.getBlockState(corePos), saved,
                level.registryAccess());
        if (loaded == null) {
            throw new GameTestAssertException("The core did not load");
        }
        level.getChunkAt(corePos).addAndRegisterBlockEntity(loaded);
    }

    /** A merge leaves the survivor's saved members complete, and the absorbed core does not come back on a reload. */
    private static void mergeReload(GameTestHelper helper) {
        set(helper, 1, MEMBER.get());
        set(helper, 3, MEMBER.get());
        find(helper, ELECTED, 1).state().count = 5;
        find(helper, ELECTED, 3).state().count = 7;
        helper.startSequence().thenExecuteAfter(1, () -> set(helper, 2, MEMBER.get()))
                .thenExecuteAfter(1, () -> reloadCore(helper, 1, () -> {
                })).thenExecuteAfter(1, () -> {
                    Multiblock<Items> multiblock = find(helper, ELECTED, 3);
                    helper.assertValueEqual(multiblock.core(), row(helper, 1).asLong(), "the older core");
                    helper.assertValueEqual(multiblock.size(), 3, "members");
                    helper.assertValueEqual(multiblock.state().count, 12, "merged state");
                    helper.assertTrue(Multiblocks.core(ELECTED, helper.getLevel(), row(helper, 3)).isEmpty(),
                            "the absorbed core stays gone");
                }).thenSucceed();
    }

    /** A designated core's reload brings its parts, which have no block entities, back without a fill. */
    private static void designatedReload(GameTestHelper helper) {
        set(helper, 1, CORE.get());
        set(helper, 2, PART.get());
        set(helper, 3, PART.get());
        find(helper, DESIGNATED, 1).state().count = 6;
        helper.startSequence()
                .thenExecuteAfter(1,
                        () -> reloadCore(helper, 1,
                                () -> helper.assertTrue(
                                        Multiblocks.find(DESIGNATED, helper.getLevel(), row(helper, 3)).isEmpty(),
                                        "parts inactive away")))
                .thenExecuteAfter(1, () -> {
                    Multiblock<Items> multiblock = find(helper, DESIGNATED, 3);
                    helper.assertValueEqual(multiblock.size(), 3, "core and parts");
                    helper.assertTrue(multiblock.formed(), "formed again");
                    helper.assertValueEqual(multiblock.state().count, 6, "saved state");
                }).thenSucceed();
    }

    /** A type that saves no member list saves none, and the core's reload fills its members again. */
    private static void noMemberSave(GameTestHelper helper) {
        for (int x = 1; x <= 3; x++) {
            set(helper, x, UNLISTED.get());
        }
        find(helper, NO_MEMBERS, 1).state().count = 3;
        helper.startSequence().thenExecuteAfter(1, () -> {
            CompoundTag saved = entity(helper, 1).saveWithoutMetadata(helper.getLevel().registryAccess())
                    .getCompound("multiblock");
            helper.assertValueEqual(saved.getLongArray("members").length, 0, "no saved members");
            helper.assertValueEqual(saved.getInt("state"), 3, "state still saved");
            reloadCore(helper, 1, () -> {
            });
        }).thenExecuteAfter(2, () -> {
            Multiblock<Items> multiblock = find(helper, NO_MEMBERS, 3);
            helper.assertValueEqual(multiblock.size(), 3, "the fill found the members");
            helper.assertValueEqual(multiblock.state().count, 3, "saved state");
        }).thenSucceed();
    }

    /** A broken elected core hands its state to the next member, whose block entity then saves it. */
    private static void handOver(GameTestHelper helper) {
        for (int x = 1; x <= 3; x++) {
            set(helper, x, MEMBER.get());
        }
        find(helper, ELECTED, 1).state().count = 4;
        helper.startSequence().thenExecuteAfter(1, () -> {
            set(helper, 1, Blocks.AIR);
            Multiblock<Items> multiblock = find(helper, ELECTED, 3);
            helper.assertValueEqual(multiblock.core(), row(helper, 2).asLong(), "the next member is the core");
            helper.assertValueEqual(multiblock.state().count, 4, "state handed over");
        }).thenExecuteAfter(2, () -> {
            Multiblock<Items> multiblock = find(helper, ELECTED, 3);
            helper.assertValueEqual(multiblock.size(), 2, "members after the refill");
            CompoundTag saved = entity(helper, 2).saveWithoutMetadata(helper.getLevel().registryAccess())
                    .getCompound("multiblock");
            helper.assertValueEqual(saved.getInt("state"), 4, "the new core saves the state");
            helper.assertValueEqual(saved.getLong("core"), row(helper, 2).asLong(), "saved at the new core");
        }).thenSucceed();
    }

    /** A designated core takes parts without block entities; a second core on them is a conflict until it breaks. */
    private static void designated(GameTestHelper helper) {
        set(helper, 2, PART.get());
        helper.assertTrue(Multiblocks.find(DESIGNATED, helper.getLevel(), row(helper, 2)).isEmpty(),
                "a part without a core");
        set(helper, 1, CORE.get());
        set(helper, 3, PART.get());
        Multiblock<Items> first = find(helper, DESIGNATED, 3);
        helper.assertValueEqual(first.size(), 3, "core and parts");
        helper.assertTrue(first.formed(), "formed");
        set(helper, 4, CORE.get());
        Multiblock<Items> second = Multiblocks.core(DESIGNATED, helper.getLevel(), row(helper, 4)).orElseThrow();
        helper.assertTrue(first.conflict() && !first.formed() && !second.formed(), "two cores: neither works");
        set(helper, 4, Blocks.AIR);
        helper.assertTrue(first.formed() && !first.conflict(), "the first works again");
        helper.succeed();
    }
}
