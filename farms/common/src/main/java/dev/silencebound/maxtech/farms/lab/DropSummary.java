package dev.silencebound.maxtech.farms.lab;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * What one kill of a mob in a gel vat drops, read from the loot table the vat rolls (its common tier,
 * {@link LootTiers.Split#common}, in JSON): one {@link Drop} per item entry with its amount range and chance, for the
 * specimen tooltip. Only what can be read exactly is summarised; a pool it cannot read gives no drops rather than wrong
 * numbers:
 * <ul>
 * <li>A pool rolls a constant number of times; more than one only when its one entry always drops (the amounts
 * multiply).</li>
 * <li>Conditions: {@code all_of}, {@code any_of}, {@code inverted} of what can be read, {@code random_chance} with a
 * constant chance, {@code random_chance_with_enchanted_bonus} at its unenchanted chance (no killer), and
 * {@code killed_by_player} as never (a nested table, which the vat rolls without a player). Anything else (the mob's
 * own properties, the weather) leaves the pool or entry out.</li>
 * <li>Entries: {@code item}, {@code empty} and a nested {@code loot_table} by id, chosen by weight; a pool with
 * composite or tag entries, or with several entries one of which has a chance of its own, is left out.</li>
 * <li>Functions: {@code set_count} with a constant, uniform or binomial count, {@code limit_count}, and those that
 * change neither the item nor its count ({@code enchanted_count_increase} and {@code explosion_decay} change nothing
 * without a killer or an explosion; a conditional {@code furnace_smelt} is taken as not applying, as a vat's mob never
 * burns). Any other function leaves the entry out.</li>
 * </ul>
 * Global loot modifiers and drops added in code are not in the table and so not in the summary. Pure: no game state;
 * any thread.
 */
public final class DropSummary {
    /** One drop of one kill: {@code item}'s id, {@code min} to {@code max} of it, with {@code chance} (0 to 1). */
    public record Drop(String item, int min, int max, float chance) {
    }

    private static final int MAX_DEPTH = 4;
    private static final String CONDITIONS = "conditions";
    private static final String FUNCTIONS = "functions";
    /** Functions that change neither the item nor its count in a vat's roll. */
    private static final Set<String> NEUTRAL = Set.of("minecraft:enchanted_count_increase", "minecraft:looting_enchant",
            "minecraft:explosion_decay", "minecraft:set_components", "minecraft:set_custom_data", "minecraft:set_name",
            "minecraft:set_lore", "minecraft:set_potion", "minecraft:set_stew_effect", "minecraft:set_enchantments",
            "minecraft:enchant_randomly", "minecraft:enchant_with_levels", "minecraft:set_damage",
            "minecraft:set_attributes", "minecraft:copy_components", "minecraft:copy_custom_data",
            "minecraft:copy_name", "minecraft:fill_player_head", "minecraft:set_instrument",
            "minecraft:set_ominous_bottle_amplifier", "minecraft:toggle_tooltips", "minecraft:set_banner_pattern",
            "minecraft:set_fireworks", "minecraft:set_firework_explosion", "minecraft:set_book_cover",
            "minecraft:set_written_book_pages", "minecraft:set_writable_book_pages", "minecraft:set_custom_model_data");

    private DropSummary() {
    }

    /**
     * The drops of one roll of {@code table}; {@code nested} gives the JSON of a table a {@code loot_table} entry names
     * (null for a missing one, which drops nothing).
     */
    public static List<Drop> of(JsonObject table, Function<String, @Nullable JsonObject> nested) {
        List<Drop> drops = new ArrayList<>();
        table(table, nested, 1F, 0, drops);
        return drops;
    }

    private static void table(JsonObject table, Function<String, @Nullable JsonObject> nested, float chance, int depth,
            List<Drop> out) {
        if (depth > MAX_DEPTH || !(table.get("pools") instanceof JsonArray pools)) {
            return;
        }
        for (JsonElement pool : pools) {
            if (pool instanceof JsonObject object) {
                List<Drop> drops = new ArrayList<>();
                if (pool(object, nested, chance, depth, drops)) {
                    out.addAll(drops);
                }
            }
        }
    }

    /** Adds the drops of {@code pool} to {@code out}; false when it cannot be read, so its drops are left out. */
    private static boolean pool(JsonObject pool, Function<String, @Nullable JsonObject> nested, float outer, int depth,
            List<Drop> out) {
        Integer rolls = constant(pool.get("rolls"));
        Float poolChance = conditions(pool.get(CONDITIONS));
        if (rolls == null || poolChance == null) {
            return false;
        }
        if (rolls <= 0 || poolChance <= 0) {
            return true;
        }
        if (!(pool.get("entries") instanceof JsonArray entries) || entries.isEmpty()) {
            return true;
        }
        int total = 0;
        float[] owns = new float[entries.size()];
        for (int i = 0; i < owns.length; i++) {
            JsonElement element = entries.get(i);
            if (!(element instanceof JsonObject entry)) {
                return false;
            }
            String type = string(entry, "type");
            if (!type.equals("minecraft:item") && !type.equals("minecraft:empty")
                    && !type.equals("minecraft:loot_table")) {
                return false;
            }
            Float own = conditions(entry.get(CONDITIONS));
            if (own == null || (entries.size() > 1 && own != 0F && own != 1F)) {
                return false;
            }
            owns[i] = own;
            if (own > 0) {
                total += weight(entry);
            }
        }
        if (total <= 0) {
            return true;
        }
        for (int i = 0; i < owns.length; i++) {
            JsonObject entry = (JsonObject) entries.get(i);
            float own = owns[i];
            if (own <= 0) {
                continue;
            }
            float chance = outer * poolChance * own * weight(entry) / total;
            if (rolls > 1 && chance < 1F) {
                return false;
            }
            float[] zero = {0F};
            int[] count = count(entry.get(FUNCTIONS), pool.get(FUNCTIONS), zero);
            if (count == null) {
                return false;
            }
            String type = string(entry, "type");
            if (type.equals("minecraft:item")) {
                int max = count[1] * rolls;
                int min = count[0] * rolls;
                float shown = chance;
                if (rolls == 1 && min == 0 && max > 0 && zero[0] >= 0F) {
                    // A count that can be 0: the chance is that of getting any, the range that of what you then get.
                    shown *= 1F - zero[0];
                    min = 1;
                }
                if (max > 0 && shown > 0) {
                    out.add(new Drop(string(entry, "name"), min, max, Math.min(1F, shown)));
                }
            } else if (type.equals("minecraft:loot_table")) {
                if (rolls > 1 || count[0] != 1 || count[1] != 1 || entry.get("value") == null
                        || !entry.get("value").isJsonPrimitive()) {
                    return false;
                }
                JsonObject inner = nested.apply(entry.get("value").getAsString());
                if (inner != null) {
                    table(inner, nested, chance, depth + 1, out);
                }
            }
        }
        return true;
    }

    private static int weight(JsonObject entry) {
        Integer weight = constant(entry.get("weight"));
        return weight == null ? 1 : Math.max(0, weight);
    }

    /**
     * The count range after {@code entryFunctions} and then {@code poolFunctions}, starting from 1; null when a
     * function cannot be read. {@code zero[0]} gets the chance the count is 0 (after clamping at 0), or -1 when that
     * cannot be told exactly.
     */
    private static int @Nullable [] count(@Nullable JsonElement entryFunctions, @Nullable JsonElement poolFunctions,
            float[] zero) {
        int[] range = {1, 1};
        zero[0] = 0F;
        if (!apply(entryFunctions, range, zero) || !apply(poolFunctions, range, zero)) {
            return null;
        }
        range[0] = Math.max(0, range[0]);
        range[1] = Math.max(range[0], range[1]);
        return range;
    }

    private static boolean apply(@Nullable JsonElement functions, int[] range, float[] zero) {
        if (functions == null) {
            return true;
        }
        if (!(functions instanceof JsonArray list)) {
            return false;
        }
        for (JsonElement element : list) {
            if (!(element instanceof JsonObject function) || !function(function, range, zero)) {
                return false;
            }
        }
        return true;
    }

    private static boolean function(JsonObject function, int[] range, float[] zero) {
        String type = string(function, "function");
        if (NEUTRAL.contains(type)) {
            return true;
        }
        if (type.equals("minecraft:furnace_smelt")) {
            // Vanilla smelts only a burning mob's drops; a vat's never burns.
            return function.has(CONDITIONS);
        }
        if (function.has(CONDITIONS)) {
            Float holds = conditions(function.get(CONDITIONS));
            if (holds == null || (holds != 0F && holds != 1F)) {
                return false;
            }
            if (holds == 0F) {
                return true;
            }
        }
        if (type.equals("minecraft:set_count")) {
            int[] count = range(function.get("count"));
            if (count == null) {
                return false;
            }
            JsonElement flag = function.get("add");
            boolean add = flag != null && flag.isJsonPrimitive() && flag.getAsBoolean();
            if (add) {
                // Only a count that stays above 0 keeps an exact zero chance (none).
                zero[0] = zero[0] == 0F && range[0] >= 1 && count[0] >= 0 ? 0F : -1F;
            } else {
                zero[0] = zeroChance(function.get("count"));
            }
            range[0] = add ? range[0] + count[0] : count[0];
            range[1] = add ? range[1] + count[1] : count[1];
            return true;
        }
        if (type.equals("minecraft:limit_count")) {
            if (!(function.get("limit") instanceof JsonObject limit)) {
                return false;
            }
            Integer min = limit.has("min") ? constant(limit.get("min")) : Integer.valueOf(Integer.MIN_VALUE);
            Integer max = limit.has("max") ? constant(limit.get("max")) : Integer.valueOf(Integer.MAX_VALUE);
            if (min == null || max == null) {
                return false;
            }
            int before = range[0];
            int beforeMax = range[1];
            range[0] = Math.clamp(range[0], min, Math.max(min, max));
            range[1] = Math.clamp(range[1], min, Math.max(min, max));
            if (range[0] >= 1) {
                zero[0] = 0F;
            } else if (range[0] != before || range[1] != beforeMax) {
                zero[0] = -1F;
            }
            return true;
        }
        return false;
    }

    /** The range of a number provider as a count: constant, uniform or binomial; null for anything else. */
    private static int @Nullable [] range(@Nullable JsonElement provider) {
        Integer exact = constant(provider);
        if (exact != null) {
            return new int[]{exact, exact};
        }
        if (!(provider instanceof JsonObject object)) {
            return null;
        }
        String type = string(object, "type");
        if (type.equals("minecraft:uniform")) {
            Integer min = constant(object.get("min"));
            Integer max = constant(object.get("max"));
            return min == null || max == null ? null : new int[]{min, Math.max(min, max)};
        }
        if (type.equals("minecraft:binomial")) {
            Integer n = constant(object.get("n"));
            return n == null ? null : new int[]{0, Math.max(0, n)};
        }
        return null;
    }

    /**
     * The chance a count provider rolls 0 or less: uniform is an integer drawn evenly from its rounded bounds, binomial
     * counts n trials at chance p; -1 when p cannot be read.
     */
    private static float zeroChance(@Nullable JsonElement provider) {
        Integer exact = constant(provider);
        if (exact != null) {
            return exact <= 0 ? 1F : 0F;
        }
        if (!(provider instanceof JsonObject object)) {
            return -1F;
        }
        String type = string(object, "type");
        if (type.equals("minecraft:uniform")) {
            Integer min = constant(object.get("min"));
            Integer max = constant(object.get("max"));
            if (min == null || max == null) {
                return -1F;
            }
            int high = Math.max(min, max);
            if (min > 0) {
                return 0F;
            }
            return (float) (Math.min(high, 0) - min + 1) / (high - min + 1);
        }
        if (type.equals("minecraft:binomial")) {
            Integer n = constant(object.get("n"));
            Float p = constantFloat(object.get("p"));
            if (n == null || p == null) {
                return -1F;
            }
            return (float) Math.pow(1D - Math.clamp(p, 0F, 1F), Math.max(0, n));
        }
        return -1F;
    }

    /** A constant number provider as the game rounds it to an int; null for anything else. */
    private static @Nullable Integer constant(@Nullable JsonElement provider) {
        Float value = constantFloat(provider);
        return value == null ? null : Math.round(value);
    }

    private static @Nullable Float constantFloat(@Nullable JsonElement provider) {
        if (provider == null) {
            return null;
        }
        if (provider.isJsonPrimitive() && provider.getAsJsonPrimitive().isNumber()) {
            return provider.getAsFloat();
        }
        if (provider instanceof JsonObject object && string(object, "type").equals("minecraft:constant")
                && object.get("value") != null && object.get("value").isJsonPrimitive()
                && object.get("value").getAsJsonPrimitive().isNumber()) {
            return object.get("value").getAsFloat();
        }
        return null;
    }

    /** The chance that every condition of {@code conditions} holds (1 for none); null when one cannot be read. */
    private static @Nullable Float conditions(@Nullable JsonElement conditions) {
        if (conditions == null) {
            return 1F;
        }
        if (!(conditions instanceof JsonArray list)) {
            return null;
        }
        float chance = 1F;
        for (JsonElement condition : list) {
            Float holds = condition(condition);
            if (holds == null) {
                return null;
            }
            chance *= holds;
        }
        return chance;
    }

    private static @Nullable Float condition(JsonElement element) {
        if (!(element instanceof JsonObject condition)) {
            return null;
        }
        return switch (string(condition, "condition")) {
            case "minecraft:all_of" -> conditions(condition.get("terms"));
            case "minecraft:any_of" -> anyOf(condition.get("terms"));
            case "minecraft:inverted" -> {
                JsonElement term = condition.get("term");
                Float holds = term == null ? null : condition(term);
                yield holds == null ? null : 1F - holds;
            }
            case "minecraft:random_chance" -> chance(constantFloat(condition.get("chance")));
            case "minecraft:random_chance_with_enchanted_bonus" ->
                chance(constantFloat(condition.get("unenchanted_chance")));
            case "minecraft:killed_by_player" -> 0F;
            default -> null;
        };
    }

    /** The chance that at least one of {@code terms} holds, each drawn on its own; null when one cannot be read. */
    private static @Nullable Float anyOf(@Nullable JsonElement terms) {
        if (!(terms instanceof JsonArray list)) {
            return null;
        }
        float none = 1F;
        for (JsonElement term : list) {
            Float holds = condition(term);
            if (holds == null) {
                return null;
            }
            none *= 1F - holds;
        }
        return 1F - none;
    }

    private static @Nullable Float chance(@Nullable Float chance) {
        return chance == null ? null : Math.clamp(chance, 0F, 1F);
    }

    private static String string(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }
}
