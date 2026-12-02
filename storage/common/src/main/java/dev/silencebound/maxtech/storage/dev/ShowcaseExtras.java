package dev.silencebound.maxtech.storage.dev;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.cell.CellCasing;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.display.DisplayContent;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlockEntity;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.network.StorageNetworks;
import dev.silencebound.maxtech.storage.port.PortBlockEntity;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortMode;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkContent;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The showcase stations added for the layout script, crafting progress and the compat mods: one display wall each, and
 * the Create and builder stations that build only when their mod is loaded (a sign naming the dev-run flag otherwise).
 * Other mods' blocks and items are found by registry id, so no class of those mods loads. Dev tooling only.
 */
final class ShowcaseExtras {
    /**
     * The layout script on the script station's wall: every widget but the crafting ones, with rows and columns, within
     * the default limits of 24 lines and 32 placeholders and widgets.
     */
    static final String SCRIPT_TEXT = """
            #script
            text {amber}Layout script{/}{right}every widget
            row: big {count cobblestone} | eta {count cobblestone} | icon cobblestone
            row: sparkline {count cobblestone} | histogram {count cobblestone} {count iron_ingot}
            columns 3
              progress {count iron_ingot} 256
              bar {count redstone} 300
              ring {count diamond} 64
              gauge {count oak_planks} 512
              light {count diamond} 20 10
              stacked {count iron_ingot} {count redstone}
            ticker Cobblestone {count cobblestone}
            grid cobblestone iron_ingot
            table iron_ingot""";

    private static final String KEY = "showcase." + MaxtechStorage.MOD_ID + ".extra.";
    private static final ResourceLocation PACKAGER = ResourceLocation.fromNamespaceAndPath("create", "packager");
    private static final ResourceLocation STOCK_LINK = ResourceLocation.fromNamespaceAndPath("create", "stock_link");
    private static final ResourceLocation STOCK_TICKER = ResourceLocation.fromNamespaceAndPath("create",
            "stock_ticker");
    private static final ResourceLocation GADGET = ResourceLocation.fromNamespaceAndPath("buildinggadgets2",
            "gadget_building");
    private static final ResourceLocation WAND = ResourceLocation.fromNamespaceAndPath("constructionwand",
            "diamond_wand");
    /** The logistics network of the Create station and the owner Create's link records. */
    private static final UUID FREQUENCY = UUID
            .nameUUIDFromBytes("maxtech_showcase_logistics".getBytes(StandardCharsets.UTF_8));

    private ShowcaseExtras() {
    }

    /** The sign texts of the extra stations, for the language provider. */
    static Map<String, String> translations() {
        Map<String, String> out = new LinkedHashMap<>();
        out.put(KEY + "emi1", "EMI is loaded:");
        out.put(KEY + "emi2", "the + in a recipe");
        out.put(KEY + "emi3", "fills the grid");
        out.put(KEY + "emi4", "and recipe editor");
        out.put(KEY + "create1", "Create stock link");
        out.put(KEY + "create2", "Open the ticker:");
        out.put(KEY + "create3", "it lists the net");
        out.put(KEY + "create4", "and orders items");
        out.put(KEY + "gadget1", "Building Gadgets");
        out.put(KEY + "gadget2", "Hold the uplink;");
        out.put(KEY + "gadget3", "blocks come from");
        out.put(KEY + "gadget4", "the network");
        out.put(KEY + "wand1", "Construction Wand");
        out.put(KEY + "wand2", "Hold the uplink;");
        out.put(KEY + "wand3", "blocks come from");
        out.put(KEY + "wand4", "the network");
        out.put(KEY + "uplink", "Pocket uplink");
        out.put(KEY + "uplink_detail", "carry it to pull");
        return out;
    }

    private static Component text(String path) {
        return Component.translatable(KEY + path);
    }

    private static Optional<Block> block(ResourceLocation id) {
        return BuiltInRegistries.BLOCK.getOptional(id);
    }

    private static Optional<Item> item(ResourceLocation id) {
        return BuiltInRegistries.ITEM.getOptional(id);
    }

