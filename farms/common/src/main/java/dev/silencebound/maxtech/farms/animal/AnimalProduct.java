package dev.silencebound.maxtech.farms.animal;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import org.jspecify.annotations.Nullable;

/**
 * One product of an animal in the products data map ({@link AnimalProducts#ID}), as written in
 * {@code data/<namespace>/data_maps/entity_type/animal_products.json}:
 * {@code {"values": {"minecraft:cow": [{"item": "minecraft:milk_bucket", "card": "maxtech_farms:bucket_card",
 * "container": "minecraft:bucket", "fluid": {"id": "minecraft:milk", "amount": 1000}}]}}}. Each stall cycle makes
 * {@code min} to {@code max} of it when the stall row holds its card. A product with a {@code container} takes one
 * empty container per item; with a {@code fluid} as well it comes out as that fluid when no empty container is there
 * (fluid first, fill empties; owner 2026-12-10). Ids are kept as written and resolved when used, so an entry naming a
 * missing item is skipped with a log line ({@link AnimalProducts}). Immutable; any thread.
 *
 * @param item
 *            the item one product is
 * @param min
 *            the least count per cycle, 1 to {@link #MAX_COUNT}
 * @param max
 *            the greatest count per cycle, at least {@code min}
 * @param card
 *            the item the stall row must hold to make it (a tool card), or null when it needs none
 * @param container
 *            the empty item one product fills (a bucket, a bottle, a bowl), or null when it needs none
 * @param fluid
 *            the fluid one product is when no empty container is there, or null when it needs the container
 * @param colours
 *            the item by the animal's colour, for animals with one (a sheep's wool); a colour not listed gives
 *            {@code item}
 */
public record AnimalProduct(ResourceLocation item, int min, int max, @Nullable ResourceLocation card,
        @Nullable ResourceLocation container, @Nullable FluidAmount fluid, Map<DyeColor, ResourceLocation> colours) {
    /** Most of one product a single cycle can make. */
    public static final int MAX_COUNT = 64;

    /**
     * The fluid one product is: {@code amount} mB of {@code id}.
     *
     * @param id
     *            the fluid's id
     * @param amount
     *            mB per product, 1 or more
     */
    public record FluidAmount(ResourceLocation id, int amount) {
        public static final Codec<FluidAmount> CODEC = RecordCodecBuilder.create(instance -> instance
                .group(ResourceLocation.CODEC.fieldOf("id").forGetter(FluidAmount::id),
                        Codec.intRange(1, Integer.MAX_VALUE).fieldOf("amount").forGetter(FluidAmount::amount))
                .apply(instance, FluidAmount::new));
    }

    public static final Codec<AnimalProduct> CODEC = RecordCodecBuilder
            .<AnimalProduct>create(instance -> instance
                    .group(ResourceLocation.CODEC.fieldOf("item").forGetter(AnimalProduct::item),
                            Codec.intRange(1, MAX_COUNT).optionalFieldOf("min", 1).forGetter(AnimalProduct::min),
                            Codec.intRange(1, MAX_COUNT).optionalFieldOf("max", 1).forGetter(AnimalProduct::max),
                            ResourceLocation.CODEC.optionalFieldOf("card")
                                    .forGetter(product -> Optional.ofNullable(product.card)),
                            ResourceLocation.CODEC
                                    .optionalFieldOf("container")
                                    .forGetter(product -> Optional.ofNullable(product.container)),
                            FluidAmount.CODEC.optionalFieldOf("fluid")
                                    .forGetter(product -> Optional.ofNullable(product.fluid)),
                            Codec.unboundedMap(DyeColor.CODEC, ResourceLocation.CODEC)
                                    .optionalFieldOf("colours", Map.of()).forGetter(AnimalProduct::colours))
                    .apply(instance,
                            (item, min, max, card, container, fluid, colours) -> new AnimalProduct(item, min, max,
                                    card.orElse(null), container.orElse(null), fluid.orElse(null), colours)))
            .validate(AnimalProduct::check);

    /** The data map's value: an animal's products, in order. */
    public static final Codec<List<AnimalProduct>> LIST_CODEC = CODEC.listOf();

    public AnimalProduct {
        colours = Map.copyOf(colours);
    }

    /** A product that needs no card, container or fluid. */
    public static AnimalProduct of(ResourceLocation item, int min, int max) {
        return new AnimalProduct(item, min, max, null, null, null, Map.of());
    }

    private static DataResult<AnimalProduct> check(AnimalProduct product) {
        if (product.max < product.min) {
            return DataResult.error(() -> "max " + product.max + " is below min " + product.min);
        }
        if (product.fluid != null && product.container == null) {
            return DataResult.error(() -> "a fluid needs the container it fills: " + product.item);
        }
        return DataResult.success(product);
    }
}
