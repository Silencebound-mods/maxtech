package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.sampler.SamplerItem;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.DangerClasses;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.lib.api.filter.SlotFilter;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.lib.api.transfer.PortFilter;
import com.mojang.serialization.Codec;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * The gel vat (Farms PRD 5.3): a specimen block with a screen ({@link VatMenu}) that holds one mob specimen, four
 * upgrade slots and a drop filter. It never ticks and does no work itself: beside a lab tube it joins that lab
 * ({@link LabNetwork}), whose rolls task rolls the specimen's mob loot table once per cycle and puts the drops the
 * filter passes into the lab hub's output; the drops it does not pass are discarded (PRD 9), and the cycle costs the
 * same either way. A vat beside two lab networks belongs to the first that took it. Server thread only.
 */
public final class GelVatBlockEntity extends BlockEntity {
    /** The specimen slot. */
    public static final int SPECIMEN = 0;
    /** The first of the upgrade slots. */
    public static final int UPGRADE_FIRST = 1;
    /** Upgrade slots per vat (FM2 decision, 2026-11-29). */
    public static final int UPGRADES = 4;
    /** All slots. */
    public static final int SIZE = UPGRADE_FIRST + UPGRADES;
    /** Ghost slots of the drop filter. */
    public static final int FILTER_SLOTS = 8;
    /** Tag slots of the drop filter. */
    public static final int FILTER_TAGS = 4;
    /**
     * The slots' shape, from which a client menu builds its empty copy too: one specimen, and upgrade slots that take
     * nothing until speed and batch upgrades exist.
     */
    public static final ItemSlots.Builder SHAPE = ItemSlots.builder(SIZE)
            .input(SPECIMEN, SPECIMEN + 1, GelVatBlockEntity::accepts).limit(SPECIMEN, SPECIMEN + 1, 1)
            .input(UPGRADE_FIRST, SIZE, stack -> false).limit(UPGRADE_FIRST, SIZE, 1);
    /** A new vat's filter: an empty deny list, which passes every drop. */
    public static final SlotFilter<ItemKey> NO_FILTER = SlotFilter.items(FILTER_SLOTS, FILTER_TAGS);

    private static final Codec<SlotFilter<ItemKey>> FILTER_CODEC = SlotFilter.codec(ResourceKinds.ITEM, FILTER_SLOTS,
            FILTER_TAGS);
    private static final String ITEMS = "items";
    private static final String FILTER = "filter";
    /** FM1's save of the specimen, before the vat had slots; read once and saved as a slot. */
    private static final String LEGACY_SPECIMEN = "specimen";
    private static final String NEXT_ROLL = "next_roll";

    private final ItemSlots slots = SHAPE.build(this::slotChanged);
    private SlotFilter<ItemKey> filter = NO_FILTER;
    private @Nullable LabNetwork lab;
    /**
     * The never-spawned mob the vat rolls loot as (the loot context's killed entity), made on the first roll and
     * dropped when the specimen changes; null before that.
     */
    private @Nullable Entity rollEntity;
    /**
     * Whether {@link #rollEntity} was looked up for the current specimen, so a mob that cannot be made is not retried.
     */
    private boolean rollEntityKnown;
    /**
     * Game time of the specimen's next roll, or -1 before its first cycle starts. Saved with the vat so a reload goes
     * on mid-cycle, but never put on the vat's dropped item: a placed vat starts a fresh cycle.
     */
    private long nextRoll = -1;

    public GelVatBlockEntity(BlockPos pos, BlockState state) {
        super(FarmsContent.GEL_VAT_ENTITY.get(), pos, state);
    }

    /** The vat's slots: the specimen ({@link #SPECIMEN}) and the upgrades. */
    public ItemSlots slots() {
        return slots;
    }

    /** The specimen in the vat, possibly empty; live, read only. */
    public ItemStack specimen() {
        return slots.stack(SPECIMEN);
    }

    /**
     * Whether {@code stack} can go into a vat: a specimen item of a mob that exists and is not a boss
     * ({@code c:bosses}), as the sampler takes them.
     */
    public static boolean accepts(ItemStack stack) {
        return mobType(stack).isPresent();
    }

    /** Puts one of {@code stack} in when the vat is empty and takes it; returns whether it went in. */
    public boolean insert(ItemStack stack) {
        if (!specimen().isEmpty() || slots.unknown(SPECIMEN) || !accepts(stack)) {
            return false;
        }
        setSpecimen(stack.copyWithCount(1));
        return true;
    }

    /** Takes the specimen out; empty when there is none. */
    public ItemStack take() {
        ItemStack taken = specimen().copy();
        if (!taken.isEmpty()) {
            setSpecimen(ItemStack.EMPTY);
        }
        return taken;
    }

