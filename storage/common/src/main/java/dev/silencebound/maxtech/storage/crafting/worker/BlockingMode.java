package dev.silencebound.maxtech.storage.crafting.worker;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.registry.ModContent;

/**
 * When an interface in its craft role may push the next batch into its machine (recipe book PR 5): whenever the machine
 * takes it, only while the machine's input slots hold none of the recipe's inputs, only while they hold whole crafts
 * (never a broken set), or after each batch only once its main output is back in the network. Saves and items hold the
 * fixed {@link #id()}, never the ordinal.
 */
public enum BlockingMode {
    /** Pushes whenever the machine takes the whole batch; the default. */
    OFF("off", 0, "Off", "Pushes batches whenever the machine takes them"),
    /** Pushes only while the machine's input slots hold none of the recipe's inputs. */
    UNTIL_EMPTY("until_empty", 1, "Wait until empty", "Pushes only while the machine's inputs are empty"),
    /** Pushes only while the machine's input slots hold whole crafts, never next to a broken set. */
    FULL_SETS("full_sets", 2, "Full sets only",
            "Pushes only while the machine's inputs hold whole crafts, never a broken set"),
    /** Pushes one batch, then waits until its main output is back in the network. */
    UNTIL_RESULT("until_result", 3, "Until result returns",
            "Pushes one batch, then waits until its main output is back in the network");

    /** The mode as its id, for item components and saves. */
    public static final Codec<BlockingMode> CODEC = Codec.INT.xmap(BlockingMode::byId, BlockingMode::id);

    private final String name;
    private final int id;

    BlockingMode(String name, int id, String english, String hint) {
        this.name = name;
        this.id = id;
        ModContent.CONTENT.translation(translationKey(), english);
        ModContent.CONTENT.translation(hintKey(), hint);
    }

    /** The mode's fixed number for saves, items and menus. */
    public int id() {
        return id;
    }

    /** The mode with {@link #id()} {@code id}; {@link #OFF} for an unknown one. */
    public static BlockingMode byId(int id) {
        for (BlockingMode mode : values()) {
            if (mode.id == id) {
                return mode;
            }
        }
        return OFF;
    }

    /** The next mode in the cycle. */
    public BlockingMode next() {
        return byId((id + 1) % values().length);
    }

    /** The previous mode in the cycle. */
    public BlockingMode previous() {
        return byId((id + values().length - 1) % values().length);
    }

    /** The lang key of the mode's short name. */
    public String translationKey() {
        return "gui." + MaxtechStorage.MOD_ID + ".interface_blocking." + name;
    }

    /** The lang key of the line that says what the mode does. */
    public String hintKey() {
        return translationKey() + ".hint";
    }
}
