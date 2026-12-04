package dev.silencebound.maxtech.storage.crafting.detect;

import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.crafting.book.BookGroups;
import dev.silencebound.maxtech.storage.crafting.book.BookList;
import dev.silencebound.maxtech.storage.crafting.book.BookPreferences;
import dev.silencebound.maxtech.storage.crafting.book.RecipeSelection;
import dev.silencebound.maxtech.storage.crafting.book.TickLimit;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.library.RecipeLibraries;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipeCodecs;
import dev.silencebound.maxtech.storage.crafting.request.CraftingSession;
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import dev.silencebound.maxtech.storage.crafting.share.RecipeData;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The Recipe Book screen's list over the network ({@link BookList}: the book's recipes and the detected ones): the
 * client asks for a page of a {@link BookList.View} ({@link Ask}) and gets it ({@link Page}); it switches a row on or
 * off ({@link Toggle}) or sets its priority ({@link Priority}) and gets the page again, a toggle first with what
 * happened ({@link Toggled}). Every payload names the terminal menu's container id; the server answers only for the
 * sender's open, valid terminal menu on a network the player may view, and changes only with craft access. One request
 * of each kind per player per tick, so a toggle right after an ask is not dropped (#265 review).
 */
public final class DetectPayloads {
    private static final StreamCodec<RegistryFriendlyByteBuf, PatternOutput> OUTPUT = ByteBufCodecs
            .fromCodecWithRegistries(PatternCodecs.OUTPUT);
    private static final StreamCodec<RegistryFriendlyByteBuf, WorkerType> WORKER = ByteBufCodecs
            .fromCodecWithRegistries(RecipeCodecs.WORKER_TYPE);
    private static final StreamCodec<ByteBuf, String> QUERY = ByteBufCodecs.stringUtf8(BookList.MAX_QUERY);
    private static final StreamCodec<ByteBuf, Optional<ResourceLocation>> OPTIONAL_ID = ByteBufCodecs
            .optional(ResourceLocation.STREAM_CODEC);
    /** Most inputs a row sends for its tooltip; the same keys are added up first. */
    public static final int MAX_SHOWN_INPUTS = 12;
    /** Most source mods a row names. */
    public static final int MAX_SOURCES = 8;
    /**
     * Most entries a grouped page carries, over all its groups: each group gets one, the first ones up to
     * {@link BookList#MAX_VARIANTS}, until this runs out.
     */
    public static final int MAX_GROUPED_ENTRIES = 100;
    /** Most entries a page carries: a flat page, or a grouped one. */
    public static final int MAX_ENTRIES = Math.max(BookList.PAGE_SIZE, MAX_GROUPED_ENTRIES);
    /**
     * Most bytes a page may take, well under the 1 MiB a clientbound custom payload may have; a page over it is sent
     * with one variant per group, then without the inputs for the tooltips.
     */
    public static final int MAX_PAGE_BYTES = 512 * 1024;
    private static final StreamCodec<ByteBuf, List<String>> SOURCES = ByteBufCodecs.stringUtf8(64)
            .apply(ByteBufCodecs.list(MAX_SOURCES));

    private static final StreamCodec<ByteBuf, Recipe.Mode> MODE = named(Recipe.Mode.values(), Recipe.Mode.PROCESSING);
    private static final StreamCodec<ByteBuf, Recipe.Source> SOURCE = named(Recipe.Source.values(),
            Recipe.Source.MANUAL);

    /** A list view as sent: query, filter, sort, the worker type it is limited to, all machines and grouping. */
    public static final StreamCodec<RegistryFriendlyByteBuf, BookList.View> VIEW = StreamCodec.composite(QUERY,
            BookList.View::query, named(BookList.Filter.values(), BookList.Filter.ALL), BookList.View::filter,
            named(BookList.Sort.values(), BookList.Sort.NAME), BookList.View::sort, ByteBufCodecs.optional(WORKER),
            BookList.View::worker, ByteBufCodecs.BOOL, BookList.View::allMachines, ByteBufCodecs.BOOL,
            BookList.View::grouped, BookList.View::new);
    /** The library behind the list as sent. */
    public static final StreamCodec<ByteBuf, BookList.Library> LIBRARY = StreamCodec.composite(
            named(BookList.State.values(), BookList.State.NO_LIBRARY), BookList.Library::state, ByteBufCodecs.VAR_INT,
            BookList.Library::size, ByteBufCodecs.VAR_INT, BookList.Library::capacity, BookList.Library::new);

    /**
     * An enum by name, so the wire format does not hang on declaration order; an unknown name reads as
     * {@code fallback}.
     */
    private static <E extends Enum<E>> StreamCodec<ByteBuf, E> named(E[] values, E fallback) {
        return ByteBufCodecs.stringUtf8(32).map(name -> {
            for (E value : values) {
                if (value.name().equals(name)) {
                    return value;
                }
            }
            return fallback;
        }, Enum::name);
    }

    /** The last page and toggle result the client got; client side only, null before the first. */
    private static volatile @Nullable Page received;
    private static volatile @Nullable Toggled toggled;
    private static final TickLimit ASKS = new TickLimit();
    private static final TickLimit TOGGLES = new TickLimit();
    private static final TickLimit PRIORITIES = new TickLimit();
    private static final TickLimit SELECTS = new TickLimit();

    private DetectPayloads() {
    }

    /**
     * One row as the client shows it; {@link BookList.Row}'s fields, the reason as an optional.
     *
     * @param inputs
     *            what goes in per craft, each key once with its amount added up, at most {@link #MAX_SHOWN_INPUTS}
     * @param canEnable
     *            whether the switch can turn it on
     * @param sources
     *            the mods the recipe comes from; several when identical recipes collapsed in a grouped view
     * @param rank
     *            its place in the preferred machines, from 0; -1 when none names its machine
     */
    public record Entry(UUID bookId, Recipe.Mode mode, Optional<ResourceLocation> recipe,
            Optional<ResourceLocation> recipeType, WorkerType worker, List<PatternOutput> inputs,
            List<PatternOutput> outputs, Recipe.Source source, boolean inBook, boolean enabled, int priority,
            Optional<DetectReason> reason, boolean canEnable, boolean selected, List<String> sources, int rank) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.of((buffer, entry) -> {
            UUIDUtil.STREAM_CODEC.encode(buffer, entry.bookId());
            MODE.encode(buffer, entry.mode());
            OPTIONAL_ID.encode(buffer, entry.recipe());
            OPTIONAL_ID.encode(buffer, entry.recipeType());
            WORKER.encode(buffer, entry.worker());
            OUTPUT.apply(ByteBufCodecs.list(MAX_SHOWN_INPUTS)).encode(buffer, entry.inputs());
            OUTPUT.apply(ByteBufCodecs.list(PatternCodecs.MAX_OUTPUTS)).encode(buffer, entry.outputs());
            SOURCE.encode(buffer, entry.source());
            buffer.writeBoolean(entry.inBook());
            buffer.writeBoolean(entry.enabled());
            buffer.writeVarInt(entry.priority());
            buffer.writeVarInt(entry.reason().map(reason -> reason.id() + 1).orElse(0));
            buffer.writeBoolean(entry.canEnable());
            buffer.writeBoolean(entry.selected());
            SOURCES.encode(buffer, entry.sources());
            buffer.writeVarInt(entry.rank() + 1);
        }, buffer -> {
            UUID id = UUIDUtil.STREAM_CODEC.decode(buffer);
            Recipe.Mode mode = MODE.decode(buffer);
            Optional<ResourceLocation> recipe = OPTIONAL_ID.decode(buffer);
            Optional<ResourceLocation> type = OPTIONAL_ID.decode(buffer);
            WorkerType worker = WORKER.decode(buffer);
            List<PatternOutput> inputs = OUTPUT.apply(ByteBufCodecs.list(MAX_SHOWN_INPUTS)).decode(buffer);
            List<PatternOutput> outputs = OUTPUT.apply(ByteBufCodecs.list(PatternCodecs.MAX_OUTPUTS)).decode(buffer);
            Recipe.Source source = SOURCE.decode(buffer);
            boolean inBook = buffer.readBoolean();
            boolean enabled = buffer.readBoolean();
            int priority = buffer.readVarInt();
            int reason = buffer.readVarInt();
            boolean canEnable = buffer.readBoolean();
            boolean selected = buffer.readBoolean();
            List<String> sources = SOURCES.decode(buffer);
            int rank = buffer.readVarInt() - 1;
            return new Entry(id, mode, recipe, type, worker, inputs, outputs, source, inBook, enabled, priority,
                    reason == 0 ? Optional.empty() : Optional.of(DetectReason.byId(reason - 1)), canEnable, selected,
                    sources, rank);
        });

        /** This entry without its inputs, for a page that would be too large. */
        public Entry withoutInputs() {
            return new Entry(bookId, mode, recipe, recipeType, worker, List.of(), outputs, source, inBook, enabled,
                    priority, reason, canEnable, selected, sources, rank);
        }

        public Entry {
            inputs = List.copyOf(inputs);
            outputs = List.copyOf(outputs);
            sources = List.copyOf(sources.size() > MAX_SOURCES ? sources.subList(0, MAX_SOURCES) : sources);
        }

        /**
         * The row as sent; {@code selected} whether the player selected it to copy, {@code sources} and {@code rank} as
         * in a grouped view ({@link BookGroups.Variant}).
         */
        public static Entry of(BookList.Row row, boolean selected, List<String> sources, int rank) {
            return new Entry(row.bookId(), row.mode(), row.recipe(), row.recipeType(), row.worker(), shownInputs(row),
                    row.outputs(), row.source(), row.inBook(), row.enabled(), row.priority(),
                    Optional.ofNullable(row.reason()), row.canEnable(), selected, sources,
                    rank == BookPreferences.UNRANKED ? -1 : rank);
        }

        /** {@link #of(BookList.Row, boolean, List, int)} for a flat view: its own source and rank. */
        public static Entry of(BookList.Row row, boolean selected, BookPreferences preferences) {
            return of(row, selected, row.recipe().isPresent() ? List.of(row.recipe().get().getNamespace()) : List.of(),
                    preferences.rank(row.recipeType(), row.worker()));
        }

        /**
         * The row's inputs for a tooltip: each picked key once, amounts added up, at most {@link #MAX_SHOWN_INPUTS}.
         */
        static List<PatternOutput> shownInputs(BookList.Row row) {
            List<PatternOutput> shown = new ArrayList<>(Math.min(row.picked().size(), MAX_SHOWN_INPUTS));
            for (int i = 0; i < row.picked().size() && i < row.inputs().size(); i++) {
                StoredKey<?> key = row.picked().get(i);
                long amount = row.inputs().get(i).amount();
                boolean merged = false;
                for (int j = 0; j < shown.size(); j++) {
                    if (shown.get(j).key().equals(key)) {
                        shown.set(j, new PatternOutput(key,
                                Math.min(PatternCodecs.MAX_AMOUNT, shown.get(j).amount() + amount), 1f));
                        merged = true;
                        break;
                    }
                }
                if (!merged && shown.size() < MAX_SHOWN_INPUTS) {
                    shown.add(new PatternOutput(key, Math.min(PatternCodecs.MAX_AMOUNT, amount), 1f));
                }
            }
            return shown;
        }

        /** Whether the row can be selected to copy onto recipe data: a manual or recorded recipe of the book. */
        public boolean selectable() {
            return inBook && RecipeData.copied(source);
        }

        /** The output the row is listed by. */
        public PatternOutput mainOutput() {
            return outputs.getFirst();
        }
    }

    /** Client to server: send page {@code page} (from 0) of {@code view}. */
    public record Ask(int containerId, int page, BookList.View view) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(MaxtechStorage.id("detected_ask"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Ask::containerId, ByteBufCodecs.VAR_INT, Ask::page, VIEW, Ask::view, Ask::new);

        @Override
        public Type<Ask> type() {
            return TYPE;
        }
    }

    /**
     * One group of a grouped page: its first {@code shown} variants are the page's next entries, out of {@code total}.
     */
    public record GroupSize(int shown, int total) {
        public static final StreamCodec<ByteBuf, GroupSize> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT,
                GroupSize::shown, ByteBufCodecs.VAR_INT, GroupSize::total, GroupSize::new);
    }

    /**
     * Server to client: one page of {@code view}; {@code page} is the page shown, clamped to the last. {@code canEdit}
     * tells whether the player has craft access; {@code library} whether the book takes changes. {@code selected}
     * counts the player's selected recipes in the book; {@code allSelected} tells whether the view shows selectable
     * recipes and all of them are selected. A grouped view pages by output: {@code total} counts groups and
     * {@code groups} says how the entries split into them, best variant first; a flat view has no groups.
     */
    public record Page(int containerId, int page, int pages, int total, BookList.View view, List<Entry> entries,
            boolean canEdit, BookList.Library library, int selected, boolean allSelected,
            List<GroupSize> groups) implements CustomPacketPayload {
        public static final Type<Page> TYPE = new Type<>(MaxtechStorage.id("detected_page"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Page> CODEC = StreamCodec.of((buffer, page) -> {
            buffer.writeVarInt(page.containerId());
            buffer.writeVarInt(page.page());
            buffer.writeVarInt(page.pages());
            buffer.writeVarInt(page.total());
            VIEW.encode(buffer, page.view());
            Entry.CODEC.apply(ByteBufCodecs.list(MAX_ENTRIES)).encode(buffer, page.entries());
            buffer.writeBoolean(page.canEdit());
            LIBRARY.encode(buffer, page.library());
            buffer.writeVarInt(page.selected());
            buffer.writeBoolean(page.allSelected());
            GroupSize.CODEC.apply(ByteBufCodecs.list(BookList.GROUP_PAGE_SIZE)).encode(buffer, page.groups());
        }, buffer -> new Page(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                VIEW.decode(buffer), Entry.CODEC.apply(ByteBufCodecs.list(MAX_ENTRIES)).decode(buffer),
                buffer.readBoolean(), LIBRARY.decode(buffer), buffer.readVarInt(), buffer.readBoolean(),
                GroupSize.CODEC.apply(ByteBufCodecs.list(BookList.GROUP_PAGE_SIZE)).decode(buffer)));

        public Page {
            entries = List.copyOf(entries);
            groups = List.copyOf(groups);
        }

        /**
         * The entries of the page's row {@code at}: a grouped page's group {@code at}, best variant first, or a flat
         * page's one entry; empty past the end.
         */
        public List<Entry> row(int at) {
            if (groups.isEmpty()) {
                return at < 0 || at >= entries.size() ? List.of() : List.of(entries.get(at));
            }
            if (at < 0 || at >= groups.size()) {
                return List.of();
            }
            int from = 0;
            for (int i = 0; i < at; i++) {
                from += groups.get(i).shown();
            }
            int to = Math.min(entries.size(), from + groups.get(at).shown());
            return from >= to ? List.of() : entries.subList(from, to);
        }

        @Override
        public Type<Page> type() {
            return TYPE;
        }
    }

    /**
     * Client to server: switch the row {@code bookId} on ({@code enable}) or off; the answer is a {@link Toggled} and
     * then page {@code page} of {@code view} again.
     */
    public record Toggle(int containerId, UUID bookId, boolean enable, int page,
            BookList.View view) implements CustomPacketPayload {
        public static final Type<Toggle> TYPE = new Type<>(MaxtechStorage.id("detected_toggle"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Toggle> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Toggle::containerId, UUIDUtil.STREAM_CODEC, Toggle::bookId, ByteBufCodecs.BOOL,
                Toggle::enable, ByteBufCodecs.VAR_INT, Toggle::page, VIEW, Toggle::view, Toggle::new);

        @Override
        public Type<Toggle> type() {
            return TYPE;
        }
    }

    /** Server to client: what a toggle of {@code bookId} did. */
    public record Toggled(int containerId, UUID bookId, DetectedRecipes.Toggle result) implements CustomPacketPayload {
        public static final Type<Toggled> TYPE = new Type<>(MaxtechStorage.id("detected_toggled"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Toggled> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Toggled::containerId, UUIDUtil.STREAM_CODEC, Toggled::bookId,
                ByteBufCodecs.idMapper(DetectedRecipes.Toggle::byId, DetectedRecipes.Toggle::id), Toggled::result,
                Toggled::new);

        @Override
        public Type<Toggled> type() {
            return TYPE;
        }
    }

    /**
     * Client to server: set the priority of the book's recipe {@code bookId} (from {@link BookList#MIN_PRIORITY} to
     * {@link BookList#MAX_PRIORITY}); the answer is page {@code page} of {@code view} again.
     */
    public record Priority(int containerId, UUID bookId, int priority, int page,
            BookList.View view) implements CustomPacketPayload {
        public static final Type<Priority> TYPE = new Type<>(MaxtechStorage.id("book_priority"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Priority> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Priority::containerId, UUIDUtil.STREAM_CODEC, Priority::bookId,
                ByteBufCodecs.VAR_INT, Priority::priority, ByteBufCodecs.VAR_INT, Priority::page, VIEW, Priority::view,
                Priority::new);

        @Override
        public Type<Priority> type() {
            return TYPE;
        }
    }

    /**
     * Client to server: select ({@code select}) or unselect the book's manual or recorded recipe {@code bookId} to copy
     * onto recipe data, or with no {@code bookId} every such recipe {@code view} shows, on all its pages (batch D); the
     * answer is page {@code page} of {@code view} again.
     */
    public record Select(int containerId, Optional<UUID> bookId, boolean select, int page,
            BookList.View view) implements CustomPacketPayload {
        public static final Type<Select> TYPE = new Type<>(MaxtechStorage.id("book_select"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Select> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Select::containerId, ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC),
                Select::bookId, ByteBufCodecs.BOOL, Select::select, ByteBufCodecs.VAR_INT, Select::page, VIEW,
                Select::view, Select::new);

        @Override
        public Type<Select> type() {
            return TYPE;
        }
    }

    /** Registers the payloads; called once during mod construction. */
    static void init() {
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Ask.TYPE, Ask.CODEC, DetectPayloads::ask);
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Toggle.TYPE, Toggle.CODEC,
                DetectPayloads::toggle);
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Priority.TYPE, Priority.CODEC,
                DetectPayloads::priority);
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Select.TYPE, Select.CODEC,
                DetectPayloads::select);
        Platform.get().network().registerToClient(MaxtechStorage.MOD_ID, Page.TYPE, Page.CODEC, (payload, player) -> {
            if (open(player, payload.containerId())) {
                received = payload;
            }
        });
        Platform.get().network().registerToClient(MaxtechStorage.MOD_ID, Toggled.TYPE, Toggled.CODEC,
                (payload, player) -> {
                    if (open(player, payload.containerId())) {
                        toggled = payload;
                    }
                });
        Platform.get().lifecycle().onServerStopped(server -> {
            ASKS.clear();
            TOGGLES.clear();
            PRIORITIES.clear();
            SELECTS.clear();
            BookList.clear();
        });
    }

    /** Whether {@code containerId} is the player's open encoding terminal menu, the only one with a Recipe Book. */
    public static boolean open(Player player, int containerId) {
        return player.containerMenu instanceof TerminalMenu menu && menu.containerId == containerId
                && menu.encodingPanel() != null;
    }

    /** The last page the client received for menu {@code containerId}; null when none came for it. */
    public static @Nullable Page received(int containerId) {
        Page last = received;
        return last != null && last.containerId() == containerId ? last : null;
    }

    /** The last toggle answer the client received for menu {@code containerId}; null when none came for it. */
    public static @Nullable Toggled toggled(int containerId) {
        Toggled last = toggled;
        return last != null && last.containerId() == containerId ? last : null;
    }

    /**
     * Handles an {@link Ask} from {@code player}: the page sent, or null (nothing sent) for a menu that is not the
     * player's open terminal, a second ask in the same tick, no network or no view access.
     */
    public static @Nullable Page ask(Ask payload, Player player) {
        CraftingSession session = RequestContent.session(player, payload.containerId());
        return session != null && ASKS.allowed(player) ? answer(session, payload.page(), payload.view()) : null;
    }

    /**
     * Handles a {@link Toggle} from {@code player}: what it did, or null (nothing changed or sent) for a menu that is
     * not the player's open terminal, a second toggle in the same tick, no network or no craft access.
     */
    public static DetectedRecipes.@Nullable Toggle toggle(Toggle payload, Player player) {
        CraftingSession session = RequestContent.session(player, payload.containerId());
        return session != null && TOGGLES.allowed(player) ? toggle(session, payload) : null;
    }

    /**
     * Handles a {@link Priority} from {@code player}: whether the priority is set; false (nothing changed) for a menu
     * that is not the player's open terminal, a second edit in the same tick, no craft access, a recipe the book does
     * not hold or a priority out of range. The page goes out again whenever the player may change the book.
     */
    public static boolean priority(Priority payload, Player player) {
        CraftingSession session = RequestContent.session(player, payload.containerId());
        if (session == null || !PRIORITIES.allowed(player)) {
            return false;
        }
        NetworkState network = session.network();
        if (network == null || !network.accessLevel(session.player()).atLeast(AccessLevel.CRAFT)) {
            return false;
        }
        boolean set = BookList.setPriority(network, payload.bookId(), payload.priority());
        answer(session, payload.page(), payload.view());
        return set;
    }

    /** Sends page {@code page} of {@code view}; null (nothing sent) without a network or without view access. */
    public static @Nullable Page answer(CraftingSession session, int page, BookList.View view) {
        NetworkState network = session.network();
        if (network == null) {
            return null;
        }
        AccessLevel access = network.accessLevel(session.player());
        if (!access.atLeast(AccessLevel.VIEW)) {
            return null;
        }
        List<BookList.Row> shown = BookList.shown(network, view);
        BookPreferences preferences = BookList.preferences(network);
        UUID player = session.player().getUUID();
        LibraryCoreBlockEntity core = RecipeLibraries.inCharge(network);
        UUID library = core == null ? null : core.libraryId();
        List<Entry> entries = new ArrayList<>();
        List<GroupSize> sizes = new ArrayList<>();
        int shownPage;
        int pages;
        int total;
        BookList.GroupPage grouped = null;
        if (view.grouped()) {
            grouped = BookList.groupPage(BookList.grouped(network, view), page);
            groupEntries(grouped, MAX_GROUPED_ENTRIES, player, library, entries, sizes);
            shownPage = grouped.page();
            pages = grouped.pages();
            total = grouped.total();
        } else {
            BookList.Page found = BookList.page(shown, page);
            for (BookList.Row row : found.rows()) {
                entries.add(Entry.of(row, selected(player, library, row), preferences));
            }
            shownPage = found.page();
            pages = found.pages();
            total = found.total();
        }
        boolean any = false;
        boolean all = core != null;
        int selected = 0;
        if (core != null) {
            for (int i = 0; i < shown.size() && all; i++) {
                BookList.Row row = shown.get(i);
                if (BookList.selectable(row)) {
                    any = true;
                    all = RecipeSelection.selected(player, core.libraryId(), row.bookId());
                }
            }
            selected = RecipeSelection.recipes(player, core.libraryId(), RecipeLibraries.servedBook(network)).size();
        }
        Page answer = new Page(session.containerId(), shownPage, pages, total, view, entries,
                access.atLeast(AccessLevel.CRAFT), BookList.library(network), selected, any && all, sizes);
        RegistryFriendlyByteBuf scratch = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                session.player().registryAccess());
        if (grouped != null && bytes(answer, scratch) > MAX_PAGE_BYTES) {
            entries.clear();
            sizes.clear();
            groupEntries(grouped, grouped.groups().size(), player, library, entries, sizes);
            answer = new Page(answer.containerId(), shownPage, pages, total, view, entries, answer.canEdit(),
                    answer.library(), selected, answer.allSelected(), sizes);
        }
        if (bytes(answer, scratch) > MAX_PAGE_BYTES) {
            List<Entry> slim = new ArrayList<>(entries.size());
            for (Entry entry : entries) {
                slim.add(entry.withoutInputs());
            }
            answer = new Page(answer.containerId(), shownPage, pages, total, view, slim, answer.canEdit(),
                    answer.library(), selected, answer.allSelected(), sizes);
        }
        session.send(answer);
        return answer;
    }

    /**
     * Adds the entries of {@code page}'s groups: each group one, the first ones up to {@link BookList#MAX_VARIANTS},
     * {@code budget} in all; {@code sizes} says how they split.
     */
    private static void groupEntries(BookList.GroupPage page, int budget, UUID player, @Nullable UUID library,
            List<Entry> entries, List<GroupSize> sizes) {
        List<BookGroups.Group<BookList.Row>> groups = page.groups();
        int[] variants = new int[groups.size()];
        for (int g = 0; g < groups.size(); g++) {
            variants[g] = groups.get(g).variants().size();
        }
        int[] split = BookGroups.sent(variants, budget, BookList.MAX_VARIANTS);
        for (int g = 0; g < groups.size(); g++) {
            BookGroups.Group<BookList.Row> group = groups.get(g);
            int sent = split[g];
            sizes.add(new GroupSize(sent, group.variants().size()));
            for (int i = 0; i < sent; i++) {
                BookGroups.Variant<BookList.Row> variant = group.variants().get(i);
                entries.add(Entry.of(variant.row(), selected(player, library, variant.row()), variant.sources(),
                        variant.rank()));
            }
        }
    }

    /** {@code page}'s size as sent. */
    static int bytes(Page page, RegistryFriendlyByteBuf scratch) {
        scratch.clear();
        Page.CODEC.encode(scratch, page);
        return scratch.writerIndex();
    }

    private static boolean selected(UUID player, @Nullable UUID library, BookList.Row row) {
        return library != null && BookList.selectable(row) && RecipeSelection.selected(player, library, row.bookId());
    }

    /** Toggles as asked when the player has craft access, answers, and sends the page again. */
    public static DetectedRecipes.@Nullable Toggle toggle(CraftingSession session, Toggle payload) {
        NetworkState network = session.network();
        if (network == null || !network.accessLevel(session.player()).atLeast(AccessLevel.CRAFT)) {
            return null;
        }
        DetectedRecipes.Toggle result = BookList.toggle(network, payload.bookId(), payload.enable());
        session.send(new Toggled(session.containerId(), payload.bookId(), result));
        answer(session, payload.page(), payload.view());
        return result;
    }

    /**
     * Handles a {@link Select} from {@code player}: how many recipes changed, or -1 (nothing changed or sent) for a
     * menu that is not the player's open terminal, a second select in one tick, no network, no craft access or no book.
     * Ids that are no manual or recorded recipe of the network's book are left out. The page goes out again.
     */
    public static int select(Select payload, Player player) {
        CraftingSession session = RequestContent.session(player, payload.containerId());
        if (session == null || !SELECTS.allowed(player)) {
            return -1;
        }
        NetworkState network = session.network();
        if (network == null || !network.accessLevel(session.player()).atLeast(AccessLevel.CRAFT)) {
            return -1;
        }
        LibraryCoreBlockEntity core = RecipeLibraries.inCharge(network);
        RecipeBook book = RecipeLibraries.servedBook(network);
        if (core == null || book == null) {
            return -1;
        }
        UUID id = session.player().getUUID();
        int changed = 0;
        if (payload.bookId().isPresent()) {
            changed += RecipeSelection.set(id, core.libraryId(), book, payload.bookId().get(), payload.select())
                    ? 1
                    : 0;
        } else {
            for (BookList.Row row : BookList.shown(network, payload.view())) {
                if (BookList.selectable(row)
                        && RecipeSelection.set(id, core.libraryId(), book, row.bookId(), payload.select())) {
                    changed++;
                }
            }
        }
        answer(session, payload.page(), payload.view());
        return changed;
    }
}
