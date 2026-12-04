package dev.silencebound.maxtech.storage.research;

import dev.silencebound.maxtech.lib.api.research.Gate;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchData;
import dev.silencebound.maxtech.lib.api.research.ResearchListener;
import dev.silencebound.maxtech.lib.api.research.ResearchMode;
import dev.silencebound.maxtech.lib.api.research.ResearchOption;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.research.ResearchTrees;
import dev.silencebound.maxtech.lib.api.research.TreeSpec;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.machine.MachineKind;
import dev.silencebound.maxtech.storage.machine.MachineRuns;
import dev.silencebound.maxtech.storage.machine.StorageMachineBlockEntity;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.research.puzzle.PuzzleSessions;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Storage's research tree on Lib's research engine (PRD 7.2, Research; owner decisions 2026-10-03 and 2026-12-01): the
 * tree {@code maxtech_storage:research} with its {@code task} and {@code puzzle} options, the preset as Lib's mode and
 * scale, and the Storage events that count towards it. A node completes by any one of its options once every node it
 * requires is complete ({@link Research}). Points come from discovery (each item or fluid entering one of the team's
 * networks for the first time), advancements and the point sources; every {@code research.skipTokens.pointsPerToken}
 * points earned also give a skip token. The preset {@code off} unlocks everything and counts nothing. Progress is per
 * Lib team ({@link dev.silencebound.maxtech.lib.api.team.Teams}); saves from before the move are imported by
 * {@link LegacyResearchImport}. Server thread only, but for {@link #TREE}, {@link #gate} and {@link #configLoaded}.
 */
public final class StorageResearch {
    public static final String COMPLETE_KEY = "message.maxtech_storage.research.complete";
    /** The one line a bulk grant posts instead of one per entry; {@code %s} is the number of entries. */
    public static final String COMPLETE_MANY_KEY = "message.maxtech_storage.research.complete_many";
    /** The branch of GameTest-only nodes (gametest resources); never listed in messages or on the research screen. */
    public static final String TEST_BRANCH = "test";
    public static final String TOKEN_KEY = "message.maxtech_storage.research.token";
    /** The seen set of item ids the team's networks discovered. */
    public static final String DISCOVERED_ITEMS = "discovered_items";
    /** The seen set of fluid ids the team's networks discovered. */
    public static final String DISCOVERED_FLUIDS = "discovered_fluids";
    /** The seen set of block ids the team scanned. */
    public static final String SCANNED = "scanned";
    /** The seen set of item ids the team analysed. */
    public static final String ANALYSED = "analysed";
    /** The highest tier of Storage's tier ladder (PRD 7.2: 0 local to 5 endgame). */
    public static final int MAX_TIER = 5;

    /** Storage's tree; registered by {@link #init}. */
    public static final TreeSpec TREE = spec().build();

    private static final Map<ResourceLocation, Gate> GATES = new ConcurrentHashMap<>();
    private static volatile @Nullable MinecraftServer server;
    /** Sees every message told to a team, for GameTests (the player list cannot take a test player). */
    private static volatile @Nullable BiConsumer<ResearchState, Component> messageWatcher;

    private StorageResearch() {
    }

    private static TreeSpec.Builder spec() {
        TreeSpec.Builder builder = TreeSpec.builder(MaxtechStorage.id("research")).option(TaskOption.TYPE)
                .option(PuzzleOption.TYPE).mode(StorageResearch::mode).scale(StorageResearch::scale)
                .pointsPerToken(StorageServerConfig.RESEARCH_POINTS_PER_TOKEN)
                .advancementPoints(StorageServerConfig.RESEARCH_ADVANCEMENT_POINTS).tiers(0, MAX_TIER)
                .legacyImport(LegacyResearchImport::load);
        for (Map.Entry<ResourceLocation, ResourceLocation> rename : ResearchRenames.RENAMED.entrySet()) {
            builder.rename(rename.getKey(), rename.getValue());
        }
        for (Map.Entry<ResourceLocation, ResourceLocation> gated : ResearchRenames.GATED.entrySet()) {
            builder.gated(gated.getKey(), gated.getValue());
        }
        return builder;
    }

    /** Registers the tree and hooks research into the network, machine and puzzle events; once, at construction. */
    public static void init() {
        ResearchTrees.register(TREE);
        NetworkState.observeNetworks(NetworkResearch::new);
        MachineRuns.listen(StorageResearch::machineRun);
        PuzzleSessions.onSolved(StorageResearch::puzzleSolved);
        Research.addListener(TREE, new Messages());
        Platform.get().lifecycle().onServerStarting(started -> server = started);
        Platform.get().lifecycle().onServerStopped(stopped -> server = null);
    }

    /**
     * The server config was loaded or edited: the preset, and with it the tree's mode, may have changed. Any thread.
     */
    public static void configLoaded() {
        ResearchTrees.modeChanged(TREE);
    }

    public static ResearchPreset preset() {
        return StorageServerConfig.RESEARCH_PRESET.get();
    }

    /** The preset as Lib's mode. */
    public static ResearchMode mode() {
        return switch (preset()) {
            case OFF -> ResearchMode.OFF;
            case RELAXED -> ResearchMode.RELAXED;
            case STANDARD -> ResearchMode.STANDARD;
            case EXPERT -> ResearchMode.EXPERT;
        };
    }

    /** Whether research counts anything; false at the {@code off} preset. */
    public static boolean active() {
        return preset() != ResearchPreset.OFF;
    }

    /** The preset's multiplier of task numbers, point costs and points per token. */
    public static double scale() {
        return ResearchScaling.scale(preset(), StorageServerConfig.RESEARCH_RELAXED_SCALE.getAsDouble(),
                StorageServerConfig.RESEARCH_EXPERT_SCALE.getAsDouble());
    }

    /** The gate of {@code unlock}, a node id or an unlock id ({@link ResearchGates}); any thread. */
    public static Gate gate(ResourceLocation unlock) {
        return GATES.computeIfAbsent(unlock, id -> ResearchTrees.gate(TREE, id));
    }

    /** The tree as loaded on {@code server}. */
    public static ResearchTree tree(MinecraftServer server) {
        return TREE.index(server.registryAccess());
    }

    /** Every team's progress on {@code server}. */
    public static ResearchData data(MinecraftServer server) {
        return Research.data(server, TREE);
    }

    /** {@code player}'s team's progress. */
    public static ResearchState team(ServerPlayer player) {
        return data(player.serverLevel().getServer()).stateOf(player.getUUID());
    }

    /** The progress of the team of {@code owner} (a network's or machine's owner), or null for an unowned thing. */
    public static @Nullable ResearchState team(MinecraftServer server, OwnerRecord owner) {
        return owner.isOwned() ? data(server).stateOf(owner.owner()) : null;
    }

    /** Whether {@code owner} (a machine's or network's owner) belongs to {@code team}. */
    public static boolean inTeam(ResearchState team, OwnerRecord owner) {
        return owner.isOwned() && team.data().stateOf(owner.owner()) == team;
    }

    /** Whether completing {@code entry} can grant {@code unlock}: it is that node or lists it among its unlocks. */
    public static boolean grants(ResearchTree.Entry entry, ResourceLocation unlock) {
        return entry.id().equals(unlock) || entry.entry().unlocks().contains(unlock);
    }

    /**
     * Opens option {@code option} of {@code entry} (a puzzle) for {@code player}, whose team is {@code team}; solving
     * it completes the node for the team. A puzzle that is not registered or not enabled is no such option.
     */
    public static Research.Result startPuzzle(ServerPlayer player, ResearchState team, ResearchTree.Entry entry,
            int option) {
        Research.Result refused = refusal(team, entry);
        if (refused != null) {
            return refused;
        }
        List<ResearchOption> options = entry.entry().anyOf();
        if (option < 0 || option >= options.size() || !(options.get(option) instanceof PuzzleOption puzzle)
                || !puzzle.offered()) {
            return Research.Result.NO_SUCH_OPTION;
        }
        return PuzzleSessions
                .start(player, entry.id(), puzzle.puzzle(), player.getRandom().nextLong(), puzzle.playedDifficulty())
                .isPresent() ? Research.Result.DONE : Research.Result.NO_SUCH_OPTION;
    }

    /** {@link #startPuzzle(ServerPlayer, ResearchState, ResearchTree.Entry, int)} for node {@code node}. */
    public static Research.Result startPuzzle(ServerPlayer player, ResourceLocation node, int option) {
        Optional<ResearchTree.Entry> entry = tree(player.serverLevel().getServer()).entry(node);
        return entry.isEmpty() ? Research.Result.UNKNOWN_ENTRY : startPuzzle(player, team(player), entry.get(), option);
    }

    private static Research.@Nullable Result refusal(ResearchState team, ResearchTree.Entry entry) {
        if (!TREE.active()) {
            return Research.Result.OFF;
        }
        if (Research.isComplete(team, entry)) {
            return Research.Result.ALREADY_COMPLETE;
        }
        return Research.isAvailable(team, entry) ? null : Research.Result.REQUIRES_OTHERS;
    }

    /** A solved puzzle completes its node when the node still offers that puzzle at that difficulty. */
    private static void puzzleSolved(ServerPlayer player, ResourceLocation node, ResourceLocation puzzle,
            int difficulty) {
        ResearchState team = team(player);
        Optional<ResearchTree.Entry> entry = team.data().index().entry(node);
        if (entry.isEmpty()) {
            return;
        }
        for (ResearchOption option : entry.get().entry().anyOf()) {
            if (option instanceof PuzzleOption offered && offered.puzzle().equals(puzzle) && offered.offered()
                    && offered.playedDifficulty() <= difficulty) {
                Research.complete(team, node, offered);
                return;
            }
        }
    }

    /** A key entered one of the team's networks for the first time in that network; new kinds give points. */
    static void entered(ResearchState team, StoredKey<?> key) {
        boolean added = switch (key.key()) {
            case ItemKey item -> Research.see(team, DISCOVERED_ITEMS, BuiltInRegistries.ITEM.getKey(item.item()));
            case FluidKey fluid -> Research.see(team, DISCOVERED_FLUIDS, BuiltInRegistries.FLUID.getKey(fluid.fluid()));
            default -> false;
        };
        if (added) {
            Research.addPoints(team, StorageServerConfig.RESEARCH_DISCOVERY_POINTS.getAsLong());
        }
    }

    /** A machine finished a run: machine, refine and processor tasks of its owner's team. */
    private static void machineRun(ServerLevel level, StorageMachineBlockEntity machine, OwnerRecord owner,
            MachineKind kind, Optional<String> mode, List<ItemStack> made) {
        if (!active() || !owner.isOwned()) {
            return;
        }
        ResearchState team = data(level.getServer()).stateOf(owner.owner());
        Research.count(team, TaskType.MACHINE_RUNS.getSerializedName(), 1);
        Research.count(team, TaskType.MACHINE_RUNS.getSerializedName() + "/machine/" + kind.id(), 1);
        long processors = 0;
        long total = 0;
        for (ItemStack stack : made) {
            total += stack.getCount();
            if (stack.is(ResearchContent.PROCESSORS)) {
                processors += stack.getCount();
            }
        }
        if (mode.isPresent() && mode.get().equals("refine")) {
            Research.count(team, TaskType.REFINE_AMOUNT.getSerializedName(), total);
        }
        Research.count(team, TaskType.PROCESSORS_MADE.getSerializedName(), processors);
    }

    /** Sets (or with null clears) a watcher of the messages told to teams; for GameTests. */
    public static void watchMessages(@Nullable BiConsumer<ResearchState, Component> watcher) {
        messageWatcher = watcher;
    }

    /**
     * Runs {@code grant}, which completes many entries at once (the showcase's "every research"), and tells the team's
     * online members one line for all of them instead of one per entry. A single entry gets its normal line. Server
     * thread only; not reentrant.
     */
    public static void bulk(ResearchState team, Runnable grant) {
        Messages.bulk(team, grant);
    }

    /** Tells a team's online members what their research came to. */
    private static final class Messages implements ResearchListener {
        private static boolean collecting;
        private static int collected;
        private static ResearchTree.@Nullable Entry lastCollected;

        static void bulk(ResearchState team, Runnable grant) {
            collecting = true;
            collected = 0;
            lastCollected = null;
            try {
                grant.run();
            } finally {
                collecting = false;
                ResearchTree.Entry only = lastCollected;
                lastCollected = null;
                if (collected == 1 && only != null) {
                    tell(team, complete(only));
                } else if (collected > 1) {
                    tell(team, Component.translatable(COMPLETE_MANY_KEY, collected));
                }
            }
        }

        private static Component complete(ResearchTree.Entry entry) {
            return Component.translatable(COMPLETE_KEY, Component.translatable(ResearchTexts.nameKey(entry.id())));
        }

        @Override
        public void completed(ResearchState team, ResearchTree.Entry entry) {
            if (collecting) {
                if (!entry.entry().branch().equals(TEST_BRANCH)) {
                    collected++;
                    lastCollected = entry;
                }
                return;
            }
            tell(team, complete(entry));
        }

        @Override
        public void tokenEarned(ResearchState team) {
            if (collecting) {
                return;
            }
            tell(team, Component.translatable(TOKEN_KEY));
        }

        private static void tell(ResearchState team, Component message) {
            BiConsumer<ResearchState, Component> watcher = messageWatcher;
            if (watcher != null) {
                watcher.accept(team, message);
            }
            MinecraftServer running = server;
            if (running == null) {
                return;
            }
            for (ServerPlayer player : running.getPlayerList().getPlayers()) {
                if (team.data().stateOf(player.getUUID()) == team) {
                    player.sendSystemMessage(message);
                }
            }
        }
    }
}
