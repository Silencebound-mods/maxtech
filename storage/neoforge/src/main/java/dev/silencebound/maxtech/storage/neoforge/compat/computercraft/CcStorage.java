package dev.silencebound.maxtech.storage.neoforge.compat.computercraft;

import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.storage.api.StorageContents;
import dev.silencebound.maxtech.storage.api.StorageNetwork;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.crafting.Craftables;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.CraftingMode;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.job.JobRun;
import dev.silencebound.maxtech.storage.crafting.job.JobState;
import dev.silencebound.maxtech.storage.crafting.job.QueueBackgroundCrafting;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternItem;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipeIndex;
import dev.silencebound.maxtech.storage.crafting.request.CraftingSession;
import dev.silencebound.maxtech.storage.crafting.request.RequestPayloads;
import dev.silencebound.maxtech.storage.crafting.stock.BackgroundCrafting;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.ResourcePicks;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.terminal.ResourceDescriptions;
import dev.silencebound.maxtech.storage.world.WorldActors;
import it.unimi.dsi.fastutil.ints.Int2LongMap;
import it.unimi.dsi.fastutil.ints.Int2LongMaps;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;

/**
 * What the controller peripheral does, without any CC: Tweaked type, so the {@code cc_*} GameTests call it directly.
 * Every method takes the controller block the computer touches and works as that block's owner would at a terminal: the
 * network's {@link NetworkState#accessLevel} for the owner's stand-in player ({@link WorldActors}), which is the
 * security module's rule when the network has one and owner security otherwise. Reading needs {@link AccessLevel#VIEW},
 * requesting a craft {@link AccessLevel#CRAFT}. Reads come from the network's index snapshot and pattern registry:
 * taking the snapshot copies the totals once after a change (shared with other readers), and a page then walks it only
 * as far as it returns. Crafts go through Storage's background crafting ({@link QueueBackgroundCrafting}, the path
 * stock keepers and logic controllers use), so they plan on the worker pool, honour the network's automation limits and
 * queue as ordinary jobs. Server thread only; nothing here ticks.
 */
// Items and fluids are registry singletons.
@SuppressWarnings("ReferenceEquality")
public final class CcStorage {
    /** CC: Tweaked's mod id. */
    public static final String MOD_ID = "computercraft";
    /** Entries a page returns when the script names no limit. */
    public static final int DEFAULT_PAGE = 100;
    /** Most entries one call returns, whatever limit the script names. */
    public static final int MAX_PAGE = 500;
    /** Most jobs {@link #jobs} lists. */
    public static final int MAX_JOBS = 100;
    /** Most amount one craft request may name, as at a terminal. */
    public static final long MAX_AMOUNT = CraftingSession.MAX_AMOUNT;
    private static final int RECENT = 256;
    private static volatile @Nullable Boolean enabledOverride;
    private static final Map<ServerLevel, Map<UUID, String>> ENDED = new WeakHashMap<>();

    private CcStorage() {
    }

    /** Whether controllers expose the peripheral: the server config, or {@code overrideEnabled} in tests. */
    public static boolean enabled() {
        Boolean forced = enabledOverride;
        return forced != null ? forced : StorageServerConfig.COMPUTERCRAFT_ENABLED.getAsBoolean();
    }

    /** Forces {@link #enabled()} to {@code value}, or null to follow the config again; for tests. */
    public static void overrideEnabled(@Nullable Boolean value) {
        enabledOverride = value;
    }

    /** A refusal the script should see as an error: no access, a bad argument, no network. */
    public static final class CcError extends Exception {
        private static final long serialVersionUID = 1L;

        public CcError(String message) {
            super(message);
        }

        @Override
        public String getMessage() {
            return Objects.requireNonNullElse(super.getMessage(), "");
        }
    }

    // ---- access ----

    /** The network behind {@code host} if its owner has at least {@code needed} there; else the reason as an error. */
    public static NetworkState network(ControllerBlockEntity host, AccessLevel needed) throws CcError {
        // Any block of the controller multiblock works; the primary holds the network.
        ControllerBlockEntity primary = host.primary();
        NetworkState network = (primary == null ? host : primary).network();
        if (network == null || !(host.getLevel() instanceof ServerLevel level)) {
            throw new CcError("this controller is not part of a storage network");
        }
        if (network.status() != StorageNetwork.Status.ONLINE) {
            throw new CcError("the storage network is paused (part of it is not loaded)");
        }
        ServerPlayer actor = WorldActors.get().player(level, host.ownerRecord());
        AccessLevel have = network.accessLevel(actor);
        if (!have.atLeast(needed)) {
            throw new CcError("access denied: the network's security gives this controller's owner "
                    + have.getSerializedName() + " access, " + needed.getSerializedName() + " is needed");
        }
        return network;
    }

