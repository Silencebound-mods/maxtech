package dev.silencebound.maxtech.lib.api.recipe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.api.resource.AmountUnit;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTags;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.TestResourceTypeTable;
import java.util.Optional;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/**
 * Tank inputs over kinds of a table of their own (the built-in kinds need registries; their codecs run in the
 * {@code machine_recipes_*} GameTests). A "gas" key is a string; its tag {@code test:noble} holds the keys that start
 * with "noble_".
 */
class ResourceInputTest {
    private static final TestResourceTypeTable TABLE = new TestResourceTypeTable();
    private static final ResourceType<String> GAS = TABLE.register(ResourceLocation.fromNamespaceAndPath("test", "gas"),
            Codec.STRING, ByteBufCodecs.STRING_UTF8.cast(), AmountUnit.MILLIBUCKETS);
    private static final ResourceType<String> UNTAGGED = TABLE.register(
            ResourceLocation.fromNamespaceAndPath("test", "untagged"), Codec.STRING, ByteBufCodecs.STRING_UTF8.cast(),
            AmountUnit.ITEMS);
    private static final ResourceLocation NOBLE = ResourceLocation.fromNamespaceAndPath("test", "noble");

    static {
        ResourceTags.register(GAS,
                tag -> tag.equals(NOBLE) ? (String key) -> key.startsWith("noble_") : (String key) -> false);
    }

    @Test
    void exactInputMatchesOnlyItsOwnResource() {
        ResourceInput neon = ResourceInput.of(new StoredKey<>(GAS, "noble_neon"), 250);
        assertTrue(neon.test(new StoredKey<>(GAS, "noble_neon")));
        assertFalse(neon.test(new StoredKey<>(GAS, "noble_argon")), "another key of the kind");
        assertFalse(neon.test(new StoredKey<>(UNTAGGED, "noble_neon")), "the same key of another kind");
        assertEquals(Optional.empty(), neon.tag());
        assertEquals(250, neon.amount());
    }

    @Test
    void tagInputMatchesEveryKeyOfItsKindInTheTag() {
        ResourceInput noble = ResourceInput.tag(GAS, NOBLE, 1000);
        assertTrue(noble.test(new StoredKey<>(GAS, "noble_neon")));
        assertTrue(noble.test(new StoredKey<>(GAS, "noble_argon")));
        assertFalse(noble.test(new StoredKey<>(GAS, "chlorine")), "outside the tag");
        assertFalse(noble.test(new StoredKey<>(UNTAGGED, "noble_neon")), "a key of another kind");
        ResourceInput other = ResourceInput.tag(GAS, ResourceLocation.fromNamespaceAndPath("test", "other"), 1000);
        assertFalse(other.test(new StoredKey<>(GAS, "noble_neon")), "another tag");
    }

    @Test
    void tagNeedsTheKindsTagSupport() {
        assertThrows(IllegalArgumentException.class, () -> ResourceInput.tag(UNTAGGED, NOBLE, 1));
        assertFalse(ResourceTags.supports(UNTAGGED));
        assertThrows(IllegalArgumentException.class, () -> ResourceTags.register(GAS, tag -> key -> true));
    }

    @Test
    void amountBelowOneIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> ResourceInput.of(new StoredKey<>(GAS, "noble_neon"), 0));
        assertThrows(IllegalArgumentException.class, () -> ResourceInput.tag(GAS, NOBLE, -5));
        assertThrows(IllegalArgumentException.class, () -> new ResourceOutput(new StoredKey<>(GAS, "noble_neon"), 0));
    }

    @Test
    void inputsAreEqualByWhatTheyMatchAndAmount() {
        assertEquals(ResourceInput.tag(GAS, NOBLE, 5), ResourceInput.tag(GAS, NOBLE, 5));
        assertNotEquals(ResourceInput.tag(GAS, NOBLE, 5), ResourceInput.tag(GAS, NOBLE, 6));
        assertNotEquals(ResourceInput.tag(GAS, NOBLE, 5), ResourceInput.of(new StoredKey<>(GAS, "noble_neon"), 5));
    }
}
