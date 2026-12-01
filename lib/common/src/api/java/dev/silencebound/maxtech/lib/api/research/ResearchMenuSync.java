package dev.silencebound.maxtech.lib.api.research;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * The server half of a mod's research menu for one player and one tree. The menu keeps one, passes its button clicks to
 * {@link #click} and calls {@link #broadcast} from {@code broadcastChanges}. Once the screen asked for it
 * ({@link ResearchAction.Kind#REFRESH}), it sends a {@link ResearchView} and then a new one whenever the team's
 * progress, the player's team or the tree's mode changed, looked at every {@link #CHECK_TICKS} ticks while the menu is
 * open and never after it closed. Repeated refresh requests send at most one view per {@link #CHECK_TICKS} ticks. The
 * client's menu implements {@link ResearchView.Receiver}.
 * <p>
 * Threading: server thread only.
 */
@ApiStatus.Experimental
public final class ResearchMenuSync {
    /** How often an open menu looks at its team's revision; a bound on traffic, not a balance value. */
    public static final int CHECK_TICKS = 10;

    private final TreeSpec tree;
    private final ServerPlayer player;
    private final int containerId;
    private final Consumer<ResearchView> sender;
    private boolean requested;
    private @Nullable ResearchState sentTeam;
    private int sentRevision;
    private boolean sentOff;
    private long nextCheck;

    /**
     * Starts a player-action option of an entry the team can complete (open a puzzle, start an experiment); the mod
     * checks the option itself.
     */
    @FunctionalInterface
    public interface OptionStarter {
        /**
         * Starts option {@code option} (an index into the entry's {@code any_of}, in range) of {@code entry} for
         * {@code team}; {@link Research.Result#DONE} when it started.
         */
        Research.Result start(ResearchState team, ResearchTree.Entry entry, int option);
    }

    /** The sync of {@code player}'s menu {@code containerId}, sending views to the player's client. */
    public ResearchMenuSync(TreeSpec tree, ServerPlayer player, int containerId) {
        this(tree, player, containerId, view -> ResearchSync.send(player, view));
    }

    /** The sync of {@code player}'s menu {@code containerId}, sending views to {@code sender} (tests, other routes). */
    public ResearchMenuSync(TreeSpec tree, ServerPlayer player, int containerId, Consumer<ResearchView> sender) {
        this.tree = tree;
        this.player = player;
        this.containerId = containerId;
        this.sender = sender;
    }

    /** The tree this menu shows. */
    public TreeSpec tree() {
        return tree;
    }

    /** {@link #click(int, OptionStarter)} for a tree without player-action options. */
    public boolean click(int buttonId) {
        return click(buttonId, (team, entry, option) -> Research.Result.NO_SUCH_OPTION);
    }

    /**
     * Runs the click {@code buttonId} ({@link ResearchAction#encode}) for the player's team; whether it did anything,
     * the value a menu's {@code clickMenuButton} returns. An entry or option out of range does nothing. A done action
     * sends the new view at the next {@link #broadcast} instead of after the check interval.
     */
    public boolean click(int buttonId, OptionStarter options) {
        if (buttonId < 0) {
            return false;
        }
        ResearchAction action = ResearchAction.decode(buttonId);
        if (action.kind() == ResearchAction.Kind.REFRESH) {
            // nextCheck stays: a client asking over and over gets one full view per CHECK_TICKS at most.
            requested = true;
            sentTeam = null;
            return true;
        }
        MinecraftServer server = player.serverLevel().getServer();
        ResearchState team = Research.team(server, tree, player.getUUID());
        List<ResearchTree.Entry> entries = team.data().index().entries();
        if (action.entry() >= entries.size()) {
            return false;
        }
        ResearchTree.Entry entry = entries.get(action.entry());
        Research.Result result = switch (action.kind()) {
            case SPEND_POINTS -> Research.spendPoints(team, entry.id());
            case USE_TOKEN -> Research.useToken(team, entry.id());
            case OPTION -> action.option() < entry.entry().anyOf().size()
                    ? options.start(team, entry, action.option())
                    : Research.Result.NO_SUCH_OPTION;
            case REFRESH -> Research.Result.DONE;
        };
        if (result != Research.Result.DONE) {
            return false;
        }
        nextCheck = 0;
        return true;
    }

    /** Sends a new view when the screen asked for views and something it shows changed; call from broadcastChanges. */
    public void broadcast() {
        if (!requested) {
            return;
        }
        long now = player.serverLevel().getGameTime();
        if (now < nextCheck) {
            return;
        }
        nextCheck = now + CHECK_TICKS;
        ResearchState team = Research.team(player.serverLevel().getServer(), tree, player.getUUID());
        boolean off = !tree.active();
        if (team != sentTeam || team.revision() != sentRevision || off != sentOff) {
            sentTeam = team;
            sentRevision = team.revision();
            sentOff = off;
            sender.accept(ResearchView.of(team, containerId));
        }
    }
}
