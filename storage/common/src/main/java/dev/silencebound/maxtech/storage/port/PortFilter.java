package dev.silencebound.maxtech.storage.port;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.UnknownResource;
import dev.silencebound.maxtech.lib.resource.StackKeys;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cell.FilterKeys;
import dev.silencebound.maxtech.storage.cell.KeyMatch;
import dev.silencebound.maxtech.storage.cell.ResourceGhostItem;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
// PLATFORM-LEAK: ports move NeoForge transfer resources; the filter matches them without converting.
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.resource.Resource;
import org.jspecify.annotations.Nullable;

/**
 * A port's filter: nine ghost slots holding one item each, never real items. An item stands for itself; a filled bucket
 * stands for its fluid; a {@link ResourceGhostItem} for its key of any other stored kind (a Mekanism chemical, named by
 * clicking with a filled tank, {@link FilterKeys#slotStack}), so a storage bus and export port can name every kind.
 * Each slot also has a {@link MatchMode} (B09 item 18: exact with its data components, fuzzy, one of its tags, or its
 * whole mod) and a keep amount for export ports (B09 item 22, the regulator). Imports take anything while every slot is
 * empty, else only what a slot matches; exports move only what a slot matches. The entries are compiled when a slot or
 * its settings change, so matching allocates nothing and tags are the registry holder's cached sets. Server thread for
 * the port's own filter; the client menu holds a plain container and data slots instead.
 */
public final class PortFilter extends SimpleContainer {
    public static final int SIZE = 9;
    private static final Entry[] NONE = new Entry[0];

    private final Runnable onChanged;
    private final MatchMode[] modes = new MatchMode[SIZE];
    private final @Nullable ResourceLocation[] tags = new ResourceLocation[SIZE];
    private final int[] keeps = new int[SIZE];
    private Entry[] itemEntries = new Entry[0];
    private Entry[] fluidEntries = new Entry[0];
    /** The entries of other kinds (ghosts), and the same by kind index; empty arrays while there are none. */
    private Entry[] otherEntries = NONE;
    private Entry[][] byKind = new Entry[0][];
    private boolean[] inexactByKind = new boolean[0];
    private boolean inexactItems;
    private boolean inexactFluids;
    private boolean keeping;
    /** Bumped by every rebuild, so what was worked out from the entries knows when to work it out again. */
    private int version;

    PortFilter(Runnable onChanged) {
        super(SIZE);
        this.onChanged = onChanged;
        Arrays.fill(modes, MatchMode.EXACT);
    }

    @Override
    public int getMaxStackSize() {
        return 1;
    }

    /** A different item in a slot matches exactly again and keeps nothing. */
    @Override
    public void setItem(int slot, ItemStack stack) {
        if (!ItemStack.isSameItemSameComponents(getItem(slot), stack)) {
            resetSlot(slot);
        }
        super.setItem(slot, stack);
    }

    private void resetSlot(int slot) {
        modes[slot] = MatchMode.EXACT;
        tags[slot] = null;
        keeps[slot] = 0;
    }

    @Override
    public void setChanged() {
        super.setChanged();
        rebuild();
        onChanged.run();
    }

    /** Re-reads the entries from the slots and their settings; also after loading. */
    void rebuild() {
        ObjectArrayList<Entry> itemList = new ObjectArrayList<>();
        ObjectArrayList<Entry> fluidList = new ObjectArrayList<>();
        ObjectArrayList<Entry> otherList = null;
        boolean anyInexactItem = false;
        boolean anyInexactFluid = false;
        boolean anyKeep = false;
        for (int i = 0; i < SIZE; i++) {
            ItemStack stack = getItem(i);
            if (stack.isEmpty()) {
                resetSlot(i);
                continue;
            }
            Entry entry = Entry.of(i, stack, modes[i], tags[i], keeps[i]);
            // A tag mode whose tag the item lost (a data pack changed) matches exactly until it is set again.
            modes[i] = entry.mode;
            if (entry.mode != MatchMode.TAG) {
                tags[i] = null;
            }
            if (entry.other) {
                if (otherList == null) {
                    otherList = new ObjectArrayList<>();
                }
                otherList.add(entry);
            } else if (entry.fluid) {
                fluidList.add(entry);
                anyInexactFluid |= entry.mode != MatchMode.EXACT;
            } else {
                itemList.add(entry);
                anyInexactItem |= entry.mode != MatchMode.EXACT;
            }
            anyKeep |= entry.keep > 0;
        }
        itemEntries = itemList.toArray(new Entry[0]);
        fluidEntries = fluidList.toArray(new Entry[0]);
        buildOthers(otherList);
        inexactItems = anyInexactItem;
        inexactFluids = anyInexactFluid;
        keeping = anyKeep;
        version++;
    }

