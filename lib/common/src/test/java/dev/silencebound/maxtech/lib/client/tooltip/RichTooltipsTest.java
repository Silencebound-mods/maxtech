package dev.silencebound.maxtech.lib.client.tooltip;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.datafixers.util.Either;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.api.text.TooltipBar;
import dev.silencebound.maxtech.lib.api.text.TooltipDetail;
import dev.silencebound.maxtech.lib.api.text.TooltipIcon;
import dev.silencebound.maxtech.lib.api.text.TooltipLayout;
import dev.silencebound.maxtech.lib.api.text.TooltipPortrait;
import dev.silencebound.maxtech.lib.api.text.Tooltips;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;

class RichTooltipsTest {
    private static final Component NAME = Component.literal("Cell");
    private static final Component OTHER = Component.literal("other mod");

    @Test
    void replacesExactlyTheBuildersRun() {
        Component used = Component.literal("used");
        Component kinds = Component.literal("kinds");
        Component parts = Component.literal("parts");
        TooltipLayout layout = Tooltips.builder(AccentTheme.LIB).bar(TooltipBar.STORAGE, used, 1, 2)
                .stat(TooltipIcon.KINDS, kinds).detail(TooltipDetail.SHIFT, b -> b.line(parts)).build();
        RichTooltips.offer(layout);
        List<Either<FormattedText, TooltipComponent>> elements = elements(NAME, used, kinds, parts, OTHER);
        RichTooltips.gather(elements, 0, true);
        // name, frame marker, bar, kinds, hint, other mod's line
        assertEquals(6, elements.size());
        assertSame(NAME, elements.get(0).left().orElseThrow());
        assertInstanceOf(RichTooltips.FrameTooltip.class, elements.get(1).right().orElseThrow());
        RichTooltips.RowTooltip bar = assertInstanceOf(RichTooltips.RowTooltip.class,
                elements.get(2).right().orElseThrow());
        assertInstanceOf(TooltipLayout.Bar.class, bar.row());
        assertInstanceOf(TooltipLayout.Hint.class,
                assertInstanceOf(RichTooltips.RowTooltip.class, elements.get(4).right().orElseThrow()).row());
        assertSame(OTHER, elements.get(5).left().orElseThrow());
    }

    private static final ResourceLocation CELLS = ResourceLocation.fromNamespaceAndPath("test", "cells");

    private static RichTooltips.Comparing holding(TooltipLayout other, Component name) {
        return new RichTooltips.Comparing() {
            @Override
            public TooltipLayout other() {
                return other;
            }

            @Override
            public Component otherName() {
                return name;
            }
        };
    }

    @Test
    void comparedRowsGetTheirDifferenceAndTheLastLineNamesTheHeldItem() {
        Component used = Component.literal("used");
        Component kinds = Component.literal("kinds");
        TooltipLayout hovered = Tooltips.builder().comparesAs(CELLS).line(used).compare("bytes", 4096).line(kinds)
                .compare("kinds", 5).build();
        TooltipLayout held = Tooltips.builder().comparesAs(CELLS).line(Component.literal("held")).compare("bytes", 8192)
                .line(Component.literal("held kinds")).compare("kinds", 5).build();
        RichTooltips.offer(hovered);
        List<Either<FormattedText, TooltipComponent>> elements = elements(NAME, used, kinds);
        RichTooltips.gather(elements, 0, false, holding(held, Component.literal("Big Cell")));
        // name, bytes with its difference, kinds unchanged (equal), the compared line
        assertEquals(4, elements.size());
        RichTooltips.RowTooltip bytes = assertInstanceOf(RichTooltips.RowTooltip.class,
                elements.get(1).right().orElseThrow());
        Component diff = bytes.diff();
        assertNotNull(diff);
        assertEquals("(-4.1k)", diff.getString());
        assertEquals(TextColor.fromRgb(RichTooltips.WORSE), diff.getStyle().getColor(), "fewer bytes is worse");
        assertSame(kinds, elements.get(2).left().orElseThrow(), "an equal stat stays plain text");
        Component last = (Component) elements.get(3).left().orElseThrow();
        assertTrue(
                last.getContents() instanceof TranslatableContents contents
                        && contents.getArgs()[0] instanceof Component name && name.getString().equals("Big Cell"),
                "" + last);
    }

    @Test
    void anotherGroupOrNothingHeldComparesNothing() {
        Component used = Component.literal("used");
        TooltipLayout hovered = Tooltips.builder().comparesAs(CELLS).line(used).compare("bytes", 1).build();
        TooltipLayout energy = Tooltips.builder().comparesAs(ResourceLocation.fromNamespaceAndPath("test", "energy"))
                .line(Component.literal("e")).compare("bytes", 9).build();
        RichTooltips.offer(hovered);
        List<Either<FormattedText, TooltipComponent>> elements = elements(NAME, used);
        RichTooltips.gather(elements, 0, false, holding(energy, Component.literal("Energy Cell")));
        assertEquals(2, elements.size());
        assertSame(used, elements.get(1).left().orElseThrow());
        RichTooltips.offer(hovered);
        List<Either<FormattedText, TooltipComponent>> alone = elements(NAME, used);
        RichTooltips.gather(alone, 0, false, RichTooltips.Comparing.NONE);
        assertEquals(2, alone.size());
    }

