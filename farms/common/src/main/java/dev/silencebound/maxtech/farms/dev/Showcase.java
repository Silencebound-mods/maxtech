package dev.silencebound.maxtech.farms.dev;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.breeding.BreedingContent;
import dev.silencebound.maxtech.farms.breeding.BridgeHalf;
import dev.silencebound.maxtech.farms.breeding.GeneBridgeBlock;
import dev.silencebound.maxtech.farms.breeding.GeneBridgeBlockEntity;
import dev.silencebound.maxtech.farms.bench.ExperimentBenchBlockEntity;
import dev.silencebound.maxtech.farms.animal.AnimalContent;
import dev.silencebound.maxtech.farms.animal.ToolCardItem;
import dev.silencebound.maxtech.farms.hub.HubStorage;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.mineral.MineralVatBlockEntity;
import dev.silencebound.maxtech.farms.mineral.MineralVatContent;
import dev.silencebound.maxtech.farms.mixer.MixerBlockEntity;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.rack.RackZones;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.rack.SoilRackControllerBlockEntity;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlock;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlockEntity;
import dev.silencebound.maxtech.farms.rack.ZoneToolBinding;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.sampler.SamplerItem;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgrades;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import dev.silencebound.maxtech.farms.stall.StallBlock;
import dev.silencebound.maxtech.farms.stall.StallBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallContent;
import dev.silencebound.maxtech.farms.stall.StallRowControllerBlockEntity;
import dev.silencebound.maxtech.farms.booster.BoosterContent;
import dev.silencebound.maxtech.farms.booster.ClimateCardItem;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.VatCage;
import dev.silencebound.maxtech.farms.vat.VatControllerBlock;
import dev.silencebound.maxtech.farms.vat.VatSize;
import dev.silencebound.maxtech.farms.vat.VatSizes;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
// PLATFORM-LEAK: NeoForge's fluid stack and content component, for a filled canister and a bucket's fluid.
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import org.jspecify.annotations.Nullable;

/**
 * Builds the dev showcase of Farms: one fenced 15 x 15 pad per {@link ShowcaseStation} on a floor it lays itself, each
 * a small lab with filled hubs and vats that run on their own, with a sign in front of every part saying what it does.
 * Dev tooling only; the NeoForge glue registers the command outside production. Everything is placed with plain
 * {@code setBlock} calls and configured through the same block-entity methods the GameTests use, so a station works
 * without a player touching it. Uses Farms' own classes and Lib's api only.
 */
public final class Showcase {
    /** Pad size along x and z. */
    public static final int PAD = 15;
    /** Distance between neighbouring pads. */
    public static final int STEP = PAD + 2;
    /** Pads in a row; the next one starts a new row to the south. */
    public static final int ROW = 3;
    /** Air cleared above the floor. */
    private static final int HEIGHT = 6;
    /** The areas of every build since the server started, per level, so {@code clear} finds them all. */
    private static final Map<ServerLevel, List<AABB>> BUILDS = Collections.synchronizedMap(new WeakHashMap<>());

    private Showcase() {
    }

    /** Forgets the builds; called by the NeoForge glue when the server stops. */
    public static void forget() {
        BUILDS.clear();
    }

    /** Lang lines for the language provider: sign texts, summaries and command messages. */
    public static Map<String, String> translations() {
        Map<String, String> out = new LinkedHashMap<>();
        for (ShowcaseStation station : ShowcaseStation.values()) {
            out.put(station.nameKey(), station.english());
            for (int line = 1; line <= 3; line++) {
                out.put(station.hintKey(line), station.hints().get(line - 1));
            }
            out.put(station.summaryKey(), station.summary());
        }
        for (ShowcaseLabel label : ShowcaseLabel.values()) {
            for (int line = 0; line < 4; line++) {
                if (!label.english(line).isEmpty()) {
                    out.put(label.key(line), label.english(line));
                }
            }
        }
        out.put(Messages.BUILT, "Built %s showcase station(s) from %s.");
        out.put(Messages.STATION, "%s: %s");
        out.put(Messages.LIST, "Showcase stations (click one to build it here):");
        out.put(Messages.CLEARED, "Removed %s showcase build(s).");
        out.put(Messages.NOTHING, "No showcase build to remove in this dimension.");
        out.put(Messages.WARNING, "Showcase: %s");
        return out;
    }

    /** Lang keys of the command's messages. */
    public static final class Messages {
        public static final String BUILT = key("built");
        public static final String STATION = key("station");
        public static final String LIST = key("list");
        public static final String CLEARED = key("cleared");
        public static final String NOTHING = key("nothing");
        public static final String WARNING = key("warning");

        private Messages() {
        }

        private static String key(String path) {
            return "commands." + MaxtechFarms.MOD_ID + ".showcase." + path;
        }
    }

    /**
     * What one build placed: the area, each station's pad corner and its lab hubs, plus anything that did not set up.
     */
    public record Build(AABB bounds, Map<ShowcaseStation, BlockPos> pads, Map<ShowcaseStation, List<BlockPos>> hubs,
            List<String> warnings) {
    }

    /**
     * Builds {@code stations} in rows of {@link #ROW} along +x, the next row {@link #STEP} blocks south, the first
     * pad's north-west corner at {@code origin} (the floor is one below). Server thread only.
     */
    public static Build build(ServerLevel level, BlockPos origin, List<ShowcaseStation> stations) {
        return build(level, origin, stations, null);
    }

    /**
     * As {@link #build(ServerLevel, BlockPos, List)}, with {@code owner} (the player who ran the command) as the owner
     * of the gel vats it builds, so they work while research is on; without one the vats have no owner and stay locked
     * for researched things. The rates stay as set, and run Normal until the owner's team has researched them.
     */
    public static Build build(ServerLevel level, BlockPos origin, List<ShowcaseStation> stations,
            @Nullable Player owner) {
        int columns = Math.min(stations.size(), ROW);
        int rows = (stations.size() + ROW - 1) / ROW;
        AABB bounds = new AABB(origin.getX(), origin.getY() - 1, origin.getZ(),
                origin.getX() + (columns - 1) * STEP + PAD, origin.getY() + HEIGHT,
                origin.getZ() + (rows - 1) * STEP + PAD);
        Map<ShowcaseStation, BlockPos> pads = new LinkedHashMap<>();
        Map<ShowcaseStation, List<BlockPos>> hubs = new LinkedHashMap<>();
        List<String> warnings = new ArrayList<>();
        for (int i = 0; i < stations.size(); i++) {
            ShowcaseStation station = stations.get(i);
            Pad pad = new Pad(level, origin.offset(i % ROW * STEP, 0, i / ROW * STEP), warnings, owner);
            pad.prepare(station);
            switch (station) {
                case LAB -> lab(pad);
                case MEDIA -> media(pad);
                case UPGRADES -> upgrades(pad);
                case DROPS -> drops(pad);
                case XP -> xp(pad);
                case SAMPLER -> sampler(pad);
                case RESEARCH -> research(pad);
                case MINERALS -> minerals(pad);
                case CROPS -> crops(pad);
                case ANIMALS -> animals(pad);
                case BREEDING -> breeding(pad);
                case BRIDGE_CELL -> bridgeCells(pad);
                case BOOSTERS -> boosters(pad);
            }
            pads.put(station, pad.origin);
            hubs.put(station, List.copyOf(pad.hubs));
        }
        List<AABB> builds = BUILDS.computeIfAbsent(level, key -> new ArrayList<>());
        builds.removeIf(bounds::equals);
        builds.add(bounds);
        return new Build(bounds, pads, hubs, warnings);
    }