    /** Sorts the other kinds' entries by kind index, so matching one key looks at its own kind's entries only. */
    private void buildOthers(@Nullable ObjectArrayList<Entry> list) {
        if (list == null) {
            otherEntries = NONE;
            byKind = new Entry[0][];
            inexactByKind = new boolean[0];
            return;
        }
        otherEntries = list.toArray(new Entry[0]);
        int max = 0;
        for (Entry entry : otherEntries) {
            max = Math.max(max, entry.key.type().index());
        }
        Entry[][] sorted = new Entry[max + 1][];
        boolean[] inexact = new boolean[max + 1];
        for (int index = 0; index <= max; index++) {
            ObjectArrayList<Entry> ofKind = new ObjectArrayList<>();
            for (Entry entry : otherEntries) {
                if (entry.key.type().index() == index) {
                    ofKind.add(entry);
                    inexact[index] |= entry.mode != MatchMode.EXACT;
                }
            }
            sorted[index] = ofKind.isEmpty() ? NONE : ofKind.toArray(new Entry[0]);
        }
        byKind = sorted;
        inexactByKind = inexact;
    }

    /** Whether no slot names anything. */
    public boolean isBlank() {
        return itemEntries.length == 0 && fluidEntries.length == 0 && otherEntries.length == 0;
    }

    /**
     * Whether an import may take {@code resource}: everything while the filter is blank, else what an entry matches.
     */
    public boolean accepts(Resource resource) {
        if (isBlank()) {
            return true;
        }
        Entry[] entries = resource instanceof FluidResource ? fluidEntries : itemEntries;
        for (Entry entry : entries) {
            if (entry.matches(resource)) {
                return true;
            }
        }
        return false;
    }

    /**
     * {@link #accepts} for a key: everything the network stores while the filter is blank, else what an entry of its
     * kind matches. For a storage bus's stores and takes and the imports of other kinds; allocates nothing.
     */
    public boolean acceptsKey(StoredKey<?> key) {
        Entry[] entries;
        if (key.type() == ResourceTypes.ITEM) {
            entries = itemEntries;
        } else if (key.type() == ResourceTypes.FLUID) {
            entries = fluidEntries;
        } else if (!StorageKeys.storable(key)) {
            // Energy and unknown resources never pass, blank or not (ADR-0017).
            return false;
        } else {
            entries = entries(key.type());
        }
        if (isBlank()) {
            return true;
        }
        for (Entry entry : entries) {
            if (entry.matches(key)) {
                return true;
            }
        }
        return false;
    }

    /** How slot {@code slot} matches. */
    public MatchMode mode(int slot) {
        return modes[slot];
    }

    /** The tag slot {@code slot} matches by, if it is in tag mode. */
    public Optional<ResourceLocation> tag(int slot) {
        return Optional.ofNullable(tags[slot]);
    }

    /** How many of what slot {@code slot} matches an export port keeps in the inventory; 0 for no limit. */
    public int keep(int slot) {
        return keeps[slot];
    }

    /**
     * Steps slot {@code slot} through its match modes: exact, fuzzy, each of its item's or fluid's tags (in id order),
     * its mod, and back to exact ({@code forward} false steps back). An empty slot stays exact. Saves and wakes.
     */
    public void cycleMatch(int slot, boolean forward) {
        ItemStack stack = getItem(slot);
        if (stack.isEmpty()) {
            return;
        }
        List<ResourceLocation> options = tagOptions(stack);
        int steps = options.size() + 3;
        int at = position(modes[slot], tags[slot], options);
        int next = Math.floorMod(at + (forward ? 1 : -1), steps);
        if (next == 0) {
            modes[slot] = MatchMode.EXACT;
            tags[slot] = null;
        } else if (next == 1) {
            modes[slot] = MatchMode.FUZZY;
            tags[slot] = null;
        } else if (next == steps - 1) {
            modes[slot] = MatchMode.MOD;
            tags[slot] = null;
        } else {
            modes[slot] = MatchMode.TAG;
            tags[slot] = options.get(next - 2);
        }
        setChanged();
    }

