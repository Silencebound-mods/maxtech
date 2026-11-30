package dev.silencebound.maxtech.lib.api.upgrade;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class UpgradeKindTest {
    private static final long[] SPEED = {150, 250, 500, 1000, 2000};
    private static final long[] KILLS = {2, 4, 8, 16};

    private static final UpgradeKind SPEED_KIND = kind("speed", SPEED.length).bonusAbove(100)
            .value(tier -> SPEED[tier - 1]).build();
    private static final UpgradeKind BATCH_KIND = kind("batch", KILLS.length).sum(1).cap(1024)
            .value(tier -> KILLS[tier - 1]).build();
    private static final UpgradeKind CHANCE_KIND = kind("chance", 1).sum(0).cap(10).value(tier -> 2).build();

    private static UpgradeKind.Builder kind(String name, int tiers) {
        return UpgradeKind.builder(ResourceLocation.fromNamespaceAndPath("test", name), tiers)
                .describe(value -> Component.literal(name + " " + value));
    }

    @Test
    void noCardIsTheNeutralValue() {
        assertEquals(100, SPEED_KIND.totalOf());
        assertEquals(1, BATCH_KIND.totalOf());
        assertEquals(0, CHANCE_KIND.totalOf());
        assertEquals(100, SPEED_KIND.total(0, 0), "empty slots");
        assertEquals(0, SPEED_KIND.contribution(250, 0), "no cards add nothing");
    }

    @Test
    void bonusCardsAddTheirValueAboveNeutral() {
        assertEquals(250, SPEED_KIND.totalOf(SPEED_KIND.value(2)), "one speed II");
        assertEquals(400, SPEED_KIND.totalOf(250, 250), "two 250 % cards");
        // 100 + 50 + 400 + 1900.
        assertEquals(2450, SPEED_KIND.totalOf(150, 500, 2000));
        assertEquals(100, SPEED_KIND.totalOf(80), "a card below neutral adds nothing");
        assertEquals(400, SPEED_KIND.total(SPEED_KIND.contribution(250, 2), 2), "a stack of two");
    }

    @Test
    void sumCardsAddTheirValues() {
        assertEquals(8, BATCH_KIND.totalOf(4, 4), "batch x4 + x4");
        assertEquals(26, BATCH_KIND.totalOf(2, 8, 16));
        assertEquals(2, BATCH_KIND.totalOf(0, 0), "each card counts at least neutral");
        assertEquals(8, CHANCE_KIND.totalOf(2, 2, 2, 2));
    }

    @Test
    void totalsStopAtTheCap() {
        assertEquals(1024, BATCH_KIND.totalOf(1000, 1000), "kills cap");
        assertEquals(10, CHANCE_KIND.totalOf(5, 5, 5), "player-kill cap");
        assertEquals(Long.MAX_VALUE, SPEED_KIND.totalOf(Long.MAX_VALUE, Long.MAX_VALUE), "saturates");
        assertEquals(Long.MAX_VALUE, SPEED_KIND.contribution(Long.MAX_VALUE, 3), "saturates");
    }

    @Test
    void tiersAreClampedAndDescribed() {
        assertEquals(150, SPEED_KIND.value(0));
        assertEquals(2000, SPEED_KIND.value(9));
        assertEquals("speed 400", SPEED_KIND.describe(400).getString());
        assertThrows(IllegalArgumentException.class,
                () -> UpgradeKind.builder(ResourceLocation.fromNamespaceAndPath("test", "none"), 0));
        assertThrows(IllegalStateException.class,
                () -> UpgradeKind.builder(ResourceLocation.fromNamespaceAndPath("test", "none"), 1).build());
    }
}
