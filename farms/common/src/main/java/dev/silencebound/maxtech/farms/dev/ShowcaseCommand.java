package dev.silencebound.maxtech.farms.dev;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

/**
 * {@code /maxtech_farms showcase [<station> [here]|list|clear]}: builds the dev showcase next to the caller, or one
 * station around the caller's feet, lists the stations, or removes every build in the dimension (game masters only).
 * The NeoForge glue registers it in dev runs only.
 */
public final class ShowcaseCommand {
    private ShowcaseCommand() {
    }

    /** The {@code maxtech_farms} root with the {@code showcase} literal. */
    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        LiteralArgumentBuilder<CommandSourceStack> showcase = Commands.literal("showcase")
                .executes(context -> run(context.getSource(), List.of(ShowcaseStation.values()), false));
        for (ShowcaseStation station : ShowcaseStation.values()) {
            showcase.then(Commands.literal(station.id())
                    .executes(context -> run(context.getSource(), List.of(station), false)).then(Commands
                            .literal("here").executes(context -> run(context.getSource(), List.of(station), true))));
        }
        showcase.then(Commands.literal("list").executes(context -> list(context.getSource())));
        showcase.then(Commands.literal("clear").executes(context -> clear(context.getSource())));
        return Commands.literal("maxtech_farms")
                .then(showcase.requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS)));
    }

    /** Each station with its summary; clicking a line builds that station at the clicker's feet. */
    private static int list(CommandSourceStack source) {
        source.sendSuccess(() -> Component.translatable(Showcase.Messages.LIST), false);
        for (ShowcaseStation station : ShowcaseStation.values()) {
            String command = "/maxtech_farms showcase " + station.id() + " here";
            Component line = Component
                    .translatable(Showcase.Messages.STATION,
                            Component.literal(station.id()).withStyle(ChatFormatting.AQUA),
                            Component.translatable(station.summaryKey()))
                    .withStyle(style -> style.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))));
            source.sendSuccess(() -> line, false);
        }
        return ShowcaseStation.values().length;
    }

    private static int run(CommandSourceStack source, List<ShowcaseStation> stations, boolean here) {
        BlockPos origin = origin(BlockPos.containing(source.getPosition()), here);
        Showcase.Build build = Showcase.build(source.getLevel(), origin, stations, source.getPlayer());
        source.sendSuccess(
                () -> Component.translatable(Showcase.Messages.BUILT, stations.size(), origin.toShortString()), true);
        for (ShowcaseStation station : stations) {
            source.sendSuccess(() -> Component.translatable(Showcase.Messages.STATION,
                    Component.translatable(station.nameKey()), Component.translatable(station.summaryKey())), false);
        }
        for (String warning : build.warnings()) {
            source.sendFailure(Component.translatable(Showcase.Messages.WARNING, warning));
        }
        return stations.size();
    }

    /**
     * The first pad's north-west corner for a caller at {@code feet}. Here: the caller stands in the gap of the pad's
     * north fence, looking in. Otherwise the row starts two blocks south-east of the caller, in view, and nobody stands
     * inside it.
     */
    public static BlockPos origin(BlockPos feet, boolean here) {
        return here ? feet.offset(-Showcase.PAD / 2, 0, 0) : feet.offset(2, 0, 2);
    }

    private static int clear(CommandSourceStack source) {
        int builds = Showcase.clear(source.getLevel());
        if (builds == 0) {
            source.sendFailure(Component.translatable(Showcase.Messages.NOTHING));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(Showcase.Messages.CLEARED, builds), true);
        return builds;
    }
}
