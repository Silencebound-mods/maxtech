package dev.silencebound.maxtech.storage.display.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractScreen;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.CharacterEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.KeyEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.display.DisplayMenu;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplayTemplateReply;
import dev.silencebound.maxtech.storage.display.DisplayTemplateSave;
import dev.silencebound.maxtech.storage.display.DisplayTemplateUpdate;
import dev.silencebound.maxtech.storage.display.DisplayUpdate;
import dev.silencebound.maxtech.storage.display.DisplayView;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate;
import dev.silencebound.maxtech.storage.display.template.LayoutScript;
import dev.silencebound.maxtech.storage.display.template.TemplateCompletion;
import dev.silencebound.maxtech.storage.display.template.TemplateTexts;
import dev.silencebound.maxtech.storage.display.template.Templates;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec2;
import org.jspecify.annotations.Nullable;

/**
 * The template editor of a display ("Edit as text"), opened from the settings GUI over the still open display menu: a
 * text box with the template, the first problem (line and column) or the counts against the limits under it, and the
 * face beside it as the world draws it ({@link ScreenPainter} through the settings preview). The preview shows the live
 * value of each placeholder the saved template has too, and "?" for a new one until it is saved. While typing inside
 * braces a small list under the cursor suggests names, items and tags (Up and Down pick, Tab or Enter takes one, Escape
 * hides it). Saving sends {@link DisplayTemplateSave} and waits for the server's {@link DisplayTemplateReply}: back to
 * the settings when saved, the server's reason on the error line when refused. Escape goes back to the settings. What
 * the frame draws is made on input, updates and ticks, not per frame. Client only.
 */
public final class DisplayTemplateScreen extends ExtractScreen {
    public static final int WIDTH = 320;
    public static final int HEIGHT = 206;
    private static final int PAD = 8;
    private static final int BOX_Y = 18;
    private static final int BOX_W = 184;
    private static final int BOX_H = 136;
    /** A wide display (this many times wider than tall) gets the preview under a shorter editor, full width. */
    private static final float WIDE = 2.0F;
    private static final int WIDE_BOX_H = 64;
    private static final int HELP_BUTTON_W = 14;
    /** Under the box's own character count. */
    private static final int STATUS_Y = BOX_Y + BOX_H + 14;
    private static final int BUTTONS_Y = HEIGHT - 22;
    /** Ticks to wait for the server's answer to a save before the button works again. */
    private static final int REPLY_TICKS = 100;
    private static final int SUGGESTION_ROW = 10;

    private final DisplayMenu menu;
    private final Screen parent;
    private final String initial;
    private final Component previewLabel = Component.translatable(TemplateTexts.PREVIEW);
    private String text;
    private int left;
    private int top;
    /**
     * The editor's and the preview's places, in panel coordinates; the wide layout moves the preview under the editor.
     */
    private int boxW = BOX_W;
    private int boxH = BOX_H;
    private int previewX = PAD + BOX_W + 8;
    private int previewY = BOX_Y;
    private int previewW = WIDTH - previewX - PAD;
    private int previewH = BOX_H - 12;
    private boolean showHelp;
    private int helpScroll;
    private List<FormattedCharSequence> helpLines = List.of();
    private @Nullable TemplateEditBox box;
    private DisplayTemplate parsed = DisplayTemplate.parse("", 1, 0, id -> false);
    /** The text as a layout script while it starts with {@link LayoutScript#MARKER}, else null. */
    private @Nullable LayoutScript script;
    /** The saved template's slots, to show their live values for the same placeholders in the edited one. */
    private List<DisplayTemplate.Slot> savedSlots = List.of();
    private final DisplayView preview = new DisplayView();
    private int previewFor = -1;
    /** The settings the preview draws: the display's with the edited text, made again when either changes. */
    private @Nullable DisplaySettings previewBase;
    private @Nullable String previewText;
    private DisplaySettings previewSettings = DisplaySettings.DEFAULT;
    private Vec2 size = new Vec2(1, 1);
    private Component status = Component.empty();
    private int statusColour = AccentFrame.label();
    /** The reason the server gave for refusing the last save, until the text changes. */
    private @Nullable Component refused;
    private boolean saving;
    private int savedAt;
    private int repliesSeen;
    private int ticks;

