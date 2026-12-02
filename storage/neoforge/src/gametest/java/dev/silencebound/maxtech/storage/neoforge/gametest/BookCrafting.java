package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterBlock;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterBlockEntity;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterContent;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.LibraryShelfBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;

/**
 * Crafting through the Recipe Book in GameTests (recipe book PR 6): a Recipe Library (core with one shelf south of it)
 * and Crafters on the test's network, and book recipes made from the crafting patterns older tests used.
 */
final class BookCrafting {
    private BookCrafting() {
    }

    /** Places a library core at {@code core} with a shelf south of it. */
    static void library(GameTestHelper helper, BlockPos core) {
        helper.setBlock(core, LibraryContent.CORE.get());
        helper.setBlock(core.south(), LibraryContent.SHELF.get());
    }

    /** Places a Crafter at {@code pos}, its window south, and returns it. */
    static CrafterBlockEntity crafter(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos,
                CrafterContent.CRAFTER.get().defaultBlockState().setValue(CrafterBlock.FACING, Direction.SOUTH));
        return GameTestHelpers.getBlockEntity(helper, pos, CrafterBlockEntity.class);
    }

    /**
     * For a {@code thenWaitUntil}: once the library at {@code core} serves the network (memory is put into its shelf
     * the first time), puts {@code recipes} into its book and returns the network; throws until then.
     */
    static NetworkState book(GameTestHelper helper, BlockPos core, List<Recipe> recipes) {
        LibraryCoreBlockEntity library = GameTestHelpers.getBlockEntity(helper, core, LibraryCoreBlockEntity.class);
        helper.assertTrue(library.formed() && library.inCharge(), "the library serves the network");
        if (library.capacity() == 0) {
            GameTestHelpers.getBlockEntity(helper, core.south(), LibraryShelfBlockEntity.class)
                    .insert(new ItemStack(LibraryContent.MEMORY_4.get()));
        }
        for (Recipe recipe : recipes) {
            RecipeBook.AddResult result = library.add(recipe);
            helper.assertTrue(result != RecipeBook.AddResult.FULL, "the book has room");
        }
        NetworkState network = library.network();
        if (network == null) {
            throw new GameTestAssertException("the library is in no network");
        }
        for (Recipe recipe : recipes) {
            helper.assertTrue(!network.recipes().snapshot().recipesFor(recipe.outputs().getFirst().key()).isEmpty(),
                    "a worker runs " + recipe.outputs().getFirst().key());
        }
        return network;
    }

    /** {@code crafter}'s network once its worker is registered there; throws until then. */
    static NetworkState network(CrafterBlockEntity crafter) {
        NetworkState network = crafter.network();
        if (network == null || !network.recipes().workers().contains(crafter.worker())) {
            throw new GameTestAssertException("the crafter is not a worker of a network yet");
        }
        return network;
    }

    /** A Recipe Book recipe for any Crafter from a crafting, stonecutting or smithing pattern. */
    static Recipe recipe(CraftingPattern pattern) {
        return recipe(pattern, WorkerType.crafter());
    }

    /** {@link #recipe(CraftingPattern)} for {@code worker}. */
    static Recipe recipe(CraftingPattern pattern, WorkerType worker) {
        String table = pattern.recipeType().map(type -> type.getPath()).orElse("crafting");
        Recipe.Mode mode = switch (table) {
            case "stonecutting" -> Recipe.Mode.STONECUTTING;
            case "smithing" -> Recipe.Mode.SMITHING;
            default -> Recipe.Mode.CRAFTING;
        };
        List<StoredKey<?>> picked = new ArrayList<>();
        for (PatternInput input : pattern.inputs()) {
            picked.add(switch (input.ingredient()) {
                case PatternIngredient.Exact exact -> exact.key();
                // A tag input names one item of its tag, as the player would have placed.
                case PatternIngredient.ItemTag tag -> StorageKeys
                        .of(ItemKey.of(BuiltInRegistries.ITEM.getTagOrEmpty(tag.tag()).iterator().next().value()));
                default -> throw new IllegalArgumentException("no picked key for " + input);
            });
        }
        return new Recipe(UUID.nameUUIDFromBytes((pattern + " " + worker).getBytes(StandardCharsets.UTF_8)), mode,
                pattern.inputs(), picked, pattern.outputs(), pattern.recipeType(), pattern.recipe(), worker, 0, true,
                Recipe.Source.MANUAL, Recipe.Substitutes.NONE, Map.of());
    }
}
