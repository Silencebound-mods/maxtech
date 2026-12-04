package dev.silencebound.maxtech.storage.terminal.encoding;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.book.BookList;
import dev.silencebound.maxtech.storage.crafting.book.RecipeDraft;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipeCodecs;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The recipe an encoding terminal is writing, by cell: nine input cells (3 x 3, row by row), three output cells, the
 * mode, the substitute switches and the "More" popup's settings (worker, priority, enabled), and the game recipe and
 * recipe type it was taken from, if any. Cells hold keys with amounts (mB for fluids), never items. Saved with the
 * block or part, kept on its dropped item and sent to the client as one value. Immutable; every edit returns a new one.
 * {@link #draft} turns it into the Recipe Book's {@link RecipeDraft}, so Save writes what the editor would.
 *
 * @param mode
 *            how it is laid out
 * @param inputs
 *            exactly {@link #INPUTS} cells
 * @param outputs
 *            exactly {@link #OUTPUTS} cells; a table mode's found output is the first
 * @param substitutes
 *            the recipe-wide substitute switches
 * @param worker
 *            the worker type picked; empty for the default (any Crafter, or the network's first machine)
 * @param priority
 *            from {@link BookList#MIN_PRIORITY} to {@link BookList#MAX_PRIORITY}
 * @param enabled
 *            whether the planner uses the saved recipe
 * @param recipeType
 *            the recipe type it was taken from, if known
 * @param recipe
 *            the game recipe it was taken from, if known
 */
public record EncodingRecipe(Recipe.Mode mode, List<Optional<RecipeDraft.Slot>> inputs,
        List<Optional<PatternOutput>> outputs, Recipe.Substitutes substitutes, Optional<WorkerType> worker,
        int priority, boolean enabled, Optional<ResourceLocation> recipeType, Optional<ResourceLocation> recipe) {
    /** The input cells, 3 by 3, row by row. */
    public static final int INPUTS = 9;
    /** The output cells. */
    public static final int OUTPUTS = 3;
    /** Nothing placed, crafting, substitutes off, priority 0, enabled. */
    public static final EncodingRecipe EMPTY = new EncodingRecipe(Recipe.Mode.CRAFTING, List.of(), List.of(),
            Recipe.Substitutes.NONE, Optional.empty(), 0, true, Optional.empty(), Optional.empty());

    private static final Codec<Recipe.Mode> MODE = Codec.STRING.comapFlatMap(name -> {
        for (Recipe.Mode each : Recipe.Mode.values()) {
            if (each.name().equals(name)) {
                return DataResult.success(each);
            }
        }
        return DataResult.error(() -> "unknown mode " + name);
    }, Recipe.Mode::name);
    private static final Codec<Long> AMOUNT = Codec.LONG
            .validate(amount -> amount >= 1 && amount <= PatternCodecs.MAX_AMOUNT
                    ? DataResult.success(amount)
                    : DataResult.error(() -> "amount"));

    /** One filled input cell as saved. */
    private record InputCell(int cell, StoredKey<?> key, long amount, Optional<PatternIngredient> tag) {
        static final Codec<InputCell> CODEC = RecordCodecBuilder.create(instance -> instance
                .group(Codec.intRange(0, INPUTS - 1).fieldOf("cell").forGetter(InputCell::cell),
                        PatternCodecs.KEY.fieldOf("key").forGetter(InputCell::key),
                        AMOUNT.fieldOf("amount").forGetter(InputCell::amount),
                        PatternCodecs.INGREDIENT.optionalFieldOf("tag").forGetter(InputCell::tag))
                .apply(instance, InputCell::new));
    }

    /** One filled output cell as saved. */
    private record OutputCell(int cell, PatternOutput output) {
        static final Codec<OutputCell> CODEC = RecordCodecBuilder.create(instance -> instance
                .group(Codec.intRange(0, OUTPUTS - 1).fieldOf("cell").forGetter(OutputCell::cell),
                        PatternCodecs.OUTPUT.fieldOf("output").forGetter(OutputCell::output))
                .apply(instance, OutputCell::new));
    }

    public static final Codec<EncodingRecipe> CODEC = RecordCodecBuilder.create(instance -> instance
            .group(MODE.fieldOf("mode").forGetter(EncodingRecipe::mode),
                    InputCell.CODEC.listOf(0, INPUTS).optionalFieldOf("inputs", List.of())
                            .forGetter(EncodingRecipe::savedInputs),
                    OutputCell.CODEC.listOf(0, OUTPUTS).optionalFieldOf("outputs", List.of())
                            .forGetter(EncodingRecipe::savedOutputs),
                    RecipeCodecs.SUBSTITUTES.optionalFieldOf("substitutes", Recipe.Substitutes.NONE)
                            .forGetter(EncodingRecipe::substitutes),
                    RecipeCodecs.WORKER_TYPE.optionalFieldOf("worker").forGetter(EncodingRecipe::worker),
                    Codec.INT.optionalFieldOf("priority", 0).forGetter(EncodingRecipe::priority),
                    Codec.BOOL.optionalFieldOf("enabled", true).forGetter(EncodingRecipe::enabled),
                    ResourceLocation.CODEC.optionalFieldOf("recipe_type").forGetter(EncodingRecipe::recipeType),
                    ResourceLocation.CODEC.optionalFieldOf("recipe").forGetter(EncodingRecipe::recipe))
            .apply(instance, EncodingRecipe::fromSaved));

    public static final StreamCodec<RegistryFriendlyByteBuf, EncodingRecipe> STREAM_CODEC = ByteBufCodecs
            .fromCodecWithRegistries(CODEC);

    public EncodingRecipe {
        inputs = sized(inputs, INPUTS);
        outputs = sized(outputs, OUTPUTS);
        priority = Math.clamp(priority, BookList.MIN_PRIORITY, BookList.MAX_PRIORITY);
    }

    private static EncodingRecipe fromSaved(Recipe.Mode mode, List<InputCell> inputs, List<OutputCell> outputs,
            Recipe.Substitutes substitutes, Optional<WorkerType> worker, int priority, boolean enabled,
            Optional<ResourceLocation> recipeType, Optional<ResourceLocation> recipe) {
        List<Optional<RecipeDraft.Slot>> in = new ArrayList<>(sized(List.<Optional<RecipeDraft.Slot>>of(), INPUTS));
        for (InputCell cell : inputs) {
            in.set(cell.cell(),
                    Optional.of(new RecipeDraft.Slot(cell.key(), cell.amount(), cell.tag(), Optional.empty(), false)));
        }
        List<Optional<PatternOutput>> out = new ArrayList<>(sized(List.<Optional<PatternOutput>>of(), OUTPUTS));
        for (OutputCell cell : outputs) {
            out.set(cell.cell(), Optional.of(cell.output()));
        }
        return new EncodingRecipe(mode, in, out, substitutes, worker, priority, enabled, recipeType, recipe);
    }

    private List<InputCell> savedInputs() {
        List<InputCell> out = new ArrayList<>();
        for (int cell = 0; cell < INPUTS; cell++) {
            Optional<RecipeDraft.Slot> slot = inputs.get(cell);
            if (slot.isPresent()) {
                out.add(new InputCell(cell, slot.get().key(), slot.get().amount(), slot.get().tag()));
            }
        }
        return out;
    }

    private List<OutputCell> savedOutputs() {
        List<OutputCell> out = new ArrayList<>();
        for (int cell = 0; cell < OUTPUTS; cell++) {
            int at = cell;
            outputs.get(cell).ifPresent(output -> out.add(new OutputCell(at, output)));
        }
        return out;
    }

    /** Whether it is {@link #EMPTY}: nothing placed and every setting at its default. */
    public boolean isEmpty() {
        return equals(EMPTY);
    }

    /** Input cell {@code cell}; empty outside 0 to 8. */
    public Optional<RecipeDraft.Slot> input(int cell) {
        return cell >= 0 && cell < INPUTS ? inputs.get(cell) : Optional.empty();
    }

    /** Output cell {@code cell}; empty outside 0 to 2. */
    public Optional<PatternOutput> output(int cell) {
        return cell >= 0 && cell < OUTPUTS ? outputs.get(cell) : Optional.empty();
    }

    /**
     * The cell recipe place {@code place} of {@code mode} sits in, or -1 when the mode has no such place: smithing's
     * template, base and addition fill the middle row and stonecutting's input the centre, as in the editor.
     */
    public static int cellOf(Recipe.Mode mode, int place) {
        return switch (mode) {
            case CRAFTING, PROCESSING -> place >= 0 && place < INPUTS ? place : -1;
            case SMITHING -> place >= 0 && place < 3 ? 3 + place : -1;
            case STONECUTTING -> place == 0 ? 4 : -1;
        };
    }

    /** Whether input cell {@code cell} is used in {@code mode}. */
    public static boolean usesInput(Recipe.Mode mode, int cell) {
        return switch (mode) {
            case CRAFTING, PROCESSING -> cell >= 0 && cell < INPUTS;
            case SMITHING -> cell >= 3 && cell < 6;
            case STONECUTTING -> cell == 4;
        };
    }

    /** Whether output cell {@code cell} is used in {@code mode}: three in processing, the found one else. */
    public static boolean usesOutput(Recipe.Mode mode, int cell) {
        return mode == Recipe.Mode.PROCESSING ? cell >= 0 && cell < OUTPUTS : cell == 0;
    }

    /**
     * In {@code next} mode: the inputs stay (a table mode takes one of each), the recipe it was taken from goes and so
     * does a worker that does not fit; going to a table mode drops the outputs (its one is found again), going to
     * processing keeps the found output as the first, as the editor's draft does.
     */
    public EncodingRecipe withMode(Recipe.Mode next) {
        if (next == mode) {
            return this;
        }
        boolean table = next != Recipe.Mode.PROCESSING;
        List<Optional<RecipeDraft.Slot>> in = new ArrayList<>(inputs);
        if (table) {
            for (int cell = 0; cell < INPUTS; cell++) {
                in.set(cell, in.get(cell).map(slot -> slot.withAmount(1)));
            }
        }
        Optional<WorkerType> kept = worker.filter(type -> (type instanceof WorkerType.Crafter) == table);
        return new EncodingRecipe(next, in, table ? List.of() : outputs, substitutes, kept, priority, enabled,
                Optional.empty(), Optional.empty());
    }

    /** Input cell {@code cell} set, or emptied for null; a table mode's input takes one. */
    public EncodingRecipe withInput(int cell, RecipeDraft.@Nullable Slot slot) {
        if (cell < 0 || cell >= INPUTS) {
            return this;
        }
        List<Optional<RecipeDraft.Slot>> in = new ArrayList<>(inputs);
        RecipeDraft.Slot placed = slot != null && mode != Recipe.Mode.PROCESSING ? slot.withAmount(1) : slot;
        in.set(cell, Optional.ofNullable(placed));
        return new EncodingRecipe(mode, in, outputs, substitutes, worker, priority, enabled, recipeType, recipe);
    }

    /** Output cell {@code cell} set, or emptied for null. */
    public EncodingRecipe withOutput(int cell, @Nullable PatternOutput output) {
        if (cell < 0 || cell >= OUTPUTS) {
            return this;
        }
        List<Optional<PatternOutput>> out = new ArrayList<>(outputs);
        out.set(cell, Optional.ofNullable(output));
        return new EncodingRecipe(mode, inputs, out, substitutes, worker, priority, enabled, recipeType, recipe);
    }

    public EncodingRecipe withSubstitutes(Recipe.Substitutes value) {
        return new EncodingRecipe(mode, inputs, outputs, value, worker, priority, enabled, recipeType, recipe);
    }

    /** The "More" popup's settings. */
    public EncodingRecipe withSettings(Optional<WorkerType> value, int newPriority, boolean newEnabled) {
        return new EncodingRecipe(mode, inputs, outputs, substitutes, value, newPriority, newEnabled, recipeType,
                recipe);
    }

    /** Every cell emptied and the recipe it came from forgotten; the mode, switches and settings stay. */
    public EncodingRecipe cleared() {
        return new EncodingRecipe(mode, List.of(), List.of(), substitutes, worker, priority, enabled, Optional.empty(),
                Optional.empty());
    }

    /**
     * The Recipe Book draft of this recipe: a new manual recipe with each used input cell at its recipe place, the used
     * outputs, the switches and settings; {@code fallback} is the worker when none was picked.
     */
    public RecipeDraft draft(Optional<WorkerType> fallback) {
        RecipeDraft draft = RecipeDraft.empty().withMode(mode);
        int places = mode == Recipe.Mode.PROCESSING ? INPUTS : RecipeDraft.inputSlots(mode);
        for (int place = 0; place < places; place++) {
            int cell = cellOf(mode, place);
            Optional<RecipeDraft.Slot> slot = cell < 0 ? Optional.empty() : inputs.get(cell);
            if (slot.isPresent()) {
                draft = draft.withInput(place, slot.get());
            }
        }
        for (int cell = 0; cell < OUTPUTS; cell++) {
            Optional<PatternOutput> output = outputs.get(cell);
            if (output.isPresent() && usesOutput(mode, cell)) {
                draft = draft.withOutput(cell, output.get());
            }
        }
        return new RecipeDraft(Optional.empty(), Recipe.Source.MANUAL, false, mode, draft.inputs(), draft.outputs(),
                recipeType, recipe, worker.isPresent() ? worker : fallback, priority, enabled, substitutes,
                draft.overrides());
    }

    /** What {@link #of} made of a draft, and whether inputs or outputs did not fit the cells. */
    public record Fitted(EncodingRecipe recipe, boolean inputsCut, boolean outputsCut) {
    }

    /**
     * {@code draft} (a recipe viewer's, made by {@code DraftFill}) in cells, keeping {@code base}'s switches, priority
     * and enabled state: inputs past the ninth and outputs past the third do not fit and are cut.
     */
    public static Fitted of(RecipeDraft draft, EncodingRecipe base) {
        List<Optional<RecipeDraft.Slot>> in = new ArrayList<>(sized(List.<Optional<RecipeDraft.Slot>>of(), INPUTS));
        boolean inputsCut = false;
        for (int place = 0; place < draft.inputs().size(); place++) {
            Optional<RecipeDraft.Slot> slot = draft.input(place);
            if (slot.isEmpty()) {
                continue;
            }
            int cell = cellOf(draft.mode(), place);
            if (cell < 0) {
                inputsCut = true;
            } else {
                RecipeDraft.Slot plain = new RecipeDraft.Slot(slot.get().key(), slot.get().amount(), slot.get().tag(),
                        Optional.empty(), false);
                in.set(cell, Optional.of(plain));
            }
        }
        List<Optional<PatternOutput>> out = new ArrayList<>(sized(List.<Optional<PatternOutput>>of(), OUTPUTS));
        boolean outputsCut = false;
        for (int slot = 0; slot < draft.outputs().size(); slot++) {
            Optional<PatternOutput> output = draft.output(slot);
            if (output.isEmpty()) {
                continue;
            }
            if (slot < OUTPUTS) {
                out.set(slot, output);
            } else {
                outputsCut = true;
            }
        }
        EncodingRecipe recipe = new EncodingRecipe(draft.mode(), in, out, base.substitutes(), draft.worker(),
                base.priority(), base.enabled(), draft.recipeType(), draft.recipe());
        return new Fitted(recipe, inputsCut, outputsCut);
    }

    /**
     * A table mode's output found again from its inputs in {@code level} ({@link RecipeDraft#refreshed}), the recipe it
     * was taken from first; stonecutting keeps its output while the input still makes it. Processing as it is.
     */
    public EncodingRecipe refreshed(Level level) {
        return mode == Recipe.Mode.PROCESSING ? this : found(draft(Optional.empty()).refreshed(level));
    }

    /** Stonecutting: the next ({@code step} 1) or previous (-1) recipe of the input; other modes unchanged. */
    public EncodingRecipe cycled(Level level, int step) {
        return mode == Recipe.Mode.STONECUTTING ? found(draft(Optional.empty()).cycled(level, step)) : this;
    }

    private EncodingRecipe found(RecipeDraft draft) {
        Optional<PatternOutput> output = draft.output(0).filter(found -> found.key().key() instanceof ItemKey);
        return new EncodingRecipe(mode, inputs, output.isPresent() ? List.of(output) : List.of(), substitutes, worker,
                priority, enabled, draft.recipeType(), draft.recipe());
    }

    private static <T> List<Optional<T>> sized(List<Optional<T>> list, int size) {
        List<Optional<T>> out = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            out.add(i < list.size() ? list.get(i) : Optional.empty());
        }
        return List.copyOf(out);
    }
}