    private TemplateCompletion.Context context = TemplateCompletion.Context.NONE;
    private List<String> suggestions = List.of();
    private List<FormattedCharSequence> suggestionTexts = List.of();
    private int suggestionWidth;
    private int selected;
    private boolean suggesting;
    private @Nullable String seenValue;
    private int seenCursor = -1;
    private int popupX;
    private int popupY;
    private @Nullable List<String> items;
    private @Nullable List<String> tags;
    private static final List<String> NAMES = TemplateCompletion.names();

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
            savedSlots = settings.custom() ? Templates.slots(settings.template()) : List.of();
            size = menu.clientSize(minecraft.level);
        }
        boolean wide = size.x >= WIDE * size.y;
        boxW = wide ? WIDTH - 2 * PAD : BOX_W;
        boxH = wide ? WIDE_BOX_H : BOX_H;
        previewX = wide ? PAD : PAD + BOX_W + 8;
        previewY = wide ? BOX_Y + WIDE_BOX_H + 4 : BOX_Y;
        previewW = WIDTH - previewX - PAD;
        previewH = (wide ? STATUS_Y - 2 : BOX_Y + BOX_H) - previewY - 12;
        TemplateEditBox editor = new TemplateEditBox(font, left + PAD, top + BOX_Y, boxW, boxH,
                Component.translatable(TemplateTexts.TITLE), AccentFrame.text(), AccentFrame.text());
        editor.setCharacterLimit(DisplayTemplate.MAX_LENGTH);
        editor.setValue(box == null ? initial : text);
        editor.setValueListener(this::changed);
        editor.setTooltip(Tooltip.create(Component.translatable(TemplateTexts.HELP)));
        box = addRenderableWidget(editor);
        setInitialFocus(editor);
        AccentButton help = addRenderableWidget(new AccentButton(left + previewX + previewW - HELP_BUTTON_W,
                top + previewY - 2, HELP_BUTTON_W, 12, Component.literal("?"), this::toggleHelp));
        help.setTooltip(Tooltip.create(Component.translatable(TemplateTexts.HELP_BUTTON)));
        helpLines = font.split(
                Component.translatable(TemplateTexts.HELP).append(" ").append(
                        Component.translatable(TemplateTexts.HELP_NAMES, String.join(", ", DisplayTemplate.NAMES))),
                previewW - 6);
        addRenderableWidget(new AccentButton(left + WIDTH - PAD - 124, top + BUTTONS_Y, 60, 14,
                Component.translatable(TemplateTexts.SAVE), this::save)).enabled(() -> ok() && !saving);
        AccentButton toScript = addRenderableWidget(new AccentButton(left + PAD, top + BUTTONS_Y, 90, 14,
                Component.translatable(TemplateTexts.ADVANCED), this::toScript));
        toScript.setTooltip(Tooltip.create(Component.translatable(TemplateTexts.ADVANCED_TIP)));
        toScript.enabled(() -> script == null && !saving);
        addRenderableWidget(new AccentButton(left + WIDTH - PAD - 60, top + BUTTONS_Y, 60, 14,
                Component.translatable(TemplateTexts.CANCEL), this::back));
        changed(editor.getValue());
        seenValue = null;
        closeSuggestions();
    }

    private void toggleHelp() {
        showHelp = !showHelp;
        helpScroll = 0;
    }

    /** The help lines that fit the preview's box. */
    private int helpRows() {
        return Math.max(1, previewH / 9);
    }

    /** The text changed: parse it as the server will, and make the preview's values for its placeholders. */
    private void changed(String value) {
        text = value;
        script = LayoutScript.isScript(value) ? Templates.parseScript(value) : null;
        parsed = script == null ? Templates.parse(value) : DisplayTemplate.parse("", 1, 0, id -> false);
        previewFor = -1;
        refused = null;
        updateStatus();
    }

    /** Whether the text may be saved, as a template or a script. */
    private boolean ok() {
        LayoutScript current = script;
        return current == null ? parsed.ok() : current.ok();
    }

    /** The placeholders of the text, as a template or a script. */
    private List<DisplayTemplate.Slot> slots() {
        LayoutScript current = script;
        return current == null ? parsed.slots() : current.slots();
    }

    /** Turns the template into the layout script that shows the same, the advanced mode. */
    private void toScript() {
        TemplateEditBox editor = box;
        if (editor == null || script != null) {
            return;
        }
        editor.setValue(LayoutScript.fromTemplate(text));
        closeSuggestions();
    }

    /** The line under the box: saving, the server's refusal, the first problem, or the counts against the limits. */
    private void updateStatus() {
        LayoutScript current = script;
        boolean problem = refused != null || !ok();
        statusColour = problem && !saving ? Accent.palette().red() : AccentFrame.label();
        Component reason = refused;
        if (saving) {
            status = Component.translatable(TemplateTexts.SAVING);
        } else if (reason != null) {
            status = reason;
        } else if (!ok()) {
            List<DisplayTemplate.Problem> problems = current == null ? parsed.problems() : current.problems();
            Component first = TemplateTexts.problem(problems.getFirst());
            status = problems.size() > 1
                    ? Component.translatable(TemplateTexts.MORE_PROBLEMS, first, problems.size() - 1)
                    : first;
        } else if (current != null) {
            status = Component.translatable(TemplateTexts.OK, current.lines(),
                    StorageServerConfig.DISPLAY_TEMPLATE_LINES.getAsInt(), current.used(),
                    StorageServerConfig.DISPLAY_TEMPLATE_PLACEHOLDERS.getAsInt());
        } else {
            status = Component.translatable(TemplateTexts.OK, parsed.lines().size(),
                    StorageServerConfig.DISPLAY_TEMPLATE_LINES.getAsInt(), parsed.used(),
                    StorageServerConfig.DISPLAY_TEMPLATE_PLACEHOLDERS.getAsInt());
        }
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
        List<DisplayTemplate.Slot> slots = slots();
        long[] values = live == null ? new long[0] : live.templateValues();
        @Nullable
        Item[] shown = live == null ? new Item[0] : live.templateItems();
        for (int i = 0; i < slots.size(); i++) {
            int saved = savedSlots.indexOf(slots.get(i));
            if (saved >= 0 && saved < values.length) {
                entries.add(new DisplayTemplateUpdate.Entry(i, values[saved], Optional.ofNullable(shown[saved])));
            }
        }
        preview.template(new DisplayTemplateUpdate(BlockPos.ZERO, -1, slots.size(), true, entries));
    }

    private void save() {
        if (!ok() || saving) {
            return;
        }
        saving = true;
        savedAt = ticks;
        repliesSeen = menu.templateReplies();
        closeSuggestions();
        Platform.get().network().sendToServer(new DisplayTemplateSave(menu.containerId, text));
        updateStatus();
    }

    @Override
    public void tick() {
        super.tick();
        ticks++;
        if (minecraft == null) {
            return;
        }
        if (minecraft.player == null || minecraft.player.containerMenu != menu) {
            minecraft.setScreen(null);
            return;
        }
        if (minecraft.level != null) {
            size = menu.clientSize(minecraft.level);
        }
        if (!saving) {
            return;
        }
        DisplayTemplateReply reply = menu.templateReply();
        if (menu.templateReplies() != repliesSeen && reply != null) {
            saving = false;
            if (reply.saved()) {
                back();
                return;
            }
            refused = reply.reason();
            updateStatus();
        } else if (ticks - savedAt > REPLY_TICKS) {
            saving = false;
            updateStatus();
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
    public boolean keyPressed(KeyEvent event) {
        if (!suggestions.isEmpty()) {
            if (event.isUp() || event.isDown()) {
                selected = Math.floorMod(selected + (event.isUp() ? -1 : 1), suggestions.size());
                return true;
            }
            if (event.isCycleFocus() || event.isConfirmation()) {
                accept(selected);
                return true;
            }
            if (event.isEscape()) {
                closeSuggestions();
                return true;
            }
        }
        boolean used = super.keyPressed(event);
        refreshSuggestions();
        return used;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        boolean used = super.charTyped(event);
        refreshSuggestions();
        return used;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!suggestions.isEmpty() && event.x() >= popupX && event.x() < popupX + suggestionWidth && event.y() >= popupY
                && event.y() < popupY + suggestions.size() * SUGGESTION_ROW + 2) {
            accept(Math.clamp((int) (event.y() - popupY - 1) / SUGGESTION_ROW, 0, suggestions.size() - 1));
            return true;
        }
        boolean used = super.mouseClicked(event, doubleClick);
        refreshSuggestions();
        return used;
    }

    /** Puts suggestion {@code index} in place of the typed word, then suggests for the next word. */
    private void accept(int index) {
        TemplateEditBox editor = box;
        if (editor == null || index < 0 || index >= suggestions.size()) {
            return;
        }
        String value = editor.getValue();
        int cursor = editor.cursor();
        char next = cursor < value.length() ? value.charAt(cursor) : 0;
        editor.replaceBeforeCursor(context.start(),
                TemplateCompletion.insertion(context, suggestions.get(index), next));
        suggesting = true;
        refreshSuggestions();
    }

    private void closeSuggestions() {
        suggesting = false;
        suggestions = List.of();
        suggestionTexts = List.of();
    }

    /**
     * After input: what the word at the cursor completes and its best candidates. The list opens when the text changes
     * and follows the cursor while open.
     */
    // The value is replaced on every change, so identity says whether it is the one already seen.
    @SuppressWarnings("ReferenceEquality")
    private void refreshSuggestions() {
        TemplateEditBox editor = box;
        if (editor == null || saving) {
            return;
        }
        String value = editor.getValue();
        int cursor = editor.cursor();
        if (value == seenValue && cursor == seenCursor) {
            return;
        }
        if (value != seenValue && seenValue != null) {
            suggesting = true;
        }
        seenValue = value;
        seenCursor = cursor;
        context = script == null ? TemplateCompletion.at(value, cursor) : TemplateCompletion.atScript(value, cursor);
        List<String> pool = switch (context.need()) {
            case NAME -> NAMES;
            case INNER_NAME -> DisplayTemplate.NAMES;
            case ITEM -> items();
            case ITEM_OR_TAG -> context.prefix().startsWith("#") ? tags() : items();
            case WORD, KEYWORD -> context.choices();
            case NONE -> List.of();
        };
        List<String> ranked = suggesting && !pool.isEmpty()
                ? TemplateCompletion.rank(context.prefix(), pool, TemplateCompletion.LIMIT)
                : List.<String>of();
        if (ranked.size() == 1 && ranked.getFirst().equalsIgnoreCase(context.prefix())) {
            ranked = List.of();
        }
        if (ranked.isEmpty()) {
            closeSuggestions();
            suggesting = context.need() != TemplateCompletion.Need.NONE;
            return;
        }
        suggestions = ranked;
        List<FormattedCharSequence> texts = new ArrayList<>(ranked.size());
        int widest = 0;
        for (String suggestion : ranked) {
            FormattedCharSequence line = FormattedCharSequence.forward(suggestion, Style.EMPTY);
            texts.add(line);
            widest = Math.max(widest, font.width(line));
        }
        suggestionTexts = texts;
        suggestionWidth = widest + 6;
        selected = 0;
        popupX = Math.clamp(editor.cursorScreenX(), 0, Math.max(0, width - suggestionWidth));
        popupY = Math.clamp(editor.cursorScreenBottom() + 1, editor.getY(), editor.getBottom());
    }

    /** Every item id of the client's registry but air, sorted; made on first use. */
    private List<String> items() {
        List<String> out = items;
        if (out == null) {
            out = new ArrayList<>(BuiltInRegistries.ITEM.size());
            for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
                if (!id.getPath().equals("air")) {
                    out.add(id.toString());
                }
            }
            out.sort(null);
            items = out;
        }
        return out;
    }

    /** Every item tag the client knows, as {@code #namespace:path}, sorted; made on first use. */
    private List<String> tags() {
        List<String> out = tags;
        if (out == null) {
            List<String> made = new ArrayList<>();
            BuiltInRegistries.ITEM.getTagNames().forEach(tag -> made.add("#" + tag.location()));
            made.sort(null);
            tags = made;
            out = made;
        }
        return out;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        AccentFrame.panel(graphics, font, left, top, WIDTH, HEIGHT, title, mouseX, mouseY);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        AccentFrame.text(graphics, font, previewLabel, left + previewX, top + previewY, previewW - HELP_BUTTON_W - 4,
                AccentFrame.label(), mouseX, mouseY);
        if (showHelp) {
            extractHelp(graphics);
        } else {
            extractPreview(graphics);
        }
        AccentFrame.text(graphics, font, status, left + PAD, top + STATUS_Y, WIDTH - 2 * PAD, statusColour, mouseX,
                mouseY);
        extractSuggestions(graphics);
    }

    /** The syntax help in the preview's place: the placeholders and the names, scrolled with the wheel. */
    private void extractHelp(GuiGraphicsExtractor graphics) {
        int x = left + previewX;
        int y = top + previewY + 12;
        graphics.fill(x, y, x + previewW, y + previewH, AccentFrame.slotEdge());
        graphics.fill(x + 1, y + 1, x + previewW - 1, y + previewH - 1, AccentFrame.slot());
        int rows = helpRows();
        helpScroll = Math.clamp(helpScroll, 0, Math.max(0, helpLines.size() - rows));
        for (int i = 0; i < rows && helpScroll + i < helpLines.size(); i++) {
            graphics.text(font, helpLines.get(helpScroll + i), x + 3, y + 3 + i * 9, AccentFrame.text(), false);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (showHelp) {
            helpScroll = Math.clamp(helpScroll - (int) Math.signum(scrollY), 0,
                    Math.max(0, helpLines.size() - helpRows()));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /** The suggestion list under the cursor, over everything else. */
    private void extractSuggestions(GuiGraphicsExtractor graphics) {
        if (suggestionTexts.isEmpty()) {
            return;
        }
        graphics.graphics().pose().translate(0.0F, 0.0F, 200.0F);
        int h = suggestionTexts.size() * SUGGESTION_ROW + 2;
        graphics.fill(popupX - 1, popupY - 1, popupX + suggestionWidth + 1, popupY + h + 1, AccentFrame.slotEdge());
        graphics.fill(popupX, popupY, popupX + suggestionWidth, popupY + h,
                Accent.withAlpha(Accent.palette().panel(), 0xF0));
        for (int i = 0; i < suggestionTexts.size(); i++) {
            int y = popupY + 1 + i * SUGGESTION_ROW;
            if (i == selected) {
                graphics.fill(popupX, y, popupX + suggestionWidth, y + SUGGESTION_ROW, AccentFrame.accentDim());
            }
            graphics.text(font, suggestionTexts.get(i), popupX + 3, y + 1,
                    i == selected ? AccentFrame.text() : AccentFrame.label(), false);
        }
    }

    /** The face as the wall shows it, in the screen's proportions, through the settings preview's painter. */
    private void extractPreview(GuiGraphicsExtractor graphics) {
        if (minecraft == null || minecraft.level == null) {
            return;
        }
        int areaY = top + previewY + 12;
        float scale = Math.min(previewW / Math.max(0.1F, size.x), previewH / Math.max(0.1F, size.y));
        int w = Math.max(8, (int) (size.x * scale));
        int h = Math.max(8, (int) (size.y * scale));
        int x0 = left + previewX + (previewW - w) / 2;
        int y0 = areaY + (previewH - h) / 2;
        graphics.fill(x0 - 1, y0 - 1, x0 + w + 1, y0 + h + 1, AccentFrame.slotEdge());
        graphics.fill(x0, y0, x0 + w, y0 + h, 0xFF0A1418);
        LayoutScript current = script;
        if (current == null ? parsed.lines().isEmpty() : current.blocks().isEmpty()) {
            return;
        }
        refreshPreview(menu.clientView(minecraft.level));
        graphics.submitPictureInPictureRenderState(new DisplayPreviewState(previewSettings(minecraft.level), preview,
                minecraft.level.getGameTime(), x0, y0, x0 + w, y0 + h, scale, graphics.peekScissorStack()));
    }

    /** The display's settings with the edited text, made again only when either changed. */
    // The settings and the text are replaced on every change, so identity says whether they are the ones seen.
    @SuppressWarnings("ReferenceEquality")
    private DisplaySettings previewSettings(Level level) {
        DisplaySettings base = menu.clientSettings(level);
        if (base != previewBase || text != previewText) {
            previewBase = base;
            previewText = text;
            previewSettings = base.withTemplate(text);
        }
        return previewSettings;
    }
}
