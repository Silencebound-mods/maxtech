package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.serialization.DynamicOps;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.conduit.ConduitBlock;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.network.NetworkService;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.research.StorageResearch;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkContent;
import dev.silencebound.maxtech.storage.tool.wheel.RequestWheel;
import dev.silencebound.maxtech.storage.tool.wheel.WheelData;
import dev.silencebound.maxtech.storage.tool.wheel.WheelPins;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The request wheel: pins are kept per player and network and survive a save (a pin of a removed item costs only
 * itself), a pull moves only what the network holds and the inventory has room for, and a player without full access to
 * the network, or out of its reach, pulls nothing.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
// Networks are compared by identity.
@SuppressWarnings("ReferenceEquality")
public final class RequestWheelGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final List<String> NAMES = new ArrayList<>();
    private static final BlockPos CORE = new BlockPos(5, 1, 2);
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register("wheel_pins_save_and_load", RequestWheelGameTests::pinsSaveAndLoad);
        register("wheel_pull_moves_only_what_network_has", RequestWheelGameTests::pullMovesWhatThereIs);
        register("wheel_pull_modes_and_room", RequestWheelGameTests::pullModesAndRoom);
        register("wheel_pull_refused_without_access", RequestWheelGameTests::pullRefusedWithoutAccess);
        register("wheel_pin_next_free_slot", RequestWheelGameTests::pinNextFreeSlot);
    }

    private RequestWheelGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("request_wheel"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, STRUCTURE, 200);
        }
    }

    /**
     * Pins are per player and per network, refuse a slot off the wheel and an unbound uplink, and come back from a
     * save; a saved pin of an item that no longer exists is dropped and the other pins stay.
     */
    private static void pinsSaveAndLoad(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer first = NetworkGameTests.player(level, "wheel_first");
        ServerPlayer second = NetworkGameTests.player(level, "wheel_second");
        GlobalPos home = GlobalPos.of(level.dimension(), helper.absolutePos(CORE));
        GlobalPos other = GlobalPos.of(level.dimension(), helper.absolutePos(CORE.east(3)));
        first.getInventory().setItem(0, new ItemStack(UplinkContent.POCKET_UPLINK.get()));
        helper.assertFalse(RequestWheel.pin(first, 0, ItemKey.of(Items.COBBLESTONE)), "pinned with an unbound uplink");
        link(first.getInventory().getItem(0), home);
        second.getInventory().setItem(0, link(new ItemStack(UplinkContent.POCKET_UPLINK.get()), home));

        helper.assertTrue(RequestWheel.pin(first, 0, ItemKey.of(Items.COBBLESTONE)), "pin 0");
        helper.assertTrue(RequestWheel.pin(first, 7, ItemKey.of(Items.DIAMOND)), "pin 7");
        helper.assertFalse(RequestWheel.pin(first, WheelPins.SLOTS, ItemKey.of(Items.DIRT)), "pin past the wheel");
        helper.assertFalse(RequestWheel.pin(first, -1, ItemKey.of(Items.DIRT)), "pin before the wheel");
        helper.assertTrue(RequestWheel.pin(second, 0, ItemKey.of(Items.GOLD_INGOT)), "second player's pin");

        DynamicOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, level.registryAccess());
        WheelData data = WheelData.get(level.getServer());
        helper.assertValueEqual(data.pins(first.getUUID(), home).get(0), ItemKey.of(Items.COBBLESTONE), "first's pin");
        helper.assertValueEqual(data.pins(second.getUUID(), home).get(0), ItemKey.of(Items.GOLD_INGOT),
                "second's own pin");
        helper.assertTrue(data.pins(first.getUUID(), other).isEmpty(), "pins of another network");

        Tag saved = WheelData.CODEC.encodeStart(ops, data).getOrThrow();
        WheelData loaded = WheelData.CODEC.parse(ops, saved).getOrThrow();
        UUID id = first.getUUID();
        helper.assertValueEqual(loaded.pins(id, home).get(0), ItemKey.of(Items.COBBLESTONE), "loaded slot 0");
        helper.assertValueEqual(loaded.pins(id, home).get(7), ItemKey.of(Items.DIAMOND), "loaded slot 7");
        helper.assertTrue(loaded.pins(id, home).get(3) == null, "loaded empty slot");
        helper.assertValueEqual(loaded.pins(second.getUUID(), home).get(0), ItemKey.of(Items.GOLD_INGOT),
                "loaded second player's pin");
        helper.assertTrue(loaded.pins(id, other).isEmpty(), "loaded other network");

        helper.assertTrue(RequestWheel.pin(first, 0, null), "clear");
        helper.assertTrue(WheelData.get(level.getServer()).pins(id, home).get(0) == null, "cleared slot");

        // A pin of a removed item: the entry's id names nothing, so only that pin is lost.
        ListTag wheels = (ListTag) saved;
        CompoundTag firstWheel = wheels.getCompound(0);
        ListTag pins = firstWheel.getList("pins", Tag.TAG_COMPOUND);
        CompoundTag gone = new CompoundTag();
        gone.putInt("slot", 4);
        CompoundTag goneKey = new CompoundTag();
        goneKey.putString("id", "removed_mod:gone");
        gone.put("key", goneKey);
        pins.add(gone);
        WheelData damaged = WheelData.CODEC.parse(ops, wheels).getOrThrow();
        boolean kept = false;
        for (UUID player : List.of(first.getUUID(), second.getUUID())) {
            WheelPins read = damaged.pins(player, home);
            helper.assertTrue(read.get(4) == null, "removed item's slot");
            kept |= read.get(0) != null;
        }
        helper.assertTrue(kept, "other pins survive");
        helper.succeed();
    }

    /** A pull takes what the network has when that is less than a stack, and nothing else leaves it. */
    private static void pullMovesWhatThereIs(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ServerPlayer player = researched(helper, "wheel_puller");
        NetworkGameTests.controllerEntity(helper, CORE).setOwner(OwnerRecord.of(player));
        helper.startSequence().thenWaitUntil(() -> ready(helper, drive)).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, CORE);
            helper.assertValueEqual(NetworkGameTests.insert(network, COBBLE, 5), 5L, "seeded");
            carryBound(helper, player);
            helper.assertTrue(RequestWheel.pin(player, 2, ItemKey.of(Items.COBBLESTONE)), "pin");
            helper.assertTrue(RequestWheel.pin(player, 3, ItemKey.of(Items.DIAMOND)), "pin of an item not stored");

            RequestWheel.Result result = RequestWheel.pull(player, 2, RequestWheel.Mode.STACK);
            helper.assertValueEqual(result.outcome(), RequestWheel.Outcome.PULLED, "outcome");
            helper.assertValueEqual(result.moved(), 5L, "moved");
            helper.assertValueEqual(count(player, Items.COBBLESTONE), 5, "in the inventory");
            helper.assertValueEqual(network.contents().amount(COBBLE), 0L, "left in the network");

            helper.assertValueEqual(RequestWheel.pull(player, 2, RequestWheel.Mode.STACK).outcome(),
                    RequestWheel.Outcome.EMPTY, "pull from an empty network");
            helper.assertValueEqual(RequestWheel.pull(player, 3, RequestWheel.Mode.STACK).outcome(),
                    RequestWheel.Outcome.EMPTY, "pull of an item the network never had");
            helper.assertValueEqual(RequestWheel.pull(player, 5, RequestWheel.Mode.STACK).outcome(),
                    RequestWheel.Outcome.NOT_PINNED, "pull of an empty slot");
            helper.assertValueEqual(RequestWheel.pull(player, 99, RequestWheel.Mode.STACK).outcome(),
                    RequestWheel.Outcome.NOT_PINNED, "pull of a slot off the wheel");
            helper.assertValueEqual(count(player, Items.COBBLESTONE), 5, "inventory after the refusals");
        }).thenSucceed();
    }

    /**
     * Stack, one and fill: a stack is 64, one is 1, fill takes as much as the inventory can hold and no more (here room
     * for 100 more after 28 slots hold stone and 1 slot holds 36 cobblestone), and a full inventory pulls nothing and
     * leaves the network alone.
     */
    private static void pullModesAndRoom(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ServerPlayer player = researched(helper, "wheel_modes");
        NetworkGameTests.controllerEntity(helper, CORE).setOwner(OwnerRecord.of(player));
        helper.startSequence().thenWaitUntil(() -> ready(helper, drive)).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, CORE);
            helper.assertValueEqual(NetworkGameTests.insert(network, COBBLE, 1000), 1000L, "seeded");
            carryBound(helper, player);
            RequestWheel.pin(player, 0, ItemKey.of(Items.COBBLESTONE));

            helper.assertValueEqual(RequestWheel.pull(player, 0, RequestWheel.Mode.ONE).moved(), 1L, "one");
            helper.assertValueEqual(RequestWheel.pull(player, 0, RequestWheel.Mode.STACK).moved(), 64L, "stack");
            helper.assertValueEqual(network.contents().amount(COBBLE), 935L, "network after one and a stack");

            Inventory inventory = player.getInventory();
            // Leave room for exactly 100 more: the 65 held cobblestone share two slots, 7 slots are free.
            for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
                if (inventory.getItem(slot).isEmpty() && slot != 0) {
                    inventory.setItem(slot, new ItemStack(Items.STONE, 64));
                }
            }
            long room = RequestWheel.room(inventory, new ItemStack(Items.COBBLESTONE));
            RequestWheel.Result filled = RequestWheel.pull(player, 0, RequestWheel.Mode.FILL);
            helper.assertValueEqual(filled.moved(), room, "fill moved the room");
            helper.assertValueEqual(network.contents().amount(COBBLE), 935L - room, "network after fill");
            helper.assertValueEqual(RequestWheel.room(inventory, new ItemStack(Items.COBBLESTONE)), 0L, "room left");

            helper.assertValueEqual(RequestWheel.pull(player, 0, RequestWheel.Mode.ONE).outcome(),
                    RequestWheel.Outcome.NO_ROOM, "full inventory");
            helper.assertValueEqual(network.contents().amount(COBBLE), 935L - room, "network after the refusal");
        }).thenSucceed();
    }

    /**
     * A stranger without access to an owned network, and the owner out of wireless range, pull nothing, and the network
     * keeps its items; the owner in range pulls.
     */
    private static void pullRefusedWithoutAccess(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ServerPlayer owner = researched(helper, "wheel_owner");
        ServerPlayer stranger = researched(helper, "wheel_stranger");
        NetworkGameTests.controllerEntity(helper, CORE).setOwner(OwnerRecord.of(owner));
        helper.startSequence().thenWaitUntil(() -> ready(helper, drive)).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, CORE);
            helper.assertValueEqual(NetworkGameTests.insert(network, COBBLE, 50), 50L, "seeded");
            carryBound(helper, stranger);
            carryBound(helper, owner);
            RequestWheel.pin(stranger, 0, ItemKey.of(Items.COBBLESTONE));
            RequestWheel.pin(owner, 0, ItemKey.of(Items.COBBLESTONE));

            helper.assertValueEqual(RequestWheel.pull(stranger, 0, RequestWheel.Mode.STACK),
                    new RequestWheel.Result(RequestWheel.Outcome.NO_ACCESS, 0), "stranger");
            helper.assertTrue(stranger.getInventory().getItem(1).isEmpty(), "stranger's inventory");
            helper.assertValueEqual(network.contents().amount(COBBLE), 50L, "network after the stranger");

            owner.setPos(Vec3.atCenterOf(helper.absolutePos(CORE)).add(80, 0, 0));
            helper.assertValueEqual(RequestWheel.pull(owner, 0, RequestWheel.Mode.STACK).outcome(),
                    RequestWheel.Outcome.NO_ACCESS, "owner out of range");
            helper.assertValueEqual(network.contents().amount(COBBLE), 50L, "network after the far owner");

            owner.setPos(Vec3.atCenterOf(helper.absolutePos(CORE)));
            helper.assertValueEqual(RequestWheel.pull(owner, 0, RequestWheel.Mode.STACK).moved(), 50L,
                    "owner in range");
            helper.assertValueEqual(network.contents().amount(COBBLE), 0L, "network after the owner");

            // Without an uplink there is no wheel at all.
            owner.getInventory().setItem(0, ItemStack.EMPTY);
            helper.assertValueEqual(RequestWheel.pull(owner, 0, RequestWheel.Mode.STACK).outcome(),
                    RequestWheel.Outcome.NO_UPLINK, "no uplink");
        }).thenSucceed();
    }

    private static int count(ServerPlayer player, net.minecraft.world.item.Item item) {
        return player.getInventory().countItem(item);
    }

    /**
     * The terminal's "Add to request wheel": an item goes into the first free slot (slot 0 is taken, so 1, then the gap
     * at 2), an item already pinned is not pinned twice, a full wheel takes nothing, and an unbound uplink is refused.
     */
    private static void pinNextFreeSlot(GameTestHelper helper) {
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), "wheel_adder");
        player.getInventory().setItem(0, new ItemStack(UplinkContent.POCKET_UPLINK.get()));
        helper.assertValueEqual(RequestWheel.pinNext(player, ItemKey.of(Items.DIRT)).outcome(),
                RequestWheel.AddOutcome.NO_NETWORK, "unbound uplink");
        carryBound(helper, player);
        RequestWheel.pin(player, 0, ItemKey.of(Items.COBBLESTONE));
        RequestWheel.pin(player, 3, ItemKey.of(Items.STONE));
        helper.assertValueEqual(RequestWheel.pinNext(player, ItemKey.of(Items.DIRT)),
                new RequestWheel.Added(RequestWheel.AddOutcome.ADDED, 1), "first free slot");
        helper.assertValueEqual(RequestWheel.pinNext(player, ItemKey.of(Items.STONE)),
                new RequestWheel.Added(RequestWheel.AddOutcome.ALREADY, 3), "pinned already");
        helper.assertValueEqual(RequestWheel.pinNext(player, ItemKey.of(Items.DIAMOND)),
                new RequestWheel.Added(RequestWheel.AddOutcome.ADDED, 2), "next gap");
        WheelPins pins = Objects.requireNonNull(RequestWheel.pins(player), "pins");
        helper.assertValueEqual(pins.get(1), ItemKey.of(Items.DIRT), "saved pin");
        for (int slot = 4; slot < WheelPins.SLOTS; slot++) {
            RequestWheel.pin(player, slot, ItemKey.of(Items.GOLD_INGOT));
        }
        helper.assertValueEqual(RequestWheel.pinNext(player, ItemKey.of(Items.EMERALD)).outcome(),
                RequestWheel.AddOutcome.FULL, "full wheel");
        helper.succeed();
    }

    /** A bound uplink in the player's slot 0. */
    private static void carryBound(GameTestHelper helper, ServerPlayer player) {
        player.getInventory().setItem(0, link(new ItemStack(UplinkContent.POCKET_UPLINK.get()),
                GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(CORE))));
    }

    private static ItemStack link(ItemStack tool, GlobalPos link) {
        tool.set(ModDataComponents.WIRELESS_LINK.get(), link);
        return tool;
    }

    /** A core with a wireless access mount and a cabled test drive; returns the drive. */
    private static TestStorage.TestDevice network(GameTestHelper helper) {
        helper.setBlock(CORE, ControllerContent.CONTROLLER.get());
        helper.setBlock(CORE.east(), ExpansionContent.WIRELESS_ACCESS_MOUNT.get());
        ConduitBlock.placeConduit(helper.getLevel(), helper.absolutePos(CORE.south()),
                CableContent.STORAGE_CABLE_TIER_1.type().get(), null);
        return NetworkGameTests.device(helper, CORE.south(2));
    }

    private static void ready(GameTestHelper helper, TestStorage.TestDevice drive) {
        ControllerBlockEntity core = NetworkGameTests.controllerEntity(helper, CORE);
        helper.assertValueEqual(core.services(NetworkService.WIRELESS_ACCESS), 1, "mount active");
        helper.assertTrue(drive.network() == NetworkGameTests.state(helper, CORE), "drive joined");
        NetworkGameTests.power(helper, CORE, 100_000);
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
