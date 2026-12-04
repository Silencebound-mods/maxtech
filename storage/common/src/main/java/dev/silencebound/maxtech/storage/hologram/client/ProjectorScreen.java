package dev.silencebound.maxtech.storage.hologram.client;

import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.AccentFrame;
import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.storage.devicetab.client.DeviceScreen;
import dev.silencebound.maxtech.storage.hologram.ProjectorContent;
import dev.silencebound.maxtech.storage.hologram.ProjectorMenu;
import dev.silencebound.maxtech.storage.hologram.ProjectorSettings;
import dev.silencebound.maxtech.storage.machine.client.MenuClick;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * The projection screen in the Accent Frame style: a stepper row per size, offset and angle (sneak-click for larger
 * steps), the colour, face-player, scanlines and stand-alone switches, the way to the content settings, and lines on
 * the group, its pages, its largest panel and its energy. Every button is a menu button click; the values come from the
 * menu. Client only.
 */
public final class ProjectorScreen extends DeviceScreen<ProjectorMenu> {
    private static final int TOP = 18;
    private static final int ROW = 12;
    private static final int BUTTON = 12;
    /** Stepper buttons are a pixel lower than a row, so neighbouring rows' buttons do not touch. */
    private static final int STEP = ROW - 1;
    private static final int VALUE_X = 92;
    private static final int VALUE_WIDTH = 44;
    private static final ProjectorSettings.Field[] FIELDS = ProjectorSettings.Field.values();
    private static final String[] LABELS = {ProjectorContent.WIDTH_KEY, ProjectorContent.HEIGHT_KEY,
            ProjectorContent.OFFSET_X_KEY, ProjectorContent.OFFSET_Y_KEY, ProjectorContent.DISTANCE_KEY,
            ProjectorContent.YAW_KEY, ProjectorContent.TILT_KEY, ProjectorContent.NEAR_RANGE_KEY};

