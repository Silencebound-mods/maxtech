package dev.silencebound.maxtech.storage.crafting.share.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractContainerScreen;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.storage.crafting.share.LibraryCoreMenu;
import dev.silencebound.maxtech.storage.crafting.share.RecipeShare;
import dev.silencebound.maxtech.storage.crafting.share.ShareContent;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.machine.client.MenuClick;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import org.jspecify.annotations.Nullable;

/**
 * The library core's screen in the Accent Frame style (mockup (d)): the book's size against its capacity with a bar,
 * the memory per tier, and the Share row (the recipe data slot, "Copy selected", "Import (N)"); below, the result of
 * the last copy or import, else why the library does nothing, "no data" for an item whose entry this world does not
 * hold, or a hint. Client only.
 */
public final class LibraryCoreScreen extends ExtractContainerScreen<LibraryCoreMenu> {
    private static final int MARGIN = 8;
    private static final int RESULT_TICKS = 100;

    private int seenResults;
    private int resultUntil;
    private int ticks;

    public LibraryCoreScreen(LibraryCoreMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, LibraryCoreMenu.WIDTH, LibraryCoreMenu.HEIGHT);
        this.titleLabelY = -100;
        this.inventoryLabelX = LibraryCoreMenu.INVENTORY_X;
        this.inventoryLabelY = LibraryCoreMenu.INVENTORY_Y - 11;
        this.seenResults = menu.results();
    }

    @Override
    protected void init() {
        super.init();
        int y = topPos + LibraryCoreMenu.DATA_Y + 1;
        addRenderableWidget(new AccentButton(leftPos + 30, y, 104, 15, Component.translatable(ShareContent.COPY_KEY),
                () -> menu.canShare() && menu.selected() > 0 && menu.dataSlot().hasItem(),
                () -> MenuClick.send(menu, LibraryCoreMenu.COPY))
                .tooltip(menu::selected, selected -> Component.translatable(ShareContent.COPY_HINT_KEY, selected)));
        addRenderableWidget(new AccentButton(leftPos + 138, y, 110, 15, Component.empty(),
                () -> menu.canShare() && menu.itemRecipes() > menu.held(),
                () -> MenuClick.send(menu, LibraryCoreMenu.IMPORT))
                .label(() -> Component.translatable(ShareContent.IMPORT_KEY, newRecipes()))
                .tooltip(() -> newRecipes() * 4096 + menu.held(), key -> importHint()));
    }

    private int newRecipes() {
        return Math.max(0, menu.itemRecipes() - menu.held());
    }

    private Component importHint() {
        if (menu.noData()) {
            return Component.translatable(ShareContent.NO_DATA_KEY);
        }
        if (menu.itemRecipes() == 0) {
            return Component.translatable(ShareContent.EMPTY_ITEM_KEY);
        }
        Component hint = Component.translatable(ShareContent.IMPORT_HINT_KEY, newRecipes());
        return menu.held() == 0
                ? hint
                : CommonComponents.joinLines(hint, Component.translatable(ShareContent.IMPORT_HELD_KEY, menu.held())
                        .withColor(Accent.palette().label()));
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        ticks++;
        if (menu.results() != seenResults) {
            seenResults = menu.results();
            resultUntil = ticks + RESULT_TICKS;
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        AccentFrame.panel(graphics, font, leftPos, topPos, imageWidth, imageHeight, title, mouseX, mouseY);
        for (Slot slot : menu.slots) {
            AccentFrame.slot(graphics, leftPos + slot.x, topPos + slot.y);
        }
        int capacity = menu.capacity();
        float fraction = capacity <= 0 ? 0f : Math.min(1f, menu.size() / (float) capacity);
        AccentFrame.horizontalBar(graphics, leftPos + MARGIN, topPos + 31, imageWidth - 2 * MARGIN, 4, fraction);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int xm, int ym) {
        int width = imageWidth - 2 * MARGIN;
        AccentFrame.text(graphics, font, Component.translatable(ShareContent.RECIPES_KEY, menu.size(), menu.capacity()),
                MARGIN, 20, width - 60, AccentFrame.text(), xm, ym);
        Component shelves = Component.translatable(ShareContent.SHELVES_KEY, menu.shelves());
        TextScale.text(graphics, font, shelves, imageWidth - MARGIN - TextScale.width(font, shelves), 20,
                AccentFrame.label(), false);
        AccentFrame.text(graphics, font, Component.translatable(ShareContent.MEMORY_KEY, menu.memories(1),
                menu.memories(2), menu.memories(3), menu.memories(4)), MARGIN, 42, width, AccentFrame.label(), xm, ym);
        AccentFrame.text(graphics, font, Component.translatable(ShareContent.SHARE_KEY), MARGIN, 58, width,
                AccentFrame.accent(), xm, ym);
        Component line = result();
        int colour = AccentFrame.label();
        if (line == null) {
            line = status();
            colour = line == null ? AccentFrame.label() : Accent.palette().amber();
        }
        if (line == null && menu.noData()) {
            line = Component.translatable(ShareContent.NO_DATA_KEY);
            colour = Accent.palette().amber();
        }
        if (line == null) {
            line = Component.translatable(menu.canShare() ? ShareContent.MORE_KEY : ShareContent.VIEW_ONLY_KEY);
        }
        AccentFrame.text(graphics, font, line, MARGIN, 96, width, colour, xm, ym);
        TextScale.text(graphics, font, playerInventoryTitle, inventoryLabelX, inventoryLabelY + 1, AccentFrame.label(),
                false);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        Slot data = menu.dataSlot();
        int x = mouseX - leftPos - data.x;
        int y = mouseY - topPos - data.y;
        if (!data.hasItem() && x >= 0 && x < 16 && y >= 0 && y < 16) {
            graphics.setTooltipForNextFrame(font, Component.translatable(ShareContent.SLOT_HINT_KEY), mouseX, mouseY);
        }
    }

    /** The last copy or import's result while it is fresh, or null. */
    private @Nullable Component result() {
        if (ticks >= resultUntil) {
            return null;
        }
        RecipeShare.Result result = menu.lastResult();
        return switch (result.outcome()) {
            case NONE -> null;
            case COPIED -> Component.translatable(ShareContent.COPIED_KEY, result.count());
            case IMPORTED -> Component.translatable(ShareContent.IMPORTED_KEY, result.count(), result.skipped());
            case FULL -> Component.translatable(ShareContent.FULL_KEY, result.count(), result.skipped(), result.left());
            case NO_ITEM -> Component.translatable(ShareContent.NO_ITEM_KEY);
            case NOTHING_SELECTED -> Component.translatable(ShareContent.NOTHING_SELECTED_KEY);
            case TOO_MANY -> Component.translatable(ShareContent.TOO_MANY_KEY, result.count());
            case EMPTY_ITEM -> Component.translatable(ShareContent.EMPTY_ITEM_KEY);
            case DENIED -> Component.translatable(ShareContent.DENIED_KEY);
            case NO_LIBRARY -> Component.translatable(ShareContent.NO_LIBRARY_KEY);
            case NO_DATA -> Component.translatable(ShareContent.NO_DATA_KEY);
        };
    }

    /** Why the library does nothing, or null while it works. */
    private @Nullable Component status() {
        return switch (menu.status()) {
            case LibraryCoreMenu.STANDBY -> Component.translatable(ShareContent.STANDBY_KEY);
            case LibraryCoreMenu.CONFLICT -> Component.translatable(ShareContent.CONFLICT_KEY);
            case LibraryCoreMenu.NOT_FORMED -> Component.translatable(ShareContent.NOT_FORMED_KEY);
            default -> null;
        };
    }
}
