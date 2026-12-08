package dev.silencebound.maxtech.storage.crafting.stock.client;

import dev.silencebound.maxtech.lib.api.machine.RedstoneMode;
import dev.silencebound.maxtech.storage.redstone.RedstoneTexts;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.AccentDropdown;
import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.api.client.gui.ScrollBar;
import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.storage.crafting.client.KeyDisplay;
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import dev.silencebound.maxtech.storage.crafting.stock.StockKeeperMenu;
import dev.silencebound.maxtech.storage.crafting.stock.StockPayloads;
import dev.silencebound.maxtech.storage.crafting.stock.StockRule;
import dev.silencebound.maxtech.storage.crafting.stock.StockTexts;
import dev.silencebound.maxtech.lib.api.client.gui.AccentFrame;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.terminal.client.TerminalScreen;
import dev.silencebound.maxtech.storage.terminal.client.TerminalSubScreen;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The terminal's stock tab (M7 C9): the stock keepers of the terminal's network, one at a time, with their rules listed
 * on the left and the picked rule's settings on the right, the same edits as the keeper's own screen. A rule's item is
 * set from the item in the main hand. Editing needs full access on the network; others see the rules only. The server
 * sends the keepers when the tab opens and after every edit. Items only: a fluid rule shows but its fluid cannot be set
 * here. Client only.
 */
public final class StockTabScreen extends TerminalSubScreen {
    private static final ResourceLocation TAB = MaxtechStorage.id("stock_keepers");
    public static final int WIDTH = 300;
    public static final int HEIGHT = 222;
    private static final int MARGIN = 8;
    private static final int LIST_TOP = 40;
    private static final int ROW = Accent.ROW;
    private static final int LIST_WIDTH = 140;
    /** The rule rows that fit above the Back button, 2 px clear of it. */
    private static final int LIST_ROWS = (HEIGHT - MARGIN - AccentButton.HEIGHT - LayoutCheck.MIN_GAP - LIST_TOP) / ROW;
    /** A rule row's width: the list less its scroll bar. */
    private static final int ROW_WIDTH = LIST_WIDTH - ScrollBar.WIDTH - LayoutCheck.MIN_GAP;
    private static final StockKeeperMenu.Field[] FIELDS = StockKeeperMenu.Field.values();
    private static final RedstoneMode[] REDSTONE = StockRule.REDSTONE_MODES.toArray(new RedstoneMode[0]);
    /** The CPU tiers a rule can ask for: 0 is any. */
    private static final int CPU_TIERS = 4;
    private static final int RIGHT = MARGIN + LIST_WIDTH + 8;
    private static final int RIGHT_WIDTH = WIDTH - RIGHT - MARGIN;

    private int keeper;
    private int rule;
    private int ruleScroll;
    private StockKeeperMenu.Field field = StockKeeperMenu.Field.KEEP;

    public StockTabScreen(TerminalMenu menu, @Nullable TerminalScreen parent, Component terminalTitle) {
        super(Component.translatable(StockTexts.TAB_TITLE), menu, parent, terminalTitle, WIDTH, HEIGHT);
    }

    private StockPayloads.@Nullable Keepers data() {
        return StockPayloads.received(menu.containerId);
    }

    private StockPayloads.@Nullable KeeperView shownKeeper() {
        StockPayloads.Keepers data = data();
        if (data == null || data.keepers().isEmpty()) {
            return null;
        }
        return data.keepers().get(Math.min(keeper, data.keepers().size() - 1));
    }

    private @Nullable StockRule shownRule() {
        StockPayloads.KeeperView view = shownKeeper();
        if (view == null || view.rules().isEmpty()) {
            return null;
        }
        return view.rules().get(Math.min(rule, view.rules().size() - 1));
    }

    private boolean editable() {
        StockPayloads.Keepers data = data();
        return data != null && data.canEdit() && shownRule() != null;
    }

    @Override
    protected ResourceLocation railTab() {
        return TAB;
    }

