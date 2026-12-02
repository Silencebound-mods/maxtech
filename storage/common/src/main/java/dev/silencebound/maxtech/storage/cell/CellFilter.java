package dev.silencebound.maxtech.storage.cell;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTags;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.save.KeptList;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;
import org.jspecify.annotations.Nullable;

/**
 * The keys a cell's partition and void overflow add-ons act on (PRD 7.2, the cell builder): up to {@link #SIZE}
 * entries, each a key of any stored kind (a Lib stored key, ADR-0017: items, fluids, Mekanism chemicals...), or a tag
 * of the key's item, fluid or other key ({@link ResourceTags}). In fuzzy mode an item or fluid entry also matches the
 * key's variants with other data components (damaged, enchanted, named); keys of other kinds have none. In deny mode
 * the filter names everything except what its entries match (B09 item 10); a blank filter names nothing in either mode,
 * so a blank deny list neither limits a partition nor makes void overflow destroy anything. Immutable; part of
 * {@link CellData}; cells saved before deny mode load as allow lists, and entries saved before stored keys
 * ({@code StackKey.CODEC}) load as their stored keys ({@link StorageKeys#CODEC}).
 *
 * @param entries
 *            the entries in the order the workbench shows them, at most {@link #SIZE}
 * @param fuzzy
 *            whether key entries ignore data components
 * @param deny
 *            whether the entries are excluded instead of named: the filter names everything else
 * @param kept
 *            saved entries that no longer load (an item of a removed mod, a kind no loaded mod registers, energy), kept
 *            as their NBT and written back unchanged; they match nothing but keep the filter from being blank, so an
 *            allow list of only such entries takes nothing instead of everything. They count towards {@link #SIZE}.
 */
public record CellFilter(List<Entry> entries, boolean fuzzy, boolean deny, List<Tag> kept) {
    /** Most entries a filter holds. */
    public static final int SIZE = 9;
    public static final CellFilter EMPTY = new CellFilter(List.of(), false, false);

    public static final Codec<CellFilter> CODEC = RecordCodecBuilder.create(i -> i
            .group(KeptList.codec(Entry.CODEC).optionalFieldOf("entries", KeptList.of(List.of()))
                    .forGetter(filter -> KeptList.of(filter.entries, filter.kept)),
                    Codec.BOOL.optionalFieldOf("fuzzy", false).forGetter(CellFilter::fuzzy),
                    Codec.BOOL.optionalFieldOf("deny", false).forGetter(CellFilter::deny))
            .apply(i, (entries, fuzzy, deny) -> new CellFilter(entries.known(), fuzzy, deny, entries.kept())));
    public static final StreamCodec<RegistryFriendlyByteBuf, CellFilter> STREAM_CODEC = StreamCodec.composite(
            Entry.STREAM_CODEC.apply(ByteBufCodecs.list(SIZE)), CellFilter::entries, ByteBufCodecs.BOOL,
            CellFilter::fuzzy, ByteBufCodecs.BOOL, CellFilter::deny, ByteBufCodecs.TAG.apply(ByteBufCodecs.list(SIZE)),
            CellFilter::kept, CellFilter::new);

    public CellFilter {
        kept = List.copyOf(kept.size() > SIZE ? kept.subList(0, SIZE) : kept);
        int room = SIZE - kept.size();
        entries = List.copyOf(entries.size() > room ? entries.subList(0, room) : entries);
    }

    /** A filter of {@code entries} with nothing kept. */
    public CellFilter(List<Entry> entries, boolean fuzzy, boolean deny) {
        this(entries, fuzzy, deny, List.of());
    }

    /** An allow list of {@code entries}. */
    public CellFilter(List<Entry> entries, boolean fuzzy) {
        this(entries, fuzzy, false);
    }

