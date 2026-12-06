package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import java.util.Iterator;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import org.jspecify.annotations.Nullable;

/**
 * The gel vat size of each specimen: the hitbox the sampler recorded on it (a specimen without one takes its type's
 * default hitbox), unless the mob's type is in an entity type tag {@code maxtech_farms:vat_size/<w>x<w>x<h>}
 * ({@code vat_size/3x3x2}), which sizes every specimen of that type; a size over the cap shrinks like a hitbox, and an
 * even width rounds up to odd like one. Farms ships these tags for the vanilla mobs whose model reaches past their
 * hitbox (a cow is 3x3x2, not 1x1x2), written by a dev tool that measures the models (the server cannot see them);
 * other mods' mobs are sized by their hitbox unless a pack tags them. In more than one tag the biggest wins, so a pack
 * makes a shipped size smaller with {@code "remove"} in Farms' tag file. A tag whose two widths differ is ignored. Tags
 * are looked up once per type and cached until the next tag reload ({@link #clear()}), which also moves
 * {@link #generation()} on, so vats size their specimens again. Any thread.
 */
public final class VatSizes {
    /** The folder of the override tags. */
    public static final String TAG_FOLDER = "vat_size/";

    private static final ConcurrentHashMap<EntityType<?>, Optional<VatSize>> OVERRIDES = new ConcurrentHashMap<>();
    private static final AtomicInteger GENERATION = new AtomicInteger();

    private VatSizes() {
    }

    /** The override tag for vats of {@code size}. */
    public static TagKey<EntityType<?>> tag(VatSize size) {
        return TagKey.create(Registries.ENTITY_TYPE, MaxtechFarms.id(TAG_FOLDER + size.text()));
    }

    /** The pack's size for {@code type}, if a tag sets one. */
    public static Optional<VatSize> override(EntityType<?> type) {
        Optional<VatSize> cached = OVERRIDES.get(type);
        if (cached == null) {
            cached = lookUp(type);
            OVERRIDES.put(type, cached);
        }
        return cached;
    }

    /**
     * The hitbox of {@code specimen}'s mob of {@code type}, width then height, before rounding: the pack's override,
     * the recorded hitbox, or the type's default.
     */
    public static float[] hitbox(Specimen specimen, EntityType<?> type) {
        VatSize size = override(type).orElse(null);
        if (size != null) {
            return new float[]{size.width(), size.height()};
        }
        if (specimen.hasSize()) {
            return new float[]{specimen.width(), specimen.height()};
        }
        EntityDimensions dimensions = type.getDimensions();
        return new float[]{dimensions.width(), dimensions.height()};
    }

    /** Moves on whenever the tags reload; a vat sizes its specimen again when it changed. */
    public static int generation() {
        return GENERATION.get();
    }

    /** Forgets every cached type; called when tags are reloaded. */
    public static void clear() {
        OVERRIDES.clear();
        GENERATION.incrementAndGet();
    }

    private static Optional<VatSize> lookUp(EntityType<?> type) {
        VatSize found = null;
        for (Iterator<TagKey<EntityType<?>>> it = type.builtInRegistryHolder().tags().iterator(); it.hasNext();) {
            TagKey<EntityType<?>> tag = it.next();
            if (tag.location().getNamespace().equals(MaxtechFarms.MOD_ID)
                    && tag.location().getPath().startsWith(TAG_FOLDER)) {
                VatSize size = parse(tag.location().getPath().substring(TAG_FOLDER.length()));
                if (size != null && (found == null || size.width() * size.height() > found.width() * found.height())) {
                    // In more than one, the biggest wins, so the result does not depend on tag order.
                    found = size;
                }
            }
        }
        return Optional.ofNullable(found);
    }

    /** {@code "2x2x1"} as a size; null for anything else, two different widths included. */
    static @Nullable VatSize parse(String text) {
        String[] parts = text.split("x", -1);
        if (parts.length != 3) {
            return null;
        }
        try {
            int width = Integer.parseInt(parts[0]);
            int depth = Integer.parseInt(parts[1]);
            int height = Integer.parseInt(parts[2]);
            return width == depth && width >= 1 && height >= 1 ? new VatSize(width, height) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
