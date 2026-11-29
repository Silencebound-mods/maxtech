package dev.silencebound.maxtech.lib.neoforge.compat.jei;

import dev.silencebound.maxtech.lib.api.recipe.ItemInput;
import dev.silencebound.maxtech.lib.api.recipe.ItemOutput;
import dev.silencebound.maxtech.lib.api.recipe.KindInput;
import dev.silencebound.maxtech.lib.api.recipe.KindOutput;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeShape;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.lib.info.InfoFormat;
import dev.silencebound.maxtech.lib.viewer.MachineRecipeView;
import dev.silencebound.maxtech.lib.viewer.RecipePageLayout;
import dev.silencebound.maxtech.lib.viewer.RecipeViewText;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IPlatformFluidHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeHolderType;
import mezz.jei.api.recipe.types.IRecipeType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/**
 * One machine's recipes on a JEI page: item and fluid inputs (a catalyst marked as not consumed), the progress arrow,
 * item and fluid outputs with their chance, MU per tick, duration, total MU, the mode and an optional note line. Built
 * on {@link RecipePageLayout}; the page's size comes from the machine's {@link MachineRecipeShape}, so every recipe of
 * the category looks alike. Lib's category of {@code MachineRecipe}s and Storage's of its own recipe class are both
 * this one, each reading its recipes through a {@link MachineRecipeView}. Tank resources of kinds other than fluids are
 * not drawn. JEI client thread.
 *
 * @param <R>
 *            the recipe class
 */
public final class MachineJeiCategory<R extends Recipe<?>> implements IRecipeCategory<RecipeHolder<R>> {
    /** Vanilla's container label colour. */
    private static final int TEXT_COLOUR = 0xFF404040;

    private final IRecipeHolderType<R> type;
    private final Component title;
    private final IDrawable icon;
    private final MachineRecipeShape shape;
    private final IPlatformFluidHelper<?> fluids;
    private final Function<R, MachineRecipeView> view;
    private final Function<String, Component> modeName;
    private final RecipePageLayout layout;
    /** The text line of the note, or -1 when no recipe of the category has one. */
    private final int noteLine;

    /**
     * @param type
     *            the JEI type of the recipes
     * @param title
     *            the page's title
     * @param icon
     *            the category's icon, usually the machine
     * @param fluids
     *            JEI's fluid helper, to draw tank resources
     * @param shape
     *            the machine's slots, tanks and modes, which size the page
     * @param notes
     *            whether any recipe of the category has a {@link MachineRecipeView#note()}, so the page makes room
     * @param view
     *            reads a recipe for the page
     * @param modeName
     *            the display name of a mode id
     */
    public MachineJeiCategory(IRecipeHolderType<R> type, Component title, IDrawable icon,
            IPlatformFluidHelper<?> fluids, MachineRecipeShape shape, boolean notes,
            Function<R, MachineRecipeView> view, Function<String, Component> modeName) {
        this.type = type;
        this.title = title;
        this.icon = icon;
        this.fluids = fluids;
        this.shape = shape;
        this.view = view;
        this.modeName = modeName;
        int lines = 3 + (shape.modes().isEmpty() ? 0 : 1);
        this.noteLine = notes ? lines : -1;
        this.layout = RecipePageLayout.of(shape.itemInputs() + shape.catalysts() + shape.tankInputs(),
                shape.itemOutputs() + shape.tankOutputs(), lines + (notes ? 1 : 0));
    }

    /** The JEI type to register this category's recipes under. */
    public IRecipeHolderType<R> holderType() {
        return type;
    }

    @Override
    public IRecipeType<RecipeHolder<R>> getRecipeType() {
        return type;
    }

    @Override
    public Component getTitle() {
        return title;
    }

    @Override
    public int getWidth() {
        return layout.width();
    }

