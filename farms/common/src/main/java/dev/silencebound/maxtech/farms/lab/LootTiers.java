package dev.silencebound.maxtech.farms.lab;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/**
 * Splits a mob loot table, in its JSON form, into the drop tiers of Farms PRD 9, so a gel vat rolls the real table
 * (datapack overrides included) without a player:
 * <ul>
 * <li><b>Common</b> entries roll as if a player killed the mob: every {@code minecraft:killed_by_player} condition
 * holds. No killer, so no looting and no enchanted chance bonus.</li>
 * <li><b>Conditional</b> entries need something about the killer ({@code entity_properties} or {@code entity_scores} on
 * an entity other than {@code this}, or {@code damage_source_properties}), such as a creeper's discs that need a
 * skeleton's kill. Those conditions never hold, so these entries never drop without a catalyst; with one, each such
 * entry (or pool) rolls as if its killer conditions held, at the catalyst's chance ({@link #withCatalyst}).</li>
 * <li><b>Player-kill</b> entries are {@code minecraft:item} entries of a pool whose item is in
 * {@code maxtech_farms:player_kill_drops} (skulls and heads by default). They leave their pool and each gets one of its
 * own whose chance per kill is the vat's player-kill card bonus, replacing the entry's own chance and the
 * {@code killed_by_player} condition; without a card they do not roll. A tagged item inside a composite entry
 * (alternatives, group, sequence) cannot be taken out of it and never drops.</li>
 * </ul>
 * The killer and player conditions are replaced by constants ({@code all_of} or {@code any_of} with no terms), so the
 * logic around them ({@code inverted}, {@code any_of}) keeps its meaning and no random number is drawn for them; the
 * common pools come first, so their rolls draw the same random numbers with and without a card. Pure: no game state;
 * the caller decodes the result ({@link DropTiers}).
 */
public final class LootTiers {
    /** What a loot entry needs to drop in a gel vat. */
    public enum Tier {
        COMMON, CONDITIONAL, PLAYER_KILL
    }

    /** One entry's tier, for tests and the guide; {@code name} is the item or tag id, or the entry type. */
    public record Classified(String name, Tier tier) {
    }

    /**
     * A table split into tiers.
     *
     * @param common
     *            the table without its player-kill entries, conditions replaced
     * @param playerKill
     *            one pool per player-kill entry, without a chance condition yet ({@link #withPlayerKill})
     * @param entries
     *            every entry's tier, in the table's order
     * @param empty
     *            whether the table has no pools at all (a missing table is empty too), which is when the vat falls back
     *            to a virtual kill
     * @param boosted
     *            the common table as a catalyst rolls it: in each conditional entry or pool the killer conditions hold
     *            and a {@link #CATALYST} placeholder stands for the catalyst's chance ({@link #withCatalyst}); the
     *            common table itself when nothing is conditional
     * @param opens
     *            whether a catalyst opens anything in the table: it has a conditional entry or pool
     */
    public record Split(JsonObject common, List<JsonObject> playerKill, List<Classified> entries, boolean empty,
            JsonObject boosted, boolean opens) {
        /** A split without conditional entries, which a catalyst leaves as it is. */
        public Split(JsonObject common, List<JsonObject> playerKill, List<Classified> entries, boolean empty) {
            this(common, playerKill, entries, empty, common, false);
        }
    }

    /**
     * The condition type that stands for a catalyst's chance in {@link Split#boosted()}; {@link #withCatalyst} replaces
     * it, so it never reaches a decoded table.
     */
    public static final String CATALYST = "maxtech_farms:catalyst";

    private static final String CONDITION = "condition";
    private static final String CONDITIONS = "conditions";
    private static final String KILLED_BY_PLAYER = "minecraft:killed_by_player";
    private static final String LOCATION_CHECK = "minecraft:location_check";
    private static final String PREDICATE = "predicate";
    private static final String BIOMES = "biomes";
    /** The fields of an entity predicate that hold a location predicate. */
    private static final String[] ENTITY_LOCATIONS = {"location", "stepping_on"};
    /** Chances under this are rare drops, which Lucky raises. */
    private static final float LUCKY_BELOW = 0.1F;

    private LootTiers() {
    }

