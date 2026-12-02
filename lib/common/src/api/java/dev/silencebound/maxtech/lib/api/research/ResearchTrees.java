package dev.silencebound.maxtech.lib.api.research;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.net.Payloads;
import dev.silencebound.maxtech.lib.api.team.Teams;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The registered research trees. A mod registers its {@link TreeSpec} once during mod construction; Lib then registers
 * the tree's synced datapack registry, keeps its progress per world and keeps every tree's owner lookups in step with
 * {@link Teams} changes. Registering after registries were set up throws, since the tree's registry could no longer
 * load.
 * <p>
 * Threading: {@link #register}, {@link #gate} and {@link #modeChanged} from any thread; the rest on the server thread.
 */
@ApiStatus.Experimental
public final class ResearchTrees {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<ResourceLocation, TreeSpec> TREES = new LinkedHashMap<>();
    private static volatile boolean closed;
    private static volatile BiFunction<MinecraftServer, SavedDataType<ResearchData>, ResearchData> dataSource = (server,
            type) -> {
        throw new IllegalStateException("MaxTech Lib has not set up research saved data yet");
    };

    private static volatile BiConsumer<ServerPlayer, CustomPacketPayload> sender = Payloads::sendToPlayer;

    static {
        Teams.addListener(ResearchTrees::teamChanged);
    }

    private ResearchTrees() {
    }

    /**
     * Registers {@code tree}, the handle the other research calls take. Throws when a tree with its id is registered
     * already, or when registries were already set up (registration after mod construction).
     *
     * @return {@code tree}
     */
    public static TreeSpec register(TreeSpec tree) {
        synchronized (TREES) {
            if (closed) {
                throw new IllegalStateException("Research tree " + tree.id()
                        + " registered after registries were set up; register it during" + " mod construction");
            }
            if (TREES.putIfAbsent(tree.id(), tree) != null) {
                throw new IllegalArgumentException("Research tree " + tree.id() + " is already registered");
            }
            return tree;
        }
    }

    /** The registered tree {@code id}, or empty. */
    public static Optional<TreeSpec> get(ResourceLocation id) {
        synchronized (TREES) {
            return Optional.ofNullable(TREES.get(id));
        }
    }

    /** Every registered tree, in registration order; a copy. */
    public static List<TreeSpec> all() {
        synchronized (TREES) {
            return new ArrayList<>(TREES.values());
        }
    }

    /**
     * The gate of {@code unlock} in {@code tree}, the same object for the same id; get it once and keep it in a static
     * field.
     */
    public static Gate gate(TreeSpec tree, ResourceLocation unlock) {
        return tree.gate(unlock);
    }

    /** {@code server}'s data of {@code tree}: one identity check while the server runs, a load the first time. */
    // The live data is bound to the server object it was loaded for.
    @SuppressWarnings("ReferenceEquality")
    static ResearchData data(MinecraftServer server, TreeSpec tree) {
        TreeSpec.Live live = tree.live();
        if (live != null && live.server() == server) {
            return live.data();
        }
        ResearchData data = dataSource.apply(server, tree.savedDataType());
        data.index(tree.index(server.registryAccess()));
        if (data.takeImport()) {
            importLegacy(server, tree, data);
        }
        // Deferred: a team takes legacy progress inside a lookup, which may run inside a machine's own check.
        data.onAdopted(team -> server.execute(() -> Waiters.wakeTeam(team)));
        tree.live(new TreeSpec.Live(server, data));
        return data;
    }

    /** Reads {@code tree}'s legacy progress into {@code data}, new for a world without a save of the tree. */
    private static void importLegacy(MinecraftServer server, TreeSpec tree, ResearchData data) {
        LegacyImport legacy = tree.legacyImport().orElse(null);
        if (legacy != null) {
            importLegacy(tree, data, () -> legacy.load(server));
        }
    }

    /** Puts the teams {@code load} reads into {@code data}, or marks the import for the next start when it throws. */
    static void importLegacy(TreeSpec tree, ResearchData data, Supplier<List<LegacyImport.Team>> load) {
        try {
            List<LegacyImport.Team> teams = load.get();
            data.importLegacy(teams);
            data.importFailed(false);
            if (!teams.isEmpty()) {
                LOGGER.info("Imported the research progress of {} teams into tree {}", teams.size(), tree.id());
            }
        } catch (RuntimeException e) {
            // The old files are only read, so they still hold the progress for another try on the next start.
            data.importFailed(true);
            LOGGER.error("Could not import the old research progress of tree {}; trying again on the next start",
                    tree.id(), e);
        }
    }

    /** Uses {@code data} as {@code tree}'s live data without a server; tests only. */
    static void attach(TreeSpec tree, ResearchData data, ResearchTree index) {
        data.index(index);
        tree.live(new TreeSpec.Live(null, data));
    }

    private static void teamChanged(UUID player) {
        @Nullable
        MinecraftServer server = null;
        for (TreeSpec tree : all()) {
            TreeSpec.Live live = tree.live();
            if (live != null) {
                live.data().teamChanged(player);
                MinecraftServer running = live.server();
                if (running != null) {
                    server = running;
                }
            }
        }
        Waiters.teamChanged(player);
        ServerPlayer online = server == null ? null : server.getPlayerList().getPlayer(player);
        if (server != null && online != null) {
            ResearchSync.sendAll(server, online);
        }
    }

    /**
     * {@code tree}'s mode may have changed (its mod's config was loaded or edited): when it is now
     * {@link ResearchMode#OFF}, every machine waiting on one of its gates wakes, since every gate is open; either way
     * every online player gets a new {@link UnlockSnapshot} of it. A mod calls this from its config's load listener;
     * safe from any thread (the work runs on the server thread), and a no-op while no server runs the tree.
     */
    public static void modeChanged(TreeSpec tree) {
        TreeSpec.Live live = tree.live();
        if (live == null) {
            return;
        }
        MinecraftServer server = live.server();
        if (server == null) {
            applyMode(null, tree);
        } else {
            server.execute(() -> applyMode(server, tree));
        }
    }

    // The live data is bound to the server it was loaded for.
    @SuppressWarnings("ReferenceEquality")
    private static void applyMode(@Nullable MinecraftServer server, TreeSpec tree) {
        TreeSpec.Live live = tree.live();
        if (live == null || live.server() != server) {
            return;
        }
        if (!tree.active()) {
            Waiters.wakeAll(tree);
        }
        if (server != null) {
            ResearchSync.sendTree(server, tree);
        }
    }

    /**
     * {@code player} logged in: their team in every tree is looked up again (it may have changed while they were away
     * without an event), machines they own wake when it did, and they get an {@link UnlockSnapshot} of every tree.
     * Lib's loader glue calls it.
     */
    @ApiStatus.Internal
    public static void playerLoggedIn(ServerPlayer player) {
        MinecraftServer server = player.serverLevel().getServer();
        boolean changed = false;
        for (TreeSpec tree : all()) {
            changed |= data(server, tree).recheck(player.getUUID());
        }
        if (changed) {
            Waiters.teamChanged(player.getUUID());
        }
        ResearchSync.sendAll(server, player);
    }

    /**
     * {@code player} earned the displayed advancement {@code id}: in every tree that gives points for advancements, the
     * first time anyone on the player's team earns it, the team gets {@link TreeSpec#advancementPoints}. Lib's loader
     * glue calls it, for advancements with a display only (recipe unlocks have none).
     */
    @ApiStatus.Internal
    public static void advancementEarned(ServerPlayer player, ResourceLocation id) {
        MinecraftServer server = player.serverLevel().getServer();
        for (TreeSpec tree : all()) {
            long points = tree.advancementPoints();
            if (points <= 0 || !tree.active()) {
                continue;
            }
            ResearchState team = data(server, tree).stateOf(player.getUUID());
            if (Research.see(team, Research.SEEN_ADVANCEMENTS, id)) {
                Research.addPoints(team, points);
            }
        }
    }

    /**
     * Ends registration and returns every tree, for Lib's loader glue registering their datapack registries; later
     * {@link #register} calls throw.
     */
    @ApiStatus.Internal
    public static List<TreeSpec> closeRegistration() {
        synchronized (TREES) {
            closed = true;
            return new ArrayList<>(TREES.values());
        }
    }

    /** Sets where a server's data of a tree is loaded from; Lib calls it once during init. */
    @ApiStatus.Internal
    public static void setDataSource(BiFunction<MinecraftServer, SavedDataType<ResearchData>, ResearchData> source) {
        dataSource = source;
    }

    /**
     * Sets how research's payloads reach a player; Lib's loader glue sends only to connections that negotiated the
     * payload, so a player without Lib's research channel (a GameTest's mock connection) is skipped.
     */
    @ApiStatus.Internal
    public static void setSender(BiConsumer<ServerPlayer, CustomPacketPayload> value) {
        sender = value;
    }

    /** Sends {@code payload} to {@code player} through the installed sender. */
    static void send(ServerPlayer player, CustomPacketPayload payload) {
        sender.accept(player, payload);
    }

    /** Forgets every server-bound cache and waiting machine; Lib calls it when a server stops. */
    @ApiStatus.Internal
    public static void serverStopped() {
        for (TreeSpec tree : all()) {
            tree.live(null);
        }
        Waiters.clear();
    }
}
