package dev.silencebound.maxtech.storage.showcase;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.showcase.PadZone;
import dev.silencebound.maxtech.lib.api.showcase.StepCheck;
import dev.silencebound.maxtech.lib.api.showcase.StepResult;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.bridge.BridgeContent;
import dev.silencebound.maxtech.storage.cell.CellCasing;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterContent;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.port.PortBlockEntity;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortMode;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.crafting.CraftingTerminalContent;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingTerminalContent;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkContent;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The stations with other mods, each listed only while its mod is loaded: the AE2 and Refined Storage bridges, Create's
 * stock link, Building Gadgets and Construction Wands through the pocket uplink, Ars Nouveau's Source and Thaumaturge's
 * essentia in cells, and JEI, REI and EMI filling the Recipe Book editor. Other mods' blocks, items and resources are
 * found by registry id, so no class of theirs loads. Server thread for the builds and checks.
 */
final class CompatStations {
    static final String CREATE = "create";
    static final String BUILDING_GADGETS = "buildinggadgets2";
    static final String CONSTRUCTION_WAND = "constructionwand";
    static final String ARS_NOUVEAU = "ars_nouveau";
    static final String THAUMATURGE = "thaumaturge";
    private static final ResourceLocation PACKAGER = ResourceLocation.fromNamespaceAndPath(CREATE, "packager");
    private static final ResourceLocation STOCK_LINK = ResourceLocation.fromNamespaceAndPath(CREATE, "stock_link");
    private static final ResourceLocation STOCK_TICKER = ResourceLocation.fromNamespaceAndPath(CREATE, "stock_ticker");
    private static final ResourceLocation GADGET = ResourceLocation.fromNamespaceAndPath(BUILDING_GADGETS,
            "gadget_building");
    private static final ResourceLocation WAND = ResourceLocation.fromNamespaceAndPath(CONSTRUCTION_WAND,
            "diamond_wand");
    private static final ResourceLocation SOURCE_JAR = ResourceLocation.fromNamespaceAndPath(ARS_NOUVEAU, "source_jar");
    private static final ResourceLocation ESSENTIA_JAR = ResourceLocation.fromNamespaceAndPath(THAUMATURGE,
            "jar_normal");
    private static final ResourceLocation SOURCE_TYPE = ResourceLocation.fromNamespaceAndPath("maxtech_lib",
            "ars_source");
    private static final ResourceLocation ESSENTIA_TYPE = ResourceLocation.fromNamespaceAndPath("maxtech_lib",
            "thaumaturge_essentia");
    /** The logistics network of the Create station and the owner Create's link records. */
    private static final UUID FREQUENCY = UUID
            .nameUUIDFromBytes("maxtech_showcase_logistics".getBytes(StandardCharsets.UTF_8));

    private CompatStations() {
    }

    static void register() {
        bridge(Bridges.Foreign.AE2, "bridge_ae2", "AE2 bridge", "An ME grid joined", "ME");
        bridge(Bridges.Foreign.REFINED_STORAGE, "bridge_rs", "RS bridge", "An RS net joined", "grid");
        create();
        builder("building_gadgets", BUILDING_GADGETS, GADGET, "Building Gadgets", "Builds from net", "the gadget");
        builder("construction_wand", CONSTRUCTION_WAND, WAND, "Construction Wand", "Builds from net", "the wand");
        sourceStation();
        essentiaStation();
        viewer("jei", "JEI", "Fills the book");
        viewer("rei", "REI", "Fills the book");
        viewer("emi", "EMI", "Fills the book");
    }

    static Optional<Block> block(ResourceLocation id) {
        return BuiltInRegistries.BLOCK.getOptional(id);
    }

    static Optional<Item> item(ResourceLocation id) {
        return BuiltInRegistries.ITEM.getOptional(id);
    }

    // Bridges: the Storage network along the platform, the foreign one on the platform behind the bridge.

    /** Machinery dx of the bridge on the platform row; the foreign network takes dx - 1 to dx + 1 behind it. */
    private static final int BRIDGE_DX = 2;

    /** Online, and the foreign network's boot task finished (or out of patience, which the next step reports). */
    private static StepCheck booted() {
        return (pad, ticks) -> {
            StepResult online = Checks.online().check(pad, ticks);
            if (!online.passed()) {
                return online;
            }
            boolean booting = Later.taskPending(pad.level(), pad.pos(PadZone.MACHINERY, BRIDGE_DX, 0, Kit.MACHINE_DZ));
            return booting && ticks < Checks.PATIENCE ? StepResult.waiting() : StepResult.pass();
        };
    }

