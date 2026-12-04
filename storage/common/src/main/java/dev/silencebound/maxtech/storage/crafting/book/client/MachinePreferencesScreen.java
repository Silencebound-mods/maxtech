package dev.silencebound.maxtech.storage.crafting.book.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.AccentDropdown;
import dev.silencebound.maxtech.lib.api.client.gui.AccentFrame;
import dev.silencebound.maxtech.lib.api.client.gui.ScrollBar;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.book.BookContent;
import dev.silencebound.maxtech.storage.crafting.book.BookList;
import dev.silencebound.maxtech.storage.crafting.book.PreferencePayloads;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.terminal.client.TerminalScreen;
import dev.silencebound.maxtech.storage.terminal.client.TerminalSubScreen;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * The network's preferred machines (finding design, item 4): pick a category, then order its machines best first with
 * the arrows, take one out with x and put one of the network's other machines in with +; Default brings the list the
 * book starts with back. Every change goes to the server, which checks it and answers with the lists; with less than
 * craft access the lists are view only. Back returns to the Recipe Book with its view. Client only.
 */
public final class MachinePreferencesScreen extends TerminalSubScreen {
    public static final int WIDTH = 256;
    public static final int HEIGHT = 222;
    private static final int MARGIN = 8;
    private static final int LIST_TOP = 56;
    private static final int ROW = Accent.ROW + 4;
    private static final int ROWS = 9;
    private static final int LIST_WIDTH = WIDTH - 2 * MARGIN - 6;
    private static final int BUTTON = 12;
    private static final int RESEND_TICKS = 40;

    private final BookList.View bookView;
    private PreferencePayloads.@Nullable Lists lists;
    private int category;
    private int scroll;
    private int ticks;
    private int askedAt = Integer.MIN_VALUE;

    public MachinePreferencesScreen(TerminalMenu menu, @Nullable TerminalScreen parent, Component terminalTitle,
            BookList.View bookView) {
        super(Component.translatable(BookContent.PREFS_TITLE), menu, parent, terminalTitle, WIDTH, HEIGHT);
        this.bookView = bookView;
    }

    @Override
    protected void init() {
        super.init();
        Component reset = Component.translatable(BookContent.PREFS_RESET);
        Component back = Component.translatable(BookContent.PREFS_BACK);
        int resetWidth = AccentButton.width(font, reset);
        int backWidth = AccentButton.width(font, back);
        int dropdownWidth = WIDTH - 2 * MARGIN - resetWidth - backWidth - 8;
        addRenderableWidget(
                new AccentDropdown(left + MARGIN, top + 20, dropdownWidth, AccentButton.HEIGHT, Component.empty(),
                        () -> categories().size(), () -> category, i -> categoryName(categories().get(i)), i -> {
                            category = i;
                            scroll = 0;
                        }));
        addRenderableWidget(new AccentButton(left + MARGIN + dropdownWidth + 4, top + 20, resetWidth,
                AccentButton.HEIGHT, reset, () -> editable() && current() != null && current().custom(), () -> {
                    PreferencePayloads.Category now = current();
                    if (now != null) {
                        send(now.id(), Optional.empty());
                    }
                }).tooltip(Component.translatable(BookContent.PREFS_RESET_HINT)));
        addRenderableWidget(new AccentButton(left + WIDTH - MARGIN - backWidth, top + 20, backWidth,
                AccentButton.HEIGHT, back, this::toBook));
        addRenderableWidget(
                new ScrollBar(left + MARGIN + LIST_WIDTH + 2, top + LIST_TOP, ROWS * ROW, new ScrollBar.Model() {
                    @Override
                    public int total() {
                        return rows().size();
                    }

                    @Override
                    public int visible() {
                        return ROWS;
                    }

                    @Override
                    public int offset() {
                        return scroll;
                    }

                    @Override
                    public void scrollTo(int offset) {
                        scroll = Math.clamp(offset, 0, ScrollBar.maxOffset(total(), ROWS));
                    }
                }));
        ask();
    }

    private void toBook() {
        if (minecraft != null) {
            minecraft.setScreen(new RecipeBookScreen(menu, parent(), terminalTitle(), bookView));
        }
    }

    @Override
    protected void back() {
        toBook();
    }

    private void ask() {
        askedAt = ticks;
        Platform.get().network().sendToServer(new PreferencePayloads.Ask(menu.containerId));
    }

    private void send(ResourceLocation id, Optional<List<WorkerType>> order) {
        askedAt = ticks;
        Platform.get().network().sendToServer(new PreferencePayloads.Change(menu.containerId, id, order));
    }

    @Override
    public void tick() {
        super.tick();
        ticks++;
        PreferencePayloads.Lists got = PreferencePayloads.received(menu.containerId);
        if (got != null && !got.equals(lists)) {
            lists = got;
            category = Math.clamp(category, 0, Math.max(0, got.categories().size() - 1));
            askedAt = Integer.MIN_VALUE;
        } else if (lists == null && ticks - askedAt > RESEND_TICKS) {
            ask();
        }
    }

    private List<PreferencePayloads.Category> categories() {
        PreferencePayloads.Lists shown = lists;
        return shown == null ? List.of() : shown.categories();
    }

    private PreferencePayloads.@Nullable Category current() {
        List<PreferencePayloads.Category> all = categories();
        return category < all.size() ? all.get(category) : null;
    }

    private boolean editable() {
        PreferencePayloads.Lists shown = lists;
        return shown != null && shown.canEdit();
    }