    public ProjectorScreen(ProjectorMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, ProjectorMenu.WIDTH, ProjectorMenu.HEIGHT);
        this.titleLabelY = -100;
        this.inventoryLabelY = -100;
    }

    /** The page row, under the steppers. */
    private static int pageTop() {
        return TOP + FIELDS.length * ROW;
    }

    private static int switchesTop() {
        return pageTop() + ROW + 2;
    }

    @Override
    protected void init() {
        super.init();
        for (int i = 0; i < FIELDS.length; i++) {
            ProjectorSettings.Field field = FIELDS[i];
            int y = topPos + TOP + i * ROW;
            addRenderableWidget(
                    new AccentButton(leftPos + VALUE_X - BUTTON - 2, y, BUTTON, STEP, Component.literal("-"),
                            () -> MenuClick.send(menu, ProjectorMenu.stepId(field, false, Screen.hasShiftDown())))
                            .tooltip(Component.translatable(ProjectorContent.STEP_TIP_KEY)));
            addRenderableWidget(
                    new AccentButton(leftPos + VALUE_X + VALUE_WIDTH + 2, y, BUTTON, STEP, Component.literal("+"),
                            () -> MenuClick.send(menu, ProjectorMenu.stepId(field, true, Screen.hasShiftDown())))
                            .tooltip(Component.translatable(ProjectorContent.STEP_TIP_KEY)));
        }
        int y = topPos + switchesTop();
        int half = (imageWidth - 20) / 2;
        addRenderableWidget(MenuClick.button(leftPos + 8, y, half, BUTTON + 2,
                () -> Component.translatable(
                        menu.facePlayer() ? ProjectorContent.FACE_PLAYER_KEY : ProjectorContent.FIXED_KEY),
                menu, ProjectorMenu.TOGGLE_FACE));
        addRenderableWidget(MenuClick.button(leftPos + 12 + half, y, half, BUTTON + 2,
                () -> Component
                        .translatable(menu.scanlines() ? ProjectorContent.SCANLINES_KEY : ProjectorContent.PLAIN_KEY),
                menu, ProjectorMenu.TOGGLE_SCANLINES));
        addRenderableWidget(MenuClick.button(leftPos + 8, y + 18, half, BUTTON + 2,
                () -> Component
                        .translatable(menu.standalone() ? ProjectorContent.ALONE_KEY : ProjectorContent.MERGED_KEY),
                menu, ProjectorMenu.TOGGLE_STANDALONE));
        addRenderableWidget(MenuClick.button(leftPos + 12 + half, y + 18, half, BUTTON + 2,
                () -> Component.translatable(ProjectorContent.COLOUR_KEY), menu, ProjectorMenu.CYCLE_COLOUR));
        addRenderableWidget(MenuClick
                .button(leftPos + 8, y + 36, half, BUTTON + 2,
                        () -> Component.translatable(menu.style().translationKey()), menu, ProjectorMenu.CYCLE_STYLE)
                .tooltip(Component.translatable(ProjectorContent.STYLE_TIP_KEY)));
        addRenderableWidget(MenuClick.button(leftPos + 12 + half, y + 36, half, BUTTON + 2,
                () -> Component.translatable(ProjectorContent.CONTENT_KEY), menu, ProjectorMenu.OPEN_CONTENT));
        addRenderableWidget(
                MenuClick
                        .button(leftPos + 8, y + 51, imageWidth - 16, BUTTON + 2,
                                () -> Component.translatable(ProjectorContent.PRESS_KEY,
                                        Component.translatable(menu.pressLevel().translationKey())),
                                menu, ProjectorMenu.CYCLE_PRESS)
                        .tooltip(Component.translatable(ProjectorContent.PRESS_TIP_KEY)));
        // The page row: remove and add beside the label, previous and next as a stepper.
        int pageY = topPos + pageTop();
        addRenderableWidget(new AccentButton(leftPos + VALUE_X - 2 * BUTTON - 6, pageY, BUTTON, STEP,
                Component.literal("x"), () -> MenuClick.send(menu, ProjectorMenu.PAGE_REMOVE))
                .tooltip(Component.translatable(ProjectorContent.PAGE_REMOVE_TIP_KEY)));
        addRenderableWidget(new AccentButton(leftPos + VALUE_X + VALUE_WIDTH + BUTTON + 6, pageY, BUTTON, STEP,
                Component.literal("+"), () -> MenuClick.send(menu, ProjectorMenu.PAGE_ADD))
                .tooltip(Component.translatable(ProjectorContent.PAGE_ADD_TIP_KEY)));
        addRenderableWidget(new AccentButton(leftPos + VALUE_X - BUTTON - 2, pageY, BUTTON, STEP,
                Component.literal("<"), () -> MenuClick.send(menu, ProjectorMenu.PAGE_PREVIOUS)));
        addRenderableWidget(new AccentButton(leftPos + VALUE_X + VALUE_WIDTH + 2, pageY, BUTTON, STEP,
                Component.literal(">"), () -> MenuClick.send(menu, ProjectorMenu.PAGE_NEXT)));
    }

    @Override
    protected void extractPanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        AccentFrame.panel(graphics, font, leftPos, topPos, imageWidth, imageHeight, title, mouseX, mouseY);
        // The colour button's swatch.
        int y = topPos + switchesTop() + 18;
        int x = leftPos + imageWidth - 20;
        graphics.fill(x, y + 3, x + 8, y + 11, 0xFF000000 | menu.colour());
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int xm, int ym) {
        for (int i = 0; i < FIELDS.length; i++) {
            int y = TOP + i * ROW + 2;
            AccentFrame.text(graphics, font, Component.translatable(LABELS[i]), 8, y, VALUE_X - BUTTON - 12,
                    AccentFrame.label(), xm, ym);
            Component value = value(FIELDS[i], menu.value(FIELDS[i]));
            AccentFrame.text(graphics, font, value, VALUE_X + (VALUE_WIDTH - font.width(value)) / 2, y, VALUE_WIDTH,
                    AccentFrame.text(), xm, ym);
        }
        int pageY = pageTop() + 2;
        AccentFrame.text(graphics, font, Component.translatable(ProjectorContent.PAGE_KEY), 8, pageY,
                VALUE_X - 2 * BUTTON - 16, AccentFrame.label(), xm, ym);
        Component page = Component.literal((menu.page() + 1) + " / " + menu.pageCount());
        AccentFrame.text(graphics, font, page, VALUE_X + (VALUE_WIDTH - font.width(page)) / 2, pageY, VALUE_WIDTH,
                AccentFrame.text(), xm, ym);
        int y = switchesTop() + 66;
        AccentFrame.text(graphics, font, Component.translatable(ProjectorContent.GROUP_KEY, menu.columns(), menu.rows(),
                menu.capWidth(), menu.capHeight()), 8, y, imageWidth - 16, AccentFrame.label(), xm, ym);
        // A dark projector shows that instead of its draw.
        AccentFrame.text(graphics, font,
                menu.lit()
                        ? Component.translatable(ProjectorContent.ENERGY_KEY, InfoFormat.number(menu.drawPerSecond()))
                        : Component.translatable(ProjectorContent.DARK_KEY),
                8, y + 9, imageWidth - 16, AccentFrame.label(), xm, ym);
    }

    /** Sizes in blocks, offsets in blocks with one decimal (they are tenths), angles in degrees. */
    private static Component value(ProjectorSettings.Field field, int value) {
        return switch (field) {
            case WIDTH, HEIGHT -> Component.literal(Integer.toString(value));
            case OFFSET_X, OFFSET_Y, DISTANCE ->
                Component.literal((value < 0 ? "-" : "") + Math.abs(value) / 10 + "." + Math.abs(value) % 10);
            case YAW, TILT -> Component.translatable(ProjectorContent.DEGREES_KEY, value);
            case NEAR_RANGE -> Component.literal(Integer.toString(value));
        };
    }
}
