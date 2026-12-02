package dev.silencebound.maxtech.lib.api.filter;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.ListBuilder;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTags;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.transfer.PortFilter.Mode;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * A filter players edit slot by slot: a fixed number of ghost slots that each name one key of a {@link ResourceType} or
 * nothing, a fixed number of tag slots that each name one tag or nothing, an allow or deny {@link Mode}, and whether
 * keys match with their components. The owner (a block entity) fixes the shape (slots and tag slots, at most
 * {@link #MAX_SLOTS} and {@link #MAX_TAGS}) and keeps the filter in a field; {@link #codec} saves it in that shape.
 * <p>
 * Matching ({@link #test}): a key is listed when a ghost slot names it or it is in a named tag. An allow filter passes
 * only listed keys, a deny filter everything else; so an empty allow filter passes nothing and an empty deny filter
 * everything, as {@link dev.silencebound.maxtech.lib.api.transfer.PortFilter} does. {@link #empty} starts as an empty
 * deny filter, which passes everything. With components off (the default) a ghost slot matches every key of its item or
 * fluid whatever the components (for other kinds, every key with the same {@link ResourceType#drawBase}); with them on,
 * only the exact key. Tags match through the kind's {@link ResourceTags} (items and fluids by Lib); a tag of a kind
 * without tag support, or one no data pack fills, matches nothing.
 * <p>
 * A saved key that no longer loads (its mod or a component's mod was removed) stays in its slot as saved, matches
 * nothing and is saved back, so it returns with its mod; {@link #isUnknown} tells such a slot from an empty one.
 * <p>
 * Immutable: the {@code with} methods return a new filter, or this one when nothing changes, so an owner that keeps the
 * returned instance has a cheap change key (menus compare it every tick). {@link #test} allocates nothing and is safe
 * from any thread; tag tests resolve when the filter is made.
 *
 * @param <K>
 *            the key type of the filter's kind
 */
@ApiStatus.Experimental
public final class SlotFilter<K> {
    /** The most ghost slots a filter may have. */
    public static final int MAX_SLOTS = 54;
    /** The most tag slots a filter may have. */
    public static final int MAX_TAGS = 27;

    private final ResourceType<K> kind;
    private final Mode mode;
    private final boolean matchComponents;
    private final @Nullable Object[] keys;
    /** Per slot: the base a key without components is compared by, for kinds that are not stack keys. */
    private final @Nullable Object[] bases;
    private final @Nullable Tag[] unknown;
    private final @Nullable ResourceLocation[] tags;
    private final Predicate<K>[] tagTests;
    private final int listedKeys;

    @SuppressWarnings("unchecked") // arrays of the kind's own keys and tests
    private SlotFilter(ResourceType<K> kind, Mode mode, boolean matchComponents, @Nullable Object[] keys,
            @Nullable Tag[] unknown, @Nullable ResourceLocation[] tags) {
        this.kind = Objects.requireNonNull(kind, "kind");
        this.mode = Objects.requireNonNull(mode, "mode");
        this.matchComponents = matchComponents;
        this.keys = keys;
        this.unknown = unknown;
        this.tags = tags;
        this.bases = new Object[keys.length];
        int count = 0;
        for (int i = 0; i < keys.length; i++) {
            Object key = keys[i];
            if (key != null) {
                count++;
                bases[i] = stackBase(key) != null ? null : kind.drawBase((K) key);
            }
        }
        this.listedKeys = count;
        this.tagTests = new Predicate[tags.length];
        for (int i = 0; i < tags.length; i++) {
            ResourceLocation tag = tags[i];
            tagTests[i] = tag == null ? SlotFilter::nothing : ResourceTags.test(kind, tag).orElse(SlotFilter::nothing);
        }
    }

    /**
     * An empty deny filter of {@code kind} with {@code slots} ghost slots and {@code tags} tag slots, components off:
     * it passes everything.
     *
     * @throws IllegalArgumentException
     *             for a shape outside 0 to {@link #MAX_SLOTS} slots and 0 to {@link #MAX_TAGS} tag slots
     */
    public static <K> SlotFilter<K> empty(ResourceType<K> kind, int slots, int tags) {
        checkShape(slots, tags);
        return new SlotFilter<>(kind, Mode.DENY, false, new Object[slots], new Tag[slots], new ResourceLocation[tags]);
    }

    /** {@link #empty} of {@link ResourceTypes#ITEM}: what Lib's menu filter edits. */
    public static SlotFilter<ItemKey> items(int slots, int tags) {
        return empty(ResourceTypes.ITEM, slots, tags);
    }

    private static void checkShape(int slots, int tags) {
        if (slots < 0 || slots > MAX_SLOTS || tags < 0 || tags > MAX_TAGS) {
            throw new IllegalArgumentException("A slot filter has 0 to " + MAX_SLOTS + " slots and 0 to " + MAX_TAGS
                    + " tag slots, got " + slots + " and " + tags);
        }
    }

    /**
     * Whether {@code key} passes: listed (a ghost slot or a tag names it) for an allow filter, not listed for a deny
     * filter. Allocates nothing.
     */
    // Item and fluid keys' bases are registry singletons, compared by identity like the registries do.
    @SuppressWarnings({"ReferenceEquality", "unchecked"})
    public boolean test(K key) {
        boolean listed = false;
        if (listedKeys > 0) {
            Object base = null;
            Object stackBase = stackBase(key);
            boolean stack = stackBase != null;
            for (int i = 0; i < keys.length && !listed; i++) {
                Object named = keys[i];
                if (named == null) {
                    continue;
                }
                if (matchComponents) {
                    listed = named.equals(key);
                } else if (stack) {
                    listed = stackBase(named) == stackBase;
                } else {
                    if (base == null) {
                        base = kind.drawBase(key);
                    }
                    listed = base.equals(bases[i]);
                }
            }
        }
        for (int i = 0; i < tagTests.length && !listed; i++) {
            listed = tagTests[i].test(key);
        }
        return listed == (mode == Mode.ALLOW);
    }

    /** The item or fluid of an item or fluid key, without components; null for a key of any other kind. */
    private static @Nullable Object stackBase(@Nullable Object key) {
        return switch (key) {
            case ItemKey item -> item.item();
            case FluidKey fluid -> fluid.fluid();
            case null, default -> null;
        };
    }

    /** The filter's kind. */
    public ResourceType<K> kind() {
        return kind;
    }

    /** Allow or deny. */
    public Mode mode() {
        return mode;
    }

    /** Whether ghost slots match only keys with the same components; false by default. */
    public boolean matchComponents() {
        return matchComponents;
    }

    /** How many ghost slots the filter has. */
    public int slots() {
        return keys.length;
    }

    /** How many tag slots the filter has. */
    public int tagSlots() {
        return tags.length;
    }

    /**
     * The key ghost slot {@code slot} names; empty for an empty slot or one whose saved key no longer loads.
     *
     * @throws IndexOutOfBoundsException
     *             for a slot outside the filter
     */
    @SuppressWarnings("unchecked") // the array holds keys of the filter's kind
    public Optional<K> key(int slot) {
        return Optional.ofNullable((K) keys[Objects.checkIndex(slot, keys.length)]);
    }

    /**
     * Whether ghost slot {@code slot} holds a saved key that no longer loads (see the class comment). On a client the
     * menu shows such a slot as unknown.
     */
    public boolean isUnknown(int slot) {
        return unknown[Objects.checkIndex(slot, unknown.length)] != null;
    }

    /** The tag tag slot {@code slot} names; empty for an empty slot. */
    public Optional<ResourceLocation> tag(int slot) {
        return Optional.ofNullable(tags[Objects.checkIndex(slot, tags.length)]);
    }

    /** Whether no slot names anything (an unknown key counts as named). */
    public boolean isBlank() {
        if (listedKeys > 0) {
            return false;
        }
        for (Tag raw : unknown) {
            if (raw != null) {
                return false;
            }
        }
        for (ResourceLocation tag : tags) {
            if (tag != null) {
                return false;
            }
        }
        return true;
    }

    /** This filter with ghost slot {@code slot} naming {@code key}; replaces an unknown key there. */
    public SlotFilter<K> withKey(int slot, K key) {
        Objects.requireNonNull(key, "key");
        Objects.checkIndex(slot, keys.length);
        if (key.equals(keys[slot])) {
            return this;
        }
        @Nullable
        Object[] nextKeys = keys.clone();
        @Nullable
        Tag[] nextUnknown = unknown.clone();
        nextKeys[slot] = key;
        nextUnknown[slot] = null;
        return new SlotFilter<>(kind, mode, matchComponents, nextKeys, nextUnknown, tags);
    }

    /** This filter with ghost slot {@code slot} empty, an unknown key there dropped. */
    public SlotFilter<K> withoutKey(int slot) {
        Objects.checkIndex(slot, keys.length);
        if (keys[slot] == null && unknown[slot] == null) {
            return this;
        }
        @Nullable
        Object[] nextKeys = keys.clone();
        @Nullable
        Tag[] nextUnknown = unknown.clone();
        nextKeys[slot] = null;
        nextUnknown[slot] = null;
        return new SlotFilter<>(kind, mode, matchComponents, nextKeys, nextUnknown, tags);
    }

    /** This filter with tag slot {@code slot} naming {@code tag}. */
    public SlotFilter<K> withTag(int slot, ResourceLocation tag) {
        Objects.requireNonNull(tag, "tag");
        Objects.checkIndex(slot, tags.length);
        if (Objects.equals(tags[slot], tag)) {
            return this;
        }
        @Nullable
        ResourceLocation[] next = tags.clone();
        next[slot] = tag;
        return new SlotFilter<>(kind, mode, matchComponents, keys, unknown, next);
    }

    /** This filter with tag slot {@code slot} empty. */
    public SlotFilter<K> withoutTag(int slot) {
        Objects.checkIndex(slot, tags.length);
        if (tags[slot] == null) {
            return this;
        }
        @Nullable
        ResourceLocation[] next = tags.clone();
        next[slot] = null;
        return new SlotFilter<>(kind, mode, matchComponents, keys, unknown, next);
    }

    /** This filter with {@code newMode}. */
    public SlotFilter<K> withMode(Mode newMode) {
        Objects.requireNonNull(newMode, "mode");
        return newMode == mode ? this : new SlotFilter<>(kind, newMode, matchComponents, keys, unknown, tags);
    }

    /** This filter with ghost slots matching components or not. */
    public SlotFilter<K> withMatchComponents(boolean match) {
        return match == matchComponents ? this : new SlotFilter<>(kind, mode, match, keys, unknown, tags);
    }

    /** Whether this filter has {@code slots} ghost slots and {@code tags} tag slots. */
    public boolean hasShape(int slots, int tags) {
        return keys.length == slots && this.tags.length == tags;
    }

    /**
     * Saves {@code {"mode": "allow" | "deny", "match_components": bool, "keys": [{"slot": n, "key": ...}], "tags":
     * [{"slot": n, "tag": "ns:path"}]}}, keys in the kind's own {@link ResourceType#codec()}; give registry-aware ops
     * for kinds whose keys carry components. Every field may be left out (mode deny, components off, nothing named).
     * Decoding always gives a filter of {@code slots} and {@code tags}: entries for slots outside it, a second entry
     * for one slot and tags that are no identifier are dropped; a key that does not load is kept (see the class
     * comment).
     *
     * @throws IllegalArgumentException
     *             for a shape {@link #empty} refuses
     */
    public static <K> Codec<SlotFilter<K>> codec(ResourceType<K> kind, int slots, int tags) {
        checkShape(slots, tags);
        return RecordCodecBuilder.create(filter -> filter
                .group(Mode.CODEC.optionalFieldOf("mode", Mode.DENY).forGetter(SlotFilter::mode),
                        Codec.BOOL.optionalFieldOf("match_components", false).forGetter(SlotFilter::matchComponents),
                        keysCodec(kind.codec(), slots)
                                .optionalFieldOf("keys", new Keys(new Object[slots], new Tag[slots]))
                                .forGetter(f -> new Keys(f.keys, f.unknown)),
                        tagsCodec(tags).optionalFieldOf("tags", new ResourceLocation[tags]).forGetter(f -> f.tags))
                .apply(filter, (mode, components, keys, named) -> new SlotFilter<>(kind, mode, components, keys.keys(),
                        keys.unknown(), named)));
    }

    /**
     * Sends a filter of {@code slots} and {@code tags} from server to client: the mode, the components flag, then per
     * ghost slot empty, a key in the kind's {@link ResourceType#streamCodec()} or unknown (without the saved data),
     * then per tag slot an optional identifier. Both sides must agree on the shape, which travels with neither; Lib's
     * menu takes it from the declaration. Encoding a filter of another shape throws {@link IllegalArgumentException}.
     */
    public static <K> StreamCodec<RegistryFriendlyByteBuf, SlotFilter<K>> streamCodec(ResourceType<K> kind, int slots,
            int tags) {
        checkShape(slots, tags);
        StreamCodec<RegistryFriendlyByteBuf, K> keyCodec = kind.streamCodec();
        return new StreamCodec<>() {
            @Override
            @SuppressWarnings("unchecked") // the array holds keys of the filter's kind
            public void encode(RegistryFriendlyByteBuf buf, SlotFilter<K> filter) {
                if (!filter.hasShape(slots, tags)) {
                    throw new IllegalArgumentException("Filter of " + filter.slots() + " and " + filter.tagSlots()
                            + " slots sent as " + slots + " and " + tags);
                }
                buf.writeBoolean(filter.mode == Mode.ALLOW);
                buf.writeBoolean(filter.matchComponents);
                for (int i = 0; i < slots; i++) {
                    Object key = filter.keys[i];
                    if (key != null) {
                        buf.writeByte(1);
                        keyCodec.encode(buf, (K) key);
                    } else {
                        buf.writeByte(filter.unknown[i] != null ? 2 : 0);
                    }
                }
                for (int i = 0; i < tags; i++) {
                    ResourceLocation tag = filter.tags[i];
                    buf.writeBoolean(tag != null);
                    if (tag != null) {
                        buf.writeResourceLocation(tag);
                    }
                }
            }

            @Override
            public SlotFilter<K> decode(RegistryFriendlyByteBuf buf) {
                Mode mode = buf.readBoolean() ? Mode.ALLOW : Mode.DENY;
                boolean components = buf.readBoolean();
                @Nullable
                Object[] keys = new Object[slots];
                @Nullable
                Tag[] unknown = new Tag[slots];
                for (int i = 0; i < slots; i++) {
                    byte state = buf.readByte();
                    if (state == 1) {
                        keys[i] = keyCodec.decode(buf);
                    } else if (state == 2) {
                        unknown[i] = new CompoundTag();
                    }
                }
                @Nullable
                ResourceLocation[] named = new ResourceLocation[tags];
                for (int i = 0; i < tags; i++) {
                    if (buf.readBoolean()) {
                        named[i] = buf.readResourceLocation();
                    }
                }
                return new SlotFilter<>(kind, mode, components, keys, unknown, named);
            }
        };
    }

    /** The ghost slots' keys and the saved keys that no longer load, slot by slot. */
    private static final class Keys {
        private final @Nullable Object[] keys;
        private final @Nullable Tag[] unknown;

        Keys(@Nullable Object[] keys, @Nullable Tag[] unknown) {
            this.keys = keys;
            this.unknown = unknown;
        }

        @Nullable
        Object[] keys() {
            return keys;
        }

        @Nullable
        Tag[] unknown() {
            return unknown;
        }
    }

    /** {@code [{"slot": n, "key": ...}]}; a key that fails to decode is kept as its saved tag. */
    private static <K> Codec<Keys> keysCodec(Codec<K> codec, int size) {
        return new Codec<>() {
            @Override
            public <T> DataResult<Pair<Keys, T>> decode(DynamicOps<T> ops, T input) {
                return ops.getList(input).map(elements -> {
                    @Nullable
                    Object[] keys = new Object[size];
                    @Nullable
                    Tag[] unknown = new Tag[size];
                    elements.accept(element -> {
                        int slot = slotOf(ops, element, size);
                        T saved = ops.get(element, "key").result().orElse(null);
                        if (slot < 0 || saved == null || keys[slot] != null || unknown[slot] != null) {
                            return;
                        }
                        codec.parse(ops, saved).ifSuccess(key -> keys[slot] = key)
                                .ifError(error -> unknown[slot] = ops.convertTo(NbtOps.INSTANCE, saved));
                    });
                    return Pair.of(new Keys(keys, unknown), ops.empty());
                });
            }

            @Override
            @SuppressWarnings("unchecked") // the array holds keys of the codec's type
            public <T> DataResult<T> encode(Keys input, DynamicOps<T> ops, T prefix) {
                ListBuilder<T> list = ops.listBuilder();
                for (int i = 0; i < input.keys().length; i++) {
                    Object key = input.keys()[i];
                    Tag raw = input.unknown()[i];
                    if (key != null) {
                        list.add(ops.mapBuilder().add("slot", ops.createInt(i))
                                .add("key", codec.encodeStart(ops, (K) key)).build(ops.empty()));
                    } else if (raw != null) {
                        list.add(ops.mapBuilder().add("slot", ops.createInt(i))
                                .add("key", NbtOps.INSTANCE.convertTo(ops, raw)).build(ops.empty()));
                    }
                }
                return list.build(prefix);
            }
        };
    }

    /** {@code [{"slot": n, "tag": "ns:path"}]}; an entry that is no identifier is dropped. */
    private static Codec<@Nullable ResourceLocation[]> tagsCodec(int size) {
        return new Codec<>() {
            @Override
            public <T> DataResult<Pair<@Nullable ResourceLocation[], T>> decode(DynamicOps<T> ops, T input) {
                return ops.getList(input).map(elements -> {
                    @Nullable
                    ResourceLocation[] tags = new ResourceLocation[size];
                    elements.accept(element -> {
                        int slot = slotOf(ops, element, size);
                        if (slot < 0 || tags[slot] != null) {
                            return;
                        }
                        ops.get(element, "tag").flatMap(saved -> ResourceLocation.CODEC.parse(ops, saved))
                                .ifSuccess(tag -> tags[slot] = tag);
                    });
                    return Pair.of(tags, ops.empty());
                });
            }

            @Override
            public <T> DataResult<T> encode(@Nullable ResourceLocation[] input, DynamicOps<T> ops, T prefix) {
                ListBuilder<T> list = ops.listBuilder();
                for (int i = 0; i < input.length; i++) {
                    ResourceLocation tag = input[i];
                    if (tag != null) {
                        list.add(ops.mapBuilder().add("slot", ops.createInt(i))
                                .add("tag", ops.createString(tag.toString())).build(ops.empty()));
                    }
                }
                return list.build(prefix);
            }
        };
    }

    /** A tag test that matches nothing: an empty tag slot, or a kind without tags. */
    private static boolean nothing(Object key) {
        return false;
    }

    /** The entry's {@code slot} field when it is a slot below {@code size}; -1 otherwise. */
    private static <T> int slotOf(DynamicOps<T> ops, T element, int size) {
        int slot = ops.get(element, "slot").flatMap(ops::getNumberValue).map(Number::intValue).result().orElse(-1);
        return slot >= 0 && slot < size ? slot : -1;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || (other instanceof SlotFilter<?> filter && kind == filter.kind && mode == filter.mode
                && matchComponents == filter.matchComponents && Arrays.equals(keys, filter.keys)
                && Arrays.equals(unknown, filter.unknown) && Arrays.equals(tags, filter.tags));
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, mode, matchComponents, Arrays.hashCode(keys), Arrays.hashCode(unknown),
                Arrays.hashCode(tags));
    }

    @Override
    public String toString() {
        return "SlotFilter[" + kind.id() + " " + mode + (matchComponents ? " components" : "") + " "
                + Arrays.toString(keys) + " " + Arrays.toString(tags) + "]";
    }
}
