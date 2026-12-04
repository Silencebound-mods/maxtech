package dev.silencebound.maxtech.storage.crafting.detect;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * Which recipe types each block runs, for auto-detection (recipe book design, "Auto-detect"), and how each type's
 * recipes are read. Four sources: the table in code (vanilla's furnaces, campfires, stonecutter, smithing table and
 * brewing stand; Storage's machines), entries compat code registers for other mods, the datapack map
 * ({@code data/<ns>/maxtech_storage/worker_recipe_types/*.json}) and startup scripts (KubeJS
 * {@code MaxtechStorageEvents.registerRecipeMappings}). The pack wins over code and compat for the same block: its list
 * replaces theirs. Script entries add to whatever list the block ends up with, the pack's included, so a script and a
 * pack file naming one block merge. A type without a registered reader is read from the game recipe's ingredients and
 * result.
 *
 * <p>
 * Registration runs during mod construction and setup; the pack map is applied on the server thread at each datapack
 * load. Lookups ({@link #runs}, {@link #types}) read an immutable snapshot and allocate nothing; any thread.
 */
public final class WorkerRecipeTypes {
    private static final Map<ResourceLocation, List<ResourceLocation>> REGISTERED = new LinkedHashMap<>();
    private static final Map<ResourceLocation, RecipeReader> READERS = new HashMap<>();
    private static final Map<ResourceLocation, List<ResourceLocation>> SCRIPTED = new LinkedHashMap<>();
    private static Map<ResourceLocation, List<ResourceLocation>> pack = Map.of();
    private static volatile Map<ResourceLocation, List<ResourceLocation>> merged = Map.of();

    private WorkerRecipeTypes() {
    }

    /**
     * Adds recipe type {@code type} to block {@code block}'s list (code table and compat entries); a type listed
     * already is not added twice.
     */
    public static synchronized void register(ResourceLocation block, ResourceLocation type) {
        add(REGISTERED, block, type);
        merged = merge(REGISTERED, pack, SCRIPTED);
    }

    /**
     * Adds recipe type {@code type} to block {@code block}'s list from a startup script; merged with the datapack's
     * list for the block rather than replaced by it.
     */
    public static synchronized void registerScripted(ResourceLocation block, ResourceLocation type) {
        add(SCRIPTED, block, type);
        merged = merge(REGISTERED, pack, SCRIPTED);
    }

    private static void add(Map<ResourceLocation, List<ResourceLocation>> map, ResourceLocation block,
            ResourceLocation type) {
        List<ResourceLocation> types = map.computeIfAbsent(block, key -> new ArrayList<>(2));
        if (!types.contains(type)) {
            types.add(type);
        }
    }

    /** Reads recipe type {@code type} with {@code reader} instead of the ingredient-and-result fallback. */
    public static synchronized void reader(ResourceLocation type, RecipeReader reader) {
        READERS.put(type, reader);
    }

    /** The reader of recipe type {@code type}: the registered one, else {@code fallback}. */
    static synchronized RecipeReader readerOf(ResourceLocation type, RecipeReader fallback) {
        RecipeReader reader = READERS.get(type);
        return reader != null ? reader : fallback;
    }

    /** Replaces the datapack map (block to recipe types); the server thread calls it at each datapack load. */
    public static synchronized void applyPack(Map<ResourceLocation, List<ResourceLocation>> byBlock) {
        pack = Map.copyOf(byBlock);
        merged = merge(REGISTERED, pack, SCRIPTED);
    }

    /**
     * The registered lists with {@code pack}'s lists put over them: a block in the pack takes the pack's list (an empty
     * one switches detection for the block off). Then {@code scripted}'s types are added to each block's list, each
     * once. Pure.
     */
    static Map<ResourceLocation, List<ResourceLocation>> merge(Map<ResourceLocation, List<ResourceLocation>> registered,
            Map<ResourceLocation, List<ResourceLocation>> pack,
            Map<ResourceLocation, List<ResourceLocation>> scripted) {
        Map<ResourceLocation, List<ResourceLocation>> result = new HashMap<>(registered.size() + pack.size());
        for (Map.Entry<ResourceLocation, List<ResourceLocation>> entry : registered.entrySet()) {
            result.put(entry.getKey(), new ArrayList<>(entry.getValue()));
        }
        for (Map.Entry<ResourceLocation, List<ResourceLocation>> entry : pack.entrySet()) {
            result.put(entry.getKey(), new ArrayList<>(entry.getValue()));
        }
        for (Map.Entry<ResourceLocation, List<ResourceLocation>> entry : scripted.entrySet()) {
            for (ResourceLocation type : entry.getValue()) {
                add(result, entry.getKey(), type);
            }
        }
        Map<ResourceLocation, List<ResourceLocation>> frozen = new HashMap<>(result.size());
        for (Map.Entry<ResourceLocation, List<ResourceLocation>> entry : result.entrySet()) {
            if (!entry.getValue().isEmpty()) {
                frozen.put(entry.getKey(), List.copyOf(entry.getValue()));
            }
        }
        return Map.copyOf(frozen);
    }

    /** Every block detection knows, with its recipe types; immutable, a new map after every change. */
    public static Map<ResourceLocation, List<ResourceLocation>> table() {
        return merged;
    }

    /** The recipe types block {@code block} runs, in registration order; empty for a block detection does not know. */
    public static List<ResourceLocation> types(@Nullable ResourceLocation block) {
        if (block == null) {
            return List.of();
        }
        List<ResourceLocation> types = merged.get(block);
        return types == null ? List.of() : types;
    }

    /** Whether block {@code block} runs recipe type {@code type}. Allocation-free. */
    public static boolean runs(@Nullable ResourceLocation block, ResourceLocation type) {
        List<ResourceLocation> types = types(block);
        for (int i = 0; i < types.size(); i++) {
            if (types.get(i).equals(type)) {
                return true;
            }
        }
        return false;
    }

    /** Whether detection knows block {@code block}. Allocation-free. */
    public static boolean known(@Nullable ResourceLocation block) {
        return !types(block).isEmpty();
    }
}
