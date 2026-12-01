package dev.silencebound.maxtech.lib.api.multiblock;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * Members in any shape: every member that joins a member of the multiblock belongs to it, up to the type's ceiling.
 * Immutable; any thread.
 */
@ApiStatus.Experimental
public final class FreeForm implements MultiblockShape {
    private final boolean saveMembers;

    FreeForm(boolean saveMembers) {
        this.saveMembers = saveMembers;
    }

    /**
     * Starts a free-form type named {@code id} whose members {@code members} says; elected, faces join, a ceiling of
     * {@link MultiblockType#DEFAULT_CEILING}, no limit below it and members saved until the builder says otherwise.
     */
    public static <S> MultiblockType.Builder<S> builder(ResourceLocation id, MemberRule members) {
        return new MultiblockType.Builder<>(id, members);
    }

    /**
     * Whether the core saves its member list, so nothing is searched when chunks load; without it the members are found
     * again when the core loads (cheap for small multiblocks such as crafting CPUs).
     */
    public boolean saveMembers() {
        return saveMembers;
    }
}