    /**
     * Sets how slot {@code slot} matches; {@code tag} counts in tag mode only, and a tag its item or fluid is not in
     * makes the slot exact. An empty slot stays exact. Saves and wakes.
     */
    public void setMatch(int slot, MatchMode mode, @Nullable ResourceLocation tag) {
        if (getItem(slot).isEmpty()) {
            return;
        }
        modes[slot] = mode;
        tags[slot] = mode == MatchMode.TAG ? tag : null;
        setChanged();
    }

    /** Where {@code mode} and {@code tag} are in {@link #cycleMatch}'s steps. */
    private static int position(MatchMode mode, @Nullable ResourceLocation tag, List<ResourceLocation> options) {
        return switch (mode) {
            case EXACT -> 0;
            case FUZZY -> 1;
            case TAG -> tag == null ? 0 : Math.max(0, options.indexOf(tag)) + 2;
            case MOD -> options.size() + 2;
        };
    }

    /** Sets slot {@code slot}'s keep amount (negative counts as 0); saves and wakes when it changed. */
    public void setKeep(int slot, int keep) {
        int clamped = Math.max(0, keep);
        if (getItem(slot).isEmpty() || keeps[slot] == clamped) {
            return;
        }
        keeps[slot] = clamped;
        setChanged();
    }

    /**
     * Slot {@code slot}'s mode and tag as one number for a menu data slot: the mode's id in the low two bits, above
     * them the tag's position in {@link #tagOptions} plus one (0 for none).
     */
    public int matchData(int slot) {
        int tag = 0;
        ResourceLocation named = tags[slot];
        if (modes[slot] == MatchMode.TAG && named != null) {
            tag = tagOptions(getItem(slot)).indexOf(named) + 1;
        }
        return modes[slot].id() | (tag << 2);
    }

    /** The mode in a {@link #matchData} number. */
    public static MatchMode dataMode(int data) {
        return MatchMode.byId(data & 3);
    }

    /** The tag in a {@link #matchData} number for a slot holding {@code stack}; empty for none. */
    public static Optional<ResourceLocation> dataTag(int data, ItemStack stack) {
        int index = (data >>> 2) - 1;
        if (dataMode(data) != MatchMode.TAG || index < 0) {
            return Optional.empty();
        }
        List<ResourceLocation> options = tagOptions(stack);
        return index < options.size() ? Optional.of(options.get(index)) : Optional.empty();
    }

    /**
     * The tags a slot holding {@code stack} can match by, ordered by id: the item's tags, or for a filled bucket its
     * fluid's. Allocates; for settings and screens, never for matching.
     */
    public static List<ResourceLocation> tagOptions(ItemStack stack) {
        if (stack.isEmpty()) {
            return List.of();
        }
        StoredKey<?> ghost = ResourceGhostItem.key(stack);
        if (ghost != null) {
            return FilterKeys.tags(ghost);
        }
        List<ResourceLocation> out = new ArrayList<>();
        Fluid fluid = fluidOf(stack);
        if (fluid != null) {
            for (TagKey<Fluid> tag : KeyMatch.fluidTags(fluid)) {
                out.add(tag.location());
            }
        } else {
            for (TagKey<Item> tag : KeyMatch.tags(stack.getItem())) {
                out.add(tag.location());
            }
        }
        return out;
    }

    /** The namespace a mod entry for {@code stack} matches: its fluid's for a filled bucket, else its item's. */
    public static String modOf(ItemStack stack) {
        StoredKey<?> ghost = ResourceGhostItem.key(stack);
        if (ghost != null) {
            return FilterKeys.mod(ghost);
        }
        Fluid fluid = fluidOf(stack);
        return fluid != null ? KeyMatch.mod(fluid) : KeyMatch.mod(stack.getItem());
    }

    /** The fluid a filled bucket stands for; null for anything else. */
    static @Nullable Fluid fluidOf(ItemStack stack) {
        return stack.getItem() instanceof BucketItem bucket && !bucket.content.isSame(Fluids.EMPTY)
                ? bucket.content
                : null;
    }

    /** The slots' settings that differ from a fresh slot's, in slot order; what saves and items hold. */
    public List<PortEntrySettings> settings() {
        List<PortEntrySettings> out = new ArrayList<>();
        for (int i = 0; i < SIZE; i++) {
            PortEntrySettings settings = new PortEntrySettings(i, modes[i], Optional.ofNullable(tags[i]), keeps[i]);
            if (!getItem(i).isEmpty() && !settings.isDefault()) {
                out.add(settings);
            }
        }
        return out;
    }

