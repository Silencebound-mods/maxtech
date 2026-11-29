package dev.silencebound.maxtech.lib.api.recipe;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import net.minecraft.world.level.ItemLike;
import org.jetbrains.annotations.ApiStatus;

/**
 * Which machine shows each {@link MachineRecipeType} in recipe viewers. A mod registers every type it defines once,
 * during mod construction, with the machine's item; Lib then gives the type a JEI category (title
 * {@code recipe_category.<namespace>.<path>}, which the mod adds to its lang; the machine as icon and catalyst) and
 * syncs the type's recipes to clients. A type without a registration has no category, which a mod's GameTest can check
 * with {@link #isRegistered}. KubeJS schemas need no registration: Lib adds one for every {@link MachineRecipeType}.
 * Registering costs nothing when no recipe viewer is installed. Thread-safe: mods register in parallel during
 * construction.
 */
@ApiStatus.Experimental
public final class MachineRecipeViews {
    private static final List<Entry> ENTRIES = new CopyOnWriteArrayList<>();

    private MachineRecipeViews() {
    }

    /**
     * A registered type and its machine.
     *
     * @param type
     *            the recipe type
     * @param machine
     *            the machine's item, read late (after items are registered)
     * @param adjuster
     *            the machine's recipe adjuster ({@code MachineProcess.Builder#recipeAdjuster}), applied to each recipe
     *            the viewer page draws; identity for none
     */
    public record Entry(MachineRecipeType type, Supplier<? extends ItemLike> machine,
            UnaryOperator<MachineRecipe> adjuster) {
    }

    /**
     * Shows {@code type} in recipe viewers with {@code machine} as its icon and catalyst. The supplier is read late,
     * once items are registered, so a registry entry's {@code get} works.
     *
     * @throws IllegalStateException
     *             if {@code type} is already registered
     */
    public static void register(MachineRecipeType type, Supplier<? extends ItemLike> machine) {
        register(type, machine, UnaryOperator.identity());
    }

    /**
     * {@link #register(MachineRecipeType, Supplier)} for a machine whose process uses a
     * {@code MachineProcess.Builder#recipeAdjuster}: pass the same adjuster and the viewer page shows the adjusted
     * numbers (the client's config values; before the server's config reaches the client, its defaults). The page reads
     * them each time it is drawn, so a config change shows without a reload.
     *
     * @throws IllegalStateException
     *             if {@code type} is already registered
     */
    public static synchronized void register(MachineRecipeType type, Supplier<? extends ItemLike> machine,
            UnaryOperator<MachineRecipe> adjuster) {
        if (isRegistered(type)) {
            throw new IllegalStateException("Machine recipe type " + type.id() + " is already registered for viewers");
        }
        ENTRIES.add(new Entry(type, machine, adjuster));
    }

    /** Whether {@code type} was registered with {@link #register}. */
    public static boolean isRegistered(MachineRecipeType type) {
        for (Entry entry : ENTRIES) {
            if (entry.type() == type) {
                return true;
            }
        }
        return false;
    }

    /** The machine registered for {@code type}, or empty. */
    public static Optional<Supplier<? extends ItemLike>> machine(MachineRecipeType type) {
        for (Entry entry : ENTRIES) {
            if (entry.type() == type) {
                return Optional.of(entry.machine());
            }
        }
        return Optional.empty();
    }

    /** Every registration so far, in registration order; a snapshot. */
    public static List<Entry> entries() {
        return List.copyOf(ENTRIES);
    }
}