    @Override
    public int getHeight() {
        return layout.height();
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, RecipeHolder<R> holder, IFocusGroup focuses) {
        MachineRecipeView recipe = view.apply(holder.value());
        int slot = 0;
        for (ItemInput input : recipe.inputs()) {
            List<ItemStack> stacks = new ArrayList<>();
            input.ingredient().items().forEach(item -> stacks.add(new ItemStack(item, input.count())));
            IRecipeSlotBuilder inputSlot = builder.addInputSlot(layout.inputX(slot), layout.inputY(slot))
                    .setStandardSlotBackground().addItemStacks(stacks);
            RecipeViewText.notConsumedLine(input).ifPresent(line -> inputSlot.addRichTooltipCallback(
                    (slotView, tooltip) -> tooltip.add(line.copy().withStyle(ChatFormatting.GRAY))));
            slot++;
        }
        for (KindInput input : recipe.tankInputs()) {
            List<Fluid> fluids = fluidsOf(input);
            if (input.kind() != ResourceKinds.FLUID || fluids.isEmpty()) {
                continue;
            }
            IRecipeSlotBuilder tankSlot = builder.addInputSlot(layout.inputX(slot), layout.inputY(slot))
                    .setStandardSlotBackground().setFluidRenderer(input.amount(), false, 16, 16);
            for (Fluid fluid : fluids) {
                addFluid(tankSlot, fluid, input.amount());
            }
            slot++;
        }
        slot = 0;
        for (ItemOutput output : recipe.outputs()) {
            IRecipeSlotBuilder outputSlot = builder.addOutputSlot(layout.outputX(slot), layout.outputY(slot))
                    .setStandardSlotBackground().add(output.item());
            RecipeViewText.chanceLine(output.chance()).ifPresent(line -> outputSlot.addRichTooltipCallback(
                    (slotView, tooltip) -> tooltip.add(line.copy().withStyle(ChatFormatting.GRAY))));
            slot++;
        }
        for (KindOutput output : recipe.tankOutputs()) {
            if (output.resource().key() instanceof FluidKey fluid) {
                IRecipeSlotBuilder tankSlot = builder.addOutputSlot(layout.outputX(slot), layout.outputY(slot))
                        .setStandardSlotBackground().setFluidRenderer(output.amount(), false, 16, 16);
                addFluid(tankSlot, fluid.fluid(), output.amount());
                slot++;
            }
        }
    }

    private <T> void addFluid(IRecipeSlotBuilder slot, Fluid fluid, long amount) {
        @SuppressWarnings("unchecked") // the helper's one type parameter is the platform's fluid stack
        IPlatformFluidHelper<T> platform = (IPlatformFluidHelper<T>) fluids;
        slot.add(platform.getFluidIngredientType(), platform.create(fluid.builtInRegistryHolder(), amount));
    }

    /** The source fluids a tank input accepts: its one resource, or every fluid in its tag. */
    private static List<Fluid> fluidsOf(KindInput input) {
        List<Fluid> fluids = new ArrayList<>();
        if (input.kind() != ResourceKinds.FLUID) {
            return fluids;
        }
        if (input.resource().isPresent()) {
            if (input.resource().get().key() instanceof FluidKey key) {
                fluids.add(key.fluid());
            }
            return fluids;
        }
        for (Fluid fluid : BuiltInRegistries.FLUID) {
            if (!fluid.equals(Fluids.EMPTY) && fluid.defaultFluidState().isSource()
                    && input.test(new KindKey<>(ResourceKinds.FLUID, FluidKey.of(fluid)))) {
                fluids.add(fluid);
            }
        }
        return fluids;
    }

    @Override
    public void createRecipeExtras(IRecipeExtrasBuilder builder, RecipeHolder<R> holder, IFocusGroup focuses) {
        MachineRecipeView recipe = view.apply(holder.value());
        builder.addAnimatedRecipeArrowWidget(recipe.duration()).setPosition(layout.arrowX(), layout.arrowY());
        line(builder, 0,
                Component.translatable(RecipeViewText.ENERGY_PER_TICK_KEY, InfoFormat.number(recipe.energyPerTick())));
        line(builder, 1, Component.translatable(RecipeViewText.DURATION_KEY, InfoFormat.seconds(recipe.duration()),
                InfoFormat.number(recipe.duration())));
        line(builder, 2, Component.translatable(RecipeViewText.TOTAL_ENERGY_KEY,
                InfoFormat.number((long) recipe.energyPerTick() * recipe.duration())));
        if (recipe.mode().isPresent() && !shape.modes().isEmpty()) {
            line(builder, 3, Component.translatable(RecipeViewText.MODE_KEY, modeName.apply(recipe.mode().get())));
        }
        if (noteLine >= 0 && recipe.note().isPresent()) {
            // Full width: the line sits below the slots.
            builder.addText(recipe.note().get(), layout.width(), RecipePageLayout.LINE_HEIGHT)
                    .setPosition(0, layout.lineY(noteLine)).setColor(TEXT_COLOUR);
        }
    }

    private void line(IRecipeExtrasBuilder builder, int line, Component text) {
        builder.addText(text, layout.textWidth(), RecipePageLayout.LINE_HEIGHT).setPosition(0, layout.lineY(line))
                .setColor(TEXT_COLOUR);
    }
}