    /**
     * One entry: {@code key}, or with {@code tag} set, everything of the key's kind in that tag (an item tag for an
     * item key, a fluid tag for a fluid key, the kind's own tags otherwise); the key then only shows which tag it was
     * picked from. Saved and decoded for every stored kind, items and fluids as before: an energy key or an unknown
     * resource (its mod removed) fails to decode and stays in {@link CellFilter#kept}.
     */
    public record Entry(StoredKey<?> key, Optional<ResourceLocation> tag) {
        private static final Codec<StoredKey<?>> KEY_CODEC = StorageKeys.CODEC.validate(key -> StorageKeys.storable(key)
                ? DataResult.success(key)
                : DataResult.error(() -> "A cell filter holds no " + key.typeId()));
        public static final Codec<Entry> CODEC = RecordCodecBuilder
                .create(i -> i
                        .group(KEY_CODEC.fieldOf("key").forGetter(Entry::key),
                                ResourceLocation.CODEC.optionalFieldOf("tag").forGetter(Entry::tag))
                        .apply(i, Entry::new));
        // Item components travel both ways (a creative client sends whole stacks), so this is the codec that skips
        // unknown kinds instead of refusing them; the matcher never matches one.
        public static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                StoredKey.CLIENTBOUND_STREAM_CODEC, Entry::key,
                ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs::optional), Entry::tag, Entry::new);

        /** An entry for {@code key} itself. */
        public static Entry of(StoredKey<?> key) {
            return new Entry(key, Optional.empty());
        }

    }

    /** Whether the filter has no entries, kept ones included. */
    public boolean isBlank() {
        return entries.isEmpty() && kept.isEmpty();
    }

    /** This filter with entry {@code index} replaced, appended (index = size) or removed ({@code entry} null). */
    public CellFilter with(int index, @Nullable Entry entry) {
        List<Entry> list = new ArrayList<>(entries);
        if (entry == null) {
            if (index < list.size()) {
                list.remove(index);
            }
        } else if (index < list.size()) {
            list.set(index, entry);
        } else if (list.size() + kept.size() < SIZE) {
            list.add(entry);
        }
        return new CellFilter(list, fuzzy, deny, kept);
    }

    /** This filter in or out of fuzzy mode. */
    public CellFilter withFuzzy(boolean fuzzy) {
        return new CellFilter(entries, fuzzy, deny, kept);
    }

    /** This filter as a deny list ({@code true}) or an allow list. */
    public CellFilter withDeny(boolean deny) {
        return new CellFilter(entries, fuzzy, deny, kept);
    }

    /**
     * This filter without its kept entries, freeing their slots. Only the workbench's explicit action calls this: kept
     * entries come back with their mod, so they are never dropped on their own.
     */
    public CellFilter withoutKept() {
        return new CellFilter(entries, fuzzy, deny, List.of());
    }

    /**
     * Whether a partition takes a key: a blank filter takes everything; otherwise an allow list takes what an entry
     * matches and a deny list everything an entry does not match.
     *
     * @param blank
     *            whether the filter has no entries
     * @param deny
     *            whether the filter is a deny list
     * @param matched
     *            whether an entry matches the key
     */
    public static boolean accepts(boolean blank, boolean deny, boolean matched) {
        return blank || matched != deny;
    }

    /**
     * Whether void overflow destroys what does not fit of a key: never with a blank filter, and never a key a deny list
     * matches; otherwise exactly the keys a partition with this filter would take.
     */
    public static boolean voids(boolean blank, boolean deny, boolean matched) {
        return !blank && matched != deny;
    }

    /** The filter compiled for matching on every insert. */
    public Matcher matcher() {
        return new Matcher(this);
    }

    /**
     * A filter prepared for matching: hash sets for keys and their bases, arrays of tags. Matching allocates nothing.
     * Built when a cell is mounted; any thread, immutable after construction.
     */
    public static final class Matcher {
        private final ObjectOpenHashSet<StoredKey<?>> keys = new ObjectOpenHashSet<>();
        private final ReferenceOpenHashSet<Object> bases = new ReferenceOpenHashSet<>();
        private final TagKey<Item>[] itemTags;
        private final TagKey<Fluid>[] fluidTags;
        /** Other kinds' tag entries: the kind and its resolved test, side by side. */
        private final ResourceType<?>[] kindTagKinds;
        private final Predicate<Object>[] kindTags;
        private final boolean blank;
        private final boolean deny;

        @SuppressWarnings("unchecked") // arrays of a generic type, filled with that type only
        private Matcher(CellFilter filter) {
            ObjectArrayList<TagKey<Item>> items = new ObjectArrayList<>();
            ObjectArrayList<TagKey<Fluid>> fluids = new ObjectArrayList<>();
            ObjectArrayList<ResourceType<?>> otherKinds = new ObjectArrayList<>();
            ObjectArrayList<Predicate<Object>> others = new ObjectArrayList<>();
            for (Entry entry : filter.entries) {
                if (!StorageKeys.storable(entry.key)) {
                    // Only a client can make one (the stream codec skips unknown kinds); it matches nothing.
                    continue;
                }
                if (entry.tag.isPresent()) {
                    if (entry.key.type() == ResourceTypes.ITEM) {
                        items.add(TagKey.create(Registries.ITEM, entry.tag.get()));
                    } else if (entry.key.type() == ResourceTypes.FLUID) {
                        fluids.add(TagKey.create(Registries.FLUID, entry.tag.get()));
                    } else {
                        Predicate<Object> test = FilterKeys.tagTest(entry.key, entry.tag.get());
                        if (test != null) {
                            otherKinds.add(entry.key.type());
                            others.add(test);
                        }
                    }
                } else if (filter.fuzzy && StorageKeys.movable(entry.key)) {
                    bases.add(StorageKeys.base(entry.key));
                } else {
                    keys.add(entry.key);
                }
            }
            this.itemTags = items.toArray(new TagKey[0]);
            this.fluidTags = fluids.toArray(new TagKey[0]);
            this.kindTagKinds = otherKinds.toArray(new ResourceType<?>[0]);
            this.kindTags = others.toArray(new Predicate[0]);
            this.blank = filter.isBlank();
            this.deny = filter.deny;
        }

        /**
         * Whether a partition with this filter takes {@code key}; see {@link CellFilter#accepts}. A blank filter takes
         * every key; what a cell can hold at all is its type's and the network's decision.
         */
        public boolean accepts(StoredKey<?> key) {
            return CellFilter.accepts(blank, deny, !blank && matches(key));
        }

        /**
         * Whether void overflow with this filter destroys the overflow of {@code key}; see {@link CellFilter#voids}.
         */
        public boolean voids(StoredKey<?> key) {
            return !blank && CellFilter.voids(false, deny, matches(key));
        }

        /** Whether the filter names nothing. */
        public boolean blank() {
            return blank;
        }

        /**
         * Whether an entry matches {@code key}: the key itself, a variant of it in fuzzy mode, or a tag holding it;
         * never energy or an unknown resource. Ignores deny mode; use {@link #accepts} or {@link #voids} to decide.
         * Allocates nothing.
         */
        public boolean matches(StoredKey<?> key) {
            return StorageKeys.storable(key) && (keys.contains(key) || matchesInexact(key));
        }

        private boolean matchesInexact(StoredKey<?> key) {
            if (bases.contains(StorageKeys.base(key))) {
                return true;
            }
            switch (key.key()) {
                case ItemKey item -> {
                    for (TagKey<Item> tag : itemTags) {
                        if (KeyMatch.inTag(item.item(), tag)) {
                            return true;
                        }
                    }
                }
                case FluidKey fluid -> {
                    for (TagKey<Fluid> tag : fluidTags) {
                        if (KeyMatch.inFluidTag(fluid.fluid(), tag)) {
                            return true;
                        }
                    }
                }
                default -> {
                    for (int i = 0; i < kindTags.length; i++) {
                        if (kindTagKinds[i] == key.type() && kindTags[i].test(key.key())) {
                            return true;
                        }
                    }
                }
            }
            return false;
        }
    }
}
