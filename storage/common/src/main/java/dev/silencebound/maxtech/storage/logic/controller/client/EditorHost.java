package dev.silencebound.maxtech.storage.logic.controller.client;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * What the node editor needs from the mod that hosts the logic blocks: how it cleans device labels, and how it names,
 * draws and finds the resources a node can pick. The host installs one with {@link #install} while the client starts;
 * the editor reads it with {@link #get}. Client thread only.
 */
public interface EditorHost {
    /** {@code raw} as a label or graph name: cleaned and cut to the host's label length. */
    String cleanLabel(String raw);

    /** The lookup key of typed label text, so differently typed labels that mean the same device match. */
    String labelKey(String raw);

    /** The stack to draw for {@code key}; empty for a kind that draws only as a sprite ({@link #draw}). */
    ItemStack icon(StoredKey<?> key);

    /** The name of {@code key}. */
    Component name(StoredKey<?> key);

    /** Draws {@code key} as a 16 pixel icon at {@code x}, {@code y}. */
    void draw(GuiGraphicsExtractor graphics, StoredKey<?> key, int x, int y);

    /** Whether {@code key} is of a kind that moves as items or fluids, so it draws as {@link #icon}. */
    boolean movable(StoredKey<?> key);

    /** Whether {@code key} is of a kind the host stores at all. */
    boolean storable(StoredKey<?> key);

    /** The stored key of a fluid. */
    StoredKey<FluidKey> fluid(FluidKey key);

    /**
     * Adds the keys of kinds other than items and fluids whose id contains {@code query} (lower case) or that
     * {@code named} accepts, until {@code into} holds {@code max}.
     */
    void searchOthers(String query, Predicate<StoredKey<?>> named, int max, List<StoredKey<?>> into);

    /** Makes {@code host} the editor's host, replacing an earlier one. */
    static void install(EditorHost host) {
        Holder.host = host;
    }

    /** The installed host; throws when none is installed, which is a setup bug. */
    static EditorHost get() {
        EditorHost host = Holder.host;
        if (host == null) {
            throw new IllegalStateException("No logic editor host installed");
        }
        return host;
    }

    /** Where {@link #install} keeps the host. */
    final class Holder {
        private static @Nullable EditorHost host;

        private Holder() {
        }
    }
}
