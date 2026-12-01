package dev.silencebound.maxtech.lib.research;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.research.ResearchTrees;
import dev.silencebound.maxtech.lib.api.research.TreeSpec;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * {@code /maxtech research grant|revoke <players> <tree> <entry>} and {@code /maxtech research reset <players> <tree>},
 * for game masters (permission level 2) and quest mods: completes an entry for the teams of the players whatever it
 * requires, takes a completion back, or clears a team's whole progress in a tree. Each team counts once however many of
 * its members are named.
 */
public final class ResearchCommand {
    public static final String UNKNOWN_TREE_KEY = key("unknown_tree");
    public static final String UNKNOWN_ENTRY_KEY = key("unknown_entry");
    public static final String GRANTED_KEY = key("granted");
    public static final String REVOKED_KEY = key("revoked");
    public static final String RESET_KEY = key("reset");
    public static final String UNCHANGED_KEY = key("unchanged");

    private static final SuggestionProvider<CommandSourceStack> TREES = (context, builder) -> {
        List<String> ids = new ArrayList<>();
        for (TreeSpec tree : ResearchTrees.all()) {
            ids.add(tree.id().toString());
        }
        return SharedSuggestionProvider.suggest(ids, builder);
    };
    private static final SuggestionProvider<CommandSourceStack> ENTRIES = (context, builder) -> {
        Optional<TreeSpec> tree = ResearchTrees.get(ResourceLocationArgument.getId(context, "tree"));
        List<String> ids = new ArrayList<>();
        if (tree.isPresent()) {
            for (ResearchTree.Entry entry : tree.get().index(context.getSource().registryAccess()).entries()) {
                if (!entry.start()) {
                    ids.add(entry.id().toString());
                }
            }
        }
        return SharedSuggestionProvider.suggest(ids, builder);
    };

    private ResearchCommand() {
    }

    private static String key(String path) {
        return "commands." + MaxtechLib.MOD_ID + ".research." + path;
    }

    /** The {@code research} literal, to go under {@code /maxtech}; it checks the permission itself. */
    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands
                .literal("research").requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS)).then(
                        Commands.literal("grant")
                                .then(players().then(tree().then(entry().executes(context -> grant(context.getSource(),
                                        EntityArgument.getPlayers(context, "players"), treeOf(context),
                                        ResourceLocationArgument.getId(context, "entry")))))))
                .then(Commands.literal("revoke")
                        .then(players().then(tree().then(entry().executes(
                                context -> revoke(context.getSource(), EntityArgument.getPlayers(context, "players"),
                                        treeOf(context), ResourceLocationArgument.getId(context, "entry")))))))
                .then(Commands.literal("reset")
                        .then(players().then(tree().executes(context -> reset(context.getSource(),
                                EntityArgument.getPlayers(context, "players"), treeOf(context))))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ?> players() {
        return Commands.argument("players", EntityArgument.players());
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ?> tree() {
        return Commands.argument("tree", ResourceLocationArgument.id()).suggests(TREES);
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ?> entry() {
        return Commands.argument("entry", ResourceLocationArgument.id()).suggests(ENTRIES);
    }

    private static ResourceLocation treeOf(CommandContext<CommandSourceStack> context) {
        return ResourceLocationArgument.getId(context, "tree");
    }

    /** The distinct teams of {@code players} in {@code tree}, in the order named. */
    static Set<ResearchState> teams(CommandSourceStack source, Collection<ServerPlayer> players, TreeSpec tree) {
        Set<ResearchState> teams = new LinkedHashSet<>();
        for (ServerPlayer player : players) {
            teams.add(Research.team(source.getServer(), tree, player.getUUID()));
        }
        return teams;
    }

    /** Completes {@code entry} for the players' teams; the number of teams that did not have it yet. */
    static int grant(CommandSourceStack source, Collection<ServerPlayer> players, ResourceLocation found,
            ResourceLocation entry) {
        TreeSpec tree = known(source, found);
        if (tree == null) {
            return 0;
        }
        if (Research.data(source.getServer(), tree).index().entry(entry).isEmpty()) {
            source.sendFailure(Component.translatable(UNKNOWN_ENTRY_KEY, tree.id().toString(), entry.toString()));
            return 0;
        }
        int changed = 0;
        for (ResearchState team : teams(source, players, tree)) {
            if (Research.grant(team, entry) == Research.Result.DONE) {
                changed++;
            }
        }
        return report(source, changed, GRANTED_KEY, entry);
    }

    /** Takes {@code entry} back from the players' teams; the number of teams that had it. */
    static int revoke(CommandSourceStack source, Collection<ServerPlayer> players, ResourceLocation found,
            ResourceLocation entry) {
        TreeSpec tree = known(source, found);
        if (tree == null) {
            return 0;
        }
        if (Research.data(source.getServer(), tree).index().entry(entry).isEmpty()) {
            source.sendFailure(Component.translatable(UNKNOWN_ENTRY_KEY, tree.id().toString(), entry.toString()));
            return 0;
        }
        int changed = 0;
        for (ResearchState team : teams(source, players, tree)) {
            if (Research.revoke(team, entry)) {
                changed++;
            }
        }
        return report(source, changed, REVOKED_KEY, entry);
    }

    /** Clears the players' teams' progress in the tree; the number of teams. */
    static int reset(CommandSourceStack source, Collection<ServerPlayer> players, ResourceLocation found) {
        TreeSpec tree = known(source, found);
        if (tree == null) {
            return 0;
        }
        Set<ResearchState> teams = teams(source, players, tree);
        for (ResearchState team : teams) {
            Research.reset(team);
        }
        return report(source, teams.size(), RESET_KEY, tree.id());
    }

    private static @Nullable TreeSpec known(CommandSourceStack source, ResourceLocation id) {
        Optional<TreeSpec> tree = ResearchTrees.get(id);
        if (tree.isEmpty()) {
            source.sendFailure(Component.translatable(UNKNOWN_TREE_KEY, id.toString()));
            return null;
        }
        return tree.get();
    }

    private static int report(CommandSourceStack source, int changed, String key, ResourceLocation what) {
        if (changed == 0) {
            source.sendFailure(Component.translatable(UNCHANGED_KEY));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(key, what.toString(), changed), true);
        return changed;
    }
}