    @Override
    protected void init() {
        super.init();
        int y = top + 20;
        button(MARGIN, y, 16, () -> Component.literal("<"), () -> shownKeeper() != null, () -> pickKeeper(-1));
        button(MARGIN + LIST_WIDTH - 16, y, 16, () -> Component.literal(">"), () -> shownKeeper() != null,
                () -> pickKeeper(1));
        int x = RIGHT;
        y = top + 64;
        addRenderableWidget(new AccentDropdown(left + x, y, RIGHT_WIDTH, AccentButton.HEIGHT, Component.empty(),
                () -> FIELDS.length, () -> AccentDropdown.indexOf(FIELDS, field),
                i -> Component.translatable(FIELDS[i].translationKey()), i -> field = FIELDS[i])
                .enabled(this::editable));
        y += 18;
        for (int i = 0; i < StockKeeperMenu.STEP_COUNT; i++) {
            int step = i;
            int column = i % 4;
            int row = i / 4;
            int width = (RIGHT_WIDTH - 6) / 4;
            String label = StockKeeperMenu.stepLabel(i);
            button(x + column * (width + 2), y + row * 18, width, () -> Component.literal(label), this::editable,
                    () -> edit(current -> StockPayloads.stepped(current, field, step)));
        }
        y += 40;
        button(x, y, 14, () -> Component.literal("-"), this::editable,
                () -> edit(current -> current.withPriority(current.priority() - 1)));
        button(x + RIGHT_WIDTH - 14, y, 14, () -> Component.literal("+"), this::editable,
                () -> edit(current -> current.withPriority(current.priority() + 1)));
        y += 18;
        addRenderableWidget(new AccentDropdown(left + x, y, RIGHT_WIDTH / 2 - 1, AccentButton.HEIGHT, Component.empty(),
                () -> CPU_TIERS, this::cpuTier, StockTabScreen::cpuLabel,
                tier -> edit(current -> current.withCpuTier(tier))).enabled(this::editable));
        addRenderableWidget(
                new AccentDropdown(left + x + RIGHT_WIDTH / 2 + 1, y, RIGHT_WIDTH / 2 - 1, AccentButton.HEIGHT,
                        Component.empty(), () -> REDSTONE.length, () -> AccentDropdown.indexOf(REDSTONE, redstone()),
                        i -> Component.translatable(RedstoneTexts.key(REDSTONE[i])),
                        i -> edit(current -> current.withRedstone(REDSTONE[i]))).enabled(this::editable));
        y += 18;
        button(x, y, RIGHT_WIDTH / 2 - 1, () -> Component.translatable(StockTexts.SET_HELD), this::editable,
                this::setHeld);
        button(x + RIGHT_WIDTH / 2 + 1, y, RIGHT_WIDTH / 2 - 1, () -> Component.translatable(StockTexts.CLEAR),
                this::editable, () -> edit(current -> current.withKey(Optional.empty())));
        addRenderableWidget(new ScrollBar(left + MARGIN + LIST_WIDTH - ScrollBar.WIDTH, top + LIST_TOP, LIST_ROWS * ROW,
                new ScrollBar.Model() {
                    @Override
                    public int total() {
                        return ruleCount();
                    }

                    @Override
                    public int visible() {
                        return LIST_ROWS;
                    }

                    @Override
                    public int offset() {
                        return ruleScroll;
                    }

                    @Override
                    public void scrollTo(int offset) {
                        ruleScroll = Math.clamp(offset, 0, ScrollBar.maxOffset(ruleCount(), LIST_ROWS));
                    }
                }));
        addBackButton(left + MARGIN, top + HEIGHT - MARGIN - 16);
        Platform.get().network().sendToServer(new StockPayloads.Watch(menu.containerId));
    }

    private void button(int x, int y, int width, Supplier<Component> label, BooleanSupplier enabled, Runnable action) {
        addRenderableWidget(
                AccentButton.dynamic(left + x, y, width, AccentButton.HEIGHT, label, enabled, input -> action.run()));
    }

    private int cpuTier() {
        StockRule current = shownRule();
        return current == null ? 0 : current.cpuTier();
    }

    private static Component cpuLabel(int tier) {
        return tier == 0
                ? Component.translatable(StockTexts.CPU_ANY)
                : Component.translatable(StockTexts.CPU_TIER, tier);
    }

    private RedstoneMode redstone() {
        StockRule current = shownRule();
        return current == null ? RedstoneMode.IGNORE : current.redstone();
    }

