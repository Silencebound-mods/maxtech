package dev.silencebound.maxtech.storage.display.client;

import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.display.DisplayMenu;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplayTemplateSave;
import dev.silencebound.maxtech.storage.display.DisplayTemplateUpdate;
import dev.silencebound.maxtech.storage.display.DisplayUpdate;
import dev.silencebound.maxtech.storage.display.DisplayView;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate;
import dev.silencebound.maxtech.storage.display.template.TemplateTexts;
import dev.silencebound.maxtech.storage.display.template.Templates;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec2;
import org.jspecify.annotations.Nullable;

/**
 * The template editor of a display ("Edit as text"), opened from the settings GUI over the still open display menu: a
 * text box with the template, the first problem (line and column) or the counts against the limits under it, and the
 * face beside it as the world draws it ({@link ScreenPainter} through the settings preview). The preview shows the live
 * value of each placeholder the saved template has too, and "?" for a new one until it is saved. Saving sends
 * {@link DisplayTemplateSave}, which makes the display a custom one; the server checks it again. Escape goes back to
 * the settings. Client only.
 */
public final class DisplayTemplateScreen extends Screen {
    public static final int WIDTH = 320;
    public static final int HEIGHT = 206;
    private static final int PAD = 8;
    private static final int BOX_Y = 18;
    private static final int BOX_W = 184;
    private static final int BOX_H = 136;
    private static final int PREVIEW_X = PAD + BOX_W + 8;
    private static final int PREVIEW_W = WIDTH - PREVIEW_X - PAD;
    private static final int PREVIEW_H = BOX_H - 12;
    /** Under the box's own character count. */
    private static final int STATUS_Y = BOX_Y + BOX_H + 14;
    private static final int BUTTONS_Y = HEIGHT - 22;
    private static final int PROBLEM_COLOUR = 0xFFE05A5A;

    private final DisplayMenu menu;
    private final Screen parent;
    private final String initial;
    private String text;
    private int left;
    private int top;
    private @Nullable MultiLineEditBox box;
    private DisplayTemplate parsed = DisplayTemplate.parse("", 1, 0, id -> false);
    /** The saved template's slots, to show their live values for the same placeholders in the edited one. */
    private List<DisplayTemplate.Slot> savedSlots = List.of();
    private final DisplayView preview = new DisplayView();
    private int previewFor = -1;

    /** An editor starting from {@code initial} (the saved template, or one made from the preset). */
    public DisplayTemplateScreen(DisplayMenu menu, Screen parent, String initial) {
        super(Component.translatable(TemplateTexts.TITLE));
        this.menu = menu;
        this.parent = parent;
        this.initial = initial;
        this.text = initial;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        left = (width - WIDTH) / 2;
        top = AccentFrame.top(height, HEIGHT);
        if (minecraft != null && minecraft.level != null) {
            DisplaySettings settings = menu.clientSettings(minecraft.level);
            savedSlots = settings.custom() ? Templates.parse(settings.template()).slots() : List.of();
        }
        MultiLineEditBox editor = MultiLineEditBox.builder().setX(left + PAD).setY(top + BOX_Y)
                .setTextColor(AccentFrame.TEXT).setCursorColor(AccentFrame.TEXT)
                .build(font, BOX_W, BOX_H, Component.translatable(TemplateTexts.TITLE));
        editor.setCharacterLimit(DisplayTemplate.MAX_LENGTH);
        editor.setValue(box == null ? initial : text, true);
        editor.setValueListener(this::changed);
        editor.setTooltip(Tooltip.create(Component.translatable(TemplateTexts.HELP)));
        box = addRenderableWidget(editor);
        setInitialFocus(editor);
        addRenderableWidget(new AccentButton(left + WIDTH - PAD - 124, top + BUTTONS_Y, 60, 14,
                Component.translatable(TemplateTexts.SAVE), this::save)).enabled(() -> parsed.ok());
        addRenderableWidget(new AccentButton(left + WIDTH - PAD - 60, top + BUTTONS_Y, 60, 14,
                Component.translatable(TemplateTexts.CANCEL), this::back));
        changed(editor.getValue());
    }

    /** The text changed: parse it as the server will, and make the preview's values for its placeholders. */
    private void changed(String value) {
        text = value;
        parsed = Templates.parse(value);
        previewFor = -1;
    }

