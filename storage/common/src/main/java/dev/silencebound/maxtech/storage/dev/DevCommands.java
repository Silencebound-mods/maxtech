package dev.silencebound.maxtech.storage.dev;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * Storage's dev-only commands under {@code /maxtech_storage}: {@code scene ...} for the screenshot scenes
 * ({@link ShowcaseScenes}) and {@code logic ...} ({@link LogicGraphCommand}), for game masters. The NeoForge glue
 * registers them in dev runs only; the showcase's own aliases ({@code showcase.ShowcaseAliases}) are registered always.
 */
public final class DevCommands {
    private DevCommands() {
    }

    /** The {@code maxtech_storage} root with the {@code scene} and {@code logic} literals. */
    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("maxtech_storage")
                .then(scene().requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS)))
                .then(LogicGraphCommand.build().requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS)));
    }

    /**
     * {@code scene place <name> [<start>]} builds a scene ({@link ShowcaseScenes}) at its site for the start spot
     * (default: the caller's feet), {@code scene save <name> [<corner>]} saves it to its file in the repository
     * (default corner: where it was placed last), and {@code scene view <name>} puts the caller at the scene's camera
     * pose.
     */
    private static LiteralArgumentBuilder<CommandSourceStack> scene() {
        LiteralArgumentBuilder<CommandSourceStack> place = Commands.literal("place");
        LiteralArgumentBuilder<CommandSourceStack> save = Commands.literal("save");
        LiteralArgumentBuilder<CommandSourceStack> view = Commands.literal("view");
        for (ShowcaseScene scene : ShowcaseScene.values()) {
            place.then(Commands.literal(scene.id())
                    .executes(context -> place(context.getSource(), scene,
                            BlockPos.containing(context.getSource().getPosition())))
                    .then(Commands.argument("start", BlockPosArgument.blockPos())
                            .executes(context -> place(context.getSource(), scene,
                                    BlockPosArgument.getBlockPos(context, "start")))));
            save.then(Commands.literal(scene.id())
                    .executes(context -> save(context.getSource(), scene,
                            ShowcaseScenes.placed(context.getSource().getLevel(), scene).orElse(null)))
                    .then(Commands.argument("corner", BlockPosArgument.blockPos())
                            .executes(context -> save(context.getSource(), scene,
                                    BlockPosArgument.getBlockPos(context, "corner")))));
            view.then(Commands.literal(scene.id()).executes(context -> view(context.getSource(), scene)));
        }
        return Commands.literal("scene").then(place).then(save).then(view);
    }

    private static int place(CommandSourceStack source, ShowcaseScene scene, BlockPos start) {
        Optional<Path> root = SceneSites.repoRoot(source.getServer().getServerDirectory());
        ShowcaseScenes.Placed placed = ShowcaseScenes.place(source.getLevel(), scene, start, root.orElse(null),
                source.getPlayer());
        Component from = Component
                .translatable(placed.fromFile() ? Messages.SCENE_FROM_FILE : Messages.SCENE_FROM_DRAFT);
        source.sendSuccess(
                () -> Component.translatable(Messages.SCENE_PLACED, scene.id(), placed.origin().toShortString(), from),
                true);
        for (String warning : placed.warnings()) {
            source.sendFailure(Component.translatable(Messages.WARNING, warning));
        }
        return 1;
    }

    private static int save(CommandSourceStack source, ShowcaseScene scene, @Nullable BlockPos corner) {
        if (corner == null) {
            source.sendFailure(Component.translatable(Messages.SCENE_NOT_PLACED, scene.id()));
            return 0;
        }
        Path directory = source.getServer().getServerDirectory();
        Optional<Path> root = SceneSites.repoRoot(directory);
        if (root.isEmpty()) {
            source.sendFailure(Component.translatable(Messages.SCENE_NO_REPO, directory.toAbsolutePath().toString()));
            return 0;
        }
        try {
            Path file = ShowcaseScenes.save(source.getLevel(), scene, corner, root.get());
            source.sendSuccess(() -> Component.translatable(Messages.SCENE_SAVED, scene.id(),
                    root.get().relativize(file).toString()), true);
            return 1;
        } catch (IOException e) {
            source.sendFailure(
                    Component.translatable(Messages.SCENE_SAVE_FAILED, scene.id(), String.valueOf(e.getMessage())));
            return 0;
        }
    }

    private static int view(CommandSourceStack source, ShowcaseScene scene) {
        ServerPlayer player = source.getPlayer();
        Optional<BlockPos> origin = ShowcaseScenes.placed(source.getLevel(), scene);
        if (player == null || origin.isEmpty()) {
            source.sendFailure(Component.translatable(Messages.SCENE_NOT_PLACED, scene.id()));
            return 0;
        }
        SceneSites.Pose pose = SceneSites.pose(scene, origin.get().getX(), origin.get().getY(), origin.get().getZ());
        player.teleportTo(source.getLevel(), pose.x(), pose.y() - player.getEyeHeight(), pose.z(), Set.of(), pose.yaw(),
                pose.pitch());
        return 1;
    }

    /** Lang lines of the commands, for the language provider. */
    public static Map<String, String> translations() {
        Map<String, String> out = new LinkedHashMap<>();
        out.put(Messages.WARNING, "Showcase: %s");
        out.put(Messages.SCENE_PLACED, "Placed scene %s with its corner at %s, from %s.");
        out.put(Messages.SCENE_FROM_FILE, "its saved file");
        out.put(Messages.SCENE_FROM_DRAFT, "the code draft");
        out.put(Messages.SCENE_SAVED, "Saved scene %s to %s.");
        out.put(Messages.SCENE_SAVE_FAILED, "Could not save scene %s: %s");
        out.put(Messages.SCENE_NO_REPO,
                "No repository checkout above %s; scene files live in <repo>/docs/release/scenes of a dev run.");
        out.put(Messages.SCENE_NOT_PLACED,
                "Scene %s has not been placed since the server started; place it first or give its corner.");
        return out;
    }

    /** Lang keys of the commands' messages. */
    static final class Messages {
        static final String WARNING = key("warning");
        static final String SCENE_PLACED = key("scene_placed");
        static final String SCENE_FROM_FILE = key("scene_from_file");
        static final String SCENE_FROM_DRAFT = key("scene_from_draft");
        static final String SCENE_SAVED = key("scene_saved");
        static final String SCENE_SAVE_FAILED = key("scene_save_failed");
        static final String SCENE_NO_REPO = key("scene_no_repo");
        static final String SCENE_NOT_PLACED = key("scene_not_placed");

        private Messages() {
        }

        private static String key(String path) {
            return "commands." + MaxtechStorage.MOD_ID + ".showcase." + path;
        }
    }
}
