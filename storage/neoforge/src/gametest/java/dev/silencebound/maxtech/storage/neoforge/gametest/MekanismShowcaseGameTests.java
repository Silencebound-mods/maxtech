package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.ResourceBridges;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.TypeHandler;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.crafting.provider.ProviderContent;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternTerminalContent;
import dev.silencebound.maxtech.storage.dev.Showcase;
import dev.silencebound.maxtech.storage.dev.ShowcaseBoards;
import dev.silencebound.maxtech.storage.dev.ShowcaseMods;
import dev.silencebound.maxtech.storage.dev.ShowcaseStation;
import dev.silencebound.maxtech.storage.drive.DriveBlockEntity;
import dev.silencebound.maxtech.storage.logic.controller.LogicContent;
import dev.silencebound.maxtech.storage.network.ResourcePicks;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The showcase's Mekanism group ({@code /maxtech_storage showcase mekanism}), only with Mekanism loaded
 * ({@code -PwithMekanism=true}): every station builds without a warning, each network is online with its step wall and
 * labels, the Mekanism blocks stand where the stations put them, and each station does what it shows on its own: the
 * separator's gases arrive, the bus lists the tank, the infuser job delivers, the lamp lights over hydrogen, the waste
 * stays in its tank while hydrogen goes in, the ore chain ends in iron dust, the reactor tank is kept at its fuel, and
 * one universal cell holds all three kinds. Mekanism's things are named by registry id only.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class MekanismShowcaseGameTests {
    private static final String NAME = "mekanism_showcase_group";

    static {
        StorageTestEnvironment.init();
        if (ModList.get().isLoaded(ShowcaseMods.MEKANISM)) {
            StorageTests.function(NAME, StorageTestEnvironment.clearing(MekanismShowcaseGameTests::group));
        }
    }

    private MekanismShowcaseGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        if (ModList.get().isLoaded(ShowcaseMods.MEKANISM)) {
            StorageTests.test(event,
                    event.registerEnvironment(MaxtechStorage.id("showcase_mekanism"), StorageTestEnvironment.plain()),
                    NAME, MaxtechStorage.id("empty_100x2x101"), 2_400);
        }
    }

    private static void group(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = NetworkGameTests.player(level, "showcase_mekanism");
        List<ShowcaseStation> stations = ShowcaseStation.group(ShowcaseMods.MEKANISM);
        helper.assertValueEqual(stations.size(), 10, "stations in the group");
        helper.assertFalse(ShowcaseStation.main().contains(ShowcaseStation.MEKANISM_CELLS),
                "the full showcase leaves the group out");
        Showcase.Build build = Showcase.build(level, helper.absolutePos(new BlockPos(1, 1, 1)), stations, player);
        helper.assertTrue(build.warnings().isEmpty(), "builder warnings: " + build.warnings());
        Map<ShowcaseStation, BlockPos> pads = build.pads();
        Map<ShowcaseStation, BlockPos> hubs = build.hubs();
        for (ShowcaseStation station : stations) {
            blocks(helper, station, pad(pads, station));
        }
        helper.startSequence().thenWaitUntil(() -> {
            for (ShowcaseStation station : stations) {
                ShowcaseGameTests.check(helper, station, pad(pads, station), pad(hubs, station));
            }
            helper.assertFalse(Showcase.stocking(), "stock still waiting for a network");
        }).thenWaitUntil(() -> {
            for (ShowcaseStation station : stations) {
                works(helper, station, pad(pads, station), network(helper, pad(hubs, station)));
            }
        }).thenExecute(() -> Showcase.clear(level, build.bounds())).thenSucceed();
    }

    private static BlockPos pad(Map<ShowcaseStation, BlockPos> positions, ShowcaseStation station) {
        return Objects.requireNonNull(positions.get(station), station.id());
    }

    private static NetworkState network(GameTestHelper helper, BlockPos hub) {
        return ShowcaseGameTests.network(helper, hub);
    }

    /** The key blocks of {@code station}, at the builder's pad positions. */
    private static void blocks(GameTestHelper helper, ShowcaseStation station, BlockPos pad) {
        switch (station) {
            case MEKANISM_CELLS -> {
                helper.assertValueEqual(drive(helper, pad.offset(3, 0, 6)).cellCount(), 4, "chemical cells");
                helper.assertValueEqual(drive(helper, pad.offset(6, 0, 6)).cellCount(), 3, "one cell of each kind");
            }
            case MEKANISM_SEPARATOR -> {
                mek(helper, station, pad.offset(7, 0, 5), "electrolytic_separator");
                mek(helper, station, pad.offset(7, 1, 5), "creative_energy_cube");
            }
            case MEKANISM_BUS -> mek(helper, station, pad.offset(6, 0, 5), "basic_chemical_tank");
            case MEKANISM_TERMINAL -> {
                ShowcaseGameTests.expect(helper, pad.offset(9, 0, 6), PatternTerminalContent.TERMINAL.get(), station);
                Container chest = (Container) Objects
                        .requireNonNull(helper.getLevel().getBlockEntity(pad.offset(12, 0, 6)));
                helper.assertTrue(
                        ResourcePicks.contained(chest.getItem(0), false)
                                .equals(java.util.Optional.of(chemical(helper, "brine"))),
                        "the chest's first tank holds brine");
            }
            case MEKANISM_CRAFTING -> {
                mek(helper, station, pad.offset(10, 0, 5), "chemical_infuser");
                ShowcaseGameTests.expect(helper, pad.offset(10, 0, 6), ProviderContent.PROVIDER.get(), station);
            }
            case MEKANISM_DISPLAY -> {
                ShowcaseGameTests.expect(helper, pad.offset(9, 0, 6), LogicContent.CONTROLLER.get(), station);
                ShowcaseGameTests.expect(helper, pad.offset(11, 1, 8), Blocks.REDSTONE_LAMP, station);
            }
            case MEKANISM_RADIOACTIVE -> {
                mek(helper, station, pad.offset(6, 0, 5), "radioactive_waste_barrel");
                mek(helper, station, pad.offset(9, 0, 5), "basic_chemical_tank");
                ShowcaseGameTests.expect(helper, pad.offset(7, 0, 3), Blocks.OAK_SIGN, station);
            }
            case MEKANISM_ORE -> {
                mek(helper, station, pad.offset(3, 0, 5), "purification_chamber");
                mek(helper, station, pad.offset(7, 0, 5), "crusher");
                mek(helper, station, pad.offset(11, 0, 5), "enrichment_chamber");
            }
            case MEKANISM_FUEL -> {
                mek(helper, station, pad.offset(7, 0, 5), "isotopic_centrifuge");
                mek(helper, station, pad.offset(11, 0, 5), "basic_chemical_tank");
                ShowcaseGameTests.expect(helper, pad.offset(12, 0, 3), Blocks.OAK_SIGN, station);
            }
            case MEKANISM_UNIVERSAL ->
                helper.assertValueEqual(drive(helper, pad.offset(3, 0, 6)).cellCount(), 1, "one universal cell");
            default -> throw new GameTestAssertException("not a Mekanism station: " + station);
        }
    }

    /** What {@code station} shows has happened on its own, and its wall saw the steps that need no player. */
    private static void works(GameTestHelper helper, ShowcaseStation station, BlockPos pad, NetworkState network) {
        ServerLevel level = helper.getLevel();
        switch (station) {
            case MEKANISM_CELLS -> helper.assertValueEqual(amount(network, chemical(helper, "hydrogen")), 64_000L,
                    "hydrogen in the chemical cells");
            case MEKANISM_SEPARATOR -> {
                helper.assertTrue(amount(network, chemical(helper, "hydrogen")) > 0, "no hydrogen from the separator");
                helper.assertTrue(amount(network, chemical(helper, "oxygen")) > 0, "no oxygen from the separator");
                helper.assertTrue(network.contents().amount(StorageKeys.of(FluidKey.of(Fluids.WATER))) < 64_000,
                        "the separator took no water");
                steps(helper, station, pad, 1, 2);
            }
            case MEKANISM_BUS -> {
                helper.assertValueEqual(amount(network, chemical(helper, "ethene")), 16_000L, "the tank's ethene");
                steps(helper, station, pad, 1);
            }
            case MEKANISM_TERMINAL -> {
                StringBuilder seen = new StringBuilder();
                for (String path : List.of("hydrogen", "oxygen", "chlorine", "hydrogen_chloride", "ethene", "sodium")) {
                    seen.append(path).append('=').append(amount(network, chemical(helper, path))).append(' ');
                }
                helper.assertValueEqual(amount(network, chemical(helper, "hydrogen_chloride")), 8_000L,
                        "the terminal station's stock: " + seen);
            }
            case MEKANISM_CRAFTING -> {
                // The whole job, so it is gone before other tests look at the level's jobs.
                helper.assertValueEqual(amount(network, chemical(helper, "hydrogen_chloride")), 500L,
                        "hydrogen chloride from the infuser job");
                steps(helper, station, pad, 1);
            }
            case MEKANISM_DISPLAY -> {
                helper.assertTrue(level.getBlockState(pad.offset(11, 1, 8)).getValue(BlockStateProperties.LIT),
                        "the lamp is not lit over 10,000 mB hydrogen");
                steps(helper, station, pad, 1);
            }
            case MEKANISM_RADIOACTIVE -> {
                helper.assertValueEqual(amount(network, chemical(helper, "hydrogen")), 8_000L, "hydrogen imported");
                helper.assertValueEqual(amount(network, chemical(helper, "nuclear_waste")), 0L, "waste refused");
                // The barrel lets a little decay over time; none of it went into the network.
                long waste = inTank(helper, pad.offset(6, 0, 5), chemical(helper, "nuclear_waste"));
                helper.assertTrue(waste > 7_000, "the waste stays in its barrel: " + waste);
                steps(helper, station, pad, 1);
            }
            case MEKANISM_ORE -> {
                helper.assertTrue(network.contents().amount(StorageKeys.of(ItemKey.of(item("dust_iron")))) > 0,
                        "no iron dust at the end of the chain");
                steps(helper, station, pad, 1, 2);
            }
            case MEKANISM_FUEL -> {
                helper.assertValueEqual(inTank(helper, pad.offset(11, 0, 5), chemical(helper, "fissile_fuel")), 4_000L,
                        "fissile fuel kept in the reactor tank");
                helper.assertTrue(amount(network, chemical(helper, "fissile_fuel")) > 0,
                        "no fissile fuel beyond the tank's");
                steps(helper, station, pad, 1);
            }
            case MEKANISM_UNIVERSAL -> {
                helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(Items.COBBLESTONE))), 500L,
                        "items in the universal cell");
                helper.assertValueEqual(network.contents().amount(StorageKeys.of(FluidKey.of(Fluids.WATER))), 16_000L,
                        "water in the universal cell");
                helper.assertValueEqual(amount(network, chemical(helper, "hydrogen")), 16_000L,
                        "hydrogen in the universal cell");
            }
            default -> throw new GameTestAssertException("not a Mekanism station: " + station);
        }
    }

    private static void steps(GameTestHelper helper, ShowcaseStation station, BlockPos pad, int... indices) {
        for (int index : indices) {
            helper.assertTrue(ShowcaseBoards.done(helper.getLevel(), pad, index),
                    station + ": step " + index + " is not done");
        }
    }

    private static long amount(NetworkState network, StoredKey<?> key) {
        return network.contents().amount(key);
    }

    private static DriveBlockEntity drive(GameTestHelper helper, BlockPos pos) {
        if (helper.getLevel().getBlockEntity(pos) instanceof DriveBlockEntity drive) {
            return drive;
        }
        throw new GameTestAssertException("no drive at " + pos.toShortString());
    }

    private static void mek(GameTestHelper helper, ShowcaseStation station, BlockPos pos, String path) {
        Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("mekanism", path));
        ShowcaseGameTests.expect(helper, pos, block, station);
    }

    private static Item item(String path) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("mekanism", path));
    }

    private static StoredKey<?> chemical(GameTestHelper helper, String path) {
        return PortResourceGameTests.chemical(helper, "mekanism:" + path);
    }

    /** How much of {@code key} the block at {@code pos} holds, read through its top face. */
    @SuppressWarnings("unchecked") // the key is of the kind the handler is looked up for
    private static <K> long inTank(GameTestHelper helper, BlockPos pos, StoredKey<?> key) {
        ResourceType<K> kind = (ResourceType<K>) key.type();
        TypeHandler<K> handler = ResourceBridges.get(kind).orElseThrow()
                .cache(helper.getLevel(), pos, Direction.UP, () -> true, () -> {
                }).handler().orElseThrow(() -> new GameTestAssertException("no handler at " + pos.toShortString()));
        long total = 0;
        for (int i = 0; i < handler.size(); i++) {
            if (handler.resourceAt(i).map(key.key()::equals).orElse(false)) {
                total += handler.amountAt(i);
            }
        }
        return total;
    }
}