    // ---- reading ----

    /** The network in a few numbers. */
    public static Map<String, Object> info(ControllerBlockEntity host) throws CcError {
        NetworkState network = network(host, AccessLevel.VIEW);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", network.name());
        out.put("powered", network.isPowered());
        out.put("generation", network.contents().generation());
        out.put("distinct", network.contents().size());
        out.put("cpus", JobQueue.cpus(network));
        out.put("freeCpus", JobQueue.freeCpus(network));
        return out;
    }

    /**
     * One page of what the network holds: {@code offset} entries skipped, at most {@code limit} returned (default
     * {@link #DEFAULT_PAGE}, never over {@link #MAX_PAGE}), of one {@code kind} ("item", "fluid" or another stored
     * kind's id, such as {@code maxtech_lib:mekanism_chemical}) or every kind. The order is stable while
     * {@code generation} does not change.
     */
    public static Map<String, Object> list(ControllerBlockEntity host, int offset, int limit, @Nullable String kind)
            throws CcError {
        NetworkState network = network(host, AccessLevel.VIEW);
        ResourceType<?> only = kind(kind);
        StorageContents.Snapshot snapshot = network.contents().snapshot();
        int max = page(limit);
        int skip = Math.max(0, offset);
        List<Object> items = new ArrayList<>(Math.min(max, snapshot.totals().size()));
        boolean more = false;
        int seen = 0;
        ObjectIterator<Int2LongMap.Entry> it = Int2LongMaps.fastIterator(snapshot.totals());
        while (it.hasNext()) {
            Int2LongMap.Entry entry = it.next();
            StoredKey<?> key = network.storedKey(entry.getIntKey());
            if (key == null || !listed(key, only)) {
                continue;
            }
            if (seen++ < skip) {
                continue;
            }
            if (items.size() == max) {
                more = true;
                break;
            }
            Map<String, Object> row = describe(key);
            row.put("count", entry.getLongValue());
            items.add(row);
        }
        return page(snapshot.generation(), skip, more, items);
    }

    /**
     * One page of what the network can craft (some pattern or generator or Recipe Book recipe makes it), like
     * {@link #list}.
     */
    public static Map<String, Object> listCraftable(ControllerBlockEntity host, int offset, int limit,
            @Nullable String kind) throws CcError {
        NetworkState network = network(host, AccessLevel.VIEW);
        ResourceType<?> only = kind(kind);
        int max = page(limit);
        int skip = Math.max(0, offset);
        List<Object> items = new ArrayList<>(Math.min(max, 64));
        boolean more = false;
        int seen = 0;
        Set<StoredKey<?>> patterned = network.patterns().craftableKeys();
        RecipeIndex book = network.recipes().snapshot();
        List<StoredKey<?>> all = new ArrayList<>(patterned);
        for (StoredKey<?> key : book.outputs()) {
            if (!patterned.contains(key)) {
                all.add(key);
            }
        }
        for (StoredKey<?> key : all) {
            if (!listed(key, only)) {
                continue;
            }
            if (seen++ < skip) {
                continue;
            }
            if (items.size() == max) {
                more = true;
                break;
            }
            items.add(describe(key));
        }
        // The index is a new object whenever the book's recipes, workers or links change.
        return page(31 * network.patterns().generation() + System.identityHashCode(book), skip, more, items);
    }

