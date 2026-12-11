package dev.silencebound.maxtech.farms.animal;

import dev.silencebound.maxtech.farms.lab.DropTiers;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.neoforged.neoforge.fluids.FluidStack;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * What one stall cycle of an animal yields (Farms PRD 5.3, owner 2026-12-10, P1 + P2): a roll of the animal's loot
 * table, as a gel vat rolls a mob's (a kill by a generic damage source with no killer, common drops only:
 * {@link DropTiers}), plus each product of the products data map ({@link AnimalProducts}) whose card the stall row
 * holds. A product with a container fills one empty per item when the row offers empties; without them it comes out as
 * its fluid, or is skipped when it has none (a stew needs its bowl). The animal is a roll entity that never joins the
 * level; its colour (a sheep's) picks the coloured item. Server thread.
 */
public final class AnimalYield {
    /** What became of one product in a cycle or a preview. */
    public enum Outcome {
        /** Made as its item, needing no container. */
        ITEM,
        /** Made as its item, filling empty containers. */
        FILLED,
        /** Made as its fluid, for want of empty containers. */
        FLUID,
        /** Skipped: the stall row lacks its card. */
        NO_CARD,
        /** Skipped: it needs an empty container and has no fluid to fall back on. */
        NO_CONTAINER
    }

    /** The empty containers a stall row offers its products. */
    @FunctionalInterface
    public interface Containers {
        /** None at all: every container product comes out as fluid or is skipped. */
        Containers NONE = (empty, count) -> 0;

        /**
         * Takes up to {@code count} of {@code empty} and returns how many it took; the caller makes as many filled
         * items. Runs inside the caller's transaction, if any.
         */
        int take(Item empty, int count);
    }

    /**
     * One cycle's yield, filled by {@link #roll}; kept by the caller and cleared by each roll, so a cycle allocates no
     * lists. Not thread safe.
     */
    public static final class Cycle {
        /** The loot table's drops, empty stacks left out. */
        public final ObjectArrayList<ItemStack> loot = new ObjectArrayList<>();
        /** The products made as items, filled ones included. */
        public final ObjectArrayList<ItemStack> products = new ObjectArrayList<>();
        /** The products made as fluid. */
        public final ObjectArrayList<FluidStack> fluids = new ObjectArrayList<>();
        /** The empty containers the products took, one stack per product. */
        public final ObjectArrayList<ItemStack> containersUsed = new ObjectArrayList<>();
        /** The products skipped this cycle, with the reason at the same index in {@link #skipReasons}. */
        public final ObjectArrayList<AnimalProducts.Product> skipped = new ObjectArrayList<>();
        /** Why each of {@link #skipped} was skipped: {@link Outcome#NO_CARD} or {@link Outcome#NO_CONTAINER}. */
        public final ObjectArrayList<Outcome> skipReasons = new ObjectArrayList<>();
        private final Consumer<ItemStack> collect = loot::add;

        /** Empties every list. */
        public void clear() {
            loot.clear();
            products.clear();
            fluids.clear();
            containersUsed.clear();
            skipped.clear();
            skipReasons.clear();
        }

        private void skip(AnimalProducts.Product product, Outcome reason) {
            skipped.add(product);
            skipReasons.add(reason);
        }
    }

    /**
     * One product as a cycle would make it now, for the stall's hologram and panel (H2). Immutable.
     *
     * @param icon
     *            the item it is made as (the filled item even when it comes out as fluid), count 1
     * @param fluid
     *            the fluid it comes out as, {@code amount} mB per product, or empty unless {@code outcome} is
     *            {@link Outcome#FLUID}
     * @param min
     *            the least count per cycle
     * @param max
     *            the greatest count per cycle
     * @param outcome
     *            how it is made, or why it is skipped
     */
    public record Preview(ItemStack icon, FluidStack fluid, int min, int max, Outcome outcome) {
        /** Whether the cycle makes it at all. */
        public boolean made() {
            return outcome != Outcome.NO_CARD && outcome != Outcome.NO_CONTAINER;
        }
    }

    private AnimalYield() {
    }

    /** A roll entity of {@code type} that never joins the level, or null when the type makes none. */
    public static @Nullable Entity rollEntity(ServerLevel level, EntityType<?> type) {
        return type.create(level);
    }

    /**
     * Rolls one cycle of {@code animal} into {@code out} (cleared first): its loot, then its products with the cards in
     * {@code cards}, filling the empties {@code containers} gives, counts from {@code random}.
     */
    public static void roll(ServerLevel level, Entity animal, Set<Item> cards, Containers containers,
            RandomSource random, Cycle out) {
        roll(level, animal, cards, containers, random, 1.0, out);
    }

    /**
     * {@link #roll(ServerLevel, Entity, Set, Containers, RandomSource, Cycle)} for a specimen whose rare loot chances
     * are {@code lucky} times as high (a Lucky specimen's {@code traits.luckyMultiplier}, 1 for none).
     */
    public static void roll(ServerLevel level, Entity animal, Set<Item> cards, Containers containers,
            RandomSource random, double lucky, Cycle out) {
        roll(level, animal, cards, containers, random, lucky, 0, out);
    }

    /**
     * {@link #roll(ServerLevel, Entity, Set, Containers, RandomSource, double, Cycle)} with a catalyst of
     * {@code catalystPercent} (0 for none) opening the loot's conditional drops; returns whether it opened any in the
     * table (whether the roll wears it).
     */
    public static boolean roll(ServerLevel level, Entity animal, Set<Item> cards, Containers containers,
            RandomSource random, double lucky, int catalystPercent, Cycle out) {
        return roll(level, animal, cards, containers, random, lucky, catalystPercent, null, out);
    }

    /**
     * {@link #roll(ServerLevel, Entity, Set, Containers, RandomSource, double, int, Cycle)} with the loot's biome
     * conditions seeing {@code climate}, a climate card's tag (null for none: they never hold).
     */
    public static boolean roll(ServerLevel level, Entity animal, Set<Item> cards, Containers containers,
            RandomSource random, double lucky, int catalystPercent, @Nullable TagKey<Biome> climate, Cycle out) {
        out.clear();
        boolean opened = rollLoot(level, animal, lucky, catalystPercent, climate, out);
        rollProducts(animal, cards, containers, random, out);
        return opened;
    }

    /** Whether {@code animal}'s loot has drops a catalyst opens ({@link DropTiers.Tables#opensWithCatalyst}). */
    public static boolean opensWithCatalyst(ServerLevel level, Entity animal) {
        if (!(animal instanceof LivingEntity living)) {
            return false;
        }
        ResourceKey<LootTable> key = living.getLootTable();
        return DropTiers.of(level, key, level.getServer().reloadableRegistries().getLootTable(key)).opensWithCatalyst();
    }

    /**
     * Adds one roll of {@code animal}'s loot table to {@code out}'s loot, as a gel vat rolls a mob's, its chances under
     * 10 % at {@code lucky} times (1 for a specimen that is not Lucky); a missing table rolls nothing.
     */
    public static void rollLoot(ServerLevel level, Entity animal, double lucky, Cycle out) {
        rollLoot(level, animal, lucky, 0, out);
    }

    /**
     * {@link #rollLoot(ServerLevel, Entity, double, Cycle)} with a catalyst of {@code catalystPercent} (0 for none);
     * returns whether the catalyst opened anything in the table.
     */
    public static boolean rollLoot(ServerLevel level, Entity animal, double lucky, int catalystPercent, Cycle out) {
        return rollLoot(level, animal, lucky, catalystPercent, null, out);
    }

    /**
     * {@link #rollLoot(ServerLevel, Entity, double, int, Cycle)} with the loot's biome conditions seeing
     * {@code climate} (null for none).
     */
    public static boolean rollLoot(ServerLevel level, Entity animal, double lucky, int catalystPercent,
            @Nullable TagKey<Biome> climate, Cycle out) {
        if (!(animal instanceof LivingEntity living)) {
            return false;
        }
        ResourceKey<LootTable> key = living.getLootTable();
        DropTiers.Tables tiers = DropTiers.of(level, key, level.getServer().reloadableRegistries().getLootTable(key));
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, animal)
                .withParameter(LootContextParams.ORIGIN, animal.position())
                .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                .create(LootContextParamSets.ENTITY);
        ObjectArrayList<ItemStack> loot = out.loot;
        int first = loot.size();
        tiers.table(level, 0, lucky, catalystPercent, climate).getRandomItems(params, out.collect);
        // Loot functions can leave a stack at 0 (a cow's leather); it is nothing.
        int kept = first;
        for (int i = first; i < loot.size(); i++) {
            ItemStack drop = loot.get(i);
            if (!drop.isEmpty()) {
                loot.set(kept++, drop);
            }
        }
        loot.size(kept);
        return catalystPercent > 0 && tiers.opensWithCatalyst();
    }

    /** Adds {@code animal}'s products for one cycle to {@code out}, without its loot and without clearing it. */
    public static void rollProducts(Entity animal, Set<Item> cards, Containers containers, RandomSource random,
            Cycle out) {
        List<AnimalProducts.Product> products = AnimalProducts.of(animal.getType());
        DyeColor colour = colourOf(animal);
        for (int i = 0; i < products.size(); i++) {
            AnimalProducts.Product product = products.get(i);
            Item card = product.card();
            if (card != null && !cards.contains(card)) {
                out.skip(product, Outcome.NO_CARD);
                continue;
            }
            int count = product.min()
                    + (product.max() > product.min() ? random.nextInt(product.max() - product.min() + 1) : 0);
            Item item = product.item(colour);
            Item container = product.container();
            if (container == null) {
                out.products.add(new ItemStack(item, count));
                continue;
            }
            int filled = Math.clamp(containers.take(container, count), 0, count);
            if (filled > 0) {
                out.products.add(new ItemStack(item, filled));
                out.containersUsed.add(new ItemStack(container, filled));
            }
            int rest = count - filled;
            if (rest == 0) {
                continue;
            }
            if (product.fluid() != null) {
                out.fluids.add(new FluidStack(product.fluid(), product.amount() * rest));
            } else {
                out.skip(product, Outcome.NO_CONTAINER);
            }
        }
    }

    /**
     * The products of {@code animal} as a cycle with {@code cards} would make them, in data map order: each with its
     * item, and how it comes out when {@code available} empties of its container are offered (any at all fills).
     */
    public static List<Preview> preview(Entity animal, Set<Item> cards, ToIntFunction<Item> available) {
        List<AnimalProducts.Product> products = AnimalProducts.of(animal.getType());
        if (products.isEmpty()) {
            return List.of();
        }
        DyeColor colour = colourOf(animal);
        List<Preview> out = new ArrayList<>(products.size());
        for (AnimalProducts.Product product : products) {
            ItemStack icon = new ItemStack(product.item(colour));
            Item card = product.card();
            Item container = product.container();
            Outcome outcome;
            FluidStack fluid = FluidStack.EMPTY;
            if (card != null && !cards.contains(card)) {
                outcome = Outcome.NO_CARD;
            } else if (container == null) {
                outcome = Outcome.ITEM;
            } else if (available.applyAsInt(container) > 0) {
                outcome = Outcome.FILLED;
            } else if (product.fluid() != null) {
                outcome = Outcome.FLUID;
                fluid = new FluidStack(product.fluid(), product.amount());
            } else {
                outcome = Outcome.NO_CONTAINER;
            }
            out.add(new Preview(icon, fluid, product.min(), product.max(), outcome));
        }
        return List.copyOf(out);
    }

    private static @Nullable DyeColor colourOf(Entity animal) {
        return animal instanceof Sheep sheep ? sheep.getColor() : null;
    }
}
