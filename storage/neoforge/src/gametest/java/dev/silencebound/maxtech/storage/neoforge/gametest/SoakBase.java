package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.logic.CoreNodes;
import dev.silencebound.maxtech.lib.logic.ListNodes;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.cell.CellData;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterBlock;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterBlockEntity;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterContent;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJobs;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.LibraryShelfBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.creative.CreativeEnergyContent;
import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.drive.DriveBlockEntity;
import dev.silencebound.maxtech.storage.drive.DriveContent;
import dev.silencebound.maxtech.storage.hologram.HologramProjectorBlockEntity;
import dev.silencebound.maxtech.storage.hologram.ProjectorContent;
import dev.silencebound.maxtech.storage.hologram.ProjectorPages;
import dev.silencebound.maxtech.storage.logic.controller.LogicContent;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerBlockEntity;
import dev.silencebound.maxtech.storage.logic.controller.LogicKey;
import dev.silencebound.maxtech.storage.logic.nodes.StorageActions;
import dev.silencebound.maxtech.storage.logic.nodes.StorageNodes;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The soak test's base and measurement ({@code scripts/soak.sh}; never CI). It is in the GameTest sources, which every
 * dev run loads, and does nothing unless the dev server runs with {@code maxtech_storage.soak.minutes} set (the build
 * sets it from {@code -Psoak=<minutes>}). Then, once the server started, it builds a big base in the air above spawn
 * and keeps its chunks loaded: per network a creative energy source, controller, drive with a large item cell and a
 * large fluid cell filled with many item types, a Crafter with a Recipe Library and two CPUs, a Logic Controller with
 * crossing and list rules, and hologram projectors with pages. While it runs it keeps crafting jobs queued (sticks from
 * planks, planks topped up), swings cobblestone across the rules' limits every second, and times every server tick.
 * After the warm-up and the given minutes it writes the report (tick time percentiles, heap, work done) and halts the
 * server.
 *
 * <p>
 * Settings (system properties {@code maxtech_storage.soak.<name>}, Gradle {@code -Psoak.<name>}): {@code networks}
 * (default 20), {@code kinds} item types per network (150), {@code jobs} queued jobs per network (10), {@code rules}
 * per network (8), {@code holograms} per network (2), {@code warmup} seconds before measuring (60), {@code report}
 * (file).
 */
@EventBusSubscriber(modid = dev.silencebound.maxtech.storage.MaxtechStorage.MOD_ID)
public final class SoakBase {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PREFIX = "maxtech_storage.soak.";
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final StoredKey<ItemKey> PLANKS = StorageKeys.of(ItemKey.of(Items.OAK_PLANKS));
    private static final StoredKey<ItemKey> STICK = StorageKeys.of(ItemKey.of(Items.STICK));
    private static final StoredKey<FluidKey> WATER = StorageKeys.of(FluidKey.of(Fluids.WATER));
    private static final StoredKey<FluidKey> LAVA = StorageKeys.of(FluidKey.of(Fluids.LAVA));
    private static final UUID OWNER = UUID.fromString("5a7e0000-0000-4000-8000-0000000050a4");
    private static final int SPACING_X = 16;
    private static final int SPACING_Z = 8;
    private static final int PER_ROW = 8;
    private static final int Y = 140;

    private static @Nullable SoakBase running;
    /** Ticks until the server halts after the report; the base's chunks unload in the meantime. */
    private static int haltIn;

    private final int minutes = intSetting("minutes", 30);
    private final int networks = intSetting("networks", 20);
    private final int kinds = intSetting("kinds", 150);
    private final int jobsPerNetwork = intSetting("jobs", 10);
    private final int rules = intSetting("rules", 8);
    private final int holograms = intSetting("holograms", 2);
    private final int warmupSeconds = intSetting("warmup", 60);
    private final Path report = Path.of(System.getProperty(PREFIX + "report", "soak-report.txt"));
    private final List<Site> sites = new ArrayList<>();
    private final long[] tickNanos;
    private int measured;
    private long tickStart;
    private int ticks;
    private long heapMax;
    private long heapSum;
    private int heapSamples;
    private long submitted;
    private long refused;
    private long storedKinds;
    private long openSum;
    private int openSamples;
    private long startNanos;
    private boolean ready;

