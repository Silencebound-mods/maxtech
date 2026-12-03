package dev.silencebound.maxtech.lib.showcase;

import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * What the showcase asks the loader: whether this is a dev build, which mods are loaded, their names and versions.
 * Lib's NeoForge entry point fills it in during construction; until then nothing is loaded and nothing is dev. Also
 * holds the GameTests' stand-in hall: the GameTest server makes no datapack dimensions, so tests point the showcase at
 * another dimension, used only while the showroom itself is missing. Any thread.
 */
public final class ShowcaseEnvironment {
    private static volatile boolean dev;
    private static volatile Predicate<String> loaded = mod -> false;
    private static volatile Function<String, Optional<String>> versions = mod -> Optional.empty();
    private static volatile Function<String, String> names = mod -> mod;
    private static volatile @Nullable StandIn standIn;

    /** A dimension and hall origin the GameTests use when the showroom does not exist. */
    record StandIn(ResourceKey<Level> dimension, BlockPos origin) {
    }

    private ShowcaseEnvironment() {
    }

    /** Called by the loader glue during construction. */
    public static void install(boolean devBuild, Predicate<String> modLoaded,
            Function<String, Optional<String>> modVersion, Function<String, String> modName) {
        dev = devBuild;
        loaded = modLoaded;
        versions = modVersion;
        names = modName;
    }

    /** Whether this is a dev build (a game run from the workspace), where the dev-only extras work. */
    public static boolean dev() {
        return dev;
    }

    public static boolean loaded(String mod) {
        return loaded.test(mod);
    }

    /** The mod's version, or empty if it is not loaded. */
    public static Optional<String> version(String mod) {
        return versions.apply(mod);
    }

    /** The mod's display name, or its id if it is not loaded. */
    public static String name(String mod) {
        return names.apply(mod);
    }

    /** Makes the showcase build its hall in {@code dimension} at {@code origin} while the showroom is missing. */
    public static void useStandIn(ResourceKey<Level> dimension, BlockPos origin) {
        standIn = new StandIn(dimension, origin);
    }

    static @Nullable StandIn standIn() {
        return standIn;
    }
}
