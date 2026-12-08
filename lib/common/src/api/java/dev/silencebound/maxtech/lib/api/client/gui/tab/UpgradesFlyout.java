package dev.silencebound.maxtech.lib.api.client.gui.tab;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.menu.SideTabLayout;
import dev.silencebound.maxtech.lib.api.menu.UpgradeSlot;
import dev.silencebound.maxtech.lib.api.text.TextFit;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The upgrades tab's flyout: the menu's {@link UpgradeSlot}s in rows of two, and an optional note under them (what the
 * cards give, or why they do nothing). The slots are placed in the menu where this flyout's content starts when it
 * opens on the right ({@link SideTabLayout#slotX}, {@link SideTabLayout#slotY}); they show only while it is open there,
 * and if the window has no room on the right the flyout says so instead. Made by {@link TabColumn#upgrades}, which also
 * shows and hides the slots. Client thread only.
 */
public final class UpgradesFlyout implements SideTabs.Flyout {
    /** The line shown when the window has no room for the slots right of the panel. */
    public static final String NO_ROOM_KEY = "gui.maxtech_lib.side_tabs.no_room";
    private static final int NOTE_LINES = 3;
    private static final int GAP = 4;

    private final int slots;
    private final IntSupplier room;
    private final @Nullable Supplier<@Nullable Component> note;
    private final IntSupplier noteColour;
    private final UpgradeSlot.Shown shown;
    private boolean placed;

    UpgradesFlyout(int slots, IntSupplier room, @Nullable Supplier<@Nullable Component> note, IntSupplier noteColour,
            UpgradeSlot.Shown shown) {
        this.slots = slots;
        this.room = room;
        this.note = note;
        this.noteColour = noteColour;
        this.shown = shown;
    }

    @Override
    public int width() {
        return SideTabLayout.upgradesWidth(room.getAsInt());
    }

    @Override
    public int height() {
        int height = SideTabLayout.rows(slots) * SideTabLayout.SLOT;
        if (note != null) {
            height += GAP + NOTE_LINES * lineStep();
        }
        return height;
    }

    private static int lineStep() {
        return TextScale.lineHeight(Minecraft.getInstance().font) + 1;
    }

    /** Whether the content sits where the menu's slots are, so they show. */
    public boolean placed() {
        return placed;
    }

    /** Shows the slots or hides them; the tab column calls this every frame. */
    void place(boolean placed) {
        this.placed = placed;
        shown.set(placed);
    }

    @Override
    public void init(SideTabs.Rect content, Consumer<AbstractWidget> add) {
        // The slots are the menu's; nothing to add.
    }

    @Override
    public void closed() {
        place(false);
    }

    @Override
    public void extract(GuiGraphicsExtractor graphics, Font font, SideTabs.Rect content, int mouseX, int mouseY) {
        if (!placed) {
            lines(graphics, font, Component.translatable(NO_ROOM_KEY), content.x(), content.y(), content.width(),
                    Accent.palette().amber(), mouseX, mouseY);
            return;
        }
        // The slot frames, drawn here since the flyout's box covers anything the panel drew below it.
        for (int i = 0; i < slots; i++) {
            Accent.slot(graphics, content.x() + 1 + i % SideTabLayout.SLOTS_PER_ROW * SideTabLayout.SLOT,
                    content.y() + 1 + i / SideTabLayout.SLOTS_PER_ROW * SideTabLayout.SLOT);
        }
        Supplier<@Nullable Component> line = note;
        Component text = line == null ? null : line.get();
        if (text != null) {
            int rowsHeight = SideTabLayout.rows(slots) * SideTabLayout.SLOT;
            lines(graphics, font, text, content.x(), content.y() + rowsHeight + GAP, content.width(),
                    noteColour.getAsInt(), mouseX, mouseY);
        }
    }

    /** {@code text} in up to {@link #NOTE_LINES} lines; a cut text shows whole in a tooltip. */
    private static void lines(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int width,
            int colour, int mouseX, int mouseY) {
        String plain = text.getString();
        int step = lineStep();
        List<String> lines = TextFit.lines(plain, width, NOTE_LINES, s -> TextScale.width(font, s));
        for (int i = 0; i < lines.size(); i++) {
            TextScale.text(graphics, font, lines.get(i), x, y + i * step, colour, false);
        }
        if (!lines.isEmpty() && mouseX >= x && mouseX < x + width && mouseY >= y - 1
                && mouseY < y - 1 + lines.size() * step
                && TextFit.linesCut(plain, width, NOTE_LINES, s -> TextScale.width(font, s))) {
            graphics.setTooltipForNextFrame(font, font.split(text, 200), mouseX, mouseY);
        }
    }
}