    /**
     * Splits {@code table} (a loot table's JSON, left unchanged); {@code playerKillItem} says whether an item id is in
     * the player-kill tag.
     */
    public static Split split(JsonObject table, Predicate<String> playerKillItem) {
        JsonObject common = table.deepCopy();
        List<JsonObject> playerKill = new ArrayList<>();
        List<Classified> entries = new ArrayList<>();
        JsonArray pools = common.has("pools") && common.get("pools").isJsonArray()
                ? common.getAsJsonArray("pools")
                : new JsonArray();
        boolean empty = pools.isEmpty();
        JsonArray kept = new JsonArray();
        JsonArray boostedPools = new JsonArray();
        boolean opens = false;
        for (JsonElement poolElement : pools) {
            if (!poolElement.isJsonObject()) {
                kept.add(poolElement);
                boostedPools.add(poolElement.deepCopy());
                continue;
            }
            JsonObject pool = poolElement.getAsJsonObject();
            boolean poolNeedsKiller = needsKiller(conditionsOf(pool));
            JsonArray poolEntries = pool.has("entries") && pool.get("entries").isJsonArray()
                    ? pool.getAsJsonArray("entries")
                    : new JsonArray();
            JsonArray left = new JsonArray();
            JsonArray boostedLeft = new JsonArray();
            for (JsonElement entryElement : poolEntries) {
                if (!entryElement.isJsonObject()) {
                    left.add(entryElement);
                    boostedLeft.add(entryElement.deepCopy());
                    continue;
                }
                JsonObject entry = entryElement.getAsJsonObject();
                boolean needsKiller = poolNeedsKiller || needsKiller(conditionsOf(entry));
                if (isTaggedItem(entry, playerKillItem) && !needsKiller) {
                    playerKill.add(playerKillPool(pool, entry));
                    entries.add(new Classified(nameOf(entry), Tier.PLAYER_KILL));
                    continue;
                }
                blockNestedPlayerKill(entry, playerKillItem, entries);
                entries.add(new Classified(nameOf(entry), needsKiller ? Tier.CONDITIONAL : Tier.COMMON));
                left.add(entry);
                if (needsKiller && !poolNeedsKiller) {
                    // The entry's own conditions ask about the killer: the catalyst's chance goes on the entry.
                    JsonObject boostedEntry = killersHold(entry).getAsJsonObject();
                    JsonArray conditions = conditionsOf(boostedEntry);
                    conditions.add(catalystPlaceholder());
                    boostedEntry.add(CONDITIONS, conditions);
                    boostedLeft.add(boostedEntry);
                    opens = true;
                } else {
                    boostedLeft.add(poolNeedsKiller ? killersHold(entry) : entry.deepCopy());
                }
            }
            if (left.isEmpty() && !poolEntries.isEmpty()) {
                // Its only entries were player-kill drops, which now have pools of their own.
                continue;
            }
            pool.add("entries", left);
            kept.add(pool);
            JsonObject boostedPool = pool.deepCopy();
            boostedPool.add("entries", boostedLeft);
            if (poolNeedsKiller) {
                // The pool's conditions ask about the killer: the catalyst's chance goes on the pool, once per roll.
                JsonArray conditions = killersHold(conditionsOf(pool)).getAsJsonArray();
                conditions.add(catalystPlaceholder());
                boostedPool.add(CONDITIONS, conditions);
                opens = true;
            }
            boostedPools.add(boostedPool);
        }
        JsonObject boostedTable = common.deepCopy();
        if (common.has("pools")) {
            common.add("pools", kept);
            boostedTable.add("pools", boostedPools);
        }
        JsonObject replaced = replaceConditions(common).getAsJsonObject();
        JsonObject boosted = opens ? replaceConditions(boostedTable).getAsJsonObject() : replaced;
        List<JsonObject> playerKillReplaced = new ArrayList<>(playerKill.size());
        for (JsonObject pool : playerKill) {
            playerKillReplaced.add(replaceConditions(pool).getAsJsonObject());
        }
        return new Split(replaced, List.copyOf(playerKillReplaced), List.copyOf(entries), empty, boosted, opens);
    }

    /**
     * The table a block with a catalyst of {@code catalystPercent} (0 to 100) rolls: {@link Split#boosted()}, each
     * conditional entry or pool rolling at that chance as if its killer conditions held (certainly at 100), with the
     * player-kill pools at {@code playerKillPercent} as {@link #withPlayerKill} adds them. Just {@link #withPlayerKill}
     * for 0 and for a table a catalyst does not open. A chance below 100 draws a random number per conditional entry or
     * pool, so the rolls after it differ from a roll without the catalyst.
     */
    public static JsonObject withCatalyst(Split split, int catalystPercent, int playerKillPercent) {
        if (catalystPercent <= 0 || !split.opens()) {
            return withPlayerKill(split, playerKillPercent);
        }
        JsonObject chance;
        if (catalystPercent >= 100) {
            chance = constant(true);
        } else {
            chance = new JsonObject();
            chance.addProperty(CONDITION, "minecraft:random_chance");
            chance.addProperty("chance", catalystPercent / 100.0F);
        }
        JsonObject table = withCatalyst(split.boosted(), chance).getAsJsonObject();
        return withPlayerKill(table, split.playerKill(), playerKillPercent);
    }

