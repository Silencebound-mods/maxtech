package dev.silencebound.maxtech.lib.api.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import dev.silencebound.maxtech.lib.api.save.SaveFormat;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.DoubleSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * One mod's research tree: its datapack registry, the option types its entries use and the numbers its config decides.
 * Built with {@link #builder} and registered once with {@link ResearchTrees#register} during mod construction; the
 * registered spec is the handle every other research call takes.
 * <p>
 * Saved per world in the Overworld's data folder as {@code maxtech_lib_research_<namespace>_<path>.dat}.
 * <p>
 * Threading: immutable apart from caches; the suppliers are read on the server thread (and the client for drawing).
 */
@ApiStatus.Experimental
public final class TreeSpec {
    /** The version stamp of every tree's saved data. */
    static final SaveFormat SAVE_FORMAT = SaveFormat.builder("maxtech_lib:research").build();

    private final ResourceLocation id;
    private final ResourceKey<Registry<ResearchEntry>> registryKey;
    private final Map<String, ResearchOptionType<?>> optionTypes;
    private final Supplier<ResearchMode> mode;
    private final DoubleSupplier scale;
    private final LongSupplier pointsPerToken;
    private final LongSupplier advancementPoints;
    private final int minTier;
    private final int maxTier;
    private final Map<ResourceLocation, ResourceLocation> renames;
    private final Map<ResourceLocation, ResourceLocation> gated;
    private final ResearchScope scope;
    private final @Nullable LegacyImport legacyImport;
    private final List<String> counters;
    private final Codec<ResearchOption> optionCodec;
    private final Codec<ResearchEntry> entryCodec;
    private final SavedDataType<ResearchData> savedDataType;
    private final Map<ResourceLocation, Gate> gates = new HashMap<>();
    final List<ResearchListener> listeners = new CopyOnWriteArrayList<>();

    /** One index per registry instance: an integrated server and its client each hold their own. */
    private final Map<Registry<ResearchEntry>, ResearchTree> indexes = new WeakHashMap<>();
    private final ResearchTree empty;
    private volatile @Nullable ResearchTree lastIndex;
    /** The data of the running server, read without locking on every gate check. */
    private volatile @Nullable Live live;

    /** The running server's data; the server is null only for data tests attach directly. */
    record Live(@Nullable MinecraftServer server, ResearchData data) {
    }

    private TreeSpec(Builder builder) {
        this.id = builder.id;
        this.registryKey = ResourceKey.createRegistryKey(builder.id);
        this.optionTypes = Map.copyOf(builder.optionTypes);
        this.mode = builder.mode;
        this.scale = builder.scale;
        this.pointsPerToken = builder.pointsPerToken;
        this.advancementPoints = builder.advancementPoints;
        this.minTier = builder.minTier;
        this.maxTier = builder.maxTier;
        this.renames = Map.copyOf(builder.renames);
        this.gated = Map.copyOf(builder.gated);
        this.scope = builder.scope;
        this.legacyImport = builder.legacyImport;
        this.counters = List.copyOf(builder.counters);
        Codec<ResearchOptionType<?>> types = Codec.STRING.flatXmap(name -> {
            ResearchOptionType<?> type = optionTypes.get(name);
            return type != null
                    ? DataResult.success(type)
                    : DataResult.error(() -> "Unknown research option type " + name + " in tree " + id);
        }, type -> DataResult.success(type.name()));
        this.optionCodec = types.dispatch("type", ResearchOption::type, ResearchOptionType::codec);
        this.entryCodec = ResearchEntry.codec(optionCodec, minTier, maxTier);
        ResourceLocation dataId = ResourceLocation.fromNamespaceAndPath("maxtech_lib",
                "research/" + id.getNamespace() + "/" + id.getPath());
        this.savedDataType = new SavedDataType<>(dataId, () -> ResearchData.fresh(this),
                SAVE_FORMAT.codec(dataId, ResearchData.codec(this)));
        this.empty = ResearchTree.build(this, Map.of());
    }

    /**
     * Starts the spec of the tree {@code id}, which is also its registry's id (Storage's is
     * {@code maxtech_storage:research}).
     */
    public static Builder builder(ResourceLocation id) {
        return new Builder(id);
    }

    /** The tree's id, also its registry's. */
    public ResourceLocation id() {
        return id;
    }

    /** The key of the tree's datapack registry. */
    public ResourceKey<Registry<ResearchEntry>> registryKey() {
        return registryKey;
    }

    /** The codec of the tree's entries, used to load and sync the registry and by datagen. */
    public Codec<ResearchEntry> entryCodec() {
        return entryCodec;
    }

    /** The codec of the tree's options: {@code points} and the registered types, by {@code type}. */
    public Codec<ResearchOption> optionCodec() {
        return optionCodec;
    }

    /** The type registered as {@code name}, or empty. */
    public Optional<ResearchOptionType<?>> optionType(String name) {
        return Optional.ofNullable(optionTypes.get(name));
    }

    /** The mode the config sets now. */
    public ResearchMode mode() {
        return mode.get();
    }

    /** Whether research in this tree counts and gates anything: its mode is not {@link ResearchMode#OFF}. */
    public boolean active() {
        return mode.get().active();
    }

    /** The multiplier of targets, costs and points per token the config sets now; 1 at standard. */
    public double scale() {
        return scale.getAsDouble();
    }

    /** Points earned per skip token, scaled; 0 when points never give tokens. */
    public long pointsPerToken() {
        long base = pointsPerToken.getAsLong();
        return base <= 0 ? 0 : Research.scaled(base, scale());
    }

    /** Points the first earning of a displayed advancement gives a team; 0 for none. */
    public long advancementPoints() {
        return Math.max(0, advancementPoints.getAsLong());
    }

    /** The lowest tier an entry may have. */
    public int minTier() {
        return minTier;
    }

    /** The highest tier an entry may have. */
    public int maxTier() {
        return maxTier;
    }

    /**
     * Entries renamed since an earlier release, old id to new; a save's completion of the old id counts for the new.
     */
    public Map<ResourceLocation, ResourceLocation> renames() {
        return renames;
    }

    /**
     * Entries that gained a prerequisite gating what they unlock, entry to prerequisite: a save that completed such an
     * entry without the prerequisite gets the entry back as a skip token instead.
     */
    public Map<ResourceLocation, ResourceLocation> gated() {
        return gated;
    }

    /** Who shares progress. */
    public ResearchScope scope() {
        return scope;
    }

    /** What reads the progress the mod saved before its tree moved to Lib; empty when there is none. */
    public Optional<LegacyImport> legacyImport() {
        return Optional.ofNullable(legacyImport);
    }

    /**
     * The counters the mod declared with {@link Builder#counter}, in the order declared; {@link Research#count} keeps
     * them even when no option of the loaded tree reads them. Empty when none were declared.
     */
    public List<String> counters() {
        return counters;
    }

    /** The saved data type of the tree's progress. */
    public SavedDataType<ResearchData> savedDataType() {
        return savedDataType;
    }

    /**
     * The tree's index in {@code access}'s registry, compiled once per registry instance; an empty index when the
     * registry is missing (the tree was not registered before registries were set up).
     */
    // Registries are compared by identity: each server and client holds its own instance.
    @SuppressWarnings("ReferenceEquality")
    public ResearchTree index(RegistryAccess access) {
        Registry<ResearchEntry> registry = access.registry(registryKey).orElse(null);
        if (registry == null) {
            return empty;
        }
        ResearchTree last = lastIndex;
        if (last != null && last.registry() == registry) {
            return last;
        }
        synchronized (indexes) {
            ResearchTree index = indexes.computeIfAbsent(registry, r -> {
                Map<ResourceLocation, ResearchEntry> entries = new LinkedHashMap<>();
                for (Map.Entry<ResourceKey<ResearchEntry>, ResearchEntry> e : r.entrySet()) {
                    entries.put(e.getKey().location(), e.getValue());
                }
                return ResearchTree.build(this, entries, r);
            });
            lastIndex = index;
            return index;
        }
    }

    /** The gate of {@code unlock}, one per unlock id. */
    Gate gate(ResourceLocation unlock) {
        synchronized (gates) {
            return gates.computeIfAbsent(unlock, u -> new Gate(this, u));
        }
    }

    /** The index of a world without the tree's registry. */
    ResearchTree empty() {
        return empty;
    }

    @Nullable
    Live live() {
        return live;
    }

    void live(@Nullable Live value) {
        live = value;
    }

    @Override
    public String toString() {
        return "TreeSpec[" + id + "]";
    }

    /** Builds a {@link TreeSpec}; not thread-safe. */
    public static final class Builder {
        private final ResourceLocation id;
        private final Map<String, ResearchOptionType<?>> optionTypes = new HashMap<>();
        private Supplier<ResearchMode> mode = () -> ResearchMode.STANDARD;
        private DoubleSupplier scale = () -> 1.0;
        private LongSupplier pointsPerToken = () -> 0L;
        private LongSupplier advancementPoints = () -> 0L;
        private int minTier;
        private int maxTier = Integer.MAX_VALUE;
        private final Map<ResourceLocation, ResourceLocation> renames = new HashMap<>();
        private final Map<ResourceLocation, ResourceLocation> gated = new HashMap<>();
        private ResearchScope scope = ResearchScope.TEAM;
        private @Nullable LegacyImport legacyImport;
        private final Set<String> counters = new LinkedHashSet<>();

        private Builder(ResourceLocation id) {
            this.id = id;
            optionTypes.put(PointsOption.TYPE.name(), PointsOption.TYPE);
        }

        /** Adds an option type; its name must be new in this tree ({@code points} is taken). */
        public Builder option(ResearchOptionType<?> type) {
            if (optionTypes.putIfAbsent(type.name(), type) != null) {
                throw new IllegalArgumentException("Option type " + type.name() + " is already in tree " + id);
            }
            return this;
        }

        /** The mode, read from the mod's config whenever research asks; default standard. */
        public Builder mode(Supplier<ResearchMode> value) {
            this.mode = value;
            return this;
        }

        /** The multiplier of targets, costs and points per token, read whenever research asks; default 1. */
        public Builder scale(DoubleSupplier value) {
            this.scale = value;
            return this;
        }

        /** Points earned per skip token before scaling; default 0, no tokens from points. */
        public Builder pointsPerToken(LongSupplier value) {
            this.pointsPerToken = value;
            return this;
        }

        /** Points a team gets the first time a member earns a displayed advancement; default 0. */
        public Builder advancementPoints(LongSupplier value) {
            this.advancementPoints = value;
            return this;
        }

        /** The tiers entries may have; default 0 up. */
        public Builder tiers(int min, int max) {
            if (min > max) {
                throw new IllegalArgumentException("Tier range " + min + ".." + max + " is empty");
            }
            this.minTier = min;
            this.maxTier = max;
            return this;
        }

        /** Entry {@code from} was renamed to {@code to}; saves that completed it count {@code to} as complete. */
        public Builder rename(ResourceLocation from, ResourceLocation to) {
            renames.put(from, to);
            return this;
        }

        /**
         * Entry {@code entry} gained the prerequisite {@code prerequisite}, which gates what it unlocks; a save that
         * completed it without the prerequisite gets a skip token for it instead.
         */
        public Builder gated(ResourceLocation entry, ResourceLocation prerequisite) {
            gated.put(entry, prerequisite);
            return this;
        }

        /** Who shares progress; default {@link ResearchScope#TEAM}. */
        public Builder scope(ResearchScope value) {
            this.scope = value;
            return this;
        }

        /**
         * Reads the progress the mod saved on its own before this tree moved to Lib, imported once into a world without
         * a Lib save of the tree ({@link LegacyImport}); default none.
         */
        public Builder legacyImport(LegacyImport value) {
            this.legacyImport = value;
            return this;
        }

        /**
         * Declares the counter {@code name}, which {@link Research#count} keeps for every team even when no option of
         * the loaded tree reads it, for a mod that checks the value itself ({@link ResearchState#counter}). It adds up
         * the values counted unless a {@link CounterOption} of the tree naming it keeps the highest. The name is saved
         * with teams, so it must stay stable across releases. Repeatable; declaring a name twice is the same as once.
         */
        public Builder counter(String name) {
            if (name.isEmpty()) {
                throw new IllegalArgumentException("Counter name in tree " + id + " is empty");
            }
            counters.add(name);
            return this;
        }

        /** The spec; register it with {@link ResearchTrees#register}. */
        public TreeSpec build() {
            return new TreeSpec(this);
        }
    }
}