    /**
     * What the network holds of the item or fluid {@code name}, all variants (with data components) added up; fluids in
     * mB. {@code kind} limits it to "item" or "fluid" when both registries know the name. A resource of another stored
     * kind (a chemical, in mB) is counted by its id when {@code kind} names its kind, or when no item or fluid has the
     * name. O(distinct keys).
     */
    public static long count(ControllerBlockEntity host, String name, @Nullable String kind) throws CcError {
        NetworkState network = network(host, AccessLevel.VIEW);
        ResourceType<?> only = kind(kind);
        ResourceLocation id = id(name);
        if (only != null && only != ResourceTypes.ITEM && only != ResourceTypes.FLUID) {
            return network.contents().amount(other(only, id, name));
        }
        Item item = only == ResourceTypes.FLUID ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        Fluid fluid = only == ResourceTypes.ITEM ? null : BuiltInRegistries.FLUID.getOptional(id).orElse(null);
        if (fluid == Fluids.EMPTY) {
            fluid = null;
        }
        if (item == null && fluid == null) {
            Optional<StoredKey<?>> other = only == null ? ResourcePicks.otherById(id) : Optional.empty();
            if (other.isPresent()) {
                return network.contents().amount(other.get());
            }
            throw new CcError("unknown " + kindName(only) + ": " + name);
        }
        long total = 0;
        ObjectIterator<Int2LongMap.Entry> it = Int2LongMaps.fastIterator(network.contents().snapshot().totals());
        while (it.hasNext()) {
            Int2LongMap.Entry entry = it.next();
            Object key = StorageKeys.inner(network.storedKey(entry.getIntKey()));
            boolean match = key instanceof ItemKey itemKey
                    ? itemKey.item() == item
                    : key instanceof FluidKey fluidKey && fluidKey.fluid() == fluid;
            if (match) {
                total += entry.getLongValue();
            }
        }
        return total;
    }

    /**
     * What the network holds of everything in the item, fluid or other kind's tag {@code tag} ("c:ingots/iron", a
     * leading "#" is fine), counted as {@link #count}. A tag nothing is in counts 0.
     */
    public static long countByTag(ControllerBlockEntity host, String tag, @Nullable String kind) throws CcError {
        NetworkState network = network(host, AccessLevel.VIEW);
        ResourceType<?> only = kind(kind);
        ResourceLocation id = id(tag.startsWith("#") ? tag.substring(1) : tag);
        TagKey<Item> items = TagKey.create(Registries.ITEM, id);
        TagKey<Fluid> fluids = TagKey.create(Registries.FLUID, id);
        long total = 0;
        ObjectIterator<Int2LongMap.Entry> it = Int2LongMaps.fastIterator(network.contents().snapshot().totals());
        while (it.hasNext()) {
            Int2LongMap.Entry entry = it.next();
            StoredKey<?> key = network.storedKey(entry.getIntKey());
            if (key == null || !listed(key, only)) {
                continue;
            }
            boolean in = switch (key.key()) {
                case ItemKey stack -> BuiltInRegistries.ITEM.wrapAsHolder(stack.item()).is(items);
                case FluidKey fluid -> BuiltInRegistries.FLUID.wrapAsHolder(fluid.fluid()).is(fluids);
                default -> ResourceDescriptions.tags(key).contains(id);
            };
            if (in) {
                total += entry.getLongValue();
            }
        }
        return total;
    }

    /** Whether the network can craft the plain (no data components) item, fluid or other resource {@code name}. */
    public static boolean isCraftable(ControllerBlockEntity host, String name, @Nullable String kind) throws CcError {
        NetworkState network = network(host, AccessLevel.VIEW);
        return Craftables.isCraftable(network, key(name, kind));
    }

    // ---- crafting ----

    /**
     * Asks for {@code amount} of the plain item, fluid or other resource {@code name}, as a stock keeper does: planned
     * on the worker pool, then queued as a background job that waits for a CPU the network keeps free for automation,
     * at most the network's per-job maximum (the answer's {@code amount} says how much). Needs
     * {@link AccessLevel#CRAFT}. {@code done} is called once on the server thread, never inside this call: with the new
     * job ({@code job} is its id) and no error, or with an error text when the plan failed. Returns an error text
     * instead (and never calls {@code done}) when the request is refused now: not craftable, crafting automation off
     * (classic mode), or the planner busy; null when taken.
     */
    public static @Nullable String requestCraft(ControllerBlockEntity host, String name, @Nullable String kind,
            long amount, BiConsumer<@Nullable Map<String, Object>, @Nullable String> done) throws CcError {
        NetworkState network = network(host, AccessLevel.CRAFT);
        if (amount < 1 || amount > MAX_AMOUNT) {
            throw new CcError("amount must be between 1 and " + MAX_AMOUNT);
        }
        StoredKey<?> key = network.interned(key(name, kind));
        if (!Craftables.isCraftable(network, key)) {
            return "not craftable: no pattern makes " + name;
        }
        if (!CraftingMode.current().extended()) {
            return "crafting from computers is off while crafting runs in classic mode";
        }
        ServerLevel level = network.level();
        long capped = network.craftLimits().cap(amount);
        UUID[] queued = new UUID[1];
        boolean taken = QueueBackgroundCrafting.INSTANCE.submit(network,
                new BackgroundCrafting.Request(key, amount, 0, 0, host.ownerRecord()), outcome -> {
                    UUID id = queued[0];
                    if (id == null) {
                        done.accept(null, "the craft could not be planned or started");
                    } else {
                        ended(level, id, outcome.name().toLowerCase(Locale.ROOT));
                    }
                }, id -> {
                    queued[0] = id;
                    Map<String, Object> job = new LinkedHashMap<>();
                    job.put("job", id.toString());
                    job.put("amount", capped);
                    job.put("requested", amount);
                    done.accept(job, null);
                });
        return taken ? null : "the planner is busy; try again";
    }