    /** The sign of a station part whose mod is not loaded: its name, "is not loaded." and the flag. */
    private static void missing(Showcase.Pad pad, int x, int z, String mod, String flag) {
        pad.sign(x, z, Component.literal(mod), Component.translatable(Showcase.BRIDGE_MISSING),
                Component.translatable(Showcase.BRIDGE_RUN_WITH), Component.literal(flag));
    }

    /** A sign on the terminals station when EMI is loaded; EMI is a screen, so there is nothing to build. */
    static void emiSign(Showcase.Pad pad) {
        if (ShowcaseMods.loaded(ShowcaseMods.EMI)) {
            pad.sign(10, 3, text("emi1"), text("emi2"), text("emi3"), text("emi4"));
        }
    }

    /**
     * A wall of {@code width} by {@code height} panels at ({@code x}, {@code y} 0, {@code z}) facing north with a cable
     * behind each, and one more cable row at {@code height + 1} for a label above it (a gap row stays free between, so
     * the label is not part of the wall). With {@code feed}, a cable run down the column at {@code x - 1} joins the
     * rows to the spine. Returns the wall's first panel.
     */
    private static BlockPos wall(Showcase.Pad pad, int x, int z, int width, int height, boolean feed) {
        if (feed) {
            for (int zz = Showcase.SPINE + 1; zz <= z + 1; zz++) {
                pad.cable(x - 1, 0, zz, CableContent.STORAGE_CABLE_TIER_4.type().get(), null);
            }
        }
        for (int i = 0; i < width; i++) {
            for (int y = 0; y < height; y++) {
                pad.place(x + i, y, z, DisplayContent.PANEL.get(), Direction.NORTH);
            }
            for (int y = 0; y <= height + 1; y++) {
                pad.cable(x + i, y, z + 1, CableContent.STORAGE_CABLE_TIER_4.type().get(), null);
            }
        }
        return pad.pos(x, 0, z);
    }

    private static void show(Showcase.Pad pad, BlockPos panelPos, DisplaySettings settings) {
        DisplayPanelBlockEntity panel = pad.entity(panelPos, DisplayPanelBlockEntity.class);
        if (panel != null) {
            panel.applyToWall(settings);
            panel.setOwner(pad.owner);
        }
    }

    private static void drive(Showcase.Pad pad, int x, String detail) {
        pad.drive(x, Showcase.DEVICES, Showcase.cell(CellCasing.LARGE, CellContent.ITEM_TYPE.id()));
        pad.label(x, 2, "Drive", detail);
    }

