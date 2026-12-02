package dev.silencebound.maxtech.storage.crafting.detect;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import org.jspecify.annotations.Nullable;

/**
 * The recipes auto-detection found, one shared index per server (recipe book design, "Auto-detect"): the recipes of
 * each recipe type a known block runs ({@link WorkerRecipeTypes}), read once. A block's types are read when an
 * interface first faces it (a neighbour change, {@link #warm}) or when a book asks; a datapack load clears the index,
 * bumps {@link #generation()} and reads again the types read before. Never per tick; interfaces keep only the block id
 * they face, so a thousand furnaces share one smelting list.
 *
 * <p>
 * Server thread.
 */
public final class WorkerRecipeIndex {
    /** Order of a type's list: by recipe id, so pages stay put between requests. */
    private static final Comparator<DetectedRecipe> BY_ID = Comparator.comparing(recipe -> recipe.id().toString());
    private static @Nullable WorkerRecipeIndex current;
    /** Bumped on every datapack load; books compare it to know when to look at their detected recipes again. */
    private static int generation = 1;

    private final MinecraftServer server;
    private final Object2ObjectOpenHashMap<ResourceLocation, TypeRecipes> types = new Object2ObjectOpenHashMap<>();

    /**
     * The detected recipes of one recipe type, sorted by id; immutable.
     *
     * @param recipes
     *            the recipes, by id
     * @param byId
     *            the same recipes by id
     */
    public record TypeRecipes(List<DetectedRecipe> recipes, Map<ResourceLocation, DetectedRecipe> byId) {
        /** No recipes. */
        public static final TypeRecipes EMPTY = new TypeRecipes(List.of(), Map.of());

        /** Sorts {@code read} and indexes it; of two recipes with one id the first stays. */
        public static TypeRecipes of(List<DetectedRecipe> read) {
            List<DetectedRecipe> sorted = new ArrayList<>(read);
            sorted.sort(BY_ID);
            Object2ObjectOpenHashMap<ResourceLocation, DetectedRecipe> byId = new Object2ObjectOpenHashMap<>(
                    sorted.size());
            List<DetectedRecipe> kept = new ArrayList<>(sorted.size());
            for (DetectedRecipe recipe : sorted) {
                if (byId.putIfAbsent(recipe.id(), recipe) == null) {
                    kept.add(recipe);
                }
            }
            return new TypeRecipes(List.copyOf(kept), byId);
        }
    }

    private WorkerRecipeIndex(MinecraftServer server) {
        this.server = server;
    }

    /** The index of {@code server}, made on first use. */
    @SuppressWarnings("ReferenceEquality") // one index per server object, which has no equals of its own
    public static WorkerRecipeIndex of(MinecraftServer server) {
        WorkerRecipeIndex index = current;
        if (index == null || index.server != server) {
            index = new WorkerRecipeIndex(server);
            current = index;
        }
        return index;
    }

    /** The index of the running server, or null before one asked. */
    public static @Nullable WorkerRecipeIndex current() {
        return current;
    }

    /** Changes with every datapack load; compare for equality only. */
    public static int generation() {
        return generation;
    }

    /** The datapack load finished (recipes and tags are new): reads again every type read before. */
    public static void reloaded() {
        generation++;
        WorkerRecipeIndex index = current;
        if (index != null) {
            List<ResourceLocation> read = new ArrayList<>(index.types.keySet());
            index.types.clear();
            for (ResourceLocation type : read) {
                index.type(type);
            }
        }
    }

    /** The server stopped: the index goes with it. */
    public static void stopped() {
        current = null;
    }

    /** Reads the recipe types block {@code block} runs, unless read already; the neighbour-change hook. */
    public void warm(ResourceLocation block) {
        List<ResourceLocation> blockTypes = WorkerRecipeTypes.types(block);
        for (int i = 0; i < blockTypes.size(); i++) {
            type(blockTypes.get(i));
        }
    }

    /** The detected recipes of recipe type {@code type}, read on first use. */
    public TypeRecipes type(ResourceLocation type) {
        TypeRecipes known = types.get(type);
        if (known == null) {
            known = read(server.overworld(), type, WorkerRecipeTypes.readerOf(type, GameRecipeReaders.FALLBACK));
            types.put(type, known);
        }
        return known;
    }

    /** Whether recipe type {@code type} was read already; tests read it. */
    public boolean isRead(ResourceLocation type) {
        return types.containsKey(type);
    }

    /** Every recipe {@code reader} gives for {@code type} on {@code level}'s server, sorted and indexed. */
    public static TypeRecipes read(ServerLevel level, ResourceLocation type, RecipeReader reader) {
        List<DetectedRecipe> read = new ArrayList<>();
        reader.read(level, type, read::add);
        return read.isEmpty() ? TypeRecipes.EMPTY : TypeRecipes.of(read);
    }

    /** The game recipes of recipe type {@code type}; empty for a type that is not registered. */
    public static List<RecipeHolder<?>> recipesOf(ServerLevel level, ResourceLocation type) {
        RecipeType<?> registered = BuiltInRegistries.RECIPE_TYPE.get(type);
        return registered == null ? List.of() : all(level.getRecipeManager(), registered);
    }

    // The manager's per-type list is typed by the recipe type, which the registry gives as a wildcard.
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static List<RecipeHolder<?>> all(RecipeManager manager, RecipeType<?> type) {
        return (List) manager.getAllRecipesFor((RecipeType) type);
    }
}
