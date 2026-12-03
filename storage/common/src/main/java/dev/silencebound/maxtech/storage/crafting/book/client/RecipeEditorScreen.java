package dev.silencebound.maxtech.storage.crafting.book.client;

import dev.silencebound.maxtech.lib.client.gui.OverItems;
import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.ScrollBar;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.platform.Platform;
import net.minecraft.client.Minecraft;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.KeyEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.book.BookContent;
import dev.silencebound.maxtech.storage.crafting.book.BookList;
import dev.silencebound.maxtech.storage.crafting.book.DraftFill;
import dev.silencebound.maxtech.storage.crafting.book.EditorPayloads;
import dev.silencebound.maxtech.storage.crafting.book.RecipeDraft;
import dev.silencebound.maxtech.storage.crafting.client.KeyDisplay;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.network.ResourcePicks;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.terminal.client.TerminalScreen;
import dev.silencebound.maxtech.storage.terminal.client.TerminalSubScreen;
import it.unimi.dsi.fastutil.ints.IntIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * The Recipe Book's editor (batch C, commit 2; mockup "(b) Recipe editor", laid out like AE2's encoding panel): the
 * substitute switches and Clear above the inputs, the inputs (a crafting grid, smithing's three, stonecutting's one, or
 * for processing a three by three window over up to 81 on a scroll bar), the arrow and the outputs (up to six on a
 * scroll bar for processing), mode tabs on the right edge, Save where a blank pattern went with Record (batch D: stops
 * the player's running recording or loads the kept one) and Delete or Copy to manual under it. Below: the selected
 * slot's amount, chance or override (right-click), the worker pick list and the priority; then the player's inventory
 * and the network's items.
 *
 * <p>
 * Slots are ghosts: a click with an item on the cursor sets the slot; an empty-handed click selects it, and a click on
 * an item in the inventory or the network list (or a recipe viewer's drop) sets the selected slot, no item moving. The
 * draft stays while the menu is open ({@link RecipeDrafts}); the server changes the book only on Save or Delete and
 * checks both. Detected recipes are read only with Copy to manual; without craft access everything is. Client only.
 */
public final class RecipeEditorScreen extends TerminalSubScreen {
    private static final ResourceLocation TAB = MaxtechStorage.id("recipe_book");
    public static final int WIDTH = 320;
    /** With its 12 px title tab it fits the smallest GUI, 320 x 240 (audit X8). */
    public static final int HEIGHT = 228;
    private static final int GRID_X = 10;
    private static final int GRID_Y = 34;
    private static final int OUT_X = 104;
    private static final int ROWS = 3;
    private static final int DETAILS_Y = 94;
    private static final int WORKER_X = 172;
    private static final int STATUS_Y = 134;
    private static final int INV_X = 8;
    private static final int INV_Y = 146;
    private static final int NET_X = 176;
    /** Under the search box at {@code INV_Y - 2}, 2 px clear of it. */
    private static final int NET_Y = INV_Y + 12;
    private static final int NET_COLUMNS = 7;
    private static final int NET_ROWS = 3;
    private static final int POPUP_ROWS = 6;
    private static final int POPUP_ROW = Accent.ROW;
    /** The worker list's scroll bar, inside its right edge. */
    private static final int POPUP_BAR = 3;
    private static final int POPUP_WIDTH = 140;
    /** Selection numbers from here on are outputs. */
    private static final int OUTPUT = 1000;
    private static final int MESSAGE_TICKS = 80;
    private static final int CONFIRM_TICKS = 60;
    private static final Recipe.Mode[] MODES = {Recipe.Mode.CRAFTING, Recipe.Mode.PROCESSING, Recipe.Mode.SMITHING,
            Recipe.Mode.STONECUTTING};
    /** The list view to go back to. */
    private static BookList.View returnView = BookList.View.ALL;

    private @Nullable RecipeDraft draft;
    private RecipeDraft.Built built = new RecipeDraft.Built(Optional.empty(),
            Optional.of(RecipeDraft.Problem.NO_INPUT));
    /** The id a new recipe gets; a new one for each new draft. */
    private UUID fresh = UUID.randomUUID();
    /** The recipe asked for and not come yet, or null. */
    private @Nullable UUID loading;
    private @Nullable Recipe sentSave;
    private @Nullable UUID sentDelete;
    private EditorPayloads.@Nullable Saved lastSaved;
    private int selected = -1;
    private int inputScroll;
    private int outputScroll;
    private int networkScroll;
    private String networkQuery = "";
    private int networkVersion = -1;
    private final List<StoredKey<?>> networkKeys = new ArrayList<>();
    private boolean workerOpen;
    private int workerScroll;
    private boolean typingLabel;
    private int ticks;
    /** Whether this screen asked for the editor info; the server sends it again after each save. */
    private boolean asked;
    private int deleteArmedUntil = -1;
    /** Record stopped the running recording: its draft loads when the server's answer comes. */
    private boolean awaitingRecording;
    private @Nullable Component message;
    private int messageColour = Accent.palette().amber();
    private int messageUntil;
    private @Nullable EditBox amountBox;
    private @Nullable EditBox chanceBox;
    private @Nullable EditBox labelBox;

    private RecipeEditorScreen(TerminalMenu menu, @Nullable TerminalScreen parent, Component terminalTitle,
            @Nullable RecipeDraft draft, @Nullable UUID loading) {
        super(Component.translatable(BookContent.EDITOR_TITLE), menu, parent, terminalTitle, WIDTH, HEIGHT);
        this.loading = loading;
        if (draft != null) {
            setDraft(draft);
        }
    }

    /** The editor over the menu's open draft, or a new empty one. */
    public static RecipeEditorScreen forDraft(TerminalMenu menu, @Nullable TerminalScreen parent,
            Component terminalTitle) {
        RecipeDraft open = RecipeDrafts.get(menu.containerId);
        return new RecipeEditorScreen(menu, parent, terminalTitle, open != null ? open : RecipeDraft.empty(), null);
    }

    /** A new, empty recipe; the list goes back to {@code view}. */
    static RecipeEditorScreen create(TerminalMenu menu, @Nullable TerminalScreen parent, Component terminalTitle,
            BookList.View view) {
        returnView = view;
        return new RecipeEditorScreen(menu, parent, terminalTitle, RecipeDraft.empty(), null);
    }

    /** The player's kept recording as a new recorded recipe (batch D); the list goes back to {@code view}. */
    static RecipeEditorScreen recorded(TerminalMenu menu, @Nullable TerminalScreen parent, Component terminalTitle,
            BookList.View view, Recipe recorded) {
        returnView = view;
        RecipeDrafts.recordingShown(recorded.id());
        return new RecipeEditorScreen(menu, parent, terminalTitle,
                RecipeDraft.recorded(recorded, Minecraft.getInstance().level), null);
    }

    /** The recipe {@code bookId} of the list, asked from the server; the list goes back to {@code view}. */
    static RecipeEditorScreen open(TerminalMenu menu, @Nullable TerminalScreen parent, Component terminalTitle,
            BookList.View view, UUID bookId) {
        returnView = view;
        RecipeDrafts.close();
        Platform.get().network().sendToServer(new EditorPayloads.Open(menu.containerId, bookId));
        return new RecipeEditorScreen(menu, parent, terminalTitle, null, bookId);
    }

    @Override
    protected ResourceLocation railTab() {
        return TAB;
    }

    private @Nullable Level level() {
        return minecraft != null ? minecraft.level : null;
    }

    private void setDraft(RecipeDraft next) {
        Level level = level();
        RecipeDraft current = draft;
        if (current == null || !current.id().equals(next.id()) || current.detected() != next.detected()) {
            fresh = UUID.randomUUID();
        }
        draft = level != null ? next.refreshed(level) : next;
        RecipeDrafts.set(menu.containerId, draft);
        built = level != null
                ? draft.build(level, fresh)
                : new RecipeDraft.Built(Optional.empty(), Optional.of(RecipeDraft.Problem.INVALID));
    }

    // ---- server state

    private EditorPayloads.@Nullable Info info() {
        return EditorPayloads.info(menu.containerId);
    }

    private boolean canEdit() {
        EditorPayloads.Info info = info();
        return info != null && info.canEdit() && info.library().state().editable();
    }

    /** Whether the slots and settings may be changed: craft access and a manual draft. */
    private boolean editable() {
        RecipeDraft current = draft;
        EditorPayloads.Info info = info();
        return current != null && !current.detected() && info != null && info.canEdit();
    }

    /** Why Save does nothing, or null when it works. */
    private @Nullable Component saveBlocked() {
        RecipeDraft current = draft;
        EditorPayloads.Info info = info();
        if (current == null || info == null) {
            return Component.translatable(BookContent.LOADING);
        }
        if (built.problem().isPresent()) {
            return Component.translatable(BookContent.problem(built.problem().get()));
        }
        if (!info.canEdit()) {
            return Component.translatable(BookContent.VIEW_ONLY);
        }
        return switch (info.library().state()) {
            case READY -> null;
            case NO_LIBRARY -> Component.translatable(BookContent.BANNER_NO_LIBRARY);
            case CONFLICT -> Component.translatable(BookContent.BANNER_CONFLICT);
            case FULL -> current.editing() ? null : Component.translatable(BookContent.BANNER_FULL);
            case OVER -> current.editing() ? null : Component.translatable(BookContent.BANNER_OVER);
        };
    }

    // ---- widgets

    @Override
    protected void init() {
        super.init();
        if (!asked) {
            asked = true;
            Platform.get().network().sendToServer(new EditorPayloads.AskInfo(menu.containerId));
        }
        int x = left;
        int y = top;
        addRenderableWidget(new AccentButton(x + 8, y + 18, 12, 12, Component.literal("x"), this::editable, () -> {
            RecipeDraft current = draft;
            if (current != null) {
                selected = -1;
                setDraft(current.cleared());
                rebuildWidgets();
            }
        }).tooltip(Component.translatable(BookContent.CLEAR).append("\n")
                .append(Component.translatable(BookContent.CLEAR_HINT).withColor(AccentFrame.label()))));
        addRenderableWidget(new AccentButton(x + 22, y + 18, 12, 12, Component.literal("S"), this::editable,
                () -> toggleSubstitutes(true))
                .lit(() -> draft != null && draft.substitutes().items())
                .tooltip(() -> draft != null && draft.substitutes().items() ? 1 : 0, on -> Component
                        .translatable(on == 1 ? BookContent.ITEMS_ON : BookContent.ITEMS_OFF).append("\n")
                        .append(Component.translatable(BookContent.ITEMS_HINT).withColor(AccentFrame.label()))));
        addRenderableWidget(new AccentButton(x + 36, y + 18, 12, 12, Component.literal("F"), this::editable,
                () -> toggleSubstitutes(false))
                .lit(() -> draft != null && draft.substitutes().fluids())
                .tooltip(() -> draft != null && draft.substitutes().fluids() ? 1 : 0, on -> Component
                        .translatable(on == 1 ? BookContent.FLUIDS_ON : BookContent.FLUIDS_OFF).append("\n")
                        .append(Component.translatable(BookContent.FLUIDS_HINT).withColor(AccentFrame.label()))));
        Component close = Component.translatable(BookContent.CLOSE);
        addRenderableWidget(new AccentButton(x + 52, y + 18, AccentButton.width(font, close), 12, close, this::close)
                .tooltip(Component.translatable(BookContent.CLOSE_HINT)));
        for (int i = 0; i < MODES.length; i++) {
            Recipe.Mode mode = MODES[i];
            addRenderableWidget(new AccentButton(x + WIDTH - 25, y + 18 + i * 22, 21, 20, Component.empty(),
                    this::editable, () -> setMode(mode)).lit(() -> draft != null && draft.mode() == mode)
                    .tooltip(Component.translatable(modeKey(mode))));
        }
        int column = x + WIDTH - 96;
        addRenderableWidget(new AccentButton(column, y + 20, 64, 20, Component.translatable(BookContent.SAVE),
                () -> saveBlocked() == null && sentSave == null, this::save)
                .tooltip(() -> saveTooltipKey(), key -> saveTooltip()));
        addRenderableWidget(new AccentButton(column, y + 44, 64, 16, Component.translatable(BookContent.RECORD),
                () -> recordState() != 0 && info() != null && info().canEdit(), this::record)
                .tooltip(this::recordState, state -> Component.translatable(BookContent.RECORD_HINT).append("\n")
                        .append(Component.translatable(switch (state) {
                            case 1 -> BookContent.RECORD_RUNNING;
                            case 2 -> BookContent.RECORD_KEPT;
                            default -> BookContent.RECORD_NONE;
                        }).withColor(state == 0 ? Accent.palette().amber() : AccentFrame.label()))));
        RecipeDraft current = draft;
        if (current != null && current.detected()) {
            addRenderableWidget(new AccentButton(column, y + 64, 64, 16, Component.translatable(BookContent.COPY),
                    () -> info() != null && info().canEdit(), this::copyToManual)
                    .tooltip(Component.translatable(BookContent.COPY_HINT)));
        } else if (current != null && current.editing()) {
            addRenderableWidget(AccentButton
                    .dynamic(column, y + 64, 64, 16,
                            () -> Component.translatable(
                                    ticks < deleteArmedUntil ? BookContent.DELETE_CONFIRM : BookContent.DELETE),
                            () -> canEdit() && sentDelete == null, press -> delete())
                    .tooltip(Component.translatable(BookContent.DELETE_HINT)));
        }
        if (current != null && current.mode() == Recipe.Mode.PROCESSING) {
            addRenderableWidget(new ScrollBar(x + GRID_X + 57, y + GRID_Y, ROWS * 18, new ScrollBar.Model() {
                @Override
                public int total() {
                    return RecipeDraft.MAX_INPUTS / 3;
                }

                @Override
                public int visible() {
                    return ROWS;
                }

                @Override
                public int offset() {
                    return inputScroll;
                }

                @Override
                public void scrollTo(int offset) {
                    inputScroll = Math.clamp(offset, 0, ScrollBar.maxOffset(total(), ROWS));
                }
            }));
            addRenderableWidget(new ScrollBar(x + OUT_X + 21, y + GRID_Y, ROWS * 18, new ScrollBar.Model() {
                @Override
                public int total() {
                    return RecipeDraft.MAX_OUTPUTS;
                }

                @Override
                public int visible() {
                    return ROWS;
                }

                @Override
                public int offset() {
                    return outputScroll;
                }

                @Override
                public void scrollTo(int offset) {
                    outputScroll = Math.clamp(offset, 0, ScrollBar.maxOffset(total(), ROWS));
                }
            }));
        }
        addRenderableWidget(AccentButton
                .dynamic(x + WORKER_X, y + DETAILS_Y + 9, 120, 14, this::workerLabel, this::editable, press -> {
                    workerOpen = !workerOpen;
                    workerScroll = 0;
                }).tooltip(Component.translatable(BookContent.WORKER_PICK_HINT)));
        amountBox = null;
        chanceBox = null;
        labelBox = null;
        EditBox priority = new EditBox(font, x + WORKER_X + 30, y + DETAILS_Y + 27, 36, 12,
                Component.translatable(BookContent.PRIORITY));
        priority.setMaxLength(4);
        priority.setFilter(text -> text.isEmpty() || text.equals("-") || text.matches("-?\\d{1,3}"));
        priority.setValue(current != null ? Integer.toString(current.priority()) : "0");
        priority.setTextColor(AccentFrame.text());
        priority.setEditable(editable());
        priority.setResponder(text -> {
            RecipeDraft now = draft;
            Integer value = number(text);
            if (now != null && value != null && editable()) {
                setDraft(now.withPriority(value));
            }
        });
        addRenderableWidget(priority);
        if (typingLabel) {
            EditBox label = new EditBox(font, x + WORKER_X, y + DETAILS_Y + 9, 120, 14,
                    Component.translatable(BookContent.WORKER_TYPE_LABEL));
            label.setMaxLength(WorkerType.Target.MAX_LABEL);
            label.setHint(Component.translatable(BookContent.WORKER_TYPE_LABEL));
            label.setTextColor(AccentFrame.text());
            labelBox = addRenderableWidget(label);
            setFocused(label);
            label.setFocused(true);
        }
        detailBoxes(current);
        EditBox search = new EditBox(font, x + NET_X, y + INV_Y - 2, 128, 12,
                Component.translatable(BookContent.SEARCH_NETWORK));
        search.setHint(Component.translatable(BookContent.SEARCH_NETWORK));
        search.setValue(networkQuery);
        search.setTextColor(AccentFrame.text());
        search.setResponder(text -> {
            networkQuery = text;
            networkVersion = -1;
            networkScroll = 0;
        });
        addRenderableWidget(search);
    }

    /** The amount box of the selected slot (processing), and an output's chance box. */
    private void detailBoxes(@Nullable RecipeDraft current) {
        if (current == null || selected < 0 || current.mode() != Recipe.Mode.PROCESSING) {
            return;
        }
        long amount;
        float chance = 1f;
        if (selected >= OUTPUT) {
            Optional<PatternOutput> output = current.output(selected - OUTPUT);
            if (output.isEmpty()) {
                return;
            }
            amount = output.get().amount();
            chance = output.get().chance();
        } else {
            Optional<RecipeDraft.Slot> input = current.input(selected);
            if (input.isEmpty()) {
                return;
            }
            amount = input.get().amount();
        }
        EditBox box = new EditBox(font, left + GRID_X + 46, top + DETAILS_Y + 10, 54, 12,
                Component.translatable(BookContent.AMOUNT));
        box.setMaxLength(7);
        box.setFilter(text -> text.isEmpty() || text.matches("\\d{1,7}"));
        box.setValue(Long.toString(amount));
        box.setTextColor(AccentFrame.text());
        box.setEditable(editable());
        box.setResponder(this::amountTyped);
        amountBox = addRenderableWidget(box);
        if (selected >= OUTPUT) {
            EditBox percent = new EditBox(font, left + GRID_X + 46, top + DETAILS_Y + 24, 54, 12,
                    Component.translatable(BookContent.CHANCE));
            percent.setMaxLength(6);
            percent.setFilter(text -> text.isEmpty() || text.matches("\\d{0,3}(\\.\\d{0,2})?"));
            percent.setValue(percentText(chance));
            percent.setTextColor(AccentFrame.text());
            percent.setEditable(editable());
            percent.setResponder(this::chanceTyped);
            chanceBox = addRenderableWidget(percent);
        }
    }

    private static String percentText(float chance) {
        float percent = chance * 100f;
        return percent == Math.round(percent)
                ? Integer.toString(Math.round(percent))
                : String.format(Locale.ROOT, "%.2f", percent);
    }

    private static @Nullable Integer number(String text) {
        try {
            int value = Integer.parseInt(text);
            return value >= BookList.MIN_PRIORITY && value <= BookList.MAX_PRIORITY ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void amountTyped(String text) {
        RecipeDraft current = draft;
        if (current == null || !editable() || text.isEmpty()) {
            return;
        }
        long value;
        try {
            value = Long.parseLong(text);
        } catch (NumberFormatException e) {
            return;
        }
        if (value < 1 || value > PatternCodecs.MAX_AMOUNT) {
            return;
        }
        if (selected >= OUTPUT) {
            int slot = selected - OUTPUT;
            current.output(slot).ifPresent(output -> setDraft(
                    current.withOutput(slot, new PatternOutput(output.key(), value, output.chance()))));
        } else {
            int slot = selected;
            current.input(slot).ifPresent(input -> {
                Optional<Recipe.SlotOverride> override = Optional.ofNullable(current.overrides().get(slot));
                setDraft(current.withInput(slot, input.withAmount(value)).withOverride(slot, override));
            });
        }
    }

    private void chanceTyped(String text) {
        RecipeDraft current = draft;
        if (current == null || !editable() || selected < OUTPUT || text.isEmpty()) {
            return;
        }
        float percent;
        try {
            percent = Float.parseFloat(text);
        } catch (NumberFormatException e) {
            return;
        }
        if (!(percent > 0f && percent <= 100f)) {
            return;
        }
        int slot = selected - OUTPUT;
        current.output(slot).ifPresent(output -> setDraft(
                current.withOutput(slot, new PatternOutput(output.key(), output.amount(), percent / 100f))));
    }

    private static String modeKey(Recipe.Mode mode) {
        return switch (mode) {
            case CRAFTING -> BookContent.MODE_CRAFTING;
            case PROCESSING -> BookContent.MODE_PROCESSING;
            case SMITHING -> BookContent.MODE_SMITHING;
            case STONECUTTING -> BookContent.MODE_STONECUTTING;
        };
    }

    private static ItemStack modeIcon(Recipe.Mode mode) {
        return new ItemStack(switch (mode) {
            case CRAFTING -> Items.CRAFTING_TABLE;
            case PROCESSING -> Items.FURNACE;
            case SMITHING -> Items.SMITHING_TABLE;
            case STONECUTTING -> Items.STONECUTTER;
        });
    }

    private int saveTooltipKey() {
        Component blocked = saveBlocked();
        return blocked == null ? (draft != null && draft.editing() ? -2 : -1) : blocked.getString().hashCode();
    }

    private Component saveTooltip() {
        Component blocked = saveBlocked();
        if (blocked != null) {
            return blocked.copy().withColor(Accent.palette().amber());
        }
        return Component
                .translatable(draft != null && draft.editing() ? BookContent.SAVE_EDIT_HINT : BookContent.SAVE_HINT);
    }

    private Component workerLabel() {
        RecipeDraft current = draft;
        if (current == null) {
            return Component.empty();
        }
        if (current.mode() != Recipe.Mode.PROCESSING) {
            return workerName(current.worker().orElse(WorkerType.crafter()));
        }
        return current.worker().map(RecipeEditorScreen::workerName)
                .orElse(Component.translatable(BookContent.WORKER_PICK));
    }

    /** A worker type's name; a recipe type target reads "Machines for" its id. */
    static Component workerName(WorkerType worker) {
        if (worker instanceof WorkerType.Machine machine
                && machine.target() instanceof WorkerType.Target.RecipeType type) {
            return Component.translatable(BookContent.WORKER_RECIPE_TYPE, type.id().toString());
        }
        if (worker instanceof WorkerType.Crafter crafter && crafter.label().isPresent()) {
            return Component.translatable(BookContent.WORKER_CRAFTER).append(": " + crafter.label().get());
        }
        return RecipeBookScreen.workerName(worker);
    }

    // ---- actions

    private void toggleSubstitutes(boolean items) {
        RecipeDraft current = draft;
        if (current == null) {
            return;
        }
        Recipe.Substitutes now = current.substitutes();
        setDraft(current.withSubstitutes(items
                ? new Recipe.Substitutes(!now.items(), now.fluids())
                : new Recipe.Substitutes(now.items(), !now.fluids())));
    }

    private void setMode(Recipe.Mode mode) {
        RecipeDraft current = draft;
        if (current == null || current.mode() == mode) {
            return;
        }
        selected = -1;
        inputScroll = 0;
        outputScroll = 0;
        workerOpen = false;
        setDraft(current.withMode(mode));
        rebuildWidgets();
    }

    private void close() {
        RecipeDrafts.close();
        if (minecraft != null) {
            minecraft.setScreen(new RecipeBookScreen(menu, parent(), terminalTitle(), returnView));
        }
    }

    private void copyToManual() {
        RecipeDraft current = draft;
        if (current != null) {
            setDraft(current.copyToManual());
            rebuildWidgets();
        }
    }

    private void save() {
        Recipe recipe = built.recipe().orElse(null);
        RecipeDraft current = draft;
        if (recipe == null || current == null || saveBlocked() != null) {
            return;
        }
        sentSave = recipe;
        Platform.get().network().sendToServer(new EditorPayloads.Save(menu.containerId, recipe, !current.editing()));
    }

    /** The player's recording as the server last told: 0 none, 1 running, 2 a kept draft. */
    private int recordState() {
        EditorPayloads.Info info = info();
        if (info == null) {
            return 0;
        }
        return info.recording() ? 1 : info.recorded().isPresent() ? 2 : 0;
    }

    /** Record (batch D): stops a running recording, whose draft then loads, or loads the kept draft. */
    private void record() {
        EditorPayloads.Info info = info();
        if (info == null) {
            return;
        }
        if (info.recording()) {
            awaitingRecording = true;
            Platform.get().network().sendToServer(new EditorPayloads.StopRecording(menu.containerId));
        } else if (info.recorded().isPresent()) {
            loadRecording(info.recorded().get());
        }
    }

    private void loadRecording(Recipe recorded) {
        RecipeDrafts.recordingShown(recorded.id());
        selected = -1;
        setDraft(RecipeDraft.recorded(recorded, level()));
        rebuildWidgets();
    }

    private void delete() {
        RecipeDraft current = draft;
        if (current == null || current.id().isEmpty()) {
            return;
        }
        if (ticks >= deleteArmedUntil) {
            deleteArmedUntil = ticks + CONFIRM_TICKS;
            return;
        }
        deleteArmedUntil = -1;
        sentDelete = current.id().get();
        Platform.get().network().sendToServer(new EditorPayloads.Delete(menu.containerId, current.id().get()));
    }

    private void say(Component text, int colour) {
        message = text;
        messageColour = colour;
        messageUntil = ticks + MESSAGE_TICKS;
    }

    @Override
    public void tick() {
        super.tick();
        ticks++;
        receive();
    }

    // Each payload arrives as a new object; identity is the cheap per-tick check for a new one.
    @SuppressWarnings("ReferenceEquality")
    private void receive() {
        EditorPayloads.Info info = info();
        if (awaitingRecording && info != null && !info.recording()) {
            awaitingRecording = false;
            info.recorded().ifPresent(this::loadRecording);
        }
        UUID waiting = loading;
        EditorPayloads.Opened opened = EditorPayloads.opened(menu.containerId);
        if (waiting != null && opened != null && opened.bookId().equals(waiting)) {
            loading = null;
            if (opened.recipe().isPresent()) {
                setDraft(RecipeDraft.of(opened.recipe().get(), opened.detected(), level()));
            } else {
                setDraft(RecipeDraft.empty());
                say(Component.translatable(BookContent.result(EditorPayloads.Result.MISSING)),
                        Accent.palette().amber());
            }
            rebuildWidgets();
        }
        EditorPayloads.Saved saved = EditorPayloads.saved(menu.containerId);
        if (saved == null || saved == lastSaved) {
            return;
        }
        lastSaved = saved;
        Recipe sent = sentSave;
        if (sent != null && saved.bookId().equals(sent.id())) {
            sentSave = null;
            if (saved.result() == EditorPayloads.Result.SAVED) {
                setDraft(RecipeDraft.of(sent, false, level()));
                say(Component.translatable(BookContent.result(saved.result())), Accent.palette().green());
                rebuildWidgets();
            } else {
                say(Component.translatable(BookContent.result(saved.result())), Accent.palette().amber());
            }
        }
        UUID deleting = sentDelete;
        if (deleting != null && saved.bookId().equals(deleting)) {
            sentDelete = null;
            if (saved.result() == EditorPayloads.Result.DELETED) {
                close();
            } else {
                say(Component.translatable(BookContent.result(saved.result())), Accent.palette().amber());
            }
        }
    }

    // ---- slots

    /** Where input place {@code slot} is drawn, or null when it is not shown. */
    private int @Nullable [] inputAt(RecipeDraft current, int slot) {
        return switch (current.mode()) {
            case CRAFTING -> slot < 9 ? new int[]{GRID_X + slot % 3 * 18, GRID_Y + slot / 3 * 18} : null;
            case SMITHING -> slot < 3 ? new int[]{GRID_X + slot * 18, GRID_Y + 18} : null;
            case STONECUTTING -> slot == 0 ? new int[]{GRID_X + 18, GRID_Y + 18} : null;
            case PROCESSING -> {
                int row = slot / 3 - inputScroll;
                yield row >= 0 && row < ROWS ? new int[]{GRID_X + slot % 3 * 18, GRID_Y + row * 18} : null;
            }
        };
    }

    /** Where output {@code slot} is drawn, or null when it is not shown. */
    private int @Nullable [] outputAt(RecipeDraft current, int slot) {
        if (current.mode() != Recipe.Mode.PROCESSING) {
            return slot == 0 ? new int[]{OUT_X, GRID_Y + 18} : null;
        }
        int row = slot - outputScroll;
        return row >= 0 && row < ROWS ? new int[]{OUT_X, GRID_Y + row * 18} : null;
    }

    /** The selection number of the editor slot under the mouse, or -1. */
    private int slotAt(double mouseX, double mouseY) {
        RecipeDraft current = draft;
        if (current == null) {
            return -1;
        }
        for (int slot = 0; slot < RecipeDraft.inputSlots(current.mode()); slot++) {
            int[] at = inputAt(current, slot);
            if (at != null && inside(mouseX, mouseY, left + at[0], top + at[1], 18, 18)) {
                return slot;
            }
        }
        for (int slot = 0; slot < RecipeDraft.outputSlots(current.mode()); slot++) {
            int[] at = outputAt(current, slot);
            if (at != null && inside(mouseX, mouseY, left + at[0], top + at[1], 18, 18)) {
                return OUTPUT + slot;
            }
        }
        return -1;
    }

    private static boolean inside(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    /** Units a click sets: one item, a bucket of a fluid. */
    private static long bucket(StoredKey<?> key) {
        return key.type() == ResourceTypes.ITEM ? 1 : key.type().unit().perBucket();
    }

    /**
     * Sets editor slot {@code slot} (a selection number) to {@code amount} of {@code key}; a table slot takes one item,
     * no fluid; a table's output is found, not set. False when nothing changed.
     */
    private boolean put(int slot, StoredKey<?> key, long amount) {
        RecipeDraft current = draft;
        if (current == null || !editable() || !StorageKeys.storable(key)) {
            return false;
        }
        boolean table = current.mode() != Recipe.Mode.PROCESSING;
        if (slot >= OUTPUT) {
            if (table || slot - OUTPUT >= RecipeDraft.MAX_OUTPUTS) {
                return false;
            }
            setDraft(current.withOutput(slot - OUTPUT, new PatternOutput(key, amount, 1f)));
        } else {
            if (slot >= RecipeDraft.inputSlots(current.mode()) || (table && !(key.key() instanceof ItemKey))) {
                return false;
            }
            setDraft(current.withInput(slot, RecipeDraft.Slot.of(key, table ? 1 : amount)));
        }
        rebuildWidgets();
        return true;
    }

    /** The selected slot, or the first empty input of the mode when none is selected; -1 for none. */
    private int target() {
        RecipeDraft current = draft;
        if (current == null) {
            return -1;
        }
        if (selected >= 0) {
            return selected;
        }
        for (int slot = 0; slot < RecipeDraft.inputSlots(current.mode()); slot++) {
            if (current.input(slot).isEmpty()) {
                return slot;
            }
        }
        return -1;
    }

    /** A ghost from the inventory, the network list or a recipe viewer: one of {@code key} into the target slot. */
    private void ghost(StoredKey<?> key) {
        int slot = target();
        if (slot >= 0 && put(slot, key, bucket(key)) && selected < 0) {
            selected = slot;
            rebuildWidgets();
        }
    }

    /** The areas recipe viewers may drop an ingredient on, as selection numbers with their screen rectangles. */
    public List<DropTarget> dropTargets() {
        List<DropTarget> targets = new ArrayList<>();
        RecipeDraft current = draft;
        if (current == null || !editable()) {
            return targets;
        }
        for (int slot = 0; slot < RecipeDraft.inputSlots(current.mode()); slot++) {
            int[] at = inputAt(current, slot);
            if (at != null) {
                targets.add(new DropTarget(slot, new Rect2i(left + at[0], top + at[1], 18, 18)));
            }
        }
        if (current.mode() == Recipe.Mode.PROCESSING) {
            for (int slot = 0; slot < RecipeDraft.MAX_OUTPUTS; slot++) {
                int[] at = outputAt(current, slot);
                if (at != null) {
                    targets.add(new DropTarget(OUTPUT + slot, new Rect2i(left + at[0], top + at[1], 18, 18)));
                }
            }
        }
        return targets;
    }

    /** A slot a recipe viewer may drop onto: its selection number and where it is. */
    public record DropTarget(int slot, Rect2i area) {
    }

    /** A recipe viewer's ingredient dropped onto {@code target}: one of it (a bucket of a fluid), selected. */
    public void drop(int target, StoredKey<?> key) {
        if (put(target, key, bucket(key))) {
            selected = target;
            rebuildWidgets();
        }
    }

    /** The panel's bounds, for recipe viewers placing their lists beside it. */
    public Rect2i bounds() {
        return new Rect2i(left, top - AccentFrame.TAB_HEIGHT, WIDTH, HEIGHT + AccentFrame.TAB_HEIGHT);
    }

    // ---- input

    @Override
    public boolean keyPressed(KeyEvent event) {
        EditBox label = labelBox;
        if (label != null && typingLabel) {
            if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
                String text = label.getValue().strip();
                RecipeDraft current = draft;
                if (!text.isEmpty() && current != null) {
                    setDraft(current.withWorker(Optional.of(current.mode() == Recipe.Mode.PROCESSING
                            ? new WorkerType.Machine(new WorkerType.Target.Group(text))
                            : new WorkerType.Crafter(Optional.of(text)))));
                }
                typingLabel = false;
                rebuildWidgets();
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
                typingLabel = false;
                rebuildWidgets();
                return true;
            }
        }
        if (workerOpen && event.key() == GLFW.GLFW_KEY_ESCAPE) {
            workerOpen = false;
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int step = scrollY > 0 ? -1 : scrollY < 0 ? 1 : 0;
        RecipeDraft current = draft;
        if (workerOpen) {
            workerScroll = Math.clamp(workerScroll + step, 0, Math.max(0, workerOptions().size() + 1 - POPUP_ROWS));
            return true;
        }
        if (current != null && current.mode() == Recipe.Mode.PROCESSING) {
            if (inside(mouseX, mouseY, left + GRID_X, top + GRID_Y, 64, ROWS * 18)) {
                inputScroll = Math.clamp(inputScroll + step, 0, ScrollBar.maxOffset(RecipeDraft.MAX_INPUTS / 3, ROWS));
                return true;
            }
            if (inside(mouseX, mouseY, left + OUT_X, top + GRID_Y, 28, ROWS * 18)) {
                outputScroll = Math.clamp(outputScroll + step, 0, ScrollBar.maxOffset(RecipeDraft.MAX_OUTPUTS, ROWS));
                return true;
            }
        }
        if (current != null && current.mode() == Recipe.Mode.STONECUTTING && slotAt(mouseX, mouseY) == OUTPUT
                && editable() && level() != null) {
            setDraft(current.cycled(level(), step));
            return true;
        }
        if (inside(mouseX, mouseY, left + NET_X, top + NET_Y, NET_COLUMNS * 18 + 8, NET_ROWS * 18)) {
            networkScroll = Math.clamp(networkScroll + step, 0,
                    Math.max(0, (networkKeys.size() + NET_COLUMNS - 1) / NET_COLUMNS - NET_ROWS));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        if (workerOpen) {
            workerClick(mouseX, mouseY);
            return true;
        }
        RecipeDraft current = draft;
        int slot = slotAt(mouseX, mouseY);
        if (current != null && slot >= 0) {
            slotClick(current, slot, event);
            return true;
        }
        if (current != null && overrideClick(current, mouseX, mouseY)) {
            return true;
        }
        if (event.button() == 0 && current != null && minecraft != null && minecraft.player != null) {
            for (int i = 0; i < 36; i++) {
                int[] at = inventoryAt(i);
                if (inside(mouseX, mouseY, left + at[0], top + at[1], 18, 18)) {
                    ItemStack stack = minecraft.player.getInventory().getItem(i);
                    StoredKey<?> key = keyOf(stack, event.hasShiftDown());
                    if (key != null) {
                        ghost(key);
                    }
                    return true;
                }
            }
            for (int i = 0; i < NET_COLUMNS * NET_ROWS; i++) {
                int index = networkScroll * NET_COLUMNS + i;
                if (index < networkKeys.size() && inside(mouseX, mouseY, left + NET_X + i % NET_COLUMNS * 18,
                        top + NET_Y + i / NET_COLUMNS * 18, 18, 18)) {
                    ghost(networkKeys.get(index));
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    /** The key a click on {@code stack} sets: the item, or with shift the fluid (or chemical) it holds. */
    private static @Nullable StoredKey<?> keyOf(ItemStack stack, boolean contents) {
        if (stack.isEmpty()) {
            return null;
        }
        if (contents) {
            return ResourcePicks.contained(stack, true).orElse(null);
        }
        return StorageKeys.of(ItemKey.of(stack.copyWithCount(1)));
    }

    private void slotClick(RecipeDraft current, int slot, MouseButtonEvent event) {
        ItemStack carried = menu.getCarried();
        boolean table = current.mode() != Recipe.Mode.PROCESSING;
        if (event.button() == 0 && !carried.isEmpty()) {
            StoredKey<?> key = keyOf(carried, event.hasShiftDown());
            if (key != null) {
                long amount = key.type() == ResourceTypes.ITEM ? carried.getCount() : bucket(key);
                if (put(slot, key, amount)) {
                    selected = slot;
                    rebuildWidgets();
                }
            }
            return;
        }
        if (event.button() == 0 && event.hasShiftDown() && editable()) {
            if (slot >= OUTPUT) {
                if (!table) {
                    setDraft(current.withOutput(slot - OUTPUT, null));
                }
            } else {
                setDraft(current.withInput(slot, null));
            }
            selected = -1;
            rebuildWidgets();
            return;
        }
        if (table && slot >= OUTPUT) {
            Level level = level();
            if (current.mode() == Recipe.Mode.STONECUTTING && editable() && level != null) {
                setDraft(current.cycled(level, event.button() == 1 ? -1 : 1));
            }
            return;
        }
        selected = selected == slot && event.button() == 0 ? -1 : slot;
        rebuildWidgets();
    }

    /** The three override lines of a selected input: default, pin, open tag. */
    private boolean overrideClick(RecipeDraft current, double mouseX, double mouseY) {
        if (selected < 0 || selected >= OUTPUT || !editable()) {
            return false;
        }
        Optional<RecipeDraft.Slot> input = current.input(selected);
        if (input.isEmpty()) {
            return false;
        }
        for (int line = 0; line < 3; line++) {
            int y = top + DETAILS_Y + 12 + line * 9 + (current.mode() == Recipe.Mode.PROCESSING ? 14 : 0);
            if (inside(mouseX, mouseY, left + GRID_X, y - 1, 150, 9)) {
                Optional<Recipe.SlotOverride> override = switch (line) {
                    case 1 -> Optional.of(new Recipe.SlotOverride.PinExact(input.get().key()));
                    case 2 -> DraftFill.openTag(input.get()).map(Recipe.SlotOverride.OpenTag::new);
                    default -> Optional.empty();
                };
                if (line != 2 || override.isPresent()) {
                    setDraft(current.withOverride(selected, override));
                }
                return true;
            }
        }
        return false;
    }

    /** The worker types the pick list shows: the network's, of the mode's kind, the draft's own first if not listed. */
    private List<WorkerType> workerOptions() {
        List<WorkerType> options = new ArrayList<>();
        RecipeDraft current = draft;
        EditorPayloads.Info info = info();
        if (current == null) {
            return options;
        }
        boolean crafter = current.mode() != Recipe.Mode.PROCESSING;
        if (crafter) {
            options.add(WorkerType.crafter());
        }
        current.worker().ifPresent(options::add);
        if (info != null) {
            for (WorkerType type : info.workers()) {
                if ((type instanceof WorkerType.Crafter) == crafter && !options.contains(type)) {
                    options.add(type);
                }
            }
        }
        return options;
    }

    private void workerClick(double mouseX, double mouseY) {
        workerOpen = false;
        RecipeDraft current = draft;
        List<WorkerType> options = workerOptions();
        int x = left + WORKER_X;
        int y = top + DETAILS_Y + 24;
        if (current == null || !inside(mouseX, mouseY, x, y, POPUP_WIDTH, POPUP_ROWS * POPUP_ROW)) {
            return;
        }
        int index = workerScroll + (int) (mouseY - y) / POPUP_ROW;
        if (index < options.size()) {
            WorkerType picked = options.get(index);
            setDraft(current.withWorker(picked.equals(WorkerType.crafter()) ? Optional.empty() : Optional.of(picked)));
        } else if (index == options.size()) {
            typingLabel = true;
            rebuildWidgets();
        }
    }

    // ---- drawing

    private static int[] inventoryAt(int index) {
        return index < 9
                ? new int[]{INV_X + index * 18, INV_Y + 58}
                : new int[]{INV_X + (index - 9) % 9 * 18, INV_Y + (index - 9) / 9 * 18};
    }

    /** The network's keys for the list, rebuilt when the synced list or the search changed, most stored first. */
    private void refreshNetwork() {
        int version = menu.clientList().version();
        if (version == networkVersion) {
            return;
        }
        networkVersion = version;
        networkKeys.clear();
        String query = networkQuery.strip().toLowerCase(Locale.ROOT);
        List<long[]> order = new ArrayList<>();
        for (IntIterator it = menu.clientList().ids().iterator(); it.hasNext();) {
            int id = it.nextInt();
            StoredKey<?> key = menu.clientList().entry(id);
            if (key == null || !StorageKeys.storable(key) || key.type() == ResourceTypes.ENERGY) {
                continue;
            }
            if (!query.isEmpty() && !KeyDisplay.name(key).getString().toLowerCase(Locale.ROOT).contains(query)) {
                continue;
            }
            order.add(new long[]{menu.clientList().count(id), id});
        }
        order.sort((a, b) -> Long.compare(b[0], a[0]));
        for (long[] entry : order) {
            StoredKey<?> key = menu.clientList().entry((int) entry[1]);
            if (key != null) {
                networkKeys.add(key);
            }
        }
        networkScroll = Math.clamp(networkScroll, 0,
                Math.max(0, (networkKeys.size() + NET_COLUMNS - 1) / NET_COLUMNS - NET_ROWS));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        refreshNetwork();
        RecipeDraft current = draft;
        for (int i = 0; i < MODES.length; i++) {
            graphics.item(modeIcon(MODES[i]), left + WIDTH - 23, top + 20 + i * 22);
        }
        if (current == null) {
            AccentFrame.text(graphics, font, Component.translatable(BookContent.LOADING_RECIPE), left + GRID_X,
                    top + GRID_Y + 20, 150, AccentFrame.label(), mouseX, mouseY);
        } else {
            drawSlots(graphics, current, mouseX, mouseY);
            drawDetails(graphics, current, mouseX, mouseY);
        }
        drawStatus(graphics, current, mouseX, mouseY);
        drawInventory(graphics, mouseX, mouseY);
        drawNetwork(graphics, mouseX, mouseY);
        if (workerOpen) {
            drawWorkers(graphics, mouseX, mouseY);
        }
        ItemStack carried = menu.getCarried();
        if (!carried.isEmpty()) {
            graphics.item(carried, mouseX - 8, mouseY - 8);
            graphics.itemDecorations(font, carried, mouseX - 8, mouseY - 8);
        }
    }

    private void drawSlots(GuiGraphicsExtractor graphics, RecipeDraft current, int mouseX, int mouseY) {
        for (int slot = 0; slot < RecipeDraft.inputSlots(current.mode()); slot++) {
            int[] at = inputAt(current, slot);
            if (at == null) {
                continue;
            }
            int x = left + at[0];
            int y = top + at[1];
            AccentFrame.slot(graphics, x + 1, y + 1);
            Optional<RecipeDraft.Slot> input = current.input(slot);
            if (input.isPresent()) {
                drawKey(graphics, input.get().key(), input.get().amount(), x, y,
                        current.mode() == Recipe.Mode.PROCESSING);
                Recipe.SlotOverride override = current.overrides().get(slot);
                if (override != null) {
                    // Amber edge: pinned; cyan edge: open to a tag (mockup: "Amber slot: pinned").
                    int colour = override instanceof Recipe.SlotOverride.PinExact
                            ? Accent.palette().amber()
                            : Accent.theme().heading();
                    graphics.fill(x, y, x + 18, y + 1, colour);
                    graphics.fill(x, y + 17, x + 18, y + 18, colour);
                }
            }
            if (slot == selected) {
                graphics.outline(x, y, 18, 18, Accent.palette().bright());
            }
            if (inside(mouseX, mouseY, x, y, 18, 18) && !workerOpen) {
                graphics.fill(x + 1, y + 1, x + 17, y + 17, 0x40FFFFFF);
                slotTooltip(graphics, current, slot, mouseX, mouseY);
            }
        }
        int arrowX = left + (current.mode() == Recipe.Mode.PROCESSING ? 80 : 74);
        int arrowY = top + GRID_Y + 23;
        graphics.fill(arrowX, arrowY + 3, arrowX + 14, arrowY + 5, AccentFrame.label());
        for (int i = 0; i < 4; i++) {
            graphics.fill(arrowX + 14 + i, arrowY + i, arrowX + 15 + i, arrowY + 8 - i, AccentFrame.label());
        }
        for (int slot = 0; slot < RecipeDraft.outputSlots(current.mode()); slot++) {
            int[] at = outputAt(current, slot);
            if (at == null) {
                continue;
            }
            int x = left + at[0];
            int y = top + at[1];
            AccentFrame.slot(graphics, x + 1, y + 1);
            Optional<PatternOutput> output = current.output(slot);
            if (output.isPresent()) {
                drawKey(graphics, output.get().key(), output.get().amount(), x, y, true);
                if (!output.get().guaranteed()) {
                    OverItems.push(graphics);
                    graphics.text(font, "%", x + 1, y + 1, Accent.palette().gold(), true);
                    OverItems.pop(graphics);
                }
            }
            if (OUTPUT + slot == selected) {
                graphics.outline(x, y, 18, 18, Accent.palette().bright());
            }
            if (inside(mouseX, mouseY, x, y, 18, 18) && !workerOpen) {
                graphics.fill(x + 1, y + 1, x + 17, y + 17, 0x40FFFFFF);
                slotTooltip(graphics, current, OUTPUT + slot, mouseX, mouseY);
            }
        }
    }

    private void drawKey(GuiGraphicsExtractor graphics, StoredKey<?> key, long amount, int x, int y,
            boolean showAmount) {
        KeyDisplay.draw(graphics, key, x + 1, y + 1);
        if (showAmount && (amount > 1 || key.type() != ResourceTypes.ITEM)) {
            String text = KeyDisplay.amount(key, amount);
            OverItems.push(graphics);
            graphics.pose().pushMatrix();
            graphics.pose().translate(x + 17 - font.width(text) * 0.5f, y + 13);
            graphics.pose().scale(0.5f, 0.5f);
            graphics.text(font, text, 0, 0, Accent.palette().bright(), true);
            graphics.pose().popMatrix();
            OverItems.pop(graphics);
        }
    }

    private void slotTooltip(GuiGraphicsExtractor graphics, RecipeDraft current, int slot, int mouseX, int mouseY) {
        List<Component> lines = new ArrayList<>(4);
        if (slot >= OUTPUT) {
            Optional<PatternOutput> output = current.output(slot - OUTPUT);
            if (output.isEmpty()) {
                return;
            }
            lines.add(Component.literal(KeyDisplay.amount(output.get().key(), output.get().amount()) + " ")
                    .append(KeyDisplay.name(output.get().key())));
            if (!output.get().guaranteed()) {
                lines.add(Component.translatable(BookContent.CHANCE_TOOLTIP, percentText(output.get().chance()))
                        .withColor(Accent.palette().gold()));
            }
        } else {
            Optional<RecipeDraft.Slot> input = current.input(slot);
            if (input.isEmpty()) {
                lines.add(Component.translatable(BookContent.SLOTS_HINT).withColor(AccentFrame.label()));
                graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
                return;
            }
            lines.add(Component.literal(KeyDisplay.amount(input.get().key(), input.get().amount()) + " ")
                    .append(KeyDisplay.name(input.get().key())));
            if (input.get().tag().isPresent()) {
                lines.add(Component.translatable(BookContent.TAG_INPUT, tagName(input.get().tag().get()))
                        .withColor(AccentFrame.label()));
            }
            Recipe.SlotOverride override = current.overrides().get(slot);
            if (override instanceof Recipe.SlotOverride.PinExact) {
                lines.add(Component.translatable(BookContent.PINNED).withColor(Accent.palette().amber()));
            } else if (override instanceof Recipe.SlotOverride.OpenTag open) {
                lines.add(Component.translatable(BookContent.OPEN_TAG, "#" + open.tag().location())
                        .withColor(Accent.theme().heading()));
            }
        }
        graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
    }

    private static String tagName(PatternIngredient ingredient) {
        return switch (ingredient) {
            case PatternIngredient.ItemTag item -> "#" + item.tag().location();
            case PatternIngredient.FluidTag fluid -> "#" + fluid.tag().location();
            case PatternIngredient.Exact exact -> "";
        };
    }

    private void drawDetails(GuiGraphicsExtractor graphics, RecipeDraft current, int mouseX, int mouseY) {
        int x = left + GRID_X;
        int y = top + DETAILS_Y;
        AccentFrame.text(graphics, font, Component.translatable(BookContent.WORKER), left + WORKER_X, y, 60,
                AccentFrame.label(), mouseX, mouseY);
        AccentFrame.text(graphics, font, Component.translatable(BookContent.PRIORITY), left + WORKER_X, y + 29, 28,
                AccentFrame.label(), mouseX, mouseY);
        if (selected < 0) {
            return;
        }
        boolean output = selected >= OUTPUT;
        Component title = Component.translatable(output ? BookContent.OUTPUT_SLOT : BookContent.SLOT,
                (output ? selected - OUTPUT : selected) + 1);
        AccentFrame.text(graphics, font, title, x, y, 150, AccentFrame.text(), mouseX, mouseY);
        boolean processing = current.mode() == Recipe.Mode.PROCESSING;
        if (processing && (amountBox != null)) {
            AccentFrame.text(graphics, font, Component.translatable(BookContent.AMOUNT), x, y + 12, 44,
                    AccentFrame.label(), mouseX, mouseY);
        }
        if (output) {
            if (chanceBox != null) {
                AccentFrame.text(graphics, font, Component.translatable(BookContent.CHANCE), x, y + 26, 44,
                        AccentFrame.label(), mouseX, mouseY);
            }
            return;
        }
        Optional<RecipeDraft.Slot> input = current.input(selected);
        if (input.isEmpty()) {
            return;
        }
        Recipe.SlotOverride override = current.overrides().get(selected);
        Optional<TagKey<?>> tag = DraftFill.openTag(input.get());
        Component[] lines = {Component.translatable(BookContent.OVERRIDE_DEFAULT),
                Component.translatable(BookContent.OVERRIDE_PIN),
                tag.isPresent()
                        ? Component.translatable(BookContent.OVERRIDE_TAG).append(" #" + tag.get().location())
                        : Component.translatable(BookContent.OVERRIDE_NO_TAG)};
        int chosen = override == null ? 0 : override instanceof Recipe.SlotOverride.PinExact ? 1 : 2;
        for (int line = 0; line < lines.length; line++) {
            int lineY = y + 12 + line * 9 + (processing ? 14 : 0);
            boolean live = editable() && (line != 2 || tag.isPresent());
            int colour = line == chosen
                    ? (line == 1 ? Accent.palette().amber() : line == 2 ? Accent.theme().heading() : AccentFrame.text())
                    : live ? AccentFrame.label() : Accent.palette().dim();
            Component text = Component.literal(line == chosen ? "(o) " : "( ) ").append(lines[line]);
            AccentFrame.text(graphics, font, text, x, lineY, 150, colour, mouseX, mouseY);
        }
    }

    private void drawStatus(GuiGraphicsExtractor graphics, @Nullable RecipeDraft current, int mouseX, int mouseY) {
        int x = left + GRID_X;
        int y = top + STATUS_Y;
        int width = WIDTH - 2 * GRID_X;
        Component text;
        int colour;
        if (message != null && ticks < messageUntil) {
            text = message;
            colour = messageColour;
        } else if (current != null && current.detected()) {
            text = Component.translatable(BookContent.READ_ONLY);
            colour = Accent.palette().amber();
        } else if (current != null && noWorker(current)) {
            text = Component.translatable(BookContent.NO_WORKER);
            colour = Accent.palette().amber();
        } else if (current != null && selected >= 0 && editable()) {
            // The selected slot waits for an item: say so, so the mode is visible.
            boolean output = selected >= OUTPUT;
            text = Component.translatable(BookContent.FILL_HINT, (output ? selected - OUTPUT : selected) + 1);
            colour = AccentFrame.text();
        } else {
            text = Component.translatable(BookContent.SLOTS_HINT);
            colour = AccentFrame.label();
        }
        if (colour == Accent.palette().amber()) {
            graphics.fill(x - 2, y - 2, x + width, y + 9, Accent.withAlpha(Accent.palette().amber(), 0x40));
        }
        AccentFrame.text(graphics, font, text, x, y, width - 2, colour, mouseX, mouseY);
    }

    /**
     * Whether no worker of the network offers the draft's worker type, as far as the editor knows (batch C decision 7:
     * a table recipe without any Crafter). A recipe type target is not checked here.
     */
    private boolean noWorker(RecipeDraft current) {
        EditorPayloads.Info info = info();
        if (info == null) {
            return false;
        }
        WorkerType type = current.mode() == Recipe.Mode.PROCESSING
                ? current.worker().orElse(null)
                : current.worker().orElse(WorkerType.crafter());
        if (type == null || (type instanceof WorkerType.Machine machine
                && machine.target() instanceof WorkerType.Target.RecipeType)) {
            return false;
        }
        return !info.workers().contains(type);
    }

    private void drawInventory(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (minecraft == null || minecraft.player == null) {
            return;
        }
        for (int i = 0; i < 36; i++) {
            int[] at = inventoryAt(i);
            int x = left + at[0];
            int y = top + at[1];
            AccentFrame.slot(graphics, x + 1, y + 1);
            ItemStack stack = minecraft.player.getInventory().getItem(i);
            if (!stack.isEmpty()) {
                graphics.item(stack, x + 1, y + 1);
                graphics.itemDecorations(font, stack, x + 1, y + 1);
            }
            if (inside(mouseX, mouseY, x, y, 18, 18) && !workerOpen) {
                graphics.fill(x + 1, y + 1, x + 17, y + 17, 0x40FFFFFF);
                if (!stack.isEmpty() && menu.getCarried().isEmpty()) {
                    graphics.setTooltipForNextFrame(font, stack, mouseX, mouseY);
                }
            }
        }
    }

    private void drawNetwork(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        for (int i = 0; i < NET_COLUMNS * NET_ROWS; i++) {
            int x = left + NET_X + i % NET_COLUMNS * 18;
            int y = top + NET_Y + i / NET_COLUMNS * 18;
            AccentFrame.slot(graphics, x + 1, y + 1);
            int index = networkScroll * NET_COLUMNS + i;
            if (index >= networkKeys.size()) {
                continue;
            }
            StoredKey<?> key = networkKeys.get(index);
            KeyDisplay.draw(graphics, key, x + 1, y + 1);
            if (inside(mouseX, mouseY, x, y, 18, 18) && !workerOpen) {
                graphics.fill(x + 1, y + 1, x + 17, y + 17, 0x40FFFFFF);
                if (menu.getCarried().isEmpty()) {
                    graphics.setTooltipForNextFrame(font, KeyDisplay.name(key), mouseX, mouseY);
                }
            }
        }
        int rows = (networkKeys.size() + NET_COLUMNS - 1) / NET_COLUMNS;
        ScrollBar.draw(graphics, left + NET_X + NET_COLUMNS * 18 + 2, top + NET_Y, ScrollBar.WIDTH, NET_ROWS * 18, rows,
                NET_ROWS, networkScroll, false);
    }

    private void drawWorkers(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        List<WorkerType> options = workerOptions();
        int x = left + WORKER_X;
        int y = top + DETAILS_Y + 24;
        int shown = Math.min(POPUP_ROWS, options.size() + 1 - workerScroll);
        graphics.fill(x - 1, y - 1, x + POPUP_WIDTH + 1, y + shown * POPUP_ROW + 1, AccentFrame.outline());
        graphics.fill(x, y, x + POPUP_WIDTH, y + shown * POPUP_ROW, AccentFrame.graphite());
        for (int row = 0; row < shown; row++) {
            int index = workerScroll + row;
            int rowY = y + row * POPUP_ROW;
            if (inside(mouseX, mouseY, x, rowY, POPUP_WIDTH, POPUP_ROW)) {
                graphics.fill(x, rowY, x + POPUP_WIDTH, rowY + POPUP_ROW, Accent.palette().hoverFill());
            }
            Component text = index < options.size()
                    ? workerName(options.get(index))
                    : Component.translatable(BookContent.WORKER_TYPE_LABEL);
            AccentFrame.text(graphics, font, text, x + 3, rowY + (POPUP_ROW - Accent.textHeight(font)) / 2,
                    POPUP_WIDTH - 6 - POPUP_BAR, index < options.size() ? AccentFrame.text() : AccentFrame.label(),
                    mouseX, mouseY);
        }
        if (options.size() + 1 > POPUP_ROWS) {
            ScrollBar.draw(graphics, x + POPUP_WIDTH - POPUP_BAR, y, POPUP_BAR, shown * POPUP_ROW, options.size() + 1,
                    POPUP_ROWS, workerScroll, false);
        }
    }

    /** The draft shown; for tests. */
    public @Nullable RecipeDraft draft() {
        return draft;
    }
}