    /** A copy of {@code element} with each {@link #CATALYST} placeholder replaced by {@code chance}. */
    private static JsonElement withCatalyst(JsonElement element, JsonObject chance) {
        if (element.isJsonArray()) {
            JsonArray copy = new JsonArray();
            for (JsonElement item : element.getAsJsonArray()) {
                copy.add(withCatalyst(item, chance));
            }
            return copy;
        }
        if (!element.isJsonObject()) {
            return element.deepCopy();
        }
        if (CATALYST.equals(stringOf(element.getAsJsonObject(), CONDITION))) {
            return chance.deepCopy();
        }
        JsonObject copy = new JsonObject();
        for (var field : element.getAsJsonObject().entrySet()) {
            copy.add(field.getKey(), withCatalyst(field.getValue(), chance));
        }
        return copy;
    }

    private static JsonObject catalystPlaceholder() {
        JsonObject placeholder = new JsonObject();
        placeholder.addProperty(CONDITION, CATALYST);
        return placeholder;
    }

    /** A copy of {@code element} with every killer condition made true, as a catalyst has them hold. */
    private static JsonElement killersHold(JsonElement element) {
        if (element.isJsonArray()) {
            JsonArray copy = new JsonArray();
            for (JsonElement item : element.getAsJsonArray()) {
                copy.add(killersHold(item));
            }
            return copy;
        }
        if (!element.isJsonObject()) {
            return element.deepCopy();
        }
        JsonObject object = element.getAsJsonObject();
        if (isKillerCondition(object)) {
            return constant(true);
        }
        JsonObject copy = new JsonObject();
        for (var field : object.entrySet()) {
            copy.add(field.getKey(), killersHold(field.getValue()));
        }
        return copy;
    }

    /**
     * The common table with the player-kill pools appended, each rolling at {@code percent} per kill; just the common
     * table for 0.
     */
    public static JsonObject withPlayerKill(Split split, int percent) {
        return withPlayerKill(split.common(), split.playerKill(), percent);
    }

    private static JsonObject withPlayerKill(JsonObject base, List<JsonObject> playerKill, int percent) {
        JsonObject table = base.deepCopy();
        if (percent <= 0 || playerKill.isEmpty()) {
            return table;
        }
        JsonArray pools = table.has("pools") ? table.getAsJsonArray("pools") : new JsonArray();
        for (JsonObject source : playerKill) {
            JsonObject pool = source.deepCopy();
            JsonObject chance = new JsonObject();
            chance.addProperty(CONDITION, "minecraft:random_chance");
            chance.addProperty("chance", percent / 100.0F);
            JsonArray conditions = conditionsOf(pool);
            conditions.add(chance);
            pool.add(CONDITIONS, conditions);
            pools.add(pool);
        }
        table.add("pools", pools);
        return table;
    }

    /**
     * {@code split} as a Lucky specimen rolls it (Farms PRD 7.1): every {@code minecraft:random_chance} condition whose
     * constant chance is under 10 % at {@code multiplier} times it, and so the base chance ({@code unenchanted_chance})
     * of {@code minecraft:random_chance_with_enchanted_bonus}, which is the chance a roll without a killer uses.
     * Chances of 10 % or more, and ones that are not constants, are unchanged. The player-kill pools have no chance of
     * their own yet, so the card's chance ({@link #withPlayerKill}) stays as it is.
     */
    public static Split lucky(Split split, double multiplier) {
        List<JsonObject> playerKill = new ArrayList<>(split.playerKill().size());
        for (JsonObject pool : split.playerKill()) {
            playerKill.add(lucky(pool, multiplier).getAsJsonObject());
        }
        JsonObject common = lucky(split.common(), multiplier).getAsJsonObject();
        return new Split(common, List.copyOf(playerKill), split.entries(), split.empty(),
                split.opens() ? lucky(split.boosted(), multiplier).getAsJsonObject() : common, split.opens());
    }

