package dev.silencebound.maxtech.storage.crafting.recipe;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.Worker;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeIndex;
import dev.silencebound.maxtech.storage.crafting.worker.WorkerHost;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntMaps;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceLinkedOpenHashSet;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * The recipes one storage network plans with (recipe book design, "Planner changes"): its Recipe Book, the workers
 * registered on it, and the {@link RecipeIndex} built from both, plus its {@link GeneratorSource}s, no-input workers
 * listed by the output they make, which counts as craftable without a recipe. Nothing is copied per plan: the index is
 * built again only after the book, the workers or the links changed (the book's {@link RecipeBook#version() version}, a
 * worker registration, another library taking over), and the planner takes it as it is. Like the network it belongs to
 * it is rebuilt with the network and never saved; the book is saved by its library.
 *
 * <p>
 * A network that sees another through a subnet view (M7 C30) also plans with that network's book and counts its workers
 * and generators, one level deep.
 *
 * <p>
 * Devices register their workers as a group under the device ({@link #registerHost}): the network does so when a worker
 * host joins and drops them when it leaves (recipe book PR 5). Workers push their status here when it changes
 * ({@link #statusChanged}); the CPU view and displays (PR 13) {@link #listen} instead of polling.
 *
 * <p>
 * Server thread only; the planner gets the immutable {@link #snapshot()}.
 */
public final class NetworkRecipes {
    /** Told when a worker of this network changes its status; server thread. */
    public interface StatusListener {
        /** {@code worker} went from {@code from} to {@code to}; never called for a status that stayed. */
        void statusChanged(Worker worker, Worker.Status from, Worker.Status to);
    }

    private final Supplier<@Nullable RecipeBook> book;
    private final ObjectArrayList<Worker> workers = new ObjectArrayList<>(0);
    /** The workers each host registered, to drop them together. */
    private final Reference2ObjectOpenHashMap<Object, List<? extends Worker>> hosted = new Reference2ObjectOpenHashMap<>();
    /** Every worker host on the network, also those facing no machine now (auto-detect lists what they face). */
    private final ReferenceLinkedOpenHashSet<Object> hosts = new ReferenceLinkedOpenHashSet<>();
    private final ObjectArrayList<StatusListener> listeners = new ObjectArrayList<>(0);
    private long workerGeneration;
    /** How many workers of this network wait for a result; lets deliveries skip the workers while none do. */
    private int resultWaiters;
    private Supplier<List<NetworkRecipes>> links = List::of;
    /** Generator sources by the output they make; a registered source is in at most one list. */
    private final Object2ObjectOpenHashMap<StoredKey<?>, ObjectArrayList<GeneratorSource>> generators = new Object2ObjectOpenHashMap<>();
    /** The output each registered generator was listed under, to drop it again. */
    private final Reference2ObjectOpenHashMap<GeneratorSource, StoredKey<?>> generatorKeys = new Reference2ObjectOpenHashMap<>();
    private long generatorGeneration;
    /** Bumped whenever {@link #index} is built again. */
    private long indexGeneration;

    private RecipeIndex index = RecipeIndex.EMPTY;
    /** What {@link #index} was built from: the book and its version, the worker generation, and the same per link. */
    private @Nullable RecipeBook indexedBook;
    private long indexedVersion;
    private long indexedWorkers;
    private List<NetworkRecipes> indexedLinks = List.of();
    private Object[] indexedLinkBooks = new Object[0];
    private long[] indexedLinkStamps = new long[0];

    /**
     * @param book
     *            the book of the library serving the network, null without one; asked on every {@link #snapshot()}, so
     *            it must be cheap
     */
    public NetworkRecipes(Supplier<@Nullable RecipeBook> book) {
        this.book = book;
    }

    /**
     * Where the recipe registries of linked networks come from (M7 C30): the owning network's subnet views. Called once
     * by the network.
     */
    public void link(Supplier<List<NetworkRecipes>> source) {
        links = source;
    }

    /** Adds {@code worker}; nothing happens for one registered already. Its recipes plan from the next snapshot. */
    public void register(Worker worker) {
        if (!workers.contains(worker)) {
            workers.add(worker);
            workerGeneration++;
        }
    }

    /** Drops {@code worker}; nothing happens for one never registered. */
    public void unregister(Worker worker) {
        if (workers.remove(worker)) {
            workerGeneration++;
        }
    }

    /**
     * Registers {@code hostWorkers} for {@code host}, replacing what it registered before; an empty list drops them.
     * Their recipes plan from the next snapshot.
     */
    public void registerHost(Object host, List<? extends Worker> hostWorkers) {
        hosts.add(host);
        List<? extends Worker> old = hosted.remove(host);
        if (old != null) {
            for (int i = 0; i < old.size(); i++) {
                workers.remove(old.get(i));
            }
        }
        if (!hostWorkers.isEmpty()) {
            List<? extends Worker> copy = List.copyOf(hostWorkers);
            hosted.put(host, copy);
            for (int i = 0; i < copy.size(); i++) {
                if (!workers.contains(copy.get(i))) {
                    workers.add(copy.get(i));
                }
            }
        }
        if (old != null || !hostWorkers.isEmpty()) {
            workerGeneration++;
        }
    }

    /** Drops every worker {@code host} registered; nothing happens for a host that registered none. */
    public void unregisterHost(Object host) {
        registerHost(host, List.of());
        hosts.remove(host);
    }

    /**
     * The blocks this network's worker hosts face, machine or not, each once, for auto-detection; built on each call (a
     * book listing its detected recipes), never per tick.
     */
    public List<Block> facedBlocks() {
        ObjectArrayList<Block> faced = new ObjectArrayList<>();
        for (Object host : hosts) {
            if (host instanceof WorkerHost worker) {
                for (Block block : worker.facedBlocks()) {
                    if (!faced.contains(block)) {
                        faced.add(block);
                    }
                }
            }
        }
        return faced;
    }

    /** Whether some worker of this network or a linked one runs {@code type}. */
    public boolean anyWorkerRuns(WorkerType type) {
        for (int i = 0; i < workers.size(); i++) {
            if (workers.get(i).runs(type)) {
                return true;
            }
        }
        List<NetworkRecipes> linked = links.get();
        for (int l = 0; l < linked.size(); l++) {
            ObjectArrayList<Worker> theirs = linked.get(l).workers;
            for (int i = 0; i < theirs.size(); i++) {
                if (theirs.get(i).runs(type)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Adds {@code source} under its current output, or lists it again under a new one if it is registered already. A
     * source without an output is kept out of the lists.
     */
    public void registerGenerator(GeneratorSource source) {
        unregisterGenerator(source);
        if (source.output().isPresent()) {
            StoredKey<?> key = source.output().get();
            generators.computeIfAbsent(key, k -> new ObjectArrayList<>()).add(source);
            generatorKeys.put(source, key);
        }
        generatorGeneration++;
    }

    /** Drops {@code source}; nothing happens for one never registered. */
    public void unregisterGenerator(GeneratorSource source) {
        StoredKey<?> key = generatorKeys.remove(source);
        if (key == null) {
            return;
        }
        ObjectArrayList<GeneratorSource> list = generators.get(key);
        if (list != null) {
            list.remove(source);
            if (list.isEmpty()) {
                generators.remove(key);
            }
        }
        generatorGeneration++;
    }

    /** The generator sources making {@code key} on this network, empty when none; read-only. */
    public List<GeneratorSource> generatorsFor(StoredKey<?> key) {
        ObjectArrayList<GeneratorSource> list = generators.get(key);
        return list == null ? List.of() : Collections.unmodifiableList(list);
    }

    /**
     * Every key a generator here or on a linked network makes, with the highest priority among the generators making
     * it, as a copy the planner may read on any thread. Priorities are read live, so a change in a generator's screen
     * counts from the next plan. Allocates; called once per plan.
     */
    public Object2IntMap<StoredKey<?>> generatorPriorities() {
        List<NetworkRecipes> linked = links.get();
        if (generators.isEmpty() && linked.isEmpty()) {
            return Object2IntMaps.emptyMap();
        }
        Object2IntOpenHashMap<StoredKey<?>> all = new Object2IntOpenHashMap<>();
        addGeneratorPriorities(generators, all);
        for (int i = 0; i < linked.size(); i++) {
            addGeneratorPriorities(linked.get(i).generators, all);
        }
        return Object2IntMaps.unmodifiable(all);
    }

    private static void addGeneratorPriorities(
            Object2ObjectOpenHashMap<StoredKey<?>, ObjectArrayList<GeneratorSource>> generators,
            Object2IntOpenHashMap<StoredKey<?>> into) {
        for (var entry : generators.object2ObjectEntrySet()) {
            ObjectArrayList<GeneratorSource> list = entry.getValue();
            for (int i = 0; i < list.size(); i++) {
                int priority = list.get(i).priority();
                if (!into.containsKey(entry.getKey()) || into.getInt(entry.getKey()) < priority) {
                    into.put(entry.getKey(), priority);
                }
            }
        }
    }

    /**
     * Whether the network or a linked one can craft {@code key}: an enabled recipe with a worker makes it, or a
     * generator does. Builds the index again only after a change.
     */
    public boolean isCraftable(StoredKey<?> key) {
        if (!snapshot().recipesFor(key).isEmpty() || generators.containsKey(key)) {
            return true;
        }
        List<NetworkRecipes> linked = links.get();
        for (int i = 0; i < linked.size(); i++) {
            if (linked.get(i).generators.containsKey(key)) {
                return true;
            }
        }
        return false;
    }

    /** Every key {@link #isCraftable} is true for; read-only, a copy when generators or links add keys. */
    public Set<StoredKey<?>> craftableKeys() {
        Set<StoredKey<?>> outputs = snapshot().outputs();
        List<NetworkRecipes> linked = links.get();
        if (generators.isEmpty() && linked.isEmpty()) {
            return outputs;
        }
        ObjectOpenHashSet<StoredKey<?>> all = new ObjectOpenHashSet<>(outputs);
        all.addAll(generators.keySet());
        for (int i = 0; i < linked.size(); i++) {
            all.addAll(linked.get(i).generators.keySet());
        }
        return Collections.unmodifiableSet(all);
    }

    /**
     * Changes whenever what {@link #craftableKeys()} returns may have changed: the index was built again, or a
     * generator here or on a linked network came, went or changed its output. Terminals compare it for equality to
     * refresh their craftable marks.
     */
    public long craftableGeneration() {
        snapshot();
        long total = indexGeneration + generatorGeneration;
        List<NetworkRecipes> linked = links.get();
        for (int i = 0; i < linked.size(); i++) {
            total += linked.get(i).generatorGeneration;
        }
        return total;
    }

    /** The set of linked registries may have changed (a view joined or left): craftable keys are read again. */
    public void linksChanged() {
        generatorGeneration++;
    }

    /** What a worker matches changed (its device's group label): recipes plan against it again. */
    public void workersChanged() {
        workerGeneration++;
    }

    /** Bumped whenever a worker joins, leaves or changes what it runs; views compare it to see a change. */
    public long generation() {
        return workerGeneration;
    }

    /**
     * Moves when a worker of this network or of a linked one joins, leaves or changes, or the links change; views of
     * which recipes have a worker compare it. Compare for equality only.
     */
    public long workerStamp() {
        long total = workerGeneration + generatorGeneration;
        List<NetworkRecipes> linked = links.get();
        for (int i = 0; i < linked.size(); i++) {
            total += linked.get(i).workerGeneration + 1;
        }
        return total;
    }

    /** Adds {@code listener} for status changes of this network's workers; adding one twice adds it once. */
    public void listen(StatusListener listener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    /** Removes {@code listener}; nothing happens for one never added. */
    public void unlisten(StatusListener listener) {
        listeners.remove(listener);
    }

    /** A worker of this network reports that its status went from {@code from} to {@code to}. */
    public void statusChanged(Worker worker, Worker.Status from, Worker.Status to) {
        for (int i = 0; i < listeners.size(); i++) {
            listeners.get(i).statusChanged(worker, from, to);
        }
    }

    /** A worker started ({@code +1}) or stopped ({@code -1}) waiting for a result. */
    public void resultWaiting(int delta) {
        resultWaiters = Math.max(0, resultWaiters + delta);
    }

    /** Whether some worker of this network waits for a result. */
    public boolean anyResultWaiting() {
        return resultWaiters > 0;
    }

    /** This network's own workers, in registration order; read-only. */
    public List<Worker> workers() {
        return Collections.unmodifiableList(workers);
    }

    /**
     * The recipes the planner may use as of now, linked networks' included; the same object while nothing changed.
     * Compares the book, its version and the links; builds the index again only when one of them moved.
     */
    public RecipeIndex snapshot() {
        RecipeBook own = book.get();
        List<NetworkRecipes> linked = links.get();
        refreshDetected(own, linked);
        if (own != indexedBook || (own != null && own.version() != indexedVersion) || workerGeneration != indexedWorkers
                || !sameLinks(linked)) {
            rebuild(own, linked);
        }
        return index;
    }

    /** Lets the books check their detected recipes after a datapack load; one comparison per book otherwise. */
    private static void refreshDetected(@Nullable RecipeBook own, List<NetworkRecipes> linked) {
        WorkerRecipeIndex index = WorkerRecipeIndex.current();
        if (index == null) {
            return;
        }
        if (own != null) {
            own.refreshDetected(index);
        }
        for (int i = 0; i < linked.size(); i++) {
            RecipeBook theirs = linked.get(i).book.get();
            if (theirs != null) {
                theirs.refreshDetected(index);
            }
        }
    }

    private void rebuild(@Nullable RecipeBook own, List<NetworkRecipes> linked) {
        List<Collection<Recipe>> books = new ObjectArrayList<>(1 + linked.size());
        List<Worker> all = new ObjectArrayList<>(workers);
        if (own != null) {
            books.add(own.plannable());
        }
        Object[] linkBooks = new Object[linked.size()];
        long[] stamps = new long[linked.size() * 2];
        for (int i = 0; i < linked.size(); i++) {
            NetworkRecipes other = linked.get(i);
            RecipeBook theirs = other.book.get();
            linkBooks[i] = theirs;
            stamps[2 * i] = theirs == null ? 0 : theirs.version();
            stamps[2 * i + 1] = other.workerGeneration;
            if (theirs != null) {
                books.add(theirs.plannable());
            }
            all.addAll(other.workers);
        }
        index = books.isEmpty() ? RecipeIndex.EMPTY : RecipeIndex.build(books, all);
        indexGeneration++;
        indexedBook = own;
        indexedVersion = own == null ? 0 : own.version();
        indexedWorkers = workerGeneration;
        indexedLinks = List.copyOf(linked);
        indexedLinkBooks = linkBooks;
        indexedLinkStamps = stamps;
    }

    // Registries and books are compared by identity: each belongs to one network or library.
    @SuppressWarnings("ReferenceEquality")
    private boolean sameLinks(List<NetworkRecipes> linked) {
        if (linked.size() != indexedLinks.size()) {
            return false;
        }
        for (int i = 0; i < linked.size(); i++) {
            NetworkRecipes other = linked.get(i);
            if (other != indexedLinks.get(i)) {
                return false;
            }
            RecipeBook theirs = other.book.get();
            if (theirs != indexedLinkBooks[i] || (theirs != null && theirs.version() != indexedLinkStamps[2 * i])
                    || other.workerGeneration != indexedLinkStamps[2 * i + 1]) {
                return false;
            }
        }
        return true;
    }
}
