package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.lab.DropSummary;
import dev.silencebound.maxtech.farms.lab.MobDrops;
import dev.silencebound.maxtech.farms.lab.SuccessCurve;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.mineral.MineralCulture;
import dev.silencebound.maxtech.farms.mineral.MineralCultures;
import dev.silencebound.maxtech.farms.mineral.MineralOutput;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.research.FarmsGates;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.DangerClasses;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.specimen.SpecimenTooltip;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.research.UnlockSnapshot;
import dev.silencebound.maxtech.lib.api.research.UnlockSnapshots;
import dev.silencebound.maxtech.lib.api.text.TooltipBuilder;
import dev.silencebound.maxtech.lib.api.text.TooltipLayout;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/**
 * The tooltip rows fed by server data and research: a mob's drop summary matches its loot table and reaches the
 * specimen card over the wire as "Per cycle" drop rows; a locked upgrade card and a specimen above the team's research
 * get a crossed requirement under their header, and none once the client's research snapshot has the entry.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class TooltipCheckGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private static final ResourceLocation COW = ResourceLocation.withDefaultNamespace("cow");
    private static final ResourceLocation IRON_GOLEM = ResourceLocation.withDefaultNamespace("iron_golem");
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.of("vat_drop_summary_cow",
            TooltipCheckGameTests::cowSummary, "vat_drop_summary_reaches_tooltip",
            TooltipCheckGameTests::reachesTooltip, "vat_mineral_outputs_reach_tooltip",
            TooltipCheckGameTests::mineralOutputs, "research_locked_card_tooltip", TooltipCheckGameTests::lockedCard,
            "research_specimen_needs_class", TooltipCheckGameTests::specimenNeedsClass,
            "research_locked_card_names_both_tabs", TooltipCheckGameTests::lockedCardBothTabs);

    private TooltipCheckGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Consumer<GameTestHelper>> test : TESTS.entrySet()) {
            event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), test::getValue);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        // With the class IV cut at 125, an iron golem (130) is class IV; one batch, as the snapshots are shared.
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("tooltip_checks"),
                new FarmsConfigEnvironment("tooltip_checks", "research.mode;danger.classIVScore", "tree;125"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 20, 0, true)));
        }
    }

    /** The cow's vanilla table: leather 1 to 2 in two kills of three and beef 1 to 3 every kill. */
    private static void cowSummary(GameTestHelper helper) {
        helper.assertValueEqual(MobDrops.drops(helper.getLevel(), EntityType.COW),
                List.of(new DropSummary.Drop("minecraft:leather", 1, 2, 1F - 1F / 3F),
                        new DropSummary.Drop("minecraft:beef", 1, 3, 1F)),
                "the cow's drops");
        helper.assertTrue(
                MobDrops.payload(helper.getLevel()).mobs()
                        .contains(new MobDrops.Mob(COW,
                                List.of(new DropSummary.Drop("minecraft:leather", 1, 2, 1F - 1F / 3F),
                                        new DropSummary.Drop("minecraft:beef", 1, 3, 1F)))),
                "the cow in the server's summary");
        helper.succeed();
    }

    /** The server's summary, written and read as on the wire, gives the cow card its "Per cycle" drop rows. */
    private static void reachesTooltip(GameTestHelper helper) {
        ByteBuf buffer = Unpooled.buffer();
        MobDrops.Payload.STREAM_CODEC.encode(buffer, MobDrops.payload(helper.getLevel()));
        MobDrops.Payload received = MobDrops.Payload.STREAM_CODEC.decode(buffer);
        buffer.release();
        MobDrops.accept(received);
        try {
            Specimen cow = new Specimen(SpecimenKind.MOB, COW, 3, 4, 2, 5,
                    EnumSet.noneOf(dev.silencebound.maxtech.farms.specimen.SpecimenTrait.class), 0, 0);
            List<TooltipLayout.Row> rows = SpecimenItem.tooltip(cow, SpecimenItem.of(cow), access(helper)).build()
                    .rows(0);
            int heading = -1;
            List<TooltipLayout.Drop> drops = new ArrayList<>();
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i) instanceof TooltipLayout.Heading h && key(h.text(), SpecimenTooltip.PER_CYCLE_KEY)) {
                    heading = i;
                } else if (rows.get(i) instanceof TooltipLayout.Drop drop) {
                    helper.assertTrue(heading >= 0 && heading < i, "drops under the Per cycle header");
                    drops.add(drop);
                }
            }
            helper.assertValueEqual(drops.size(), 2, "drop rows");
            helper.assertTrue(drops.get(0).icon() != null && drops.get(0).icon().is(Items.LEATHER), "leather first");
            helper.assertValueEqual(range(drops.get(0).amount()), List.<Object>of(1, 2), "leather amount");
            helper.assertValueEqual(drops.get(0).share(), (double) (1F - 1F / 3F), "leather two kills in three");
            helper.assertValueEqual(drops.get(1).share(), 1.0, "beef every kill");
            helper.assertTrue(drops.get(1).icon() != null && drops.get(1).icon().is(Items.BEEF), "beef second");
            helper.assertValueEqual(range(drops.get(1).amount()), List.<Object>of(1, 3), "beef amount");
        } finally {
            MobDrops.forget();
        }
        helper.succeed();
    }

    /**
     * Each mineral culture's outputs, as the server sends them, are the "Per cycle" drop rows of its specimen card, in
     * the table's order with its item, amount and chance.
     */
    private static void mineralOutputs(GameTestHelper helper) {
        ByteBuf buffer = Unpooled.buffer();
        MobDrops.Payload.STREAM_CODEC.encode(buffer, MobDrops.payload(helper.getLevel()));
        MobDrops.Payload received = MobDrops.Payload.STREAM_CODEC.decode(buffer);
        buffer.release();
        MobDrops.accept(received);
        try {
            for (MineralBed bed : MineralBed.values()) {
                ResourceLocation id = BedContent.specimen(bed).id();
                MineralCulture culture = java.util.Objects.requireNonNull(MineralCultures.get(id), bed.name());
                Specimen specimen = Specimen.fresh(SpecimenKind.MINERAL, id);
                List<TooltipLayout.Row> rows = SpecimenItem.tooltip(specimen, SpecimenItem.of(specimen), access(helper))
                        .build().rows(0);
                List<TooltipLayout.Drop> drops = new ArrayList<>();
                for (TooltipLayout.Row row : rows) {
                    if (row instanceof TooltipLayout.Drop drop) {
                        drops.add(drop);
                    }
                }
                helper.assertValueEqual(drops.size(), culture.outputs().size(), bed + " drop rows");
                for (int i = 0; i < drops.size(); i++) {
                    MineralOutput output = culture.outputs().get(i);
                    ItemStack icon = drops.get(i).icon();
                    helper.assertTrue(icon != null && icon.is(java.util.Objects.requireNonNull(output.resolve())),
                            bed + " output " + i + " is " + output.item());
                    helper.assertValueEqual(drops.get(i).share(),
                            (double) (output.chance() / (float) SuccessCurve.CERTAIN), bed + " chance " + i);
                    if (output.max() > output.min()) {
                        helper.assertValueEqual(range(drops.get(i).amount()),
                                List.<Object>of(output.min(), output.max()), bed + " amount " + i);
                    }
                }
            }
        } finally {
            MobDrops.forget();
        }
        helper.succeed();
    }

    /** A batch I card is locked with a crossed "Needs research" line until the snapshot has its entries. */
    private static void lockedCard(GameTestHelper helper) {
        VatUpgradeItem card = (VatUpgradeItem) FarmsContent.vatUpgrade(VatUpgradeItem.Kind.BATCH, 1).get();
        ResourceLocation unlock = java.util.Objects.requireNonNull(FarmsGates.ofCard(VatUpgradeItem.Kind.BATCH, 1))
                .unlock();
        try {
            snapshot(helper, null);
            TooltipLayout.Check check = onlyCheck(helper, card.tooltip(access(helper)).build().rows(0),
                    VatUpgradeItem.LOCKED_KEY);
            helper.assertFalse(check.met(), "crossed");
            helper.assertTrue(key(check.text(), VatUpgradeItem.NEEDS_RESEARCH_KEY), "needs research line");
            snapshotAll(helper, List.of(unlock,
                    java.util.Objects.requireNonNull(FarmsGates.ofMineralCard(VatUpgradeItem.Kind.BATCH, 1)).unlock(),
                    java.util.Objects.requireNonNull(FarmsGates.ofCropCard(VatUpgradeItem.Kind.BATCH, 1)).unlock()));
            helper.assertValueEqual(checks(card.tooltip(access(helper)).build().rows(0)), 0, "researched: no line");
            helper.assertValueEqual(checks(card.tooltip(null).build().rows(0)), 0, "server side: no line");
        } finally {
            UnlockSnapshots.clear();
        }
        helper.succeed();
    }

    /**
     * A speed III card names the cell each vat kind still needs, with its tab: both while neither is researched, the
     * Minerals one once the Mobs one is, none once both are.
     */
    private static void lockedCardBothTabs(GameTestHelper helper) {
        VatUpgradeItem card = (VatUpgradeItem) FarmsContent.vatUpgrade(VatUpgradeItem.Kind.SPEED, 3).get();
        ResourceLocation mobs = java.util.Objects.requireNonNull(FarmsGates.ofCard(VatUpgradeItem.Kind.SPEED, 3))
                .unlock();
        ResourceLocation minerals = java.util.Objects
                .requireNonNull(FarmsGates.ofMineralCard(VatUpgradeItem.Kind.SPEED, 3)).unlock();
        ResourceLocation crops = java.util.Objects.requireNonNull(FarmsGates.ofCropCard(VatUpgradeItem.Kind.SPEED, 3))
                .unlock();
        try {
            snapshotAll(helper, List.of());
            helper.assertValueEqual(cellsNamed(helper, card),
                    List.of("research.maxtech_farms.mobs/speed_2", "gui.maxtech_farms.research.tab.mobs",
                            "research.maxtech_farms.minerals/speed_2", "gui.maxtech_farms.research.tab.minerals",
                            "research.maxtech_farms.crops/speed_2", "gui.maxtech_farms.research.tab.crops"),
                    "every tab's cell");
            snapshotAll(helper, List.of(mobs));
            helper.assertValueEqual(cellsNamed(helper, card),
                    List.of("research.maxtech_farms.minerals/speed_2", "gui.maxtech_farms.research.tab.minerals",
                            "research.maxtech_farms.crops/speed_2", "gui.maxtech_farms.research.tab.crops"),
                    "the Minerals and Crops cells");
            snapshotAll(helper, List.of(mobs, minerals));
            helper.assertValueEqual(cellsNamed(helper, card),
                    List.of("research.maxtech_farms.crops/speed_2", "gui.maxtech_farms.research.tab.crops"),
                    "only the Crops cell");
            snapshotAll(helper, List.of(mobs, minerals, crops));
            helper.assertValueEqual(checks(card.tooltip(access(helper)).build().rows(0)), 0, "all: no line");
        } finally {
            UnlockSnapshots.clear();
        }
        helper.succeed();
    }

    /** The entry and tab name keys in the card's "Needs research" line, in order. */
    private static List<String> cellsNamed(GameTestHelper helper, VatUpgradeItem card) {
        TooltipLayout.Check check = onlyCheck(helper, card.tooltip(access(helper)).build().rows(0),
                VatUpgradeItem.LOCKED_KEY);
        helper.assertTrue(key(check.text(), VatUpgradeItem.NEEDS_RESEARCH_KEY), "needs research line");
        List<String> keys = new java.util.ArrayList<>();
        collectNames(check.text(), keys);
        return keys;
    }

    private static void collectNames(Component text, List<String> keys) {
        if (text.getContents() instanceof TranslatableContents contents) {
            String key = contents.getKey();
            if (key.startsWith("research.") || key.startsWith("gui.maxtech_farms.research.tab.")) {
                keys.add(key);
            }
            for (Object arg : contents.getArgs()) {
                if (arg instanceof Component component) {
                    collectNames(component, keys);
                }
            }
        }
    }

    /** An iron golem (class IV here) specimen gets "Needs: Class IV researched" until the class is researched. */
    private static void specimenNeedsClass(GameTestHelper helper) {
        helper.assertValueEqual(DangerClasses.of(IRON_GOLEM), java.util.Optional.of(DangerClass.IV), "class IV");
        Specimen golem = new Specimen(SpecimenKind.MOB, IRON_GOLEM, 3, 4, 2, 5,
                EnumSet.noneOf(dev.silencebound.maxtech.farms.specimen.SpecimenTrait.class), 0, 0);
        ResourceLocation unlock = java.util.Objects.requireNonNull(FarmsGates.ofClass(DangerClass.IV)).unlock();
        try {
            snapshot(helper, null);
            TooltipLayout.Check check = onlyCheck(helper,
                    SpecimenItem.tooltip(golem, SpecimenItem.of(golem), access(helper)).build().rows(0),
                    SpecimenTooltip.NEEDS_KEY);
            helper.assertFalse(check.met(), "crossed");
            helper.assertTrue(key(check.text(), SpecimenTooltip.CLASS_RESEARCHED_KEY), "class researched line");
            snapshot(helper, unlock);
            helper.assertValueEqual(
                    checks(SpecimenItem.tooltip(golem, SpecimenItem.of(golem), access(helper)).build().rows(0)), 0,
                    "researched: no Needs");
        } finally {
            UnlockSnapshots.clear();
        }
        helper.succeed();
    }

    private static RegistryAccess access(GameTestHelper helper) {
        return helper.getLevel().registryAccess();
    }

    /** Gives the client side a snapshot of Farms' tree with only {@code unlock}'s granting entries completed. */
    private static void snapshot(GameTestHelper helper, @Nullable ResourceLocation unlock) {
        snapshotAll(helper, unlock == null ? List.of() : List.of(unlock));
    }

    /** A client snapshot in which exactly the entries granting {@code unlocks} are complete. */
    private static void snapshotAll(GameTestHelper helper, List<ResourceLocation> unlocks) {
        ResearchTree index = FarmsResearch.TREE.index(access(helper));
        BitSet bits = new BitSet();
        for (ResourceLocation unlock : unlocks) {
            int before = bits.cardinality();
            for (ResearchTree.Entry entry : index.granting(unlock)) {
                bits.set(entry.index());
            }
            helper.assertTrue(bits.cardinality() > before, unlock + " is granted by an entry");
        }
        UnlockSnapshots.accept(new UnlockSnapshot(FarmsResearch.TREE.id(), true, index.entries().size(), bits),
                access(helper));
    }

    /** The one check row, which must sit under a header of {@code headerKey}. */
    private static TooltipLayout.Check onlyCheck(GameTestHelper helper, List<TooltipLayout.Row> rows,
            String headerKey) {
        TooltipLayout.@Nullable Check found = null;
        boolean header = false;
        for (TooltipLayout.Row row : rows) {
            if (row instanceof TooltipLayout.Heading h && key(h.text(), headerKey)) {
                header = true;
            } else if (row instanceof TooltipLayout.Check check) {
                helper.assertTrue(header && found == null, "one check, under its header");
                found = check;
            }
        }
        if (found == null) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("no check row");
        }
        return found;
    }

    private static int checks(List<TooltipLayout.Row> rows) {
        int count = 0;
        for (TooltipLayout.Row row : rows) {
            if (row instanceof TooltipLayout.Check) {
                count++;
            }
        }
        return count;
    }

    /** A drop's amount range as Lib wrote it: the range key's arguments. */
    private static List<Object> range(Component amount) {
        return amount.getContents() instanceof TranslatableContents contents
                && contents.getKey().equals(TooltipBuilder.RANGE_KEY) ? List.of(contents.getArgs()) : List.of();
    }

    private static boolean key(Component text, String key) {
        return text.getContents() instanceof TranslatableContents contents && contents.getKey().equals(key);
    }
}
