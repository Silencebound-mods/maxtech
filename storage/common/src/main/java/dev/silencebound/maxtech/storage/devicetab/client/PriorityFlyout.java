package dev.silencebound.maxtech.storage.devicetab.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.client.gui.tab.SideTabs;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.storage.priority.PriorityControl;
import dev.silencebound.maxtech.storage.priority.PriorityEdit;
import dev.silencebound.maxtech.storage.priority.PriorityMenu;
import dev.silencebound.maxtech.storage.priority.PriorityPayloads;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.jspecify.annotations.Nullable;

/**
 * The priority tab's flyout for a menu with the shared priority (drives, bulk drives, storage blocks, subnets,
 * generators, storage buses): the raising steps, a number field and the lowering steps, as compact buttons. A storage
 * device ({@link PriorityMenu#splitsPriority}) gets a link toggle on top and that block twice, insert and extract;
 * while linked, editing one edits both ({@link PriorityEdit}). Every change is a {@link PriorityPayloads.Set} for the
 * open menu, sent as soon as the field holds a valid number; the server checks access and the range (the whole int
 * range). Client only.
 */
public final class PriorityFlyout<M extends AbstractContainerMenu & PriorityMenu> implements SideTabs.Flyout {
    private static final int STEP_WIDTH = 32;
    private static final int GAP = 2;
    private static final int ROW = AccentButton.COMPACT_HEIGHT + 4;
    /** One block: raising steps, the field, lowering steps. */
    private static final int BLOCK = 2 * ROW + AccentButton.COMPACT_HEIGHT;
    /** Sign and ten digits. */
    private static final int MAX_CHARS = 11;

    private final M menu;
    private final boolean split;
    private PriorityEdit edit;
    /** What the server was last sent, to send nothing twice. */
    private PriorityEdit sent;
    private final Field insert = new Field(true);
    private final Field extract = new Field(false);
    private @Nullable AccentButton link;
    /** While a field is set from code, its responder must not treat it as typing. */
    private boolean updating;

    public PriorityFlyout(M menu) {
        this.menu = menu;
        this.split = menu.splitsPriority();
        this.edit = synced();
        this.sent = synced();
    }

    private PriorityEdit synced() {
        return new PriorityEdit(menu.priority(), menu.extractPriority(), menu.prioritiesLinked());
    }

    @Override
    public int width() {
        int half = PriorityControl.STEP_COUNT / 2;
        return half * STEP_WIDTH + (half - 1) * GAP;
    }

    @Override
    public int height() {
        return split ? ROW + 2 * (labelHeight() + BLOCK) + ROW - AccentButton.COMPACT_HEIGHT : BLOCK;
    }

    private static int labelHeight() {
        return TextScale.lineHeight(Minecraft.getInstance().font) + 1;
    }

    @Override
    public void init(SideTabs.Rect content, Consumer<AbstractWidget> add) {
        // The values may have changed since the flyout was last open.
        edit = synced();
        sent = synced();
        if (!split) {
            insert.init(content.x(), content.y(), content.width(), add);
            return;
        }
        AccentButton toggle = new AccentButton(content.x(), content.y(), content.width(), AccentButton.COMPACT_HEIGHT,
                linkLabel(), this::toggleLink);
        toggle.setTooltip(Tooltip.create(Component.translatable(PriorityControl.LINK_HELP_KEY)));
        link = toggle;
        add.accept(toggle);
        int y = content.y() + ROW + labelHeight();
        insert.init(content.x(), y, content.width(), add);
        extract.init(content.x(), y + BLOCK + ROW - AccentButton.COMPACT_HEIGHT + labelHeight(), content.width(), add);
    }

    @Override
    public void extract(GuiGraphicsExtractor graphics, Font font, SideTabs.Rect content, int mouseX, int mouseY) {
        if (!split) {
            return;
        }
        int y = content.y() + ROW;
        TextScale.text(graphics, font, Component.translatable(PriorityControl.INSERT_KEY), content.x(), y,
                Accent.palette().label(), false);
        y += labelHeight() + BLOCK + ROW - AccentButton.COMPACT_HEIGHT;
        TextScale.text(graphics, font, Component.translatable(PriorityControl.EXTRACT_KEY), content.x(), y,
                Accent.palette().label(), false);
    }

