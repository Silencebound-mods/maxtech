package dev.silencebound.maxtech.storage.research.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.Icon;
import dev.silencebound.maxtech.lib.api.client.gui.RowLayout;
import dev.silencebound.maxtech.lib.api.client.gui.ScrollBar;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.research.PointsOption;
import dev.silencebound.maxtech.lib.api.research.ResearchAction;
import dev.silencebound.maxtech.lib.api.research.ResearchOption;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.research.ResearchView;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.devicetab.client.DeviceScreen;
import dev.silencebound.maxtech.lib.api.client.gui.AccentFrame;
import dev.silencebound.maxtech.storage.research.DraftTree;
import dev.silencebound.maxtech.storage.research.PuzzleOption;
import dev.silencebound.maxtech.storage.research.ResearchMenu;
import dev.silencebound.maxtech.storage.research.ResearchTexts;
import dev.silencebound.maxtech.storage.research.StorageResearch;
import dev.silencebound.maxtech.storage.research.TaskOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The research screen (Accent Frame): the branches as a scrolling list with a row per node (icon, name, progress), the
 * selected node's options with their progress and buttons for points, puzzles and a skip token, and a progression panel
 * with the next tier's goal. Names, icons and branches come from the client's copy of the synced tree; state and
 * progress from the server's {@link ResearchView}. Clicks go back as container button ids.
 */
public final class ResearchScreen extends DeviceScreen<ResearchMenu> {
    public static final int WIDTH = 282;
    public static final int HEIGHT = 210;
    private static final int LIST_X = 7;
    private static final int LIST_Y = 34;
    private static final int LIST_WIDTH = 124;
    private static final int ROW = Accent.ROW_TWO;
    private static final int ROWS = 6;
    private static final int DETAIL_X = 138;
    private static final int DETAIL_WIDTH = 137;
    private static final int TIER_Y = 170;
    private static final int BUTTON_HEIGHT = 12;
    /** How far a wheel notch scrolls the detail, in pixels. */
    private static final int DETAIL_STEP = 9;
    /** The detail text keeps clear of its scroll bar. */
    private static final int DETAIL_TEXT = DETAIL_WIDTH - 6 - ScrollBar.WIDTH - 2;
    /** Room between the points and the tokens in the header. */
    private static final int HEADER_GAP = 6;
    /** The points take at least this much, so the tokens keep their place while the points are short. */
    private static final int POINTS_MIN_WIDTH = 90 - HEADER_GAP;

    private static final Icon LOCK = Icon.glyph(" ### ", "#   #", "#   #", "#####", "## ##", "## ##", "#####");
    private final List<Row> rows = new ArrayList<>();
    private final Map<ResourceLocation, ItemStack> icons = new HashMap<>();
    /** Buttons drawn this frame, for clicks: position and the action they send. */
    private final List<Hit> hits = new ArrayList<>();
    private ResearchTree tree = StorageResearch.TREE.index(RegistryAccess.EMPTY);
    private int scroll;
    /** The detail's scroll in pixels, and how tall its content was when last drawn. */
    private int detailScroll;
    private int detailHeight;
    /** The second lines of locked rows, built again when a new view arrives. */
    private final Map<Integer, Component> needs = new HashMap<>();
    private @Nullable ResearchView needsFor;
    private final RowLayout header = RowLayout.at(LIST_X);
    private int selected = -1;
    /** The mouse in screen coordinates while the labels draw, for the tooltips of shortened lines. */
    private int screenMouseX;
    private int screenMouseY;

    /** A list row: a branch header ({@code entry} -1) or a node by its index in the tree. */
    private record Row(String branch, int entry) {
    }

