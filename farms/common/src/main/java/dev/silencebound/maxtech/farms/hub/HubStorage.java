package dev.silencebound.maxtech.farms.hub;

import dev.silencebound.maxtech.lib.api.save.SaveViews;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.nutrient.NutrientTags;
import dev.silencebound.maxtech.farms.sampler.SamplerItem;
import dev.silencebound.maxtech.farms.shim.Remainders;
import dev.silencebound.maxtech.lib.api.inventory.FluidTank;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.world.item.ItemStack;
import dev.silencebound.maxtech.lib.shim.misc.ItemStackTemplate;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import dev.silencebound.maxtech.farms.shim.FuelValues;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
// PLATFORM-LEAK: NeoForge's transfer types; Lib's handlers of the tank and slots are NeoForge handlers.
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;

/**
 * Everything the lab hub holds besides energy, on Lib's inventory api: the nutrient tank ({@link #tank()}) and one
 * {@link ItemSlots} with the fuel slot ({@link #FUEL}), the output buffer ({@link #OUTPUT_FIRST} on,
 * {@link #OUTPUT_SLOTS} slots, take-only) and the sampler charging slot ({@link #SAMPLER}), with their save format and
 * the views other mods get. Server thread only.
 *
 * <p>
 * Stacks a save held for no slot (the overflow of {@link #slots()}) stay in the hub's save and its dropped item and are
 * never handed out in production; unknown items and an unknown tank are kept the same way. The tank's capacity is fixed
 * when the storage is made: a changed {@code hub.tankCapacity} applies to hubs placed afterwards (a screen shows
 * {@link FluidTank#capacity()}, never the config).
 */
public final class HubStorage {
    /** The fuel slot: any furnace fuel. */
    public static final int FUEL = 0;
    /** The first output slot. */
    public static final int OUTPUT_FIRST = 1;
    /** Output slots: three rows. */
    public static final int OUTPUT_SLOTS = 27;
    /** The sampler charging slot: one sampler. */
    public static final int SAMPLER = OUTPUT_FIRST + OUTPUT_SLOTS;
    /** All slots. */
    public static final int SIZE = SAMPLER + 1;

    private static volatile Supplier<@Nullable FuelValues> clientFuels = () -> null;
    /**
     * The slots' shape, from which a client menu builds its empty copy; its fuel filter asks the client's furnace fuels
     * ({@link #setClientFuels}). The hub's own slots replace that filter with one over its level.
     */
    public static final ItemSlots.Builder SHAPE = shape(stack -> {
        FuelValues fuels = clientFuels.get();
        return fuels != null && burnTime(fuels, stack) > 0;
    });

    /** Told when the contents change; fuel, output and sampler changes separately, since they can start work. */
    public interface Listener {
        /** Anything changed (after the root transaction committed, or at once for the machine's own changes). */
        void changed();

        /** The tank changed. */
        void tankChanged();

        /** The fuel slot changed. */
        void fuelChanged();

        /** The output buffer changed: room may have opened for a fuel remainder. */
        void outputChanged();

        /** The sampler slot changed. */
        void samplerChanged();
    }

    private static final String PENDING_REMAINDER = "pending_remainder";
    private static final String ROLL_OVERFLOW = "roll_overflow";
    private static final String ROLL_OVERFLOW_UNKNOWN = "roll_overflow_unknown";

    private final ItemSlots slots;
    private final FluidTank tank;
    private final Listener listener;
    private ItemStack pendingRemainder = ItemStack.EMPTY;
    /** A saved pending remainder that no longer loads (its mod was removed), kept as saved; null when none. */
    private @Nullable Dynamic<?> unknownRemainder;
    /** Rolled drops that found no room in the output; saved, and they go into the output before the lab rolls again. */
    private final ObjectArrayList<ItemStack> rollOverflow = new ObjectArrayList<>();
    /** Saved roll overflow entries that no longer load (their mod was removed), kept as saved. */
    private final ObjectArrayList<Dynamic<?>> unknownOverflow = new ObjectArrayList<>();
    private @Nullable ResourceHandler<FluidResource> fluidHandler;
    private @Nullable HubItemHandler itemHandler;

