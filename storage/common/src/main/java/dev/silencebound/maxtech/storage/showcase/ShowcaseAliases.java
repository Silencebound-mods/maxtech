package dev.silencebound.maxtech.storage.showcase;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.api.showcase.Showcases;
import dev.silencebound.maxtech.lib.showcase.ShowcaseCommand;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * {@code /maxtech_storage showcase ...}, the old showcase command's names kept as aliases of Lib's {@code /maxtech
 * showcase}: alone or with {@code list} it opens the menu, {@code <station> [here]} takes the player to that station
 * (built first if needed), {@code bridges}, {@code builders} and {@code mekanism} to the first station of that group
 * whose mod is loaded, and {@code clear} takes the player out of the showroom. Ops and players in creative only, as
 * Lib's command. Registered in every build.
 */
public final class ShowcaseAliases {
    private static final String UNAVAILABLE = "commands." + MaxtechStorage.MOD_ID + ".showcase.unavailable";
    private static final String NOT_IN_HALL = "commands." + MaxtechStorage.MOD_ID + ".showcase.not_in_hall";
    /** Old names that stand for a group of stations now. */
    private static final Map<String, List<String>> GROUPS = Map.of("bridges", List.of("bridge_ae2", "bridge_rs"),
            "builders", List.of("building_gadgets", "construction_wand"), "mekanism",
            List.of("mekanism_cells", "mekanism_separator", "mekanism_bus", "mekanism_terminal", "mekanism_crafting",
                    "mekanism_display", "mekanism_radioactive", "mekanism_ore", "mekanism_fuel", "mekanism_universal"));

    private ShowcaseAliases() {
    }

    static Map<String, String> translations() {
        Map<String, String> out = new LinkedHashMap<>();
        out.put(UNAVAILABLE, "No station of %s is available: its mod is not loaded.");
        out.put(NOT_IN_HALL, "You are not in the showroom.");
        return out;
    }

    /** The {@code maxtech_storage} root with the {@code showcase} literal. */
    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        LiteralArgumentBuilder<CommandSourceStack> showcase = Commands.literal("showcase")
                .requires(ShowcaseCommand::allowed).executes(context -> menu(context.getSource()))
                .then(Commands.literal("list").executes(context -> menu(context.getSource())))
                .then(Commands.literal("clear").executes(context -> leave(context.getSource())));
        for (ShowcaseStation station : Showcases.stations()) {
            if (station.mod().equals(MaxtechStorage.MOD_ID)) {
                String name = station.id().getPath();
                showcase.then(alias(name, List.of(name)));
            }
        }
        for (Map.Entry<String, List<String>> group : GROUPS.entrySet()) {
            showcase.then(alias(group.getKey(), group.getValue()));
        }
        return Commands.literal(MaxtechStorage.MOD_ID).then(showcase);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> alias(String name, List<String> stations) {
        return Commands.literal(name).executes(context -> visit(context.getSource(), name, stations))
                .then(Commands.literal("here").executes(context -> visit(context.getSource(), name, stations)));
    }

    private static int menu(CommandSourceStack source) throws CommandSyntaxException {
        Showcases.openMenu(source.getPlayerOrException());
        return 1;
    }

    private static int leave(CommandSourceStack source) throws CommandSyntaxException {
        if (!Showcases.leave(source.getPlayerOrException())) {
            source.sendFailure(Component.translatable(NOT_IN_HALL));
            return 0;
        }
        return 1;
    }

    private static int visit(CommandSourceStack source, String name, List<String> stations)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        for (String station : stations) {
            if (Showcases.visit(player, MaxtechStorage.id(station))) {
                return 1;
            }
        }
        source.sendFailure(Component.translatable(UNAVAILABLE, name));
        return 0;
    }
}