    /** A copy of {@code element} with its rare chances raised, as {@link #lucky(Split, double)} describes. */
    public static JsonElement lucky(JsonElement element, double multiplier) {
        if (element.isJsonArray()) {
            JsonArray copy = new JsonArray();
            for (JsonElement item : element.getAsJsonArray()) {
                copy.add(lucky(item, multiplier));
            }
            return copy;
        }
        if (!element.isJsonObject()) {
            return element.deepCopy();
        }
        JsonObject copy = new JsonObject();
        for (var field : element.getAsJsonObject().entrySet()) {
            copy.add(field.getKey(), lucky(field.getValue(), multiplier));
        }
        String type = stringOf(copy, CONDITION);
        if ("minecraft:random_chance".equals(type)) {
            JsonElement chance = copy.get("chance");
            if (chance != null && chance.isJsonPrimitive() && chance.getAsJsonPrimitive().isNumber()) {
                copy.addProperty("chance", luckyChance(chance.getAsFloat(), multiplier));
            } else if (chance != null && chance.isJsonObject()
                    && "minecraft:constant".equals(stringOf(chance.getAsJsonObject(), "type"))
                    && chance.getAsJsonObject().has("value")) {
                JsonObject constant = chance.getAsJsonObject();
                constant.addProperty("value", luckyChance(constant.get("value").getAsFloat(), multiplier));
            }
        } else if ("minecraft:random_chance_with_enchanted_bonus".equals(type)) {
            JsonElement chance = copy.get("unenchanted_chance");
            if (chance != null && chance.isJsonPrimitive() && chance.getAsJsonPrimitive().isNumber()) {
                copy.addProperty("unenchanted_chance", luckyChance(chance.getAsFloat(), multiplier));
            }
        }
        return copy;
    }

    /** {@code chance} (0 to 1) times {@code multiplier} when under 10 %, at most 1; others unchanged. */
    static float luckyChance(float chance, double multiplier) {
        if (!(chance < LUCKY_BELOW)) {
            return chance;
        }
        return (float) Math.min(1.0, chance * multiplier);
    }

    /**
     * {@code split} as a block with a climate card rolls it (owner 2026-12-11, open choice 12a): each biome condition
     * holds when {@code matches} accepts its {@code biomes} (the JSON of a biome list or tag, which the card's biomes
     * meet) and never otherwise; a block without a card passes a {@code matches} that accepts nothing. A biome
     * condition is a {@code minecraft:location_check} whose predicate names biomes, or an {@code entity_properties} on
     * {@code this} whose {@code location} or {@code stepping_on} does; the rest of such a predicate (position, light,
     * block) is kept and still tested where the roll happens. Other conditions are unchanged.
     */
    public static Split withClimate(Split split, Predicate<JsonElement> matches) {
        List<JsonObject> playerKill = new ArrayList<>(split.playerKill().size());
        for (JsonObject pool : split.playerKill()) {
            playerKill.add(withClimate(pool, matches).getAsJsonObject());
        }
        JsonObject common = withClimate(split.common(), matches).getAsJsonObject();
        return new Split(common, List.copyOf(playerKill), split.entries(), split.empty(),
                split.opens() ? withClimate(split.boosted(), matches).getAsJsonObject() : common, split.opens());
    }

    /** Whether {@code split} has a biome condition anywhere ({@link #withClimate(Split, Predicate)}). */
    public static boolean hasBiomeCondition(Split split) {
        if (hasBiomeCondition(split.common()) || hasBiomeCondition(split.boosted())) {
            return true;
        }
        for (JsonObject pool : split.playerKill()) {
            if (hasBiomeCondition(pool)) {
                return true;
            }
        }
        return false;
    }

    /** Whether {@code element} has a biome condition anywhere. */
    static boolean hasBiomeCondition(JsonElement element) {
        if (element.isJsonArray()) {
            for (JsonElement item : element.getAsJsonArray()) {
                if (hasBiomeCondition(item)) {
                    return true;
                }
            }
            return false;
        }
        if (!element.isJsonObject()) {
            return false;
        }
        JsonObject object = element.getAsJsonObject();
        String type = stringOf(object, CONDITION);
        if (LOCATION_CHECK.equals(type) && namesBiomes(object.get(PREDICATE))) {
            return true;
        }
        if (isEntityOnThis(object, type) && object.get(PREDICATE) instanceof JsonObject predicate) {
            for (String field : ENTITY_LOCATIONS) {
                if (namesBiomes(predicate.get(field))) {
                    return true;
                }
            }
        }
        for (var field : object.entrySet()) {
            if (hasBiomeCondition(field.getValue())) {
                return true;
            }
        }
        return false;
    }

