package dev.silencebound.maxtech.storage.crafting.detect;

import dev.silencebound.maxtech.lib.api.recipe.ItemInput;
import dev.silencebound.maxtech.lib.api.recipe.ItemOutput;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternFaces;
import dev.silencebound.maxtech.storage.machine.MachineKind;
import dev.silencebound.maxtech.storage.machine.StorageMachineRecipe;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import org.jspecify.annotations.Nullable;

/**
 * The detection table in code and its readers: vanilla's furnace, smoker, blast furnace and campfires run their cooking
 * types, the stonecutter and smithing table run stonecutting and smithing (on the Crafter), the brewing stand runs
 * {@code PotionBrewing}'s mixes, and each of Storage's processing machines runs its own recipe type. Other types are
 * read from the game recipe's ingredients and result ({@link #FALLBACK}). Fuel is no part of a detected cooking or
 * brewing recipe: the machine needs it from elsewhere. Server thread.
 */
public final class GameRecipeReaders {
    /** Each ingredient once, the result as the output; special and incomplete recipes are left out. */
    public static final RecipeReader FALLBACK = RecipeReader.of(GameRecipeReaders::read);

    private static final ResourceLocation STONECUTTING = ResourceLocation.withDefaultNamespace("stonecutting");
    private static final ResourceLocation SMITHING = ResourceLocation.withDefaultNamespace("smithing");
    /** Bottles a brewing stand takes at once; one ingredient brews them all. */
    private static final int BOTTLES = 3;
    private static final Item[] CONTAINERS = {Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION};

    private GameRecipeReaders() {
    }

    /** Registers the table in code; called once during mod construction. */
    public static void register() {
        vanilla("furnace", "smelting");
        vanilla("smoker", "smoking");
        vanilla("blast_furnace", "blasting");
        vanilla("campfire", "campfire_cooking");
        vanilla("soul_campfire", "campfire_cooking");
        vanilla("stonecutter", "stonecutting");
        vanilla("smithing_table", "smithing");
        WorkerRecipeTypes.register(ResourceLocation.withDefaultNamespace("brewing_stand"), PatternFaces.BREWING);
        WorkerRecipeTypes.reader(PatternFaces.BREWING, GameRecipeReaders::brewing);
        WorkerRecipeTypes.reader(SMITHING, RecipeReader.of(GameRecipeReaders::smithing));
        for (MachineKind kind : MachineKind.values()) {
            if (kind.processes()) {
                ResourceLocation id = MaxtechStorage.id(kind.id());
                WorkerRecipeTypes.register(id, id);
                WorkerRecipeTypes.reader(id, RecipeReader.of(GameRecipeReaders::machine));
            }
        }
    }

    private static void vanilla(String block, String type) {
        WorkerRecipeTypes.register(ResourceLocation.withDefaultNamespace(block),
                ResourceLocation.withDefaultNamespace(type));
    }

    /** The recipe's ingredients, each once, and its result; stonecutting is a Crafter recipe. */
    public static @Nullable DetectedRecipe read(RecipeHolder<?> holder, ServerLevel level) {
        net.minecraft.world.item.crafting.Recipe<?> recipe = holder.value();
        if (recipe.isSpecial() || recipe.isIncomplete()) {
            return null;
        }
        DetectBuilder builder = new DetectBuilder();
        for (Ingredient ingredient : recipe.getIngredients()) {
            builder.item(ingredient, 1);
        }
        builder.output(recipe.getResultItem(level.registryAccess()));
        ResourceLocation type = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
        if (type == null) {
            return null;
        }
        return builder.build(holder.id(), type,
                type.equals(STONECUTTING) ? Recipe.Mode.STONECUTTING : Recipe.Mode.PROCESSING);
    }

    /** A smithing transform: template, base and addition; trims, whose result depends on the inputs, are left out. */
    static @Nullable DetectedRecipe smithing(RecipeHolder<?> holder, ServerLevel level) {
        if (!(holder.value() instanceof SmithingTransformRecipe recipe)) {
            return null;
        }
        // The three ingredients are package-private fields; the access transformer opens them.
        return new DetectBuilder().item(recipe.template, 1).item(recipe.base, 1).item(recipe.addition, 1)
                .output(recipe.getResultItem(level.registryAccess()))
                .build(holder.id(), SMITHING, Recipe.Mode.SMITHING);
    }

    /** One of Storage's machine recipes: catalysts come back out, chance outputs keep their chance. */
    public static @Nullable DetectedRecipe machine(RecipeHolder<?> holder, ServerLevel level) {
        if (!(holder.value() instanceof StorageMachineRecipe recipe)) {
            return null;
        }
        DetectBuilder builder = new DetectBuilder();
        for (ItemInput input : recipe.inputs()) {
            builder.item(input.ingredient(), input.count(), !input.consumed());
        }
        for (ItemOutput output : recipe.outputs()) {
            builder.output(output.item().create(),
                    output.guaranteed() ? 1f : (float) output.chance() / ItemOutput.ALWAYS);
        }
        return builder.build(holder.id(), MaxtechStorage.id(recipe.kind().id()), Recipe.Mode.PROCESSING);
    }

    /**
     * Every brewing mix the server's {@code PotionBrewing} knows for potion, splash and lingering bottles: one
     * ingredient and three bottles of a potion make three bottles of another. Ids are
     * {@code maxtech_storage:brewing/<bottle>/<potion>/<ingredient>}, each id part as {@code namespace/path}.
     */
    static void brewing(ServerLevel level, ResourceLocation type, Consumer<DetectedRecipe> sink) {
        PotionBrewing brewing = level.potionBrewing();
        List<ItemStack> ingredients = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (!item.equals(Items.AIR) && item.isEnabled(level.enabledFeatures())) {
                ItemStack stack = new ItemStack(item);
                if (brewing.isIngredient(stack)) {
                    ingredients.add(stack);
                }
            }
        }
        List<Holder.Reference<Potion>> potions = BuiltInRegistries.POTION.holders().toList();
        for (Item container : CONTAINERS) {
            for (Holder.Reference<Potion> potion : potions) {
                if (!potion.value().isEnabled(level.enabledFeatures())) {
                    continue;
                }
                ItemStack input = PotionContents.createItemStack(container, potion);
                if (!brewing.isInput(input)) {
                    continue;
                }
                for (ItemStack ingredient : ingredients) {
                    if (!brewing.hasMix(input, ingredient)) {
                        continue;
                    }
                    ItemStack result = brewing.mix(ingredient, input);
                    if (result.isEmpty() || ItemStack.isSameItemSameComponents(result, input)) {
                        continue;
                    }
                    ResourceLocation id = MaxtechStorage.id("brewing/" + path(BuiltInRegistries.ITEM.getKey(container))
                            + "/" + path(potion.key().location()) + "/"
                            + path(BuiltInRegistries.ITEM.getKey(ingredient.getItem())));
                    DetectedRecipe read = new DetectBuilder().item(ingredient, 1).item(input, BOTTLES)
                            .output(result.copyWithCount(BOTTLES)).build(id, type, Recipe.Mode.PROCESSING);
                    if (read != null) {
                        sink.accept(read);
                    }
                }
            }
        }
    }

    private static String path(ResourceLocation id) {
        return id.getNamespace() + "/" + id.getPath();
    }
}
