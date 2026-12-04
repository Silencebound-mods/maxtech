package dev.silencebound.maxtech.storage.crafting.book;

import dev.silencebound.maxtech.lib.platform.Platform;
import io.netty.buffer.ByteBuf;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.Worker;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.detect.DetectPayloads;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipes;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.library.RecipeLibraries;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipeCodecs;
import dev.silencebound.maxtech.storage.crafting.record.Recordings;
import dev.silencebound.maxtech.storage.crafting.request.CraftingSession;
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import dev.silencebound.maxtech.storage.crafting.worker.WorkerPlace;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The recipe editor over the network (batch C, commit 2). The client keeps the draft; the server is asked only for what
 * it alone knows and changes the book only on Save or Delete: {@link AskInfo} gets whether the player may edit, the
 * library's state and the worker types the network's workers offer ({@link Info}); {@link Open} gets a book or detected
 * recipe to edit or view ({@link Opened}); {@link Save} adds or replaces a recipe and {@link Delete} removes one, both
 * answered by {@link Saved}. Every payload names the terminal menu's container id; the server answers only for the
 * sender's open, valid terminal menu, shows with view access, and changes the book only with craft access, a working
 * library, room for a new recipe and a recipe {@link RecipeChecks} lets through. One request of each kind per player
 * per tick.
 */
public final class EditorPayloads {
    /** Most worker types one {@link Info} lists. */
    public static final int MAX_WORKERS = 64;
    private static final StreamCodec<RegistryFriendlyByteBuf, WorkerType> WORKER = ByteBufCodecs
            .fromCodecWithRegistries(RecipeCodecs.WORKER_TYPE);

    private static final TickLimit INFOS = new TickLimit();
    private static final TickLimit OPENS = new TickLimit();
    private static final TickLimit SAVES = new TickLimit();
    private static final TickLimit DELETES = new TickLimit();
    private static final TickLimit STOPS = new TickLimit();

    /** The last answers the client got; client side only, null before the first. */
    private static volatile @Nullable Info info;
    private static volatile @Nullable Opened opened;
    private static volatile @Nullable Saved saved;

    private EditorPayloads() {
    }

    /** What a save or delete did. */
    public enum Result {
        SAVED, DELETED,
        /** The player has less than craft access. */
        VIEW_ONLY,
        /** No working library serves the network. */
        NO_LIBRARY,
        /** The book has no room for a new recipe. */
        FULL,
        /** The book does not hold the recipe (any more). */
        MISSING,
        /** A detected recipe: not edited here (batch C decision 5). */
        NOT_EDITABLE,
        /** A new recipe with the id of one in the book. */
        DUPLICATE,
        /** The recipe does not pass {@link RecipeChecks}. */
        INVALID;

        /** By name, so the wire format does not hang on declaration order; an unknown name reads as INVALID. */
        static final StreamCodec<ByteBuf, Result> CODEC = ByteBufCodecs.stringUtf8(32).map(Result::byName,
                Result::name);

        static Result byName(String name) {
            for (Result result : values()) {
                if (result.name().equals(name)) {
                    return result;
                }
            }
            return INVALID;
        }
    }

