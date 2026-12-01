package dev.silencebound.maxtech.lib.api.research;

import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;
import org.slf4j.Logger;

/**
 * The client's last {@link UnlockSnapshot} of each tree, for tooltips, recipe viewers and simple screens that show what
 * the player's team has unlocked. Display only: the server stays authoritative, and
 * {@link Gate#test( net.minecraft.world.entity.player.Player)} still answers true on the client. Before the first
 * snapshot of a tree arrives (and after logging out) every query answers as if research were off, so nothing is shown
 * locked by mistake.
 * <p>
 * Threading: the client's main thread only.
 */
@ApiStatus.Experimental
public final class UnlockSnapshots {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<ResourceLocation, Known> KNOWN = new HashMap<>();

    /** A snapshot with the client's index of its tree, built from the same synced registry. */
    private record Known(UnlockSnapshot snapshot, ResearchTree index) {
    }

    private UnlockSnapshots() {
    }

    /** The last snapshot of {@code tree}, or empty before one arrived. */
    public static Optional<UnlockSnapshot> get(TreeSpec tree) {
        Known known = KNOWN.get(tree.id());
        return known == null ? Optional.empty() : Optional.of(known.snapshot);
    }

    /** Whether the player's team completed entry {@code id} of {@code tree}: a start entry, or a set bit. */
    public static boolean isComplete(TreeSpec tree, ResourceLocation id) {
        Known known = KNOWN.get(tree.id());
        if (known == null) {
            return true;
        }
        ResearchTree.Entry entry = known.index.find(id);
        return entry != null && (entry.start() || known.snapshot.completed(entry.index()));
    }

    /**
     * Whether the player's team has what {@code gate} checks, by the same rules as the server's
     * {@link Gate#test(ResearchState)}: open when research is off, when no snapshot arrived yet, when the unlock is
     * open to all, or when a completed entry grants it. No allocation.
     */
    public static boolean isUnlocked(Gate gate) {
        Known known = KNOWN.get(gate.tree().id());
        if (known == null || !known.snapshot.active() || known.index.openToAll(gate.unlock())) {
            return true;
        }
        for (int bit : known.index.grantingIndices(gate.unlock())) {
            if (known.snapshot.completed(bit)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Keeps {@code snapshot} with the index of its tree in {@code access}, the client's registries; a snapshot of an
     * unknown tree, or one whose entry count differs from the client's tree, is dropped. Lib's payload handler calls
     * it.
     */
    @ApiStatus.Internal
    public static void accept(UnlockSnapshot snapshot, RegistryAccess access) {
        Optional<TreeSpec> tree = ResearchTrees.get(snapshot.tree());
        if (tree.isEmpty()) {
            return;
        }
        ResearchTree index = tree.get().index(access);
        if (index.entries().size() != snapshot.entries()) {
            LOGGER.warn("Research snapshot of {} has {} entries, the client's tree {}; ignored", snapshot.tree(),
                    snapshot.entries(), index.entries().size());
            KNOWN.remove(snapshot.tree());
            return;
        }
        KNOWN.put(snapshot.tree(), new Known(snapshot, index));
    }

    /** Forgets every snapshot; Lib calls it when the client leaves a world. */
    @ApiStatus.Internal
    public static void clear() {
        KNOWN.clear();
    }
}
