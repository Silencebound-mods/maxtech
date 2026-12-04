package dev.silencebound.maxtech.storage.crafting.book;

import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeIndex;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipeCodecs;
import dev.silencebound.maxtech.storage.crafting.request.CraftingSession;
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * The preferred machines over the network (finding design, item 4): the client asks for the network's categories
 * ({@link Ask}) and gets them with their lists ({@link Lists}); it sets one category's list or resets it to the default
 * ({@link Change}) and gets the lists again. The server answers only for the sender's open terminal on a network it may
 * view, changes only with craft access and a library that takes changes, and only to lists of machines detection knows
 * for that category. One request of each kind per player per tick. Server thread for the handlers.
 */
public final class PreferencePayloads {
    private static final StreamCodec<RegistryFriendlyByteBuf, WorkerType> WORKER = ByteBufCodecs
            .fromCodecWithRegistries(RecipeCodecs.WORKER_TYPE);
    private static final StreamCodec<RegistryFriendlyByteBuf, List<WorkerType>> LIST = WORKER
            .apply(ByteBufCodecs.list(BookPreferences.MAX_LIST));
    /** Most machines a category lists as the network's own besides its list. */
    private static final int MAX_OWNED = 32;
    private static final TickLimit ASKS = new TickLimit();
    private static final TickLimit SETS = new TickLimit();
    private static final Comparator<WorkerType> BY_NAME = Comparator.comparing(BookList::workerName);

    private static volatile @Nullable Lists received;

    private PreferencePayloads() {
    }

