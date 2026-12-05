package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.vat.GelVatBlockEntity;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.api.text.TooltipBuilder;
import dev.silencebound.maxtech.lib.api.text.Tooltips;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The gel vat's upgrade numbers pinned as they were before the vat moved onto Lib's upgrade api
 * ({@code lib.api.upgrade}): for a set of card mixes, the speed, kills and player-kill chance the vat sums, and the
 * cycle time and cost they give, with the default config and with config values that hit the caps. Also: a config
 * change sums the cards again, and a vat saved before the move loads with its cards and shows their totals.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class VatUpgradeNumbersGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    /** Card mixes by slot: kind letter (s speed, b batch, p player-kill) and tier, "-" for an empty slot. */
    private static final List<String> MIXES = List.of("- - - -", "s2 - - -", "s2 s2 - -", "s1 s3 s5 -", "s5 s5 s5 s5",
            "b2 b2 - -", "b1 b3 b4 -", "b4 b4 b4 b4", "p1 - - -", "p1 p1 p1 p1", "s2 b3 p1 -", "s1 b1 s4 b2");
    /** Each mix's numbers with the default config, as the vat gave them before the move. */
    private static final String DEFAULT_NUMBERS = "- - - -: 100 1 0 | 400 200 100 250 200 | 600 300 200 500 400; "
            + "s2 - - -: 250 1 0 | 160 80 100 250 200 | 240 120 200 500 400; "
            + "s2 s2 - -: 400 1 0 | 100 50 100 250 200 | 150 75 200 500 400; "
            + "s1 s3 s5 -: 2450 1 0 | 16 8 100 250 200 | 24 12 200 500 400; "
            + "s5 s5 s5 s5: 7700 1 0 | 5 2 100 250 200 | 7 3 200 500 400; "
            + "b2 b2 - -: 100 8 0 | 400 200 800 2000 1600 | 600 300 1600 4000 3200; "
            + "b1 b3 b4 -: 100 26 0 | 400 200 2600 6500 5200 | 600 300 5200 13000 10400; "
            + "b4 b4 b4 b4: 100 64 0 | 400 200 6400 16000 12800 | 600 300 12800 32000 25600; "
            + "p1 - - -: 100 1 2 | 400 200 100 250 200 | 600 300 200 500 400; "
            + "p1 p1 p1 p1: 100 1 8 | 400 200 100 250 200 | 600 300 200 500 400; "
            + "s2 b3 p1 -: 250 8 2 | 160 80 800 2000 1600 | 240 120 1600 4000 3200; "
            + "s1 b1 s4 b2: 1050 6 0 | 38 19 600 1500 1200 | 57 28 1200 3000 2400; ";
    /** Each mix's numbers with the cap config ({@link #CAP_OPTIONS}), as the vat gave them before the move. */
    private static final String CAP_NUMBERS = "- - - -: 100 1 0 | 400 200 100 250 200 | 600 300 200 500 400; "
            + "s2 - - -: 250 1 0 | 160 80 100 250 200 | 240 120 200 500 400; "
            + "s2 s2 - -: 400 1 0 | 100 50 100 250 200 | 150 75 200 500 400; "
            + "s1 s3 s5 -: 2450 1 0 | 16 8 100 250 200 | 24 12 200 500 400; "
            + "s5 s5 s5 s5: 7700 1 0 | 5 2 100 250 200 | 7 3 200 500 400; "
            + "b2 b2 - -: 100 8 0 | 400 200 800 2000 1600 | 600 300 1600 4000 3200; "
            + "b1 b3 b4 -: 100 310 0 | 400 200 31000 77500 62000 | 600 300 62000 155000 124000; "
            + "b4 b4 b4 b4: 100 1024 0 | 400 200 102400 256000 204800 | 600 300 204800 512000 409600; "
            + "p1 - - -: 100 1 4 | 400 200 100 250 200 | 600 300 200 500 400; "
            + "p1 p1 p1 p1: 100 1 10 | 400 200 100 250 200 | 600 300 200 500 400; "
            + "s2 b3 p1 -: 250 8 4 | 160 80 800 2000 1600 | 240 120 1600 4000 3200; "
            + "s1 b1 s4 b2: 1050 6 0 | 38 19 600 1500 1200 | 57 28 1200 3000 2400; ";
    private static final String CAP_OPTIONS = "upgrades.playerKillPercent;upgrades.batchKillsTier4";
    private static final String CAP_VALUES = "4;300";
    /** A vat with speed II, batch III, an empty slot and player-kill as saved before the move. */
    private static final String OLD_SAVE = "{items:{items:[{item:{components:{\"maxtech_farms:specimen\":{kind:\"mob\",target:\"minecr"
            + "aft:cow\"}},count:1,id:\"maxtech_farms:specimen\"},slot:0},{item:{count:1,id:\"maxtech_far"
            + "ms:vat_speed_upgrade_2\"},slot:1},{item:{count:1,id:\"maxtech_farms:vat_batch_upgrade_3\"}"
            + ",slot:2},{item:{count:1,id:\"maxtech_farms:vat_player_kill_upgrade_1\"},slot:4}]}}";

    private static final Map<String, Consumer<GameTestHelper>> DEFAULTS = Map.of("vat_upgrade_numbers_default",
            helper -> pinned(helper, DEFAULT_NUMBERS), "vat_upgrade_config_reload",
            VatUpgradeNumbersGameTests::configReload, "vat_upgrade_old_save", VatUpgradeNumbersGameTests::oldSave,
            "vat_upgrade_one_card_per_slot", VatUpgradeNumbersGameTests::oneCardPerSlot);
    private static final Map<String, Consumer<GameTestHelper>> CAPS = Map.of("vat_upgrade_numbers_caps",
            helper -> pinned(helper, CAP_NUMBERS));

    private VatUpgradeNumbersGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map<String, Consumer<GameTestHelper>> tests : List.of(DEFAULTS, CAPS)) {
            for (Map.Entry<String, Consumer<GameTestHelper>> test : tests.entrySet()) {
                event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), test::getValue);
            }
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> defaults = event.registerEnvironment(
                MaxtechFarms.id("vat_upgrade_defaults"), new FarmsConfigEnvironment("vat_upgrade_defaults", "", ""));
        Holder<TestEnvironmentDefinition<?>> caps = event.registerEnvironment(MaxtechFarms.id("vat_upgrade_caps"),
                new FarmsConfigEnvironment("vat_upgrade_caps", CAP_OPTIONS, CAP_VALUES));
        for (String name : DEFAULTS.keySet()) {
            registerTest(event, name, defaults);
        }
        for (String name : CAPS.keySet()) {
            registerTest(event, name, caps);
        }
    }

    private static void registerTest(RegisterGameTestsEvent event, String name,
            Holder<TestEnvironmentDefinition<?>> environment) {
        event.registerTest(MaxtechFarms.id(name),
                new FunctionGameTestInstance(
                        ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                        new TestData<>(environment, STRUCTURE, 100, 0, true)));
    }

    /** Every mix's numbers in the vat match {@code expected}. */
    private static void pinned(GameTestHelper helper, String expected) {
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        StringBuilder actual = new StringBuilder();
        for (String mix : MIXES) {
            put(vat, mix);
            actual.append(mix).append(": ").append(numbers(vat)).append("; ");
        }
        helper.assertValueEqual(actual.toString(), expected, "the vat's upgrade numbers");
        helper.succeed();
    }

    /**
     * Speed, kills and player-kill chance; then for classes I and III the cycle ticks normal and boosted, nutrient
     * normal and boosted and MU, at Growth and Strength 1.
     */
    private static String numbers(GelVatBlockEntity vat) {
        StringBuilder out = new StringBuilder();
        out.append(vat.speedPercent()).append(' ').append(vat.kills()).append(' ').append(vat.playerKillPercent());
        for (DangerClass danger : new DangerClass[]{DangerClass.I, DangerClass.III}) {
            out.append(" |");
            out.append(' ').append(CycleNumbers.cycleTicks(danger, false, vat.speedPercent(), 1));
            out.append(' ').append(CycleNumbers.cycleTicks(danger, true, vat.speedPercent(), 1));
            out.append(' ').append(CycleNumbers.nutrientPerCycle(danger, false, vat.kills(), 1));
            out.append(' ').append(CycleNumbers.nutrientPerCycle(danger, true, vat.kills(), 1));
            out.append(' ').append(CycleNumbers.muPerCycle(danger, vat.kills(), 1));
        }
        return out.toString();
    }

    private static void put(GelVatBlockEntity vat, String mix) {
        String[] slots = mix.split(" ", -1);
        for (int i = 0; i < GelVatBlockEntity.UPGRADES; i++) {
            vat.slots().set(GelVatBlockEntity.UPGRADE_FIRST + i, card(slots[i]));
        }
    }

    private static ItemStack card(String slot) {
        if (slot.equals("-")) {
            return ItemStack.EMPTY;
        }
        VatUpgradeItem.Kind kind = switch (slot.charAt(0)) {
            case 's' -> VatUpgradeItem.Kind.SPEED;
            case 'b' -> VatUpgradeItem.Kind.BATCH;
            default -> VatUpgradeItem.Kind.PLAYER_KILL;
        };
        return UpgradeGameTests.upgrade(kind, Integer.parseInt(slot.substring(1)));
    }

    /** A config change makes the vat sum its cards again with the new values, without a slot change. */
    private static void configReload(GameTestHelper helper) {
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        put(vat, "s2 b2 p1 -");
        helper.assertValueEqual(vat.speedPercent(), 250, "speed II");
        helper.assertValueEqual(vat.kills(), 4, "batch II");
        helper.assertValueEqual(vat.playerKillPercent(), 2, "player-kill");
        try {
            Map<String, Object> changed = new java.util.HashMap<>(FarmsConfigEnvironment.BASE);
            changed.putAll(Map.of("upgrades.speedPercentTier2", 300, "upgrades.batchKillsTier2", 6,
                    "upgrades.playerKillPercent", 5));
            FarmsServerConfig.setTestOverrides(changed);
            helper.assertValueEqual(vat.speedPercent(), 300, "speed II after the change");
            helper.assertValueEqual(vat.kills(), 6, "batch II after the change");
            helper.assertValueEqual(vat.playerKillPercent(), 5, "player-kill after the change");
        } finally {
            FarmsServerConfig.setTestOverrides(FarmsConfigEnvironment.BASE);
        }
        helper.assertValueEqual(vat.speedPercent(), 250, "speed II after the reset");
        helper.succeed();
    }

    /** A slot holding a stack of two cards counts one, as the vat did before the move. */
    private static void oneCardPerSlot(GameTestHelper helper) {
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        vat.slots().set(GelVatBlockEntity.UPGRADE_FIRST, card("s2").copyWithCount(2));
        vat.slots().set(GelVatBlockEntity.UPGRADE_FIRST + 1, card("b2").copyWithCount(2));
        helper.assertValueEqual(vat.speedPercent(), 250, "one speed II");
        helper.assertValueEqual(vat.kills(), 4, "one batch II");
        helper.succeed();
    }

    /** A vat saved before the move keeps its cards in their slots and their numbers. */
    private static void oldSave(GameTestHelper helper) {
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, RollGameTests.VAT, null);
        CompoundTag saved;
        try {
            saved = TagParser.parseTag(OLD_SAVE);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        helper.assertValueEqual(vat.speedPercent(), 100, "speed before the load");
        vat.loadWithComponents(saved, helper.getLevel().registryAccess());
        int first = GelVatBlockEntity.UPGRADE_FIRST;
        helper.assertTrue(ItemStack.matches(vat.slots().stack(first), card("s2")), "speed II");
        helper.assertTrue(ItemStack.matches(vat.slots().stack(first + 1), card("b3")), "batch III");
        helper.assertTrue(vat.slots().stack(first + 2).isEmpty(), "the empty slot");
        helper.assertTrue(ItemStack.matches(vat.slots().stack(first + 3), card("p1")), "player-kill");
        helper.assertValueEqual(vat.speedPercent(), 250, "speed");
        helper.assertValueEqual(vat.kills(), 8, "kills");
        helper.assertValueEqual(vat.playerKillPercent(), 2, "player-kill chance");
        List<Component> lines = new ArrayList<>();
        TooltipBuilder tooltip = Tooltips.builder();
        vat.upgrades().appendTotals(tooltip);
        tooltip.appendTo(lines::add);
        helper.assertValueEqual(lines.size(), 3, "a total line per kind");
        String[] keys = {"speed", "batch", "player_kill"};
        String[] values = {"2.5", "8", "2"};
        for (int i = 0; i < keys.length; i++) {
            TranslatableContents line = (TranslatableContents) lines.get(i).getContents();
            helper.assertValueEqual(line.getKey(), "tooltip.maxtech_farms.vat_upgrade." + keys[i], "line " + i);
            helper.assertValueEqual(String.valueOf(line.getArgs()[0]), values[i], "total " + i);
        }
        helper.succeed();
    }
}