    @Test
    void differencesAreShortAndSigned() {
        assertEquals("(+4k)", RichTooltips.differenceText(4000));
        assertEquals("(-48)", RichTooltips.differenceText(-48));
        assertEquals("(+1)", RichTooltips.differenceText(1));
    }

    @Test
    void textRowsStayTextAndNoFrameWhenSwitchedOff() {
        Component line = Component.literal("line");
        RichTooltips.offer(Tooltips.builder(AccentTheme.LIB).line(line).build());
        List<Either<FormattedText, TooltipComponent>> elements = elements(NAME, line);
        RichTooltips.gather(elements, 0, false);
        assertEquals(2, elements.size());
        assertSame(line, elements.get(1).left().orElseThrow());
    }

    @Test
    void aBrokenRunStaysText() {
        Component first = Component.literal("first");
        Component second = Component.literal("second");
        RichTooltips.offer(Tooltips.builder().stat(TooltipIcon.BYTES, first).stat(TooltipIcon.KINDS, second).build());
        // Another mod put a line between them: the drawn tooltip keeps the text.
        List<Either<FormattedText, TooltipComponent>> elements = elements(NAME, first, OTHER, second);
        RichTooltips.gather(elements, 0, true);
        assertEquals(4, elements.size());
        assertSame(first, elements.get(1).left().orElseThrow());
        // An equal but different line is not the builder's.
        List<Either<FormattedText, TooltipComponent>> copied = elements(NAME, first.copy(), second);
        RichTooltips.gather(copied, 0, true);
        assertEquals(3, copied.size());
        assertInstanceOf(FormattedText.class, copied.get(1).left().orElseThrow());
    }

    @Test
    void manyTooltipsKeepTheCacheBounded() {
        Component oldest = Component.literal("oldest");
        RichTooltips.offer(Tooltips.builder().stat(TooltipIcon.BYTES, oldest).build());
        Component newest = null;
        for (int i = 0; i < 10 * RichTooltips.CAPACITY; i++) {
            newest = Component.literal("line " + i);
            RichTooltips.offer(Tooltips.builder().stat(TooltipIcon.BYTES, newest).build());
        }
        assertEquals(RichTooltips.CAPACITY, RichTooltips.size());
        assertNull(RichTooltips.find(oldest), "pushed out");
        assertNotNull(RichTooltips.find(Objects.requireNonNull(newest)), "the newest is kept");
    }

    @Test
    void droppedLayoutsCanBeCollected() throws InterruptedException {
        WeakReference<Component> line = offerAndDrop();
        // Push the layout out of the ring, then nothing reaches its line any more.
        for (int i = 0; i < RichTooltips.CAPACITY; i++) {
            RichTooltips.offer(Tooltips.builder().line(Component.literal("filler " + i)).build());
        }
        for (int attempt = 0; attempt < 50 && line.get() != null; attempt++) {
            System.gc();
            Thread.sleep(10);
        }
        assertNull(line.get(), "the dropped tooltip's line was collected");
    }

    private static WeakReference<Component> offerAndDrop() {
        Component line = Component.literal("dropped");
        RichTooltips.offer(Tooltips.builder().stat(TooltipIcon.BYTES, line).build());
        return new WeakReference<>(line);
    }

    @Test
    void barsFillByShare() {
        assertEquals(0, ClientRowTooltip.fill(78, 0, 100));
        assertEquals(0, ClientRowTooltip.fill(78, 5, 0), "no capacity");
        assertEquals(1, ClientRowTooltip.fill(78, 1, 1_000_000), "anything shows");
        assertEquals(39, ClientRowTooltip.fill(78, 50, 100));
        assertEquals(78, ClientRowTooltip.fill(78, 200, 100), "clamped");
    }

    @Test
    void widthsLeaveRoomForIconsAndValues() {
        assertEquals(7 + 3 + 20, ClientRowTooltip.iconLineWidth(20));
        assertEquals(7 + 3 + 20 + 12 + 30, ClientRowTooltip.pairWidth(20, 30));
        assertEquals(6 * 5 + 5, ClientRowTooltip.pipsWidth(6));
    }

    @Test
    void hintsSplitAroundTheKey() {
        Component[] parts = ClientRowTooltip.KeyHints.split("Hold %s for details", "Shift");
        assertEquals("Hold ", parts[0].getString());
        assertEquals("Shift", parts[1].getString());
        assertEquals(" for details", parts[2].getString());
        Component[] positional = ClientRowTooltip.KeyHints.split("%1$s gedrückt halten", "Umschalt");
        assertEquals("", positional[0].getString());
        assertEquals(" gedrückt halten", positional[2].getString());
        Component[] none = ClientRowTooltip.KeyHints.split("Details", "Shift");
        assertEquals("Shift", none[1].getString());
    }

