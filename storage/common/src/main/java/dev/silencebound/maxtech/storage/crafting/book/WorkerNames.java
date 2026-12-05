package dev.silencebound.maxtech.storage.crafting.book;

import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.ToIntFunction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The player-facing names of worker types, as the Recipe Book, the encoding terminal's "More" popup and its tag show
 * them. A recipe type target (a recipe taken from JEI) is named after a block detection knows to run it ("Furnace" for
 * {@code minecraft:smelting}), else generically ("Machines for Smelting"); never by its raw id. Any thread once the
 * registries are loaded; the lang keys resolve on the caller's side.
 */
public final class WorkerNames {
    private static final String ELLIPSIS = "…";

    private WorkerNames() {
    }

    /** The name of {@code worker}. */
    public static Component of(WorkerType worker) {
        return switch (worker) {
            case WorkerType.Crafter crafter -> Component.translatable(BookContent.WORKER_CRAFTER);
            case WorkerType.Machine machine -> target(machine.target());
            case WorkerType.Generator generator -> target(generator.target());
        };
    }

    private static Component target(WorkerType.Target target) {
        return switch (target) {
            case WorkerType.Target.Block block -> BuiltInRegistries.BLOCK.containsKey(block.id())
                    ? BuiltInRegistries.BLOCK.get(block.id()).getName()
                    : Component.literal(block.id().toString());
            case WorkerType.Target.Group group -> Component.literal(group.label());
            case WorkerType.Target.RecipeType type -> recipeType(type.id());
        };
    }

    private static Component recipeType(ResourceLocation type) {
        Optional<ResourceLocation> block = blockRunning(type);
        if (block.isPresent() && BuiltInRegistries.BLOCK.containsKey(block.get())) {
            return BuiltInRegistries.BLOCK.get(block.get()).getName();
        }
        return Component.translatable(BookContent.WORKER_RECIPE_TYPE, pretty(type));
    }

    /**
     * The block detection knows to run recipe type {@code type}: one of the type's own namespace first ("Furnace" for
     * {@code minecraft:smelting}, not another mod's factory), else any; the first by id within that.
     */
    static Optional<ResourceLocation> blockRunning(ResourceLocation type) {
        return blockRunning(type, WorkerRecipeTypes.table());
    }

    static Optional<ResourceLocation> blockRunning(ResourceLocation type,
            Map<ResourceLocation, List<ResourceLocation>> table) {
        ResourceLocation best = null;
        for (Map.Entry<ResourceLocation, List<ResourceLocation>> entry : table.entrySet()) {
            if (!entry.getValue().contains(type)) {
                continue;
            }
            ResourceLocation key = entry.getKey();
            if (best == null) {
                best = key;
                continue;
            }
            boolean own = key.getNamespace().equals(type.getNamespace());
            boolean bestOwn = best.getNamespace().equals(type.getNamespace());
            if (own != bestOwn ? own : key.compareTo(best) < 0) {
                best = key;
            }
        }
        return Optional.ofNullable(best);
    }

    /** A recipe type's last path segment as words: {@code campfire_cooking} gives "Campfire Cooking". */
    static String pretty(ResourceLocation type) {
        String path = type.getPath();
        path = path.substring(path.lastIndexOf('/') + 1);
        StringBuilder out = new StringBuilder(path.length());
        boolean start = true;
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c == '_' || c == '-') {
                out.append(' ');
                start = true;
            } else {
                out.append(start ? Character.toUpperCase(c) : c);
                start = false;
            }
        }
        return out.length() == 0 ? type.toString() : out.toString();
    }

    /**
     * {@code text} cut so that it is at most {@code room} wide by {@code width}, ending in an ellipsis when cut.
     * Returns {@code text} itself when it fits; an empty string when not even the ellipsis does.
     */
    public static String clip(String text, int room, ToIntFunction<String> width) {
        if (width.applyAsInt(text) <= room) {
            return text;
        }
        for (int end = text.length() - 1; end > 0; end--) {
            String cut = text.substring(0, end).stripTrailing() + ELLIPSIS;
            if (width.applyAsInt(cut) <= room) {
                return cut;
            }
        }
        return width.applyAsInt(ELLIPSIS) <= room ? ELLIPSIS : "";
    }
}
