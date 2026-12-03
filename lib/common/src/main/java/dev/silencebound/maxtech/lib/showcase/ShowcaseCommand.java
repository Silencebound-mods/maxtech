package dev.silencebound.maxtech.lib.showcase;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.api.showcase.Showcases;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * {@code /maxtech showcase}: opens the menu; {@code list}, {@code build <id>}, {@code goto <id>}, {@code reset <id>},
 * {@code test [<id>]} and {@code leave}, with the available stations' ids tab-completed. Ops and players in creative
 * only; the same check runs again on every request the menu sends.
 */
public final class ShowcaseCommand {
    private static final String STATION = "station";
    private static final SuggestionProvider<CommandSourceStack> STATIONS = (context,
            builder) -> SharedSuggestionProvider
                    .suggestResource(Showcases.available().stream().map(ShowcaseStation::id), builder);

    private ShowcaseCommand() {
    }

    /** Whether {@code source} may use the showcase: an op, or a player in creative. */
    public static boolean allowed(CommandSourceStack source) {
        if (source.hasPermission(Commands.LEVEL_GAMEMASTERS)) {
            return true;
        }
        ServerPlayer player = source.getPlayer();
        return player != null && player.isCreative();
    }

    /** The {@code showcase} literal for under {@code /maxtech}. */
    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("showcase").requires(ShowcaseCommand::allowed)
                .executes(context -> open(context.getSource()))
                .then(Commands.literal("list").executes(context -> list(context.getSource())))
                .then(Commands.literal("build").then(station().executes(context -> visit(context, true))))
                .then(Commands.literal("goto").then(station().executes(context -> visit(context, false))))
                .then(Commands.literal("reset").then(station().executes(ShowcaseCommand::reset)))
                .then(Commands.literal("test").executes(context -> test(context.getSource(), Optional.empty()))
                        .then(station().executes(context -> test(context.getSource(), Optional.of(station(context))))))
                .then(Commands.literal("leave").executes(context -> leave(context.getSource())));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> station() {
        return Commands.argument(STATION, ResourceLocationArgument.id()).suggests(STATIONS);
    }

    private static ResourceLocation station(CommandContext<CommandSourceStack> context) {
        return ResourceLocationArgument.getId(context, STATION);
    }

    /** The available station {@code id}, or empty after telling the source why not. */
    private static Optional<ShowcaseStation> available(CommandSourceStack source, ResourceLocation id) {
        Optional<ShowcaseStation> station = Showcases.station(id);
        if (station.isEmpty()) {
            source.sendFailure(Component.translatable(ShowcaseTexts.UNKNOWN, id.toString()));
            return Optional.empty();
        }
        if (!Showcases.available(station.get())) {
            source.sendFailure(Component.translatable(ShowcaseTexts.UNAVAILABLE, station.get().title(),
                    String.join(", ", station.get().requiredMods())));
            return Optional.empty();
        }
        return station;
    }

    private static int open(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ShowcaseServer.sendState(source.getPlayerOrException(), ShowcaseState.MENU);
        return 1;
    }

    private static int list(CommandSourceStack source) {
        source.sendSuccess(() -> Component.translatable(ShowcaseTexts.LIST), false);
        List<ShowcaseStation> stations = Showcases.available();
        for (ShowcaseStation station : stations) {
            String command = "/maxtech showcase goto " + station.id();
            Component line = Component
                    .translatable(ShowcaseTexts.LIST_LINE,
                            Component.literal(station.id().toString()).withStyle(ChatFormatting.AQUA), station.title(),
                            station.version())
                    .withStyle(style -> style.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))));
            source.sendSuccess(() -> line, false);
        }
        return stations.size();
    }

    private static int visit(CommandContext<CommandSourceStack> context, boolean rebuild)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        Optional<ShowcaseStation> station = available(context.getSource(), station(context));
        return station.isPresent() && ShowcaseServer.visit(player, station.get(), rebuild) ? 1 : 0;
    }

    private static int reset(CommandContext<CommandSourceStack> context) {
        Optional<ShowcaseStation> station = available(context.getSource(), station(context));
        if (station.isEmpty() || !Showcases.reset(context.getSource().getServer(), station.get().id())) {
            return 0;
        }
        context.getSource().sendSuccess(() -> Component.translatable(ShowcaseTexts.RESET, station.get().title()), true);
        return 1;
    }

    private static int test(CommandSourceStack source, Optional<ResourceLocation> id) {
        Optional<ShowcaseStation> station = Optional.empty();
        if (id.isPresent()) {
            station = available(source, id.get());
            if (station.isEmpty()) {
                return 0;
            }
        }
        ServerPlayer player = source.getPlayer();
        if (player != null) {
            return ShowcaseServer.receive(new ShowcaseRequest(ShowcaseRequest.TEST, id, 0), player) ? 1 : 0;
        }
        Optional<Showroom.Hall> hall = Showroom.hall(source.getServer());
        if (hall.isEmpty()) {
            source.sendFailure(Component.translatable(ShowcaseTexts.NO_HALL));
            return 0;
        }
        List<ShowcaseStation> stations = station.map(List::of).orElse(Showcases.stations());
        if (!SmokeTests.start(hall.get(), stations, null)) {
            source.sendFailure(Component.translatable(ShowcaseTexts.TEST_BUSY));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(ShowcaseTexts.TEST_STARTED, stations.size()), true);
        return 1;
    }

    private static int leave(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!Showcases.leave(player)) {
            source.sendFailure(Component.translatable(ShowcaseTexts.NOT_IN_HALL));
            return 0;
        }
        return 1;
    }
}