    /** Storage for a hub in {@code level} (null while the block entity has none); public for GameTests. */
    @VisibleForTesting
    public HubStorage(Supplier<@Nullable Level> level, Listener listener) {
        this.listener = listener;
        slots = shape(stack -> {
            Level current = level.get();
            return current != null && burnTime(FuelValues.of(current), stack) > 0;
        }).build(slot -> slotChanged(listener, slot));
        tank = FluidTank.create(FarmsServerConfig.hubTankCapacity(), key -> key.fluid().is(NutrientTags.MEDIA), () -> {
            listener.changed();
            listener.tankChanged();
        });
    }

    private static ItemSlots.Builder shape(Predicate<ItemStack> fuel) {
        return ItemSlots.builder(SIZE).input(FUEL, FUEL + 1, fuel).output(OUTPUT_FIRST, SAMPLER)
                .input(SAMPLER, SIZE, stack -> stack.getItem() instanceof SamplerItem).limit(SAMPLER, SIZE, 1);
    }

    private static void slotChanged(Listener listener, int slot) {
        listener.changed();
        // -1 is the overflow list (stacks a save held for no slot): nothing there starts work.
        if (slot == FUEL) {
            listener.fuelChanged();
        } else if (slot == SAMPLER) {
            listener.samplerChanged();
        } else if (slot >= OUTPUT_FIRST) {
            listener.outputChanged();
        }
    }

    /**
     * Where the fuel filter of {@link #SHAPE} finds the client's furnace fuels; Farms' client glue sets it once. Until
     * then (and on a dedicated server, where the shape builds no menu) the client copy takes no fuel by itself, which
     * only costs a click its client-side prediction.
     */
    public static void setClientFuels(Supplier<@Nullable FuelValues> source) {
        clientFuels = Objects.requireNonNull(source, "source");
    }

    /**
     * The nutrient tank, for nutrient media only ({@link NutrientTags#MEDIA}); capacity {@code hub.tankCapacity} when
     * the hub was made.
     */
    public FluidTank tank() {
        return tank;
    }

    /**
     * The tier of the medium in the tank, or empty while the tank is empty (or holds an unknown fluid). The tank holds
     * one medium at a time, so this is the tier that sets the allowed danger class of the hub's lab.
     */
    public Optional<MediumTier> mediumTier() {
        return tank.resource().flatMap(key -> MediumTier.of(key.fluid()));
    }

    /** The fuel slot, output buffer and sampler slot; see the slot constants. */
    public ItemSlots slots() {
        return slots;
    }

    /** Lib's handler of the tank: what the fluid capability, hand use and the fluid ports move fluid through. */
    public ResourceHandler<FluidResource> fluidHandler() {
        ResourceHandler<FluidResource> handler = fluidHandler;
        if (handler == null) {
            handler = HubHandlers.fluids(tank);
            fluidHandler = handler;
        }
        return handler;
    }

    /** The item capability: fuel goes in, output comes out; the sampler slot is not part of it. */
    public HubItemHandler itemHandler() {
        HubItemHandler handler = itemHandler;
        if (handler == null) {
            handler = new HubItemHandler(HubHandlers.items(slots));
            itemHandler = handler;
        }
        return handler;
    }

    /** Whether tank, slots, the slots' overflow and the pending fuel remainder are all empty. */
    public boolean isEmpty() {
        if (tank.amount() > 0 || tank.unknown() || !slots.overflow().isEmpty() || !pendingRemainder.isEmpty()
                || unknownRemainder != null || !rollOverflow.isEmpty() || !unknownOverflow.isEmpty()) {
            return false;
        }
        for (int slot = 0; slot < SIZE; slot++) {
            if (!slots.stack(slot).isEmpty() || slots.unknown(slot)) {
                return false;
            }
        }
        return true;
    }

    /** The sampler in the charging slot, possibly empty; live, read only. */
    public ItemStack sampler() {
        return slots.stack(SAMPLER);
    }

    /** Whether the fuel slot holds something that burns. */
    boolean hasFuel(Level current) {
        ItemStack stack = slots.stack(FUEL);
        return !stack.isEmpty() && burnTime(FuelValues.of(current), stack) > 0;
    }

    /** Ticks {@code stack} burns in a furnace, from NeoForge's burn time hook (data map and item overrides). */
    static int burnTime(FuelValues fuels, ItemStack stack) {
        // PLATFORM-LEAK: NeoForge's patched ItemStack#getBurnTime, which vanilla's deprecated FuelValues lookup skips.
        return fuels.burnTime(stack);
    }

