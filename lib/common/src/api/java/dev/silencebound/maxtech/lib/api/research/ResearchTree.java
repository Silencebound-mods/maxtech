package dev.silencebound.maxtech.lib.api.research;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * A loaded research tree compiled for lookups: its enabled entries in order (tab, branch, order, id), each with an int
 * index, by id and by the unlock ids they grant, each entry's dependants, and the counters (read by options or declared
 * by the spec) with the entries reading each. Disabled entries ({@code "enabled": false}) get no index; what they grant
 * is open for everyone. Built once per registry instance ({@link TreeSpec#index}); datapack registries do not change
 * while a world runs.
 * <p>
 * Threading: immutable after construction; any thread.
 */
@ApiStatus.Experimental
public final class ResearchTree {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int[] NONE = new int[0];

    private final TreeSpec spec;
    /** Weak: {@link TreeSpec}'s index map is keyed weakly by this registry, so the index must not keep it alive. */
    private final @Nullable WeakReference<Registry<ResearchEntry>> registry;
    private final List<Entry> entries;
    private final Map<ResourceLocation, Entry> byId = new HashMap<>();
    private final Map<ResourceLocation, int[]> byUnlock = new HashMap<>();
    private final Set<ResourceLocation> open = new HashSet<>();
    private final List<String> tabs = new ArrayList<>();
    private final List<String> branches = new ArrayList<>();
    private final Object2IntOpenHashMap<String> counterIndex = new Object2IntOpenHashMap<>();
    private final List<Counter> counters = new ArrayList<>();

    /** One enabled entry with its place in the tree. Immutable after the tree is built. */
    public static final class Entry {
        private final ResourceLocation id;
        private final ResearchEntry entry;
        private final int index;
        private final List<Entry> dependants = new ArrayList<>();
        private final List<Entry> requires = new ArrayList<>();

        Entry(ResourceLocation id, ResearchEntry entry, int index) {
            this.id = id;
            this.entry = entry;
            this.index = index;
        }

        /** The entry's id. */
        public ResourceLocation id() {
            return id;
        }

        /** The entry as loaded. */
        public ResearchEntry entry() {
            return entry;
        }

        /** Its index in {@link ResearchTree#entries}, also its bit in a team's completed set. */
        public int index() {
            return index;
        }

        /** Enabled entries that require this one. */
        public List<Entry> dependants() {
            return dependants;
        }

        /** The enabled entries this one requires; unknown and disabled requirements are left out. */
        public List<Entry> requires() {
            return requires;
        }

        /** Complete from the start: an entry without options. */
        public boolean start() {
            return entry.anyOf().isEmpty();
        }

        @Override
        public String toString() {
            return id.toString();
        }
    }

    /**
     * A team counter and the entries reading it; a declared counter no option reads has none.
     *
     * @param name
     *            {@link CounterOption#counter}, the name saved with teams
     * @param highest
     *            whether it keeps the highest value instead of a sum ({@link CounterOption#highest} of its first
     *            option; false for a declared counter no option reads)
     * @param readers
     *            the entries with an option reading it
     */
    public record Counter(String name, boolean highest, List<Entry> readers) {
    }

    private ResearchTree(TreeSpec spec, Map<ResourceLocation, ResearchEntry> loaded,
            @Nullable Registry<ResearchEntry> registry) {
        this.spec = spec;
        this.registry = registry == null ? null : new WeakReference<>(registry);
        List<Map.Entry<ResourceLocation, ResearchEntry>> enabled = new ArrayList<>();
        for (Map.Entry<ResourceLocation, ResearchEntry> e : loaded.entrySet()) {
            if (e.getValue().enabled()) {
                enabled.add(e);
            } else {
                open.add(e.getKey());
                open.addAll(e.getValue().unlocks());
            }
        }
        enabled.sort(Comparator.comparing((Map.Entry<ResourceLocation, ResearchEntry> e) -> e.getValue().tab())
                .thenComparing(e -> e.getValue().branch()).thenComparingInt(e -> e.getValue().order())
                .thenComparing(Map.Entry::getKey));
        List<Entry> all = new ArrayList<>(enabled.size());
        Map<ResourceLocation, IntArrayList> granting = new HashMap<>();
        counterIndex.defaultReturnValue(-1);
        for (Map.Entry<ResourceLocation, ResearchEntry> e : enabled) {
            Entry entry = new Entry(e.getKey(), e.getValue(), all.size());
            all.add(entry);
            byId.put(entry.id, entry);
            if (!tabs.contains(entry.entry.tab())) {
                tabs.add(entry.entry.tab());
            }
            if (!branches.contains(entry.entry.branch())) {
                branches.add(entry.entry.branch());
            }
            granting.computeIfAbsent(entry.id, u -> new IntArrayList()).add(entry.index);
            for (ResourceLocation unlock : entry.entry.unlocks()) {
                IntArrayList list = granting.computeIfAbsent(unlock, u -> new IntArrayList());
                if (!list.contains(entry.index)) {
                    list.add(entry.index);
                }
            }
            for (ResearchOption option : entry.entry.anyOf()) {
                if (option instanceof CounterOption counter) {
                    addReader(counter, entry);
                }
            }
        }
        // Declared counters come after the read ones, so an option naming one decides whether it keeps the highest.
        for (String name : spec.counters()) {
            if (counterIndex.getInt(name) < 0) {
                counterIndex.put(name, counters.size());
                counters.add(new Counter(name, false, new ArrayList<>()));
            }
        }
        this.entries = List.copyOf(all);
        for (Map.Entry<ResourceLocation, IntArrayList> e : granting.entrySet()) {
            byUnlock.put(e.getKey(), e.getValue().toIntArray());
        }
        for (Entry entry : entries) {
            for (ResourceLocation required : entry.entry.requires()) {
                Entry parent = byId.get(required);
                if (parent != null) {
                    parent.dependants.add(entry);
                    entry.requires.add(parent);
                } else if (!open.contains(required)) {
                    LOGGER.warn("Research entry {} of tree {} requires unknown entry {}; the requirement is ignored",
                            entry.id, spec.id(), required);
                }
            }
        }
    }

    private void addReader(CounterOption option, Entry reader) {
        String name = option.counter();
        int index = counterIndex.getInt(name);
        if (index < 0) {
            index = counters.size();
            counterIndex.put(name, index);
            counters.add(new Counter(name, option.highest(), new ArrayList<>()));
        }
        List<Entry> readers = counters.get(index).readers();
        if (!readers.contains(reader)) {
            readers.add(reader);
        }
    }

    /**
     * Compiles {@code entries} (id to entry) as {@code spec}'s tree without a registry, for tools and tests; the server
     * uses {@link TreeSpec#index}.
     */
    public static ResearchTree build(TreeSpec spec, Map<ResourceLocation, ResearchEntry> entries) {
        return new ResearchTree(spec, entries, null);
    }

    static ResearchTree build(TreeSpec spec, Map<ResourceLocation, ResearchEntry> entries,
            Registry<ResearchEntry> registry) {
        return new ResearchTree(spec, entries, registry);
    }

    /** The registry this index was built from; null for an index built without one or once it was collected. */
    @Nullable
    Registry<ResearchEntry> registry() {
        WeakReference<Registry<ResearchEntry>> ref = registry;
        return ref == null ? null : ref.get();
    }

    /** The tree this index belongs to. */
    public TreeSpec spec() {
        return spec;
    }

    /** Every enabled entry by tab, branch, order and id; an entry's position is its {@link Entry#index}. */
    public List<Entry> entries() {
        return entries;
    }

    /** The tabs in entry order. */
    public List<String> tabs() {
        return tabs;
    }

    /** The branches in entry order. */
    public List<String> branches() {
        return branches;
    }

    /** The enabled entry {@code id}, or empty. */
    public Optional<Entry> entry(ResourceLocation id) {
        return Optional.ofNullable(byId.get(id));
    }

    @Nullable
    Entry find(ResourceLocation id) {
        return byId.get(id);
    }

    /**
     * The indices of the enabled entries granting {@code unlock} (the entry itself or one listing it); may be empty.
     */
    int[] grantingIndices(ResourceLocation unlock) {
        return byUnlock.getOrDefault(unlock, NONE);
    }

    /** The enabled entries granting {@code unlock}: the entry with that id and those listing it; empty when none. */
    public List<Entry> granting(ResourceLocation unlock) {
        int[] indices = grantingIndices(unlock);
        List<Entry> list = new ArrayList<>(indices.length);
        for (int index : indices) {
            list.add(entries.get(index));
        }
        return list;
    }

    /**
     * Whether {@code unlock} is open for everyone: a disabled entry has it as id or unlock, or no entry grants it at
     * all.
     */
    public boolean openToAll(ResourceLocation unlock) {
        return open.contains(unlock) || !byUnlock.containsKey(unlock);
    }

    /** The counter named {@code name}, or -1 when no option reads it and the spec does not declare it. */
    public int counterIndex(String name) {
        return counterIndex.getInt(name);
    }

    /**
     * Every counter some option reads, in the order first read, then the counters the spec declared
     * ({@link TreeSpec#counters}) that no option reads, which have no readers.
     */
    public List<Counter> counters() {
        return counters;
    }
}