    private record Hit(int x, int y, int width, int height, ResearchAction action) {
        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        }
    }

    public ResearchScreen(ResearchMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, WIDTH, HEIGHT);
        this.titleLabelY = -100;
        this.inventoryLabelY = -100;
    }

    @Override
    protected void init() {
        super.init();
        ClientPacketListener connection = minecraft == null ? null : minecraft.getConnection();
        if (connection != null) {
            tree = StorageResearch.TREE.index(connection.registryAccess());
        }
        rows.clear();
        // Storage's branches in their screen order, then any a data pack added, as the tree lists them.
        List<String> branches = new ArrayList<>(DraftTree.BRANCHES);
        for (String branch : tree.branches()) {
            if (!branches.contains(branch) && !branch.equals(StorageResearch.TEST_BRANCH)) {
                branches.add(branch);
            }
        }
        List<ResearchTree.Entry> entries = tree.entries();
        for (String branch : branches) {
            boolean header = false;
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i).entry().branch().equals(branch)) {
                    if (!header) {
                        header = true;
                        rows.add(new Row(branch, -1));
                    }
                    rows.add(new Row(branch, i));
                }
            }
        }
        if (selected < 0) {
            for (Row row : rows) {
                if (row.entry() >= 0) {
                    selected = row.entry();
                    break;
                }
            }
        }
        addRenderableWidget(new ScrollBar(leftPos + DETAIL_X + DETAIL_WIDTH - ScrollBar.WIDTH, topPos + LIST_Y,
                ROWS * ROW, new ScrollBar.Model() {
                    @Override
                    public int total() {
                        return Math.max(detailHeight, ROWS * ROW);
                    }

                    @Override
                    public int visible() {
                        return ROWS * ROW;
                    }

                    @Override
                    public int offset() {
                        return detailScroll;
                    }

                    @Override
                    public void scrollTo(int offset) {
                        detailScroll = Math.clamp(offset, 0, ScrollBar.maxOffset(detailHeight, ROWS * ROW));
                    }

                    @Override
                    public int step() {
                        return DETAIL_STEP;
                    }
                }));
        // The server sends nothing until asked, so the first view cannot arrive before this menu exists.
        send(new ResearchAction(ResearchAction.Kind.REFRESH, 0, 0));
    }

    private void send(ResearchAction action) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action.encode());
        }
    }

    @Override
    protected void extractPanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        AccentFrame.panel(graphics, font, leftPos, topPos, imageWidth, imageHeight, title, mouseX, mouseY);
        inset(graphics, leftPos + LIST_X - 1, topPos + LIST_Y - 1, LIST_WIDTH + 2, ROWS * ROW + 2);
        inset(graphics, leftPos + DETAIL_X - 1, topPos + LIST_Y - 1, DETAIL_WIDTH + 2, ROWS * ROW + 2);
        inset(graphics, leftPos + LIST_X - 1, topPos + TIER_Y - 1, imageWidth - 2 * LIST_X + 2, 34);
    }

    private static void inset(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, AccentFrame.slotEdge());
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, AccentFrame.slot());
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int xm, int ym) {
        hits.clear();
        screenMouseX = xm;
        screenMouseY = ym;
        ResearchView view = menu.view();
        if (view == null) {
            TextScale.text(graphics, font, Component.translatable(ResearchTexts.WAITING), LIST_X, 12,
                    AccentFrame.label(), false);
            return;
        }
        if (view.off()) {
            TextScale.text(graphics, font, Component.translatable(ResearchTexts.OFF), LIST_X, 12, AccentFrame.text(),
                    false);
            return;
        }
        // Tokens follow the points by their measured width, so long numbers or languages never run into them.
        Component points = Component.translatable(ResearchTexts.POINTS, view.points());
        Component tokens = Component.translatable(ResearchTexts.TOKENS, view.tokens());
        int pointsWidth = Math.max(TextScale.width(font, points), POINTS_MIN_WIDTH);
        RowLayout row = header.start(LIST_X, HEADER_GAP);
        TextScale.text(graphics, font, points, row.next(pointsWidth), 12, AccentFrame.text(), false);
        TextScale.text(graphics, font, tokens, row.next(TextScale.width(font, tokens)), 12, AccentFrame.text(), false);
        TextScale.text(graphics, font,
                Component.translatable(ResearchTexts.NEXT_TOKEN, view.tokenProgress(), view.pointsPerToken()), LIST_X,
                22, AccentFrame.label(), false);
        list(graphics, view, xm - leftPos, ym - topPos);
        // Options and long lists of requirements can be taller than the panel: clip them, and only what shows clicks.
        graphics.enableScissor(DETAIL_X, LIST_Y, DETAIL_X + DETAIL_WIDTH, LIST_Y + ROWS * ROW);
        detail(graphics, view, xm - leftPos, ym - topPos);
        graphics.disableScissor();
        tiers(graphics, view);
    }

    private void list(GuiGraphicsExtractor graphics, ResearchView view, int mouseX, int mouseY) {
        scroll = Math.clamp(scroll, 0, Math.max(0, rows.size() - ROWS));
        for (int i = 0; i < ROWS && scroll + i < rows.size(); i++) {
            Row row = rows.get(scroll + i);
            int y = LIST_Y + i * ROW;
            if (row.entry() < 0) {
                TextScale.text(graphics, font, Component.translatable(ResearchTexts.branchKey(row.branch())),
                        LIST_X + 3, y + 5, AccentFrame.label(), false);
                continue;
            }
            ResearchTree.Entry entry = tree.entries().get(row.entry());
            ResearchView.Entry node = node(view, row.entry());
            boolean hovered = mouseX >= LIST_X && mouseX < LIST_X + LIST_WIDTH && mouseY >= y && mouseY < y + ROW;
            if (row.entry() == selected || hovered) {
                graphics.fill(LIST_X, y, LIST_X + LIST_WIDTH, y + ROW,
                        row.entry() == selected ? AccentFrame.accentDim() : AccentFrame.bevel());
            }
            graphics.item(icon(entry), LIST_X + 1, y + 3);
            boolean locked = node == null || node.state() == ResearchView.State.LOCKED;
            fit(graphics, Component.translatable(ResearchTexts.nameKey(entry.id())), LIST_X + 20, y + 3,
                    LIST_WIDTH - (locked ? 32 : 22), locked ? Accent.palette().dim() : AccentFrame.text());
            if (locked) {
                LOCK.draw(graphics, LIST_X + LIST_WIDTH - 9, y + 3, Accent.palette().dim());
                fit(graphics, needs(view, row.entry(), entry), LIST_X + 20, y + 13, LIST_WIDTH - 24,
                        Accent.palette().dim());
            } else {
                AccentFrame.horizontalBar(graphics, LIST_X + 20, y + 15, LIST_WIDTH - 24, 2, progress(node));
            }
        }
    }

    /** "Needs X": the first earlier research of {@code entry} still open; built once per view. */
    // A new view arrives as a new object; comparing by identity keeps the per-frame check cheap.
    @SuppressWarnings("ReferenceEquality")
    private Component needs(ResearchView view, int index, ResearchTree.Entry entry) {
        if (needsFor != view) {
            needs.clear();
            needsFor = view;
        }
        Component line = needs.get(index);
        if (line == null) {
            line = Component.translatable(ResearchTexts.LOCKED);
            for (ResourceLocation required : entry.entry().requires()) {
                if (open(view, required)) {
                    line = Component.translatable(ResearchTexts.NEEDS,
                            Component.translatable(ResearchTexts.nameKey(required)));
                    break;
                }
            }
            needs.put(index, line);
        }
        return line;
    }

    /** Whether the research {@code id} is not complete in {@code view}. */
    private boolean open(ResearchView view, ResourceLocation id) {
        List<ResearchTree.Entry> entries = tree.entries();
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).id().equals(id)) {
                ResearchView.Entry node = node(view, i);
                return node == null || node.state() != ResearchView.State.COMPLETE;
            }
        }
        return false;
    }

    private void detail(GuiGraphicsExtractor graphics, ResearchView view, int mouseX, int mouseY) {
        if (selected < 0 || selected >= tree.entries().size()) {
            return;
        }
        ResearchTree.Entry entry = tree.entries().get(selected);
        ResearchView.Entry node = node(view, selected);
        int x = DETAIL_X + 3;
        int width = DETAIL_TEXT;
        int top = LIST_Y + 3 - detailScroll;
        int y = top;
        fit(graphics, Component.translatable(ResearchTexts.nameKey(entry.id())), x, y, width, AccentFrame.text());
        y += 10;
        ResearchView.State state = node == null ? ResearchView.State.LOCKED : node.state();
        String stateKey = switch (state) {
            case LOCKED -> ResearchTexts.LOCKED;
            case AVAILABLE -> ResearchTexts.AVAILABLE;
            case COMPLETE -> ResearchTexts.COMPLETE;
        };
        TextScale.text(graphics, font, Component.translatable(stateKey), x, y, AccentFrame.label(), false);
        y += 11;
        if (state == ResearchView.State.LOCKED && !entry.entry().requires().isEmpty()) {
            y = wrapped(graphics,
                    Component.translatable(ResearchTexts.REQUIRES, names(entry.entry().requires(), false)), x, y, width,
                    AccentFrame.label());
        }
        List<ResearchOption> options = entry.entry().anyOf();
        if (!options.isEmpty() && node != null) {
            TextScale.text(graphics, font, Component.translatable(ResearchTexts.ANY_OF), x, y, AccentFrame.label(),
                    false);
            y += 10;
            boolean actionable = state == ResearchView.State.AVAILABLE;
            for (int i = 0; i < options.size() && i < node.options().size(); i++) {
                y = option(graphics, options.get(i), node.options().get(i), i, actionable, x, y, width, mouseX, mouseY);
            }
            if (actionable && view.tokens() > 0) {
                y = button(graphics, Component.translatable(ResearchTexts.USE_TOKEN), x, y, width, mouseX, mouseY,
                        new ResearchAction(ResearchAction.Kind.USE_TOKEN, selected, 0));
            }
        }
        if (!entry.entry().unlocks().isEmpty()) {
            y = wrapped(graphics, Component.translatable(ResearchTexts.UNLOCKS, names(entry.entry().unlocks(), true)),
                    x, y + 1, width, AccentFrame.label());
        }
        detailHeight = y - top + 3;
        detailScroll = Math.clamp(detailScroll, 0, ScrollBar.maxOffset(detailHeight, ROWS * ROW));
    }

    private int option(GuiGraphicsExtractor graphics, ResearchOption option, ResearchView.Option progress, int index,
            boolean actionable, int x, int y, int width, int mouseX, int mouseY) {
        return switch (option) {
            case TaskOption task -> {
                Component line = taskLine(task, progress.target());
                if (!progress.offered()) {
                    line = Component.translatable(ResearchTexts.SKIPPED, line);
                }
                fit(graphics, line, x, y, width, progress.offered() ? AccentFrame.text() : Accent.palette().dim());
                AccentFrame.horizontalBar(graphics, x, y + 10, width - 40, 3, progress.fraction());
                String count = compact(Math.min(progress.progress(), progress.target())) + "/"
                        + compact(progress.target());
                TextScale.text(graphics, font, count, x + width - font.width(count), y + 8, AccentFrame.label(), false);
                yield y + 18;
            }
            case PuzzleOption puzzle -> {
                Component name = Component
                        .translatable("gui." + MaxtechStorage.MOD_ID + ".puzzle." + puzzle.puzzle().getPath());
                if (!progress.offered()) {
                    fit(graphics, Component.translatable(ResearchTexts.PUZZLE_MISSING, name), x, y, width,
                            Accent.palette().dim());
                    yield y + 11;
                }
                Component line = Component.translatable(ResearchTexts.PUZZLE, name, Component.translatable(
                        "gui." + MaxtechStorage.MOD_ID + ".puzzle.difficulty." + difficulty(puzzle.difficulty())));
                yield actionButton(graphics, line, x, y, width, mouseX, mouseY, actionable,
                        new ResearchAction(ResearchAction.Kind.OPTION, selected, index));
            }
            case PointsOption points -> {
                Component line = Component.translatable(ResearchTexts.SPEND, progress.target());
                yield actionButton(graphics, line, x, y, width, mouseX, mouseY,
                        actionable && progress.progress() >= progress.target(),
                        new ResearchAction(ResearchAction.Kind.SPEND_POINTS, selected, index));
            }
            // An option type of another mod's tree never reaches Storage's tree; nothing to draw.
            default -> y;
        };
    }

    private int actionButton(GuiGraphicsExtractor graphics, Component label, int x, int y, int width, int mouseX,
            int mouseY, boolean enabled, ResearchAction action) {
        if (!enabled) {
            fit(graphics, label, x, y + 2, width, Accent.palette().dim());
            return y + BUTTON_HEIGHT + 2;
        }
        return button(graphics, label, x, y, width, mouseX, mouseY, action);
    }

    private int button(GuiGraphicsExtractor graphics, Component label, int x, int y, int width, int mouseX, int mouseY,
            ResearchAction action) {
        Hit hit = new Hit(x, y, width, BUTTON_HEIGHT, action);
        if (y >= LIST_Y && y + BUTTON_HEIGHT <= LIST_Y + ROWS * ROW) {
            hits.add(hit);
        }
        AccentFrame.button(graphics, font, x, y, width, BUTTON_HEIGHT, label, hit.contains(mouseX, mouseY),
                screenMouseX, screenMouseY);
        return y + BUTTON_HEIGHT + 2;
    }

    /** The progression panel: the lowest tier with research left, how far it is, its material and what comes next. */
    private void tiers(GuiGraphicsExtractor graphics, ResearchView view) {
        int tier = -1;
        int done = 0;
        int total = 0;
        ResearchTree.Entry next = null;
        List<ResearchTree.Entry> entries = tree.entries();
        for (int i = 0; i < entries.size(); i++) {
            ResearchView.Entry node = node(view, i);
            if (node != null && node.state() != ResearchView.State.COMPLETE
                    && (tier < 0 || entries.get(i).entry().tier() < tier)) {
                tier = entries.get(i).entry().tier();
            }
        }
        int x = LIST_X + 3;
        if (tier < 0) {
            TextScale.text(graphics, font, Component.translatable(ResearchTexts.ALL_DONE), x, TIER_Y + 3,
                    AccentFrame.text(), false);
            return;
        }
        for (int i = 0; i < entries.size(); i++) {
            ResearchView.Entry node = node(view, i);
            if (node == null || entries.get(i).entry().tier() != tier) {
                continue;
            }
            total++;
            if (node.state() == ResearchView.State.COMPLETE) {
                done++;
            } else if (next == null && node.state() == ResearchView.State.AVAILABLE) {
                next = entries.get(i);
            }
        }
        int room = imageWidth - 2 * LIST_X - 6;
        fit(graphics,
                Component.translatable(ResearchTexts.NEXT_TIER, Component.translatable(ResearchTexts.tierKey(tier))), x,
                TIER_Y + 3, 136, AccentFrame.text());
        fit(graphics, Component.translatable(ResearchTexts.TIER_PROGRESS, done, total), x + 140, TIER_Y + 3, room - 140,
                AccentFrame.label());
        fit(graphics,
                Component.translatable(ResearchTexts.TIER_MATERIAL,
                        Component.translatable(ResearchTexts.tierMaterialKey(tier))),
                x, TIER_Y + 13, room, AccentFrame.label());
        if (next != null) {
            fit(graphics,
                    Component.translatable(ResearchTexts.TIER_NEXT_NODE,
                            Component.translatable(ResearchTexts.nameKey(next.id()))),
                    x, TIER_Y + 23, room, AccentFrame.text());
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double x = event.x() - leftPos;
        double y = event.y() - topPos;
        if (event.button() == 0) {
            for (Hit hit : hits) {
                if (hit.contains(x, y)) {
                    send(hit.action());
                    return true;
                }
            }
            if (x >= LIST_X && x < LIST_X + LIST_WIDTH && y >= LIST_Y && y < LIST_Y + ROWS * ROW) {
                int index = scroll + (int) ((y - LIST_Y) / ROW);
                if (index < rows.size() && rows.get(index).entry() >= 0) {
                    selected = rows.get(index).entry();
                    detailScroll = 0;
                }
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double x = mouseX - leftPos;
        if (x >= DETAIL_X && x < DETAIL_X + DETAIL_WIDTH) {
            detailScroll = Math.clamp(detailScroll - (int) Math.signum(scrollY) * DETAIL_STEP, 0,
                    ScrollBar.maxOffset(detailHeight, ROWS * ROW));
        } else {
            scroll -= (int) Math.signum(scrollY);
        }
        return true;
    }

    private static ResearchView.@Nullable Entry node(ResearchView view, int index) {
        return index < view.entries().size() ? view.entries().get(index) : null;
    }

    private static float progress(ResearchView.@Nullable Entry node) {
        if (node == null) {
            return 0;
        }
        if (node.state() == ResearchView.State.COMPLETE) {
            return 1;
        }
        float best = 0;
        for (ResearchView.Option option : node.options()) {
            if (option.offered()) {
                best = Math.max(best, option.fraction());
            }
        }
        return best;
    }

    private ItemStack icon(ResearchTree.Entry entry) {
        return icons.computeIfAbsent(entry.id(), id -> entry.entry().icon()
                .map(icon -> new ItemStack(BuiltInRegistries.ITEM.get(icon))).orElse(ItemStack.EMPTY));
    }

    private Component taskLine(TaskOption task, long target) {
        MutableComponent line = Component.translatable(ResearchTexts.task(task.task()), compact(target));
        if (task.item().isPresent()) {
            return Component.translatable(ResearchTexts.filter(), line,
                    new ItemStack(BuiltInRegistries.ITEM.get(task.item().get())).getHoverName());
        }
        if (task.tag().isPresent()) {
            return Component.translatable(ResearchTexts.filter(), line, "#" + task.tag().get().location());
        }
        if (task.machine().isPresent()) {
            return Component.translatable(ResearchTexts.filter(), line,
                    Component.translatable("block." + MaxtechStorage.MOD_ID + "." + task.machine().get()));
        }
        return line;
    }

    private static Component names(List<ResourceLocation> ids, boolean unlocks) {
        MutableComponent joined = Component.empty();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                joined.append(", ");
            }
            joined.append(Component
                    .translatable(unlocks ? ResearchTexts.unlockKey(ids.get(i)) : ResearchTexts.nameKey(ids.get(i))));
        }
        return joined;
    }

    private int wrapped(GuiGraphicsExtractor graphics, Component text, int x, int y, int width, int colour) {
        for (FormattedCharSequence line : font.split(text, width)) {
            TextScale.text(graphics, font, line, x, y, colour, false);
            y += 9;
        }
        return y + 1;
    }

    /** One line cut to {@code width} with an ellipsis; the whole line is its tooltip. */
    private void fit(GuiGraphicsExtractor graphics, Component text, int x, int y, int width, int colour) {
        AccentFrame.text(graphics, font, text, x, y, width, colour, screenMouseX, screenMouseY);
    }

    private static String difficulty(int difficulty) {
        return switch (difficulty) {
            case 0 -> "easy";
            case 1 -> "medium";
            default -> "hard";
        };
    }

    private static String compact(long value) {
        if (value >= 1_000_000) {
            return String.format(Locale.ROOT, "%.1fM", value / 1_000_000.0);
        }
        if (value >= 10_000) {
            return value / 1000 + "k";
        }
        return Long.toString(value);
    }
}
