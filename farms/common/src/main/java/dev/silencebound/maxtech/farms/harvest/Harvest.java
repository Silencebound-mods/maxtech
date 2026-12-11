package dev.silencebound.maxtech.farms.harvest;

import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.lab.DropTiers;
import dev.silencebound.maxtech.farms.lab.SuccessCurve;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What one cycle of a crop or sapling plot yields ({@link Harvests#get}): a datapack table's drops, the crop block's
 * own loot at full growth, one whole grown tree, or nothing with the reason a screen shows ({@link #line}). Made once
 * per plant and data load and shared by every plot of that plant. {@link #roll} is the lab pass's part: a table or a
 * tree allocates only the stacks it hands out; a crop keeps its loot parameters per plot position, and vanilla's loot
 * table still allocates its context and result list on every roll. Server thread only.
 */
public final class Harvest {
    /** Most plot positions a crop keeps loot parameters for. */
    private static final int MAX_PARAMS = 4096;
    /** Where a harvest's drops come from. */
    public enum Source {
        /** A datapack harvest table ({@link HarvestTable}). */
        TABLE,
        /** The crop block's own loot table, rolled at its fully grown state each cycle. */
        CROP_LOOT,
        /** A tree grown once in a scratch level ({@link TreeGrowth}), its blocks' loot rolled. */
        TREE,
        /** Nothing is known; {@link #reason} says why. */
        UNSUPPORTED
    }

    /** Why a plant has no harvest. */
    public enum Reason {
        /** No block has the specimen's id, or it is air. */
        UNKNOWN_PLANT,
        /** The crop's loot table is empty or never drops anything without a tool. */
        NO_DROPS,
        /** The sapling's tree could not be found or grown in a scratch level. */
        NO_TREE;

        /** The lang key of the line a screen shows for a plot of such a plant. */
        public String translationKey() {
            return "harvest.maxtech_farms.unsupported." + name().toLowerCase(Locale.ROOT);
        }
    }

    private final ResourceLocation plant;
    private final Source source;
    private final @Nullable Reason reason;
    private final @Nullable HarvestTable table;
    /** The table's items by drop, null for a drop whose item is unknown. */
    private final @Nullable Item @Nullable [] tableItems;
    private final @Nullable BlockState lootState;
    private final @Nullable LootTable lootTable;
    /** A tree's pre-rolled yields; one is picked per cycle. */
    private final ItemStack[][] samples;
    /** A crop's loot parameters by plot position, for {@link #paramsLevel}; cleared when it grows past a cap. */
    private final Long2ObjectOpenHashMap<LootParams> params = new Long2ObjectOpenHashMap<>();
    private @Nullable ServerLevel paramsLevel;
    /** A crop's loot table as a Lucky specimen rolls it, made on first use for {@link #luckyMultiplier}. */
    private @Nullable LootTable luckyLoot;
    private double luckyMultiplier = Double.NaN;

    private Harvest(ResourceLocation plant, Source source, @Nullable Reason reason, @Nullable HarvestTable table,
            @Nullable BlockState lootState, @Nullable LootTable lootTable, ItemStack[][] samples) {
        this.plant = plant;
        this.source = source;
        this.reason = reason;
        this.table = table;
        this.lootState = lootState;
        this.lootTable = lootTable;
        this.samples = samples;
        if (table == null) {
            this.tableItems = null;
        } else {
            List<HarvestDrop> drops = table.drops();
            @Nullable
            Item[] items = new Item[drops.size()];
            for (int i = 0; i < items.length; i++) {
                items[i] = drops.get(i).resolve();
            }
            this.tableItems = items;
        }
    }

    static Harvest table(ResourceLocation plant, HarvestTable table) {
        return new Harvest(plant, Source.TABLE, null, table, null, null, new ItemStack[0][]);
    }

    static Harvest crop(ResourceLocation plant, BlockState grown, LootTable table) {
        return new Harvest(plant, Source.CROP_LOOT, null, null, grown, table, new ItemStack[0][]);
    }

    static Harvest tree(ResourceLocation plant, ItemStack[][] samples) {
        return new Harvest(plant, Source.TREE, null, null, null, null, samples);
    }

    static Harvest unsupported(ResourceLocation plant, Reason reason) {
        return new Harvest(plant, Source.UNSUPPORTED, reason, null, null, null, new ItemStack[0][]);
    }

    /** The plant's block id. */
    public ResourceLocation plant() {
        return plant;
    }

    /** Where the drops come from. */
    public Source source() {
        return source;
    }

    /** Whether a cycle can yield anything. */
    public boolean supported() {
        return source != Source.UNSUPPORTED;
    }

    /** Why the plant is not supported; empty when it is. */
    public Optional<Reason> reason() {
        return Optional.ofNullable(reason);
    }

    /** The line a screen shows for a plot of an unsupported plant; empty when it is supported. */
    public Optional<Component> line() {
        return reason == null ? Optional.empty() : Optional.of(Component.translatable(reason.translationKey()));
    }

    /**
     * A tree's pre-rolled yields, each one whole tree, for tests and tooltips; empty for other sources. The stacks are
     * the harvest's own: do not change them.
     */
    public List<List<ItemStack>> treeSamples() {
        List<List<ItemStack>> out = new java.util.ArrayList<>(samples.length);
        for (ItemStack[] sample : samples) {
            out.add(List.of(sample));
        }
        return out;
    }

    /**
     * Rolls one cycle's yield into {@code out}, each stack a fresh one the caller owns and never above its item's max
     * stack size (a tree's logs come as several stacks): a table's drops by their chance and count, a crop's loot table
     * at full growth as if broken by hand at {@code at}, or one of a tree's pre-rolled whole trees. An unsupported
     * harvest yields nothing.
     */
    public void roll(ServerLevel level, BlockPos at, RandomSource random, Consumer<ItemStack> out) {
        roll(level, at, random, 1.0, out);
    }

    /**
     * {@link #roll(ServerLevel, BlockPos, RandomSource, Consumer)} for a Lucky specimen: a table's drops and a crop's
     * loot chances under 10 % at {@code lucky} times (1 for none); a tree's pre-rolled yields stay as they are.
     */
    public void roll(ServerLevel level, BlockPos at, RandomSource random, double lucky, Consumer<ItemStack> out) {
        switch (source) {
            case TABLE -> rollTable(random, lucky, out);
            case CROP_LOOT -> rollCrop(level, at, random, lucky, out);
            case TREE -> {
                if (samples.length > 0) {
                    ItemStack[] sample = samples[samples.length == 1 ? 0 : random.nextInt(samples.length)];
                    for (ItemStack stack : sample) {
                        split(stack, stack.getCount(), out);
                    }
                }
            }
            case UNSUPPORTED -> {
            }
        }
    }

    private void rollTable(RandomSource random, double lucky, Consumer<ItemStack> out) {
        HarvestTable held = table;
        @Nullable
        Item[] items = tableItems;
        if (held == null || items == null) {
            return;
        }
        List<HarvestDrop> drops = held.drops();
        for (int i = 0; i < items.length; i++) {
            Item item = items[i];
            HarvestDrop drop = drops.get(i);
            int chance = CycleNumbers.luckyChance(drop.chance(), lucky);
            if (item == null || (chance < SuccessCurve.CERTAIN && random.nextInt(SuccessCurve.CERTAIN) >= chance)) {
                continue;
            }
            int spread = drop.max() - drop.min() + 1;
            int count = spread > 1 ? drop.min() + random.nextInt(spread) : drop.min();
            split(new ItemStack(item), count, out);
        }
    }

    /** Hands out {@code count} of {@code stack}'s item in stacks no larger than its max stack size. */
    private static void split(ItemStack stack, int count, Consumer<ItemStack> out) {
        int max = Math.max(1, stack.getMaxStackSize());
        int left = count;
        while (left > 0) {
            int part = Math.min(max, left);
            out.accept(stack.copyWithCount(part));
            left -= part;
        }
    }

    // The level is compared by identity: the parameters hold it.
    @SuppressWarnings("ReferenceEquality")
    private void rollCrop(ServerLevel level, BlockPos at, RandomSource random, double lucky, Consumer<ItemStack> out) {
        BlockState state = lootState;
        LootTable loot = lucky == 1.0 ? lootTable : luckyLoot(level, lucky);
        if (state == null || loot == null) {
            return;
        }
        if (paramsLevel != level || params.size() >= MAX_PARAMS) {
            params.clear();
            paramsLevel = level;
        }
        LootParams cached = params.get(at.asLong());
        if (cached == null) {
            cached = params(level, at, state);
            params.put(at.asLong(), cached);
        }
        for (ItemStack stack : loot.getRandomItems(cached, random)) {
            if (!stack.isEmpty()) {
                out.accept(stack);
            }
        }
    }

    /** The crop's loot table with its rare chances at {@code lucky} times, kept until the multiplier changes. */
    private @Nullable LootTable luckyLoot(ServerLevel level, double lucky) {
        LootTable loot = lootTable;
        if (loot == null) {
            return null;
        }
        LootTable made = luckyLoot;
        if (made == null || lucky != luckyMultiplier) {
            made = DropTiers.lucky(level, loot, lucky);
            luckyLoot = made;
            luckyMultiplier = lucky;
        }
        return made;
    }

    /** Loot parameters for {@code state} broken by hand at {@code at}, without a player. */
    static LootParams params(ServerLevel level, BlockPos at, BlockState state) {
        return new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(at))
                .withParameter(LootContextParams.TOOL, ItemStack.EMPTY)
                .withParameter(LootContextParams.BLOCK_STATE, state).create(LootContextParamSets.BLOCK);
    }
}