    /** Replaces the specimen (one item or empty) and tells the lab; for the block, loading and GameTests. */
    public void setSpecimen(ItemStack stack) {
        if (slots.unknown(SPECIMEN)) {
            slots.discardUnknown(SPECIMEN);
        }
        slots.set(SPECIMEN, stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1));
    }

    private void slotChanged(int slot) {
        setChanged();
        if (slot != SPECIMEN) {
            return;
        }
        rollEntity = null;
        rollEntityKnown = false;
        nextRoll = -1;
        LabNetwork current = lab;
        if (current != null && current.isAlive()) {
            current.vatChanged();
        }
    }

    /** The drop filter: drops it does not pass are discarded. */
    public SlotFilter<ItemKey> filter() {
        return filter;
    }

    /** Replaces the drop filter (one of {@link #FILTER_SLOTS} and {@link #FILTER_TAGS}); the screen's edits. */
    public void setFilter(SlotFilter<ItemKey> value) {
        if (!value.hasShape(FILTER_SLOTS, FILTER_TAGS)) {
            throw new IllegalArgumentException(
                    "A gel vat filter has " + FILTER_SLOTS + " slots and " + FILTER_TAGS + " tags, got " + value);
        }
        if (!value.equals(filter)) {
            filter = value;
            setChanged();
        }
    }

    /** Whether the filter passes every drop (an empty deny list), so the lab need not test drops at all. */
    public boolean keepsEveryDrop() {
        return filter.mode() == PortFilter.Mode.DENY && filter.isBlank();
    }

    /**
     * The mob whose loot the vat rolls, made once per specimen and never added to the level, at the vat's position;
     * null when the vat is empty or the specimen's mob cannot be made (removed mod, disabled feature).
     */
    public @Nullable Entity rollEntity(ServerLevel level) {
        if (rollEntityKnown) {
            return rollEntity;
        }
        rollEntityKnown = true;
        EntityType<?> type = mobType(specimen()).orElse(null);
        Entity made = type == null ? null : type.create(level, EntitySpawnReason.LOAD);
        if (made != null) {
            made.setPos(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
        }
        rollEntity = made;
        return made;
    }

    /** The danger class of the specimen's mob; null for an empty vat or a mob that cannot be rolled. */
    public @Nullable DangerClass dangerClass() {
        if (!(level instanceof ServerLevel server)) {
            return null;
        }
        Entity mob = rollEntity(server);
        return mob == null ? null : DangerClasses.classOf(mob.getType());
    }

    /** The specimen's generation, 0 for an empty vat. */
    public int generation() {
        Specimen data = SpecimenItem.data(specimen());
        return data == null ? 0 : data.generation();
    }

    private static Optional<EntityType<?>> mobType(ItemStack stack) {
        if (!(stack.getItem() instanceof SpecimenItem)) {
            return Optional.empty();
        }
        Specimen data = SpecimenItem.data(stack);
        if (data == null || data.kind() != SpecimenKind.MOB) {
            return Optional.empty();
        }
        return BuiltInRegistries.ENTITY_TYPE.getOptional(data.target())
                .filter(type -> !type.builtInRegistryHolder().is(SamplerItem.BOSSES));
    }

    /** Game time of the specimen's next roll, or -1 before its first cycle; for the lab's rolls. */
    public long nextRoll() {
        return nextRoll;
    }

    /** Sets the next roll's game time (-1: no cycle yet); called by the lab's rolls and GameTests only. */
    public void setNextRoll(long gameTime) {
        long value = Math.max(-1, gameTime);
        if (value != nextRoll) {
            nextRoll = value;
            setChanged();
        }
    }

    /** The lab network the vat belongs to, or empty while none took it. */
    public Optional<LabNetwork> lab() {
        LabNetwork current = lab;
        return current == null || !current.isAlive() ? Optional.empty() : Optional.of(current);
    }

    /** Whether {@code network} may take the vat: it belongs to no other live lab. */
    public boolean isFreeFor(LabNetwork network) {
        LabNetwork current = lab;
        return current == null || current == network || !current.isAlive();
    }

    /**
     * {@code network} found the vat beside its tubes ({@code joined}) or no longer does; a vat let go of has the tubes
     * beside it look again, so another lab beside it may take it. Called by the lab only.
     */
    public void setLab(LabNetwork network, boolean joined) {
        if (joined) {
            lab = network;
        } else if (lab == network) {
            lab = null;
            if (level != null && !isRemoved()) {
                LabTubes.neighbourChanged(level, worldPosition);
            }
        }
    }

    /** Whether the vat holds nothing worth keeping on its dropped item: no item in a slot and the default filter. */
    public boolean isPristine() {
        for (int slot = 0; slot < SIZE; slot++) {
            if (!slots.stack(slot).isEmpty() || slots.unknown(slot)) {
                return false;
            }
        }
        return slots.overflow().isEmpty() && filter.equals(NO_FILTER);
    }

    /** The vat's item with its contents and settings, for drops. */
    public ItemStack toItemStack(HolderLookup.Provider registries) {
        ItemStack stack = new ItemStack(getBlockState().getBlock());
        writeContents(stack, registries);
        return stack;
    }

    /** Puts the slots and the filter on {@code stack} (its block entity data); nothing for a pristine vat. */
    public void writeContents(ItemStack stack, HolderLookup.Provider registries) {
        if (!isPristine()) {
            CompoundTag data = saveCustomOnly(registries);
            // A placed vat starts a fresh cycle, so breaking and placing it never makes a roll due early.
            data.remove(NEXT_ROLL);
            stack.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.<BlockEntityType<?>>of(getType(), data));
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        // The lab finds the vat gone when its tubes look again; its rolls skip a removed vat until then.
        lab = null;
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        slots.save(out.child(ITEMS));
        if (!filter.equals(NO_FILTER)) {
            out.store(FILTER, FILTER_CODEC, filter);
        }
        if (nextRoll >= 0) {
            out.putLong(NEXT_ROLL, nextRoll);
        }
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        in.child(ITEMS).ifPresent(slots::load);
        if (specimen().isEmpty() && !slots.unknown(SPECIMEN)) {
            in.read(LEGACY_SPECIMEN, ItemStack.CODEC).ifPresent(stack -> slots.set(SPECIMEN, stack));
        }
        filter = in.read(FILTER, FILTER_CODEC).orElse(NO_FILTER);
        nextRoll = in.getLongOr(NEXT_ROLL, -1);
        rollEntity = null;
        rollEntityKnown = false;
    }
}
