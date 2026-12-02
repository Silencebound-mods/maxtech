package dev.silencebound.maxtech.storage.crafting.detect;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * One game recipe as auto-detection read it: what goes in and comes out of one craft, ready to become a book
 * {@link Recipe} when a player enables it. A recipe that cannot run whatever the network has (chemical inputs without
 * Storage's chemical type, an energy input) keeps the inputs it could read and its {@link #blocked() reason}, and is
 * never turned into a book recipe.
 *
 * <p>
 * Immutable; any thread.
 *
 * @param id
 *            the game recipe's id; brewing mixes, which have none, get {@code maxtech_storage:brewing/...}
 * @param recipeType
 *            the recipe type it was read from ({@code minecraft:brewing} for brewing)
 * @param mode
 *            {@link Recipe.Mode#PROCESSING} for a machine, stonecutting or smithing for the Crafter
 * @param inputs
 *            inputs per craft, in slot order
 * @param picked
 *            per input, the key placed in its slot (an exact input's key, a tag's first item or fluid)
 * @param outputs
 *            outputs per craft, the main one first; never empty
 * @param blocked
 *            why it can never run, or null
 */
public record DetectedRecipe(ResourceLocation id, ResourceLocation recipeType, Recipe.Mode mode,
        List<PatternInput> inputs, List<StoredKey<?>> picked, List<PatternOutput> outputs,
        @Nullable DetectReason blocked) {
    /**
     * Copies the lists. Throws {@link IllegalArgumentException} without outputs or for a picked key per input missing.
     */
    public DetectedRecipe {
        inputs = List.copyOf(inputs);
        picked = List.copyOf(picked);
        outputs = List.copyOf(outputs);
        if (outputs.isEmpty() || picked.size() != inputs.size()) {
            throw new IllegalArgumentException("a detected recipe needs outputs and a picked key per input");
        }
    }

    /** Whether the Crafter runs it (stonecutting and smithing) instead of the machine it was detected on. */
    public boolean crafter() {
        return mode != Recipe.Mode.PROCESSING;
    }

    /** The worker type that runs it when detected on block {@code block}. */
    public WorkerType worker(ResourceLocation block) {
        return crafter() ? WorkerType.crafter() : new WorkerType.Machine(new WorkerType.Target.Block(block));
    }

    /**
     * The book recipe it becomes, enabled, for {@code worker}: id {@link #bookId}, source detected, substitutes on (a
     * tag input takes what the game recipe takes). Empty while {@link #blocked()}.
     */
    public Optional<Recipe> toRecipe(WorkerType worker) {
        if (blocked != null) {
            return Optional.empty();
        }
        return Optional.of(
                new Recipe(bookId(id, worker), mode, inputs, picked, outputs, Optional.of(recipeType), Optional.of(id),
                        worker, 0, true, Recipe.Source.DETECTED, new Recipe.Substitutes(true, true), Map.of()));
    }

    /**
     * The book id of game recipe {@code recipe} run by {@code worker}: the same on every server and every enable, so
     * enabling twice is a duplicate and the book entry is a reference to the pair.
     */
    public static UUID bookId(ResourceLocation recipe, WorkerType worker) {
        String target = switch (worker) {
            case WorkerType.Crafter crafter -> "crafter";
            case WorkerType.Machine machine -> "machine:" + target(machine.target());
            case WorkerType.Generator generator -> "generator:" + target(generator.target());
        };
        return UUID.nameUUIDFromBytes(
                ("maxtech_storage:detected|" + recipe + "|" + target).getBytes(StandardCharsets.UTF_8));
    }

    private static String target(WorkerType.Target target) {
        return switch (target) {
            case WorkerType.Target.Block block -> "block:" + block.id();
            case WorkerType.Target.RecipeType type -> "type:" + type.id();
            case WorkerType.Target.Group group -> "group:" + group.label();
        };
    }
}