    /**
     * Sets every slot's settings from {@code settings} (slots it leaves out are exact and keep nothing) without saving
     * or waking; call {@link #rebuild} after the items are in, as loading does.
     */
    void loadSettings(List<PortEntrySettings> settings) {
        for (int i = 0; i < SIZE; i++) {
            resetSlot(i);
        }
        for (PortEntrySettings each : settings) {
            int slot = each.slot();
            if (slot < 0 || slot >= SIZE) {
                continue;
            }
            modes[slot] = each.match();
            tags[slot] = each.match() == MatchMode.TAG ? each.tag().orElse(null) : null;
            keeps[slot] = Math.max(0, each.keep());
        }
    }

    /** The item entries in slot order; the array must not be changed. */
    Entry[] itemEntries() {
        return itemEntries;
    }

    /** The fluid entries (filled buckets) in slot order; the array must not be changed. */
    Entry[] fluidEntries() {
        return fluidEntries;
    }

    /** Whether an item entry (or with {@code fluid}, a fluid entry) matches more than its own key. */
    boolean inexact(boolean fluid) {
        return fluid ? inexactFluids : inexactItems;
    }

    /** The entries of {@code kind} in slot order (none for energy); the array must not be changed. */
    Entry[] entries(ResourceType<?> kind) {
        if (kind == ResourceTypes.ITEM) {
            return itemEntries;
        }
        if (kind == ResourceTypes.FLUID) {
            return fluidEntries;
        }
        int index = kind.index();
        Entry[][] sorted = byKind;
        return index >= 0 && index < sorted.length ? sorted[index] : NONE;
    }

    /** Whether an entry of {@code kind} matches more than its own key. */
    boolean inexact(ResourceType<?> kind) {
        if (kind == ResourceTypes.ITEM || kind == ResourceTypes.FLUID) {
            return inexact(kind == ResourceTypes.FLUID);
        }
        int index = kind.index();
        boolean[] inexact = inexactByKind;
        return index >= 0 && index < inexact.length && inexact[index];
    }

    /** Whether an entry keeps an amount (the regulator). */
    boolean keeping() {
        return keeping;
    }

    /** Bumped by every rebuild. */
    int version() {
        return version;
    }

    /**
     * One compiled entry: its slot, mode and keep amount, the key it names, and what it matches by (the base item or
     * fluid, a tag, a namespace). An entry of another kind ({@code other}) matches keys only, never item or fluid
     * resources, and holds an empty item resource. Immutable.
     */
    static final class Entry {
        final int slot;
        final MatchMode mode;
        final boolean fluid;
        final boolean other;
        final StoredKey<?> key;
        final Resource resource;
        final Object base;
        final @Nullable TagKey<Item> itemTag;
        final @Nullable TagKey<Fluid> fluidTag;
        /** An entry of another kind's tag test, resolved once; null without one. */
        final @Nullable Predicate<Object> kindTag;
        final String mod;
        final int keep;

        private Entry(int slot, MatchMode mode, boolean fluid, StoredKey<?> key, Resource resource, Object base,
                @Nullable TagKey<Item> itemTag, @Nullable TagKey<Fluid> fluidTag, String mod, int keep) {
            this(slot, mode, fluid, false, key, resource, base, itemTag, fluidTag, null, mod, keep);
        }

        private Entry(int slot, MatchMode mode, boolean fluid, boolean other, StoredKey<?> key, Resource resource,
                Object base, @Nullable TagKey<Item> itemTag, @Nullable TagKey<Fluid> fluidTag,
                @Nullable Predicate<Object> kindTag, String mod, int keep) {
            this.slot = slot;
            this.mode = mode;
            this.fluid = fluid;
            this.other = other;
            this.kindTag = kindTag;
            this.key = key;
            this.resource = resource;
            this.base = base;
            this.itemTag = itemTag;
            this.fluidTag = fluidTag;
            this.mod = mod;
            this.keep = keep;
        }

