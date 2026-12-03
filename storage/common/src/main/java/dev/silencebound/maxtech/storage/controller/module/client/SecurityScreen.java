package dev.silencebound.maxtech.storage.controller.module.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.AccentDropdown;
import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.api.client.gui.ScrollBar;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.KeyEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.storage.controller.module.SecurityMenu;
import dev.silencebound.maxtech.storage.controller.module.SecurityPayloads;
import dev.silencebound.maxtech.storage.controller.module.SecurityTexts;
import dev.silencebound.maxtech.storage.devicetab.client.DeviceScreen;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.StringUtil;
import net.minecraft.world.entity.player.Inventory;
import org.jspecify.annotations.Nullable;

/**
 * The security module's screen in the Accent Frame style: a scrolling list of rows with a scroll bar (everyone else,
 * the owner's team, each player, each scoreboard team) with each row's access level on the right as a dropdown (audit
 * X2); picking a level sends {@link SecurityMenu#SET_BUTTON} through a menu button click, so the server sets what was
 * picked instead of cycling. Hovering a level shows what it allows. Player rows start with a trust mark (filled while
 * trusted) that the owner clicks to trust or distrust the player. Below the list a name box and an add button send
 * {@link SecurityPayloads.AddPlayer} for a player who is not online. Levels and marks come from the menu's data slots.
 * Client only.
 */
public final class SecurityScreen extends DeviceScreen<SecurityMenu> {
    private static final int LIST_X = 8;
    private static final int LIST_Y = 18;
    /** The row pitch: a 12 px dropdown and 2 px between rows. */
    private static final int ROW_HEIGHT = Accent.ROW + 2;
    private static final int VISIBLE = 8;
    private static final int LIST_WIDTH = SecurityMenu.WIDTH - 16;
    private static final int MARK = 7;
    private static final int ADD_Y = LIST_Y + VISIBLE * ROW_HEIGHT + 4;
    private static final int ADD_WIDTH = 36;
    private static final int ADD_HEIGHT = 13;
    /** The scroll bar's width: what is left right of the list. */
    private static final int BAR_WIDTH = 4;

    private static final AccessLevel[] LEVELS = AccessLevel.values();
    private static final Component NO_RULE = Component.translatable(SecurityTexts.NO_RULE);
    private static final Component[] LEVEL_TEXT = new Component[LEVELS.length];
    private static final List<Component>[] LEVEL_TIPS = tips();

    static {
        for (AccessLevel level : LEVELS) {
            LEVEL_TEXT[level.id()] = Component.translatable(level.translationKey());
        }
    }

    private int scroll;
    private @Nullable EditBox name;
    /** One level dropdown per visible row, moved with the scroll. */
    private final AccentDropdown[] faces = new AccentDropdown[VISIBLE];
    private int faceWidth;

    @SuppressWarnings("unchecked")
    private static List<Component>[] tips() {
        List<Component>[] tips = new List[LEVELS.length + 1];
        tips[0] = List.of(NO_RULE, Component.translatable(SecurityTexts.NO_RULE_TIP).withStyle(ChatFormatting.GRAY));
        for (AccessLevel level : LEVELS) {
            tips[level.id() + 1] = List.of(Component.translatable(level.translationKey()),
                    Component.translatable(SecurityTexts.tip(level)).withStyle(ChatFormatting.GRAY));
        }
        return tips;
    }

    /** 1 for the two fixed rows, which always have a level, else 0: how many options "no rule" takes off the front. */
    private int base(int index) {
        SecurityMenu.Kind kind = menu.rows().get(index).kind();
        return kind == SecurityMenu.Kind.EVERYONE || kind == SecurityMenu.Kind.OWNER_TEAM ? 1 : 0;
    }

    /** The code of row {@code index}'s level as the menu sends it: 0 for no rule, else 1 + the level's id. */
    private int code(int index) {
        AccessLevel level = menu.level(index);
        return level == null ? 0 : level.id() + 1;
    }

    private Component optionText(int code) {
        return code == 0 ? NO_RULE : LEVEL_TEXT[code - 1];
    }