    /**
     * Takes one fuel item out of the fuel slot and returns its burn time, or 0 when nothing burns. Its remainder (an
     * empty bucket) goes into the output buffer, so pipes can take it; when it does not fit, nothing is taken. If the
     * buffer changed under the extraction and the remainder no longer fits, the fuel is put back; if that fails too,
     * the fuel burns and the part of the remainder that did not fit becomes the {@link #pendingRemainder()}, which is
     * saved and goes into the output before any further fuel is taken.
     */
    int takeFuel(Level current) {
        return takeFuel(current, () -> {
        });
    }

    /**
     * {@link #takeFuel(Level)} running {@code afterExtract} between taking the fuel and inserting its remainder: a hook
     * for tests that change the output buffer right there.
     */
    @VisibleForTesting
    public int takeFuel(Level current, Runnable afterExtract) {
        if (!flushPendingRemainder()) {
            return 0;
        }
        ItemStack stack = slots.stack(FUEL);
        int time = stack.isEmpty() ? 0 : burnTime(FuelValues.of(current), stack);
        if (time <= 0) {
            return 0;
        }
        ItemStackTemplate remainder = Remainders.of(stack);
        ItemStack left = remainder == null ? ItemStack.EMPTY : remainder.create();
        if (!left.isEmpty() && insertOutput(left, true) < left.getCount()) {
            return 0;
        }
        ItemStack fuel = stack.copyWithCount(1);
        if (slots.extract(FUEL, 1, false) != 1) {
            return 0;
        }
        afterExtract.run();
        if (!left.isEmpty()) {
            int inserted = insertOutput(left, false);
            if (inserted < left.getCount()) {
                // The listener of the extraction changed the buffer in between: undo, so neither fuel nor remainder is
                // lost or duplicated. The fuel goes back onto what the slot holds now, which may have changed too.
                if (slots.insert(FUEL, fuel, false) == 1) {
                    extractOutput(left, inserted);
                    return 0;
                }
                // The fuel slot filled up or changed item meanwhile too: the fuel burns after all and the part of its
                // remainder that did not fit waits as the pending remainder. Only a test hook changes both inside this
                // call.
                pendingRemainder = left.copyWithCount(left.getCount() - inserted);
                listener.changed();
            }
        }
        return time;
    }

    /**
     * A fuel remainder that found no room in the output when its fuel burned (empty when none); read only. It is saved,
     * travels on the dropped hub and counts for {@link #isEmpty()}. One that no longer loads is kept as saved instead
     * ({@link #pendingRemainderUnknown()}).
     */
    public ItemStack pendingRemainder() {
        return pendingRemainder;
    }

    /**
     * Whether the save held a pending remainder that no longer loads (its mod was removed): it is saved back as it was,
     * so it returns with its mod, and like an unknown fuel item it stops further fuel from being taken until then.
     */
    public boolean pendingRemainderUnknown() {
        return unknownRemainder != null;
    }

    /** Moves what it can of the pending remainder into the output; whether none is left. */
    private boolean flushPendingRemainder() {
        if (unknownRemainder != null) {
            return false;
        }
        if (pendingRemainder.isEmpty()) {
            return true;
        }
        int inserted = insertOutput(pendingRemainder, false);
        if (inserted > 0) {
            pendingRemainder = pendingRemainder.copyWithCount(pendingRemainder.getCount() - inserted);
            listener.changed();
        }
        return pendingRemainder.isEmpty();
    }

    /**
     * Puts a rolled drop into the output buffer; what does not fit waits in the roll overflow
     * ({@link #rollOverflow()}), so no drop is ever lost. {@code stack} is not changed.
     */
    public void insertRollDrop(ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        int inserted = insertOutput(stack, false);
        if (inserted < stack.getCount()) {
            rollOverflow.add(stack.copyWithCount(stack.getCount() - inserted));
            listener.changed();
        }
    }

    /**
     * Rolled drops waiting for room in the output, oldest first; read only. Saved, carried by the dropped hub and
     * counted by {@link #isEmpty()}.
     */
    public List<ItemStack> rollOverflow() {
        return Collections.unmodifiableList(rollOverflow);
    }

    /** Whether rolled drops wait for room in the output. */
    public boolean hasRollOverflow() {
        return !rollOverflow.isEmpty();
    }

