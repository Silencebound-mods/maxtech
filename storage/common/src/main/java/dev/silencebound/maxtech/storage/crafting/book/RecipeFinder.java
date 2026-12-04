package dev.silencebound.maxtech.storage.crafting.book;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.shim.misc.StreamCodecs;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.detect.DetectPayloads;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipes;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.request.CraftingSession;
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import dev.silencebound.maxtech.storage.crafting.request.RequestPayloads;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.registry.ModContent;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Adds a recipe when a craft is requested and the book has none (finding design, item 7). The request screen asks for
 * the recipes the network's own machines could run for the item ({@link Find}) and gets them best first
 * ({@link Found}): preferred machines first, then those whose inputs storage holds for one craft. When a preferred
 * machine's recipe is clearly the one (its inputs are in storage, or it is that machine's only recipe for the item) it
 * is marked to be picked without asking; otherwise the player picks one. Start sends the pick with the amount
 * ({@link Pick}): the server checks it is still one of the recipes it would offer, adds it to the book (switches it
 * on), plans the request and starts it when the plan is complete, and answers {@link Picked} once the plan is under
 * way; a plan that cannot be made now puts the book back and answers nothing. For {@link #UNDO_TICKS} the player may
 * take it back ({@link Undo}): a plan still running does not start, a started job is cancelled like a cancel from the
 * jobs screen, and the recipe goes back to how it was (out of the book, or switched off) unless someone changed it
 * since. Every payload names the terminal menu; changes need craft access and a library that takes new recipes; one
 * request of a kind per player per tick. Server thread for the handlers.
 */
public final class RecipeFinder {
    /** Most recipes offered for one item. */
    public static final int MAX_CANDIDATES = 16;
    /** Ticks after a pick in which it can be taken back. */
    public static final int UNDO_TICKS = 300;
    public static final String NO_CHOICE_KEY = "message." + MaxtechStorage.MOD_ID + ".craft.pick_gone";
    public static final String UNDONE_KEY = "message." + MaxtechStorage.MOD_ID + ".craft.pick_undone";
    public static final String UNDO_LATE_KEY = "message." + MaxtechStorage.MOD_ID + ".craft.undo_late";
    public static final String UNDONE_KEPT_KEY = "message." + MaxtechStorage.MOD_ID + ".craft.pick_undone_kept";
    private static final TickLimit FINDS = new TickLimit();
    private static final TickLimit PICKS = new TickLimit();
    private static final TickLimit UNDOS = new TickLimit();
    /** Per player, the last pick, to take back; picks past {@link #UNDO_TICKS} are dropped on the next pick. */
    private static final Map<UUID, Picking> LAST = new HashMap<>();

    private static volatile @Nullable Found found;
    private static volatile @Nullable Picked picked;

    private RecipeFinder() {
    }

    /**
     * One pick, for its undo.
     *
     * @param containerId
     *            the terminal menu it came from
     * @param bookId
     *            the recipe it switched on
     * @param at
     *            the game time of the pick
     * @param job
     *            the job it started, once the plan came back complete
     * @param added
     *            whether the pick put the recipe into the book; false when the book held it switched off
     * @param after
     *            the book's recipe right after the pick; an undo puts it back only while it is still this
     */
    public record Picking(int containerId, UUID bookId, long at, Optional<UUID> job, boolean added, Recipe after) {
    }

    /**
     * A recipe on offer as the ordering sees it.
     *
     * @param rank
     *            its machine's place in the preferred machines
     * @param worker
     *            the machine
     * @param stocked
     *            whether storage holds its inputs for one craft
     */
    public record Candidate<T>(T row, int rank, Object worker, boolean stocked) {
    }

    /** {@code candidates} best first: preferred machines by rank, then stocked ones, then as they came. Pure. */
    public static <T> List<Candidate<T>> order(List<Candidate<T>> candidates) {
        List<Candidate<T>> sorted = new ArrayList<>(candidates);
        sorted.sort(Comparator.comparingInt((Candidate<T> candidate) -> candidate.rank())
                .thenComparing(candidate -> !candidate.stocked()));
        return sorted;
    }

    /**
     * The index of the recipe to pick without asking in {@code ordered} ({@link #order}), or -1: the first one when a
     * preference names its machine and either storage holds its inputs or its machine has no other recipe on offer.
     * Pure.
     */
    public static <T> int auto(List<Candidate<T>> ordered) {
        if (ordered.isEmpty() || ordered.getFirst().rank() == BookPreferences.UNRANKED) {
            return -1;
        }
        Candidate<T> best = ordered.getFirst();
        if (best.stocked()) {
            return 0;
        }
        for (int i = 1; i < ordered.size(); i++) {
            if (ordered.get(i).worker().equals(best.worker())) {
                return -1;
            }
        }
        return 0;
    }

    /**
     * What the network's own machines could make {@code key} with: recipes it lists whose main output is {@code key},
     * that are not switched on and can run (a worker of the network runs them, nothing blocks them), best first, at
     * most {@link #MAX_CANDIDATES}. Built per request, never ticked.
     */
    public static List<Candidate<BookList.Row>> candidates(NetworkState network, StoredKey<?> key) {
        BookPreferences preferences = BookList.preferences(network);
        List<Candidate<BookList.Row>> found = new ArrayList<>();
        for (BookList.Row row : BookList.rows(network)) {
            if (row.enabled() || row.reason() != null || !row.mainOutput().key().equals(key)
                    || !(row.inBook() || row.canEnable())) {
                continue;
            }
            found.add(new Candidate<>(row, preferences.rank(row.recipeType(), row.worker()), row.worker(),
                    stocked(network, row)));
        }
        List<Candidate<BookList.Row>> ordered = order(found);
        return ordered.size() > MAX_CANDIDATES ? List.copyOf(ordered.subList(0, MAX_CANDIDATES)) : ordered;
    }

    private static boolean stocked(NetworkState network, BookList.Row row) {
        for (int i = 0; i < row.picked().size() && i < row.inputs().size(); i++) {
            if (network.amount(row.picked().get(i)) < row.inputs().get(i).amount()) {
                return false;
            }
        }
        return true;
    }

    /** Client to server: the recipes on offer for {@code key}. */
    public record Find(int containerId, StoredKey<?> key) implements CustomPacketPayload {
        public static final Type<Find> TYPE = new Type<>(MaxtechStorage.id("book_find"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Find> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Find::containerId, StoredKey.SERVERBOUND_STREAM_CODEC, Find::key, Find::new);

        @Override
        public Type<Find> type() {
            return TYPE;
        }
    }

    /**
     * Server to client: the recipes on offer for {@code key}, best first; {@code auto} the one picked without asking,
     * or -1; {@code canPick} whether the player may add one now (craft access, a library that takes new recipes).
     */
    public record Found(int containerId, StoredKey<?> key, List<DetectPayloads.Entry> candidates, int auto,
            boolean canPick) implements CustomPacketPayload {
        public static final Type<Found> TYPE = new Type<>(MaxtechStorage.id("book_found"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Found> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Found::containerId, StoredKey.CLIENTBOUND_STREAM_CODEC, Found::key,
                DetectPayloads.Entry.CODEC.apply(ByteBufCodecs.list(MAX_CANDIDATES)), Found::candidates,
                ByteBufCodecs.VAR_INT, Found::auto, ByteBufCodecs.BOOL, Found::canPick, Found::new);

        public Found {
            candidates = List.copyOf(candidates);
        }

        @Override
        public Type<Found> type() {
            return TYPE;
        }
    }

    /**
     * Client to server: add recipe {@code bookId} for {@code key} and craft {@code amount}, plan request number
     * {@code request}, on CPU tier {@code cpuTier} (0 any), delivered as {@code deliverTo} says (as a START).
     */
    public record Pick(int containerId, StoredKey<?> key, UUID bookId, long amount, int request, int cpuTier,
            int deliverTo) implements CustomPacketPayload {
        public static final Type<Pick> TYPE = new Type<>(MaxtechStorage.id("book_pick"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Pick> CODEC = StreamCodecs.composite(
                ByteBufCodecs.VAR_INT, Pick::containerId, StoredKey.SERVERBOUND_STREAM_CODEC, Pick::key,
                UUIDUtil.STREAM_CODEC, Pick::bookId, ByteBufCodecs.VAR_LONG, Pick::amount, ByteBufCodecs.VAR_INT,
                Pick::request, ByteBufCodecs.VAR_INT, Pick::cpuTier, ByteBufCodecs.VAR_INT, Pick::deliverTo, Pick::new);

        @Override
        public Type<Pick> type() {
            return TYPE;
        }
    }

    /** Server to client: recipe {@code bookId} was added for a request; the craft starts once its plan is complete. */
    public record Picked(int containerId, UUID bookId) implements CustomPacketPayload {
        public static final Type<Picked> TYPE = new Type<>(MaxtechStorage.id("book_picked"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Picked> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Picked::containerId, UUIDUtil.STREAM_CODEC, Picked::bookId, Picked::new);

        @Override
        public Type<Picked> type() {
            return TYPE;
        }
    }

    /** Client to server: take back the player's last pick. */
    public record Undo(int containerId) implements CustomPacketPayload {
        public static final Type<Undo> TYPE = new Type<>(MaxtechStorage.id("book_pick_undo"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Undo> CODEC = StreamCodec
                .composite(ByteBufCodecs.VAR_INT, Undo::containerId, Undo::new);

        @Override
        public Type<Undo> type() {
            return TYPE;
        }
    }

    /** Registers the payloads and texts; called once during mod construction. */
    static void init() {
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Find.TYPE, Find.CODEC, RecipeFinder::find);
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Pick.TYPE, Pick.CODEC, RecipeFinder::pick);
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Undo.TYPE, Undo.CODEC, RecipeFinder::undo);
        Platform.get().network().registerToClient(MaxtechStorage.MOD_ID, Found.TYPE, Found.CODEC, (payload, player) -> {
            if (open(player, payload.containerId())) {
                found = payload;
            }
        });
        Platform.get().network().registerToClient(MaxtechStorage.MOD_ID, Picked.TYPE, Picked.CODEC,
                (payload, player) -> {
                    if (open(player, payload.containerId())) {
                        picked = payload;
                    }
                });
        Platform.get().lifecycle().onServerStopped(server -> {
            FINDS.clear();
            PICKS.clear();
            UNDOS.clear();
            LAST.clear();
        });
        ModContent.CONTENT.translation(NO_CHOICE_KEY, "That recipe is no longer on offer; pick again");
        ModContent.CONTENT.translation(UNDONE_KEY, "Taken back: the job is cancelled and the recipe removed");
        ModContent.CONTENT.translation(UNDO_LATE_KEY, "Too late to take it back");
        ModContent.CONTENT.translation(UNDONE_KEPT_KEY,
                "Taken back: the job is cancelled; the recipe was changed since, so it stays");
    }

    private static boolean open(Player player, int containerId) {
        return player.containerMenu instanceof TerminalMenu menu && menu.containerId == containerId;
    }

    /** The last offer the client received for menu {@code containerId}; null when none came for it. */
    public static @Nullable Found found(int containerId) {
        Found last = found;
        return last != null && last.containerId() == containerId ? last : null;
    }

    /** The last pick answer the client received for menu {@code containerId}; null when none came for it. */
    public static @Nullable Picked picked(int containerId) {
        Picked last = picked;
        return last != null && last.containerId() == containerId ? last : null;
    }

    /** The last pick of {@code player} on the server; for tests. */
    public static Optional<Picking> last(UUID player) {
        return Optional.ofNullable(LAST.get(player));
    }

    /**
     * Handles a {@link Find}: the offer sent, or null (nothing sent) for a menu that is not open, a second find in a
     * tick, a key that cannot be crafted, no network or no view access.
     */
    public static @Nullable Found find(Find payload, Player player) {
        CraftingSession session = RequestContent.session(player, payload.containerId());
        if (session == null || !FINDS.allowed(player) || !StorageKeys.storable(payload.key())) {
            return null;
        }
        NetworkState network = session.network();
        if (network == null) {
            return null;
        }
        AccessLevel access = network.accessLevel(session.player());
        if (!access.atLeast(AccessLevel.VIEW)) {
            return null;
        }
        List<Candidate<BookList.Row>> candidates = candidates(network, payload.key());
        BookPreferences preferences = BookList.preferences(network);
        List<DetectPayloads.Entry> entries = new ArrayList<>(candidates.size());
        for (Candidate<BookList.Row> candidate : candidates) {
            entries.add(DetectPayloads.Entry.of(candidate.row(), false, preferences));
        }
        Found answer = new Found(session.containerId(), payload.key(), entries, auto(candidates),
                access.atLeast(AccessLevel.CRAFT) && BookList.library(network).state().takesNew());
        session.send(answer);
        return answer;
    }

    /**
     * Handles a {@link Pick}: whether the recipe was switched on and the request planned. Refused (false, nothing
     * changed) for a menu that is not open, a second pick in a tick, no craft access, an amount out of range, a key
     * that cannot be crafted, or a recipe that is not on offer for the key now (a notice says so). A recipe the book
     * cannot take tells why in the usual notice.
     */
    public static boolean pick(Pick payload, Player player) {
        CraftingSession session = RequestContent.session(player, payload.containerId());
        if (session == null || !PICKS.allowed(player) || payload.amount() < 1
                || payload.amount() > CraftingSession.MAX_AMOUNT || !StorageKeys.storable(payload.key())) {
            return false;
        }
        NetworkState network = session.network();
        if (network == null) {
            return false;
        }
        if (!network.accessLevel(session.player()).atLeast(AccessLevel.CRAFT)) {
            session.send(new RequestPayloads.Notice(session.containerId(), RequestContent.NO_ACCESS_KEY));
            return false;
        }
        BookList.Row chosen = null;
        for (Candidate<BookList.Row> candidate : candidates(network, payload.key())) {
            if (candidate.row().bookId().equals(payload.bookId())) {
                chosen = candidate.row();
            }
        }
        if (chosen == null) {
            session.send(new RequestPayloads.Notice(session.containerId(), NO_CHOICE_KEY));
            return false;
        }
        boolean added = !chosen.inBook();
        DetectedRecipes.Toggle result = BookList.toggle(network, chosen.bookId(), true);
        if (result != DetectedRecipes.Toggle.ENABLED) {
            session.send(new RequestPayloads.Notice(session.containerId(),
                    result == DetectedRecipes.Toggle.FULL ? BookContent.BANNER_FULL : RequestContent.REFUSED_KEY));
            return false;
        }
        LibraryCoreBlockEntity core = BookList.editable(network);
        Recipe after = core == null ? null : core.book().get(chosen.bookId()).orElse(null);
        if (after == null) {
            session.send(new RequestPayloads.Notice(session.containerId(), RequestContent.REFUSED_KEY));
            return false;
        }
        UUID playerId = session.player().getUUID();
        UUID bookId = chosen.bookId();
        long now = network.level().getGameTime();
        prune(now);
        Picking previous = LAST.get(playerId);
        Picking picking = new Picking(session.containerId(), bookId, now, Optional.empty(), added, after);
        LAST.put(playerId, picking);
        // An undo takes the pick out of LAST: a plan that comes back after it starts nothing.
        boolean planned = session.planAndStart(payload.key(), payload.amount(), payload.request(), payload.cpuTier(),
                payload.deliverTo(), () -> current(playerId, picking), job -> {
                    if (job != null && current(playerId, picking)) {
                        LAST.put(playerId,
                                new Picking(picking.containerId(), bookId, now, Optional.of(job), added, after));
                    }
                });
        if (!planned) {
            // Busy or a full planner pool (the session said so): the book goes back as it was, no Picked.
            restore(network, picking);
            if (previous != null) {
                LAST.put(playerId, previous);
            } else {
                LAST.remove(playerId);
            }
            return false;
        }
        session.send(new Picked(session.containerId(), bookId));
        return true;
    }

    /**
     * Whether {@code picking} is still {@code player}'s last pick, not taken back or replaced; the copy with its job
     * filled in counts as the same pick (one pick per player and tick).
     */
    private static boolean current(UUID player, Picking picking) {
        Picking last = LAST.get(player);
        return last != null && last.bookId().equals(picking.bookId()) && last.at() == picking.at()
                && last.containerId() == picking.containerId();
    }

    /** Drops the picks whose undo window has passed. */
    private static void prune(long now) {
        LAST.values().removeIf(picking -> now - picking.at() > UNDO_TICKS || now < picking.at());
    }

    /**
     * Puts the book back as it was before {@code picking} when its recipe is still as the pick left it: out of the book
     * when the pick added it, else switched off. False when someone changed it since or the book cannot be changed.
     */
    private static boolean restore(NetworkState network, Picking picking) {
        LibraryCoreBlockEntity core = BookList.editable(network);
        Recipe now = core == null ? null : core.book().get(picking.bookId()).orElse(null);
        if (core == null || now == null || !now.equals(picking.after())) {
            return false;
        }
        if (picking.added()) {
            return BookList.toggle(network, picking.bookId(), false) == DetectedRecipes.Toggle.DISABLED
                    && core.book().get(picking.bookId()).isEmpty();
        }
        return core.update(BookEdits.withEnabled(now, false));
    }

    /**
     * Handles an {@link Undo}: whether the last pick was taken back. Refused for a menu that is not open, a second undo
     * in a tick, no pick of this player from this menu, one older than {@link #UNDO_TICKS} (a notice says so) or no
     * craft access. Its job, if one started and has not ended, is cancelled as the jobs screen cancels; the recipe
     * leaves the book (or is switched off) if the pick put it there.
     */
    public static boolean undo(Undo payload, Player player) {
        CraftingSession session = RequestContent.session(player, payload.containerId());
        if (session == null || !UNDOS.allowed(player)) {
            return false;
        }
        NetworkState network = session.network();
        UUID playerId = session.player().getUUID();
        Picking last = LAST.get(playerId);
        if (network == null || last == null || last.containerId() != payload.containerId()) {
            return false;
        }
        if (!network.accessLevel(session.player()).atLeast(AccessLevel.CRAFT)) {
            session.send(new RequestPayloads.Notice(session.containerId(), RequestContent.NO_ACCESS_KEY));
            return false;
        }
        if (network.level().getGameTime() - last.at() > UNDO_TICKS) {
            LAST.remove(playerId);
            session.send(new RequestPayloads.Notice(session.containerId(), UNDO_LATE_KEY));
            return false;
        }
        // Out of LAST first: a plan still running for this pick then starts nothing.
        LAST.remove(playerId);
        if (last.job().isPresent()) {
            session.cancelJob(network, last.job().get());
        }
        session.send(new RequestPayloads.Notice(session.containerId(),
                restore(network, last) ? UNDONE_KEY : UNDONE_KEPT_KEY));
        return true;
    }
}
