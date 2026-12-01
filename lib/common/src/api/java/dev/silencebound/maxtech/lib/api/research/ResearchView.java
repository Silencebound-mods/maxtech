package dev.silencebound.maxtech.lib.api.research;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.shim.misc.StreamCodecs;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;
import org.slf4j.Logger;

/**
 * What a research screen shows of one team in one tree, sent by a {@link ResearchMenuSync} to the player whose research
 * menu is open (server to client): the team's points and tokens and, per entry in the tree's order, its state and each
 * option's progress. The client draws names, icons and branches from its own synced copy of the tree. Sent only while
 * the menu is open and the team's progress changed. Lib hands it to the open menu when that is a {@link Receiver} with
 * the same container id, and drops it otherwise. Immutable; any thread.
 *
 * @param containerId
 *            the menu it is for
 * @param tree
 *            the tree's id
 * @param points
 *            the team's unspent points
 * @param tokens
 *            the team's unspent skip tokens
 * @param tokenProgress
 *            points earned towards the next skip token
 * @param pointsPerToken
 *            points per skip token at the current scale; 0 when points give no tokens
 * @param off
 *            whether research is off in the tree
 * @param entries
 *            the entries in the tree's order, at most {@link #MAX_ENTRIES}
 */
@ApiStatus.Experimental
public record ResearchView(int containerId, ResourceLocation tree, long points, int tokens, long tokenProgress,
        long pointsPerToken, boolean off, List<Entry> entries) implements CustomPacketPayload {
    /**
     * Most entries a view carries; a tree beyond that is cut off (its first entries are shown) and Lib logs a warning
     * once per tree, rather than paging the view.
     */
    public static final int MAX_ENTRIES = 1024;
    /** The payload's type, {@code maxtech_lib:research_view}. */
    public static final Type<ResearchView> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("maxtech_lib", "research_view"));
    /** Writes the view; a few longs per entry. */
    public static final StreamCodec<RegistryFriendlyByteBuf, ResearchView> STREAM_CODEC = StreamCodecs.composite(
            ByteBufCodecs.VAR_INT, ResearchView::containerId, ResourceLocation.STREAM_CODEC, ResearchView::tree,
            ByteBufCodecs.VAR_LONG, ResearchView::points, ByteBufCodecs.VAR_INT, ResearchView::tokens,
            ByteBufCodecs.VAR_LONG, ResearchView::tokenProgress, ByteBufCodecs.VAR_LONG, ResearchView::pointsPerToken,
            ByteBufCodecs.BOOL, ResearchView::off, Entry.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_ENTRIES)),
            ResearchView::entries, ResearchView::new);

    private static final Logger LOGGER = LogUtils.getLogger();
    /** Trees already warned about; server thread only. */
    private static final Set<ResourceLocation> WARNED = new HashSet<>();

    /** Copies the list, so the view stays immutable. */
    public ResearchView {
        entries = List.copyOf(entries);
    }

    /** An entry's state for the team. */
    public enum State {
        /** An entry it requires is not complete. */
        LOCKED,
        /** Every entry it requires is complete; it is not. */
        AVAILABLE,
        /** Complete. */
        COMPLETE;

        static final StreamCodec<ByteBuf, State> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(
                id -> id == 2 ? COMPLETE : id == 1 ? AVAILABLE : LOCKED,
                state -> state == COMPLETE ? 2 : state == AVAILABLE ? 1 : 0);
    }

    /**
     * One entry: its state and, per option in the entry's order, the progress and the target (a counter option's
     * counter and target, a points option's team points and cost, a player-action option's 0 and 1) and whether it is
     * offered ({@link ResearchOption#offered}).
     *
     * @param id
     *            the entry's id
     * @param state
     *            its state for the team
     * @param options
     *            its options' progress, in {@code any_of} order
     */
    public record Entry(ResourceLocation id, State state, List<Option> options) {
        static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Entry::id, State.STREAM_CODEC, Entry::state,
                Option.STREAM_CODEC.apply(ByteBufCodecs.list(ResearchEntry.MAX_LIST)), Entry::options, Entry::new);

        /** Copies the list. */
        public Entry {
            options = List.copyOf(options);
        }
    }

    /**
     * One option's progress.
     *
     * @param offered
     *            whether it can be met in this game
     * @param progress
     *            how far the team is
     * @param target
     *            where it completes
     */
    public record Option(boolean offered, long progress, long target) {
        static final StreamCodec<RegistryFriendlyByteBuf, Option> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Option::offered, ByteBufCodecs.VAR_LONG, Option::progress, ByteBufCodecs.VAR_LONG,
                Option::target, Option::new);

        /** How far along, from 0 to 1. */
        public float fraction() {
            return target <= 0 ? 0 : (float) Math.min(1.0, (double) progress / target);
        }
    }

    /**
     * A client menu that takes the views sent for it. Lib calls {@link #accept} on the client's main thread when the
     * player's open menu implements this and has the view's container id.
     */
    public interface Receiver {
        /** Takes a view the server sent for this menu. */
        void accept(ResearchView view);
    }

    /** Builds the view of {@code team} in its tree as loaded on the server, for menu {@code containerId}. */
    public static ResearchView of(ResearchState team, int containerId) {
        TreeSpec tree = team.tree();
        double scale = tree.scale();
        List<ResearchTree.Entry> all = team.data().index().entries();
        if (all.size() > MAX_ENTRIES && WARNED.add(tree.id())) {
            LOGGER.warn("Research tree {} has {} entries; its views show only the first {}", tree.id(), all.size(),
                    MAX_ENTRIES);
        }
        List<Entry> entries = new ArrayList<>(Math.min(all.size(), MAX_ENTRIES));
        for (int i = 0; i < all.size() && i < MAX_ENTRIES; i++) {
            ResearchTree.Entry entry = all.get(i);
            State state = Research.isComplete(team, entry)
                    ? State.COMPLETE
                    : Research.isAvailable(team, entry) ? State.AVAILABLE : State.LOCKED;
            List<ResearchOption> anyOf = entry.entry().anyOf();
            List<Option> options = new ArrayList<>(anyOf.size());
            for (ResearchOption option : anyOf) {
                if (option instanceof CounterOption counter) {
                    options.add(new Option(counter.offered(), team.counter(counter.counter()), counter.target(scale)));
                } else if (option instanceof PointsOption points) {
                    options.add(new Option(true, team.points(), Research.cost(tree, points)));
                } else {
                    options.add(new Option(option.offered(), 0, 1));
                }
            }
            entries.add(new Entry(entry.id(), state, options));
        }
        return new ResearchView(containerId, tree.id(), team.points(), team.tokens(), team.tokenProgress(),
                tree.pointsPerToken(), !tree.active(), entries);
    }

    @Override
    public Type<ResearchView> type() {
        return TYPE;
    }
}
