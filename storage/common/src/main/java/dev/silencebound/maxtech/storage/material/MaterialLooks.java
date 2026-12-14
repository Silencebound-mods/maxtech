package dev.silencebound.maxtech.storage.material;

import dev.silencebound.maxtech.lib.content.ItemModel;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import net.minecraft.resources.ResourceLocation;

/**
 * How Storage's metals look (owner decisions 2026-10-15 and 2026-12-14): a vanilla item texture of the same form,
 * tinted at runtime by the item definition's constant tint, so they read as Minecraft metals and Storage ships no
 * Mojang pixels (the models name the vanilla textures by id). Gems and dusts have their own textures
 * ({@code storage/neoforge/src/textures/mtx_materials.py}). The tints are the item-redraw mockup's material colours,
 * nudged where two came out too alike (niobium lavender, tantalum dark steel).
 */
public final class MaterialLooks {
    static final int NIOBIUM = 0xB4B0E6;
    static final int TANTALUM = 0x8C94AA;
    static final int SIGNAL = 0xF07A52;
    /** Raw tantalite, the rock it is broken from. */
    static final int ROCK = 0xC09080;

    /** A material form and the vanilla texture it is drawn from. */
    public enum Form {
        INGOT("ingot", "item/iron_ingot"), RAW("raw", "item/raw_iron");

        private final String name;
        private final String texture;

        Form(String name, String texture) {
            this.name = name;
            this.texture = texture;
        }

        /** The flat model every item of this form shares, e.g. {@code maxtech_storage:item/material/dust}. */
        public ResourceLocation model() {
            return MaxtechStorage.id("item/material/" + name);
        }

        /** The vanilla texture the form is drawn from. */
        public ResourceLocation texture() {
            return ResourceLocation.withDefaultNamespace(texture);
        }
    }

    private MaterialLooks() {
    }

    /** The model of a material of {@code form}, tinted {@code rgb}. */
    static ItemModel tinted(Form form, int rgb) {
        return ItemModel.tintedShared(form.model(), form.texture(), rgb);
    }
}
