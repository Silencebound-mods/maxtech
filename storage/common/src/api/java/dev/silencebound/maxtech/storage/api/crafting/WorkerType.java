package dev.silencebound.maxtech.storage.api.crafting;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * Which workers can run a {@link Recipe}. A recipe names a type of worker, not a place: any {@link Worker} on the
 * network that {@linkplain Worker#runs runs} the type can take its steps, so adding a second furnace or Crafter adds
 * capacity without touching the recipe.
 *
 * <p>
 * Immutable; safe on any thread.
 * <p>
 * Experimental (Storage 0.12.0): may change in any Storage minor version, also after 1.0.
 */
@ApiStatus.Experimental
public sealed interface WorkerType {
    /** The Crafter: crafting-table, smithing and stonecutting recipes, crafted inside the block. */
    static WorkerType crafter() {
        return Crafter.INSTANCE;
    }

    /**
     * A Crafter block, for crafting-table, smithing and stonecutting recipes. Has no target: every Crafter runs every
     * such recipe.
     */
    record Crafter() implements WorkerType {
        private static final Crafter INSTANCE = new Crafter();
    }

    /**
     * A machine reached through an interface: the worker puts the recipe's inputs into the machine and pulls the
     * outputs back.
     *
     * @param target
     *            which machines qualify
     */
    record Machine(Target target) implements WorkerType {
    }

    /**
     * A machine that makes its output without inputs once switched on (a cobblestone generator, an infinite water
     * source), reached through an interface. Its recipes have no inputs.
     *
     * @param target
     *            which machines qualify
     */
    record Generator(Target target) implements WorkerType {
    }

    /**
     * Which machines a {@link Machine} or {@link Generator} worker type means.
     *
     * <p>
     * Immutable; safe on any thread.
     */
    sealed interface Target {
        /** Longest group label, in characters. */
        int MAX_LABEL = 64;

        /**
         * Any machine known to run recipes of a recipe type (a furnace or a modded furnace for smelting).
         *
         * @param id
         *            the recipe type's registry id
         */
        record RecipeType(ResourceLocation id) implements Target {
        }

        /**
         * Any machine of one block (the block the recipe was detected or recorded on).
         *
         * @param id
         *            the block's registry id
         */
        record Block(ResourceLocation id) implements Target {
        }

        /**
         * The interfaces the player gave one group label; they share the recipe's jobs whatever machine they face.
         *
         * @param label
         *            the label, not blank, at most {@link #MAX_LABEL} characters
         */
        record Group(String label) implements Target {
            /** Throws {@link IllegalArgumentException} for a blank or too long label. */
            public Group {
                if (label.isBlank() || label.length() > MAX_LABEL) {
                    throw new IllegalArgumentException("a group label has 1 to " + MAX_LABEL + " characters");
                }
            }
        }
    }
}
