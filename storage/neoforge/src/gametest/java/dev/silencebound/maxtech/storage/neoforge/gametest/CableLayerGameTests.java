package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.conduit.ConduitBlock;
import dev.silencebound.maxtech.lib.conduit.ConduitBlockEntity;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.access.ItemAccess;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.Capabilities;
import dev.silencebound.maxtech.lib.shim.transfer.energy.EnergyHandler;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.cable.CableLook;
import dev.silencebound.maxtech.storage.cable.StorageCableConduitType;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.controller.module.ModuleKind;
import dev.silencebound.maxtech.storage.network.NetworkService;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.lib.tool.layer.ConduitLayerContent;
import dev.silencebound.maxtech.lib.tool.layer.ConduitLayerItem;
import dev.silencebound.maxtech.lib.tool.layer.LayerRuns;
import dev.silencebound.maxtech.lib.tool.layer.LayerSettings;
import dev.silencebound.maxtech.storage.research.StorageResearch;
import dev.silencebound.maxtech.storage.tool.layer.EnergyLayerCost;
import dev.silencebound.maxtech.storage.tool.layer.LayerContent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Items;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.jspecify.annotations.Nullable;

/**
 * Lib's cable layer with Storage's hooks: it draws cables from the bound network and puts dug blocks into it, pays MU
 * per cable and per dug block from a battery charged through the item energy capability, refuses strangers, players out
 * of range and runs the charge does not cover without taking anything, and an old Storage cable layer loads as Lib's.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class CableLayerGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final List<String> NAMES = new ArrayList<>();
    private static final BlockPos CORE = new BlockPos(5, 1, 2);
    /** The runs go from here along X, then Z. */
    private static final BlockPos FROM = new BlockPos(10, 1, 8);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register("cable_layer_lays_run", CableLayerGameTests::laysRun);
        register("cable_layer_digs_into_network", CableLayerGameTests::digsIntoNetwork);
        register("cable_layer_refusals", CableLayerGameTests::refusals);
        register("cable_layer_old_id_loads", CableLayerGameTests::oldIdLoads);
    }

    private CableLayerGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("cable_layer"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, STRUCTURE, 200);
        }
    }

    /**
     * Lib's layer, bound to the network and charged through the item energy capability, picked to red tier-2 glass by
     * sneak-using a cable, lays the straight run from (10,1,8) to (14,1,10): X first, then Z, every one a red tier-2
     * glass cable joined to the next. Seven cables leave the network and seven times the per-cable MU leaves the
     * charge.
     */
    private static void laysRun(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ServerPlayer player = researched(helper, "layer_owner");
        StorageCableConduitType glass = CableContent.cable(CableLook.GLASS, 2).type().get();
        Item glassItem = glass.item().asItem();
        helper.startSequence().thenWaitUntil(() -> ready(helper, drive)).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, CORE);
            store(network, glassItem, 10);
            player.getInventory().setItem(0, bound(helper, new ItemStack(ConduitLayerContent.CONDUIT_LAYER.get())));
            player.getInventory().selected = 0;
            EnergyHandler battery = ItemAccess.forPlayerSlot(player, 0).getCapability(Capabilities.Energy.ITEM);
            if (battery == null) {
                throw new GameTestAssertException("no item energy capability on the layer");
            }
            int charged;
            try (Transaction transaction = Transaction.openRoot()) {
                charged = battery.insert(EnergyLayerCost.maxInput(), transaction);
                transaction.commit();
            }
            ItemStack layer = player.getInventory().getItem(0);
            helper.assertValueEqual(EnergyLayerCost.energy(layer), charged, "charged");
            helper.assertTrue(charged >= 7 * EnergyLayerCost.energyPerCable(), "charge pays for the run");

            ConduitLayerItem.pick(layer, glass, DyeColor.RED);
            layer.set(ConduitLayerContent.SETTINGS.get(),
                    LayerSettings.DEFAULT.withPath(LayerSettings.PathMode.STRAIGHT));
            LayerRuns.Result result = ConduitLayerItem.confirm(player, layer, InteractionHand.MAIN_HAND,
                    helper.absolutePos(FROM), helper.absolutePos(new BlockPos(14, 1, 10)));
            helper.assertValueEqual(result.outcome(), LayerRuns.Outcome.DONE, "outcome");
            helper.assertValueEqual(result.count(), 7, "laid");
            for (int x = 10; x <= 14; x++) {
                assertCable(helper, new BlockPos(x, 1, 8), glass, DyeColor.RED);
            }
            assertCable(helper, new BlockPos(14, 1, 9), glass, DyeColor.RED);
            assertCable(helper, new BlockPos(14, 1, 10), glass, DyeColor.RED);
            helper.assertBlockPresent(Blocks.AIR, new BlockPos(10, 1, 9));
            ConduitBlockEntity corner = GameTestHelpers.getBlockEntity(helper, new BlockPos(14, 1, 8),
                    ConduitBlockEntity.class);
            helper.assertTrue(Integer.bitCount(corner.conduit().connections()) == 2, "corner joins both legs");
            helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(glassItem))), 3L,
                    "cables left");
            helper.assertValueEqual(EnergyLayerCost.energy(layer), charged - 7 * EnergyLayerCost.energyPerCable(),
                    "charge spent");
        }).thenSucceed();
    }

    /**
     * A deep run one block under a stone floor: the four dug stone drop as mined, so four cobblestone go into the
     * network, the MU paid is per cable plus per dug block, and undo takes the cables back in and puts no stone back.
     */
    private static void digsIntoNetwork(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ServerPlayer player = researched(helper, "layer_digger");
        StorageCableConduitType plain = CableContent.STORAGE_CABLE_TIER_1.type().get();
        Item plainItem = plain.item().asItem();
        for (int x = 9; x <= 15; x++) {
            helper.setBlock(new BlockPos(x, 0, 8), Blocks.STONE);
        }
        helper.startSequence().thenWaitUntil(() -> ready(helper, drive)).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, CORE);
            store(network, plainItem, 10);
            int cost = 1000;
            ItemStack layer = charged(helper, cost * 100);
            ConduitLayerItem.pick(layer, plain, null);
            layer.set(ConduitLayerContent.SETTINGS.get(),
                    LayerSettings.DEFAULT.withRoute(LayerSettings.Route.DEEP).withDepth(LayerSettings.Depth.ONE));
            LayerRuns.Result result = ConduitLayerItem.confirm(player, layer, InteractionHand.MAIN_HAND,
                    helper.absolutePos(new BlockPos(10, 1, 8)), helper.absolutePos(new BlockPos(13, 1, 8)));
            helper.assertValueEqual(result.outcome(), LayerRuns.Outcome.DONE, "outcome");
            helper.assertValueEqual(result.count(), 6, "cells");
            for (int x = 10; x <= 13; x++) {
                assertCable(helper, new BlockPos(x, 0, 8), plain, null);
            }
            ItemKey cobble = ItemKey.of(Items.COBBLESTONE);
            helper.assertValueEqual(network.contents().amount(StorageKeys.of(cobble)), 4L, "dug stone stored");
            helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(plainItem))), 4L,
                    "cables taken");
            long paid = 6L * EnergyLayerCost.energyPerCable() + 4L * EnergyLayerCost.energyPerDug();
            helper.assertTrue(EnergyLayerCost.energyPerDug() > 0, "digging costs MU");
            helper.assertValueEqual((long) EnergyLayerCost.energy(layer), cost * 100L - paid, "MU paid");

            LayerRuns.Result undone = LayerRuns.undo(player, layer);
            helper.assertValueEqual(undone.count(), 6, "cells taken back");
            for (int x = 10; x <= 13; x++) {
                helper.assertBlockPresent(Blocks.AIR, new BlockPos(x, 0, 8));
            }
            helper.assertValueEqual(network.contents().amount(StorageKeys.of(cobble)), 4L, "cobblestone kept");
            helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(plainItem))), 10L,
                    "cables back in");
        }).thenSucceed();
    }

    /**
     * A stranger without access on an owned network, the owner out of wireless range and a charge short of the run's
     * price lay nothing and take nothing; an unbound layer draws from the inventory instead, which has no cable.
     */
    private static void refusals(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ServerPlayer owner = researched(helper, "layer_refusal_owner");
        ServerPlayer stranger = researched(helper, "layer_stranger");
        NetworkGameTests.controllerEntity(helper, CORE).setOwner(OwnerRecord.of(owner));
        StorageCableConduitType plain = CableContent.STORAGE_CABLE_TIER_1.type().get();
        Item plainItem = plain.item().asItem();
        helper.startSequence().thenWaitUntil(() -> ready(helper, drive)).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, CORE);
            store(network, plainItem, 10);
            ItemStack layer = charged(helper, 1_000_000);
            ConduitLayerItem.pick(layer, plain, null);
            BlockPos from = helper.absolutePos(FROM);
            BlockPos to = helper.absolutePos(FROM.east(4));
            ItemStack unbound = new ItemStack(ConduitLayerContent.CONDUIT_LAYER.get());
            unbound.set(LayerContent.ENERGY.get(), 1_000_000);
            ConduitLayerItem.pick(unbound, plain, null);
            helper.assertValueEqual(
                    ConduitLayerItem.confirm(owner, unbound, InteractionHand.MAIN_HAND, from, to).outcome(),
                    LayerRuns.Outcome.SHORT, "unbound, empty inventory");
            helper.assertValueEqual(
                    ConduitLayerItem.confirm(stranger, layer, InteractionHand.MAIN_HAND, from, to).outcome(),
                    LayerRuns.Outcome.NO_SOURCE, "stranger");
            ItemStack weak = charged(helper, 4 * EnergyLayerCost.energyPerCable());
            ConduitLayerItem.pick(weak, plain, null);
            helper.assertValueEqual(
                    ConduitLayerItem.confirm(owner, weak, InteractionHand.MAIN_HAND, from, to).outcome(),
                    LayerRuns.Outcome.COST, "charge short of five cables");
            owner.setPos(Vec3.atCenterOf(helper.absolutePos(CORE)).add(80, 0, 0));
            helper.assertValueEqual(
                    ConduitLayerItem.confirm(owner, layer, InteractionHand.MAIN_HAND, from, to).outcome(),
                    LayerRuns.Outcome.NO_SOURCE, "out of range");
            helper.assertBlockPresent(Blocks.AIR, FROM);
            helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(plainItem))), 10L,
                    "nothing taken");
        }).thenSucceed();
    }

    /**
     * A cable layer saved before it moved to Lib ({@code maxtech_storage:cable_layer} with Storage's components) loads
     * as Lib's layer with its picked cable, colour, start and charge.
     */
    private static void oldIdLoads(GameTestHelper helper) {
        String cable = BuiltInRegistries.ITEM.getKey(CableContent.STORAGE_CABLE_TIER_1.item().get()).toString();
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "maxtech_storage:cable_layer");
        tag.putInt("count", 1);
        CompoundTag components = new CompoundTag();
        components.putString("maxtech_storage:layer_cable", cable);
        components.putString("maxtech_storage:layer_colour", "red");
        components.putInt("maxtech_storage:layer_energy", 1234);
        tag.put("components", components);
        ItemStack loaded = ItemStack.parse(helper.getLevel().registryAccess(), tag)
                .orElseThrow(() -> new GameTestAssertException("old layer did not load"));
        helper.assertTrue(loaded.is(ConduitLayerContent.CONDUIT_LAYER.get()), "loads as Lib's layer: " + loaded);
        helper.assertValueEqual(loaded.get(ConduitLayerContent.CONDUIT.get()),
                CableContent.STORAGE_CABLE_TIER_1.item().get(), "picked cable");
        helper.assertValueEqual(loaded.get(ConduitLayerContent.COLOUR.get()), DyeColor.RED, "colour");
        helper.assertValueEqual(EnergyLayerCost.energy(loaded), 1234, "charge");
        helper.succeed();
    }

    private static void assertCable(GameTestHelper helper, BlockPos pos, StorageCableConduitType type,
            @Nullable DyeColor colour) {
        ConduitBlockEntity conduit = GameTestHelpers.getBlockEntity(helper, pos, ConduitBlockEntity.class);
        helper.assertValueEqual(conduit.type(), type, "cable at " + pos);
        helper.assertTrue(conduit.conduit().colour() == colour, "colour at " + pos);
    }

    private static void store(NetworkState network, Item item, int count) {
        try (Transaction transaction = Transaction.openRoot()) {
            network.insert(StorageKeys.of(ItemKey.of(item)), count, transaction);
            transaction.commit();
        }
    }

    private static ItemStack charged(GameTestHelper helper, int fe) {
        ItemStack layer = bound(helper, new ItemStack(ConduitLayerContent.CONDUIT_LAYER.get()));
        layer.set(LayerContent.ENERGY.get(), fe);
        return layer;
    }

    /** A core with a wireless access mount and a cabled test drive; returns the drive. */
    private static TestStorage.TestDevice network(GameTestHelper helper) {
        helper.setBlock(CORE, ControllerContent.CONTROLLER.get());
        helper.setBlock(CORE.east(), ExpansionContent.WIRELESS_ACCESS_MOUNT.get());
        ConduitBlock.placeConduit(helper.getLevel(), helper.absolutePos(CORE.south()),
                CableContent.STORAGE_CABLE_TIER_1.type().get(), null);
        return NetworkGameTests.device(helper, CORE.south(2));
    }

    // Networks are compared by identity.
    @SuppressWarnings("ReferenceEquality")
    private static void ready(GameTestHelper helper, TestStorage.TestDevice drive) {
        ControllerBlockEntity core = NetworkGameTests.controllerEntity(helper, CORE);
        helper.assertValueEqual(core.services(NetworkService.WIRELESS_ACCESS), 1, "mount active");
        helper.assertTrue(drive.network() == NetworkGameTests.state(helper, CORE), "drive joined");
        NetworkGameTests.power(helper, CORE, 100_000);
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