    /** A copy of {@code element} with its biome conditions decided by {@code matches}. */
    private static JsonElement withClimate(JsonElement element, Predicate<JsonElement> matches) {
        if (element.isJsonArray()) {
            JsonArray copy = new JsonArray();
            for (JsonElement item : element.getAsJsonArray()) {
                copy.add(withClimate(item, matches));
            }
            return copy;
        }
        if (!element.isJsonObject()) {
            return element.deepCopy();
        }
        JsonObject object = element.getAsJsonObject();
        String type = stringOf(object, CONDITION);
        if (LOCATION_CHECK.equals(type) && object.get(PREDICATE) instanceof JsonObject predicate
                && predicate.has(BIOMES)) {
            if (!matches.test(predicate.get(BIOMES))) {
                return constant(false);
            }
            JsonObject rest = predicate.deepCopy();
            rest.remove(BIOMES);
            if (rest.isEmpty()) {
                return constant(true);
            }
            JsonObject copy = object.deepCopy();
            copy.add(PREDICATE, rest);
            return copy;
        }
        if (isEntityOnThis(object, type) && object.get(PREDICATE) instanceof JsonObject predicate) {
            JsonObject rest = predicate.deepCopy();
            boolean named = false;
            for (String field : ENTITY_LOCATIONS) {
                if (!(rest.get(field) instanceof JsonObject location) || !location.has(BIOMES)) {
                    continue;
                }
                named = true;
                if (!matches.test(location.get(BIOMES))) {
                    return constant(false);
                }
                location.remove(BIOMES);
                if (location.isEmpty()) {
                    rest.remove(field);
                }
            }
            if (named) {
                JsonObject copy = object.deepCopy();
                copy.add(PREDICATE, rest);
                return copy;
            }
        }
        JsonObject copy = new JsonObject();
        for (var field : object.entrySet()) {
            copy.add(field.getKey(), withClimate(field.getValue(), matches));
        }
        return copy;
    }

    private static boolean isEntityOnThis(JsonObject condition, String type) {
        return "minecraft:entity_properties".equals(type) && "this".equals(stringOf(condition, "entity"));
    }

    private static boolean namesBiomes(@Nullable JsonElement predicate) {
        return predicate instanceof JsonObject object && object.has(BIOMES);
    }

    /**
     * A pool of its own for a player-kill entry: one roll, the source pool's functions and its conditions without the
     * player and chance conditions, the entry without its own chance.
     */
    private static JsonObject playerKillPool(JsonObject source, JsonObject entry) {
        JsonObject pool = new JsonObject();
        pool.addProperty("rolls", 1.0F);
        pool.addProperty("bonus_rolls", 0.0F);
        JsonArray conditions = withoutChance(conditionsOf(source));
        if (!conditions.isEmpty()) {
            pool.add(CONDITIONS, conditions);
        }
        if (source.has("functions")) {
            pool.add("functions", source.get("functions").deepCopy());
        }
        JsonObject single = entry.deepCopy();
        JsonArray own = withoutChance(conditionsOf(single));
        if (own.isEmpty()) {
            single.remove(CONDITIONS);
        } else {
            single.add(CONDITIONS, own);
        }
        single.remove("weight");
        JsonArray entries = new JsonArray();
        entries.add(single);
        pool.add("entries", entries);
        return pool;
    }

    /** {@code conditions} without the player and chance conditions at its top level, which the card replaces. */
    private static JsonArray withoutChance(JsonArray conditions) {
        JsonArray kept = new JsonArray();
        for (JsonElement condition : conditions) {
            String type = typeOf(condition);
            if (!KILLED_BY_PLAYER.equals(type) && !"minecraft:random_chance".equals(type)
                    && !"minecraft:random_chance_with_enchanted_bonus".equals(type)) {
                kept.add(condition.deepCopy());
            }
        }
        return kept;
    }