    /**
     * Removes the blocks of every build in {@code level} since the server started above their floors, with the mobs and
     * items inside, without drops. Returns how many builds there were.
     */
    public static int clear(ServerLevel level) {
        List<AABB> builds = BUILDS.remove(level);
        if (builds == null) {
            return 0;
        }
        for (AABB bounds : builds) {
            clear(level, bounds);
        }
        return builds.size();
    }

    /** Removes the blocks inside {@code bounds} above its bottom layer (the floor), the mobs and the items. */
    public static void clear(ServerLevel level, AABB bounds) {
        List<AABB> builds = BUILDS.get(level);
        if (builds != null) {
            builds.removeIf(bounds::equals);
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        // Twice: lab tubes notice their neighbours leaving, then whatever they left behind goes.
        for (int pass = 0; pass < 2; pass++) {
            for (int x = (int) bounds.minX; x < (int) bounds.maxX; x++) {
                for (int z = (int) bounds.minZ; z < (int) bounds.maxZ; z++) {
                    for (int y = (int) bounds.minY + 1; y < (int) bounds.maxY; y++) {
                        pos.set(x, y, z);
                        if (level.getBlockEntity(pos) instanceof Container container) {
                            container.clearContent();
                        }
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(),
                                Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                    }
                }
            }
        }
        for (Entity entity : level.getEntities((Entity) null, bounds.inflate(1), e -> !(e instanceof Player))) {
            entity.discard();
        }
    }

    /*
     * Layout rule: players walk in from the gap in the north fence and look south. A lab runs along x on a "spine" row
     * (hub at its west end, lab tubes after it); its machines stand on the row north of the spine, touching a tube, and
     * the sign naming each stands one block further north, facing north, so it is never hidden behind its part.
     */

    private static final int WEST = 1;

    /** The lab basics station: hub, tubes, fluid port, two mixers with a chest, canisters. */
    private static void lab(Pad pad) {
        pad.lab(WEST, 5, 12, MediumTier.BASIC, 8_000);
        pad.sign(WEST, 4, ShowcaseLabel.LAB_HUB);
        pad.sign(6, 4, ShowcaseLabel.LAB_TUBES);
        pad.place(13, 5, FarmsContent.FLUID_PORT.get());
        pad.sign(13, 4, ShowcaseLabel.LAB_PORT);
        MixerBlockEntity running = pad.entity(pad.place(4, 4, FarmsContent.MIXER.get()), MixerBlockEntity.class);
        if (running != null) {
            running.water().set(FluidKey.of(net.minecraft.world.level.material.Fluids.WATER), 4_000);
            running.slots().set(MixerBlockEntity.INPUT, new ItemStack(Items.BONE_MEAL, 16));
        }
        pad.sign(4, 3, ShowcaseLabel.LAB_MIXER);
        MixerBlockEntity refusing = pad.entity(pad.place(8, 4, FarmsContent.MIXER.get()), MixerBlockEntity.class);
        if (refusing != null) {
            refusing.water().set(FluidKey.of(net.minecraft.world.level.material.Fluids.WATER), 4_000);
        }
        pad.sign(8, 3, ShowcaseLabel.LAB_REFUSE);
        pad.chest(10, 4, new ItemStack(Items.BONE_MEAL, 64), new ItemStack(Items.ROTTEN_FLESH, 64));
        pad.sign(10, 3, ShowcaseLabel.LAB_CHEST);
        ItemStack filled = new ItemStack(FarmsContent.CANISTER_SMALL.get());
        filled.set(FarmsContent.CANISTER_FLUID.get(),
                SimpleFluidContent.copyOf(new FluidStack(NutrientFluids.BASIC_SOURCE.get(), 1_000)));
        pad.chest(3, 10, new ItemStack(FarmsContent.CANISTER_SMALL.get(), 4),
                new ItemStack(FarmsContent.CANISTER_MEDIUM.get(), 2), new ItemStack(FarmsContent.CANISTER_LARGE.get()),
                filled, new ItemStack(NutrientFluids.BASIC_BUCKET.get()));
        pad.sign(3, 9, ShowcaseLabel.LAB_CANISTERS);
    }

    /**
     * Three labs, one per medium; the iron golem on basic medium is paused for its class. The basic lab's vats stand
     * north of its spine, the enriched lab's south of its own with their signs between the two spines, and the warden
     * north of the advanced lab's spine along the south fence, between the enriched vats.
     */
    private static void media(Pad pad) {
        pad.lab(WEST, 5, 12, MediumTier.BASIC, 16_000);
        pad.sign(WEST, 4, ShowcaseLabel.MEDIA_BASIC);
        pad.vat(3, 4, "cow", ShowcaseLabel.MEDIA_COW);
        pad.vat(9, 4, "iron_golem", ShowcaseLabel.MEDIA_PAUSED);
        pad.lab(WEST, 7, 12, MediumTier.ENRICHED, 16_000);
        pad.sign(WEST, 6, ShowcaseLabel.MEDIA_ENRICHED);
        pad.vatSouth(2, 8, "enderman", ShowcaseLabel.MEDIA_ENDERMAN);
        pad.vatSouth(10, 8, "iron_golem", ShowcaseLabel.MEDIA_GOLEM);
        pad.lab(WEST, 13, 8, MediumTier.ADVANCED, 16_000);
        pad.sign(WEST, 12, ShowcaseLabel.MEDIA_ADVANCED);
        pad.vat(6, 12, "warden", ShowcaseLabel.MEDIA_WARDEN);
    }

    /**
     * Vats with each card and stacked cards in the front row, the three rate modes in the back row. Chickens, whose
     * vats are one block, so eight fit on the pad; the cards work the same for any mob.
     */
    private static void upgrades(Pad pad) {
        pad.lab(WEST, 5, 13, MediumTier.BASIC, 16_000);
        pad.sign(WEST, 4, ShowcaseLabel.UP_HUB);
        pad.vat(3, 4, "chicken", ShowcaseLabel.UP_PLAIN);
        pad.vat(5, 4, "chicken", ShowcaseLabel.UP_SPEED, card(VatUpgradeItem.Kind.SPEED, 3));
        pad.vat(7, 4, "chicken", ShowcaseLabel.UP_BATCH, card(VatUpgradeItem.Kind.BATCH, 2));
        pad.vat(9, 4, "chicken", ShowcaseLabel.UP_PLAYER_KILL, card(VatUpgradeItem.Kind.PLAYER_KILL, 1));
        pad.vat(11, 4, "chicken", ShowcaseLabel.UP_STACK, card(VatUpgradeItem.Kind.SPEED, 2),
                card(VatUpgradeItem.Kind.SPEED, 2), card(VatUpgradeItem.Kind.BATCH, 1));
        pad.lab(WEST, 11, 13, MediumTier.BASIC, 16_000);
        pad.sign(WEST, 10, ShowcaseLabel.UP_RATES);
        pad.vat(4, 10, "chicken", ShowcaseLabel.UP_NORMAL).setChosenRate(RateMode.NORMAL);
        pad.vat(8, 10, "chicken", ShowcaseLabel.UP_BOOST).setChosenRate(RateMode.BOOST);
        pad.vat(12, 10, "chicken", ShowcaseLabel.UP_AUTO).setChosenRate(RateMode.AUTO);
    }

    /** One lab per vat, so each hub's output shows only that vat's drops. */
    private static void drops(Pad pad) {
        pad.lab(WEST, 4, 4, MediumTier.BASIC, 16_000);
        pad.sign(WEST, 3, ShowcaseLabel.DROPS_HUB);
        pad.vat(4, 3, "wither_skeleton", ShowcaseLabel.DROPS_PLAIN);
        pad.lab(WEST, 8, 4, MediumTier.BASIC, 16_000);
        pad.sign(WEST, 7, ShowcaseLabel.DROPS_HUB);
        pad.vat(4, 7, "wither_skeleton", ShowcaseLabel.DROPS_CARD, card(VatUpgradeItem.Kind.PLAYER_KILL, 1));
        pad.lab(WEST, 12, 4, MediumTier.BASIC, 16_000);
        pad.sign(WEST, 11, ShowcaseLabel.DROPS_HUB);
        pad.vat(4, 11, "creeper", ShowcaseLabel.DROPS_CREEPER);
    }

    /** A hub full of experience and a cow vat; a sign says whether {@code limits.xpDrops} lets the vat add to it. */
    private static void xp(Pad pad) {
        LabHubBlockEntity hub = pad.lab(4, 6, 6, MediumTier.BASIC, 16_000);
        if (hub != null) {
            hub.addXp(FarmsServerConfig.limitsXpCapacity());
        }
        pad.sign(4, 5, ShowcaseLabel.XP_HUB);
        pad.vat(6, 5, "cow", ShowcaseLabel.XP_VAT);
        pad.sign(10, 5, FarmsServerConfig.limitsXpDrops() ? ShowcaseLabel.XP_ON : ShowcaseLabel.XP_OFF);
    }

    /**
     * A small lab: hub, tube, a cow vat and an experiment bench, all owned by the player who built it. The bench's
     * Research tab shows the owner's team; {@code research.mode} is off unless the config sets it. The cow's 3x3x2 vat
     * stands north of the spine with its sign a block clear of the glass; the bench south of it, its sign behind it.
     */
    private static void research(Pad pad) {
        pad.lab(WEST, 7, 8, MediumTier.BASIC, 16_000);
        pad.sign(WEST, 6, ShowcaseLabel.RESEARCH_HUB);
        pad.vatApart(4, 6, "cow", ShowcaseLabel.RESEARCH_VAT);
        ExperimentBenchBlockEntity bench = pad.entity(pad.place(6, 8, FarmsContent.EXPERIMENT_BENCH.get()),
                ExperimentBenchBlockEntity.class);
        if (bench != null && pad.owner != null) {
            bench.setOwner(pad.owner.getUUID());
        }
        pad.sign(6, 9, ShowcaseLabel.RESEARCH_BENCH);
    }

    /**
     * A small lab on advanced medium, owned by the player who built it: a mineral vat per bed (Overworld, Nether, End)
     * and one with a crystal seed north of the lab tubes, each with a sign in front, and an experiment bench south of
     * them for the Minerals tab. Without Containment II and III the Nether and End vats wait for research.
     */
    private static void minerals(Pad pad) {
        pad.lab(WEST, 7, 12, MediumTier.ADVANCED, 16_000);
        pad.sign(WEST, 6, ShowcaseLabel.MINERALS_HUB);
        ShowcaseLabel[] labels = {ShowcaseLabel.MINERALS_OVERWORLD, ShowcaseLabel.MINERALS_NETHER,
                ShowcaseLabel.MINERALS_END};
        MineralBed[] beds = MineralBed.values();
        for (int i = 0; i < beds.length && i < labels.length; i++) {
            pad.mineralVat(3 + i * 2, 6,
                    SpecimenItem.of(Specimen.fresh(SpecimenKind.MINERAL, BedContent.specimen(beds[i]).id())),
                    labels[i]);
        }
        pad.mineralVat(3 + labels.length * 2, 6, new ItemStack(BedContent.CRYSTAL_SEED.get()),
                ShowcaseLabel.MINERALS_SEED);
        ExperimentBenchBlockEntity bench = pad.entity(pad.place(11, 8, FarmsContent.EXPERIMENT_BENCH.get()),
                ExperimentBenchBlockEntity.class);
        if (bench != null && pad.owner != null) {
            bench.setOwner(pad.owner.getUUID());
        }
        pad.sign(11, 9, ShowcaseLabel.MINERALS_BENCH);
    }

    /**
     * A lab on enriched medium owned by the player who built it, with a soil rack south of its spine: the controller
     * touches a lab tube, a front and a back row of two-layer shelf units with a one-block aisle between them, a wheat
     * zone and an oak zone on the lower shelves, own plants on three upper plots (the nether wart waits for Containment
     * II), and the rest empty for the zone tool in the chest. An experiment bench at the spine's east end for the Crops
     * tab.
     */
    private static void crops(Pad pad) {
        pad.lab(WEST, 4, 13, MediumTier.ENRICHED, 16_000);
        pad.sign(WEST, 3, ShowcaseLabel.CROPS_HUB);
        SoilRackControllerBlockEntity controller = pad.entity(pad.place(4, 5, SoilRackContent.CONTROLLER.get()),
                SoilRackControllerBlockEntity.class);
        pad.sign(5, 5, ShowcaseLabel.CROPS_CONTROLLER);
        for (int z : new int[]{CROPS_FRONT, CROPS_BACK}) {
            for (int x = CROPS_FIRST; x <= CROPS_LAST; x++) {
                pad.unit(x, 0, z);
                pad.unit(x, 2, z);
            }
        }
        pad.sign(CROPS_LAST + 1, CROPS_FRONT, ShowcaseLabel.CROPS_WHEAT);
        pad.sign(CROPS_LAST + 1, CROPS_BACK, ShowcaseLabel.CROPS_OAK);
        pad.sign(CROPS_FIRST - 1, CROPS_FRONT, ShowcaseLabel.CROPS_TOP_FRONT);
        pad.sign(CROPS_FIRST - 1, CROPS_BACK, ShowcaseLabel.CROPS_TOP_BACK);
        pad.plot(CROPS_FIRST, 2, CROPS_FRONT, SpecimenKind.CROP, Blocks.CARROTS);
        pad.plot(CROPS_FIRST + 1, 2, CROPS_FRONT, SpecimenKind.CROP, Blocks.NETHER_WART);
        pad.plot(CROPS_FIRST, 2, CROPS_BACK, SpecimenKind.SAPLING, Blocks.BIRCH_SAPLING);
        ExperimentBenchBlockEntity bench = pad.entity(pad.place(13, 5, FarmsContent.EXPERIMENT_BENCH.get()),
                ExperimentBenchBlockEntity.class);
        pad.sign(13, 6, ShowcaseLabel.CROPS_BENCH);
        if (pad.owner != null) {
            if (bench != null) {
                bench.setOwner(pad.owner.getUUID());
            }
            if (controller != null) {
                controller.setOwner(GelVat.ownedBy(pad.owner.getUUID()));
            }
        }
        if (controller == null || !controller.ensureFormed()) {
            pad.warnings.add("the soil rack did not form: "
                    + (controller == null ? "no controller" : controller.statusLine().getString()));
            return;
        }
        int wheat = pad.zone(controller, "Wheat", SpecimenKind.CROP, Blocks.WHEAT, CROPS_FRONT);
        pad.zone(controller, "Oak", SpecimenKind.SAPLING, Blocks.OAK_SAPLING, CROPS_BACK);
        ItemStack tool = new ItemStack(SoilRackContent.ZONE_TOOL.get());
        RackZones.Zone first = controller.zones().zone(wheat);
        tool.set(SoilRackContent.ZONE_TOOL_BINDING.get(), new ZoneToolBinding(pad.level.dimension(),
                controller.getBlockPos(), wheat, first == null ? "" : first.name()));
        pad.chest(12, 11, tool);
        pad.sign(12, 10, ShowcaseLabel.CROPS_TOOL);
    }

    /** The animals station's rows: stalls from {@link #ANIMALS_FIRST} to {@link #ANIMALS_LAST} along x. */
    private static final int ANIMALS_FIRST = 4;
    private static final int ANIMALS_LAST = 8;
    /**
     * The front row's stalls face south onto the aisle at z 7 and stand two long, their backs at z 5 (the horse's big
     * stall is three long, its back at z 4); the back row faces north, its backs at z 9. The controller ends the front
     * row; the signs stand behind the front row's backs.
     */
    private static final int ANIMALS_FRONT = 6;
    private static final int ANIMALS_BACK = 8;
    private static final int ANIMALS_SIGNS = 4;

    /**
     * A stall row of animals: the live render, a coloured sheep and the tool cards (FM6 item 3b), owned by the player
     * who built it, with an experiment bench for the Animals tab (FM6 item 4). Tool cards the tab has not unlocked stay
     * locked in the controller.
     */
    private static void animals(Pad pad) {
        pad.lab(WEST, 4, 3, MediumTier.ADVANCED, 16_000);
        pad.place(3, 5, LabTubes.TUBE.block().get());
        pad.sign(WEST, 3, ShowcaseLabel.ANIMALS_HUB);
        StallRowControllerBlockEntity row = pad.entity(pad.place(3, ANIMALS_FRONT, StallContent.CONTROLLER.get()),
                StallRowControllerBlockEntity.class);
        pad.sign(2, ANIMALS_FRONT, ShowcaseLabel.ANIMALS_CONTROLLER);
        EntityType<?>[] front = {EntityType.COW, EntityType.SHEEP, EntityType.CHICKEN, EntityType.HORSE, null};
        EntityType<?>[] back = {EntityType.SHEEP, EntityType.PIG, EntityType.GOAT, EntityType.MOOSHROOM, null};
        for (int i = 0; i <= ANIMALS_LAST - ANIMALS_FIRST; i++) {
            DyeColor red = i == 1 ? DyeColor.RED : null; // the front row's second stall is the sheep
            // The horse does not fit the normal stall: it stands in a big one, two wide (the next position towards the
            // end of the row stays free), three long and three tall.
            if (front[i] != null) {
                StallBlock block = EntityType.HORSE.equals(front[i])
                        ? StallContent.BIG_STALL.get()
                        : StallContent.STALL.get();
                pad.stall(block, ANIMALS_FIRST + i, ANIMALS_FRONT, Direction.SOUTH, front[i], red);
            }
            if (back[i] != null) {
                pad.stall(StallContent.STALL.get(), ANIMALS_FIRST + i, ANIMALS_BACK, Direction.NORTH, back[i], null);
            }
        }
        pad.sign(ANIMALS_FIRST, ANIMALS_SIGNS, ShowcaseLabel.ANIMALS_COW);
        pad.sign(ANIMALS_FIRST + 1, ANIMALS_SIGNS, ShowcaseLabel.ANIMALS_SHEEP);
        pad.sign(ANIMALS_FIRST + 2, ANIMALS_SIGNS, ShowcaseLabel.ANIMALS_CHICKEN);
        pad.sign(ANIMALS_FIRST + 3, ANIMALS_SIGNS - 1, ShowcaseLabel.ANIMALS_HORSE);
        pad.sign(ANIMALS_LAST + 2, ANIMALS_BACK, ShowcaseLabel.ANIMALS_BACK);
        pad.chest(12, ANIMALS_FRONT, new ItemStack(Items.BUCKET, 16), new ItemStack(Items.GLASS_BOTTLE, 16),
                new ItemStack(Items.BOWL, 16));
        pad.sign(12, ANIMALS_FRONT - 1, ShowcaseLabel.ANIMALS_CHEST);
        ExperimentBenchBlockEntity bench = pad.entity(pad.place(13, ANIMALS_FRONT, FarmsContent.EXPERIMENT_BENCH.get()),
                ExperimentBenchBlockEntity.class);
        pad.sign(13, ANIMALS_FRONT - 1, ShowcaseLabel.ANIMALS_BENCH);
        if (pad.owner != null) {
            if (bench != null) {
                bench.setOwner(pad.owner.getUUID());
            }
            if (row != null) {
                row.setOwner(GelVat.ownedBy(pad.owner.getUUID()));
            }
        }
        if (row == null || !row.ensureFormed()) {
            pad.warnings.add(
                    "the stall row did not form: " + (row == null ? "no controller" : row.statusLine().getString()));
            return;
        }
        for (ToolCardItem.Kind kind : ToolCardItem.Kind.values()) {
            if (!row.insertToolCard(new ItemStack(AnimalContent.card(kind).get()))) {
                pad.warnings.add("no room for the " + kind + " card");
            }
        }
    }

    /**
     * Two Gene Bridges on a basic lab, owned by the player who built it (FM7 item 3a): one with gel between two
     * phosphorite vats of different values and traits, one between a phosphorite and a cinderite vat, which it refuses,
     * and a chest with a gel bucket and a gel canister.
     */
    private static void breeding(Pad pad) {
        pad.lab(WEST, 7, 12, MediumTier.BASIC, 16_000);
        pad.sign(WEST, 6, ShowcaseLabel.BREEDING_HUB);
        ResourceLocation phosphorite = BedContent.specimen(MineralBed.PHOSPHORITE).id();
        pad.mineralVat(3, 6,
                SpecimenItem.of(
                        new Specimen(SpecimenKind.MINERAL, phosphorite, 2, 4, 2, 6, EnumSet.of(SpecimenTrait.LUCKY))),
                ShowcaseLabel.MINERALS_OVERWORLD);
        pad.bridge(4, 6, ShowcaseLabel.BREEDING_BRIDGE);
        pad.mineralVat(5, 6, SpecimenItem.of(new Specimen(SpecimenKind.MINERAL, phosphorite, 3, 6, 4, 2,
                EnumSet.of(SpecimenTrait.LUCKY, SpecimenTrait.FRUGAL))), ShowcaseLabel.MINERALS_OVERWORLD);
        pad.mineralVat(8, 6, SpecimenItem.of(Specimen.fresh(SpecimenKind.MINERAL, phosphorite)),
                ShowcaseLabel.MINERALS_OVERWORLD);
        pad.bridge(9, 6, ShowcaseLabel.BREEDING_REFUSED);
        pad.mineralVat(10, 6,
                SpecimenItem.of(Specimen.fresh(SpecimenKind.MINERAL, BedContent.specimen(MineralBed.CINDERITE).id())),
                ShowcaseLabel.MINERALS_NETHER);
        ItemStack canister = new ItemStack(FarmsContent.CANISTER_SMALL.get());
        canister.set(FarmsContent.CANISTER_FLUID.get(),
                SimpleFluidContent.copyOf(new FluidStack(NutrientFluids.GEL_SOURCE.get(), 1_000)));
        pad.chest(6, 10, new ItemStack(NutrientFluids.GEL_BUCKET.get()), canister);
        pad.sign(6, 9, ShowcaseLabel.BREEDING_CHEST);
    }

    /**
     * A lab on basic medium owned by the player who built it, its tubes running south along x 2 to a stall row and a
     * soil rack (FM7 item 4): two cows with a bridge cell between them, a second cell at the row's end with a plot on
     * one side only, and two wheat trays with a cell between them. Every cell holds gel and runs on the lab's MU.
     */
    private static void bridgeCells(Pad pad) {
        pad.lab(WEST, 4, 2, MediumTier.BASIC, 16_000);
        for (int z = 5; z <= CELLS_RACK_Z; z++) {
            pad.place(2, z, LabTubes.TUBE.block().get());
        }
        pad.sign(WEST, 3, ShowcaseLabel.BRIDGE_CELL_HUB);
        StallRowControllerBlockEntity row = pad.entity(pad.place(3, CELLS_ROW_Z, StallContent.CONTROLLER.get()),
                StallRowControllerBlockEntity.class);
        pad.stall(StallContent.STALL.get(), 4, CELLS_ROW_Z, Direction.SOUTH, EntityType.COW, null);
        pad.stall(StallContent.STALL.get(), 6, CELLS_ROW_Z, Direction.SOUTH, EntityType.COW, null);
        pad.cell(5, CELLS_ROW_Z, ShowcaseLabel.BRIDGE_CELL_STALLS, CELLS_ROW_Z - 2);
        pad.cell(7, CELLS_ROW_Z, ShowcaseLabel.BRIDGE_CELL_END, CELLS_ROW_Z - 1);
        SoilRackControllerBlockEntity rack = pad.entity(pad.place(3, CELLS_RACK_Z, SoilRackContent.CONTROLLER.get()),
                SoilRackControllerBlockEntity.class);
        pad.unit(4, 0, CELLS_RACK_Z);
        pad.unit(6, 0, CELLS_RACK_Z);
        pad.plot(4, 0, CELLS_RACK_Z, SpecimenKind.CROP, Blocks.WHEAT);
        pad.plot(6, 0, CELLS_RACK_Z, SpecimenKind.CROP, Blocks.WHEAT);
        pad.cell(5, CELLS_RACK_Z, ShowcaseLabel.BRIDGE_CELL_RACK, CELLS_RACK_Z - 1);
        if (pad.owner != null) {
            if (row != null) {
                row.setOwner(GelVat.ownedBy(pad.owner.getUUID()));
            }
            if (rack != null) {
                rack.setOwner(GelVat.ownedBy(pad.owner.getUUID()));
            }
        }
        if (row == null || !row.ensureFormed() || row.bridges().size() != 2) {
            pad.warnings.add("the stall row did not form with its two cells: "
                    + (row == null ? "no controller" : row.statusLine().getString()));
        }
        if (rack == null || !rack.ensureFormed() || rack.bridges().size() != 1) {
            pad.warnings.add("the soil rack did not form with its cell: "
                    + (rack == null ? "no controller" : rack.statusLine().getString()));
        }
    }

    /** The bridge cell station's stall row and soil rack, along x from the controller at x 3. */
    private static final int CELLS_ROW_Z = 6;
    private static final int CELLS_RACK_Z = 11;

    /**
     * Creeper vats without a catalyst, with catalyst I and with III (discs need a skeleton's kill), a creeper vat with
     * a desert climate card, and a chest of blank and recorded climate cards and catalysts.
     */
    private static void boosters(Pad pad) {
        pad.lab(WEST, 4, 8, MediumTier.BASIC, 16_000);
        pad.sign(WEST, 3, ShowcaseLabel.DROPS_HUB);
        pad.vat(4, 3, "creeper", ShowcaseLabel.BOOSTERS_NONE);
        pad.vat(8, 3, "creeper", ShowcaseLabel.BOOSTERS_I).slots().set(GelVat.CATALYST,
                new ItemStack(BoosterContent.CATALYST_I.get()));
        pad.lab(WEST, 9, 8, MediumTier.BASIC, 16_000);
        pad.sign(WEST, 8, ShowcaseLabel.DROPS_HUB);
        pad.vat(4, 8, "creeper", ShowcaseLabel.BOOSTERS_III).slots().set(GelVat.CATALYST,
                new ItemStack(BoosterContent.CATALYST_III.get()));
        pad.vat(8, 8, "creeper", ShowcaseLabel.BOOSTERS_CLIMATE).slots().set(GelVat.CLIMATE,
                ClimateCardItem.recorded(climate("is_desert")));
        pad.chest(6, 12, new ItemStack(BoosterContent.CLIMATE_CARD.get(), 8),
                ClimateCardItem.recorded(climate("is_plains")), ClimateCardItem.recorded(climate("is_desert")),
                ClimateCardItem.recorded(climate("is_nether")), ClimateCardItem.recorded(climate("is_ocean")),
                new ItemStack(BoosterContent.CATALYST_I.get()), new ItemStack(BoosterContent.CATALYST_II.get()),
                new ItemStack(BoosterContent.CATALYST_III.get()));
        pad.sign(6, 11, ShowcaseLabel.BOOSTERS_CHEST);
    }

    /** The common biome tag {@code c:<path>}. */
    private static TagKey<Biome> climate(String path) {
        return TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("c", path));
    }

