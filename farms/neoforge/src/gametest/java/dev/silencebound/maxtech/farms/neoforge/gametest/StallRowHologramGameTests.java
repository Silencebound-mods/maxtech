package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.animal.AnimalYield.Outcome;
import dev.silencebound.maxtech.farms.animal.ToolCardItem;
import dev.silencebound.maxtech.farms.hub.HubStorage;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.machine.HologramMode;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.machine.PanelSide;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.rack.RackLook;
import dev.silencebound.maxtech.farms.rack.RackPanel;
import dev.silencebound.maxtech.farms.stall.StallPanel;
import dev.silencebound.maxtech.farms.stall.StallPanelLines;
import dev.silencebound.maxtech.farms.stall.StallRowControllerBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallStatus;
import dev.silencebound.maxtech.farms.vat.VatPanelLines;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The stall row's hologram (FM6 item 3d): the controller sends its panel to clients only when something the panel shows
 * changed, and not from one cycle to the next of a stall that keeps its cadence; the panel lists the products a cycle
 * makes and flips a product between skipped, fluid and filled as the row's tool cards and empties change; a stall
 * stopped by a full hub output shows a Full marker; the display settings are saved, kept across a reload and sent to
 * clients, and a new row's panels are on.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class StallRowHologramGameTests {
    private static final ResourceLocation SMALL = MaxtechFarms.id("empty_7x5x4");
    private static final String UNLISTED = "unlisted";
    private static final int CYCLE = 100;
    private static final String FAST = "success.curve;success.maxPercent;animals.cycleTicks";
    private static final String FAST_VALUES = "1=100;100;" + CYCLE;

    private record Test(Consumer<GameTestHelper> function, ResourceLocation structure, String options, String values) {
    }

    private static final Map<String, Test> TESTS = Map.of("stall_row_hologram_sync_on_change",
            new Test(StallRowHologramGameTests::syncOnChange, SMALL, FAST, FAST_VALUES),
            "stall_row_hologram_products_cow",
            new Test(StallRowHologramGameTests::productsCow, SMALL, FAST, FAST_VALUES),
            "stall_row_hologram_products_sheep",
            new Test(StallRowHologramGameTests::productsSheep, SMALL, FAST, FAST_VALUES),
            "stall_row_hologram_full_marker", new Test(StallRowHologramGameTests::fullMarker, SMALL, FAST, FAST_VALUES),
            "stall_row_hologram_settings", new Test(StallRowHologramGameTests::settings, SMALL, FAST, FAST_VALUES));

    private StallRowHologramGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Test> test : TESTS.entrySet()) {
            Consumer<GameTestHelper> function = test.getValue().function();
            event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), () -> function);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        for (Map.Entry<String, Test> test : TESTS.entrySet()) {
            String name = test.getKey();
            Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(name),
                    new FarmsConfigEnvironment(name, test.getValue().options(), test.getValue().values()));
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, test.getValue().structure(), 1200, 0, true)));
        }
    }

    /**
     * A running cow stall sends one update when it starts and none over a cycle, a roll and the next cycle; putting in
     * the bucket card changes its milk from skipped to fluid and sends exactly one more, and the cycles after it, with
     * the milk going into a tank, send none.
     */
    private static void syncOnChange(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 2000, 10_000);
        StallRowControllerBlockEntity row = StallRowGameTests.rowWith(helper,
                StallRowGameTests.animal(EntityType.COW, null));
        int[] sent = new int[1];
        int[] built = new int[1];
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(hub.nextRoll() >= 0, "a cycle started");
            StallPanel panel = row.look().serverPanel();
            helper.assertValueEqual(panel.running(), 1, "the stall runs in the panel");
            helper.assertValueEqual(panel.plots().count(), 1, "the stall count");
        }).thenExecute(() -> {
            sent[0] = row.look().updatesSent();
            built[0] = row.look().panelsBuilt();
            helper.assertTrue(sent[0] >= 1, "the panel was sent once the stall ran");
            helper.assertValueEqual(row.look().serverPanel().marker(0), RackPanel.Marker.NONE,
                    "no marker for a running stall");
            helper.assertValueEqual(outcome(row.look().serverPanel(), Items.MILK_BUCKET), Outcome.NO_CARD,
                    "milk skipped without its card");
        }).thenIdle(CYCLE + 20).thenExecute(() -> {
            helper.assertTrue(RollGameTests.rolls(helper).rolled() >= 1L, "a cycle rolled meanwhile");
            helper.assertValueEqual(row.look().updatesSent(), sent[0], "no update from cycle to cycle");
            helper.assertValueEqual(row.look().panelsBuilt(), built[0], "no panel made from cycle to cycle");
            helper.assertTrue(row.insertToolCard(StallRowGameTests.card(ToolCardItem.Kind.BUCKET)), "the card");
        }).thenWaitUntil(() -> helper.assertValueEqual(outcome(row.look().serverPanel(), Items.MILK_BUCKET),
                Outcome.FLUID, "milk as fluid with the card")).thenExecute(() -> {
                    helper.assertValueEqual(row.look().updatesSent(), sent[0] + 1, "one update for the card");
                    sent[0] = row.look().updatesSent();
                    built[0] = row.look().panelsBuilt();
                }).thenIdle(2 * CYCLE + 20).thenExecute(() -> {
                    helper.assertTrue(row.tank(0).amount() > 0, "milk went into the tank meanwhile");
                    helper.assertValueEqual(row.look().updatesSent(), sent[0], "no update while it keeps running");
                    helper.assertValueEqual(row.look().panelsBuilt(), built[0], "no panel made while it runs");
                }).thenSucceed();
    }

    /**
     * A cow's milk shows as skipped without the bucket card, as fluid with it and with no empties, and as filled with a
     * bucket in the input; the stall's lines then carry the icon row, and the skipped line names the milk and why.
     */
    private static void productsCow(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 2000, 10_000);
        StallRowControllerBlockEntity row = StallRowGameTests.rowWith(helper,
                StallRowGameTests.animal(EntityType.COW, null));
        helper.startSequence().thenWaitUntil(() -> {
            StallPanel panel = row.look().serverPanel();
            helper.assertValueEqual(outcome(panel, Items.MILK_BUCKET), Outcome.NO_CARD, "skipped without the card");
            List<VatPanelLines.Line> lines = lines(panel);
            VatPanelLines.Line last = lines.get(lines.size() - 1);
            helper.assertTrue(
                    last.text().getContents() instanceof TranslatableContents text
                            && text.getKey().equals(StallPanelLines.NO_CARD_KEY),
                    "the skipped line says the card is missing");
            helper.assertTrue(lines.stream().noneMatch(line -> line.kind() == VatPanelLines.Kind.ICONS),
                    "no icon row while nothing is made");
        }).thenExecute(() -> row.insertToolCard(StallRowGameTests.card(ToolCardItem.Kind.BUCKET))).thenWaitUntil(() -> {
            StallPanel panel = row.look().serverPanel();
            helper.assertValueEqual(outcome(panel, Items.MILK_BUCKET), Outcome.FLUID, "fluid with the card");
            helper.assertTrue(lines(panel).stream().anyMatch(line -> line.kind() == VatPanelLines.Kind.ICONS),
                    "the icon row");
        }).thenExecute(
                () -> helper.assertValueEqual(row.insertEmpties(new ItemStack(Items.BUCKET, 2)), 2, "buckets in"))
                .thenWaitUntil(() -> helper.assertValueEqual(outcome(row.look().serverPanel(), Items.MILK_BUCKET),
                        Outcome.FILLED, "filled with a bucket"))
                .thenExecute(() -> {
                    row.takeLastItem();
                    helper.assertValueEqual(row.available(Items.BUCKET), 0, "the buckets are out");
                }).thenWaitUntil(() -> helper.assertValueEqual(outcome(row.look().serverPanel(), Items.MILK_BUCKET),
                        Outcome.FLUID, "fluid again without empties"))
                .thenSucceed();
    }

    /** A red sheep's wool is red wool, skipped without the shears card and made with it. */
    private static void productsSheep(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 2000, 10_000);
        StallRowControllerBlockEntity row = StallRowGameTests.rowWith(helper,
                StallRowGameTests.animal(EntityType.SHEEP, DyeColor.RED));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(outcome(row.look().serverPanel(), Items.RED_WOOL),
                        Outcome.NO_CARD, "red wool skipped without shears"))
                .thenExecute(() -> row.insertToolCard(StallRowGameTests.card(ToolCardItem.Kind.SHEARS)))
                .thenWaitUntil(() -> helper.assertValueEqual(outcome(row.look().serverPanel(), Items.RED_WOOL),
                        Outcome.ITEM, "red wool made with shears"))
                .thenExecute(
                        () -> helper.assertTrue(outcome(row.look().serverPanel(), Items.WHITE_WOOL).equals(UNLISTED),
                                "no white wool listed"))
                .thenSucceed();
    }

    /** A hub with a full output stops the stall: a Full marker, counted as full, and it ends when room opens. */
    private static void fullMarker(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.SAMPLER; slot++) {
            hub.storage().slots().set(slot, new ItemStack(Items.STONE, 64));
        }
        StallRowControllerBlockEntity row = StallRowGameTests.rowWith(helper,
                StallRowGameTests.animal(EntityType.COW, null));
        helper.startSequence().thenWaitUntil(() -> {
            StallPanel panel = row.look().serverPanel();
            helper.assertValueEqual(panel.full(), 1, "one full stall");
            helper.assertValueEqual(panel.marker(0), RackPanel.Marker.FULL, "the full marker");
            helper.assertValueEqual(panel.status(0), StallStatus.PAUSED, "paused in the panel");
            helper.assertValueEqual(panel.running(), 0, "none running");
        }).thenExecute(() -> {
            try (Transaction transaction = Transaction.openRoot()) {
                for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.OUTPUT_FIRST + 2; slot++) {
                    hub.storage().itemHandler().extract(slot, ItemResource.of(Items.STONE), 64, transaction);
                }
                transaction.commit();
            }
        }).thenWaitUntil(() -> {
            StallPanel panel = row.look().serverPanel();
            helper.assertValueEqual(panel.full(), 0, "no full stall after room opened");
            helper.assertValueEqual(panel.marker(0), RackPanel.Marker.NONE, "the marker ended");
        }).thenSucceed();
    }

    /**
     * A new row's panels are on and always lit; other settings are saved, survive a reload, are sent in the update tag
     * a client reads, and make the controller worth keeping on its item.
     */
    private static void settings(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        StallRowControllerBlockEntity row = StallRowGameTests.rowWith(helper,
                StallRowGameTests.animal(EntityType.COW, null));
        helper.assertValueEqual(row.display(), RackLook.DEFAULT_DISPLAY, "a new row's settings");
        helper.assertTrue(row.display().hologram(), "panels on");
        helper.assertValueEqual(row.display().mode(), HologramMode.ALWAYS, "always lit");
        helper.assertTrue(row.isPristine(), "a new controller is pristine");
        MachineDisplay chosen = new MachineDisplay(false, HologramMode.LOOKED_AT, PanelSide.LEFT, false);
        row.setDisplay(chosen);
        helper.assertFalse(row.isPristine(), "settings are worth keeping");
        ServerLevel level = helper.getLevel();
        CompoundTag saved = row.saveWithFullMetadata(level.registryAccess());
        row.onChunkUnloaded();
        BlockEntity loaded = BlockEntity.loadStatic(row.getBlockPos(), row.getBlockState(), saved,
                level.registryAccess());
        if (!(loaded instanceof StallRowControllerBlockEntity again)) {
            throw new GameTestAssertException("the controller did not load");
        }
        level.setBlockEntity(again);
        again.onLoad();
        helper.assertValueEqual(again.display(), chosen, "the settings after a reload");
        StallRowControllerBlockEntity client = new StallRowControllerBlockEntity(again.getBlockPos(),
                again.getBlockState());
        client.handleUpdateTag(again.getUpdateTag(level.registryAccess()), level.registryAccess());
        helper.assertValueEqual(client.display(), chosen, "the settings a client reads");
        helper.assertValueEqual(client.shownPanel(), again.look().serverPanel(), "the panel a client reads");
        helper.assertValueEqual(client.shownPanel().plots().count(), 1, "the client's stalls");
        helper.assertValueEqual(client.shownPanel().animal(0), ResourceLocation.withDefaultNamespace("cow"),
                "the client's animal");
        MachineDisplay back = RackLook.DEFAULT_DISPLAY;
        again.setDisplay(back);
        client.handleUpdateTag(again.getUpdateTag(level.registryAccess()), level.registryAccess());
        helper.assertValueEqual(client.display(), back, "the default sent again");
        helper.assertTrue(again.isPristine(), "pristine again");
        helper.succeed();
    }

    /** How stall 0's product made as {@code item} comes out in {@code panel}, or "unlisted". */
    private static Object outcome(StallPanel panel, Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        for (int i = 0; i < panel.productCount(0); i++) {
            if (panel.productItem(0, i).equals(id)) {
                return panel.productOutcome(0, i);
            }
        }
        return UNLISTED;
    }

    private static List<VatPanelLines.Line> lines(StallPanel panel) {
        return StallPanelLines.stall(panel, 0, Component.literal("animal"),
                id -> BuiltInRegistries.ITEM.get(id).getDescription());
    }
}
