package dev.silencebound.maxtech.farms.stall;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.farms.animal.AnimalYield.Outcome;
import dev.silencebound.maxtech.farms.rack.RackPanel;
import dev.silencebound.maxtech.farms.rack.RackScan;
import dev.silencebound.maxtech.farms.vat.VatPanelLines.Kind;
import dev.silencebound.maxtech.farms.vat.VatPanelLines.Line;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** The stall row's hologram panel and its lines: counts, markers, products, round trip and a damaged tag. */
// The panel's tag holds statuses and outcomes as their indexes.
@SuppressWarnings("EnumOrdinal")
final class StallPanelTest {
    private static final long A = BlockPos.asLong(1, 4, 1);
    private static final long B = BlockPos.asLong(2, 4, 1);
    private static final long C = BlockPos.asLong(3, 4, 1);
    private static final long D = BlockPos.asLong(4, 4, 1);

    private static byte[] statuses(StallStatus... values) {
        byte[] out = new byte[values.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) values[i].ordinal();
        }
        return out;
    }

    /**
     * Four stalls: a running cow (cycle 400, phase 100) with milk made as fluid and wool-less beef skipped for want of
     * its card, a stall with a full tank, an idle one and an empty one.
     */
    private static CompoundTag tag() {
        CompoundTag tag = new CompoundTag();
        tag.putString("result", RackScan.Result.FORMED.name());
        tag.putLongArray("pos", new long[]{A, B, C, D});
        tag.putLongArray("phase", new long[]{100, -1, -1, -1});
        tag.putIntArray("cycle", new int[]{400, 400, 400, 0});
        tag.putByteArray("status",
                statuses(StallStatus.RUNNING, StallStatus.TANK_FULL, StallStatus.NEEDS_ENRICHED, StallStatus.EMPTY));
        tag.putIntArray("animal", new int[]{0, 0, 1, -1});
        ListTag animals = new ListTag();
        animals.add(StringTag.valueOf("minecraft:cow"));
        animals.add(StringTag.valueOf("minecraft:sheep"));
        tag.put("animals", animals);
        // Stall 0: milk bucket as fluid, then a skipped bowl stew; stall 1: milk made as an item; stalls 2, 3: none.
        tag.putIntArray("first", new int[]{0, 2, 3, 3, 3});
        tag.putIntArray("products", new int[]{0 << 3 | Outcome.FLUID.ordinal(), 1 << 3 | Outcome.NO_CARD.ordinal(),
                0 << 3 | Outcome.FILLED.ordinal()});
        ListTag items = new ListTag();
        items.add(StringTag.valueOf("minecraft:milk_bucket"));
        items.add(StringTag.valueOf("minecraft:mushroom_stew"));
        tag.put("items", items);
        return tag;
    }

    @Test
    void countsStallsByState() {
        StallPanel panel = StallPanel.read(tag());
        assertTrue(panel.formed());
        assertEquals(4, panel.plots().count());
        assertEquals(1, panel.running());
        assertEquals(1, panel.full());
        assertEquals(1, panel.idle());
        assertEquals(1, panel.empty());
    }

    @Test
    void markersOnlyForStallsNeedingAttention() {
        StallPanel panel = StallPanel.read(tag());
        assertEquals(RackPanel.Marker.NONE, panel.marker(0));
        assertEquals(RackPanel.Marker.FULL, panel.marker(1));
        assertEquals(RackPanel.Marker.IDLE, panel.marker(2));
        assertEquals(RackPanel.Marker.NONE, panel.marker(3));
    }

    @Test
    void readsProductsPerStall() {
        StallPanel panel = StallPanel.read(tag());
        assertEquals(2, panel.productCount(0));
        assertEquals(ResourceLocation.parse("minecraft:milk_bucket"), panel.productItem(0, 0));
        assertEquals(Outcome.FLUID, panel.productOutcome(0, 0));
        assertEquals(ResourceLocation.parse("minecraft:mushroom_stew"), panel.productItem(0, 1));
        assertEquals(Outcome.NO_CARD, panel.productOutcome(0, 1));
        assertEquals(1, panel.productCount(1));
        assertEquals(Outcome.FILLED, panel.productOutcome(1, 0));
        assertEquals(0, panel.productCount(2));
        assertEquals(ResourceLocation.parse("minecraft:cow"), panel.animal(0));
        assertNull(panel.animal(3));
    }

    @Test
    void progressFollowsThePhase() {
        StallPanel panel = StallPanel.read(tag());
        assertEquals(0.5F, panel.plots().progress(0, 300, 0F), 0.001F);
        assertEquals(0F, panel.plots().progress(1, 300, 0F));
        assertEquals(10, panel.plots().nextHarvestTicks(90));
    }

    @Test
    void runningStallLinesShowBarAndProductIcons() {
        StallPanel panel = StallPanel.read(tag());
        List<Line> lines = StallPanelLines.stall(panel, 0, Component.literal("Cow"), id -> Component.literal("Stew"));
        assertEquals(List.of(Kind.TITLE, Kind.STATUS, Kind.PROGRESS, Kind.ICONS, Kind.STATUS),
                lines.stream().map(Line::kind).toList());
        assertEquals(1, StallPanelLines.made(panel, 0));
    }

    @Test
    void missingCardShowsTheProductSkippedWithItsReason() {
        StallPanel panel = StallPanel.read(tag());
        List<Line> lines = StallPanelLines.stall(panel, 0, Component.literal("Cow"), id -> Component.literal("Stew"));
        Line skipped = lines.get(lines.size() - 1);
        TranslatableContents text = (TranslatableContents) skipped.text().getContents();
        assertEquals(StallPanelLines.NO_CARD_KEY, text.getKey());
        assertEquals("Stew", ((Component) text.getArgs()[0]).getString());
        assertEquals(1, StallPanelLines.made(panel, 0), "the skipped product has no icon");
    }

    @Test
    void stallWithOnlySkippedProductsHasNoIconRow() {
        CompoundTag tag = tag();
        tag.putIntArray("first", new int[]{0, 0, 1, 1, 1});
        tag.putIntArray("products", new int[]{1 << 3 | Outcome.NO_CARD.ordinal()});
        StallPanel panel = StallPanel.read(tag);
        List<Line> lines = StallPanelLines.stall(panel, 1, Component.literal("Cow"), id -> Component.literal("Stew"));
        assertFalse(lines.stream().anyMatch(line -> line.kind() == Kind.ICONS));
        assertEquals(0, StallPanelLines.made(panel, 1));
    }

    @Test
    void fullStallLinesCarryTheStatusOnly() {
        StallPanel panel = StallPanel.read(tag());
        List<Line> lines = StallPanelLines.stall(panel, 3, Component.literal("Cow"), id -> Component.empty());
        assertEquals(List.of(Kind.TITLE, Kind.STATUS), lines.stream().map(Line::kind).toList());
    }

    @Test
    void summaryCountsAndNamesTheNextCycle() {
        StallPanel panel = StallPanel.read(tag());
        List<Line> lines = StallPanelLines.summary(panel, 7);
        assertEquals(4, lines.size());
        assertTrue(lines.get(3).text().getString().contains(StallPanelLines.NEXT_KEY));
        assertEquals(3, StallPanelLines.summary(panel, -1).size());
    }

    @Test
    void roundTrips() {
        StallPanel panel = StallPanel.read(tag());
        CompoundTag written = new CompoundTag();
        panel.write(written);
        assertEquals(panel, StallPanel.read(written));
    }

    @Test
    void equalOnlyWhenEverythingMatches() {
        CompoundTag changed = tag();
        changed.putIntArray("products",
                new int[]{Outcome.ITEM.ordinal(), 1 << 3 | Outcome.NO_CARD.ordinal(), Outcome.FILLED.ordinal()});
        assertEquals(StallPanel.read(tag()), StallPanel.read(tag()));
        assertFalse(StallPanel.read(tag()).equals(StallPanel.read(changed)));
    }

    @Test
    void damagedTagReadsAsEmpty() {
        CompoundTag shortArrays = tag();
        shortArrays.putByteArray("status", new byte[]{1});
        assertEquals(StallPanel.EMPTY, StallPanel.read(shortArrays));
        CompoundTag badStatus = tag();
        badStatus.putByteArray("status", new byte[]{99, 0, 0, 0});
        assertEquals(StallPanel.EMPTY, StallPanel.read(badStatus));
        CompoundTag badOffsets = tag();
        badOffsets.putIntArray("first", new int[]{0, 5, 3, 3, 3});
        assertEquals(StallPanel.EMPTY, StallPanel.read(badOffsets));
        CompoundTag badItem = tag();
        badItem.putIntArray("products", new int[]{9 << 3, 0, 0});
        assertEquals(StallPanel.EMPTY, StallPanel.read(badItem));
        assertEquals(0, StallPanel.EMPTY.plots().count());
    }
}