    @Override
    public void closed() {
        insert.box = null;
        extract.box = null;
        link = null;
    }

    private Component linkLabel() {
        return Component.translatable(edit.linked() ? PriorityControl.LINKED_KEY : PriorityControl.SPLIT_KEY);
    }

    private void toggleLink() {
        edit.linked(!edit.linked());
        AccentButton toggle = link;
        if (toggle != null) {
            toggle.setMessage(linkLabel());
        }
        showValues();
        send();
    }

    /** Puts the edited values into the fields without treating that as typing. */
    private void showValues() {
        updating = true;
        insert.show(edit.insert());
        extract.show(edit.extract());
        updating = false;
    }

    /** Digits with an optional leading minus; the empty field and a lone minus are allowed while typing. */
    static boolean allowed(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (!(Character.isDigit(c) || (c == '-' && i == 0))) {
                return false;
            }
        }
        return true;
    }

    private @Nullable Integer parse(String value) {
        if (value.isEmpty() || value.equals("-")) {
            return null;
        }
        try {
            // Up to 11 characters fit a long; a number beyond the int range stops at its end.
            return (int) Math.clamp(Long.parseLong(value), menu.minPriority(), menu.maxPriority());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void send() {
        if (edit.insert() == sent.insert() && edit.extract() == sent.extract() && edit.linked() == sent.linked()) {
            return;
        }
        sent = new PriorityEdit(edit.insert(), edit.extract(), edit.linked());
        Platform.get().network()
                .sendToServer(new PriorityPayloads.Set(menu.containerId, edit.insert(), edit.extract(), edit.linked()));
    }

    /** One priority's block: raising steps, the field, lowering steps. */
    private final class Field {
        private final boolean isInsert;
        private @Nullable EditBox box;

        Field(boolean isInsert) {
            this.isInsert = isInsert;
        }

        private int value() {
            return isInsert ? edit.insert() : edit.extract();
        }

        void init(int x, int y, int width, Consumer<AbstractWidget> add) {
            int half = PriorityControl.STEP_COUNT / 2;
            for (int i = 0; i < half; i++) {
                int stepX = x + i * (STEP_WIDTH + GAP);
                // Raising steps on top, smallest first; lowering steps below, smallest first.
                add.accept(step(stepX, y, half + i));
                add.accept(step(stepX, y + 2 * ROW, half - 1 - i));
            }
            EditBox field = new EditBox(Minecraft.getInstance().font, x, y + ROW, width, AccentButton.COMPACT_HEIGHT,
                    Component.translatable(
                            isInsert || !split ? PriorityControl.TITLE_KEY : PriorityControl.EXTRACT_KEY));
            field.setMaxLength(MAX_CHARS);
            field.setFilter(PriorityFlyout::allowed);
            field.setValue(Integer.toString(value()));
            field.setResponder(this::typed);
            field.setTextColor(Accent.theme().text());
            box = field;
            add.accept(field);
        }

        void show(int value) {
            EditBox field = box;
            String text = Integer.toString(value);
            if (field != null && !field.getValue().equals(text)) {
                field.setValue(text);
            }
        }

        private AccentButton step(int x, int y, int step) {
            return new AccentButton(x, y, STEP_WIDTH, AccentButton.COMPACT_HEIGHT,
                    Component.literal(PriorityControl.stepLabel(step)), () -> add(PriorityControl.step(step)));
        }

        private void typed(String value) {
            if (updating) {
                return;
            }
            Integer parsed = parse(value);
            if (parsed != null) {
                set(parsed);
                // Linked, the other field follows; this one keeps what is being typed.
                updating = true;
                (isInsert ? extract : insert).show(isInsert ? edit.extract() : edit.insert());
                updating = false;
                send();
            }
        }

        private void add(int step) {
            EditBox field = box;
            Integer parsed = field == null ? null : parse(field.getValue());
            int next = Math.clamp(PriorityControl.add(parsed == null ? value() : parsed, step), menu.minPriority(),
                    menu.maxPriority());
            set(next);
            showValues();
            send();
        }

        private void set(int value) {
            if (isInsert) {
                edit.insert(value);
            } else {
                edit.extract(value);
            }
        }
    }
}
