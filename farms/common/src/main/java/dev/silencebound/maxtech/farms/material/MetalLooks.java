package dev.silencebound.maxtech.farms.material;

import java.util.List;
import net.minecraft.resources.ResourceLocation;

/**
 * How Farms' metals look (owner decision 2026-12-14, material textures style A): ingots, nuggets and raw ores draw the
 * vanilla iron texture of their form, tinted per item by the model's constant layer colour, so they follow resource
 * packs and Farms ships no Mojang pixels. Every other material has its own texture
 * ({@code farms/neoforge/src/textures/materials.py}). Each metal has one colour; the nugget and raw tints are the ingot
 * tint corrected for the darker, warmer vanilla textures, so all three forms of a metal read as one colour.
 */
public final class MetalLooks {
    /** A metal form and the vanilla texture it is drawn from. */
    public enum Form {
        INGOT("item/iron_ingot"), NUGGET("item/iron_nugget"), RAW("item/raw_iron");

        private final String texture;

        Form(String texture) {
            this.texture = texture;
        }

        /** The vanilla texture the form is drawn from, e.g. {@code minecraft:item/iron_ingot}. */
        public ResourceLocation texture() {
            return ResourceLocation.withDefaultNamespace(texture);
        }
    }

    /**
     * One metal item: its id path in Farms' namespace, its form and its tint ({@code 0xRRGGBB}).
     *
     * @param item
     *            the item's id path, e.g. {@code zinc_ingot}
     * @param form
     *            which vanilla texture it draws
     * @param rgb
     *            the tint multiplied into that texture
     */
    public record Look(String item, Form form, int rgb) {
    }

    /** Every Farms metal item and its look. */
    public static final List<Look> ALL = List.of(new Look("zinc_ingot", Form.INGOT, 0xC0D4E6),
            new Look("zinc_nugget", Form.NUGGET, 0xE1EBF1), new Look("raw_zinc", Form.RAW, 0x9AC6FF),
            new Look("cinderite_ingot", Form.INGOT, 0xFF9A4A), new Look("cinderite_nugget", Form.NUGGET, 0xFF9142),
            new Look("raw_cinderite", Form.RAW, 0xFFB366), new Look("vitrium_ingot", Form.INGOT, 0x78F0C8),
            new Look("vitrium_nugget", Form.NUGGET, 0x87FFC9), new Look("raw_vitrium", Form.RAW, 0x6DFFFC),
            new Look("bio_bronze_ingot", Form.INGOT, 0xFFBD78), new Look("ember_alloy_ingot", Form.INGOT, 0xFFD467),
            new Look("verdant_steel_ingot", Form.INGOT, 0xA8D488), new Look("void_alloy_ingot", Form.INGOT, 0xBD8FF7));

    private MetalLooks() {
    }
}
