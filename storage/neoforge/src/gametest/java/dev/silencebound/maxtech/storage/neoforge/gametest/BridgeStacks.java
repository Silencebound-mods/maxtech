package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.StorageContents;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import it.unimi.dsi.fastutil.ints.Int2LongMap;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.material.Fluids;

/**
 * Stacks with data components for the bridge GameTests ({@code ae2_*}, {@code rs_*}): the bridges turn Storage's keys
 * into the foreign mod's and back, and these prove that the components survive. Vanilla only, so it loads without AE2
 * or RS.
 */
final class BridgeStacks {
    /** More than {@link Integer#MAX_VALUE}, for the amounts a bridge reads. */
    static final long LARGE = 3_000_000_000L;

    private BridgeStacks() {
    }

    /** A renamed diamond sword with Sharpness III. */
    static ItemStack sword(GameTestHelper helper) {
        ItemStack stack = new ItemStack(Items.DIAMOND_SWORD);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Bridge blade"));
        stack.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.SHARPNESS), 3);
        return stack;
    }

    /** A written book with a title, an author and one page. */
    static ItemStack book() {
        ItemStack stack = new ItemStack(Items.WRITTEN_BOOK);
        stack.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Bridges"),
                "MaxTech", 0, List.of(Filterable.passThrough(Component.literal("Read-through views."))), true));
        return stack;
    }

    /** A potion of swiftness. */
    static ItemStack potion() {
        return PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS);
    }

    /** The stacks above, in this order. */
    static List<ItemStack> all(GameTestHelper helper) {
        return List.of(sword(helper), book(), potion());
    }

    /** Water with a custom name, as fluids carry components too. */
    static FluidKey namedWater() {
        return FluidKey.of(Fluids.WATER, DataComponentPatch.builder()
                .set(DataComponents.CUSTOM_NAME, Component.literal("Bridge water")).build());
    }

    /**
     * Asserts that {@code contents} holds exactly {@code amount} of {@code expected}'s item, all of it under one key
     * whose stack is {@code expected} with every component: the key the network built from the foreign one, found by
     * walking the totals rather than by asking for {@code expected}'s own key.
     */
    static void assertHolds(GameTestHelper helper, StorageContents contents, ItemStack expected, long amount,
            String what) {
        StoredKey<?> found = null;
        long total = 0;
        for (Int2LongMap.Entry entry : contents.snapshot().totals().int2LongEntrySet()) {
            if (entry.getLongValue() > 0
                    && contents.storedKey(entry.getIntKey()).map(StoredKey::key).orElse(null) instanceof ItemKey item
                    && item.item().equals(expected.getItem())) {
                helper.assertTrue(found == null, what + ": more than one key for " + expected.getItem());
                found = StorageKeys.of(item);
                total += entry.getLongValue();
            }
        }
        helper.assertTrue(
                found != null && found.key() instanceof ItemKey item
                        && ItemStack.isSameItemSameComponents(item.toStack(1), expected),
                what + ": the network holds " + found + ", not " + expected + " with " + expected.getComponentsPatch());
        helper.assertValueEqual(total, amount, what + ": amount");
    }

    /** As {@link #assertHolds} for a fluid key. */
    static void assertHolds(GameTestHelper helper, StorageContents contents, FluidKey expected, long amount,
            String what) {
        StoredKey<?> found = null;
        long total = 0;
        for (Int2LongMap.Entry entry : contents.snapshot().totals().int2LongEntrySet()) {
            if (entry.getLongValue() > 0
                    && contents.storedKey(entry.getIntKey()).map(StoredKey::key).orElse(null) instanceof FluidKey fluid
                    && fluid.fluid().equals(expected.fluid())) {
                helper.assertTrue(found == null, what + ": more than one key for " + expected.fluid());
                found = StorageKeys.of(fluid);
                total += entry.getLongValue();
            }
        }
        helper.assertTrue(Objects.equals(StorageKeys.of(expected), found),
                what + ": the network holds " + found + ", not " + expected);
        helper.assertValueEqual(total, amount, what + ": amount");
    }
}
