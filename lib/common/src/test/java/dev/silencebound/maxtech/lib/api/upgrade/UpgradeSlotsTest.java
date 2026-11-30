package dev.silencebound.maxtech.lib.api.upgrade;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** Slot groups read through a card source, so no items or registries are needed. */
class UpgradeSlotsTest {
    /** Speed percent per tier, changed by the config reload test. */
    private static final long[] SPEED = {150, 250, 500};

    private static final UpgradeKind SPEED_KIND = kind("speed", 3).bonusAbove(100).value(tier -> SPEED[tier - 1])
            .build();
    private static final UpgradeKind BATCH_KIND = kind("batch", 4).sum(1).cap(20).value(tier -> 1L << tier).build();
    private static final UpgradeKind OTHER_KIND = kind("other", 1).sum(0).value(tier -> 5).build();

    private final @Nullable UpgradeCard[] slots = new UpgradeCard[4];
    private final AtomicInteger generation = new AtomicInteger();

    private static UpgradeKind.Builder kind(String name, int tiers) {
        return UpgradeKind.builder(ResourceLocation.fromNamespaceAndPath("test", name), tiers)
                .describe(value -> Component.literal(name + " " + value));
    }

    private static UpgradeCard card(UpgradeKind kind, int tier) {
        return new UpgradeCard() {
            @Override
            public UpgradeKind upgradeKind() {
                return kind;
            }

            @Override
            public int upgradeTier() {
                return tier;
            }
        };
    }

    private UpgradeSlots group() {
        return UpgradeSlots.spec(slots.length).accept(SPEED_KIND).accept(BATCH_KIND, 3).reloadsWith(generation::get)
                .build().over(this::cardAt);
    }

    private @Nullable UpgradeCard cardAt(int slot) {
        return slots[slot];
    }

    @Test
    void emptySlotsGiveTheNeutralValues() {
        UpgradeSlots group = group();
        assertEquals(100, group.total(SPEED_KIND));
        assertEquals(1, group.total(BATCH_KIND));
        assertEquals(0, group.cards(SPEED_KIND));
    }

    @Test
    void cardsOfEachKindAddUpApart() {
        slots[0] = card(SPEED_KIND, 2);
        slots[1] = card(BATCH_KIND, 2);
        slots[3] = card(SPEED_KIND, 2);
        UpgradeSlots group = group();
        assertEquals(400, group.total(SPEED_KIND), "two 250 % cards");
        assertEquals(4, group.total(BATCH_KIND), "one batch of 4");
        assertEquals(2, group.cards(SPEED_KIND));
    }

    @Test
    void totalsStopAtTheCap() {
        slots[0] = card(BATCH_KIND, 3);
        slots[1] = card(BATCH_KIND, 3);
        slots[2] = card(BATCH_KIND, 3);
        assertEquals(20, group().total(BATCH_KIND), "3 x 8 capped at 20");
    }

    @Test
    void cardsTheSpecDoesNotTakeCountNothing() {
        slots[0] = card(BATCH_KIND, 4);
        slots[1] = card(OTHER_KIND, 1);
        UpgradeSlots group = group();
        assertEquals(1, group.total(BATCH_KIND), "batch is accepted up to tier 3");
        assertEquals(0, group.cards(BATCH_KIND));
        assertThrows(IllegalArgumentException.class, () -> group.total(OTHER_KIND));
    }

    @Test
    void aSlotChangeCountsAfterInvalidate() {
        UpgradeSlots group = group();
        assertEquals(100, group.total(SPEED_KIND));
        slots[2] = card(SPEED_KIND, 3);
        assertEquals(100, group.total(SPEED_KIND), "cached until invalidated");
        group.invalidate();
        assertEquals(500, group.total(SPEED_KIND));
        slots[2] = null;
        group.invalidate();
        assertEquals(100, group.total(SPEED_KIND), "the card left");
    }

    @Test
    void aConfigReloadSumsAgain() {
        slots[0] = card(SPEED_KIND, 1);
        UpgradeSlots group = group();
        try {
            assertEquals(150, group.total(SPEED_KIND));
            SPEED[0] = 300;
            assertEquals(150, group.total(SPEED_KIND), "cached until the generation changes");
            generation.incrementAndGet();
            assertEquals(300, group.total(SPEED_KIND), "summed again after the reload");
        } finally {
            SPEED[0] = 150;
        }
    }
}
