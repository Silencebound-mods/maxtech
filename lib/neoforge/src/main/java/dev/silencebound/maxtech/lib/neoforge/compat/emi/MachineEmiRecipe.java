package dev.silencebound.maxtech.lib.neoforge.compat.emi;

import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.SlotWidget;
import dev.emi.emi.api.widget.WidgetHolder;
import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.api.recipe.ItemInput;
import dev.silencebound.maxtech.lib.api.recipe.ItemOutput;
import dev.silencebound.maxtech.lib.api.recipe.ResourceInput;
import dev.silencebound.maxtech.lib.api.recipe.ResourceOutput;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.viewer.MachineRecipeView;
import dev.silencebound.maxtech.lib.viewer.RecipePageLayout;
import dev.silencebound.maxtech.lib.viewer.RecipeViewText;
import dev.silencebound.maxtech.lib.viewer.ViewerFluids;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import org.jspecify.annotations.Nullable;

/**
 * One machine recipe on an EMI page, read from a {@link MachineRecipeView}: item and fluid inputs (a catalyst marked as
 * not consumed), the progress arrow, item and fluid outputs with their chance, MU per tick, duration, total MU, the
 * mode and an optional note line, laid out as {@code MachineJeiCategory} does. Tank resources of kinds other than
 * fluids are not drawn. EMI client thread.
 */
final class MachineEmiRecipe implements EmiRecipe {
    /** Vanilla's container label colour. */
    private static final int TEXT_COLOUR = 0xFF404040;
    /** EMI's filling arrow takes milliseconds. */
    private static final int MS_PER_TICK = 50;

    private final MachineEmiCategory category;
    private final ResourceLocation id;
    private final MachineRecipeView view;
    private final List<EmiIngredient> inputs = new ArrayList<>();
    private final List<EmiIngredient> catalysts = new ArrayList<>();
    private final List<EmiStack> outputs = new ArrayList<>();
    /** The slots in page order: inputs (items, then fluids), then outputs. */
    private final List<Slot> slots = new ArrayList<>();

    private record Slot(EmiIngredient stack, boolean output, boolean tank, boolean catalyst, int index,
            @Nullable Component tooltip) {
    }

    MachineEmiRecipe(MachineEmiCategory category, ResourceLocation id, MachineRecipeView view) {
        this.category = category;
        this.id = id;
        this.view = view;
        int in = 0;
        for (ItemInput input : view.inputs()) {
            List<EmiStack> stacks = new ArrayList<>();
            for (ItemStack item : input.ingredient().getItems()) {
                stacks.add(EmiStack.of(item.copyWithCount(input.count())));
            }
            EmiIngredient ingredient = EmiIngredient.of(stacks, input.count());
            (input.consumed() ? inputs : catalysts).add(ingredient);
            slots.add(new Slot(ingredient, false, false, !input.consumed(), in++,
                    RecipeViewText.notConsumedLine(input).orElse(null)));
        }
        for (ResourceInput input : view.tankInputs()) {
            List<EmiStack> stacks = new ArrayList<>();
            for (Fluid fluid : ViewerFluids.candidates(input)) {
                stacks.add(EmiStack.of(fluid, input.amount()));
            }
            if (input.kind() != ResourceTypes.FLUID || stacks.isEmpty()) {
                continue;
            }
            EmiIngredient ingredient = EmiIngredient.of(stacks, input.amount());
            inputs.add(ingredient);
            slots.add(new Slot(ingredient, false, true, false, in++, null));
        }
        int out = 0;
        for (ItemOutput output : view.outputs()) {
            EmiStack stack = EmiStack.of(output.item().create()).setChance(output.chance() / (float) ItemOutput.ALWAYS);
            outputs.add(stack);
            slots.add(new Slot(stack, true, false, false, out++,
                    RecipeViewText.chanceLine(output.chance()).orElse(null)));
        }
        for (ResourceOutput output : view.tankOutputs()) {
            if (output.resource().key() instanceof FluidKey fluid) {
                EmiStack stack = EmiStack.of(fluid.fluid(), output.amount());
                outputs.add(stack);
                slots.add(new Slot(stack, true, true, false, out++, null));
            }
        }
    }

    @Override
    public EmiRecipeCategory getCategory() {
        return category;
    }

    @Override
    public ResourceLocation getId() {
        return id;
    }

    @Override
    public List<EmiIngredient> getInputs() {
        return inputs;
    }

    @Override
    public List<EmiIngredient> getCatalysts() {
        return catalysts;
    }

    @Override
    public List<EmiStack> getOutputs() {
        return outputs;
    }

    @Override
    public int getDisplayWidth() {
        return category.layout().width();
    }

    @Override
    public int getDisplayHeight() {
        return category.layout().height();
    }

    @Override
    public void addWidgets(WidgetHolder widgets) {
        RecipePageLayout layout = category.layout();
        for (Slot slot : slots) {
            int x = slot.output ? layout.outputX(slot.index) : layout.inputX(slot.index);
            int y = slot.output ? layout.outputY(slot.index) : layout.inputY(slot.index);
            SlotWidget widget = slot.tank
                    ? widgets.addTank(slot.stack, x, y, RecipePageLayout.SLOT_SIZE, RecipePageLayout.SLOT_SIZE,
                            (int) Math.min(slot.stack.getAmount(), Integer.MAX_VALUE))
                    : widgets.addSlot(slot.stack, x, y);
            widget.catalyst(slot.catalyst).recipeContext(this);
            if (slot.tooltip != null) {
                widget.appendTooltip(slot.tooltip.copy().withStyle(ChatFormatting.GRAY));
            }
        }
        widgets.addFillingArrow(layout.arrowX(), layout.arrowY(), view.duration() * MS_PER_TICK);
        line(widgets, 0,
                Component.translatable(RecipeViewText.ENERGY_PER_TICK_KEY, InfoFormat.number(view.energyPerTick())));
        line(widgets, 1, Component.translatable(RecipeViewText.DURATION_KEY, InfoFormat.seconds(view.duration()),
                InfoFormat.number(view.duration())));
        line(widgets, 2, Component.translatable(RecipeViewText.TOTAL_ENERGY_KEY,
                InfoFormat.number((long) view.energyPerTick() * view.duration())));
        if (view.mode().isPresent() && !category.shape().modes().isEmpty()) {
            line(widgets, 3,
                    Component.translatable(RecipeViewText.MODE_KEY, category.modeName().apply(view.mode().get())));
        }
        if (category.noteLine() >= 0 && view.note().isPresent()) {
            line(widgets, category.noteLine(), view.note().get());
        }
    }

    private void line(WidgetHolder widgets, int line, Component text) {
        widgets.addText(text, 0, category.layout().lineY(line), TEXT_COLOUR, false);
    }
}
