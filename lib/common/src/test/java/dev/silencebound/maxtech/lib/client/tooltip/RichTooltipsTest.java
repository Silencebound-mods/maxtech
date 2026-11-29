package dev.silencebound.maxtech.lib.client.tooltip;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.mojang.datafixers.util.Either;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.api.text.TooltipBar;
import dev.silencebound.maxtech.lib.api.text.TooltipDetail;
import dev.silencebound.maxtech.lib.api.text.TooltipIcon;
import dev.silencebound.maxtech.lib.api.text.TooltipLayout;
import dev.silencebound.maxtech.lib.api.text.Tooltips;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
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
        assertNotNull(RichTooltips.find(java.util.Objects.requireNonNull(newest)), "the newest is kept");
    }

    @Test
    void droppedLayoutsCanBeCollected() throws InterruptedException {
        java.lang.ref.WeakReference<Component> line = offerAndDrop();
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

    private static java.lang.ref.WeakReference<Component> offerAndDrop() {
        Component line = Component.literal("dropped");
        RichTooltips.offer(Tooltips.builder().stat(TooltipIcon.BYTES, line).build());
        return new java.lang.ref.WeakReference<>(line);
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

    @SafeVarargs
    private static List<Either<FormattedText, TooltipComponent>> elements(FormattedText... lines) {
        List<Either<FormattedText, TooltipComponent>> out = new ArrayList<>();
        for (FormattedText line : lines) {
            out.add(Either.left(line));
        }
        return out;
    }
}