    /**
     * One category as the client shows it.
     *
     * @param id
     *            the category ({@link BookPreferences#category})
     * @param order
     *            its list, best first
     * @param others
     *            the network's machines of the category its list does not name
     * @param custom
     *            whether the player set the list (otherwise it is the default)
     */
    public record Category(ResourceLocation id, List<WorkerType> order, List<WorkerType> others, boolean custom) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Category> CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Category::id, LIST, Category::order,
                WORKER.apply(ByteBufCodecs.list(MAX_OWNED)), Category::others, ByteBufCodecs.BOOL, Category::custom,
                Category::new);

        public Category {
            order = List.copyOf(order);
            others = List.copyOf(others);
        }
    }

    /** Client to server: send the network's categories. */
    public record Ask(int containerId) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(MaxtechStorage.id("book_prefs_ask"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = StreamCodec
                .composite(ByteBufCodecs.VAR_INT, Ask::containerId, Ask::new);

        @Override
        public Type<Ask> type() {
            return TYPE;
        }
    }

    /**
     * Client to server: set {@code category}'s list to {@code order}, best first, or back to the default when empty;
     * the answer is the {@link Lists} again.
     */
    public record Change(int containerId, ResourceLocation category,
            Optional<List<WorkerType>> order) implements CustomPacketPayload {
        public static final Type<Change> TYPE = new Type<>(MaxtechStorage.id("book_prefs_set"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Change> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Change::containerId, ResourceLocation.STREAM_CODEC, Change::category,
                ByteBufCodecs.optional(LIST), Change::order, Change::new);

        @Override
        public Type<Change> type() {
            return TYPE;
        }
    }

    /** Server to client: the network's categories, by id; {@code canEdit} whether the player may change them. */
    public record Lists(int containerId, List<Category> categories, boolean canEdit) implements CustomPacketPayload {
        public static final Type<Lists> TYPE = new Type<>(MaxtechStorage.id("book_prefs"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Lists> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Lists::containerId,
                Category.CODEC.apply(ByteBufCodecs.list(BookPreferences.MAX_CATEGORIES)), Lists::categories,
                ByteBufCodecs.BOOL, Lists::canEdit, Lists::new);

        public Lists {
            categories = List.copyOf(categories);
        }

        @Override
        public Type<Lists> type() {
            return TYPE;
        }
    }

    /** Registers the payloads; called once during mod construction. */
    static void init() {
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Ask.TYPE, Ask.CODEC, PreferencePayloads::ask);
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Change.TYPE, Change.CODEC,
                PreferencePayloads::set);
        Platform.get().network().registerToClient(MaxtechStorage.MOD_ID, Lists.TYPE, Lists.CODEC, (payload, player) -> {
            if (player.containerMenu instanceof TerminalMenu menu && menu.containerId == payload.containerId()) {
                received = payload;
            }
        });
        Platform.get().lifecycle().onServerStopped(server -> {
            ASKS.clear();
            SETS.clear();
        });
    }

    /** The last lists the client received for menu {@code containerId}; null when none came for it. */
    public static @Nullable Lists received(int containerId) {
        Lists last = received;
        return last != null && last.containerId() == containerId ? last : null;
    }

    /**
     * Handles an {@link Ask}: the lists sent, or null for a menu that is not open, a second ask in a tick or no view.
     */
    public static @Nullable Lists ask(Ask payload, Player player) {
        CraftingSession session = RequestContent.session(player, payload.containerId());
        return session != null && ASKS.allowed(player) ? answer(session) : null;
    }

    /**
     * Handles a {@link Change}: whether the list changed. Refused (false, nothing changed) for a menu that is not open,
     * a second set in a tick, no craft access, no library that takes changes, a category detection does not know, or a
     * list naming anything but machines detection knows for that category. The lists go out again when the player may
     * view them.
     */
    public static boolean set(Change payload, Player player) {
        CraftingSession session = RequestContent.session(player, payload.containerId());
        if (session == null || !SETS.allowed(player)) {
            return false;
        }
        NetworkState network = session.network();
        if (network == null) {
            return false;
        }
        boolean changed = network.accessLevel(session.player()).atLeast(AccessLevel.CRAFT)
                && apply(network, payload.category(), payload.order());
        answer(session);
        return changed;
    }

    /** Sets {@code category}'s list of {@code network}'s book as {@link #set} checks; access is the caller's check. */
    public static boolean apply(NetworkState network, ResourceLocation category, Optional<List<WorkerType>> order) {
        LibraryCoreBlockEntity core = BookList.editable(network);
        if (core == null || !known(category)) {
            return false;
        }
        if (order.isPresent()) {
            if (order.get().size() > BookPreferences.MAX_LIST) {
                return false;
            }
            for (WorkerType worker : order.get()) {
                if (!runs(worker, category)) {
                    return false;
                }
            }
        }
        BookPreferences now = core.book().preferences();
        Optional<BookPreferences> next = now.with(category, order);
        if (next.isEmpty()) {
            return false;
        }
        core.book().setPreferences(next.get());
        return true;
    }

    /** Whether {@code category} is a default category or the category of a recipe type some known block runs. */
    static boolean known(ResourceLocation category) {
        if (BookPreferences.DEFAULTS.containsKey(category)) {
            return true;
        }
        for (List<ResourceLocation> types : WorkerRecipeTypes.table().values()) {
            for (ResourceLocation type : types) {
                if (BookPreferences.category(type).equals(category)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Whether {@code worker} is a machine block detection knows to run a recipe type of {@code category}. */
    static boolean runs(WorkerType worker, ResourceLocation category) {
        if (!(worker instanceof WorkerType.Machine machine)
                || !(machine.target() instanceof WorkerType.Target.Block block)) {
            return false;
        }
        for (ResourceLocation type : WorkerRecipeTypes.types(block.id())) {
            if (BookPreferences.category(type).equals(category)) {
                return true;
            }
        }
        return false;
    }

    /** Sends the lists; null (nothing sent) without a network or view access. */
    public static @Nullable Lists answer(CraftingSession session) {
        NetworkState network = session.network();
        if (network == null) {
            return null;
        }
        AccessLevel access = network.accessLevel(session.player());
        if (!access.atLeast(AccessLevel.VIEW)) {
            return null;
        }
        Lists lists = new Lists(session.containerId(), categories(network, BookList.preferences(network)),
                access.atLeast(AccessLevel.CRAFT) && BookList.editable(network) != null);
        session.send(lists);
        return lists;
    }

    /**
     * The categories of {@code network}: those of the machine blocks its interfaces face (recipe types the Crafter runs
     * left out) and those with a list the player set, by id, at most {@link BookPreferences#MAX_CATEGORIES}.
     */
    static List<Category> categories(NetworkState network, BookPreferences preferences) {
        WorkerRecipeIndex index = WorkerRecipeIndex.of(network.level().getServer());
        TreeMap<String, ResourceLocation> ids = new TreeMap<>();
        Map<ResourceLocation, List<WorkerType>> owned = new HashMap<>();
        for (Block block : network.recipes().facedBlocks()) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            WorkerType worker = new WorkerType.Machine(new WorkerType.Target.Block(id));
            for (ResourceLocation type : WorkerRecipeTypes.types(id)) {
                if (crafterType(index, type)) {
                    continue;
                }
                ResourceLocation category = BookPreferences.category(type);
                ids.put(category.toString(), category);
                List<WorkerType> machines = owned.computeIfAbsent(category, key -> new ArrayList<>(2));
                if (!machines.contains(worker)) {
                    machines.add(worker);
                }
            }
        }
        for (ResourceLocation set : preferences.lists().keySet()) {
            ids.put(set.toString(), set);
        }
        List<Category> categories = new ArrayList<>(Math.min(ids.size(), BookPreferences.MAX_CATEGORIES));
        for (ResourceLocation category : ids.values()) {
            if (categories.size() >= BookPreferences.MAX_CATEGORIES) {
                break;
            }
            List<WorkerType> order = preferences.list(category);
            List<WorkerType> others = new ArrayList<>();
            for (WorkerType worker : owned.getOrDefault(category, List.of())) {
                if (!order.contains(worker) && others.size() < MAX_OWNED) {
                    others.add(worker);
                }
            }
            others.sort(BY_NAME);
            categories.add(new Category(category, order, others, preferences.custom(category)));
        }
        return categories;
    }

    /** Whether recipe type {@code type} is run by the Crafter (stonecutting, smithing), so no machine competes. */
    private static boolean crafterType(WorkerRecipeIndex index, ResourceLocation type) {
        List<DetectedRecipe> recipes = index.type(type).recipes();
        return !recipes.isEmpty() && recipes.getFirst().crafter();
    }
}
