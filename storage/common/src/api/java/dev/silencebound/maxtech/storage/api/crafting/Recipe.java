package dev.silencebound.maxtech.storage.api.crafting;

import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import org.jetbrains.annotations.ApiStatus;

/**
 * One recipe in a network's Recipe Book: what goes in and comes out of one craft, which {@link WorkerType} runs it, and
 * how the planner treats it. Recipes replace encoded patterns; the book, not an item, holds them.
 *
 * <p>
 * The planner counts only the {@link #mainOutput() main output}; the others are byproducts that go to storage. Recipes
 * making the same output are routes: the planner tries the higher {@link #priority()} first and falls back to the next
 * when inputs are missing.
 *
 * <p>
 * Substitutes: {@link #substitutes()} opens every tagged input recipe-wide, per resource kind; an entry in
 * {@link #overrides()} wins over it for its input slot.
 *
 * <p>
 * Immutable; safe on any thread.
 * <p>
 * Experimental (Storage 0.12.0): may change in any Storage minor version, also after 1.0.
 *
 * @param id
 *            the recipe's id in the book, kept when it is copied to another network
 * @param mode
 *            how the recipe is laid out and edited
 * @param inputs
 *            inputs per craft, in slot order: none for a {@link WorkerType.Generator generator}; at least one
 *            otherwise, at most nine for {@link Mode#CRAFTING}, three for {@link Mode#SMITHING} and one for
 *            {@link Mode#STONECUTTING}
 * @param outputs
 *            outputs per craft, at least one; the first is the main output
 * @param recipeType
 *            the recipe type it was taken from, if known (time estimates, detection)
 * @param recipe
 *            the game recipe it was taken from, if known
 * @param worker
 *            which workers run it; {@link Mode#CRAFTING} needs the {@link WorkerType.Crafter Crafter}, the Crafter
 *            never runs {@link Mode#PROCESSING}, and a generator runs processing recipes only
 * @param priority
 *            its rank among recipes with the same main output; higher first
 * @param enabled
 *            whether the planner uses it; a disabled recipe stays in the book
 * @param source
 *            how it got into the book
 * @param substitutes
 *            the recipe-wide substitute switches
 * @param overrides
 *            per input slot (index into {@code inputs}), a pin or an open tag that wins over {@code substitutes}; empty
 *            for none
 */
@ApiStatus.Experimental
public record Recipe(UUID id, Mode mode, List<PatternInput> inputs, List<PatternOutput> outputs,
        Optional<ResourceLocation> recipeType, Optional<ResourceLocation> recipe, WorkerType worker, int priority,
        boolean enabled, Source source, Substitutes substitutes, Map<Integer, SlotOverride> overrides) {
    /** How a recipe is laid out and edited. */
    public enum Mode {
        /** A crafting-table recipe in a three by three grid, run by a Crafter. */
        CRAFTING,
        /** A machine recipe: inputs go into a machine, outputs come back out. */
        PROCESSING,
        /** A smithing recipe: template, base and addition. */
        SMITHING,
        /** A stonecutter recipe: one input. */
        STONECUTTING
    }

    /** How a recipe got into the book. */
    public enum Source {
        /** Entered by a player: slot editor or a recipe viewer transfer. */
        MANUAL,
        /** Found by auto-detection on a machine and enabled by a player. */
        DETECTED,
        /** Recorded from one craft run by hand through an interface. */
        RECORDED
    }

    /**
     * Recipe-wide substitutes: whether an input given as a tag may use any key of the tag (true) or only the key the
     * player picked (false).
     *
     * <p>
     * Immutable; safe on any thread.
     *
     * @param items
     *            item inputs take substitutes
     * @param fluids
     *            fluid inputs take substitutes
     */
    public record Substitutes(boolean items, boolean fluids) {
        /** No substitutes. */
        public static final Substitutes NONE = new Substitutes(false, false);
    }

    /**
     * What one input slot accepts, whatever the recipe-wide {@link Substitutes} say.
     *
     * <p>
     * Immutable; safe on any thread.
     */
    public sealed interface SlotOverride {
        /**
         * Only exactly {@code key}, components included.
         *
         * @param key
         *            the one key; never energy or an unknown resource
         */
        record PinExact(KindKey<?> key) implements SlotOverride {
            /** Throws {@link IllegalArgumentException} for energy or an unknown resource. */
            public PinExact {
                if (key.kind() == ResourceKinds.ENERGY || key.isUnknown()) {
                    throw new IllegalArgumentException("a recipe cannot pin a key of kind " + key.kindId());
                }
            }
        }

        /**
         * Any key in {@code tag}.
         *
         * @param tag
         *            an item or fluid tag
         */
        record OpenTag(TagKey<?> tag) implements SlotOverride {
            /** Throws {@link IllegalArgumentException} for a tag of another registry. */
            public OpenTag {
                if (!tag.isFor(Registries.ITEM) && !tag.isFor(Registries.FLUID)) {
                    throw new IllegalArgumentException("not an item or fluid tag: " + tag);
                }
            }
        }
    }

    /**
     * Copies the lists and the map. Throws {@link IllegalArgumentException} when the inputs do not fit the mode or the
     * worker type, without outputs, when the mode does not fit the worker type, or for an override of a slot that has
     * no input.
     */
    public Recipe {
        inputs = List.copyOf(inputs);
        outputs = List.copyOf(outputs);
        overrides = Map.copyOf(overrides);
        if (outputs.isEmpty()) {
            throw new IllegalArgumentException("a recipe needs at least one output");
        }
        boolean generator = worker instanceof WorkerType.Generator;
        boolean crafter = worker instanceof WorkerType.Crafter;
        if (generator) {
            if (!inputs.isEmpty() || mode != Mode.PROCESSING) {
                throw new IllegalArgumentException("a generator recipe is a processing recipe without inputs");
            }
        } else if (inputs.isEmpty()) {
            throw new IllegalArgumentException("a recipe needs at least one input");
        }
        if ((mode == Mode.CRAFTING && !crafter) || (mode == Mode.PROCESSING && crafter)) {
            throw new IllegalArgumentException("mode " + mode + " does not fit worker " + worker);
        }
        int most = switch (mode) {
            case CRAFTING -> 9;
            case SMITHING -> 3;
            case STONECUTTING -> 1;
            case PROCESSING -> Integer.MAX_VALUE;
        };
        if (inputs.size() > most || (mode == Mode.SMITHING && inputs.size() != 3)) {
            throw new IllegalArgumentException("mode " + mode + " cannot hold " + inputs.size() + " inputs");
        }
        for (Integer slot : overrides.keySet()) {
            if (slot < 0 || slot >= inputs.size()) {
                throw new IllegalArgumentException("override for slot " + slot + " without an input");
            }
        }
    }

    /** The output the planner counts on. */
    public PatternOutput mainOutput() {
        return outputs.getFirst();
    }

    /** The override of input slot {@code slot}, or empty when the slot follows {@link #substitutes()}. */
    public Optional<SlotOverride> override(int slot) {
        return Optional.ofNullable(overrides.get(slot));
    }
}
