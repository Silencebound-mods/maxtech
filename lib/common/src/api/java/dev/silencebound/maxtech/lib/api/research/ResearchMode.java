package dev.silencebound.maxtech.lib.api.research;

import java.util.Locale;
import net.minecraft.util.StringRepresentable;
import org.jetbrains.annotations.ApiStatus;

/**
 * How hard a tree's research is, as its mod's config sets it ({@link TreeSpec.Builder#mode}). {@link #OFF} opens every
 * gate and counts nothing; the others differ only by the scale the mod gives them ({@link TreeSpec.Builder#scale}).
 * Immutable; any thread.
 */
@ApiStatus.Experimental
public enum ResearchMode implements StringRepresentable {
    /** No research: every gate open, nothing counted. */
    OFF,
    /** Easier research, at the mod's relaxed scale. */
    RELAXED,
    /** The default. */
    STANDARD,
    /** Harder research, at the mod's expert scale. */
    EXPERT;

    /** Whether research counts and gates anything: every mode but {@link #OFF}. */
    public boolean active() {
        return this != OFF;
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
