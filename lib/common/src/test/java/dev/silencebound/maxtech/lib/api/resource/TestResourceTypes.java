package dev.silencebound.maxtech.lib.api.resource;

import com.mojang.serialization.Codec;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;

/** Resource types for JUnit tests in other packages, in a table of their own (the built-in kinds need registries). */
public final class TestResourceTypes {
    private static final ResourceTypeTable TABLE = new ResourceTypeTable();
    /** Keys are strings, saved under {@code value}. */
    public static final ResourceType<String> TEXT = TABLE.register(
            ResourceLocation.fromNamespaceAndPath("test", "text"), Codec.STRING, ByteBufCodecs.STRING_UTF8.cast(),
            key -> key, AmountUnit.ITEMS);
    /** Keys are ints, saved under {@code value}. */
    public static final ResourceType<Integer> NUMBER = TABLE.register(
            ResourceLocation.fromNamespaceAndPath("test", "number"), Codec.INT, ByteBufCodecs.VAR_INT.cast(),
            key -> key, AmountUnit.MILLIBUCKETS);
    /**
     * Keys are strings whose base for drawing is the lower-case string, so "Apple" is a variant of "apple" (as an item
     * with components is of the plain item); saved under {@code value}.
     */
    public static final ResourceType<String> WORD = TABLE.register(
            ResourceLocation.fromNamespaceAndPath("test", "word"), Codec.STRING, ByteBufCodecs.STRING_UTF8.cast(),
            key -> key.toLowerCase(Locale.ROOT), AmountUnit.ITEMS);

    private TestResourceTypes() {
    }

    /** The kind registered in the test table under {@code id}. */
    public static Optional<ResourceType<?>> byId(ResourceLocation id) {
        return TABLE.byId(id);
    }
}