    /** One network of the base. */
    private record Site(BlockPos origin, BlockPos controller, DriveBlockEntity drive, CrafterBlockEntity crafter,
            BlockPos library, LogicControllerBlockEntity logic, List<HologramProjectorBlockEntity> projectors) {
    }

    private SoakBase() {
        tickNanos = new long[Math.max(1, minutes) * 60 * 20 + 20];
    }

    private static int intSetting(String name, int fallback) {
        String value = System.getProperty(PREFIX + name);
        return value == null || value.isBlank() ? fallback : Integer.parseInt(value.trim());
    }

    @SubscribeEvent
    static void started(ServerStartedEvent event) {
        if (System.getProperty(PREFIX + "minutes") == null) {
            return;
        }
        SoakBase soak = new SoakBase();
        running = soak;
        soak.build(event.getServer());
    }

    @SubscribeEvent
    static void tickStarts(ServerTickEvent.Pre event) {
        SoakBase soak = running;
        if (soak != null) {
            soak.tickStart = System.nanoTime();
        }
    }

    @SubscribeEvent
    static void tickEnds(ServerTickEvent.Post event) {
        SoakBase soak = running;
        if (soak != null) {
            soak.tick(event.getServer(), System.nanoTime() - soak.tickStart);
        } else if (haltIn > 0 && --haltIn == 0) {
            LOGGER.info("soak: halting the server");
            event.getServer().halt(false);
        }
    }

    // ---- building