    /** The preview's values: each placeholder's live value while the saved template reads the same, else unknown. */
    private void refreshPreview(@Nullable DisplayView live) {
        int version = live == null ? 0 : live.templateVersion() + 1;
        if (previewFor == version) {
            return;
        }
        previewFor = version;
        preview.update(live == null || live.status() == DisplayUpdate.NO_DATA ? DisplayUpdate.ONLINE : live.status(), 0,
                0);
        List<DisplayTemplateUpdate.Entry> entries = new ArrayList<>();
        List<DisplayTemplate.Slot> slots = parsed.slots();
        long[] values = live == null ? new long[0] : live.templateValues();
        @Nullable
        Item[] items = live == null ? new Item[0] : live.templateItems();
        for (int i = 0; i < slots.size(); i++) {
            int saved = savedSlots.indexOf(slots.get(i));
            if (saved >= 0 && saved < values.length) {
                entries.add(new DisplayTemplateUpdate.Entry(i, values[saved], Optional.ofNullable(items[saved])));
            }
        }
        preview.template(new DisplayTemplateUpdate(BlockPos.ZERO, -1, slots.size(), true, entries));
    }

    private void save() {
        if (!parsed.ok()) {
            return;
        }
        Platform.get().network().sendToServer(new DisplayTemplateSave(menu.containerId, text));
        back();
    }

    @Override
    public void tick() {
        super.tick();
        if (minecraft != null && (minecraft.player == null || minecraft.player.containerMenu != menu)) {
            minecraft.setScreen(null);
        }
    }

    /** Escape goes back to the settings instead of closing the menu. */
    @Override
    public void onClose() {
        back();
    }

    private void back() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        AccentFrame.panel(graphics, font, left, top, WIDTH, HEIGHT, title, mouseX, mouseY);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        AccentFrame.text(graphics, font, Component.translatable(TemplateTexts.PREVIEW), left + PREVIEW_X, top + BOX_Y,
                PREVIEW_W, AccentFrame.LABEL, mouseX, mouseY);
        extractPreview(graphics);
        AccentFrame.text(graphics, font, status(), left + PAD, top + STATUS_Y, WIDTH - 2 * PAD,
                parsed.ok() ? AccentFrame.LABEL : PROBLEM_COLOUR, mouseX, mouseY);
    }

    /** The first problem with its place, or how much of the limits the template uses. */
    private Component status() {
        if (!parsed.ok()) {
            return problem(parsed.problems().getFirst());
        }
        return Component.translatable(TemplateTexts.OK, parsed.lines().size(),
                StorageServerConfig.DISPLAY_TEMPLATE_LINES.getAsInt(), parsed.slots().size(),
                StorageServerConfig.DISPLAY_TEMPLATE_PLACEHOLDERS.getAsInt());
    }

    /** {@code problem} as the error line shows it. */
    static Component problem(DisplayTemplate.Problem problem) {
        Component what = problem.code().equals(DisplayTemplate.USAGE)
                ? Component.translatable(TemplateTexts.usage(problem.detail()))
                : Component.translatable(problem.translationKey(), problem.detail());
        return Component.translatable(TemplateTexts.AT, problem.line(), problem.column(), what);
    }

    /** The face as the wall shows it, in the screen's proportions, through the settings preview's painter. */
    private void extractPreview(GuiGraphicsExtractor graphics) {
        if (minecraft == null || minecraft.level == null) {
            return;
        }
        Vec2 size = menu.clientSize(minecraft.level);
        int areaY = top + BOX_Y + 12;
        float scale = Math.min(PREVIEW_W / Math.max(0.1F, size.x), PREVIEW_H / Math.max(0.1F, size.y));
        int w = Math.max(8, (int) (size.x * scale));
        int h = Math.max(8, (int) (size.y * scale));
        int x0 = left + PREVIEW_X + (PREVIEW_W - w) / 2;
        int y0 = areaY + (PREVIEW_H - h) / 2;
        graphics.fill(x0 - 1, y0 - 1, x0 + w + 1, y0 + h + 1, AccentFrame.SLOT_EDGE);
        graphics.fill(x0, y0, x0 + w, y0 + h, 0xFF0A1418);
        if (parsed.lines().isEmpty()) {
            return;
        }
        refreshPreview(menu.clientView(minecraft.level));
        DisplaySettings settings = menu.clientSettings(minecraft.level).withTemplate(text);
        graphics.submitPictureInPictureRenderState(new DisplayPreviewState(settings, preview,
                minecraft.level.getGameTime(), x0, y0, x0 + w, y0 + h, scale, graphics.peekScissorStack()));
    }
}