        static Entry of(int slot, ItemStack stack, MatchMode mode, @Nullable ResourceLocation tag, int keep) {
            Fluid fluid = fluidOf(stack);
            MatchMode effective = mode;
            if (mode == MatchMode.TAG && (tag == null || !tagOptions(stack).contains(tag))) {
                effective = MatchMode.EXACT;
            }
            if (stack.getItem() instanceof ResourceGhostItem) {
                // A ghost without a key (a client-made stack) names the unknown kind and matches nothing.
                StoredKey<?> ghost = ResourceGhostItem.key(stack);
                StoredKey<?> key = ghost != null
                        ? ghost
                        : UnknownResource.key(MaxtechStorage.id("ghost"), new CompoundTag());
                Predicate<Object> kindTag = effective == MatchMode.TAG && tag != null
                        ? FilterKeys.tagTest(key, tag)
                        : null;
                return new Entry(slot, effective, false, true, key, ItemResource.EMPTY, StorageKeys.base(key), null,
                        null, kindTag, FilterKeys.mod(key), keep);
            }
            if (fluid != null) {
                FluidKey key = FluidKey.of(fluid);
                TagKey<Fluid> fluidTag = effective == MatchMode.TAG && tag != null
                        ? TagKey.create(Registries.FLUID, tag)
                        : null;
                return new Entry(slot, effective, true, StorageKeys.of(key), StackKeys.toResource(key), fluid, null,
                        fluidTag, KeyMatch.mod(fluid), keep);
            }
            ItemKey key = ItemKey.of(stack);
            TagKey<Item> itemTag = effective == MatchMode.TAG && tag != null
                    ? TagKey.create(Registries.ITEM, tag)
                    : null;
            return new Entry(slot, effective, false, StorageKeys.of(key), StackKeys.toResource(key), key.item(),
                    itemTag, null, KeyMatch.mod(stack.getItem()), keep);
        }

        /** Whether the entry matches {@code resource}; allocates nothing. */
        // The base is an Item or Fluid, compared by identity like the registries do.
        @SuppressWarnings("ReferenceEquality")
        boolean matches(Resource resource) {
            if (other) {
                return false;
            }
            if (fluid) {
                if (!(resource instanceof FluidResource other)) {
                    return false;
                }
                return switch (mode) {
                    case EXACT -> this.resource.equals(other);
                    case FUZZY -> other.getFluid() == base;
                    case TAG -> fluidTag != null && KeyMatch.inFluidTag(other.getFluid(), fluidTag);
                    case MOD -> KeyMatch.fluidFromMod(other.getFluid(), mod);
                };
            }
            if (!(resource instanceof ItemResource other)) {
                return false;
            }
            return switch (mode) {
                case EXACT -> this.resource.equals(other);
                case FUZZY -> other.getItem() == base;
                case TAG -> itemTag != null && KeyMatch.inTag(other.getItem(), itemTag);
                case MOD -> KeyMatch.fromMod(other.getItem(), mod);
            };
        }

        /** Whether the entry matches {@code key}: never a key of another kind than its own. Allocates nothing. */
        // As above.
        @SuppressWarnings("ReferenceEquality")
        boolean matches(StoredKey<?> key) {
            if (other) {
                return matchesOther(key);
            }
            if (key.type() != this.key.type() || !StorageKeys.movable(key)) {
                return false;
            }
            if (mode == MatchMode.EXACT) {
                return this.key.equals(key);
            }
            if (mode == MatchMode.FUZZY) {
                return StorageKeys.base(key) == base;
            }
            return switch (key.key()) {
                case ItemKey item -> !fluid && (mode == MatchMode.TAG
                        ? itemTag != null && KeyMatch.inTag(item.item(), itemTag)
                        : KeyMatch.fromMod(item.item(), mod));
                case FluidKey liquid -> fluid && (mode == MatchMode.TAG
                        ? fluidTag != null && KeyMatch.inFluidTag(liquid.fluid(), fluidTag)
                        : KeyMatch.fluidFromMod(liquid.fluid(), mod));
                default -> false;
            };
        }

        /** {@link #matches(StoredKey)} for an entry of another kind: a stored key of that kind. Allocates nothing. */
        private boolean matchesOther(StoredKey<?> key) {
            if (key.type() != this.key.type() || !StorageKeys.storable(key) || this.key.isUnknown()) {
                return false;
            }
            return switch (mode) {
                case EXACT -> this.key.equals(key);
                case FUZZY -> base.equals(StorageKeys.base(key));
                case TAG -> kindTag != null && kindTag.test(key.key());
                case MOD -> mod.equals(FilterKeys.mod(key));
            };
        }
    }
}