    /**
     * The layout script station: a wall of 7 by 4 panels running {@link #SCRIPT_TEXT}. Two loops keep cobblestone and
     * iron moving: an export port feeds a hopper that fills a chest, an import port takes it back.
     */
    static BlockPos script(Showcase.Pad pad) {
        BlockPos controller = pad.hub(13);
        drive(pad, 3, "holds the items");
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.COBBLESTONE)), 500);
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.IRON_INGOT)), 128);
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.REDSTONE)), 150);
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.DIAMOND)), 12);
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.OAK_PLANKS)), 256);
        loop(pad, 6, Items.COBBLESTONE, "Cobblestone loop");
        loop(pad, 10, Items.IRON_INGOT, "Iron loop");
        BlockPos first = wall(pad, 4, 10, 7, 4, true);
        show(pad, first, DisplaySettings.DEFAULT.withSource(DisplaySourceKind.POWER_STORED).withTemplate(SCRIPT_TEXT));
        pad.labelAt(4, 5, 10, 7, "Display wall", "runs a layout script");
        return controller;
    }

    /** An export port, a hopper into a chest, and an import port that pulls the chest empty again. */
    private static void loop(Showcase.Pad pad, int x, Item item, String title) {
        PortBlockEntity export = pad.entity(pad.place(x, 0, Showcase.DEVICES, PortContent.PORT.get(), Direction.NORTH),
                PortBlockEntity.class);
        if (export != null) {
            export.setMode(PortMode.EXPORT);
            export.filter().setItem(0, new ItemStack(item));
        }
        pad.set(x, 0, Showcase.DEVICES - 1,
                Blocks.HOPPER.defaultBlockState().setValue(BlockStateProperties.FACING_HOPPER, Direction.EAST));
        pad.chest(x + 1, 0, Showcase.DEVICES - 1);
        PortBlockEntity back = pad.entity(
                pad.place(x + 1, 0, Showcase.DEVICES, PortContent.PORT.get(), Direction.NORTH), PortBlockEntity.class);
        if (back != null) {
            back.setMode(PortMode.IMPORT);
        }
        pad.label(x, 2, title, "out, round, back in");
    }

    /**
     * The crafting progress station: a job for 8 iron ingots with only 5 raw iron stocked, smelted through an interface
     * and a furnace with the furnace's detected recipe in the Recipe Book, with a blockers wall and a steps wall. The
     * job is queued once the network is up.
     */
    static BlockPos progress(Showcase.Pad pad) {
        BlockPos controller = pad.hub(13);
        drive(pad, 3, "holds the raw iron");
        pad.cpu(6);
        pad.label(6, 2, "CPU", "runs the job");
        pad.worker(9, 0, Showcase.DEVICES);
        pad.set(9, 0, Showcase.DEVICES - 1,
                Blocks.FURNACE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        if (pad.level.getBlockEntity(pad.pos(9, 0, Showcase.DEVICES - 1)) instanceof Container furnace) {
            furnace.setItem(1, new ItemStack(Items.COAL, 64));
        }
        pad.label(9, 2, "Interface", "raw iron to ingots");
        pad.library(12, Showcase.DEVICES, () -> pad.smelting());
        pad.label(12, 2, "Recipe Library", "the furnace's recipe");
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.RAW_IRON)), 5);
        BlockPos blockers = wall(pad, 4, 10, 4, 3, true);
        show(pad, blockers, DisplaySettings.DEFAULT.withSource(DisplaySourceKind.CRAFTING_BLOCKERS));
        pad.labelAt(4, 4, 10, 4, "Blockers", "what the job waits for");
        BlockPos steps = wall(pad, 9, 10, 4, 3, false);
        pad.cable(8, 0, 11, CableContent.STORAGE_CABLE_TIER_4.type().get(), null);
        show(pad, steps, DisplaySettings.DEFAULT.withSource(DisplaySourceKind.CRAFTING_STEPS));
        pad.labelAt(9, 4, 10, 4, "Steps", "each step with its count");
        Showcase.later(pad.level, pad.pos(9, 0, Showcase.DEVICES), () -> request(pad, controller));
        return controller;
    }

    /**
     * Asks for 8 ingots once the network is powered, stocked and an interface runs the book's smelting recipe; true
     * once asked or refused.
     */
    private static boolean request(Showcase.Pad pad, BlockPos controller) {
        NetworkState network = StorageNetworks.network(pad.level, StorageNetworks.ID, controller);
        StoredKey<?> ingot = StorageKeys.of(ItemKey.of(Items.IRON_INGOT));
        if (network == null || !network.isPowered() || Showcase.stockPending(pad.level, network)
                || network.recipes().snapshot().recipesFor(ingot).isEmpty()) {
            return false;
        }
        CraftingPlanner.Result plan = CraftingPlanner.planNow(network, ingot, 8);
        JobQueue.Submission sent = JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                JobQueue.Request.player(UUID.randomUUID()));
        if (sent.job().isEmpty()) {
            pad.warnings.add("the progress job was refused: " + sent.refusal());
        }
        return true;
    }

    /**
     * The Create station: a network stock link with a Create packager facing it, a Create stock link on the packager
     * and a stock ticker, the two links tuned to one logistics network. Without Create a sign names the flag.
     */
    static BlockPos create(Showcase.Pad pad) {
        BlockPos controller = pad.hub(10);
        drive(pad, 3, "holds the items");
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.COBBLESTONE)), 500);
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.IRON_INGOT)), 128);
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.OAK_PLANKS)), 256);
        Optional<Block> link = block(MaxtechStorage.id("network_stock_link"));
        Optional<Block> packager = block(PACKAGER);
        Optional<Block> createLink = block(STOCK_LINK);
        Optional<Block> ticker = block(STOCK_TICKER);
        if (!ShowcaseMods.loaded(ShowcaseMods.CREATE) || link.isEmpty() || packager.isEmpty() || createLink.isEmpty()
                || ticker.isEmpty()) {
            missing(pad, 8, 4, "Create", "-PwithCreate=true");
            return controller;
        }
        BlockPos linkPos = pad.place(6, 0, Showcase.DEVICES, link.get(), null);
        pad.label(6, 2, "Network stock link", "a packager reads it");
        pad.place(6, 0, Showcase.DEVICES - 1, packager.get(), Direction.NORTH);
        BlockState onTop = createLink.get().defaultBlockState();
        if (onTop.hasProperty(BlockStateProperties.ATTACH_FACE)) {
            onTop = onTop.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR);
        }
        if (onTop.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            onTop = onTop.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        }
        BlockPos createLinkPos = pad.pos(6, 1, Showcase.DEVICES - 1);
        pad.level.setBlockAndUpdate(createLinkPos, onTop);
        pad.labelOwn(6, 2, Showcase.DEVICES - 1, 2, "Packager", "with a Create stock link");
        BlockPos tickerPos = pad.place(10, 0, Showcase.DEVICES - 1, ticker.get(), Direction.NORTH);
        pad.labelOwn(10, 1, Showcase.DEVICES - 1, 2, "Stock ticker", "orders from the link");
        tune(pad, createLinkPos, tickerPos);
        pad.sign(8, 3, text("create1"), text("create2"), text("create3"), text("create4"));
        if (!pad.level.getBlockState(linkPos).is(link.get())) {
            pad.warnings.add("no network stock link at " + linkPos.toShortString());
        }
        return controller;
    }

    /** Puts the link and the ticker on one Create logistics network, as tuning one to the other would. */
    private static void tune(Showcase.Pad pad, BlockPos linkPos, BlockPos tickerPos) {
        for (BlockPos pos : List.of(linkPos, tickerPos)) {
            BlockEntity entity = pad.level.getBlockEntity(pos);
            if (entity == null) {
                pad.warnings.add("no Create block entity at " + pos.toShortString());
                continue;
            }
            CompoundTag tag = entity.saveWithFullMetadata(pad.level.registryAccess());
            tag.putUUID("Freq", FREQUENCY);
            if (pos.equals(linkPos)) {
                tag.putUUID("PlacedBy", FREQUENCY);
            }
            entity.loadWithComponents(tag, pad.level.registryAccess());
        }
    }

    /**
     * The building tools station: a chest with a bound pocket uplink and, for each loaded mod, its tool, and a sign for
     * each of the two mods that explains the pull or names the flag.
     */
    static BlockPos builders(Showcase.Pad pad) {
        BlockPos controller = pad.hub(10);
        drive(pad, 3, "holds the blocks");
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.STONE_BRICKS)), 1_000);
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.OAK_PLANKS)), 1_000);
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.GLASS)), 256);
        GlobalPos link = GlobalPos.of(pad.level.dimension(), controller);
        ItemStack[] stacks = new ItemStack[3];
        int count = 0;
        stacks[count++] = Showcase.bound(UplinkContent.POCKET_UPLINK.get(), link);
        Optional<Item> gadget = item(GADGET);
        Optional<Item> wand = item(WAND);
        boolean gadgets = ShowcaseMods.loaded(ShowcaseMods.BUILDING_GADGETS) && gadget.isPresent();
        boolean wands = ShowcaseMods.loaded(ShowcaseMods.CONSTRUCTION_WAND) && wand.isPresent();
        if (gadgets) {
            stacks[count++] = new ItemStack(gadget.get());
        }
        if (wands) {
            stacks[count++] = new ItemStack(wand.get());
        }
        ItemStack[] chest = new ItemStack[count];
        System.arraycopy(stacks, 0, chest, 0, count);
        pad.chest(6, 0, Showcase.DEVICES - 1, chest);
        pad.labelOwn(6, 1, Showcase.DEVICES - 1, 2, "Chest", "uplink and tools");
        if (gadgets) {
            pad.sign(9, 4, text("gadget1"), text("gadget2"), text("gadget3"), text("gadget4"));
        } else {
            missing(pad, 9, 4, "Building Gadgets", "-PwithBuildingGadgets=true");
        }
        if (wands) {
            pad.sign(12, 4, text("wand1"), text("wand2"), text("wand3"), text("wand4"));
        } else {
            missing(pad, 12, 4, "Construction Wand", "-PwithConstructionWand=true");
        }
        return controller;
    }
}