    /** Remembers how a job ended, for {@link #job}: the job leaves the level's data once it is over. */
    static void ended(ServerLevel level, UUID id, String state) {
        Map<UUID, String> map = ENDED.computeIfAbsent(level, l -> new LinkedHashMap<>(16, 0.75f, false) {
            private static final long serialVersionUID = 1L;

            @Override
            protected boolean removeEldestEntry(Map.Entry<UUID, String> eldest) {
                return size() > RECENT;
            }
        });
        map.put(id, state);
    }

    /**
     * The state of the job {@code id}, or null for one this network never ran, or ran before a restart. A job that is
     * over answers with {@code state} done, partial or cancelled and {@code finished}.
     */
    public static @Nullable Map<String, Object> job(ControllerBlockEntity host, String id) throws CcError {
        NetworkState network = network(host, AccessLevel.VIEW);
        UUID uuid;
        try {
            uuid = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new CcError("not a job id: " + id);
        }
        for (CraftingJob job : JobQueue.jobsOn(network)) {
            if (job.id().equals(uuid)) {
                return describe(network, job);
            }
        }
        Map<UUID, String> ended = ENDED.get(network.level());
        String state = ended == null ? null : ended.get(uuid);
        if (state == null) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("job", id);
        out.put("state", state);
        out.put("finished", true);
        return out;
    }

    /** The network's unfinished jobs, newest first, at most {@link #MAX_JOBS}. */
    public static List<Object> jobs(ControllerBlockEntity host) throws CcError {
        NetworkState network = network(host, AccessLevel.VIEW);
        List<CraftingJob> jobs = new ArrayList<>(JobQueue.jobsOn(network));
        jobs.sort((a, b) -> Long.compare(b.created(), a.created()));
        List<Object> out = new ArrayList<>(Math.min(jobs.size(), MAX_JOBS));
        for (int i = 0; i < jobs.size() && out.size() < MAX_JOBS; i++) {
            // Jobs are never made for energy or unknown resources; one of them (a hand-edited save) is left out, as on
            // the terminal.
            if (StorageKeys.storable(jobs.get(i).key())) {
                out.add(describe(network, jobs.get(i)));
            }
        }
        return out;
    }

    private static Map<String, Object> describe(NetworkState network, CraftingJob job) {
        JobRun run = JobQueue.progress(network.level(), job.id());
        long crafts = 0;
        long left = 0;
        for (int i = 0; i < job.steps().size(); i++) {
            crafts += Math.max(0, job.steps().get(i).crafts());
            left += left(job, run, i);
        }
        Map<String, Object> out = describe(job.key());
        out.put("job", job.id().toString());
        out.put("amount", job.amount());
        out.put("state", job.state().getSerializedName());
        out.put("finished", job.state().finished());
        out.put("crafts", crafts);
        out.put("craftsLeft", left);
        out.put("progress", crafts == 0 ? 0.0 : (double) (crafts - left) / crafts);
        List<RequestPayloads.Stuck> stuck = CraftingSession.stuck(network, job, run);
        if (!stuck.isEmpty()) {
            out.put("stuck", stuck.getFirst().reason().name().toLowerCase(Locale.ROOT));
        }
        return out;
    }

    /** Crafts step {@code step} still has to run, as the job view counts them. */
    private static long left(CraftingJob job, @Nullable JobRun run, int step) {
        CraftingJob.Step s = job.steps().get(step);
        if (s.crafts() <= 0 || job.state() == JobState.DONE) {
            return 0;
        }
        if (run == null) {
            return s.crafts();
        }
        long perCraft = Math.max(1, Math.ceilDiv(s.toCraft(), s.crafts()));
        return Math.max(0, s.crafts() - run.received(step) / perCraft);
    }

    // ---- names ----

