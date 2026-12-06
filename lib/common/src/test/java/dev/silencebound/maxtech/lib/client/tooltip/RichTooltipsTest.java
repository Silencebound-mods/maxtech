package dev.silencebound.maxtech.lib.client.tooltip;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.datafixers.util.Either;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.api.text.TooltipBar;
import dev.silencebound.maxtech.lib.api.text.TooltipChip;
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
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.Font;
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
    void cardAndRowSizesFollowTheMockup() {
        // Specimen card, option E: a 52 x 66 portrait, 6 px gap; title 10 + 2, tag 12, four meters, chips 15.
        assertEquals(52 + 6 + 100, ClientCardTooltip.width(52, 100));
        assertEquals(66, ClientCardTooltip.height(66, 40, 3, 1), "the portrait sets the height");
        assertEquals(10 + 2 + 12 + 4 * 10 + 15, ClientCardTooltip.height(66, 10 + 12 + 4 * 10 + 15, 7, 1));
        assertEquals(10, ClientCardTooltip.height(0, 10, 1, 1), "no gap after a lone element");
        assertEquals(20 + 2 + 10, ClientCardTooltip.height(0, 30, 3, 2), "the gap follows a wrapped name");
        assertEquals(20, ClientCardTooltip.height(0, 20, 2, 2), "a wrapped name alone gets no gap");
        // The mockup's rows: a tag (badge) 12 high, a chip row 2 above chips 13 high.
        TooltipLayout rows = Tooltips.builder().tag(Component.literal("Class I"), 0xFF0000)
                .chips(List.of(TooltipChip.of(TooltipIcon.CLOVER, Component.literal("Lucky"), 0x00FF00))).build();
        assertEquals(12, new ClientRowTooltip(new RichTooltips.RowTooltip(rows.rows(0).get(0), null)).getHeight());
        assertEquals(15, new ClientRowTooltip(new RichTooltips.RowTooltip(rows.rows(0).get(1), null)).getHeight());
        assertEquals(30 + 10, ClientRowTooltip.tagWidth(30));
        assertEquals(39, ClientRowTooltip.cellsWidth(10));
        assertEquals(40 + 12 + 39, ClientRowTooltip.meterWidth(40, -1, 10), "no value");
        assertEquals(40 + 12 + 6 + 4 + 39, ClientRowTooltip.meterWidth(40, 6, 10));
        // The mockup's chip: 6 + (icon ? 10 : 0) + text.
        assertEquals(26, ClientRowTooltip.chipWidth(20, false));
        assertEquals(36, ClientRowTooltip.chipWidth(20, true));
        assertEquals(0xFF0E0703, ClientRowTooltip.darken(0x80402010, 22), "opaque, each channel scaled");
    }

    @Test
    void dropAndCheckSizesFollowTheMockup() {
        // Drops, option B: an 18 px slot, the name 21 px in, 12 px before the amount; with a chance at least 56 px for
        // the bar and percent, the bar 4 px before the percent.
        assertEquals(18 + 3 + 40 + 12 + 12, ClientRowTooltip.dropWidth(40, 12, false));
        assertEquals(18 + 3 + 56, ClientRowTooltip.dropWidth(20, 5, true), "room for the chance bar");
        assertEquals(120 - 21 - 18 - 4, ClientRowTooltip.chanceBarWidth(120, 18));
        assertEquals(60, ClientRowTooltip.chanceFill(75, 0.8));
        assertEquals(1, ClientRowTooltip.chanceFill(75, 0.001), "any chance shows");
        assertEquals(0, ClientRowTooltip.chanceFill(75, 0));
        assertEquals(75, ClientRowTooltip.chanceFill(75, 1));
        assertEquals(0xFFF0AA3C, ClientRowTooltip.chanceColour(0.8), "amber below certain");
        assertEquals(0xFF5CE08A, ClientRowTooltip.chanceColour(1), "green when certain");
        // Checklist, option B: the glyph keeps its colour, met text #7a8088, missing text white.
        assertEquals(0xFF7A8088, ClientRowTooltip.checkColour(true));
        assertEquals(0xFFFFFFFF, ClientRowTooltip.checkColour(false));
        assertEquals(0xFF5CE08A, TooltipIcon.TICK.argb());
        assertEquals(0xFFE05A5A, TooltipIcon.CROSS.argb());
        assertTrue(TooltipIcon.TICK.pixel(0, 3) && TooltipIcon.TICK.pixel(6, 1) && !TooltipIcon.TICK.pixel(0, 1));
        assertTrue(TooltipIcon.CROSS.pixel(0, 1) && TooltipIcon.CROSS.pixel(3, 3) && !TooltipIcon.CROSS.pixel(3, 1));
        TooltipLayout rows = Tooltips.builder().drop(icon(), NAME, 0, 2, 0.8).check(true, Component.literal("met"))
                .build();
        assertEquals(18, new ClientRowTooltip(new RichTooltips.RowTooltip(rows.rows(0).get(0), null)).getHeight());
        assertEquals(10, new ClientRowTooltip(new RichTooltips.RowTooltip(rows.rows(0).get(1), null)).getHeight());
    }

    @Test
    void dropAndCheckRowsStayWithinTheScreen() {
        assertEquals(220, ClientRowTooltip.maxWidth(480), "half the screen less 20");
        assertEquals(80, ClientRowTooltip.maxWidth(100), "never narrower than a card's text");
        assertEquals(220 - 21 - 12 - 10, ClientRowTooltip.dropNameRoom(220, 10));
        assertEquals(220 - 10, ClientRowTooltip.checkRoom(220));
        assertEquals(220, ClientRowTooltip.dropWidth(ClientRowTooltip.dropNameRoom(220, 10), 10, false));
        assertEquals(220, ClientRowTooltip.iconLineWidth(ClientRowTooltip.checkRoom(220)));
    }

    @Test
    void longDropAndCheckRowsStayWithinTheScreenThroughGetWidth() {
        // A real Font with no glyph providers: every glyph is the missing one, a few pixels wide.
        Font font = new Font(id -> new FontSet(new TextureManager(ResourceManager.Empty.INSTANCE), id), false);
        Component longName = Component.literal("A very long modded drop name ".repeat(12));
        int limit = ClientRowTooltip.maxWidth(480);
        TooltipLayout layout = Tooltips.builder().drop(icon(), longName, 0, 2, 0.8).drop(icon(), longName, 1, 3)
                .check(false, longName).check(true, longName).build();
        for (TooltipLayout.Row row : layout.rows(0)) {
            int width = new ClientRowTooltip(new RichTooltips.RowTooltip(row, null)).width(font, limit);
            assertTrue(width <= limit, row + " is " + width + " wide, over " + limit);
            assertTrue(width > limit / 2, row + " is cut far shorter than the room: " + width);
        }
    }

    @Test
    void dropsGoUnderTheCardAtFullWidth() {
        Component tag = Component.literal("tag");
        Component leather = Component.literal("Leather");
        Component met = Component.literal("met");
        TooltipLayout layout = Tooltips.builder().portrait(TooltipPortrait.item(icon())).line(tag)
                .drop(icon(), leather, 0, 2, 0.8).check(true, met).build();
        RichTooltips.offer(layout);
        List<Either<FormattedText, TooltipComponent>> elements = elements(NAME, tag, layout.texts().get(1),
                layout.texts().get(2), OTHER);
        RichTooltips.gather(elements, 0, false);
        // card (name, tag), drop, check, other mod's line
        assertEquals(4, elements.size());
        RichTooltips.CardTooltip card = assertInstanceOf(RichTooltips.CardTooltip.class,
                elements.get(0).right().orElseThrow());
        assertEquals(2, card.children().size());
        assertSame(tag, card.children().get(1).left().orElseThrow());
        assertInstanceOf(TooltipLayout.Drop.class,
                assertInstanceOf(RichTooltips.RowTooltip.class, elements.get(1).right().orElseThrow()).row());
        assertInstanceOf(TooltipLayout.Check.class,
                assertInstanceOf(RichTooltips.RowTooltip.class, elements.get(2).right().orElseThrow()).row());
        assertSame(OTHER, elements.get(3).left().orElseThrow());
    }

    @Test
    void aHeaderGoesUnderTheCardAtFullWidth() {
        Component tag = Component.literal("tag");
        TooltipLayout layout = Tooltips.builder().portrait(TooltipPortrait.item(icon())).line(tag)
                .header(Component.literal("Per cycle")).drop(icon(), Component.literal("Leather"), 0, 2).build();
        RichTooltips.offer(layout);
        List<Either<FormattedText, TooltipComponent>> elements = elements(NAME, tag, layout.texts().get(1),
                layout.texts().get(2), OTHER);
        RichTooltips.gather(elements, 0, false);
        // card (name, tag), header, drop, other mod's line
        assertEquals(4, elements.size());
        assertEquals(2, assertInstanceOf(RichTooltips.CardTooltip.class, elements.get(0).right().orElseThrow())
                .children().size());
        RichTooltips.RowTooltip heading = assertInstanceOf(RichTooltips.RowTooltip.class,
                elements.get(1).right().orElseThrow());
        assertInstanceOf(TooltipLayout.Heading.class, heading.row());
        assertFalse(heading.first(), "under the portrait it keeps its gap");
        assertEquals(13, new ClientRowTooltip(heading).getHeight(), "10 px line plus the 3 px gap");
    }

    @Test
    void aHeaderFirstInTheTooltipHasNoGap() {
        TooltipLayout layout = Tooltips.builder().header(Component.literal("Per cycle"))
                .header(Component.literal("Second")).build();
        List<Either<FormattedText, TooltipComponent>> elements = RichTooltips.expand(layout, 0, false);
        assertEquals(10,
                new ClientRowTooltip((RichTooltips.RowTooltip) elements.get(0).right().orElseThrow()).getHeight());
        assertEquals(13,
                new ClientRowTooltip((RichTooltips.RowTooltip) elements.get(1).right().orElseThrow()).getHeight());
    }

    @Test
    void aHeaderFirstInAnAccentFrameHasNoGap() {
        TooltipLayout layout = Tooltips.builder(AccentTheme.LIB).header(Component.literal("Per cycle")).build();
        List<Either<FormattedText, TooltipComponent>> elements = RichTooltips.expand(layout, 0, true);
        assertInstanceOf(RichTooltips.FrameTooltip.class, elements.get(0).right().orElseThrow());
        RichTooltips.RowTooltip heading = (RichTooltips.RowTooltip) elements.get(1).right().orElseThrow();
        assertTrue(heading.first(), "the frame marker draws nothing above it");
        assertEquals(10, new ClientRowTooltip(heading).getHeight());
    }

    @Test
    void aHeadingDrawsAsFarDownAsItsHeightLeavesRoom() {
        // The text draws at the row's top plus its gap; the row is one line plus that gap tall.
        for (boolean first : new boolean[]{true, false}) {
            TooltipLayout rows = Tooltips.builder().header(Component.literal("Per cycle")).build();
            int height = new ClientRowTooltip(new RichTooltips.RowTooltip(rows.rows(0).get(0), null, null, first))
                    .getHeight();
            assertEquals(ClientRowTooltip.LINE, height - ClientRowTooltip.headingTop(first));
        }
        assertEquals(0, ClientRowTooltip.headingTop(true));
        assertEquals(ClientRowTooltip.HEADING_GAP, ClientRowTooltip.headingTop(false));
    }

    @Test
    void aHeaderIsSizedAsInTheMockup() {
        // The mockup's header: the text plus 12 wide, one 10 px line high.
        assertEquals(50 + 12, ClientRowTooltip.headerWidth(50));
        TooltipLayout rows = Tooltips.builder().header(Component.literal("Per cycle")).build();
        assertEquals(10,
                new ClientRowTooltip(new RichTooltips.RowTooltip(rows.rows(0).get(0), null, null, true)).getHeight());
        assertEquals(13, new ClientRowTooltip(new RichTooltips.RowTooltip(rows.rows(0).get(0), null)).getHeight());
    }

    @Test
    void cardTextWrapsToFitBesideTheCursor() {
        assertEquals(162, ClientCardTooltip.textWidth(480, 52), "gui scale 4 on 1080p: half the screen less margins");
        assertEquals(ClientCardTooltip.MIN_TEXT_WIDTH, ClientCardTooltip.textWidth(200, 52), "never narrower");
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

    /** No stack: ItemStack can't load without the game bootstrapped (plain JUnit); rows only keep their icon. */
    @SuppressWarnings("NullAway")
    private static ItemStack icon() {
        return null;
    }

    @SafeVarargs
    private static List<Either<FormattedText, TooltipComponent>> elements(FormattedText... lines) {
        List<Either<FormattedText, TooltipComponent>> out = new ArrayList<>();
        for (FormattedText line : lines) {
            out.add(Either.left(line));
        }
        return out;
    }
}
