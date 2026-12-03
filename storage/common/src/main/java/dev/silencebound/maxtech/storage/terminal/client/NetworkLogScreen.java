package dev.silencebound.maxtech.storage.terminal.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentStatus;
import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.api.client.gui.RowLayout;
import dev.silencebound.maxtech.lib.api.client.gui.ScrollBar;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.controller.alarm.AlarmTexts;
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.network.NetworkNotices;
import dev.silencebound.maxtech.storage.terminal.NetworkLogPayloads;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * The terminal's network log tab (M7L): the same logic log as the network controller's Network tab, newest at the
 * bottom, each line after its age ("2m ago"), scrolled with the mouse wheel or the scroll bar. The server sends the log
 * when the tab opens and again every {@link #REFRESH_TICKS} ticks while it stays open; it answers only players with
 * view access to the terminal's network. Client only.
 */
public final class NetworkLogScreen extends TerminalSubScreen {
    private static final ResourceLocation TAB = MaxtechStorage.id("network_log");
    public static final int WIDTH = 300;
    public static final int HEIGHT = 222;
    private static final int MARGIN = 8;
    private static final int LIST_TOP = 34;
    private static final int ROW = Accent.ROW;
    private static final int ROWS = (HEIGHT - LIST_TOP - MARGIN - 24) / ROW;
    /** Room between the age and the line. */
    private static final int AGE_GAP = 6;
    private static final int REFRESH_TICKS = 40;

    /** Lines scrolled up from the newest. */
    private int scroll;
    private int ticks;
    /** The age column's width: the widest age the log shows below an hour. */
    private int ageWidth;
    private final RowLayout row = RowLayout.at(0);

    public NetworkLogScreen(TerminalMenu menu, @Nullable TerminalScreen parent, Component terminalTitle) {
        super(Component.translatable(TerminalContent.LOG_TAB_KEY), menu, parent, terminalTitle, WIDTH, HEIGHT);
    }

    /** Adds the tab to network terminals; called once from client setup. */
    public static void registerTab() {
        TerminalTabs.register(new TerminalTab(MaxtechStorage.id("network_log"), TerminalTab.sprite("tab_log"),
                Component.translatable(TerminalContent.LOG_TAB_KEY), TerminalMenu::networked,
                (parent, menu) -> new NetworkLogScreen(menu, parent, parent.getTitle()))
                .inGroup(TerminalTabs.NETWORK, 0));
    }

    @Override
    protected ResourceLocation railTab() {
        return TAB;
    }

    @Override
    protected void init() {
        super.init();
        addBackButton(left + MARGIN, top + HEIGHT - MARGIN - 16);
        ageWidth = RowLayout.width(font, 0, InfoFormat.age(59 * 20 * 60), InfoFormat.age(23 * 20 * 60 * 60));
        addRenderableWidget(new ScrollBar(left + WIDTH - MARGIN - ScrollBar.WIDTH, top + LIST_TOP, ROWS * ROW,
                new ScrollBar.Model() {
                    @Override
                    public int total() {
                        return lineCount();
                    }

                    @Override
                    public int visible() {
                        return ROWS;
                    }

                    @Override
                    public int offset() {
                        // The bar counts from the top, the log from the newest line at the bottom.
                        return ScrollBar.maxOffset(lineCount(), ROWS) - Math.min(scroll, maxScroll());
                    }

                    @Override
                    public void scrollTo(int offset) {
                        scroll = Math.clamp(maxScroll() - offset, 0, maxScroll());
                    }
                }));
        ask();
    }

    private void ask() {
        Platform.get().network().sendToServer(new NetworkLogPayloads.Ask(menu.containerId));
    }

    @Override
    public void tick() {
        super.tick();
        if (++ticks % REFRESH_TICKS == 0) {
            ask();
        }
    }

    /**
     * A line's tone from its lang key (the log has no kind field): alarms and failures are errors, refusals warnings,
     * everything else, including a player's own text, plain ({@code OFF} here).
     */
    private static AccentStatus tone(NetworkNotices.Notice notice) {
        String key = notice.key();
        if (key.equals(AlarmTexts.NOTICE) || key.contains("failed")) {
            return AccentStatus.ERROR;
        }
        return key.contains("denied") || key.contains("refused") ? AccentStatus.WARN : AccentStatus.OFF;
    }

    private int lineCount() {
        NetworkLogPayloads.Log log = NetworkLogPayloads.received(menu.containerId);
        return log == null ? 0 : log.lines().size();
    }

    private int maxScroll() {
        return ScrollBar.maxOffset(lineCount(), ROWS);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Math.clamp(scroll + (scrollY > 0 ? 1 : scrollY < 0 ? -1 : 0), 0, maxScroll());
        return true;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        AccentFrame.text(graphics, font, Component.translatable(TerminalContent.LOG_HINT_KEY), left + MARGIN, top + 20,
                WIDTH - 2 * MARGIN, AccentFrame.label(), mouseX, mouseY);
        NetworkLogPayloads.Log log = NetworkLogPayloads.received(menu.containerId);
        List<NetworkNotices.Notice> lines = log == null ? List.of() : log.lines();
        if (lines.isEmpty()) {
            TextScale.text(graphics, font, Component.translatable(TerminalContent.LOG_EMPTY_KEY), left + MARGIN,
                    top + LIST_TOP, AccentFrame.text(), false);
            return;
        }
        int end = lines.size() - Math.min(scroll, Math.max(0, lines.size() - ROWS));
        int start = Math.max(0, end - ROWS);
        long now = minecraft != null && minecraft.level != null ? minecraft.level.getGameTime() : 0;
        int right = left + WIDTH - MARGIN - ScrollBar.WIDTH - LayoutCheck.MIN_GAP;
        for (int i = start; i < end; i++) {
            NetworkNotices.Notice notice = lines.get(i);
            int y = top + LIST_TOP + (i - start) * ROW + (ROW - Accent.textHeight(font)) / 2;
            row.start(left + MARGIN, AGE_GAP);
            AccentStatus tone = tone(notice);
            int dotX = row.next(AccentStatus.SIZE);
            if (tone != AccentStatus.OFF) {
                AccentStatus.dot(graphics, dotX, AccentStatus.dotY(top + LIST_TOP + (i - start) * ROW, ROW),
                        tone.colour());
            }
            TextScale.text(graphics, font, InfoFormat.age(now - notice.gameTime()), row.next(ageWidth), y,
                    AccentFrame.label(), false);
            int x = row.x();
            AccentFrame.text(graphics, font, notice.line(), x, y, right - x,
                    tone == AccentStatus.OFF ? AccentFrame.text() : tone.colour(), mouseX, mouseY);
        }
    }
}
