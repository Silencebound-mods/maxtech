package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.conduit.ConduitBlock;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.research.StorageResearch;
import dev.silencebound.maxtech.storage.tool.canister.CanisterContent;
import dev.silencebound.maxtech.storage.tool.canister.CanisterContents;
import dev.silencebound.maxtech.storage.tool.canister.CanisterMoves;
import dev.silencebound.maxtech.storage.tool.canister.CanisterSelect;
import dev.silencebound.maxtech.storage.tool.canister.CanisterSlotUpgradeItem;
import dev.silencebound.maxtech.storage.tool.canister.NetworkCanisterItem;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The network canister: fills and empties count the tier's capacity from config, slot upgrades add slots, a slot never
 * mixes resources, fluids are picked up and placed like a bucket, every move counts only what the other side really
 * moved (a full network, a handler that takes less or lies about it), and contents survive saving, unknown kinds too.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class CanisterGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final List<String> NAMES = new ArrayList<>();
    private static final BlockPos CORE = new BlockPos(5, 1, 2);
    private static final StoredKey<?> WATER = StorageKeys.of(FluidKey.of(Fluids.WATER));
    private static final StoredKey<?> LAVA = StorageKeys.of(FluidKey.of(Fluids.LAVA));
    private static final StoredKey<?> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final long BUCKET = 1000;
    private static final String TIERS = "canister_tier_counts";

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        ResourceTestContent.init();
        register("canister_slot_upgrade", CanisterGameTests::slotUpgrade);
        register("canister_refuses_mixing", CanisterGameTests::refusesMixing);
        register("canister_world_place_pickup", CanisterGameTests::worldPlacePickup);
        register("canister_partial_network", CanisterGameTests::partialNetwork);
        register("canister_partial_handler", CanisterGameTests::partialHandler);
        register("canister_saves_contents", CanisterGameTests::savesContents);
        register("canister_waterlogging", CanisterGameTests::waterlogging);
        register("canister_creative", CanisterGameTests::creative);
        register("canister_place_refused", CanisterGameTests::placeRefused);
        StorageTests.function(TIERS, StorageTestEnvironment.clearing(CanisterGameTests::tierCounts));
    }

    private CanisterGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("canister"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, STRUCTURE, 200);
        }
        // Small tiers, so the counts show the config is read per tier.
        StorageTests.test(event,
                event.registerEnvironment(MaxtechStorage.id("canister_tiers"),
                        new StorageTestEnvironment(
                                "tools.canister.tier1Buckets;tools.canister.tier2Buckets;tools.canister.tier3Buckets",
                                "2;5;9", false)),
                TIERS, STRUCTURE, 200);
    }

    /**
     * Each tier fills its slot to its configured buckets from the network and empties all of it back; the network loses
     * and regains exactly that. An unbound canister moves nothing.
     */
    private static void tierCounts(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ServerPlayer player = researched(helper, "canister_tiers");
        helper.startSequence().thenWaitUntil(() -> ready(helper, drive)).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, CORE);
            put(network, WATER, 50_000);
            List<Item> tiers = List.of(CanisterContent.NETWORK_CANISTER.get(),
                    CanisterContent.ADVANCED_NETWORK_CANISTER.get(), CanisterContent.ELITE_NETWORK_CANISTER.get());
            long[] buckets = {2, 5, 9};
            for (int i = 0; i < tiers.size(); i++) {
                ItemStack canister = bound(helper, kept(new ItemStack(tiers.get(i)), WATER, 0));
                long expected = buckets[i] * BUCKET;
                helper.assertValueEqual(CanisterMoves.fillFromNetwork(player, canister), expected, "tier fill " + i);
                helper.assertValueEqual(active(canister).amount(), expected, "tier held " + i);
                helper.assertValueEqual(network.contents().amount(WATER), 50_000 - expected, "network after " + i);
                helper.assertValueEqual(CanisterMoves.fillFromNetwork(player, canister), 0L, "full tier " + i);
                helper.assertValueEqual(CanisterMoves.emptyIntoNetwork(player, canister), expected, "tier empty " + i);
                helper.assertValueEqual(active(canister).amount(), 0L, "emptied " + i);
                helper.assertValueEqual(active(canister).key(), WATER, "kept after emptying " + i);
                helper.assertValueEqual(network.contents().amount(WATER), 50_000L, "network back " + i);
            }
            ItemStack unbound = kept(new ItemStack(CanisterContent.NETWORK_CANISTER.get()), WATER, 0);
            helper.assertValueEqual(CanisterMoves.fillFromNetwork(player, unbound), 0L, "unbound fill");
            helper.assertValueEqual(network.contents().amount(WATER), 50_000L, "network after unbound");
        }).thenSucceed();
    }

    /**
     * A new canister has one slot; each upgrade doubles it (2, then 4) and is used up; a third is refused and kept. A
     * use applies it with the upgrade in either hand. Sneak-scrolling steps the active slot round, and does nothing for
     * a one-slot canister.
     */
    private static void slotUpgrade(GameTestHelper helper) {
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), "canister_upgrade");
        ItemStack canister = new ItemStack(CanisterContent.NETWORK_CANISTER.get());
        ItemStack upgrades = new ItemStack(CanisterContent.SLOT_UPGRADE.get(), 3);
        player.setItemInHand(InteractionHand.MAIN_HAND, canister);
        helper.assertValueEqual(NetworkCanisterItem.contents(canister).slots().size(), 1, "new canister");
        helper.assertFalse(CanisterSelect.select(player, 1), "stepped a one-slot canister");

        // The upgrade in the main hand, the canister in the off hand.
        player.setItemInHand(InteractionHand.MAIN_HAND, upgrades);
        player.setItemInHand(InteractionHand.OFF_HAND, canister);
        upgrades.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        helper.assertValueEqual(NetworkCanisterItem.contents(canister).slots().size(), 2, "after one upgrade");
        helper.assertValueEqual(upgrades.getCount(), 2, "first upgrade used");
        // The canister in the main hand, the upgrade in the off hand: the canister's use comes first.
        player.setItemInHand(InteractionHand.MAIN_HAND, canister);
        player.setItemInHand(InteractionHand.OFF_HAND, upgrades);
        canister.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        helper.assertValueEqual(NetworkCanisterItem.contents(canister).slots().size(), 4, "after two upgrades");
        helper.assertValueEqual(upgrades.getCount(), 1, "second upgrade used");
        helper.assertFalse(CanisterSlotUpgradeItem.apply(player, upgrades, canister), "third upgrade");
        helper.assertValueEqual(NetworkCanisterItem.contents(canister).slots().size(), 4, "after a refused upgrade");
        helper.assertValueEqual(upgrades.getCount(), 1, "refused upgrade kept");

        helper.assertTrue(CanisterSelect.select(player, 1), "step forward");
        helper.assertValueEqual(NetworkCanisterItem.contents(canister).active(), 1, "forward");
        CanisterSelect.select(player, -1);
        CanisterSelect.select(player, -1);
        helper.assertValueEqual(NetworkCanisterItem.contents(canister).active(), 3, "back round");
        helper.succeed();
    }

    /**
     * A slot holding water takes no other resource: not from a block of another kind, not a lava source, not lava from
     * the network; a second slot takes lava.
     */
    private static void refusesMixing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = NetworkGameTests.player(level, "canister_mixing");
        ItemStack canister = kept(new ItemStack(CanisterContent.NETWORK_CANISTER.get()), WATER, 2 * BUCKET);
        BlockPos storePos = new BlockPos(2, 1, 2);
        helper.setBlock(storePos, ResourceTestContent.STORE.get());
        ResourceTestContent.StoreEntity store = GameTestHelpers.getBlockEntity(helper, storePos,
                ResourceTestContent.StoreEntity.class);
        store.txSide = true;
        store.tx.key = 7;
        store.tx.amount = 3000;
        BlockPos abs = helper.absolutePos(storePos);
        helper.assertTrue(CanisterMoves.hasStorage(level, abs, Direction.UP), "store has a handler");
        helper.assertValueEqual(CanisterMoves.fillFromBlock(level, abs, Direction.UP, canister), 0L, "mixed in");
        helper.assertValueEqual(store.tx.amount, 3000, "store after refusal");
        helper.assertValueEqual(CanisterMoves.emptyIntoBlock(level, abs, Direction.UP, canister), 0L, "water in");

        BlockPos lavaPos = new BlockPos(4, 1, 4);
        helper.setBlock(lavaPos, Blocks.LAVA);
        helper.assertValueEqual(CanisterMoves.pickUp(player, canister, hit(helper, lavaPos)), 0L, "lava picked up");
        helper.assertBlockPresent(Blocks.LAVA, lavaPos);
        helper.assertValueEqual(CanisterMoves.room(canister, active(canister), LAVA), 0L, "room for lava");
        helper.assertValueEqual(active(canister), new CanisterContents.Slot(WATER, 2 * BUCKET), "water slot");

        // The next slot is free: it takes the lava.
        canister.set(CanisterContent.CONTENTS.get(), NetworkCanisterItem.contents(canister).upgraded().cycled(1));
        helper.assertValueEqual(CanisterMoves.pickUp(player, canister, hit(helper, lavaPos)), BUCKET, "lava slot");
        helper.assertValueEqual(NetworkCanisterItem.contents(canister).slots().get(0).amount(), 2 * BUCKET,
                "water slot after lava");
        helper.succeed();
    }

    /**
     * A water source is picked up into the slot (1,000 mB) and gone; a bucket of it is placed beside the clicked face
     * and leaves the slot; with less than a bucket nothing is placed. A use looking down at a source picks it up.
     */
    private static void worldPlacePickup(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = NetworkGameTests.player(level, "canister_world");
        ItemStack canister = new ItemStack(CanisterContent.NETWORK_CANISTER.get());
        BlockPos source = new BlockPos(4, 1, 4);
        helper.setBlock(source, Blocks.WATER);
        helper.assertValueEqual(CanisterMoves.pickUp(player, canister, hit(helper, source)), BUCKET, "picked up");
        helper.assertBlockPresent(Blocks.AIR, source);
        helper.assertValueEqual(active(canister), new CanisterContents.Slot(WATER, BUCKET), "slot after pickup");

        BlockPos floor = new BlockPos(8, 1, 8);
        helper.setBlock(floor, Blocks.STONE);
        helper.assertValueEqual(CanisterMoves.place(player, canister, hit(helper, floor)), BUCKET, "placed");
        helper.assertBlockPresent(Blocks.WATER, floor.above());
        helper.assertValueEqual(active(canister), new CanisterContents.Slot(WATER, 0), "slot after placing");
        BlockPos other = new BlockPos(12, 1, 8);
        helper.setBlock(other, Blocks.STONE);
        canister.set(CanisterContent.CONTENTS.get(),
                NetworkCanisterItem.contents(canister).with(0, new CanisterContents.Slot(WATER, BUCKET - 1)));
        helper.assertValueEqual(CanisterMoves.place(player, canister, hit(helper, other)), 0L, "placed a part");
        helper.assertBlockPresent(Blocks.AIR, other.above());

        // A use, looking straight down at a source from above it.
        BlockPos pool = new BlockPos(16, 1, 8);
        helper.setBlock(pool, Blocks.WATER);
        Vec3 eye = Vec3.atCenterOf(helper.absolutePos(pool)).add(0, 1.5, 0);
        player.moveTo(eye.x, eye.y - player.getEyeHeight(), eye.z, 0, 90);
        player.setItemInHand(InteractionHand.MAIN_HAND, canister);
        NetworkCanisterItem.act(player, level, canister);
        helper.assertBlockPresent(Blocks.AIR, pool);
        helper.assertValueEqual(active(canister).amount(), 2 * BUCKET - 1, "slot after a use");
        helper.succeed();
    }

    /**
     * The network takes only what it has room for: a canister of 9 buckets into a network with 5,000 units free moves
     * 5,000 and keeps 4,000; filling from a network holding less than the room takes what it holds. Nothing is made or
     * lost.
     */
    private static void partialNetwork(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ServerPlayer player = researched(helper, "canister_partial");
        helper.startSequence().thenWaitUntil(() -> ready(helper, drive)).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, CORE);
            put(network, COBBLE, TestStorage.DEVICE_CAPACITY - 5000);
            ItemStack canister = bound(helper,
                    kept(new ItemStack(CanisterContent.NETWORK_CANISTER.get()), WATER, 9 * BUCKET));
            helper.assertValueEqual(CanisterMoves.emptyIntoNetwork(player, canister), 5000L, "into a full network");
            helper.assertValueEqual(active(canister).amount(), 4000L, "kept by the canister");
            helper.assertValueEqual(network.contents().amount(WATER), 5000L, "network water");

            take(network, COBBLE, 20_000);
            ItemStack empty = bound(helper, kept(new ItemStack(CanisterContent.NETWORK_CANISTER.get()), WATER, 0));
            helper.assertValueEqual(CanisterMoves.fillFromNetwork(player, empty), 5000L, "from a short network");
            helper.assertValueEqual(network.contents().amount(WATER), 0L, "network water after");
            helper.assertValueEqual(active(empty).amount() + active(canister).amount(), 9 * BUCKET, "water total");

            // A slot kept for water takes nothing from a network that holds only lava.
            put(network, LAVA, 3000);
            ItemStack locked = bound(helper, kept(new ItemStack(CanisterContent.NETWORK_CANISTER.get()), WATER, 0));
            helper.assertValueEqual(CanisterMoves.fillFromNetwork(player, locked), 0L, "lava into a water slot");
            helper.assertValueEqual(active(locked), new CanisterContents.Slot(WATER, 0), "water slot after");
            helper.assertValueEqual(network.contents().amount(LAVA), 3000L, "network lava");
        }).thenSucceed();
    }

    /**
     * Handlers that take less: a transactional store with room for less, a store without transactions that executes
     * only half of what it is asked, and one that lies about extracts (gives half, reports half). The canister changes
     * by exactly what each handler reports, so the totals never change.
     */
    private static void partialHandler(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos txPos = new BlockPos(2, 1, 2);
        helper.setBlock(txPos, ResourceTestContent.STORE.get());
        ResourceTestContent.StoreEntity tx = GameTestHelpers.getBlockEntity(helper, txPos,
                ResourceTestContent.StoreEntity.class);
        tx.txSide = true;
        tx.tx.key = 7;
        tx.tx.amount = ResourceTestContent.CAPACITY - 3000;
        StoredKey<Integer> txKey = new StoredKey<>(ResourceTestContent.TRANSACTIONAL, 7);
        ItemStack canister = kept(new ItemStack(CanisterContent.NETWORK_CANISTER.get()), txKey, 9000);
        BlockPos txAbs = helper.absolutePos(txPos);
        helper.assertValueEqual(CanisterMoves.emptyIntoBlock(level, txAbs, Direction.UP, canister), 3000L,
                "into a nearly full store");
        helper.assertValueEqual(active(canister).amount(), 6000L, "kept by the canister");
        helper.assertValueEqual(tx.tx.amount, ResourceTestContent.CAPACITY, "store full");

        BlockPos shortPos = new BlockPos(4, 1, 2);
        helper.setBlock(shortPos, ResourceTestContent.STORE.get());
        ResourceTestContent.StoreEntity shortStore = GameTestHelpers.getBlockEntity(helper, shortPos,
                ResourceTestContent.StoreEntity.class);
        shortStore.store.shortInserts = true;
        StoredKey<Integer> simKey = new StoredKey<>(ResourceTestContent.SIMULATING, 3);
        ItemStack sim = kept(new ItemStack(CanisterContent.NETWORK_CANISTER.get()), simKey, 4000);
        BlockPos shortAbs = helper.absolutePos(shortPos);
        helper.assertValueEqual(CanisterMoves.emptyIntoBlock(level, shortAbs, Direction.UP, sim), 2000L,
                "into a store taking half");
        helper.assertValueEqual(shortStore.store.amount, 2000, "store after a short insert");
        helper.assertValueEqual(active(sim).amount(), 2000L, "canister after a short insert");
        helper.assertValueEqual(shortStore.store.executes, 1, "executes");

        shortStore.store.shortInserts = false;
        shortStore.store.lies = true;
        helper.assertValueEqual(CanisterMoves.fillFromBlock(level, shortAbs, Direction.UP, sim), 1000L,
                "from a lying store");
        helper.assertValueEqual(shortStore.store.amount + active(sim).amount(), 4000L, "total after a lying extract");
        helper.succeed();
    }

    /**
     * Contents, active slot and upgrades survive the stack's save and load; a resource of a kind no loaded mod
     * registers loads as unknown, saves back unchanged and never moves.
     */
    private static void savesContents(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ItemStack canister = new ItemStack(CanisterContent.ADVANCED_NETWORK_CANISTER.get());
        CanisterContents contents = new CanisterContents(
                List.of(new CanisterContents.Slot(WATER, 12_345), new CanisterContents.Slot(LAVA, 0)), 1, 1);
        canister.set(CanisterContent.CONTENTS.get(), contents);
        Tag saved = canister.save(level.registryAccess());
        ItemStack loaded = ItemStack.parseOptional(level.registryAccess(), (CompoundTag) saved);
        helper.assertValueEqual(NetworkCanisterItem.contents(loaded), contents, "loaded contents");

        RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, level.registryAccess());
        CompoundTag gone = new CompoundTag();
        gone.put("kind", StringTag.valueOf("maxtech_storage:removed_kind"));
        gone.put("value", StringTag.valueOf("thing"));
        CompoundTag slot = new CompoundTag();
        slot.put("resource", gone);
        slot.putLong("amount", 500);
        CompoundTag tag = new CompoundTag();
        net.minecraft.nbt.ListTag slots = new net.minecraft.nbt.ListTag();
        slots.add(slot);
        tag.put("slots", slots);
        CanisterContents unknown = CanisterContents.CODEC.parse(ops, tag).getOrThrow();
        StoredKey<?> key = unknown.activeSlot().key();
        helper.assertTrue(key != null && key.isUnknown(), "removed kind loads as unknown");
        helper.assertValueEqual(unknown.activeSlot().amount(), 500L, "unknown amount");
        helper.assertValueEqual(CanisterContents.CODEC.encodeStart(ops, unknown).getOrThrow(), tag, "saved back");
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        CanisterContents.STREAM_CODEC.encode(buffer, unknown);
        helper.assertValueEqual(CanisterContents.STREAM_CODEC.decode(buffer), unknown, "synced unknown");

        ServerPlayer player = NetworkGameTests.player(level, "canister_unknown");
        ItemStack held = bound(helper, new ItemStack(CanisterContent.NETWORK_CANISTER.get()));
        held.set(CanisterContent.CONTENTS.get(), unknown);
        helper.assertValueEqual(CanisterMoves.emptyIntoNetwork(player, held), 0L, "unknown moved");
        helper.assertValueEqual(NetworkCanisterItem.contents(held), unknown, "unknown kept");
        helper.succeed();
    }

    /**
     * A bucket placed on a slab waterlogs it instead of filling the space above, and picking the slab's water up takes
     * it back out of the slab.
     */
    private static void waterlogging(GameTestHelper helper) {
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), "canister_waterlog");
        ItemStack canister = kept(new ItemStack(CanisterContent.NETWORK_CANISTER.get()), WATER, BUCKET);
        BlockPos slab = new BlockPos(6, 1, 6);
        helper.setBlock(slab, Blocks.OAK_SLAB);
        helper.assertValueEqual(CanisterMoves.place(player, canister, hit(helper, slab)), BUCKET, "placed");
        helper.assertBlockProperty(slab, BlockStateProperties.WATERLOGGED, true);
        helper.assertBlockPresent(Blocks.AIR, slab.above());
        helper.assertValueEqual(active(canister).amount(), 0L, "slot after waterlogging");
        helper.assertValueEqual(CanisterMoves.pickUp(player, canister, hit(helper, slab)), BUCKET, "picked up");
        helper.assertBlockProperty(slab, BlockStateProperties.WATERLOGGED, false);
        helper.assertValueEqual(active(canister).amount(), BUCKET, "slot after pickup");
        helper.succeed();
    }

    /** A creative player's place and pickup move the fluid as in survival: the canister makes or keeps none. */
    private static void creative(GameTestHelper helper) {
        ServerPlayer player = NetworkGameTests.connectedPlayer(helper.getLevel(), "canister_creative");
        player.setGameMode(GameType.CREATIVE);
        helper.assertTrue(player.isCreative(), "creative player");
        ItemStack canister = kept(new ItemStack(CanisterContent.NETWORK_CANISTER.get()), WATER, BUCKET);
        BlockPos floor = new BlockPos(8, 1, 8);
        helper.setBlock(floor, Blocks.STONE);
        helper.assertValueEqual(CanisterMoves.place(player, canister, hit(helper, floor)), BUCKET, "placed");
        helper.assertBlockPresent(Blocks.WATER, floor.above());
        helper.assertValueEqual(active(canister).amount(), 0L, "slot after a creative place");
        helper.assertValueEqual(CanisterMoves.pickUp(player, canister, hit(helper, floor.above())), BUCKET, "pickup");
        helper.assertBlockPresent(Blocks.AIR, floor.above());
        helper.assertValueEqual(active(canister).amount(), BUCKET, "slot after a creative pickup");
        helper.succeed();
    }

    /**
     * Nothing is placed and the slot keeps its bucket when the world refuses: a player who may not build, and a target
     * with no room (the clicked face of a stone wall).
     */
    private static void placeRefused(GameTestHelper helper) {
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), "canister_refused");
        ItemStack canister = kept(new ItemStack(CanisterContent.NETWORK_CANISTER.get()), WATER, BUCKET);
        BlockPos floor = new BlockPos(8, 1, 8);
        helper.setBlock(floor, Blocks.STONE);
        player.getAbilities().mayBuild = false;
        helper.assertValueEqual(CanisterMoves.place(player, canister, hit(helper, floor)), 0L,
                "placed without mayBuild");
        player.getAbilities().mayBuild = true;
        helper.assertBlockPresent(Blocks.AIR, floor.above());
        helper.setBlock(floor.above(), Blocks.STONE);
        helper.assertValueEqual(CanisterMoves.place(player, canister, hit(helper, floor)), 0L, "placed into stone");
        helper.assertBlockPresent(Blocks.STONE, floor.above());
        helper.assertValueEqual(active(canister), new CanisterContents.Slot(WATER, BUCKET), "slot after refusals");
        helper.succeed();
    }

    private static CanisterContents.Slot active(ItemStack canister) {
        return NetworkCanisterItem.contents(canister).activeSlot();
    }

    /** {@code canister} with its active slot holding {@code amount} of {@code key}. */
    private static ItemStack kept(ItemStack canister, StoredKey<?> key, long amount) {
        canister.set(CanisterContent.CONTENTS.get(),
                NetworkCanisterItem.contents(canister).with(0, new CanisterContents.Slot(key, amount)));
        return canister;
    }

    /** A hit on the top face of the block at the relative {@code pos}. */
    private static BlockHitResult hit(GameTestHelper helper, BlockPos pos) {
        BlockPos abs = helper.absolutePos(pos);
        return new BlockHitResult(Vec3.atCenterOf(abs).add(0, 0.5, 0), Direction.UP, abs, false);
    }

    private static void put(NetworkState network, StoredKey<?> key, long amount) {
        try (Transaction transaction = Transaction.openRoot()) {
            long moved = network.insert(key, amount, transaction);
            if (moved != amount) {
                throw new IllegalStateException("Stored " + moved + " of " + amount);
            }
            transaction.commit();
        }
    }

    private static void take(NetworkState network, StoredKey<?> key, long amount) {
        try (Transaction transaction = Transaction.openRoot()) {
            network.extract(key, amount, transaction);
            transaction.commit();
        }
    }

    private static TestStorage.TestDevice network(GameTestHelper helper) {
        helper.setBlock(CORE, ControllerContent.CONTROLLER.get());
        helper.setBlock(CORE.east(), ExpansionContent.WIRELESS_ACCESS_MOUNT.get());
        ConduitBlock.placeConduit(helper.getLevel(), helper.absolutePos(CORE.south()),
                CableContent.STORAGE_CABLE_TIER_1.type().get(), null);
        return NetworkGameTests.device(helper, CORE.south(2));
    }

    private static void ready(GameTestHelper helper, TestStorage.TestDevice drive) {
        helper.assertTrue(drive.network() == NetworkGameTests.state(helper, CORE), "drive joined");
        NetworkGameTests.power(helper, CORE, 1_000_000);
    }

    private static ItemStack bound(GameTestHelper helper, ItemStack tool) {
        tool.set(ModDataComponents.WIRELESS_LINK.get(),
                GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(CORE)));
        return tool;
    }

    /** A player at the core whose team completed Wireless. */
    private static ServerPlayer researched(GameTestHelper helper, String name) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = NetworkGameTests.player(level, name);
        ResearchState team = StorageResearch.team(player);
        Research.addPoints(team, 2000);
        for (String node : List.of("port_tier_2", "antennas", "wireless")) {
            helper.assertValueEqual(Research.spendPoints(team, MaxtechStorage.id(node)), Research.Result.DONE, node);
        }
        player.setPos(Vec3.atCenterOf(helper.absolutePos(CORE)));
        return player;
    }
}
