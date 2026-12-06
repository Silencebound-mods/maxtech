package dev.silencebound.maxtech.lib.neoforge.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.mojang.datafixers.util.Either;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.api.text.TooltipLayout;
import dev.silencebound.maxtech.lib.api.text.TooltipPortrait;
import dev.silencebound.maxtech.lib.api.text.Tooltips;
import dev.silencebound.maxtech.lib.client.tooltip.ClientRowTooltip;
import dev.silencebound.maxtech.lib.client.tooltip.RichTooltips;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

/** Gathering a portrait layout into a card; here, not in common, because a portrait needs a real item stack. */
class CardGatherTest {
    private static final Component NAME = Component.literal("Cell");
    private static final Component OTHER = Component.literal("other mod");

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
    void dropsWithARealStackGoUnderTheCard() {
        Component tag = Component.literal("tag");
        ItemStack leather = new ItemStack(Items.LEATHER);
        TooltipLayout layout = Tooltips.builder().portrait(portrait()).line(tag)
                .drop(leather, Items.LEATHER.getDescription(), 0, 2, 0.8).check(true, Component.literal("met")).build();
        RichTooltips.offer(layout);
        List<Either<FormattedText, TooltipComponent>> elements = elements(NAME, tag, layout.texts().get(1),
                layout.texts().get(2), OTHER);
        RichTooltips.gather(elements, 0, false);
        RichTooltips.CardTooltip card = assertInstanceOf(RichTooltips.CardTooltip.class,
                elements.get(0).right().orElseThrow());
        assertEquals(2, card.children().size(), "the drop and the check are not in the card");
        TooltipLayout.Drop drop = assertInstanceOf(TooltipLayout.Drop.class,
                assertInstanceOf(RichTooltips.RowTooltip.class, elements.get(1).right().orElseThrow()).row());
        assertSame(leather, drop.icon());
        assertEquals(18,
                new ClientRowTooltip(
                        assertInstanceOf(RichTooltips.RowTooltip.class, elements.get(1).right().orElseThrow()))
                        .getHeight());
        assertInstanceOf(TooltipLayout.Check.class,
                assertInstanceOf(RichTooltips.RowTooltip.class, elements.get(2).right().orElseThrow()).row());
    }

    private static List<Either<FormattedText, TooltipComponent>> elements(FormattedText... lines) {
        List<Either<FormattedText, TooltipComponent>> out = new ArrayList<>();
        for (FormattedText line : lines) {
            out.add(Either.left(line));
        }
        return out;
    }

    private static TooltipPortrait portrait() {
        return TooltipPortrait.item(new ItemStack(Items.COW_SPAWN_EGG));
    }
}
