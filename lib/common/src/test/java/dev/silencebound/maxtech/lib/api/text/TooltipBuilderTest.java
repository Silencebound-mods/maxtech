package dev.silencebound.maxtech.lib.api.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

class TooltipBuilderTest {
    private static final Component USED = Component.literal("used");
    private static final Component KINDS = Component.literal("kinds");
    private static final Component PARTS = Component.literal("parts");
    private static final Component ID = Component.literal("id");
    private static final Component BOUND = Component.literal("bound");

    private static TooltipBuilder cell() {
        return Tooltips.builder(AccentTheme.LIB).bar(TooltipBar.STORAGE, USED, 3, 4).stat(TooltipIcon.KINDS, KINDS)
                .detail(TooltipDetail.SHIFT, b -> b.section(TooltipSection.ABOUT).line(PARTS))
                .detail(TooltipDetail.CTRL, b -> b.section(TooltipSection.ABOUT).line(ID));
    }

    @Test
    void textHasEveryRowInGroupOrderWithTheCallersComponents() {
        List<Component> lines = new ArrayList<>();
        cell().section(TooltipSection.STATE).state(TooltipState.OK, BOUND).appendTo(lines::add);
        assertEquals(5, lines.size());
        assertSame(PARTS, lines.get(0), "about comes first");
        assertSame(ID, lines.get(1));
        assertSame(USED, lines.get(2), "a bar's text is the caller's line");
        assertSame(KINDS, lines.get(3));
        assertEquals("bound", lines.get(4).getString());
        assertEquals(TextColor.fromRgb(TooltipState.OK.rgb()), lines.get(4).getStyle().getColor(), "state colour");
    }

    @Test
    void detailRestoresTheSectionAndLevel() {
        TooltipLayout layout = cell().line(BOUND).build();
        // BOUND went into stats again, at level 0.
        assertEquals(List.of(USED, KINDS, BOUND), texts(layout.rows(0)));
    }

    @Test
    void levelsHideRowsAndHintTheNextKey() {
        TooltipLayout layout = cell().build();
        List<TooltipLayout.Row> plain = layout.rows(0);
        assertEquals(3, plain.size());
        assertEquals(new TooltipLayout.Hint(TooltipDetail.SHIFT), plain.get(2));
        List<TooltipLayout.Row> shift = layout.rows(1);
        assertEquals(List.of(PARTS, USED, KINDS), texts(shift));
        assertEquals(new TooltipLayout.Hint(TooltipDetail.CTRL), shift.getLast());
        List<TooltipLayout.Row> ctrl = layout.rows(2);
        assertEquals(List.of(PARTS, ID, USED, KINDS), texts(ctrl));
        assertTrue(ctrl.stream().noneMatch(TooltipLayout.Hint.class::isInstance), "nothing left to hint");
    }

    @Test
    void headersOnlyWithThreeGroupsShown() {
        TooltipLayout two = Tooltips.builder().line(USED).section(TooltipSection.STATE).line(BOUND).build();
        assertTrue(two.rows(0).stream().noneMatch(TooltipLayout.Header.class::isInstance));
        TooltipLayout three = Tooltips.builder().line(USED).section(TooltipSection.STATE).line(BOUND)
                .section(TooltipSection.ABOUT, Component.literal("Parts")).line(PARTS).build();
        List<TooltipLayout.Row> rows = three.rows(0);
        assertEquals(6, rows.size());
        assertEquals("Parts", assertInstanceOf(TooltipLayout.Header.class, rows.get(0)).text().getString());
        TooltipLayout.Header stats = assertInstanceOf(TooltipLayout.Header.class, rows.get(2));
        assertEquals(TooltipSection.STATS.headerKey(),
                assertInstanceOf(TranslatableContents.class, stats.text().getContents()).getKey());
    }

    @Test
    void pairsAndTiersReadAsTextToo() {
        List<Component> lines = new ArrayList<>();
        Tooltips.builder().stat(TooltipIcon.ENERGY, Component.literal("Stored"), Component.literal("5 MU")).tier(9, 6)
                .tier(-1, 0).appendTo(lines::add);
        assertEquals(TooltipBuilder.STAT_KEY, key(lines.get(0)));
        assertEquals(TooltipBuilder.TIER_KEY, key(lines.get(1)));
        TranslatableContents tier = (TranslatableContents) lines.get(1).getContents();
        assertEquals(List.of(6, 6), List.of(tier.getArgs()), "clamped to the pips");
        TranslatableContents none = (TranslatableContents) lines.get(2).getContents();
        assertEquals(List.of(0, 1), List.of(none.getArgs()), "at least one pip");
    }

    @Test
    void anEmptyBuilderGivesNothing() {
        List<Component> lines = new ArrayList<>();
        Tooltips.builder().detail(TooltipDetail.SHIFT, b -> {
        }).appendTo(lines::add);
        assertTrue(lines.isEmpty());
    }

    @Test
    void levelsFollowTheKeys() {
        assertEquals(0, TooltipDetail.levelFor(false, false));
        assertEquals(1, TooltipDetail.levelFor(true, false));
        assertEquals(2, TooltipDetail.levelFor(false, true));
        assertEquals(2, TooltipDetail.levelFor(true, true));
    }

    @Test
    void iconsHavePixelsOnlyInside() {
        for (TooltipIcon icon : TooltipIcon.values()) {
            int count = 0;
            for (int y = 0; y < TooltipIcon.SIZE; y++) {
                for (int x = 0; x < TooltipIcon.SIZE; x++) {
                    count += icon.pixel(x, y) ? 1 : 0;
                }
            }
            assertTrue(count > 10, icon.name() + " is drawn");
            assertFalse(icon.pixel(-1, 0) || icon.pixel(TooltipIcon.SIZE, 0), icon.name());
        }
        assertTrue(TooltipIcon.FLUID.pixel(3, 0), "the drop's tip");
        assertFalse(TooltipIcon.FLUID.pixel(0, 0));
    }

    private static String key(Component line) {
        return ((TranslatableContents) line.getContents()).getKey();
    }

    private static List<Component> texts(List<TooltipLayout.Row> rows) {
        List<Component> texts = new ArrayList<>();
        for (TooltipLayout.Row row : rows) {
            switch (row) {
                case TooltipLayout.Text text -> texts.add(text.text());
                case TooltipLayout.IconLine line -> texts.add(line.text());
                case TooltipLayout.Bar bar -> texts.add(bar.text());
                default -> {
                }
            }
        }
        return texts;
    }
}
