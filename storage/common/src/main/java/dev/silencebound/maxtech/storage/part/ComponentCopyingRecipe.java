// port-override: base=02bf14bfea33653c
package dev.silencebound.maxtech.storage.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryEntry;
import dev.silencebound.maxtech.lib.shim.misc.IngredientStreamCodec;
import dev.silencebound.maxtech.lib.shim.misc.ItemStackTemplate;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeBuilder;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/**
 * A one-ingredient shapeless recipe whose result takes over the ingredient's data components (its patch over the item's
 * defaults): a device's part and block forms convert into each other with their settings (a port's filter and mode).
 * Shown and matched like any shapeless recipe; only {@link #assemble} differs.
 *
 * <p>
 * Port (1.21.1): 1.21.1's ShapelessRecipe takes a group, a book category and a result stack instead of 26.1's common
 * and book info, and its serializer is an interface. The JSON keeps 26.1's field names ({@code group},
 * {@code category}, {@code result}, {@code ingredient}); 26.1's {@code show_notification} is ignored (1.21.1's
 * shapeless recipes have none). An optional second {@code material} ingredient, consumed and not copied from, stands in
 * for 26.1's transmute recipes (the full-block display), which 1.21.1 lacks; it is written only when set.
 */
public final class ComponentCopyingRecipe extends ShapelessRecipe {
    public static final MapCodec<ComponentCopyingRecipe> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i
            .group(Codec.STRING.optionalFieldOf("group", "").forGetter(ShapelessRecipe::getGroup),
                    CraftingBookCategory.CODEC.fieldOf("category").orElse(CraftingBookCategory.MISC)
                            .forGetter(ShapelessRecipe::category),
                    ItemStackTemplate.CODEC.fieldOf("result").forGetter(ComponentCopyingRecipe::template),
                    Ingredient.CODEC_NONEMPTY.fieldOf("ingredient").forGetter(o -> o.ingredient),
                    Ingredient.CODEC_NONEMPTY.optionalFieldOf("material").forGetter(o -> o.material))
            .apply(i, ComponentCopyingRecipe::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, ComponentCopyingRecipe> STREAM_CODEC = StreamCodec
            .composite(ByteBufCodecs.STRING_UTF8, ShapelessRecipe::getGroup, CraftingBookCategory.STREAM_CODEC,
                    ShapelessRecipe::category, ItemStackTemplate.STREAM_CODEC, ComponentCopyingRecipe::template,
                    IngredientStreamCodec.INSTANCE, o -> o.ingredient,
                    ByteBufCodecs.optional(IngredientStreamCodec.INSTANCE), o -> o.material,
                    ComponentCopyingRecipe::new);
    public static final RegistryEntry<RecipeSerializer<?>, RecipeSerializer<ComponentCopyingRecipe>> SERIALIZER = Platform
            .get().registry().registrar(MaxtechStorage.MOD_ID, Registries.RECIPE_SERIALIZER)
            .register("component_copying", () -> new RecipeSerializer<>() {
                @Override
                public MapCodec<ComponentCopyingRecipe> codec() {
                    return MAP_CODEC;
                }

                @Override
                public StreamCodec<RegistryFriendlyByteBuf, ComponentCopyingRecipe> streamCodec() {
                    return STREAM_CODEC;
                }
            });

    private final ItemStackTemplate template;
    private final Ingredient ingredient;
    private final java.util.Optional<Ingredient> material;

    public ComponentCopyingRecipe(String group, CraftingBookCategory category, ItemStackTemplate result,
            Ingredient ingredient, java.util.Optional<Ingredient> material) {
        super(group, category, result.create(),
                material.isPresent()
                        ? NonNullList.of(Ingredient.EMPTY, ingredient, material.get())
                        : NonNullList.of(Ingredient.EMPTY, ingredient));
        this.template = result;
        this.ingredient = ingredient;
        this.material = material;
    }

    private ItemStackTemplate template() {
        return template;
    }

    /** Writes a recipe turning one {@code ingredient} into {@code result} with its components, under {@code id}. */
    public static void save(RecipeOutput output, ResourceKey<Recipe<?>> id, RecipeCategory category,
            ItemStackTemplate result, Ingredient ingredient) {
        output.accept(id.location(), new ComponentCopyingRecipe("", RecipeBuilder.determineBookCategory(category),
                result, ingredient, java.util.Optional.empty()), null);
    }

    /**
     * Port: 26.1's transmute recipe ({@code ingredient} and {@code material} into {@code result}, which takes the
     * components of the stack matching {@code ingredient}), under {@code id}. No unlock advancement.
     */
    public static void save(RecipeOutput output, ResourceKey<Recipe<?>> id, RecipeCategory category,
            ItemStackTemplate result, Ingredient ingredient, Ingredient material) {
        output.accept(id.location(), new ComponentCopyingRecipe("", RecipeBuilder.determineBookCategory(category),
                result, ingredient, java.util.Optional.of(material)), null);
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack result = template.create();
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (!stack.isEmpty() && ingredient.test(stack)) {
                result.applyComponents(stack.getComponentsPatch());
                break;
            }
        }
        return result;
    }

    @Override
    public RecipeSerializer<ShapelessRecipe> getSerializer() {
        @SuppressWarnings("unchecked") // the serializer writes this subclass; vanilla's return type names the parent
        RecipeSerializer<ShapelessRecipe> serializer = (RecipeSerializer<ShapelessRecipe>) (RecipeSerializer<?>) SERIALIZER
                .get();
        return serializer;
    }

    /** Loads the class during mod construction so the serializer is registered. */
    public static void init() {
    }
}