    private static void bridge(Bridges.Foreign foreign, String id, String title, String line, String terminal) {
        StoredKey<?> marker = StorageKeys.of(foreign.marker());
        Def def = Def.of(id, StorageShowcase.COMPAT, title, line);
        Def.Reason noBridge = def.reason("no_bridge",
                "Expected the bridge on the platform once the " + foreign.english() + " network was up");
        // The foreign network boots over later ticks (Later's task places the bridge once it is up); the first step
        // waits for that too, so a slow machine's boot does not eat the second step's patience.
        def.requires(foreign.mod()).step("Walk up to the pad", "the controller is online and powered", booted()).step(
                "Look at the platform", "the " + foreign.english() + " network boots; then the bridge joins it",
                Checks.when(pad -> pad.level().getBlockState(pad.pos(PadZone.MACHINERY, BRIDGE_DX, 0, Kit.MACHINE_DZ))
                        .is(BridgeContent.BRIDGE_TIER_3.get()), pad -> noBridge.of()))
                .step("Open the terminal", foreign.english() + "'s "
                        + (foreign == Bridges.Foreign.AE2 ? "amethyst shards" : "prismarine shards") + " are listed",
                        Checks.atLeast(marker, 1))
                .step("Open the " + foreign.english() + " " + terminal + " terminal on the platform",
                        "Storage's cobblestone is listed")
                .step("Take the shards out in the Storage terminal", "they leave the " + foreign.english() + " network")
                .items(() -> List.of(new ItemStack(BridgeContent.BRIDGE_TIER_3.get()))).build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, 8, StorageStations.itemCell(CellCasing.LARGE));
                    kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    kit.stock(controller, StorageStations.COBBLE, 500);
                    kit.stock(controller, StorageStations.item(Items.IRON_INGOT), 64);
                    // The foreign network goes on the platform behind the bridge, south of the cable row, so it
                    // touches nothing of Storage's but the bridge.
                    kit.pos(PadZone.MACHINERY, BRIDGE_DX - 1, 0, Kit.MACHINE_DZ + 2);
                    kit.pos(PadZone.MACHINERY, BRIDGE_DX + 1, 0, Kit.MACHINE_DZ + 2);
                    BlockPos bridge = kit.pos(PadZone.MACHINERY, BRIDGE_DX, 0, Kit.MACHINE_DZ);
                    // A bridge links to Storage through its back only: a cable there, joined to the platform's row.
                    kit.cable(PadZone.MACHINERY, BRIDGE_DX, 0, Kit.MACHINE_DZ - 1, 4);
                    kit.cable(PadZone.PLATFORM, BRIDGE_DX, 0, Kit.MACHINE_DZ - 1, 4);
                    Optional<Bridges.Builder> builder = Bridges.builder(foreign);
                    if (builder.isPresent()) {
                        Bridges.Spot spot = new Bridges.Spot(kit.level, bridge, Direction.SOUTH, Direction.EAST,
                                kit.site.warnings);
                        Later.task(kit.level, bridge, builder.get().build(spot));
                    } else {
                        kit.warn(foreign.english() + " is loaded but its bridge builder is not registered");
                    }
                    kit.marker(2, PadZone.MACHINERY, BRIDGE_DX - 1, 1);
                    kit.marker(3, PadZone.CONTROLS, 2, 0);
                    kit.marker(4, PadZone.MACHINERY, BRIDGE_DX + 1, 1);
                });
    }

    // Create: a network stock link read by a packager, ordered from by a stock ticker.

    private static final Checks.At CREATE_LINK = new Checks.At(PadZone.INPUTS, 1, 1, Kit.ROW - 1);

    private static void create() {
        Def def = Def.of("create", StorageShowcase.COMPAT, "Create stock link", "A ticker orders");
        Def.Reason noLink = def.reason("no_link", "Expected a Create stock link on the packager");
        def.requires(CREATE).step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Look at the packager (left)", "it faces the network stock link and carries a Create stock link",
                        Checks.when(pad -> !pad.level().getBlockState(CREATE_LINK.apply(pad)).isAir(),
                                pad -> noLink.of()))
                .step("Open the stock ticker", "it lists the network's items")
                .step("Order cobblestone from the ticker", "the packager packs it from the network").build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, 3, StorageStations.itemCell(CellCasing.LARGE));
                    kit.stock(controller, StorageStations.COBBLE, 500);
                    kit.stock(controller, StorageStations.item(Items.IRON_INGOT), 128);
                    kit.stock(controller, StorageStations.item(Items.OAK_PLANKS), 256);
                    Optional<Block> link = block(MaxtechStorage.id("network_stock_link"));
                    Optional<Block> packager = block(PACKAGER);
                    Optional<Block> createLink = block(STOCK_LINK);
                    Optional<Block> ticker = block(STOCK_TICKER);
                    if (link.isEmpty() || packager.isEmpty() || createLink.isEmpty() || ticker.isEmpty()) {
                        kit.warn("Create's or Storage's stock link blocks are missing");
                        return;
                    }
                    kit.place(PadZone.INPUTS, 1, 0, Kit.ROW, link.get(), null);
                    kit.place(PadZone.INPUTS, 1, 0, Kit.ROW - 1, packager.get(), Direction.NORTH);
                    BlockState onTop = createLink.get().defaultBlockState();
                    if (onTop.hasProperty(BlockStateProperties.ATTACH_FACE)) {
                        onTop = onTop.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR);
                    }
                    if (onTop.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                        onTop = onTop.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
                    }
                    BlockPos createLinkPos = kit.set(PadZone.INPUTS, 1, 1, Kit.ROW - 1, onTop);
                    BlockPos tickerPos = kit.place(PadZone.OUTPUTS, 2, 0, Kit.ROW - 1, ticker.get(), Direction.NORTH);
                    tune(kit, createLinkPos, tickerPos);
                    kit.marker(2, PadZone.INPUTS, 0, Kit.ROW - 1);
                    kit.marker(3, PadZone.OUTPUTS, 1, Kit.ROW - 1);
                });
    }

    /** Puts the link and the ticker on one Create logistics network, as tuning one to the other would. */
    private static void tune(Kit kit, BlockPos linkPos, BlockPos tickerPos) {
        for (BlockPos pos : List.of(linkPos, tickerPos)) {
            BlockEntity entity = kit.level.getBlockEntity(pos);
            if (entity == null) {
                kit.warn("no Create block entity at " + pos.toShortString());
                continue;
            }
            CompoundTag tag = entity.saveWithFullMetadata(kit.level.registryAccess());
            tag.putUUID("Freq", FREQUENCY);
            if (pos.equals(linkPos)) {
                tag.putUUID("PlacedBy", FREQUENCY);
            }
            entity.loadWithComponents(tag, kit.level.registryAccess());
        }
    }

    // Building tools: a chest with a bound pocket uplink and the tool; building takes blocks from the network.

    private static final Checks.At TOOL_CHEST = new Checks.At(PadZone.INPUTS, 1, 0, Kit.ROW - 1);

    private static void builder(String id, String mod, ResourceLocation tool, String title, String line, String what) {
        Def.of(id, StorageShowcase.COMPAT, title, line).requires(mod)
                .step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Take the uplink and " + what + " from the chest (left)", "the uplink is bound to this network",
                        Checks.holds(TOOL_CHEST, UplinkContent.POCKET_UPLINK::get))
                .step("Build with " + what + ", the uplink in your inventory",
                        "blocks come from the network; the count drops")
                .items(() -> {
                    List<ItemStack> out = new ArrayList<>();
                    out.add(new ItemStack(UplinkContent.POCKET_UPLINK.get()));
                    item(tool).ifPresent(found -> out.add(new ItemStack(found)));
                    return out;
                }).build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, 3, StorageStations.itemCell(CellCasing.LARGE));
                    kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    kit.stock(controller, StorageStations.item(Items.STONE_BRICKS), 1_000);
                    kit.stock(controller, StorageStations.item(Items.OAK_PLANKS), 1_000);
                    kit.stock(controller, StorageStations.item(Items.GLASS), 256);
                    ItemStack uplink = Site.bound(UplinkContent.POCKET_UPLINK.get(),
                            GlobalPos.of(kit.level.dimension(), controller));
                    Optional<Item> found = item(tool);
                    if (found.isEmpty()) {
                        kit.warn("no item " + tool);
                    }
                    kit.chest(PadZone.INPUTS, 1, 0, Kit.ROW - 1, uplink,
                            found.map(ItemStack::new).orElse(ItemStack.EMPTY));
                    kit.frameOn(PadZone.INPUTS, 1, 0, Kit.ROW - 1,
                            found.map(ItemStack::new).orElse(new ItemStack(UplinkContent.POCKET_UPLINK.get())));
                    kit.marker(2, PadZone.INPUTS, 0, Kit.ROW - 1);
                    kit.marker(3, PadZone.CONTROLS, 2, 0);
                });
    }

    // Ars Nouveau: an import port empties a Source jar into Source cells.

    /** The one Source key; empty without Ars Nouveau. */
    static Optional<StoredKey<?>> source() {
        JsonObject json = new JsonObject();
        json.addProperty(StoredKey.TYPE_FIELD, SOURCE_TYPE.toString());
        return StoredKey.CODEC.parse(JsonOps.INSTANCE, json).result().filter(key -> !key.isUnknown());
    }

    /**
     * The essentia key of the aspect {@code thaumaturge:<path>}; empty without Thaumaturge. Aspects are a datapack
     * registry, so the key is read with the level's registries (without them it never parsed, and the station had no
     * jar).
     */
    static Optional<StoredKey<?>> aspect(ServerLevel level, String path) {
        JsonObject json = new JsonObject();
        json.addProperty(StoredKey.TYPE_FIELD, ESSENTIA_TYPE.toString());
        json.addProperty("id", ResourceLocation.fromNamespaceAndPath(THAUMATURGE, path).toString());
        return StoredKey.CODEC.parse(level.registryAccess().createSerializationContext(JsonOps.INSTANCE), json).result()
                .filter(key -> !key.isUnknown());
    }

    private static void sourceStation() {
        Def def = Def.of("ars_source", StorageShowcase.COMPAT, "Source cells", "Source in cells");
        Def.Reason noSource = def.reason("no_source", "Expected the jar's 1,000 Source in the network, found %s");
        def.requires(ARS_NOUVEAU).step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Watch the import port on the Source jar (left)", "the jar's Source goes into the Source cells",
                        Checks.when(
                                pad -> source().map(key -> Checks.count(pad, Checks.HUB, key) >= 1_000).orElse(false),
                                pad -> noSource.of(source().map(key -> Checks.count(pad, Checks.HUB, key)).orElse(0L))))
                .step("Open the terminal's types tab", "Source listed beside items, counted in Source")
                .step("Point Jade at the drive", "the Source cells' bytes")
                .items(() -> List.of(Site.cell(CellCasing.SMALL, MaxtechStorage.id("source")))).build(pad -> {
                    Kit kit = new Kit(pad);
                    kit.network();
                    kit.drive(PadZone.MACHINERY, 3, Site.cell(CellCasing.MEDIUM, MaxtechStorage.id("source")),
                            Site.cell(CellCasing.MEDIUM, MaxtechStorage.id("source")),
                            StorageStations.itemCell(CellCasing.LARGE));
                    kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    Optional<Block> jar = block(SOURCE_JAR);
                    Optional<StoredKey<?>> key = source();
                    if (jar.isEmpty() || key.isEmpty()) {
                        kit.warn("no Source jar or Source type");
                        return;
                    }
                    BlockPos jarPos = kit.place(PadZone.INPUTS, 1, 0, Kit.ROW - 1, jar.get(), null);
                    long filled = StorageStations.insert(kit.level, jarPos, Direction.SOUTH, key.get(), 1_000);
                    if (filled < 1_000) {
                        kit.warn("the Source jar took " + filled + " of 1000");
                    }
                    PortBlockEntity port = kit.entity(kit.port(PadZone.INPUTS, 1), PortBlockEntity.class);
                    if (port != null) {
                        port.setMode(PortMode.IMPORT);
                    }
                    kit.marker(2, PadZone.INPUTS, 0, Kit.ROW - 1);
                    kit.marker(3, PadZone.CONTROLS, 2, 0);
                    kit.marker(4, PadZone.MACHINERY, 3, 1);
                });
    }

    // Thaumaturge: a storage-mode port on a jar of aer, essentia cells in the drive.

    private static void essentiaStation() {
        Def def = Def.of("thaumaturge_essentia", StorageShowcase.COMPAT, "Essentia cells", "Essentia in cells");
        Def.Reason noAer = def.reason("no_aer", "Expected the jar's aer listed in the network, found %s");
        def.requires(THAUMATURGE).step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Open the terminal", "the jar's 200 aer is listed: the port in storage mode reads the jar",
                        Checks.when(
                                pad -> aspect(pad.level(), "aer").map(key -> Checks.count(pad, Checks.HUB, key) >= 200)
                                        .orElse(false),
                                pad -> noAer.of(aspect(pad.level(), "aer")
                                        .map(key -> Checks.count(pad, Checks.HUB, key)).orElse(0L))))
                .step("Take aer out with an empty phial", "the jar empties; the cells hold other aspects")
                .step("Point Jade at the jar", "a jar connects to a port through its top only")
                .items(() -> List.of(Site.cell(CellCasing.SMALL, MaxtechStorage.id("essentia")))).build(pad -> {
                    Kit kit = new Kit(pad);
                    kit.network();
                    kit.drive(PadZone.MACHINERY, 3, Site.cell(CellCasing.MEDIUM, MaxtechStorage.id("essentia")),
                            StorageStations.itemCell(CellCasing.LARGE));
                    kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    Optional<Block> jar = block(ESSENTIA_JAR);
                    Optional<StoredKey<?>> aer = aspect(kit.level, "aer");
                    if (jar.isEmpty() || aer.isEmpty()) {
                        kit.warn("no essentia jar or aer");
                        return;
                    }
                    // Jars connect through their top: the port sits on the jar facing down.
                    BlockPos jarPos = kit.place(PadZone.INPUTS, 1, 0, Kit.ROW - 1, jar.get(), null);
                    long filled = StorageStations.insert(kit.level, jarPos, Direction.UP, aer.get(), 200);
                    if (filled < 200) {
                        kit.warn("the jar took " + filled + " of 200 aer");
                    }
                    // A port links through its back only: up here, round from the cross bar.
                    for (int y = 0; y <= 2; y++) {
                        kit.cable(PadZone.INPUTS, 1, y, Kit.ROW, 4);
                    }
                    kit.cable(PadZone.INPUTS, 1, 2, Kit.ROW - 1, 4);
                    PortBlockEntity port = kit.entity(
                            kit.place(PadZone.INPUTS, 1, 1, Kit.ROW - 1, PortContent.PORT.get(), Direction.DOWN),
                            PortBlockEntity.class);
                    if (port != null) {
                        port.setMode(PortMode.STORAGE);
                    }
                    kit.marker(2, PadZone.INPUTS, 0, Kit.ROW - 1);
                    kit.marker(4, PadZone.INPUTS, 2, Kit.ROW - 1);
                });
    }

    // Recipe viewers: the "+" of a recipe fills the encoding terminal's cells or the crafting grid.

    private static void viewer(String mod, String name, String line) {
        Def.of(mod, StorageShowcase.COMPAT, name, line).requires(mod)
                .step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Open the Encoding Terminal", "the encoding panel under the item grid")
                .step("Look up a recipe in " + name + " and press its +",
                        "the cells, mode and worker fill; nothing is saved")
                .step("Drag an item from " + name + " onto an input cell", "the cell takes it")
                .step("In the crafting terminal, press + on a crafting recipe", "the grid fills from the network")
                .build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, 1, StorageStations.itemCell(CellCasing.LARGE));
                    kit.place(PadZone.MACHINERY, 7, 0, Kit.MACHINE_DZ, CrafterContent.CRAFTER.get(), Direction.NORTH);
                    kit.library(PadZone.MACHINERY, 9, 0, Kit.MACHINE_DZ, Direction.SOUTH, () -> List.of(Site.STICKS));
                    kit.place(PadZone.CONTROLS, 1, 0, Kit.ROW, EncodingTerminalContent.TERMINAL.get(), Direction.NORTH);
                    kit.place(PadZone.CONTROLS, 3, 0, Kit.ROW, CraftingTerminalContent.TERMINAL.get(), Direction.NORTH);
                    kit.stock(controller, StorageStations.item(Items.OAK_PLANKS), 256);
                    kit.stock(controller, StorageStations.COBBLE, 256);
                    kit.stock(controller, StorageStations.item(Items.IRON_INGOT), 64);
                    kit.marker(2, PadZone.CONTROLS, 1, 0);
                    kit.marker(5, PadZone.CONTROLS, 3, 0);
                });
    }
}