    /** The crops station's rack: shelf rows along x from {@link #CROPS_FIRST} to {@link #CROPS_LAST}. */
    private static final int CROPS_FIRST = 4;
    private static final int CROPS_LAST = 10;
    /** The front row touches the controller; the back row stands across a one-block aisle. */
    private static final int CROPS_FRONT = 6;
    private static final int CROPS_BACK = 8;

    /** A chest with the sampler, vials and upgrades, a hub charging a sampler, and mobs to scan. */
    private static void sampler(Pad pad) {
        ItemStack upgraded = new ItemStack(FarmsContent.SAMPLER.get());
        SamplerUpgrades.setTier(upgraded, SamplerUpgrades.Kind.RANGE, SamplerUpgrades.MAX_TIER);
        SamplerUpgrades.setTier(upgraded, SamplerUpgrades.Kind.SPEED, SamplerUpgrades.MAX_TIER);
        SamplerUpgrades.setTier(upgraded, SamplerUpgrades.Kind.MINERAL, 1);
        ItemStack empty = new ItemStack(FarmsContent.SAMPLER.get());
        SamplerItem.setCharge(empty, 0);
        List<ItemStack> contents = new ArrayList<>(List.of(new ItemStack(FarmsContent.SAMPLER.get()), upgraded, empty,
                new ItemStack(FarmsContent.VIAL.get(), 16)));
        for (SamplerUpgrades.Kind kind : SamplerUpgrades.Kind.values()) {
            for (int tier = 1; tier <= kind.maxTier(); tier++) {
                contents.add(new ItemStack(FarmsContent.upgrade(kind, tier).get()));
            }
        }
        pad.chest(3, 4, contents.toArray(new ItemStack[0]));
        pad.sign(3, 3, ShowcaseLabel.SAMPLER_CHEST);
        LabHubBlockEntity hub = pad.lab(10, 4, 10, MediumTier.BASIC, 0);
        if (hub != null) {
            ItemStack charging = new ItemStack(FarmsContent.SAMPLER.get());
            SamplerItem.setCharge(charging, SamplerItem.capacity() / 4);
            hub.storage().slots().set(HubStorage.SAMPLER, charging);
        }
        pad.sign(10, 3, ShowcaseLabel.SAMPLER_HUB);
        pad.mob(3, 9, EntityType.COW, ShowcaseLabel.SAMPLER_COW);
        pad.mob(5, 9, EntityType.ENDERMAN, ShowcaseLabel.SAMPLER_ENDERMAN);
        pad.mob(7, 9, EntityType.IRON_GOLEM, ShowcaseLabel.SAMPLER_GOLEM);
        pad.mob(9, 9, EntityType.WARDEN, ShowcaseLabel.SAMPLER_WARDEN);
        pad.mob(11, 9, EntityType.ARMOR_STAND, ShowcaseLabel.SAMPLER_STAND);
        // One living mineral specimen per bed on its ore, for the mineral upgrade.
        int x = 4;
        for (MineralBed bed : MineralBed.values()) {
            BlockPos ore = pad.place(x, 12, bed.oreBlock());
            pad.level.setBlockAndUpdate(ore.above(), BedContent.specimen(bed).get().defaultBlockState());
            x += 2;
        }
        pad.sign(10, 12, ShowcaseLabel.SAMPLER_BEDS);
    }