    /** Client to server: what may this player do, and which worker types are there. */
    public record AskInfo(int containerId) implements CustomPacketPayload {
        public static final Type<AskInfo> TYPE = new Type<>(MaxtechStorage.id("editor_ask"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AskInfo> CODEC = StreamCodec
                .composite(ByteBufCodecs.VAR_INT, AskInfo::containerId, AskInfo::new);

        @Override
        public Type<AskInfo> type() {
            return TYPE;
        }
    }

    /**
     * Server to client: whether the player has craft access, the library's state, the worker types the network's
     * workers (and those of linked networks) offer, the Crafter first, and the player's recording (batch D): the draft
     * kept from their last one, and whether one runs now.
     */
    public record Info(int containerId, boolean canEdit, BookList.Library library, List<WorkerType> workers,
            Optional<Recipe> recorded, boolean recording) implements CustomPacketPayload {
        public static final Type<Info> TYPE = new Type<>(MaxtechStorage.id("editor_info"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Info> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Info::containerId, ByteBufCodecs.BOOL, Info::canEdit, DetectPayloads.LIBRARY,
                Info::library, WORKER.apply(ByteBufCodecs.list(MAX_WORKERS)), Info::workers,
                ByteBufCodecs.optional(RecipeCodecs.STREAM_CODEC), Info::recorded, ByteBufCodecs.BOOL, Info::recording,
                Info::new);

        public Info {
            workers = List.copyOf(workers);
        }

        /** An answer without a recording. */
        public Info(int containerId, boolean canEdit, BookList.Library library, List<WorkerType> workers) {
            this(containerId, canEdit, library, workers, Optional.empty(), false);
        }

        @Override
        public Type<Info> type() {
            return TYPE;
        }
    }

    /** Client to server: send the recipe {@code bookId} of the list (a book or a detected one). */
    public record Open(int containerId, UUID bookId) implements CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(MaxtechStorage.id("editor_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = StreamCodec
                .composite(ByteBufCodecs.VAR_INT, Open::containerId, UUIDUtil.STREAM_CODEC, Open::bookId, Open::new);

        @Override
        public Type<Open> type() {
            return TYPE;
        }
    }

    /**
     * Server to client: the recipe {@code bookId}, empty when there is none; {@code detected} for a detected recipe,
     * which the editor shows read only.
     */
    public record Opened(int containerId, UUID bookId, Optional<Recipe> recipe,
            boolean detected) implements CustomPacketPayload {
        public static final Type<Opened> TYPE = new Type<>(MaxtechStorage.id("editor_opened"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Opened> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Opened::containerId, UUIDUtil.STREAM_CODEC, Opened::bookId,
                ByteBufCodecs.optional(RecipeCodecs.STREAM_CODEC), Opened::recipe, ByteBufCodecs.BOOL, Opened::detected,
                Opened::new);

        @Override
        public Type<Opened> type() {
            return TYPE;
        }
    }

    /** Client to server: put {@code recipe} into the book, as a new one ({@code added}) or over the one it edits. */
    public record Save(int containerId, Recipe recipe, boolean added) implements CustomPacketPayload {
        public static final Type<Save> TYPE = new Type<>(MaxtechStorage.id("editor_save"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Save> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Save::containerId, RecipeCodecs.STREAM_CODEC, Save::recipe, ByteBufCodecs.BOOL,
                Save::added, Save::new);

        @Override
        public Type<Save> type() {
            return TYPE;
        }
    }

    /** Client to server: take the recipe {@code bookId} out of the book. */
    public record Delete(int containerId, UUID bookId) implements CustomPacketPayload {
        public static final Type<Delete> TYPE = new Type<>(MaxtechStorage.id("editor_delete"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Delete> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Delete::containerId, UUIDUtil.STREAM_CODEC, Delete::bookId, Delete::new);

        @Override
        public Type<Delete> type() {
            return TYPE;
        }
    }

    /**
     * Client to server: stop the player's running recording, keeping what it saw (batch D); answered by {@link Info}.
     */
    public record StopRecording(int containerId) implements CustomPacketPayload {
        public static final Type<StopRecording> TYPE = new Type<>(MaxtechStorage.id("editor_stop_recording"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StopRecording> CODEC = StreamCodec
                .composite(ByteBufCodecs.VAR_INT, StopRecording::containerId, StopRecording::new);

        @Override
        public Type<StopRecording> type() {
            return TYPE;
        }
    }

    /** Server to client: what a {@link Save} or {@link Delete} of recipe {@code bookId} did. */
    public record Saved(int containerId, UUID bookId, Result result) implements CustomPacketPayload {
        public static final Type<Saved> TYPE = new Type<>(MaxtechStorage.id("editor_saved"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Saved> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Saved::containerId, UUIDUtil.STREAM_CODEC, Saved::bookId, Result.CODEC,
                Saved::result, Saved::new);

        @Override
        public Type<Saved> type() {
            return TYPE;
        }
    }

    /** Registers the payloads; called once during mod construction. */
    static void init() {
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, AskInfo.TYPE, AskInfo.CODEC,
                EditorPayloads::info);
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Open.TYPE, Open.CODEC, EditorPayloads::open);
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Save.TYPE, Save.CODEC, EditorPayloads::save);
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Delete.TYPE, Delete.CODEC,
                EditorPayloads::delete);
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, StopRecording.TYPE, StopRecording.CODEC,
                EditorPayloads::stopRecording);
        Platform.get().network().registerToClient(MaxtechStorage.MOD_ID, Info.TYPE, Info.CODEC, (payload, player) -> {
            if (open(player, payload.containerId())) {
                info = payload;
            }
        });
        Platform.get().network().registerToClient(MaxtechStorage.MOD_ID, Opened.TYPE, Opened.CODEC,
                (payload, player) -> {
                    if (open(player, payload.containerId())) {
                        opened = payload;
                    }
                });
        Platform.get().network().registerToClient(MaxtechStorage.MOD_ID, Saved.TYPE, Saved.CODEC, (payload, player) -> {
            if (open(player, payload.containerId())) {
                saved = payload;
            }
        });
        Platform.get().lifecycle().onServerStopped(server -> {
            INFOS.clear();
            OPENS.clear();
            SAVES.clear();
            DELETES.clear();
            STOPS.clear();
        });
    }

    /**
     * Handles a {@link StopRecording}: stops the player's recording and sends a new {@link Info}; false (nothing done)
     * for a menu that is not the player's open terminal, a second stop in one tick or no recording.
     */
    public static boolean stopRecording(StopRecording payload, Player player) {
        CraftingSession session = RequestContent.session(player, payload.containerId());
        if (session == null || !STOPS.allowed(player) || !(player instanceof ServerPlayer serverPlayer)
                || !Recordings.stop(serverPlayer)) {
            return false;
        }
        sendInfo(session);
        return true;
    }

    private static boolean open(Player player, int containerId) {
        return player.containerMenu instanceof TerminalMenu menu && menu.containerId == containerId;
    }

    /** The last {@link Info} the client got for menu {@code containerId}; null when none came for it. */
    public static @Nullable Info info(int containerId) {
        Info last = info;
        return last != null && last.containerId() == containerId ? last : null;
    }

    /** The last {@link Opened} the client got for menu {@code containerId}; null when none came for it. */
    public static @Nullable Opened opened(int containerId) {
        Opened last = opened;
        return last != null && last.containerId() == containerId ? last : null;
    }

    /** The last {@link Saved} the client got for menu {@code containerId}; null when none came for it. */
    public static @Nullable Saved saved(int containerId) {
        Saved last = saved;
        return last != null && last.containerId() == containerId ? last : null;
    }

    /**
     * Handles an {@link AskInfo}: the answer sent, or null (nothing sent) for a menu that is not the player's open
     * terminal, a second ask in one tick, no network or no view access.
     */
    public static @Nullable Info info(AskInfo payload, Player player) {
        CraftingSession session = RequestContent.session(player, payload.containerId());
        return session != null && INFOS.allowed(player) ? sendInfo(session) : null;
    }

    private static @Nullable Info sendInfo(CraftingSession session) {
        NetworkState network = session.network();
        if (network == null) {
            return null;
        }
        AccessLevel access = network.accessLevel(session.player());
        if (!access.atLeast(AccessLevel.VIEW)) {
            return null;
        }
        UUID player = session.player().getUUID();
        Info answer = new Info(session.containerId(), access.atLeast(AccessLevel.CRAFT), BookList.library(network),
                workers(network), Recordings.kept(player), Recordings.recording(player));
        session.send(answer);
        return answer;
    }

    /** The worker types {@code network}'s workers and its linked networks' offer, the Crafter first, at most 64. */
    public static List<WorkerType> workers(NetworkState network) {
        Set<WorkerType> found = new LinkedHashSet<>();
        add(network.recipes().workers(), found);
        for (NetworkState linked : network.linkedNetworks()) {
            add(linked.recipes().workers(), found);
        }
        List<WorkerType> sorted = new ArrayList<>(found);
        sorted.sort((a, b) -> {
            boolean crafterA = a instanceof WorkerType.Crafter;
            boolean crafterB = b instanceof WorkerType.Crafter;
            if (crafterA != crafterB) {
                return crafterA ? -1 : 1;
            }
            return BookList.workerName(a).compareTo(BookList.workerName(b));
        });
        return sorted.size() > MAX_WORKERS ? List.copyOf(sorted.subList(0, MAX_WORKERS)) : sorted;
    }

    private static void add(List<Worker> workers, Set<WorkerType> into) {
        for (Worker worker : workers) {
            if (worker instanceof WorkerPlace place) {
                into.addAll(place.offers());
            }
        }
    }

    /**
     * Handles an {@link Open}: the answer sent, or null (nothing sent) for a menu that is not the player's open
     * terminal, a second open in one tick, no network or no view access. A recipe neither the book nor detection knows
     * is sent as empty.
     */
    public static @Nullable Opened open(Open payload, Player player) {
        CraftingSession session = RequestContent.session(player, payload.containerId());
        if (session == null || !OPENS.allowed(player)) {
            return null;
        }
        NetworkState network = session.network();
        if (network == null || !network.accessLevel(session.player()).atLeast(AccessLevel.VIEW)) {
            return null;
        }
        Opened answer = new Opened(session.containerId(), payload.bookId(), Optional.empty(), false);
        RecipeBook book = RecipeLibraries.servedBook(network);
        Recipe held = book == null ? null : book.get(payload.bookId()).orElse(null);
        if (held != null) {
            answer = new Opened(session.containerId(), payload.bookId(), Optional.of(held),
                    held.source() == Recipe.Source.DETECTED);
        } else {
            for (DetectedRecipes.Row row : DetectedRecipes.rows(network)) {
                if (row.bookId().equals(payload.bookId()) && row.detected() != null) {
                    answer = new Opened(session.containerId(), payload.bookId(), row.detected().toRecipe(row.worker()),
                            true);
                    break;
                }
            }
        }
        session.send(answer);
        return answer;
    }

    /**
     * Handles a {@link Save}: what it did, or null (nothing changed or sent) for a menu that is not the player's open
     * terminal, a second save in one tick or no network. A new recipe must be manual and fit the book, or recorded
     * while the player has a kept recording: it stays recorded only when it is that recording with amounts, priority,
     * worker and such edited ({@link #sameRecording}), else it is saved as manual. An edit must keep the source of the
     * book's manual or recorded recipe it replaces. The answer goes out with a new {@link Info}.
     */
    public static @Nullable Result save(Save payload, Player player) {
        CraftingSession session = RequestContent.session(player, payload.containerId());
        if (session == null || !SAVES.allowed(player)) {
            return null;
        }
        NetworkState network = session.network();
        if (network == null) {
            return null;
        }
        Recipe recipe = payload.recipe();
        Result result = saved(network, session, recipe, payload.added());
        session.send(new Saved(session.containerId(), recipe.id(), result));
        sendInfo(session);
        return result;
    }

    private static Result saved(NetworkState network, CraftingSession session, Recipe recipe, boolean added) {
        if (!network.accessLevel(session.player()).atLeast(AccessLevel.CRAFT)) {
            return Result.VIEW_ONLY;
        }
        LibraryCoreBlockEntity core = BookList.editable(network);
        if (core == null) {
            return Result.NO_LIBRARY;
        }
        if (recipe.source() == Recipe.Source.DETECTED) {
            return Result.NOT_EDITABLE;
        }
        if (RecipeChecks.problem(network.level(), recipe) != null) {
            return Result.INVALID;
        }
        if (added) {
            // A recorded recipe comes only from the player's kept recording, which goes once it is saved (batch D).
            UUID player = session.player().getUUID();
            Optional<Recipe> kept = Recordings.kept(player);
            boolean recorded = recipe.source() == Recipe.Source.RECORDED && kept.isPresent();
            if (recipe.source() != Recipe.Source.MANUAL && !recorded) {
                return Result.INVALID;
            }
            Recipe adding = recorded && !sameRecording(kept.get(), recipe) ? asManual(recipe) : recipe;
            return switch (core.add(adding)) {
                case ADDED -> {
                    if (recorded) {
                        Recordings.dropKept(player);
                    }
                    yield Result.SAVED;
                }
                case DUPLICATE -> Result.DUPLICATE;
                case FULL -> Result.FULL;
                case TOO_LARGE, REFUSED -> Result.INVALID;
            };
        }
        Recipe held = core.book().get(recipe.id()).orElse(null);
        if (held == null) {
            return Result.MISSING;
        }
        if (held.source() == Recipe.Source.DETECTED) {
            return Result.NOT_EDITABLE;
        }
        if (held.source() != recipe.source()) {
            return Result.INVALID;
        }
        // Held and checked above, so a false update means the book or a script refused it.
        return held.equals(recipe) || core.update(recipe) ? Result.SAVED : Result.INVALID;
    }

    /**
     * Whether {@code saved} is the kept recording {@code kept} with only the edits that keep it a recording: amounts,
     * chances, faces, returned flags, priority, worker and switch. Anything else (another ingredient or output, one
     * more or fewer, another mode or substitutes) makes it the player's own recipe, saved as manual.
     */
    public static boolean sameRecording(Recipe kept, Recipe saved) {
        if (kept.mode() != saved.mode() || !kept.picked().equals(saved.picked())
                || !kept.recipeType().equals(saved.recipeType()) || !kept.recipe().equals(saved.recipe())
                || !kept.substitutes().equals(saved.substitutes()) || !kept.overrides().equals(saved.overrides())
                || kept.inputs().size() != saved.inputs().size() || kept.outputs().size() != saved.outputs().size()) {
            return false;
        }
        for (int i = 0; i < kept.inputs().size(); i++) {
            if (!kept.inputs().get(i).ingredient().equals(saved.inputs().get(i).ingredient())) {
                return false;
            }
        }
        for (int i = 0; i < kept.outputs().size(); i++) {
            if (!kept.outputs().get(i).key().equals(saved.outputs().get(i).key())) {
                return false;
            }
        }
        return true;
    }

    private static Recipe asManual(Recipe recipe) {
        return new Recipe(recipe.id(), recipe.mode(), recipe.inputs(), recipe.picked(), recipe.outputs(),
                recipe.recipeType(), recipe.recipe(), recipe.worker(), recipe.priority(), recipe.enabled(),
                Recipe.Source.MANUAL, recipe.substitutes(), recipe.overrides());
    }

    /**
     * Handles a {@link Delete}: what it did, or null (nothing changed or sent) for a menu that is not the player's open
     * terminal, a second delete in one tick or no network. Detected recipes leave the book by their switch instead.
     */
    public static @Nullable Result delete(Delete payload, Player player) {
        CraftingSession session = RequestContent.session(player, payload.containerId());
        if (session == null || !DELETES.allowed(player)) {
            return null;
        }
        NetworkState network = session.network();
        if (network == null) {
            return null;
        }
        Result result;
        LibraryCoreBlockEntity core = BookList.editable(network);
        if (!network.accessLevel(session.player()).atLeast(AccessLevel.CRAFT)) {
            result = Result.VIEW_ONLY;
        } else if (core == null) {
            result = Result.NO_LIBRARY;
        } else {
            Recipe held = core.book().get(payload.bookId()).orElse(null);
            if (held == null) {
                result = Result.MISSING;
            } else if (held.source() == Recipe.Source.DETECTED) {
                result = Result.NOT_EDITABLE;
            } else {
                result = core.remove(held.id()) ? Result.DELETED : Result.INVALID;
            }
        }
        session.send(new Saved(session.containerId(), payload.bookId(), result));
        sendInfo(session);
        return result;
    }
}