    /** The rows: the list, best first, then the network's other machines of the category. */
    private List<WorkerType> rows() {
        PreferencePayloads.Category now = current();
        if (now == null) {
            return List.of();
        }
        List<WorkerType> rows = new ArrayList<>(now.order().size() + now.others().size());
        rows.addAll(now.order());
        rows.addAll(now.others());
        return rows;
    }

    /** A category's name: its recipe type's path in words, the mod after it unless it is Minecraft. */
    static Component categoryName(PreferencePayloads.Category category) {
        String path = category.id().getPath().replace('_', ' ').replace('/', ' ');
        String words = path.isEmpty() ? path : path.substring(0, 1).toUpperCase(Locale.ROOT) + path.substring(1);
        return category.id().getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)
                ? Component.literal(words)
                : Component.translatable(BookContent.PREFS_CATEGORY_MOD, words, category.id().getNamespace());
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Math.clamp(scroll - (scrollY > 0 ? 1 : scrollY < 0 ? -1 : 0), 0,
                ScrollBar.maxOffset(rows().size(), ROWS));
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        PreferencePayloads.Category now = current();
        int x = (int) event.x() - left - MARGIN;
        int y = (int) event.y() - top - LIST_TOP;
        if (event.button() == 0 && now != null && editable() && x >= 0 && x < LIST_WIDTH && y >= 0 && y < ROWS * ROW) {
            int index = scroll + y / ROW;
            List<WorkerType> order = new ArrayList<>(now.order());
            int column = (LIST_WIDTH - x) / (BUTTON + 2);
            if (index < order.size()) {
                // Buttons from the right: x, down, up.
                if (column == 0) {
                    order.remove(index);
                } else if (column == 1 && index + 1 < order.size()) {
                    order.add(index + 1, order.remove(index));
                } else if (column == 2 && index > 0) {
                    order.add(index - 1, order.remove(index));
                } else {
                    return true;
                }
                send(now.id(), Optional.of(order));
                return true;
            }
            int other = index - order.size();
            if (other < now.others().size() && column == 0) {
                order.add(now.others().get(other));
                send(now.id(), Optional.of(order));
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        int x = left + MARGIN;
        PreferencePayloads.Category now = current();
        Component hint = lists == null
                ? Component.translatable(BookContent.LOADING)
                : now == null
                        ? Component.translatable(BookContent.PREFS_NONE)
                        : Component.translatable(editable() ? BookContent.PREFS_HINT : BookContent.VIEW_ONLY);
        AccentFrame.text(graphics, font, hint, x, top + 40, LIST_WIDTH, AccentFrame.label(), mouseX, mouseY);
        if (now == null) {
            return;
        }
        List<WorkerType> rows = rows();
        for (int i = 0; i < ROWS && scroll + i < rows.size(); i++) {
            int index = scroll + i;
            int y = top + LIST_TOP + i * ROW;
            boolean ranked = index < now.order().size();
            WorkerType worker = rows.get(index);
            if (within(mouseX, mouseY, x - 1, y, LIST_WIDTH + 1, ROW)) {
                graphics.fill(x - 1, y, x + LIST_WIDTH, y + ROW, Accent.palette().hoverFill());
            }
            String place = ranked ? Integer.toString(index + 1) : "-";
            graphics.text(font, place, x + 2, y + (ROW - 8) / 2, AccentFrame.label(), false);
            RecipeBookScreen.drawWorker(graphics, worker, x + 14, y);
            AccentFrame.text(graphics, font, RecipeBookScreen.workerName(worker), x + 34, y + (ROW - 8) / 2,
                    LIST_WIDTH - 34 - 3 * (BUTTON + 2), ranked ? AccentFrame.text() : AccentFrame.label(), mouseX,
                    mouseY);
            if (!editable()) {
                continue;
            }
            int buttonY = y + (ROW - BUTTON) / 2;
            int right = x + LIST_WIDTH;
            if (ranked) {
                button(graphics, right - (BUTTON + 2), buttonY, "x", BookContent.PREFS_REMOVE_HINT, mouseX, mouseY);
                if (index + 1 < now.order().size()) {
                    button(graphics, right - 2 * (BUTTON + 2), buttonY, "▼", BookContent.PREFS_DOWN_HINT, mouseX,
                            mouseY);
                }
                if (index > 0) {
                    button(graphics, right - 3 * (BUTTON + 2), buttonY, "▲", BookContent.PREFS_UP_HINT, mouseX, mouseY);
                }
            } else {
                button(graphics, right - (BUTTON + 2), buttonY, "+", BookContent.PREFS_ADD_HINT, mouseX, mouseY);
            }
        }
        if (rows.isEmpty()) {
            AccentFrame.text(graphics, font, Component.translatable(BookContent.PREFS_EMPTY), x, top + LIST_TOP + 4,
                    LIST_WIDTH, AccentFrame.label(), mouseX, mouseY);
        }
    }

    private void button(GuiGraphicsExtractor graphics, int x, int y, String label, String hint, int mouseX,
            int mouseY) {
        boolean hovered = within(mouseX, mouseY, x, y, BUTTON, BUTTON);
        AccentFrame.button(graphics, font, x, y, BUTTON, BUTTON, Component.literal(label), hovered);
        if (hovered) {
            graphics.setTooltipForNextFrame(font, Component.translatable(hint), mouseX, mouseY);
        }
    }

    private static boolean within(int mouseX, int mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }
}