    @Test
    void aPortraitPutsTheNameAndRowsIntoOneCard() {
        Component tag = Component.literal("tag");
        Component meter = Component.literal("meter");
        TooltipPortrait portrait = portrait();
        TooltipLayout layout = Tooltips.builder(AccentTheme.LIB).portrait(portrait).tag(tag, 0xFF0000).line(meter)
                .build();
        RichTooltips.offer(layout);
        List<Either<FormattedText, TooltipComponent>> elements = elements(NAME, layout.texts().get(0), meter, OTHER);
        RichTooltips.gather(elements, 0, true);
        // card (name, tag, meter), frame marker after it, other mod's line below
        assertEquals(3, elements.size());
        RichTooltips.CardTooltip card = assertInstanceOf(RichTooltips.CardTooltip.class,
                elements.get(0).right().orElseThrow());
        assertSame(portrait, card.portrait());
        assertEquals(3, card.children().size());
        assertSame(NAME, card.children().get(0).left().orElseThrow());
        assertInstanceOf(TooltipLayout.Tag.class,
                assertInstanceOf(RichTooltips.RowTooltip.class, card.children().get(1).right().orElseThrow()).row());
        assertSame(meter, card.children().get(2).left().orElseThrow());
        assertInstanceOf(RichTooltips.FrameTooltip.class, elements.get(1).right().orElseThrow());
        assertSame(OTHER, elements.get(2).left().orElseThrow());
    }

    @Test
    void aSecondPortraitKeepsTheFirstCard() {
        Component first = Component.literal("first");
        Component second = Component.literal("second");
        TooltipPortrait portrait = portrait();
        RichTooltips.offer(Tooltips.builder().portrait(portrait).line(first).build());
        RichTooltips.offer(Tooltips.builder().portrait(portrait).line(second).build());
        List<Either<FormattedText, TooltipComponent>> elements = elements(NAME, first, second);
        RichTooltips.gather(elements, 0, true);
        assertEquals(2, elements.size());
        assertInstanceOf(RichTooltips.CardTooltip.class, elements.get(0).right().orElseThrow());
        assertSame(second, elements.get(1).left().orElseThrow());
    }

    @Test
    void cardAndRowSizesFollowTheMockup() {
        // Specimen card, option E: a 52 x 66 portrait, 6 px gap; title 10 + 2, tag 12, four meters, chips 15.
        assertEquals(52 + 6 + 100, ClientCardTooltip.width(52, 100));
        assertEquals(66, ClientCardTooltip.height(66, 40, 3), "the portrait sets the height");
        assertEquals(10 + 2 + 12 + 4 * 10 + 15,
                ClientCardTooltip.height(66, 10 + 12 + 4 * 10 + ClientRowTooltip.CHIP_ROW, 7));
        assertEquals(10, ClientCardTooltip.height(0, 10, 1), "no gap after a lone element");
        assertEquals(12, ClientRowTooltip.TAG, "one pixel between the tag and the next row");
        assertEquals(30 + 10, ClientRowTooltip.tagWidth(30));
        assertEquals(39, ClientRowTooltip.cellsWidth(10));
        assertEquals(40 + 12 + 39, ClientRowTooltip.meterWidth(40, -1, 10), "no value");
        assertEquals(40 + 12 + 6 + 4 + 39, ClientRowTooltip.meterWidth(40, 6, 10));
        assertEquals(6 + 20, ClientRowTooltip.chipWidth(20, false));
        assertEquals(6 + 10 + 20, ClientRowTooltip.chipWidth(20, true));
        assertEquals(0xFF0E0703, ClientRowTooltip.darken(0x80402010, 22), "opaque, each channel scaled");
    }

    @Test
    void mobsFitTheirBox() {
        float cow = PortraitRenderer.mobScale(52, 66, 0.9F, 1.4F);
        assertTrue(cow * 0.9F * PortraitRenderer.TURNED_WIDTH <= 52 - 8 + 0.01F, "fits across");
        assertTrue(cow * 1.4F <= 66 - 8 + 0.01F, "fits up");
        float warden = PortraitRenderer.mobScale(52, 66, 0.9F, 2.9F);
        assertEquals((66 - 8) / 2.9F, warden, 0.01F, "a tall mob fills the height");
        assertEquals(1.0F, PortraitRenderer.mobScale(52, 66, 1000F, 1000F), "never below one pixel a block");
        assertEquals((52 - 8) / 16.0F, PortraitRenderer.itemScale(52, 66), 0.001F);
    }

    @SafeVarargs
    private static List<Either<FormattedText, TooltipComponent>> elements(FormattedText... lines) {
        List<Either<FormattedText, TooltipComponent>> out = new ArrayList<>();
        for (FormattedText line : lines) {
            out.add(Either.left(line));
        }
        return out;
    }

    /**
     * A portrait the card only carries. {@code ItemStack} can't load in plain JUnit (its codecs need the bootstrap),
     * and gathering never reads the portrait's item, so the item is left null here.
     */
    @SuppressWarnings("NullAway")
    private static TooltipPortrait portrait() {
        ItemStack none = null;
        return TooltipPortrait.item(none);
    }
}