    private static ItemStack card(VatUpgradeItem.Kind kind, int tier) {
        return new ItemStack(FarmsContent.vatUpgrade(kind, tier).get());
    }

    /** One pad being built: local coordinates are relative to its north-west corner, y 0 is the first air layer. */
    private static final class Pad {
        final ServerLevel level;
        final BlockPos origin;
        final List<String> warnings;
        final List<BlockPos> hubs = new ArrayList<>();
        final @Nullable Player owner;

        Pad(ServerLevel level, BlockPos origin, List<String> warnings, @Nullable Player owner) {
            this.level = level;
            this.origin = origin;
            this.warnings = warnings;
            this.owner = owner;
        }

        BlockPos pos(int x, int y, int z) {
            return origin.offset(x, y, z);
        }

        /** Floor, air, a fence with a gap at the middle of the north side, and the station's sign. */
        void prepare(ShowcaseStation station) {
            for (int x = 0; x < PAD; x++) {
                for (int z = 0; z < PAD; z++) {
                    level.setBlock(pos(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_ALL);
                    for (int y = 0; y < HEIGHT; y++) {
                        level.setBlock(pos(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                    boolean edge = x == 0 || z == 0 || x == PAD - 1 || z == PAD - 1;
                    if (edge && !(z == 0 && x == PAD / 2)) {
                        level.setBlock(pos(x, 0, z), Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_ALL);
                    }
                }
            }
            // Fences placed without neighbour shapes: let each one connect to the next.
            for (int x = 0; x < PAD; x++) {
                for (int z = 0; z < PAD; z++) {
                    BlockPos pos = pos(x, 0, z);
                    BlockState state = level.getBlockState(pos);
                    if (state.is(Blocks.OAK_FENCE)) {
                        level.setBlock(pos, Block.updateFromNeighbourShapes(state, level, pos), Block.UPDATE_CLIENTS);
                    }
                }
            }
            sign(PAD / 2 - 1, 1, Component.translatable(station.nameKey()), Component.translatable(station.hintKey(1)),
                    Component.translatable(station.hintKey(2)), Component.translatable(station.hintKey(3)));
        }

        BlockPos place(int x, int z, Block block) {
            BlockPos pos = pos(x, 0, z);
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            return pos;
        }

        <T> @Nullable T entity(BlockPos pos, Class<T> type) {
            BlockEntity entity = level.getBlockEntity(pos);
            if (type.isInstance(entity)) {
                return type.cast(entity);
            }
            warnings.add("no " + type.getSimpleName() + " at " + pos.toShortString());
            return null;
        }

        /** A sign on the floor at ({@code x}, {@code z}) with {@code label}'s lines, facing north. */
        void sign(int x, int z, ShowcaseLabel label) {
            Component[] lines = new Component[4];
            for (int line = 0; line < 4; line++) {
                lines[line] = label.english(line).isEmpty()
                        ? Component.empty()
                        : Component.translatable(label.key(line));
            }
            sign(x, z, lines[0], lines[1], lines[2], lines[3]);
        }

        /** A waxed standing sign on the floor with four lines, facing north towards a player walking up to the gap. */
        void sign(int x, int z, Component line1, Component line2, Component line3, Component line4) {
            BlockPos pos = pos(x, 0, z);
            if (!level.getBlockState(pos).isAir()) {
                warnings.add("sign over " + level.getBlockState(pos).getBlock() + " at " + pos.toShortString());
            }
            level.setBlock(pos, Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, 8),
                    Block.UPDATE_ALL);
            if (level.getBlockEntity(pos) instanceof SignBlockEntity sign) {
                sign.setText(new SignText().setMessage(0, line1).setMessage(1, line2).setMessage(2, line3).setMessage(3,
                        line4), true);
                sign.setWaxed(true);
            } else {
                warnings.add("no sign at " + pos.toShortString());
            }
        }

        /**
         * A lab along x at {@code z}: a hub at {@code hubX} holding {@code mb} of {@code medium} and a full MU store
         * with a little fuel, and lab tubes from the hub to {@code endX}. Returns the hub.
         */
        @Nullable
        LabHubBlockEntity lab(int hubX, int z, int endX, MediumTier medium, long mb) {
            BlockPos hubPos = place(hubX, z, FarmsContent.LAB_HUB.get());
            for (int x = hubX + 1; x <= endX; x++) {
                place(x, z, LabTubes.TUBE.block().get());
            }
            hubs.add(hubPos);
            LabHubBlockEntity hub = entity(hubPos, LabHubBlockEntity.class);
            if (hub != null) {
                if (mb > 0) {
                    hub.storage().tank().set(FluidKey.of(NutrientFluids.of(medium).source().get()),
                            Math.min(mb, hub.storage().tank().capacity()));
                }
                hub.energy().setStored(hub.energy().capacity());
                hub.storage().slots().set(HubStorage.FUEL, new ItemStack(Items.COAL, 16));
            }
            return hub;
        }

        /**
         * A gel vat whose cage stands at ({@code x}, {@code z}) and grows up, east and north to the size of the vanilla
         * mob {@code mob}, holding a fresh specimen of it and {@code cards} in its upgrade slots, with {@code label} on
         * a sign north of the cage, in front of its middle. Returns it, or a detached stand-in when it did not form.
         */
        GelVat vat(int x, int z, String mob, ShowcaseLabel label, ItemStack... cards) {
            return vat(x, z, false, 0, mob, label, cards);
        }

        /** {@link #vat} with its sign a block clear of the cage, so it does not cover the mob behind the glass. */
        GelVat vatApart(int x, int z, String mob, ShowcaseLabel label, ItemStack... cards) {
            return vat(x, z, false, 1, mob, label, cards);
        }

        /**
         * {@link #vat} growing south from ({@code x}, {@code z}), behind the lab spine north of it; the sign stands
         * north of that spine, in front of the cage's middle.
         */
        GelVat vatSouth(int x, int z, String mob, ShowcaseLabel label, ItemStack... cards) {
            return vat(x, z, true, 0, mob, label, cards);
        }

        private GelVat vat(int x, int z, boolean south, int signGap, String mob, ShowcaseLabel label,
                ItemStack... cards) {
            ResourceLocation id = ResourceLocation.withDefaultNamespace(mob);
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(id);
            Specimen specimen = Specimen.fresh(SpecimenKind.MOB, id);
            float[] hitbox = VatSizes.hitbox(specimen, type);
            VatSize size = VatSize.of(hitbox[0], hitbox[1]);
            int dz = south ? 1 : -1;
            // The controller sits at the lower centre of the north side, where the sign is, facing it.
            int frontZ = south ? 0 : size.width() - 1;
            for (int dy = 0; dy < size.height(); dy++) {
                for (int dx = 0; dx < size.width(); dx++) {
                    for (int d = 0; d < size.width(); d++) {
                        BlockPos at = pos(x + dx, dy, z + d * dz);
                        if (!level.getBlockState(at).isAir()) {
                            warnings.add(
                                    "cage over " + level.getBlockState(at).getBlock() + " at " + at.toShortString());
                        }
                        boolean controller = dy == 0 && dx == size.width() / 2 && d == frontZ;
                        level.setBlockAndUpdate(at,
                                controller
                                        ? FarmsContent.VAT_CONTROLLER.get().defaultBlockState()
                                                .setValue(VatControllerBlock.FACING, Direction.NORTH)
                                        : FarmsContent.VAT_CAGE.get().defaultBlockState());
                    }
                }
            }
            sign(x + size.width() / 2, south ? z - 2 : z - size.width() - signGap, label);
            GelVat vat = VatCage.vatAt(level, pos(x, 0, z)).orElse(null);
            if (vat == null) {
                warnings.add("no gel vat at " + pos(x, 0, z).toShortString());
                return new GelVat();
            }
            if (owner != null) {
                vat.setOwner(GelVat.ownedBy(owner.getUUID()));
            }
            vat.setSpecimen(SpecimenItem.of(specimen));
            for (int i = 0; i < cards.length; i++) {
                vat.slots().set(GelVat.UPGRADE_FIRST + i, cards[i]);
            }
            return vat;
        }

        /**
         * A mineral vat at ({@code x}, {@code z}) holding {@code culture}, owned by the builder, a sign north of it.
         */
        void mineralVat(int x, int z, ItemStack culture, ShowcaseLabel label) {
            MineralVatBlockEntity vat = entity(place(x, z, MineralVatContent.MINERAL_VAT.get()),
                    MineralVatBlockEntity.class);
            if (vat != null) {
                if (owner != null) {
                    vat.setOwner(GelVat.ownedBy(owner.getUUID()));
                }
                vat.setSpecimen(culture);
            }
            sign(x, z - 1, label);
        }

        /** A Gene Bridge at ({@code x}, {@code z}) with 1000 mB of gel, owned by the builder, a sign north of it. */
        void bridge(int x, int z, ShowcaseLabel label) {
            GeneBridgeBlockEntity bridge = entity(place(x, z, BreedingContent.GENE_BRIDGE.get()),
                    GeneBridgeBlockEntity.class);
            if (bridge != null) {
                if (owner != null) {
                    bridge.setOwner(GelVat.ownedBy(owner.getUUID()));
                }
                bridge.gel().set(FluidKey.of(NutrientFluids.GEL_SOURCE.get()), 1_000);
            }
            sign(x, z - 1, label);
        }

        /**
         * A Gene Bridge cell (two blocks tall) at ({@code x}, {@code z}) with 1000 mB of gel, owned by the builder,
         * with {@code label} on a sign at {@code signZ}.
         */
        void cell(int x, int z, ShowcaseLabel label, int signZ) {
            BlockPos at = pos(x, 0, z);
            BlockState lower = BreedingContent.GENE_BRIDGE.get().defaultBlockState().setValue(GeneBridgeBlock.HALF,
                    BridgeHalf.LOWER);
            level.setBlockAndUpdate(at, lower);
            GeneBridgeBlock.placeTop(level, at, lower);
            GeneBridgeBlockEntity bridge = entity(at, GeneBridgeBlockEntity.class);
            if (bridge != null) {
                if (owner != null) {
                    bridge.setOwner(GelVat.ownedBy(owner.getUUID()));
                }
                bridge.gel().set(FluidKey.of(NutrientFluids.GEL_SOURCE.get()), 1_000);
            }
            sign(x, signZ, label);
        }

        /** A soil tray shelf unit with its tray at ({@code x}, {@code y}, {@code z}) and its frame above. */
        void unit(int x, int y, int z) {
            BlockPos at = pos(x, y, z);
            level.setBlockAndUpdate(at, SoilRackContent.SOIL_TRAY.get().defaultBlockState());
            SoilTrayBlock.placeFrame(level, at, level.getBlockState(at));
        }

        /** Gives the tray at ({@code x}, {@code y}, {@code z}) its own fresh specimen of {@code plant}. */
        void plot(int x, int y, int z, SpecimenKind kind, Block plant) {
            SoilTrayBlockEntity tray = entity(pos(x, y, z), SoilTrayBlockEntity.class);
            if (tray != null) {
                tray.setSpecimen(SpecimenItem.of(Specimen.fresh(kind, BuiltInRegistries.BLOCK.getKey(plant))));
            }
        }

        /**
         * A zone of {@code rack} named {@code name} growing {@code plant}, holding the lower trays of the shelf row at
         * {@code z}; returns its id.
         */
        int zone(SoilRackControllerBlockEntity rack, String name, SpecimenKind kind, Block plant, int z) {
            int id = rack.createZone(name);
            if (id == RackZones.NONE) {
                warnings.add("no zone " + name);
                return id;
            }
            rack.zones().swapSpecimen(id, SpecimenItem.of(Specimen.fresh(kind, BuiltInRegistries.BLOCK.getKey(plant))));
            for (int x = CROPS_FIRST; x <= CROPS_LAST; x++) {
                if (!rack.assignZone(pos(x, 0, z), id)) {
                    warnings.add("plot " + pos(x, 0, z).toShortString() + " not in zone " + name);
                }
            }
            return id;
        }

        /**
         * A stall of {@code block} (the normal or the big one) at ({@code x}, {@code z}) open towards {@code open},
         * holding a fresh {@code animal} (none if null).
         */
        void stall(StallBlock block, int x, int z, Direction open, @Nullable EntityType<?> animal,
                @Nullable DyeColor colour) {
            BlockPos at = pos(x, 0, z);
            level.setBlockAndUpdate(at, block.defaultBlockState().setValue(StallBlock.FACING, open));
            StallBlock.placeRest(level, at, level.getBlockState(at));
            StallBlockEntity stall = entity(at, StallBlockEntity.class);
            if (animal != null && !block.size().accepts(animal)) {
                warnings.add(
                        "a " + block.size() + " stall refuses the " + BuiltInRegistries.ENTITY_TYPE.getKey(animal));
            }
            if (stall != null && animal != null) {
                Specimen specimen = Specimen.fresh(SpecimenKind.ANIMAL, BuiltInRegistries.ENTITY_TYPE.getKey(animal))
                        .withColour(colour);
                stall.setSpecimen(SpecimenItem.of(specimen));
            }
        }

        void chest(int x, int z, ItemStack... stacks) {
            ChestBlockEntity chest = entity(place(x, z, Blocks.CHEST), ChestBlockEntity.class);
            for (int i = 0; chest != null && i < stacks.length; i++) {
                chest.setItem(i, stacks[i]);
            }
        }

        /** A mob that stands still where it was placed, with {@code label} on a sign in front of it. */
        void mob(int x, int z, EntityType<?> type, ShowcaseLabel label) {
            Entity entity = type.create(level);
            if (entity == null) {
                warnings.add("no " + type.getDescriptionId());
                return;
            }
            BlockPos pos = pos(x, 0, z);
            entity.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
            if (entity instanceof Mob mob) {
                mob.setNoAi(true);
                mob.setPersistenceRequired();
            }
            level.addFreshEntity(entity);
            sign(x, z - 1, label);
        }
    }
}