    /** Blocks tagged items inside {@code entry}'s children, which cannot be split out, and classifies them. */
    private static void blockNestedPlayerKill(JsonObject entry, Predicate<String> playerKillItem,
            List<Classified> entries) {
        if (!entry.has("children") || !entry.get("children").isJsonArray()) {
            return;
        }
        for (JsonElement child : entry.getAsJsonArray("children")) {
            if (!child.isJsonObject()) {
                continue;
            }
            JsonObject childEntry = child.getAsJsonObject();
            if (isTaggedItem(childEntry, playerKillItem)) {
                JsonArray conditions = conditionsOf(childEntry);
                conditions.add(constant(false));
                childEntry.add(CONDITIONS, conditions);
                entries.add(new Classified(nameOf(childEntry), Tier.CONDITIONAL));
            }
            blockNestedPlayerKill(childEntry, playerKillItem, entries);
        }
    }

    private static boolean isTaggedItem(JsonObject entry, Predicate<String> playerKillItem) {
        return "minecraft:item".equals(stringOf(entry, "type")) && entry.has("name")
                && playerKillItem.test(stringOf(entry, "name"));
    }

    /**
     * Whether {@code conditions} (all of which must hold) can only hold with a killer: one of them, or a term every
     * path through it needs, asks about the killer.
     */
    static boolean needsKiller(JsonArray conditions) {
        for (JsonElement condition : conditions) {
            if (needsKiller(condition)) {
                return true;
            }
        }
        return false;
    }

    private static boolean needsKiller(JsonElement condition) {
        if (!condition.isJsonObject()) {
            return false;
        }
        JsonObject object = condition.getAsJsonObject();
        if (isKillerCondition(object)) {
            return true;
        }
        String type = stringOf(object, CONDITION);
        if ("minecraft:all_of".equals(type)) {
            return needsKiller(termsOf(object));
        }
        if ("minecraft:any_of".equals(type)) {
            JsonArray terms = termsOf(object);
            for (JsonElement term : terms) {
                if (!needsKiller(term)) {
                    return false;
                }
            }
            return !terms.isEmpty();
        }
        return false;
    }

    /** A copy of {@code element} with the player conditions made true and the killer conditions false, everywhere. */
    private static JsonElement replaceConditions(JsonElement element) {
        if (element.isJsonArray()) {
            JsonArray copy = new JsonArray();
            for (JsonElement item : element.getAsJsonArray()) {
                copy.add(replaceConditions(item));
            }
            return copy;
        }
        if (!element.isJsonObject()) {
            return element.deepCopy();
        }
        JsonObject object = element.getAsJsonObject();
        if (KILLED_BY_PLAYER.equals(stringOf(object, CONDITION))) {
            return constant(true);
        }
        if (isKillerCondition(object)) {
            return constant(false);
        }
        JsonObject copy = new JsonObject();
        for (var field : object.entrySet()) {
            copy.add(field.getKey(), replaceConditions(field.getValue()));
        }
        return copy;
    }

    /**
     * Whether {@code condition} asks about the killer or the damage source, which a vat roll never has, or names a
     * predicate that could.
     */
    private static boolean isKillerCondition(JsonObject condition) {
        String type = stringOf(condition, CONDITION);
        if ("minecraft:damage_source_properties".equals(type)) {
            return true;
        }
        if ("minecraft:reference".equals(type)) {
            // A predicate by name is not resolved here; it may ask about the killer, so it counts as one (fail safe).
            return true;
        }
        if ("minecraft:entity_properties".equals(type) || "minecraft:entity_scores".equals(type)) {
            return !"this".equals(stringOf(condition, "entity"));
        }
        return false;
    }

    /** A condition that always holds ({@code all_of} with no terms) or never ({@code any_of} with none). */
    private static JsonObject constant(boolean holds) {
        JsonObject condition = new JsonObject();
        condition.addProperty(CONDITION, holds ? "minecraft:all_of" : "minecraft:any_of");
        condition.add("terms", new JsonArray());
        return condition;
    }

    private static JsonArray conditionsOf(JsonObject object) {
        return object.has(CONDITIONS) && object.get(CONDITIONS).isJsonArray()
                ? object.getAsJsonArray(CONDITIONS).deepCopy()
                : new JsonArray();
    }

    private static JsonArray termsOf(JsonObject condition) {
        return condition.has("terms") && condition.get("terms").isJsonArray()
                ? condition.getAsJsonArray("terms")
                : new JsonArray();
    }

    private static String typeOf(JsonElement condition) {
        return condition.isJsonObject() ? stringOf(condition.getAsJsonObject(), CONDITION) : "";
    }

    private static String nameOf(JsonObject entry) {
        String name = stringOf(entry, "name");
        return name.isEmpty() ? stringOf(entry, "type") : name;
    }

    private static String stringOf(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }
}