    /** Moves what it can of the roll overflow into the output; returns whether none is left. */
    public boolean flushRollOverflow() {
        boolean changed = false;
        for (int i = 0; i < rollOverflow.size();) {
            ItemStack stack = rollOverflow.get(i);
            int inserted = insertOutput(stack, false);
            if (inserted >= stack.getCount()) {
                rollOverflow.remove(i);
                changed = true;
            } else {
                if (inserted > 0) {
                    rollOverflow.set(i, stack.copyWithCount(stack.getCount() - inserted));
                    changed = true;
                }
                i++;
            }
        }
        if (changed) {
            listener.changed();
        }
        return rollOverflow.isEmpty();
    }

    private void extractOutput(ItemStack stack, int amount) {
        int left = amount;
        for (int slot = OUTPUT_FIRST; slot < SAMPLER && left > 0; slot++) {
            if (ItemStack.isSameItemSameComponents(slots.stack(slot), stack)) {
                left -= slots.extract(slot, left, false);
            }
        }
    }

    /**
     * Puts up to {@code stack.getCount()} of {@code stack} into the output buffer, onto matching stacks first, then
     * into empty slots; returns how many went in (would go in, when simulating). The machine's own access: never inside
     * a transfer transaction. {@code stack} is not changed.
     */
    public int insertOutput(ItemStack stack, boolean simulate) {
        int left = stack.getCount();
        for (int pass = 0; pass < 2 && left > 0; pass++) {
            for (int slot = OUTPUT_FIRST; slot < SAMPLER && left > 0; slot++) {
                ItemStack here = slots.stack(slot);
                boolean fits = pass == 0
                        ? !here.isEmpty() && ItemStack.isSameItemSameComponents(here, stack)
                        : here.isEmpty() && !slots.unknown(slot);
                if (fits) {
                    left -= slots.insert(slot, stack.copyWithCount(left), simulate);
                }
            }
        }
        return stack.getCount() - left;
    }

    void save(ValueOutput out) {
        tank.save(SaveViews.output(out.child("nutrient")));
        slots.save(SaveViews.output(out.child("items")));
        Dynamic<?> unknown = unknownRemainder;
        if (unknown != null) {
            out.store(PENDING_REMAINDER, Codec.PASSTHROUGH, unknown);
        } else if (!pendingRemainder.isEmpty()) {
            out.store(PENDING_REMAINDER, ItemStack.CODEC, pendingRemainder);
        }
        if (!rollOverflow.isEmpty()) {
            ValueOutput.TypedOutputList<ItemStack> list = out.list(ROLL_OVERFLOW, ItemStack.CODEC);
            for (int i = 0; i < rollOverflow.size(); i++) {
                list.add(rollOverflow.get(i));
            }
        }
        if (!unknownOverflow.isEmpty()) {
            ValueOutput.TypedOutputList<Dynamic<?>> list = out.list(ROLL_OVERFLOW_UNKNOWN, Codec.PASSTHROUGH);
            for (int i = 0; i < unknownOverflow.size(); i++) {
                list.add(unknownOverflow.get(i));
            }
        }
    }

    void load(ValueInput in) {
        in.child("nutrient").map(SaveViews::input).ifPresent(tank::load);
        in.child("items").map(SaveViews::input).ifPresent(slots::load);
        // Like Lib's ItemSlots: only a full decode counts (a partial one would drop what did not decode, a removed
        // mod's component say), anything less is kept as saved.
        pendingRemainder = ItemStack.EMPTY;
        unknownRemainder = null;
        Optional<Dynamic<?>> raw = in.read(PENDING_REMAINDER, Codec.PASSTHROUGH);
        if (raw.isPresent()) {
            Optional<ItemStack> stack = ItemStack.CODEC.parse(raw.get()).result();
            if (stack.isPresent()) {
                pendingRemainder = stack.get();
            } else {
                unknownRemainder = raw.get();
            }
        }
        rollOverflow.clear();
        unknownOverflow.clear();
        // Each entry on its own, like the pending remainder: one that no longer loads is kept as saved and tried again
        // on the next load.
        loadOverflow(in.read(ROLL_OVERFLOW, Codec.PASSTHROUGH.listOf()).orElse(List.of()));
        loadOverflow(in.read(ROLL_OVERFLOW_UNKNOWN, Codec.PASSTHROUGH.listOf()).orElse(List.of()));
    }

    private void loadOverflow(List<Dynamic<?>> entries) {
        for (Dynamic<?> entry : entries) {
            Optional<ItemStack> stack = ItemStack.CODEC.parse(entry).result();
            if (stack.isPresent() && !stack.get().isEmpty()) {
                rollOverflow.add(stack.get());
            } else {
                unknownOverflow.add(entry);
            }
        }
    }
}