    private int ruleCount() {
        StockPayloads.KeeperView view = shownKeeper();
        return view == null ? 0 : view.rules().size();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
            return true;
        }
        ruleScroll = Math.clamp(ruleScroll - (int) Math.signum(scrollY), 0,
                ScrollBar.maxOffset(ruleCount(), LIST_ROWS));
        return true;
    }

    private void pickKeeper(int delta) {
        StockPayloads.Keepers data = data();
        if (data != null && !data.keepers().isEmpty()) {
            int size = data.keepers().size();
            keeper = (Math.min(keeper, size - 1) + delta + size) % size;
            ruleScroll = 0;
        }
    }

    private void setHeld() {
        if (minecraft == null || minecraft.player == null) {
            return;
        }
        ItemStack held = minecraft.player.getMainHandItem();
        if (held.isEmpty()) {
            return;
        }
        StoredKey<?> key = StorageKeys.of(ItemKey.of(held));
        long keep = held.getMaxStackSize();
        edit(current -> StockPayloads.withKey(current, Optional.of(key), keep));
    }

    private void edit(UnaryOperator<StockRule> change) {
        StockPayloads.KeeperView view = shownKeeper();
        StockRule current = shownRule();
        if (view == null || current == null || !editable()) {
            return;
        }
        int index = Math.min(rule, view.rules().size() - 1);
        Platform.get().network()
                .sendToServer(new StockPayloads.Edit(menu.containerId, view.node(), index, change.apply(current)));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        StockPayloads.KeeperView view = shownKeeper();
        if (view != null && event.x() >= left + MARGIN && event.x() < left + MARGIN + ROW_WIDTH
                && event.y() >= top + LIST_TOP && event.y() < top + LIST_TOP + LIST_ROWS * ROW) {
            int row = ruleScroll + (int) ((event.y() - top - LIST_TOP) / ROW);
            if (row < view.rules().size()) {
                rule = row;
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        StockPayloads.Keepers data = data();
        StockPayloads.KeeperView view = shownKeeper();
        if (data == null || view == null) {
            AccentFrame.text(graphics, font, Component.translatable(StockTexts.NO_KEEPERS), left + MARGIN,
                    top + LIST_TOP, WIDTH - 2 * MARGIN, AccentFrame.label(), mouseX, mouseY);
            return;
        }
        int shown = Math.min(keeper, data.keepers().size() - 1);
        AccentFrame.text(graphics, font, Component.translatable(StockTexts.KEEPER, shown + 1, data.keepers().size()),
                left + MARGIN + 22, top + 24, LIST_WIDTH - 44, AccentFrame.label(), mouseX, mouseY);
        int picked = Math.min(rule, view.rules().size() - 1);
        ruleScroll = Math.clamp(ruleScroll, 0, ScrollBar.maxOffset(view.rules().size(), LIST_ROWS));
        for (int i = ruleScroll; i < view.rules().size() && i < ruleScroll + LIST_ROWS; i++) {
            StockRule line = view.rules().get(i);
            int y = top + LIST_TOP + (i - ruleScroll) * ROW;
            if (i == picked) {
                graphics.fill(left + MARGIN, y, left + MARGIN + ROW_WIDTH, y + ROW, AccentFrame.slot());
            }
            boolean filling = (view.filling() & (1 << i)) != 0;
            Component text = line.key().isPresent()
                    ? Component.literal((i + 1) + ". " + InfoFormat.number(line.keep()) + " ")
                            .append(KeyDisplay.name(line.key().get()))
                    : Component.literal((i + 1) + ". ").append(Component.translatable(StockTexts.NOTHING));
            AccentFrame.text(graphics, font, text, left + MARGIN + 2, y + (ROW - Accent.textHeight(font)) / 2,
                    ROW_WIDTH - 4, filling ? AccentFrame.barTop() : AccentFrame.text(), mouseX, mouseY);
        }
        StockRule current = view.rules().get(picked);
        int x = left + RIGHT;
        if (current.key().isPresent()) {
            graphics.item(KeyDisplay.icon(current.key().get()), x, top + 20);
        }
        AccentFrame.text(graphics, font, Component.translatable(StockTexts.RULE, picked + 1, view.rules().size()),
                x + 20, top + 20, RIGHT_WIDTH - 20, AccentFrame.label(), mouseX, mouseY);
        AccentFrame.text(graphics, font,
                Component.translatable(StockTexts.state(current, (view.filling() & (1 << picked)) != 0)), x + 20,
                top + 30, RIGHT_WIDTH - 20, AccentFrame.label(), mouseX, mouseY);
        String batch = current.batch() == 0
                ? Component.translatable(StockTexts.NO_LIMIT).getString()
                : InfoFormat.number(current.batch());
        AccentFrame.text(
                graphics, font, Component.literal(InfoFormat.number(current.keep()) + " / "
                        + InfoFormat.number(current.restart()) + " / " + batch),
                x, top + 50, RIGHT_WIDTH, AccentFrame.label(), mouseX, mouseY);
        // Between the priority's - and + buttons.
        AccentFrame.text(graphics, font, Component.translatable(StockTexts.PRIORITY, current.priority()), x + 20,
                top + 126, RIGHT_WIDTH - 40, AccentFrame.label(), mouseX, mouseY);
        if (!data.canEdit()) {
            AccentFrame.text(graphics, font, Component.translatable(StockTexts.READ_ONLY), x,
                    top + HEIGHT - MARGIN - 12, RIGHT_WIDTH, AccentFrame.label(), mouseX, mouseY);
        }
    }
}
