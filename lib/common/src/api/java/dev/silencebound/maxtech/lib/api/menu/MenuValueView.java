package dev.silencebound.maxtech.lib.api.menu;

import dev.silencebound.maxtech.lib.api.machine.MachineLabel;
import dev.silencebound.maxtech.lib.api.filter.SlotFilter;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The current values of one open menu. On the client: what the server sent last, or zero, the enum's first constant and
 * no resource before the first values arrive (on the first tick after the menu opens). On the server: what the getters
 * returned when the menu last read them. Reads never allocate. Each method throws {@link IllegalArgumentException} for
 * a handle from another declaration (wrong position or kind). Main thread of its side.
 */
public interface MenuValueView {
    /** The int value. */
    int get(IntValue value);

    /** The long value. */
    long get(LongValue value);

    /** The enum constant; the enum's first constant before the first values arrive. */
    <E extends Enum<E>> E get(EnumValue<E> value);

    /** Stored energy in MU. */
    long stored(EnergyValue value);

    /** Energy capacity in MU. */
    long capacity(EnergyValue value);

    /** Work done. */
    long current(ProgressValue value);

    /** Work in total; zero when the host reports none. */
    long total(ProgressValue value);

    /**
     * The fluid of a tank declared as a fluid tank (the fluid {@code tank}, or a tank of {@code ResourceTypes.FLUID}),
     * with its components; empty when the tank is, or holds unknown contents. Throws {@link IllegalArgumentException}
     * for a tank of another or any kind.
     */
    Optional<FluidKey> fluid(TankValue value);

    /**
     * The resource of any tank, with its kind; empty when the tank is. Unknown contents (a kind the client lacks, or a
     * saved resource that no longer loads) are an {@link dev.silencebound.maxtech.lib.api.resource.UnknownResource
     * UnknownResource}, which screens show as unknown rather than empty.
     */
    Optional<StoredKey<?>> resource(TankValue value);

    /**
     * The kind the tank was declared with: {@code ResourceTypes.FLUID} for a fluid tank, the given kind for a typed
     * tank, null for a {@code resourceTank} of any kind. A screen takes the unit for an empty tank from it
     * ({@code kind.unit()}, falling back to a unit of its own when null). Loads {@code ResourceTypes} for fluid tanks.
     */
    @Nullable
    ResourceType<?> kind(TankValue value);

    /** Amount in the resource's unit (mB for fluids). */
    long amount(TankValue value);

    /** Capacity in the resource's unit. */
    long capacity(TankValue value);

    /**
     * The item filter; an empty filter of the declared shape before the first values arrive. On the client a ghost slot
     * whose saved key no longer loads is {@linkplain SlotFilter#isUnknown unknown} without its saved data.
     */
    SlotFilter<ItemKey> filter(FilterValue value);

    /** The label of a label tab; {@link MachineLabel#NONE} until the server sent one. */
    MachineLabel label(LabelValue value);
}
