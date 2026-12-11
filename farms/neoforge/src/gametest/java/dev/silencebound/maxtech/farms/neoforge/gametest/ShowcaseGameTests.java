package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.vat.VatCage;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.bench.ExperimentBenchBlockEntity;
import dev.silencebound.maxtech.farms.animal.ToolCardItem;
import dev.silencebound.maxtech.farms.dev.Showcase;
import dev.silencebound.maxtech.farms.dev.ShowcaseCommand;
import dev.silencebound.maxtech.farms.breeding.BridgeStatus;
import dev.silencebound.maxtech.farms.mineral.MineralVatBlockEntity;
import dev.silencebound.maxtech.farms.breeding.GeneBridgeBlockEntity;
import dev.silencebound.maxtech.farms.dev.ShowcaseStation;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.farms.mixer.MixerBlockEntity;
import dev.silencebound.maxtech.farms.rack.PlotStatus;
import dev.silencebound.maxtech.farms.rack.RackZones;
import dev.silencebound.maxtech.farms.rack.SoilRackControllerBlockEntity;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlockEntity;
import dev.silencebound.maxtech.farms.rack.ZoneToolBinding;
import dev.silencebound.maxtech.farms.rack.ZoneToolItem;
import dev.silencebound.maxtech.farms.stall.StallBlock;
import dev.silencebound.maxtech.farms.stall.StallBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallRowControllerBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallSize;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.VatStatus;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The dev showcase: {@code list} names every station, the whole showcase builds without a warning, each station's labs
 * run (the iron golem on basic medium is the one paused vat), the stations hold what their signs promise, and
 * {@code clear} takes the blocks and mobs away again.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class ShowcaseGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_42x4x27");
    private static final String NAME = "showcase_builds_and_clears";
    private static final String OWNED = "research_showcase_vats_owned";
    private static final String BENCH = "research_showcase_bench_owned";
    private static final String CROPS = "showcase_crops_station";
    private static final String ANIMALS = "showcase_animals_station";
    private static final String BREEDING = "showcase_breeding_station";
    private static final String CELLS = "showcase_bridge_cell_station";

    private ShowcaseGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(NAME),
                () -> ShowcaseGameTests::buildsAndClears);
    }

    @SubscribeEvent
    static void registerOwned(RegisterEvent event) {
        event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(OWNED), () -> ShowcaseGameTests::owned);
        event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(BENCH),
                () -> ShowcaseGameTests::researchStation);
        event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(CROPS), () -> ShowcaseGameTests::cropsStation);
        event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(ANIMALS),
                () -> ShowcaseGameTests::animalsStation);
        event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(BREEDING),
                () -> ShowcaseGameTests::breedingStation);
        event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(CELLS),
                () -> ShowcaseGameTests::bridgeCellStation);
    }

    @SubscribeEvent
    static void registerOwnedTest(RegisterGameTestsEvent event) {
        // Research on, in a batch of its own: its build is cleared by area, so the other test's clear never meets it.
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("showcase_owned"),
                new FarmsConfigEnvironment("showcase_owned", "research.mode", "tree"));
        for (String name : List.of(OWNED, BENCH, CROPS, ANIMALS, BREEDING, CELLS)) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 600, 0, true)));
        }
    }

    /**
     * The research station's bench belongs to the player who built it, sits on the lab of its hub and vat, and lets
     * that player's team buy a cell: the owner may start runs, and the bench is the Research tab's entry.
     */
    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static void researchStation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .makeMockServerPlayerInLevel(helper);
        BlockPos origin = ShowcaseCommand.origin(helper.absolutePos(new BlockPos(0, 1, 0)), false);
        Showcase.Build build = Showcase.build(level, origin, List.of(ShowcaseStation.RESEARCH), player);
        helper.assertTrue(build.warnings().isEmpty(), "builder warnings: " + build.warnings());
        ExperimentBenchBlockEntity bench = entity(helper, origin.offset(6, 0, 8), ExperimentBenchBlockEntity.class);
        helper.assertValueEqual(bench.owner(), java.util.Optional.of(player.getUUID()), "the player owns the bench");
        GelVat vat = vat(helper, origin.offset(4, 0, 6));
        helper.assertValueEqual(vat.ownerRecord().owner(), player.getUUID(), "and the vat");
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(bench.lab().isPresent(), "the bench is on the lab");
            expect(helper, vat, VatStatus.RUNNING, "the vat runs");
        }).thenExecute(() -> {
            level.getServer().getPlayerList().remove(player);
            Showcase.clear(level, build.bounds());
        }).thenSucceed();
    }

    /**
     * The crops station builds without warnings: its rack forms with 28 plots on two layers, belongs to the player and
     * sits on the lab; the two zones hold the lower shelves, the chest's zone tool is bound to the rack, the wheat zone
     * runs and the nether wart waits for the Crops tab's Containment II.
     */
    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static void cropsStation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .makeMockServerPlayerInLevel(helper);
        BlockPos origin = ShowcaseCommand.origin(helper.absolutePos(new BlockPos(0, 1, 0)), false);
        Showcase.Build build = Showcase.build(level, origin, List.of(ShowcaseStation.CROPS), player);
        helper.assertTrue(build.warnings().isEmpty(), "builder warnings: " + build.warnings());
        SoilRackControllerBlockEntity rack = entity(helper, origin.offset(4, 0, 5),
                SoilRackControllerBlockEntity.class);
        helper.assertTrue(rack.ensureFormed(), "the rack forms: " + rack.statusLine().getString());
        helper.assertValueEqual(rack.plots().size(), 28, "plots");
        helper.assertValueEqual(rack.layers(), 2, "layers");
        helper.assertValueEqual(rack.ownerRecord().owner(), player.getUUID(), "the player owns the rack");
        helper.assertValueEqual(rack.zones().zones().size(), 2, "two zones");
        for (RackZones.Zone zone : rack.zones().zones()) {
            helper.assertValueEqual(rack.zones().plotCount(zone.id()), 7, "plots of zone " + zone.name());
        }
        ItemStack tool = entity(helper, origin.offset(12, 0, 11), ChestBlockEntity.class).getItem(0);
        ZoneToolBinding binding = ZoneToolItem.binding(tool);
        helper.assertTrue(binding != null && binding.controller().equals(rack.getBlockPos()),
                "the zone tool is bound to the rack");
        SoilTrayBlockEntity wheat = entity(helper, origin.offset(5, 0, 6), SoilTrayBlockEntity.class);
        SoilTrayBlockEntity wart = entity(helper, origin.offset(5, 2, 6), SoilTrayBlockEntity.class);
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(rack.lab().isPresent(), "the rack is on the lab");
            helper.assertValueEqual(PlotStatus.of(wheat), PlotStatus.RUNNING, "the wheat zone runs");
            helper.assertValueEqual(PlotStatus.of(wart), PlotStatus.NEEDS_RESEARCH, "the wart waits for research");
        }).thenExecute(() -> {
            level.getServer().getPlayerList().remove(player);
            Showcase.clear(level, build.bounds());
        }).thenSucceed();
    }

    /**
     * The breeding station builds without warnings: its first bridge, owned by the player who built it, runs and holds
     * the two phosphorite vats beside it; the second refuses phosphorite and cinderite.
     */
    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static void breedingStation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .makeMockServerPlayerInLevel(helper);
        BlockPos origin = ShowcaseCommand.origin(helper.absolutePos(new BlockPos(0, 1, 0)), false);
        Showcase.Build build = Showcase.build(level, origin, List.of(ShowcaseStation.BREEDING), player);
        helper.assertTrue(build.warnings().isEmpty(), "builder warnings: " + build.warnings());
        GeneBridgeBlockEntity breeder = entity(helper, origin.offset(4, 0, 6), GeneBridgeBlockEntity.class);
        GeneBridgeBlockEntity refusing = entity(helper, origin.offset(9, 0, 6), GeneBridgeBlockEntity.class);
        helper.assertValueEqual(breeder.ownerRecord().owner(), player.getUUID(), "the player owns the bridge");
        // With the tree on the bridge waits for Sampling II, as the research gate says; the cell is what lets it run.
        Research.grant(Research.team(level.getServer(), FarmsResearch.TREE, player.getUUID()),
                MaxtechFarms.id("mobs/sampling_2"));
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(breeder.isRunning(), "the first bridge runs: " + breeder.status());
            helper.assertTrue(entity(helper, origin.offset(3, 0, 6), MineralVatBlockEntity.class).bridgeHold().held(),
                    "and holds its parents");
            helper.assertValueEqual(refusing.status(), BridgeStatus.DIFFERENT_TARGETS,
                    "the second refuses phosphorite and cinderite");
        }).thenExecute(() -> {
            level.getServer().getPlayerList().remove(player);
            Showcase.clear(level, build.bounds());
        }).thenSucceed();
    }

    /**
     * The bridge cell station builds without warnings: the cell between the two cows and the one between the two wheat
     * trays run and hold their plots; the cell at the row's end waits for a plot on its other side.
     */
    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static void bridgeCellStation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .makeMockServerPlayerInLevel(helper);
        BlockPos origin = ShowcaseCommand.origin(helper.absolutePos(new BlockPos(0, 1, 0)), false);
        Showcase.Build build = Showcase.build(level, origin, List.of(ShowcaseStation.BRIDGE_CELL), player);
        helper.assertTrue(build.warnings().isEmpty(), "builder warnings: " + build.warnings());
        GeneBridgeBlockEntity stalls = entity(helper, origin.offset(5, 0, 6), GeneBridgeBlockEntity.class);
        GeneBridgeBlockEntity end = entity(helper, origin.offset(7, 0, 6), GeneBridgeBlockEntity.class);
        GeneBridgeBlockEntity rack = entity(helper, origin.offset(5, 0, 11), GeneBridgeBlockEntity.class);
        helper.assertValueEqual(stalls.ownerRecord().owner(), player.getUUID(), "the player owns the cell");
        Research.grant(Research.team(level.getServer(), FarmsResearch.TREE, player.getUUID()),
                MaxtechFarms.id("mobs/sampling_2"));
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(stalls.isRunning(), "the stall row's cell runs: " + stalls.status());
            helper.assertTrue(rack.isRunning(), "the soil rack's cell runs: " + rack.status());
            helper.assertValueEqual(end.status(), BridgeStatus.NEEDS_PLOTS, "the row-end cell waits for a plot");
        }).thenExecute(() -> {
            level.getServer().getPlayerList().remove(player);
            Showcase.clear(level, build.bounds());
        }).thenSucceed();
    }

    /**
     * The animals station builds without warnings: its stall row forms with eight stalls (the horse in a big one), each
     * holding an animal, the front row's sheep keeps its red wool in the update tag clients draw from, and the five
     * tool cards stand in the controller.
     */
    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static void animalsStation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .makeMockServerPlayerInLevel(helper);
        BlockPos origin = ShowcaseCommand.origin(helper.absolutePos(new BlockPos(0, 1, 0)), false);
        Showcase.Build build = Showcase.build(level, origin, List.of(ShowcaseStation.ANIMALS), player);
        helper.assertTrue(build.warnings().isEmpty(), "builder warnings: " + build.warnings());
        StallRowControllerBlockEntity row = entity(helper, origin.offset(3, 0, 6), StallRowControllerBlockEntity.class);
        helper.assertTrue(row.ensureFormed(), "the row forms: " + row.statusLine().getString());
        helper.assertValueEqual(row.plots().size(), 8, "stalls: the big ones count once");
        int cards = 0;
        for (int slot = StallRowControllerBlockEntity.CARD_FIRST; slot < StallRowControllerBlockEntity.CARD_FIRST
                + ToolCardItem.Kind.values().length; slot++) {
            cards += row.slots().stack(slot).getItem() instanceof ToolCardItem ? 1 : 0;
        }
        helper.assertValueEqual(cards, ToolCardItem.Kind.values().length, "tool cards in the controller");
        helper.assertValueEqual(row.ownerRecord().owner(), player.getUUID(), "the player owns the row");
        helper.assertValueEqual(entity(helper, origin.offset(13, 0, 6), ExperimentBenchBlockEntity.class).owner(),
                java.util.Optional.of(player.getUUID()), "and the bench");
        row.refreshResearch(level);
        helper.assertValueEqual(Integer.bitCount(row.lockedToolCards()), 4,
                "bucket, bowl, bottle and brush wait for the Products cells; shears are free");
        StallBlockEntity sheep = entity(helper, origin.offset(5, 0, 6), StallBlockEntity.class);
        sheep.refreshLook();
        CompoundTag tag = sheep.getUpdateTag(level.registryAccess());
        helper.assertValueEqual(tag.getString("animal"), "minecraft:sheep", "the stall's animal in the update tag");
        helper.assertValueEqual(tag.getString("colour"), "red", "the sheep's wool in the update tag");
        StallBlockEntity client = new StallBlockEntity(sheep.getBlockPos(), sheep.getBlockState());
        client.handleUpdateTag(tag, level.registryAccess());
        helper.assertValueEqual(client.shownColour(), DyeColor.RED, "a client reads the colour back");
        helper.assertTrue(sheep.getBlockState().getValue(StallBlock.FACING) == Direction.SOUTH,
                "the front row opens onto the aisle");
        StallBlockEntity horse = entity(helper, origin.offset(7, 0, 6), StallBlockEntity.class);
        helper.assertValueEqual(horse.size(), StallSize.BIG, "the horse stands in a big stall");
        StallBlockEntity mooshroom = entity(helper, origin.offset(7, 0, 8), StallBlockEntity.class);
        helper.assertValueEqual(mooshroom.size(), StallSize.NORMAL, "the mooshroom fits a normal stall like a cow");
        helper.assertTrue(EntityType.HORSE.equals(horse.animalType()), "and it is the horse");
        int animals = 0;
        for (var stall : row.plots()) {
            animals += stall.hasPlant() ? 1 : 0;
        }
        helper.assertValueEqual(animals, 8, "stalls with an animal");
        helper.startSequence().thenExecute(() -> {
            level.getServer().getPlayerList().remove(player);
            Showcase.clear(level, build.bounds());
        }).thenSucceed();
    }

    /**
     * With research on, the vats a player's showcase builds are the player's own: the speed III vat counts its card
     * once the player's team has the cell (a vat nobody owns stays locked), and a vat set to Boost shows that it runs
     * Normal until then.
     */
    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static void owned(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .makeMockServerPlayerInLevel(helper);
        BlockPos origin = ShowcaseCommand.origin(helper.absolutePos(new BlockPos(0, 1, 0)), false);
        Showcase.Build build = Showcase.build(level, origin, List.of(ShowcaseStation.UPGRADES), player);
        helper.assertTrue(build.warnings().isEmpty(), "builder warnings: " + build.warnings());
        BlockPos pad = origin;
        GelVat speed = vat(helper, pad.offset(5, 0, 4));
        GelVat boost = vat(helper, pad.offset(8, 0, 10));
        helper.assertValueEqual(speed.ownerRecord().owner(), player.getUUID(), "the player owns the speed vat");
        helper.assertValueEqual(boost.ownerRecord().owner(), player.getUUID(), "the player owns the Boost vat");
        helper.assertValueEqual(speed.lockedCards(), 1, "speed III is not researched yet");
        helper.assertTrue(boost.isRateLocked(), "the Boost vat runs Normal");
        Research.grant(Research.team(level.getServer(), FarmsResearch.TREE, player.getUUID()),
                MaxtechFarms.id("mobs/speed_2"));
        helper.startSequence().thenWaitUntil(() -> helper.assertValueEqual(speed.lockedCards(), 0, "the card counts"))
                .thenExecute(() -> {
                    helper.assertTrue(boost.isRateLocked(), "the Boost vat is still Normal");
                    level.getServer().getPlayerList().remove(player);
                    Showcase.clear(level, build.bounds());
                }).thenSucceed();
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        // Its own batch: clearing every build in the level must not meet another test's showcase.
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("showcase"),
                new FarmsConfigEnvironment("showcase", "", ""));
        event.registerTest(MaxtechFarms.id(NAME),
                new FunctionGameTestInstance(
                        ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(NAME)),
                        new TestData<>(environment, STRUCTURE, 600, 0, true)));
    }

    /** Collects what a command says: failures are the red messages. */
    private static final class Messages implements CommandSource {
        final List<String> successes = new ArrayList<>();
        final List<String> failures = new ArrayList<>();

        @Override
        public void sendSystemMessage(Component message) {
            // The server has no language: a translatable message is told by its key and first argument.
            String text = message.getContents() instanceof TranslatableContents translatable
                    && translatable.getArgs().length > 0
                            ? translatable.getKey() + " " + argument(translatable.getArgs()[0])
                            : message.getString();
            (message.getStyle().getColor() == null ? successes : failures).add(text);
        }

        @Override
        public boolean acceptsSuccess() {
            return true;
        }

        @Override
        public boolean acceptsFailure() {
            return true;
        }

        @Override
        public boolean shouldInformAdmins() {
            return false;
        }
    }

    private static String argument(Object arg) {
        return arg instanceof Component component ? component.getString() : String.valueOf(arg);
    }

    private static int run(CommandDispatcher<CommandSourceStack> dispatcher, ServerLevel level, Vec3 at,
            Messages messages, String command) {
        CommandSourceStack source = new CommandSourceStack(messages, at, Vec2.ZERO, level, 4, "showcase_test",
                Component.literal("showcase_test"), level.getServer(), null);
        try {
            return dispatcher.execute(command, source);
        } catch (CommandSyntaxException e) {
            throw new GameTestAssertException(command + ": " + e.getMessage());
        }
    }

    private static BlockPos padOf(BlockPos origin, ShowcaseStation station) {
        int i = List.of(ShowcaseStation.values()).indexOf(station);
        return origin.offset(i % Showcase.ROW * Showcase.STEP, 0, i / Showcase.ROW * Showcase.STEP);
    }

    private static void buildsAndClears(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        dispatcher.register(ShowcaseCommand.build());
        BlockPos feet = helper.absolutePos(new BlockPos(0, 1, 0));
        Vec3 at = Vec3.atBottomCenterOf(feet);
        BlockPos origin = ShowcaseCommand.origin(feet, false);
        Messages listing = new Messages();
        helper.assertValueEqual(run(dispatcher, level, at, listing, "maxtech_farms showcase list"),
                ShowcaseStation.values().length, "stations listed");
        for (ShowcaseStation station : ShowcaseStation.values()) {
            helper.assertTrue(
                    listing.successes.stream()
                            .anyMatch(line -> line.equals(Showcase.Messages.STATION + " " + station.id())),
                    "list names " + station.id() + ": " + listing.successes);
        }
        Messages building = new Messages();
        helper.assertValueEqual(run(dispatcher, level, at, building, "maxtech_farms showcase"),
                ShowcaseStation.values().length, "stations built");
        helper.assertTrue(building.failures.isEmpty(), "builder warnings: " + building.failures);
        BlockPos lab = padOf(origin, ShowcaseStation.LAB);
        BlockPos media = padOf(origin, ShowcaseStation.MEDIA);
        BlockPos upgrades = padOf(origin, ShowcaseStation.UPGRADES);
        BlockPos drops = padOf(origin, ShowcaseStation.DROPS);
        BlockPos xp = padOf(origin, ShowcaseStation.XP);
        BlockPos sampler = padOf(origin, ShowcaseStation.SAMPLER);
        BlockPos research = padOf(origin, ShowcaseStation.RESEARCH);
        helper.startSequence().thenWaitUntil(() -> {
            // Every lab runs; the iron golem on basic medium is above it.
            expect(helper, vat(helper, media.offset(3, 0, 4)), VatStatus.RUNNING, "cow on basic");
            expect(helper, vat(helper, media.offset(9, 0, 4)), VatStatus.CLASS_TOO_HIGH, "iron golem on basic");
            expect(helper, vat(helper, media.offset(2, 0, 8)), VatStatus.RUNNING, "enderman on enriched");
            expect(helper, vat(helper, media.offset(10, 0, 8)), VatStatus.RUNNING, "iron golem on enriched");
            expect(helper, vat(helper, media.offset(6, 0, 12)), VatStatus.RUNNING, "warden on advanced");
            for (int x : new int[]{3, 5, 7, 9, 11}) {
                expect(helper, vat(helper, upgrades.offset(x, 0, 4)), VatStatus.RUNNING, "upgrade vat " + x);
            }
            for (int x : new int[]{4, 8, 12}) {
                expect(helper, vat(helper, upgrades.offset(x, 0, 10)), VatStatus.RUNNING, "rate vat " + x);
            }
            for (int z : new int[]{3, 7, 11}) {
                expect(helper, vat(helper, drops.offset(4, 0, z)), VatStatus.RUNNING, "drop vat " + z);
            }
            expect(helper, vat(helper, xp.offset(6, 0, 5)), VatStatus.RUNNING, "xp vat");
            expect(helper, vat(helper, research.offset(4, 0, 6)), VatStatus.RUNNING, "research vat");
            helper.assertTrue(
                    entity(helper, research.offset(6, 0, 8), ExperimentBenchBlockEntity.class).lab().isPresent(),
                    "the research bench is on its lab");
        }).thenExecute(() -> {
            helper.assertTrue(vat(helper, upgrades.offset(5, 0, 4)).slots().stack(GelVat.UPGRADE_FIRST)
                    .getItem() instanceof VatUpgradeItem, "the speed vat holds a card");
            helper.assertTrue(vat(helper, drops.offset(4, 0, 3)).slots().stack(GelVat.UPGRADE_FIRST).isEmpty(),
                    "the first wither skeleton vat has no card");
            helper.assertFalse(vat(helper, drops.offset(4, 0, 7)).slots().stack(GelVat.UPGRADE_FIRST).isEmpty(),
                    "the second one has the player-kill card");
            helper.assertTrue(hub(helper, xp.offset(4, 0, 6)).storedXp() > 0, "the hub holds experience");
            MixerBlockEntity refusing = mixer(helper, lab.offset(8, 0, 4));
            helper.assertValueEqual(
                    refusing.slots().insert(MixerBlockEntity.INPUT, new ItemStack(Items.ROTTEN_FLESH), true), 0,
                    "rotten flesh into the mixer");
            helper.assertTrue(refusing.slots().insert(MixerBlockEntity.INPUT, new ItemStack(Items.BONE_MEAL), true) > 0,
                    "bone meal into the mixer");
            helper.assertTrue(mixer(helper, lab.offset(4, 0, 4)).lab().isPresent(), "the mixer is in the lab");
            helper.assertTrue(!level
                    .getEntities((Entity) null, new AABB(sampler).expandTowards(15, 4, 15), e -> !(e instanceof Player))
                    .isEmpty(), "mobs to scan");
            helper.assertFalse(hub(helper, sampler.offset(10, 0, 4)).storage().sampler().isEmpty(),
                    "a sampler charging in the hub");
        }).thenExecute(() -> {
            Messages clearing = new Messages();
            helper.assertValueEqual(run(dispatcher, level, at, clearing, "maxtech_farms showcase clear"), 1,
                    "builds cleared");
            helper.assertTrue(level.getBlockState(media.offset(1, 0, 5)).isAir(), "the media pad's hub is gone");
            helper.assertTrue(!level.getBlockState(media.offset(1, -1, 5)).isAir(), "the floor stays");
            helper.assertTrue(level
                    .getEntities((Entity) null, new AABB(sampler).expandTowards(15, 4, 15), e -> !(e instanceof Player))
                    .isEmpty(), "mobs gone");
            Messages again = new Messages();
            run(dispatcher, level, at, again, "maxtech_farms showcase clear");
            helper.assertFalse(again.failures.isEmpty(), "a second clear finds nothing");
        }).thenSucceed();
    }

    private static void expect(GameTestHelper helper, GelVat vat, VatStatus status, String what) {
        helper.assertValueEqual(VatStatus.of(vat), status, what);
    }

    private static GelVat vat(GameTestHelper helper, BlockPos pos) {
        GelVat vat = VatCage.vatAt(helper.getLevel(), pos).orElse(null);
        if (vat == null) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("no gel vat at " + pos);
        }
        return vat;
    }

    private static LabHubBlockEntity hub(GameTestHelper helper, BlockPos pos) {
        return entity(helper, pos, LabHubBlockEntity.class);
    }

    private static MixerBlockEntity mixer(GameTestHelper helper, BlockPos pos) {
        return entity(helper, pos, MixerBlockEntity.class);
    }

    private static <T> T entity(GameTestHelper helper, BlockPos pos, Class<T> type) {
        Object entity = helper.getLevel().getBlockEntity(pos);
        if (!type.isInstance(entity)) {
            throw new GameTestAssertException("no " + type.getSimpleName() + " at " + pos.toShortString() + ": "
                    + helper.getLevel().getBlockState(pos).getBlock());
        }
        return type.cast(entity);
    }
}