    private void build(MinecraftServer server) {
        ServerLevel level = server.overworld();
        BlockPos spawn = level.getSharedSpawnPos();
        ServerPlayer owner = new ServerPlayer(server, level, new GameProfile(OWNER, "soak_owner"),
                ClientInformation.createDefault());
        List<Item> items = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (!new ItemStack(item).isEmpty() && new ItemStack(item).getMaxStackSize() > 1) {
                items.add(item);
            }
        }
        for (int n = 0; n < networks; n++) {
            BlockPos origin = new BlockPos(spawn.getX() + (n % PER_ROW) * SPACING_X, Y,
                    spawn.getZ() + (n / PER_ROW) * SPACING_Z);
            forceLoad(level, origin, origin.offset(SPACING_X, 2, SPACING_Z));
            sites.add(site(level, origin, owner));
        }
        LOGGER.info("soak: built {} networks; filling them with {} item types each once they form", networks, kinds);
        startNanos = System.nanoTime();
        pendingItems = items;
    }

    private @Nullable List<Item> pendingItems;

    private final List<ChunkPos> forced = new ArrayList<>();

    private void forceLoad(ServerLevel level, BlockPos from, BlockPos to) {
        for (int cx = from.getX() >> 4; cx <= to.getX() >> 4; cx++) {
            for (int cz = from.getZ() >> 4; cz <= to.getZ() >> 4; cz++) {
                if (level.setChunkForced(cx, cz, true)) {
                    forced.add(new ChunkPos(cx, cz));
                }
            }
        }
        level.getChunkAt(from);
        level.getChunk(new ChunkPos(to).x, new ChunkPos(to).z);
    }

    private Site site(ServerLevel level, BlockPos origin, ServerPlayer owner) {
        set(level, origin, CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get());
        BlockPos controller = origin.east();
        set(level, controller, ControllerContent.CONTROLLER.get());
        BlockPos drivePos = origin.east(2);
        set(level, drivePos, DriveContent.DRIVE.get());
        DriveBlockEntity drive = (DriveBlockEntity) entity(level, drivePos);
        drive.insertCell(cell(CellContent.ITEM_TYPE.id()));
        drive.insertCell(cell(CellContent.FLUID_TYPE.id()));
        BlockPos crafterPos = origin.east(3);
        level.setBlockAndUpdate(crafterPos,
                CrafterContent.CRAFTER.get().defaultBlockState().setValue(CrafterBlock.FACING, Direction.SOUTH));
        CrafterBlockEntity crafter = (CrafterBlockEntity) entity(level, crafterPos);
        set(level, origin.east(4), CpuContent.CORE_1.get());
        set(level, origin.east(5), CpuContent.CORE_1.get());
        BlockPos logicPos = origin.east(6);
        set(level, logicPos, LogicContent.CONTROLLER.get());
        LogicControllerBlockEntity logic = (LogicControllerBlockEntity) entity(level, logicPos);
        logic.setOwner(OwnerRecord.of(owner));
        List<HologramProjectorBlockEntity> projectors = new ArrayList<>();
        for (int h = 0; h < holograms; h++) {
            BlockPos at = origin.east(7 + h);
            set(level, at, ProjectorContent.BASIC.get());
            projectors.add((HologramProjectorBlockEntity) entity(level, at));
        }
        BlockPos library = controller.south();
        set(level, library, LibraryContent.CORE.get());
        set(level, library.south(), LibraryContent.SHELF.get());
        ((LibraryShelfBlockEntity) entity(level, library.south())).insert(new ItemStack(LibraryContent.MEMORY_4.get()));
        return new Site(origin, controller, drive, crafter, library, logic, projectors);
    }

    private static void set(ServerLevel level, BlockPos pos, Block block) {
        level.setBlockAndUpdate(pos, block.defaultBlockState());
    }

    private static Object entity(ServerLevel level, BlockPos pos) {
        Object entity = level.getBlockEntity(pos);
        if (entity == null) {
            throw new IllegalStateException("no block entity at " + pos);
        }
        return entity;
    }

    private static ItemStack cell(ResourceLocation type) {
        ItemStack stack = new ItemStack(CellContent.LARGE_STORAGE_CELL.get());
        stack.set(dev.silencebound.maxtech.storage.registry.ModDataComponents.CELL.get(),
                CellData.of(type, Collections.nCopies(8, CellContent.MEMORY_MODULE_3.get())));
        return stack;
    }

    /** Once every network formed: the item types, the fluids, the recipe, the rules and the pages. */
    private boolean fill(ServerLevel level, List<Item> items) {
        for (Site site : sites) {
            LibraryCoreBlockEntity core = (LibraryCoreBlockEntity) entity(level, site.library());
            if (site.drive().network() == null || site.drive().cell(0) == null || site.crafter().network() == null
                    || !core.formed() || core.capacity() == 0) {
                return false;
            }
        }
        CraftingPattern sticks = new CraftingPattern(CraftingPattern.Kind.CRAFTING,
                List.of(new PatternInput(new PatternIngredient.Exact(PLANKS), 2, Optional.empty(), false)),
                List.of(new PatternOutput(STICK, 4, 1f)),
                Optional.of(ResourceLocation.withDefaultNamespace("crafting")),
                Optional.of(ResourceLocation.withDefaultNamespace("stick")));
        for (int n = 0; n < sites.size(); n++) {
            Site site = sites.get(n);
            NetworkState network = site.drive().network();
            if (network == null) {
                return false;
            }
            for (int k = 0; k < kinds; k++) {
                int index = n * kinds + k;
                ItemStack stack = new ItemStack(items.get(index % items.size()));
                if (index >= items.size()) {
                    stack.set(DataComponents.CUSTOM_NAME, Component.literal("Soak " + index));
                }
                storedKinds += NetworkGameTests.insert(network, StorageKeys.of(ItemKey.of(stack)), 64 + k) > 0 ? 1 : 0;
            }
            NetworkGameTests.insert(network, WATER, 500_000);
            NetworkGameTests.insert(network, LAVA, 50_000);
            NetworkGameTests.insert(network, PLANKS, 65_536);
            NetworkGameTests.insert(network, COBBLE, 1000);
            LibraryCoreBlockEntity core = (LibraryCoreBlockEntity) entity(level, site.library());
            if (core.add(BookCrafting.recipe(sticks)) == RecipeBook.AddResult.FULL) {
                LOGGER.warn("soak: the recipe book of network {} is full", n);
            }
            for (int r = 0; r < rules; r++) {
                site.logic().worker().setGraph(r, "Soak rule " + r, rule(r));
            }
            for (HologramProjectorBlockEntity projector : site.projectors()) {
                projector.applyPages(new ProjectorPages(List.of(
                        DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ITEM_COUNT).withItem(COBBLE),
                        DisplaySettings.DEFAULT.withSource(DisplaySourceKind.TOP_ITEMS).withMode(DisplayMode.TABLE)),
                        0));
            }
        }
        LOGGER.info("soak: filled; {} item types stored; warming up for {} s, then measuring {} min", storedKinds,
                warmupSeconds, minutes);
        return true;
    }

    /** Even rules: cobblestone crosses a limit, a notice; odd ones: every second, a list's size as a notice's text. */
    private static LogicGraph<LogicKey> rule(int index) {
        if (index % 2 == 0) {
            return new LogicControllerGameTests.Graph()
                    .node(1, StorageNodes.COUNT_CROSSES,
                            s -> s.withItem("item", LogicKey.of(COBBLE)).withNumber("threshold", 1000 + index))
                    .node(2, StorageActions.NOTIFY, s -> s.withText("text", "cobble " + index).withFlag("toast", false))
                    .wire(1, "crossed", 2, "do").build();
        }
        return new LogicControllerGameTests.Graph().node(1, NodeTypes.TIMER, s -> s.withNumber(NodeTypes.INTERVAL, 1))
                .node(2, ListNodes.MAKE_LIST, s -> s).node(3, ListNodes.LIST_STATS, s -> s)
                .node(4, CoreNodes.TEXT_FORMAT, s -> s.withText("template", "Kinds: {a}"))
                .node(5, StorageActions.NOTIFY, s -> s.withFlag("toast", false)).wire(2, "list", 3, "list")
                .wire(3, "entries", 4, "a").wire(4, "text", 5, "text").wire(1, "fired", 5, "do").build();
    }

    // ---- running

    private void tick(MinecraftServer server, long nanos) {
        ServerLevel level = server.overworld();
        ticks++;
        if (!ready) {
            List<Item> items = pendingItems;
            if (items != null && ticks % 20 == 0 && fill(level, items)) {
                ready = true;
                pendingItems = null;
                ticks = 0;
            }
            if (ticks > 20 * 600) {
                finish(server, "the base did not form within 10 minutes");
            }
            return;
        }
        if (ticks % 20 == 0) {
            drive(level, ticks / 20);
        }
        if (ticks > warmupSeconds * 20) {
            if (measured < tickNanos.length) {
                tickNanos[measured++] = nanos;
            }
            if (ticks % 100 == 0) {
                Runtime runtime = Runtime.getRuntime();
                long used = runtime.totalMemory() - runtime.freeMemory();
                heapMax = Math.max(heapMax, used);
                heapSum += used;
                heapSamples++;
            }
            if (measured >= minutes * 60 * 20) {
                finish(server, null);
            }
        }
    }

    /** Once a second: queue jobs up to the target, top up planks, swing cobblestone across the rules' limits. */
    private void drive(ServerLevel level, int second) {
        int queued = CraftingJobs.get(level).all().size();
        if (ticks > warmupSeconds * 20) {
            openSum += queued;
            openSamples++;
        }
        int wanted = jobsPerNetwork * sites.size();
        // At most 200 new jobs a second, so a refill after many finished at once spreads over a few seconds.
        for (int n = 0; n < 200 && queued < wanted; n++) {
            Site site = sites.get((second + n) % sites.size());
            NetworkState network = site.crafter().network();
            if (network == null) {
                continue;
            }
            if (network.contents().amount(PLANKS) < 32_768) {
                NetworkGameTests.insert(network, PLANKS, 65_536);
            }
            // 1,600 crafts each, so jobs stay open a while and queue behind the network's two CPUs.
            CraftingPlanner.Result plan = CraftingPlanner.planNow(network, STICK, 6400);
            JobQueue.Submission submission = JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                    JobQueue.Request.player(OWNER));
            if (submission.job().isPresent()) {
                submitted++;
                queued++;
            } else {
                refused++;
            }
        }
        for (Site site : sites) {
            NetworkState network = site.drive().network();
            if (network == null) {
                continue;
            }
            if (second % 2 == 0) {
                NetworkGameTests.insert(network, COBBLE, 64);
            } else {
                try (Transaction transaction = Transaction.openRoot()) {
                    network.extract(COBBLE, 64, transaction);
                    transaction.commit();
                }
            }
            if (network.contents().amount(STICK) > 200_000) {
                try (Transaction transaction = Transaction.openRoot()) {
                    network.extract(STICK, 150_000, transaction);
                    transaction.commit();
                }
            }
        }
    }

    private void finish(MinecraftServer server, @Nullable String failure) {
        running = null;
        long[] sorted = Arrays.copyOf(tickNanos, measured);
        Arrays.sort(sorted);
        long total = 0;
        int over = 0;
        for (long value : sorted) {
            total += value;
            over += value > 50_000_000L ? 1 : 0;
        }
        StringBuilder out = new StringBuilder();
        line(out, "result", failure == null ? "measured" : "failed: " + failure);
        line(out, "networks", sites.size());
        line(out, "item_kinds", storedKinds);
        line(out, "jobs_per_network", jobsPerNetwork);
        line(out, "rules_per_network", rules);
        line(out, "holograms_per_network", holograms);
        line(out, "minutes", minutes);
        line(out, "ticks_measured", measured);
        line(out, "mspt_mean", ms(measured == 0 ? 0 : total / measured));
        line(out, "mspt_p50", ms(percentile(sorted, 0.50)));
        line(out, "mspt_p95", ms(percentile(sorted, 0.95)));
        line(out, "mspt_p99", ms(percentile(sorted, 0.99)));
        line(out, "mspt_max", ms(sorted.length == 0 ? 0 : sorted[sorted.length - 1]));
        line(out, "ticks_over_50ms", over);
        line(out, "heap_max_mb", heapMax / (1024 * 1024));
        line(out, "heap_mean_mb", heapSamples == 0 ? 0 : heapSum / heapSamples / (1024 * 1024));
        line(out, "heap_limit_mb", Runtime.getRuntime().maxMemory() / (1024 * 1024));
        line(out, "jobs_submitted", submitted);
        line(out, "jobs_refused", refused);
        line(out, "jobs_open_mean", openSamples == 0 ? 0 : openSum / openSamples);
        line(out, "jobs_open_at_end", CraftingJobs.get(server.overworld()).all().size());
        line(out, "wall_seconds", (System.nanoTime() - startNanos) / 1_000_000_000L);
        try {
            Path parent = report.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(report, out.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.error("soak: could not write the report to {}", report, e);
        }
        LOGGER.info("soak: done, report in {}:\n{}", report.toAbsolutePath(), out);
        // The base's chunks unload while the server still ticks; then it stops as after the stop command.
        for (ChunkPos pos : forced) {
            server.overworld().setChunkForced(pos.x, pos.z, false);
        }
        haltIn = 200;
    }

    private static long percentile(long[] sorted, double p) {
        if (sorted.length == 0) {
            return 0;
        }
        return sorted[Math.min(sorted.length - 1, (int) Math.ceil(p * sorted.length) - 1)];
    }

    private static String ms(long nanos) {
        return String.format(Locale.ROOT, "%.2f", nanos / 1_000_000.0);
    }

    private static void line(StringBuilder out, String key, Object value) {
        out.append(key).append('=').append(value).append('\n');
    }
}
