package dev.silencebound.maxtech.lib.client.tooltip;

import com.mojang.datafixers.util.Either;
import dev.silencebound.maxtech.lib.api.text.TooltipPortrait;
import dev.silencebound.maxtech.lib.shim.client.gui.TooltipWidths;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.joml.Matrix4f;

/**
 * Draws a {@link RichTooltips.CardTooltip}: the portrait at the top left and the card's elements stacked to its right
 * as vanilla stacks a tooltip's, with its 2 pixel gap after the first (the item's name). The card is as tall as the
 * portrait or its elements, whichever is taller. A text line wider than {@link #textWidth} wraps. Built every frame the
 * tooltip shows, as vanilla builds its components; the portrait's drawing itself allocates nothing
 * ({@link PortraitRenderer}).
 */
public final class ClientCardTooltip implements ClientTooltipComponent {
    /** The space between the portrait and the elements. */
    static final int GAP = 6;
    /** Vanilla's gap after a tooltip's first line. */
    static final int TITLE_GAP = 2;

    /** The narrowest the text beside the portrait is wrapped to, however small the screen. */
    static final int MIN_TEXT_WIDTH = 80;

    private final TooltipPortrait portrait;
    private final List<ClientTooltipComponent> children;
    /** How many of {@link #children} the first element (the item's name) became; the title gap follows them. */
    private final int titleLines;

    public ClientCardTooltip(RichTooltips.CardTooltip card) {
        this.portrait = card.portrait();
        Minecraft minecraft = Minecraft.getInstance();
        Font font = minecraft.font;
        int max = textWidth(minecraft.getWindow().getGuiScaledWidth(), portrait.width());
        List<ClientTooltipComponent> out = new ArrayList<>(card.children().size());
        int title = 0;
        for (Either<FormattedText, TooltipComponent> child : card.children()) {
            FormattedText text = child.left().orElse(null);
            if (text == null) {
                out.add(ClientTooltipComponent.create(child.right().orElseThrow()));
            } else if (font.width(text) <= max || text.getString().isEmpty()) {
                out.add(ClientTooltipComponent.create(text instanceof Component component
                        ? component.getVisualOrderText()
                        : Language.getInstance().getVisualOrder(text)));
            } else {
                // Vanilla wraps only plain text lines, after gathering; the card's are inside it, so it wraps them.
                for (FormattedCharSequence line : font.split(text, max)) {
                    out.add(ClientTooltipComponent.create(line));
                }
            }
            if (title == 0) {
                title = out.size();
            }
        }
        this.children = out;
        this.titleLines = title;
    }

    /**
     * The widest the text beside a portrait {@code portraitWidth} wide may be on a screen {@code screenWidth} wide: the
     * card fits beside the cursor wherever it is, as vanilla's wrapping guarantees for a plain tooltip (half the
     * screen, less its 20 pixels of cursor offset and margin).
     */
    static int textWidth(int screenWidth, int portraitWidth) {
        return Math.max(MIN_TEXT_WIDTH, screenWidth / 2 - 20 - portraitWidth - GAP);
    }

    /** The card's width for a portrait {@code portraitWidth} wide beside elements {@code childWidth} wide. */
    static int width(int portraitWidth, int childWidth) {
        return portraitWidth + GAP + childWidth;
    }

    /**
     * The card's height for a portrait {@code portraitHeight} tall beside {@code count} lines of {@code sum}, the first
     * {@code titleLines} of them the item's name.
     */
    static int height(int portraitHeight, int sum, int count, int titleLines) {
        return Math.max(portraitHeight, sum + (count > titleLines ? TITLE_GAP : 0));
    }

    @Override
    public int getHeight() {
        int sum = 0;
        for (ClientTooltipComponent child : children) {
            sum += child.getHeight();
        }
        return height(portrait.height(), sum, children.size(), titleLines);
    }

    @Override
    public int getWidth(Font font) {
        int widest = 0;
        for (ClientTooltipComponent child : children) {
            widest = Math.max(widest, child.getWidth(font));
        }
        return width(portrait.width(), widest);
    }

    @Override
    public void renderText(Font font, int x, int y, Matrix4f matrix, MultiBufferSource.BufferSource buffers) {
        int childX = x + portrait.width() + GAP;
        int childY = y;
        for (int i = 0; i < children.size(); i++) {
            ClientTooltipComponent child = children.get(i);
            child.renderText(font, childX, childY, matrix, buffers);
            childY += child.getHeight() + (i == titleLines - 1 ? TITLE_GAP : 0);
        }
    }

    @Override
    public void renderImage(Font font, int x, int y, GuiGraphics graphics) {
        PortraitRenderer.draw(graphics, portrait, x, y);
        int indent = portrait.width() + GAP;
        // The rows right-align to the tooltip's width; beside the portrait they have that much less.
        int whole = TooltipWidths.atLeast(getWidth(font));
        TooltipWidths.set(whole - indent);
        try {
            int childY = y;
            for (int i = 0; i < children.size(); i++) {
                ClientTooltipComponent child = children.get(i);
                child.renderImage(font, x + indent, childY, graphics);
                childY += child.getHeight() + (i == titleLines - 1 ? TITLE_GAP : 0);
            }
        } finally {
            TooltipWidths.set(whole);
        }
    }
}