    /**
     * {@code name}, {@code displayName}, {@code kind} and {@code data} (whether it has data components) of a key; the
     * same fields as before stored keys. {@code kind} is "item" or "fluid", else the kind's id; {@code name} is the
     * resource's registry id ({@code mekanism:hydrogen}), or the kind id for a key without one.
     */
    static Map<String, Object> describe(StoredKey<?> key) {
        Map<String, Object> row = new HashMap<>(8);
        row.put("name", name(key));
        row.put("displayName", PatternItem.name(key).getString());
        row.put("kind",
                key.type() == ResourceTypes.ITEM
                        ? "item"
                        : key.type() == ResourceTypes.FLUID ? "fluid" : key.typeId().toString());
        row.put("data", StorageKeys.hasComponents(key));
        return row;
    }

    /** The registry id of a key's item, fluid or other resource; the kind id for a key without one. */
    static String name(StoredKey<?> key) {
        return switch (key.key()) {
            case ItemKey item -> BuiltInRegistries.ITEM.getKey(item.item()).toString();
            case FluidKey fluid -> BuiltInRegistries.FLUID.getKey(fluid.fluid()).toString();
            default -> {
                ResourceLocation id = ResourceDescriptions.id(key);
                yield id == null ? key.typeId().toString() : id.toString();
            }
        };
    }

    /** Whether the list calls show {@code key}: a stored key, of {@code only} when that is set. */
    private static boolean listed(StoredKey<?> key, @Nullable ResourceType<?> only) {
        return StorageKeys.storable(key) && (only == null || key.type() == only);
    }

    /** The resource of kind {@code kind} (neither items nor fluids) with registry id {@code id}. */
    private static StoredKey<?> other(ResourceType<?> kind, ResourceLocation id, String name) throws CcError {
        Optional<StoredKey<?>> key = ResourcePicks.byId(kind, id);
        if (key.isEmpty()) {
            throw new CcError("unknown " + kind.id() + ": " + name);
        }
        return key.get();
    }

    private static StoredKey<?> key(String name, @Nullable String kind) throws CcError {
        ResourceType<?> only = kind(kind);
        ResourceLocation id = id(name);
        if (only != null && only != ResourceTypes.ITEM && only != ResourceTypes.FLUID) {
            return other(only, id, name);
        }
        if (only != ResourceTypes.FLUID) {
            Optional<Item> item = BuiltInRegistries.ITEM.getOptional(id);
            if (item.isPresent()) {
                return new StoredKey<>(ResourceTypes.ITEM, ItemKey.of(item.get()));
            }
        }
        if (only != ResourceTypes.ITEM) {
            Optional<Fluid> fluid = BuiltInRegistries.FLUID.getOptional(id);
            if (fluid.isPresent() && fluid.get() != Fluids.EMPTY) {
                return new StoredKey<>(ResourceTypes.FLUID, FluidKey.of(fluid.get()));
            }
        }
        Optional<StoredKey<?>> other = only == null ? ResourcePicks.otherById(id) : Optional.empty();
        if (other.isPresent()) {
            return other.get();
        }
        throw new CcError("unknown " + kindName(only) + ": " + name);
    }

    private static String kindName(@Nullable ResourceType<?> only) {
        return only == null ? "resource" : only == ResourceTypes.FLUID ? "fluid" : "item";
    }

    private static ResourceLocation id(String name) throws CcError {
        ResourceLocation id = ResourceLocation.tryParse(name);
        if (id == null) {
            throw new CcError("not a valid name: " + name);
        }
        return id;
    }

    private static @Nullable ResourceType<?> kind(@Nullable String kind) throws CcError {
        if (kind == null) {
            return null;
        }
        return switch (kind) {
            case "item" -> ResourceTypes.ITEM;
            case "fluid" -> ResourceTypes.FLUID;
            default -> {
                // Another stored kind by its id; never energy (Lib's energy api) and never a kind no mod registers.
                ResourceLocation id = ResourceLocation.tryParse(kind);
                Optional<ResourceType<?>> found = id == null ? Optional.empty() : ResourceTypes.byId(id);
                if (found.isEmpty() || !ResourcePicks.other(found.get())) {
                    throw new CcError("kind must be \"item\", \"fluid\" or the id of a stored kind");
                }
                yield found.get();
            }
        };
    }

    private static int page(int limit) {
        return limit <= 0 ? DEFAULT_PAGE : Math.min(limit, MAX_PAGE);
    }

    private static Map<String, Object> page(long generation, int offset, boolean more, List<Object> items) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("generation", generation);
        out.put("offset", offset);
        out.put("more", more);
        out.put("items", items);
        return out;
    }
}
