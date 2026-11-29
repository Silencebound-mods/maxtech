package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.sampler.SamplerItem;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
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
 * The gel vat, FM1's minimal specimen block (Farms PRD 5.3; FM2 adds danger classes, rate modes and upgrades): it holds
 * one mob specimen and nothing else. It never ticks and does no work itself: beside a lab tube it joins that lab
 * ({@link LabNetwork}), whose rolls task rolls the specimen's mob loot table once per cycle and puts the drops into the
 * lab hub's output. A vat beside two lab networks belongs to the first that took it. Server thread only.
 */
public final class GelVatBlockEntity extends BlockEntity {
    private static final String SPECIMEN = "specimen";

    private ItemStack specimen = ItemStack.EMPTY;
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

    public GelVatBlockEntity(BlockPos pos, BlockState state) {
        super(FarmsContent.GEL_VAT_ENTITY.get(), pos, state);
    }

    /** The specimen in the vat, possibly empty; live, read only. */
    public ItemStack specimen() {
        return specimen;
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
        if (!specimen.isEmpty() || !accepts(stack)) {
            return false;
        }
        setSpecimen(stack.copyWithCount(1));
        return true;
    }

    /** Takes the specimen out; empty when there is none. */
    public ItemStack take() {
        ItemStack taken = specimen;
        if (!taken.isEmpty()) {
            setSpecimen(ItemStack.EMPTY);
        }
        return taken;
    }

    /** Replaces the specimen (one item or empty) and tells the lab; for the block, loading and GameTests. */
    public void setSpecimen(ItemStack stack) {
        specimen = stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
        rollEntity = null;
        rollEntityKnown = false;
        setChanged();
        LabNetwork current = lab;
        if (current != null && current.isAlive()) {
            current.vatChanged();
        }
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
        EntityType<?> type = mobType(specimen).orElse(null);
        Entity made = type == null ? null : type.create(level, EntitySpawnReason.LOAD);
        if (made != null) {
            made.setPos(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
        }
        rollEntity = made;
        return made;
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

    /** Whether the vat holds nothing worth keeping on its dropped item. */
    public boolean isPristine() {
        return specimen.isEmpty();
    }

    /** The vat's item with its specimen, for drops. */
    public ItemStack toItemStack(HolderLookup.Provider registries) {
        ItemStack stack = new ItemStack(getBlockState().getBlock());
        writeContents(stack, registries);
        return stack;
    }

    /** Puts the specimen on {@code stack} (its block entity data); nothing for an empty vat. */
    public void writeContents(ItemStack stack, HolderLookup.Provider registries) {
        if (!isPristine()) {
            stack.set(DataComponents.BLOCK_ENTITY_DATA,
                    TypedEntityData.<BlockEntityType<?>>of(getType(), saveCustomOnly(registries)));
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
        if (!specimen.isEmpty()) {
            out.store(SPECIMEN, ItemStack.CODEC, specimen);
        }
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        specimen = in.read(SPECIMEN, ItemStack.CODEC).orElse(ItemStack.EMPTY);
        rollEntity = null;
        rollEntityKnown = false;
    }
}
