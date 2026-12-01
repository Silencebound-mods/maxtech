package dev.silencebound.maxtech.lib.api.research;

import dev.silencebound.maxtech.lib.api.team.Teams;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.ApiStatus;

/**
 * The registered research trees. A mod registers its {@link TreeSpec} once during mod construction; Lib then registers
 * the tree's synced datapack registry, keeps its progress per world and keeps every tree's owner lookups in step with
 * {@link Teams} changes. Registering after registries were set up throws, since the tree's registry could no longer
 * load.
 * <p>
 * Threading: {@link #register} and {@link #gate} from any thread; the rest on the server thread.
 */
@ApiStatus.Experimental
public final class ResearchTrees {
    private static final Map<ResourceLocation, TreeSpec> TREES = new LinkedHashMap<>();
    private static volatile boolean closed;
    private static volatile BiFunction<MinecraftServer, SavedDataType<ResearchData>, ResearchData> dataSource = (server,
            type) -> {
        throw new IllegalStateException("MaxTech Lib has not set up research saved data yet");
    };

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
        tree.live(new TreeSpec.Live(server, data));
        return data;
    }

    /** Uses {@code data} as {@code tree}'s live data without a server; tests only. */
    static void attach(TreeSpec tree, ResearchData data, ResearchTree index) {
        data.index(index);
        tree.live(new TreeSpec.Live(null, data));
    }

    private static void teamChanged(UUID player) {
        for (TreeSpec tree : all()) {
            TreeSpec.Live live = tree.live();
            if (live != null) {
                live.data().teamChanged(player);
            }
        }
        Waiters.teamChanged(player);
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

    /** Forgets every server-bound cache and waiting machine; Lib calls it when a server stops. */
    @ApiStatus.Internal
    public static void serverStopped() {
        for (TreeSpec tree : all()) {
            tree.live(null);
        }
        Waiters.clear();
    }
}