    public SecurityScreen(SecurityMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, SecurityMenu.WIDTH, SecurityMenu.HEIGHT);
        this.titleLabelY = -100;
        this.inventoryLabelY = -100;
    }

    @Override
    protected void init() {
        super.init();
        EditBox box = new EditBox(font, leftPos + LIST_X + 4, topPos + ADD_Y + 2, LIST_WIDTH - ADD_WIDTH - 10, 10,
                Component.translatable(SecurityTexts.ADD_HINT));
        box.setBordered(false);
        box.setMaxLength(OwnerRecord.MAX_NAME_LENGTH);
        box.setTextColor(AccentFrame.text());
        box.setHint(Component.translatable(SecurityTexts.ADD_HINT));
        box.setFilter(text -> text.isEmpty() || StringUtil.isValidPlayerName(text));
        name = addRenderableWidget(box);
        faceWidth = AccentDropdown.width(font, Component.empty(), LEVELS.length + 1, i -> optionText(i));
        for (int i = 0; i < VISIBLE; i++) {
            int slot = i;
            faces[i] = addRenderableWidget(new AccentDropdown(leftPos + LIST_X + LIST_WIDTH - faceWidth - 1,
                    topPos + LIST_Y + i * ROW_HEIGHT, faceWidth, Accent.ROW, Component.empty(),
                    () -> rowOf(slot) < 0 ? 0 : LEVELS.length + 1 - base(rowOf(slot)),
                    () -> rowOf(slot) < 0 ? -1 : code(rowOf(slot)) - base(rowOf(slot)),
                    k -> optionText(k + base(Math.max(rowOf(slot), 0))), k -> {
                        int row = rowOf(slot);
                        if (row >= 0 && minecraft != null && minecraft.gameMode != null) {
                            minecraft.gameMode.handleInventoryButtonClick(menu.containerId,
                                    SecurityMenu.SET_BUTTON + row * SecurityMenu.SET_OPTIONS + k + base(row));
                        }
                    }));
        }
        addRenderableWidget(new AccentButton(leftPos + LIST_X + LIST_WIDTH - ADD_WIDTH, topPos + ADD_Y, ADD_WIDTH,
                ADD_HEIGHT, Component.translatable(SecurityTexts.ADD), this::sendName));
        // Between the list and the panel's edge, 2 px clear of both.
        addRenderableWidget(new ScrollBar(leftPos + LIST_X + LIST_WIDTH + LayoutCheck.MIN_GAP, topPos + LIST_Y,
                BAR_WIDTH, VISIBLE * ROW_HEIGHT, new ScrollBar.Model() {
                    @Override
                    public int total() {
                        return menu.rows().size();
                    }

                    @Override
                    public int visible() {
                        return VISIBLE;
                    }

                    @Override
                    public int offset() {
                        return scroll;
                    }

                    @Override
                    public void scrollTo(int offset) {
                        scroll = Math.clamp(offset, 0, ScrollBar.maxOffset(menu.rows().size(), VISIBLE));
                    }
                }));
    }

    /** The row dropdown {@code slot} stands for, or -1 past the end of the list. */
    private int rowOf(int slot) {
        int row = scroll + slot;
        return row < menu.rows().size() ? row : -1;
    }

    @Override
    protected void extractPanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        AccentFrame.panel(graphics, font, leftPos, topPos, imageWidth, imageHeight, title, mouseX, mouseY);
        int hovered = rowAt(mouseX, mouseY);
        for (int i = 0; i < VISIBLE; i++) {
            faces[i].visible = rowOf(i) >= 0;
        }
        for (int i = 0; i < VISIBLE && scroll + i < menu.rows().size(); i++) {
            int index = scroll + i;
            int x = leftPos + LIST_X;
            int y = topPos + LIST_Y + i * ROW_HEIGHT;
            graphics.fill(x, y, x + LIST_WIDTH, y + Accent.ROW,
                    index == hovered ? AccentFrame.slotEdge() : AccentFrame.slot());
            int textX = x + 4;
            if (menu.rows().get(index).kind() == SecurityMenu.Kind.PLAYER) {
                int markY = y + (Accent.ROW - MARK) / 2;
                graphics.fill(textX, markY, textX + MARK, markY + MARK, AccentFrame.slotEdge());
                graphics.fill(textX + 1, markY + 1, textX + MARK - 1, markY + MARK - 1,
                        menu.trusted(index) ? AccentFrame.barTop() : AccentFrame.slot());
                textX += MARK + 3;
            }
            AccentFrame.text(graphics, font, label(menu.rows().get(index)), textX, y + 2,
                    LIST_WIDTH - faceWidth - 4 - (textX - x) - 4, AccentFrame.text(), mouseX, mouseY);
        }
        int boxWidth = LIST_WIDTH - ADD_WIDTH - 2;
        graphics.fill(leftPos + LIST_X, topPos + ADD_Y, leftPos + LIST_X + boxWidth, topPos + ADD_Y + ADD_HEIGHT,
                AccentFrame.slotEdge());
        graphics.fill(leftPos + LIST_X + 1, topPos + ADD_Y + 1, leftPos + LIST_X + boxWidth - 1,
                topPos + ADD_Y + ADD_HEIGHT - 1, AccentFrame.slot());
        AccentFrame.text(graphics, font, Component.translatable(SecurityTexts.HINT), leftPos + LIST_X,
                topPos + ADD_Y + 16, LIST_WIDTH, AccentFrame.label(), mouseX, mouseY);
        for (int i = 0; i < VISIBLE; i++) {
            if (faces[i].visible && !faces[i].isOpen() && faces[i].isMouseOver(mouseX, mouseY)) {
                graphics.setComponentTooltipForNextFrame(font, LEVEL_TIPS[code(rowOf(i))], mouseX, mouseY);
            }
        }
        if (hovered >= 0 && overMark(hovered, mouseX)) {
            graphics.setComponentTooltipForNextFrame(font,
                    List.of(Component
                            .translatable(menu.trusted(hovered) ? SecurityTexts.TRUSTED : SecurityTexts.NOT_TRUSTED)),
                    mouseX, mouseY);
        }
    }

    private static Component label(SecurityMenu.Row row) {
        return switch (row.kind()) {
            case EVERYONE -> Component.translatable(SecurityTexts.EVERYONE);
            case OWNER_TEAM -> Component.translatable(SecurityTexts.OWNER_TEAM);
            case PLAYER -> Component.literal(row.name());
            case TEAM -> Component.translatable(SecurityTexts.TEAM, row.name());
        };
    }

    /** The row under the mouse, or -1. */
    private int rowAt(double mouseX, double mouseY) {
        double x = mouseX - leftPos - LIST_X;
        double y = mouseY - topPos - LIST_Y;
        if (x < 0 || x >= LIST_WIDTH || y < 0 || y >= VISIBLE * ROW_HEIGHT) {
            return -1;
        }
        int index = scroll + (int) (y / ROW_HEIGHT);
        return index < menu.rows().size() ? index : -1;
    }

    /** Whether the mouse is over row {@code index}'s trust mark (player rows only). */
    private boolean overMark(int index, double mouseX) {
        double x = mouseX - leftPos - LIST_X - 4;
        return menu.rows().get(index).kind() == SecurityMenu.Kind.PLAYER && x >= -1 && x < MARK + 1;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int index = rowAt(event.x(), event.y());
        if (index >= 0 && event.button() == 0 && overMark(index, event.x()) && minecraft != null
                && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, SecurityMenu.TRUST_BUTTON + index);
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private void sendName() {
        EditBox box = name;
        if (box != null && StringUtil.isValidPlayerName(box.getValue())) {
            Platform.get().network().sendToServer(new SecurityPayloads.AddPlayer(menu.containerId, box.getValue()));
            box.setValue("");
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        EditBox box = name;
        if (box != null && box.isFocused() && !event.isEscape()) {
            if (event.isConfirmation()) {
                sendName();
                return true;
            }
            // Printable keys arrive through charTyped; this keeps "e" and the hotbar keys from acting on the screen.
            box.keyPressed(event.key(), event.scancode(), event.modifiers());
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        int most = Math.max(0, menu.rows().size() - VISIBLE);
        scroll = Mth.clamp(scroll - (int) Math.signum(scrollY), 0, most);
        return true;
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int xm, int ym) {
        // The panel draws the title; there is no inventory.
    }
}
