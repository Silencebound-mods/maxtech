package dev.silencebound.maxtech.lib.neoforge.compat.emi;

import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.render.EmiRenderable;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeShape;
import dev.silencebound.maxtech.lib.viewer.MachineRecipeView;
import dev.silencebound.maxtech.lib.viewer.RecipePageLayout;
import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * One machine's category on EMI: its title and icon, and the page layout every recipe of the category shares, sized by
 * the machine's {@link MachineRecipeShape} like {@code MachineJeiCategory}. Lib's category of {@code MachineRecipe}s
 * and Storage's of its own recipe class are both this one; {@link #recipe} turns a {@link MachineRecipeView} into the
 * page. EMI client thread.
 */
public final class MachineEmiCategory extends EmiRecipeCategory {
    private final Component title;
    private final MachineRecipeShape shape;
    private final Function<String, Component> modeName;
    private final RecipePageLayout layout;
    /** The text line of the note, or -1 when no recipe of the category has one. */
    private final int noteLine;

    /**
     * @param id
     *            the category's id
     * @param title
     *            the page's title
     * @param icon
     *            the category's icon, usually the machine
     * @param shape
     *            the machine's slots, tanks and modes, which size the page
     * @param notes
     *            whether any recipe of the category has a {@link MachineRecipeView#note()}, so the page makes room
     * @param modeName
     *            the display name of a mode id
     */
    public MachineEmiCategory(ResourceLocation id, Component title, EmiRenderable icon, MachineRecipeShape shape,
            boolean notes, Function<String, Component> modeName) {
        super(id, icon);
        this.title = title;
        this.shape = shape;
        this.modeName = modeName;
        int lines = 3 + (shape.modes().isEmpty() ? 0 : 1);
        this.noteLine = notes ? lines : -1;
        this.layout = RecipePageLayout.of(shape.itemInputs() + shape.catalysts() + shape.tankInputs(),
                shape.itemOutputs() + shape.tankOutputs(), lines + (notes ? 1 : 0));
    }

    @Override
    public Component getName() {
        return title;
    }

    /** The page of one recipe of this category; {@code id} is the recipe's id, which EMI uses for bookmarks. */
    public EmiRecipe recipe(ResourceLocation id, MachineRecipeView view) {
        return new MachineEmiRecipe(this, id, view);
    }

    RecipePageLayout layout() {
        return layout;
    }

    MachineRecipeShape shape() {
        return shape;
    }

    Function<String, Component> modeName() {
        return modeName;
    }

    int noteLine() {
        return noteLine;
    }
}
